package dev.zenmobile.sync

import org.json.JSONArray
import org.json.JSONObject
import java.net.IDN

/**
 * A login saved on the computer: a record of `passwords`. Not a data class, so its password can't
 * reach a log through `toString`.
 */
class SavedLogin(
    val id: String,
    /** The site it is for: scheme, host and port. */
    val origin: String,
    /** The site its form is sent to, empty if that may be any; null when it's for [httpRealm]. */
    val formActionOrigin: String?,
    /** What the server itself asks for before it shows anything; null when it's for a form. */
    val httpRealm: String?,
    val username: String,
    val password: String,
) {
    internal val host: String = plainHost(WEB_SITE.matchEntire(origin)?.groupValues?.get(2).orEmpty())
}

/** Those whose site is [domain] or under it, as Gecko asks: whole names only. */
fun Iterable<SavedLogin>.at(domain: String): List<SavedLogin> {
    val asked = plainHost(domain)
    return if (asked.isEmpty()) emptyList() else filter { it.host == asked || it.host.endsWith(".$asked") }
}

/** Firefox writes the names of sites as they are read, which isn't how they are asked for everywhere. */
private fun plainHost(host: String): String = host.trim('[', ']').let { runCatching { IDN.toASCII(it) }.getOrDefault(it) }.lowercase()

/** A page that is remembered: a record of `bookmarks` or of `history`. */
data class SavedPage(
    val id: String,
    val url: String,
    val title: String,
    /** When it was visited the last few times, in epoch milliseconds, from the newest; none for a bookmark. */
    val visits: List<Long> = emptyList(),
) {
    /** The last time; 0 for a bookmark. */
    val visited: Long get() = visits.firstOrNull() ?: 0

    companion object {
        /** More of them say nothing new about how often the user goes there: `places.frecency.numVisits` */
        const val MAX_VISITS = 10
    }
}

/**
 * One of the collections Firefox itself keeps, apart from Zen's `spaces`. This app only reads them,
 * and never writes there, so it may leave out what it has no use for.
 */
class SavedKind<T : Any> private constructor(
    internal val collection: String,
    /** The newest version of the format known here. */
    internal val version: Int,
    /** What a record says, or null if it's nothing for this app. */
    internal val decode: (JSONObject) -> T?,
    /** The same as a record that [decode] understands. */
    internal val encode: (T) -> JSONObject,
    /** Only so many of the newest are of interest, by what says how new one is. */
    internal val newest: Newest<T>? = null,
    /** Another one when what is kept on the phone isn't enough any more: then all of it is read from the server again. */
    internal val format: Int = 1,
) {
    internal class Newest<T>(
        val count: Int,
        val at: (T) -> Long,
    )

    internal fun newestOf(items: Map<String, T>): Map<String, T> =
        if (newest == null || items.size <= newest.count) items else items.entries.sortedByDescending { newest.at(it.value) }.take(newest.count).associate { it.toPair() }

    companion object {
        /** As many as Firefox itself takes from there. */
        internal const val MAX_HISTORY = 5000

        val LOGINS = SavedKind("passwords", 1, ::loginOf, ::recordOf)
        val BOOKMARKS = SavedKind("bookmarks", 2, ::bookmarkOf, { page -> JSONObject().put("type", "bookmark").put("title", page.title).put("bmkUri", page.url) })
        val HISTORY =
            SavedKind(
                "history",
                1,
                ::visitedOf,
                { page -> JSONObject().put("title", page.title).put("histUri", page.url).put("visits", JSONArray(page.visits.map { JSONObject().put("date", it * 1000) })) },
                Newest(MAX_HISTORY, SavedPage::visited),
                // The first one had only the last visit.
                format = 2,
            )
    }
}

/** What the server held of one [SavedKind], as far as it can be read. */
class Saved<T : Any>(
    val items: Map<String, T>,
    /** Records that couldn't be decrypted. */
    val unreadable: Set<String>,
    /** When the collection last changed, by the server's clock; null when there is none. */
    internal val lastModified: Double?,
    /** Which upload of the collection it is: another one replaces everything. */
    internal val syncId: String?,
) {
    /** For keeping it on the phone. It has everything in it, passwords too: only for an encrypted file. */
    fun toJson(kind: SavedKind<T>): JSONObject =
        JSONObject()
            .put("format", kind.format)
            .putOpt("modified", lastModified)
            .putOpt("syncId", syncId)
            .put("unreadable", JSONArray(unreadable))
            .put("items", JSONObject(items.mapValues { kind.encode(it.value) }))

    companion object {
        /** Null when it isn't what [toJson] of this version writes: then everything is read from the server again. */
        fun <T : Any> of(
            json: JSONObject,
            kind: SavedKind<T>,
        ): Saved<T>? {
            val items = json.optJSONObject("items")
            val unreadable = json.optJSONArray("unreadable")
            if (json.optInt("format") != kind.format || items == null || unreadable == null) return null
            return Saved(
                items = items.keys().asSequence().mapNotNull { id -> items.optJSONObject(id)?.let { kind.decode(it.put("id", id)) }?.let { id to it } }.toMap(),
                unreadable = (0 until unreadable.length()).map { unreadable.optString(it) }.toSet(),
                lastModified = (json.opt("modified") as? Number)?.toDouble(),
                syncId = ZenWire.string(json, "syncId"),
            )
        }
    }
}

