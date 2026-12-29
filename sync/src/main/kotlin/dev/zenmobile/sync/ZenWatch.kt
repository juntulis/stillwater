package dev.zenmobile.sync

import org.json.JSONObject

/** Everything the server holds that matters here, at one moment. */
class ZenView(
    val snapshot: ZenSnapshot,
    /** Whether desktop syncs ordinary tabs; null when it doesn't say. */
    val openTabs: Boolean?,
    /** The version of the format, null when it isn't declared. */
    val version: Int?,
    /** How many devices the account's Sync knows of; null when the server doesn't say. */
    val devices: Int?,
) {
    /**
     * The server's format is the one this app writes. Newer means read-only; undeclared or older
     * means desktop will wipe the collection and upload its own first.
     */
    val writable: Boolean get() = version == ZenConnection.SUPPORTED_ENGINE_VERSION

    /**
     * Whether [record] may be put under [id]. These are the last guards before the server, whatever
     * the app has made up its mind to write. With [openTabs] ordinary tabs may be written even if
     * desktop doesn't say that it syncs them; if it says no, they never are. [written] is what was
     * put there since this view was seen.
     */
    fun takes(
        id: String,
        record: JSONObject,
        openTabs: Boolean = false,
        written: Map<String, JSONObject> = emptyMap(),
    ): Boolean {
        // What can't be read stays as it is, and what was deleted stays deleted.
        if (!writable || record.opt("id") != id || id in snapshot.unreadable || id in snapshot.tombstones) return false
        val there = snapshot.cleartexts[id]
        val was = there?.let { ZenWire.decode(it)?.takeIf(::isWritten) ?: return false }
        val ordinary = this.openTabs ?: openTabs
        if (was != null && mayBeOrdinary(was) && !ordinary) return false
        // Nothing is deleted while something can't be read.
        if (ZenWire.isTombstone(record)) return was != null && snapshot.unreadable.isEmpty()
        val now = ZenWire.decode(record)?.takeIf(::isWritten) ?: return false
        if (was != null && was::class != now::class) return false
        if (now is ZenSplit && !(isWhole(now, written) && isFree(now, written))) return false
        return (ordinary || !mayBeOrdinary(now)) && (there == null || keeps(there, record))
    }

    /** What of [records] may be put there, one after another. */
    fun allowed(
        records: Map<String, JSONObject>,
        openTabs: Boolean = false,
    ): Map<String, JSONObject> = buildMap { records.forEach { (id, record) -> if (takes(id, record, openTabs, this)) put(id, record) } }

    /** Only tabs and splits are ever written, each under its own id. */
    private fun isWritten(record: ZenRecord): Boolean =
        when (record) {
            is ZenTab -> record.tabId == record.id
            is ZenSplit -> record.splitId == record.id
            else -> false
        }

    /** Desktop always tells which it is; one of which that isn't known is better left alone. */
    private fun mayBeOrdinary(record: ZenRecord): Boolean =
        when (record) {
            is ZenTab -> !record.isEssential && record.pinned != true
            is ZenSplit -> record.pinned != true
            else -> true
        }

    /**
     * Whether desktop can show a split: all its tabs are there and of its kind, and not too many. It
     * may have some in it that it doesn't tell about; those it knows itself.
     */
    private fun isWhole(
        split: ZenSplit,
        written: Map<String, JSONObject>,
    ): Boolean =
        split.tabs.size in 2..ZenSplit.MAX_TABS && split.tabs.toSet().size == split.tabs.size &&
            split.tabs.all { id ->
                val record = written[id] ?: snapshot.cleartexts[id]
                val tab = record?.let(ZenWire::decode) as? ZenTab
                if (record == null) id !in snapshot.tombstones && id in tabsOf(snapshot.cleartexts[split.id]) else tab != null && mayBeOrdinary(tab) == mayBeOrdinary(split)
            }

    /** Whether none of its tabs is still in another split: desktop would put them all into that one. */
    private fun isFree(
        split: ZenSplit,
        written: Map<String, JSONObject>,
    ): Boolean =
        (snapshot.cleartexts + written).values.none { other ->
            other.opt("id") != split.id && tabsOf(other).any(split.tabs::contains)
        }

    private fun tabsOf(record: JSONObject?): List<String> = (record?.let(ZenWire::decode) as? ZenSplit)?.tabs.orEmpty()

    /** Whether everything [record] doesn't know about is still in it. */
    private fun keeps(
        there: JSONObject,
        record: JSONObject,
    ): Boolean {
        val data = record.getJSONObject("data")
        return there.keys().asSequence().all(record::has) && there.getJSONObject("data").keys().asSequence().all(data::has)
    }

    internal fun with(later: ZenSnapshot) = ZenView(snapshot + later, openTabs, version, devices)
}

/** What [ZenWatch.write] did. */
class Written(
    /** What the server holds now. */
    val view: ZenView,
    /** What was written, by id. */
    val records: Map<String, JSONObject>,
    /** The computer was faster with one of them: look again before writing the rest. */
    val conflict: Boolean,
)

/**
 * Follows what the computer sends, and writes to it. Asking whether anything changed takes one small
 * request, so it can be done often; only what did is read then. Blocking, for one thread.
 */
class ZenWatch(private val connect: () -> ZenConnection) {
    private var connection: ZenConnection? = null