/** The answer to asking what the computer saved. */
sealed interface SavedAnswer<out T : Any> {
    /** Nothing changed since the last time. */
    data object Same : SavedAnswer<Nothing>

    /** No device of the account syncs this. What was read before is still what it was. */
    data object Off : SavedAnswer<Nothing>

    /** It is in a format this app doesn't know yet. */
    data object Newer : SavedAnswer<Nothing>

    class News<T : Any>(val saved: Saved<T>) : SavedAnswer<T>
}

/** The address of a site or something in it, without a name to sign in with. */
private val WEB_SITE = Regex("""(https?)://([^/?#@\\\s:\[\]]+|\[[0-9a-f:.]+])(?::(\d{1,5}))?(?:[/?#].*)?""", RegexOption.IGNORE_CASE)

/** Scheme, host and port of a web address, as Gecko writes an origin; null for anything else. */
private fun originOf(address: String): String? {
    val (scheme, host, port) = WEB_SITE.matchEntire(address)?.destructured ?: return null
    val usual = if (scheme.equals("https", ignoreCase = true)) "443" else "80"
    return "$scheme://$host".lowercase() + if (port.isEmpty() || port == usual) "" else ":$port"
}

/** What Firefox skips is skipped too: a login both for a form and for the server, or for neither. */
private fun loginOf(record: JSONObject): SavedLogin? {
    // Not for a site: Firefox keeps its own things there too, and Android's apps have theirs.
    val origin = ZenWire.string(record, "hostname")?.let(::originOf) ?: return null
    val password = ZenWire.string(record, "password")?.takeIf { it.isNotEmpty() } ?: return null
    val form = ZenWire.string(record, "formSubmitURL")
    val realm = ZenWire.string(record, "httpRealm")?.takeIf { form.isNullOrEmpty() }
    if (!form.isNullOrEmpty() && !ZenWire.string(record, "httpRealm").isNullOrEmpty() || form == null && realm == null) return null
    return SavedLogin(
        id = record.getString("id"),
        origin = origin,
        formActionOrigin =
            when {
                realm != null -> null
                form.isNullOrEmpty() -> ""
                // What Firefox writes for a form that is sent by a script.
                form == "javascript:" -> form
                else -> originOf(form) ?: return null
            },
        httpRealm = realm,
        username = ZenWire.string(record, "username").orEmpty(),
        password = password,
    )
}

private fun recordOf(login: SavedLogin): JSONObject =
    JSONObject()
        .put("hostname", login.origin)
        .putOpt("formSubmitURL", login.formActionOrigin)
        .putOpt("httpRealm", login.httpRealm)
        .put("username", login.username)
        .put("password", login.password)

private fun webAddress(
    record: JSONObject,
    name: String,
): String? = ZenWire.string(record, name)?.takeIf { it.startsWith("https://", ignoreCase = true) || it.startsWith("http://", ignoreCase = true) }

/** Folders, separators and saved searches are nothing to open. */
private fun bookmarkOf(record: JSONObject): SavedPage? {
    if (record.opt("type") != "bookmark") return null
    return SavedPage(record.getString("id"), webAddress(record, "bmkUri") ?: return null, ZenWire.string(record, "title").orEmpty())
}

private fun visitedOf(record: JSONObject): SavedPage? {
    val visits = record.optJSONArray("visits") ?: return null
    // In microseconds, not always in order.
    val times = (0 until visits.length()).mapNotNull { (visits.optJSONObject(it)?.opt("date") as? Number)?.toLong() }.sortedDescending()
    if (times.isEmpty()) return null
    return SavedPage(record.getString("id"), webAddress(record, "histUri") ?: return null, ZenWire.string(record, "title").orEmpty(), times.take(SavedPage.MAX_VISITS).map { it / 1000 })
}