    /** Whether the last thing asked here was answered: then no new [look] is needed for [saved]. */
    val ready: Boolean get() = connection != null

    /** What the last successful [look] was based on. */
    private var seen: Map<String, Double>? = null

    /** What it found. */
    private var view: ZenView? = null

    /** When each collection had last changed then. */
    private var times: Map<String, Double> = emptyMap()

    /** Of which kinds there was nothing to read, as long as these times stay. */
    private val nothing = mutableMapOf<String, Pair<List<Double?>, SavedAnswer<Nothing>>>()

    /**
     * What the server holds; null when nothing changed since the last time. With [always] everything
     * is read anyway. After a failure the next look starts with a new connection.
     */
    fun look(always: Boolean = false): ZenView? {
        var open = connection
        connection = null
        // Asked before reading: what changes meanwhile is noticed the next time.
        var all = open?.let(::changesOf)
        if (open == null || all == null || ZenConnection.rekeyed(seen, all)) {
            open = connect()
            all = open.opened
        }
        val now = all.filterKeys(ZenConnection.READ::contains)
        val news = if (always || now != seen) read(open, now, view.takeUnless { always }) else null
        connection = open
        seen = now
        times = all
        if (news != null) view = news
        return news
    }

    private fun read(
        open: ZenConnection,
        now: Map<String, Double>,
        last: ZenView?,
    ): ZenView {
        val before = seen.orEmpty()

        fun same(vararg collections: String) = collections.all { before[it] == now[it] }
        // When desktop empties the server, `meta` changes too.
        val whole = last == null || !same(ZenConnection.META, ZenConnection.CRYPTO)
        return ZenView(
            snapshot =
                when {
                    whole -> open.readSnapshot()
                    same(SPACES_COLLECTION) -> last.snapshot
                    else -> open.readSnapshot(last.snapshot)
                },
            openTabs = if (whole || !same(ZenConnection.PREFS)) open.normalTabsEnabled() else last.openTabs,
            version = if (whole) open.engineVersion() else last.version,
            devices = if (whole || !same(ZenConnection.CLIENTS)) open.devices() else last.devices,
        )
    }

    /**
     * Writes whole cleartexts, by id, on the strength of the last [look]: a record that changed on the
     * server since then isn't overwritten, and what [ZenView.takes] refuses is left out. It stops as
     * soon as it isn't [allowed] any more, but not in the middle of the first [together], which make
     * sense only as a whole.
     */
    fun write(
        records: Map<String, JSONObject>,
        openTabs: Boolean,
        together: Int = 0,
        allowed: () -> Boolean = { true },
    ): Written {
        val open = connection
        val last = view
        check(open != null && last != null) { "nothing was looked at" }
        connection = null
        val written = linkedMapOf<String, JSONObject>()
        val modified = linkedMapOf<String, Double>()
        var conflict = false
        for ((index, entry) in records.entries.withIndex()) {
            val (id, record) = entry
            if (index !in 1..<together && !allowed()) break
            if (!last.takes(id, record, openTabs, written)) continue
            val result = open.write(id, record, last.snapshot.conditionFor(id))
            if (result !is PutResult.Ok) {
                conflict = true
                break
            }
            written[id] = record
            modified[id] = result.modified
        }
        connection = open
        val (deleted, live) = written.entries.partition { ZenWire.isTombstone(it.value) }
        val later =
            ZenSnapshot(
                records = live.mapNotNull { ZenWire.decode(it.value) },
                cleartexts = live.associate { it.toPair() },
                tombstones = deleted.mapTo(mutableSetOf()) { it.key },
                unreadable = emptySet(),
                modified = modified,
                // Others may have written in between: the next look asks from here.
                lastModified = last.snapshot.lastModified,
            )
        return Written(last.with(later).also { view = it }, written, conflict)
    }

    /**
     * What the computer has saved of one [kind], as of the last [look], right after which this is to be
     * asked. [known] is what the last [SavedAnswer.News] was, maybe long ago. Asking costs nothing
     * while nothing changes.
     */
    fun <T : Any> saved(
        kind: SavedKind<T>,
        known: Saved<T>?,
    ): SavedAnswer<T> {
        val open = connection
        check(open != null) { "nothing was looked at" }
        val changed = times[kind.collection]
        if (known != null && known.lastModified == changed) return SavedAnswer.Same
        val asOf = listOf(times[ZenConnection.META], changed)
        nothing[kind.collection]?.let { (then, answer) -> if (then == asOf) return answer }
        connection = null
        val answer = open.readSaved(kind, known)
        connection = open
        if (answer is SavedAnswer.News) nothing -= kind.collection else nothing[kind.collection] = asOf to if (answer == SavedAnswer.Off) SavedAnswer.Off else SavedAnswer.Newer
        return answer
    }

    /** Lists this phone among the account's devices; right after a [look]. */
    fun introduce(device: SyncDevice) {
        val open = connection ?: return
        connection = null
        open.introduce(device)
        connection = open
    }

    /** The account changed: nothing seen so far counts. */
    fun forget() {
        connection = null
        seen = null
        view = null
        times = emptyMap()
        nothing.clear()
    }

    /** Null when the server no longer takes the connection's credentials; they last about an hour. */
    private fun changesOf(open: ZenConnection): Map<String, Double>? =
        try {
            open.changes()
        } catch (e: SyncError.Http) {
            if (e.status != 401) throw e
            null
        }
}
