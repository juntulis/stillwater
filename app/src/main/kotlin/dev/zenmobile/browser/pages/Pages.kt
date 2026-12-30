package dev.zenmobile.browser.pages

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.core.content.ContextCompat
import dev.zenmobile.browser.R
import dev.zenmobile.browser.VideoActivity
import dev.zenmobile.browser.model.Tab
import dev.zenmobile.browser.settings.EngineSettings
import org.mozilla.geckoview.GeckoSession
import java.io.File

/** The Gecko side of the tabs: at most one live page per tab id. Main thread only. */
class Pages(
    internal val context: Context,
    internal val settings: EngineSettings,
    internal val owner: Owner,
) {
    /** What pages report back. */
    interface Owner {
        /** Where files from pages go. */
        val downloads: Downloads

        /**
         * The address or the title changed. Never called with the blank page a new session starts on.
         * The [title] is null while the page at a new address hasn't given one. Whether the user went to
         * the address, and not the page by itself, is told [byUser].
         */
        fun onPageChanged(
            tabId: String,
            url: String,
            title: String?,
            byUser: Boolean,
        )

        /** A tab went to a page. Returns whether that is remembered. */
        fun onVisited(
            tabId: String,
            url: String,
        ): Boolean

        /** Links to it are drawn as already followed. */
        fun wasVisited(url: String): Boolean

        /** Another app opened the tab. */
        fun isFromOutside(tabId: String): Boolean

        /** A link brought the user to the tab: from another app, or from a page. */
        fun cameByLink(tabId: String): Boolean

        /** The page isn't a tab yet, so nothing of it may stay on the phone. */
        fun isPeek(tabId: String): Boolean

        /** Links to other sites open apart from this tab, as in Firefox's own pinned tabs. */
        fun staysOnSite(tabId: String): Boolean

        /** The page's icon is known and [icon] returns it. */
        fun onPageIcon(
            tabId: String,
            iconUrl: String,
        )

        /** A page opens a link in a new tab or a peek. Returns it, already known to the owner, or null to refuse. */
        fun onPageOpens(
            openerId: String,
            url: String,
            where: Opening,
        ): Tab?

        /** Whether a link of the page can be opened [Opening.BESIDE] it. */
        fun hasRoomBeside(tabId: String): Boolean

        /** Whether the user wants to be offered to open links [Opening.OVER] the page. */
        val offersGlance: Boolean

        /**
         * The page is about to go to an address: because of the user ([byUser]) or by itself. When its
         * site only [redirected] it, the way began elsewhere. Returns whether the owner takes care of it instead.
         */
        fun onPageGoes(
            tabId: String,
            url: String,
            byUser: Boolean,
            redirected: Boolean,
        ): Boolean

        /** The page of a tab that only a page had opened closed itself (`window.close()`). */
        fun onPageCloses(tabId: String)

        /** A short message for the user. */
        fun onPageMessage(text: String)

        /** Whether a video that plays goes on in a small window when its tab leaves the screen. */
        val floatsVideo: Boolean

        /** The user, or an extension, wants to see this tab. */
        fun onTabWanted(tabId: String)

        /** The same for an extension, always in a new tab. */
        fun onExtensionOpens(
            url: String,
            inFront: Boolean,
        ): Tab?

        /**
         * An extension, whose own pages are all at [base], closes a tab. Gecko does the same with those
         * pages when the extension ends, for whatever reason, and doesn't tell which it was.
         */
        fun onExtensionCloses(
            tabId: String,
            base: String,
        )

        /** An extension is off or gone: its own pages, which are all at [base], don't work any more. It may have put them in place of a site. */
        fun onExtensionLeaves(base: String)
    }

    enum class Opening {
        FRONT,
        BEHIND,

        /** In a split with the page. */
        BESIDE,

        /** In Zen's Glance: not a tab yet. */
        OVER,
    }

    internal val runtime = Engine.runtime(context, settings)
    internal val questions = Questions()
    internal val phone = PhonePermissions(SystemClock::elapsedRealtime) { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }
    internal val writing = Turns()
    internal val states = PageStates(File(context.filesDir, "pages")) { !owner.isPeek(it) }
    val video = FloatingVideo(this) { VideoActivity.open(context) }
    private val icons = SiteIcons(context, runtime, owner::isPeek)
    private val linkTargets = LinkTargets(runtime, owner)
    private val sidewaysRoom = SidewaysRoom(runtime)
    private val main = Handler(Looper.getMainLooper())
    private var saving = false
    val extensions = Extensions(this)

    /** Live pages, the one shown last at the end. */
    private val live = LinkedHashMap<String, Page>()
    private var liveIds by mutableStateOf(emptySet<String>())

    /** The tabs on screen, and which of them is in use: the one touched last. */
    private var shown by mutableStateOf(emptyList<String>())
    private var active by mutableStateOf<String?>(null)

    /** Pages made while the owner opens a tab for a page or an extension: Gecko itself has to open one of them. */
    private var unopened: MutableList<Page>? = null

    /** What the page in use asks now, or an extension's window over it. Observable by Compose. */
    val question: Question?
        get() = questions.first(Extensions.POPUP) ?: questions.first(active)

    /** The logins offered for the form in use. Observable by Compose. */
    val loginQuestion: PromptQuestion?
        get() = questions.login(active)

    /** The user gave up the saved logins: what was offered so far is taken back too. */
    fun forgetLogins() = questions.dismissLogins()

    internal val all: Collection<Page> get() = live.values

    private fun page(tab: Tab): Page {
        live[tab.id]?.let { return it }
        val page = add(tab, tab.url)
        unopened?.add(page) ?: start(page)
        return page
    }

    /** Whether the tab is loaded now. Observable by Compose. */
    fun isLive(tabId: String): Boolean = tabId in liveIds

    fun isPlaying(tabId: String): Boolean = live[tabId]?.playing == true

    /**
     * Brings these tabs on screen and returns their pages, loaded or restored when they aren't live
     * yet. The address only matters then, and a saved history that ends elsewhere is ignored. The user
     * is in the [active] one. This starts loading: not for calling inside a composable.
     */
    fun show(
        tabs: List<Tab>,
        active: String?,
    ): List<Page> {
        val old = shown
        val ids = tabs.map { it.id }
        val same = ids == old && active == this.active
        // First of all, so that none of them is unloaded to make room for another one.
        shown = ids
        this.active = active
        val pages = tabs.map(::page)
        if (same) return pages
        (old - ids.toSet()).mapNotNull(live::get).forEach {
            // Before it is told that nobody looks at it: it could stop.
            if (it.playing && owner.floatsVideo) video.left(it)
            it.tellShown()
        }
        pages.forEach(video::cameBack)
        pages.sortedBy { it.tabId == active }.forEach { page ->
            live.remove(page.tabId)
            live[page.tabId] = page
            page.tellShown()
        }
        return pages
    }

    internal fun isShown(tabId: String): Boolean = tabId in shown

    internal fun isActive(tabId: String): Boolean = tabId == active

    /** Frees the page's memory, keeping its history: the tab isn't closed. Pages on screen stay. */
    fun unload(tabId: String) {
        if (tabId !in shown) live[tabId]?.let { drop(it) }
    }

    /** The same for all pages, also those on screen: none is there until [show] is called. */
    fun unloadAll() {
        shown = emptyList()
        active = null
        live.values.toList().forEach { drop(it) }
    }

    /** What sites keep on the phone is deleted, and [then] pages can be shown. */
    fun forgetSites(then: () -> Unit) {
        val clear = { SiteData.clear(runtime, SiteData.Kind.COOKIES, then) }
        if (live.isEmpty()) return clear()
        unloadAll()
        // Until they are really gone, they could write something back.
        main.postDelayed(clear, LAST_WORDS_MS)
    }

    /** The tab is one for computer pages now, or isn't any more. */
    fun showDesktop(
        tabId: String,
        on: Boolean,
    ) {
        live[tabId]?.showDesktop(on)
    }

    /** The tab was closed: forget everything about it. */
    fun close(tabId: String) {
        live[tabId]?.let { drop(it, keep = false) }
        states.delete(tabId)
    }

    /** The history of this live page isn't written from now on. */
    fun keepOffDisk(tabId: String) = states.delete(tabId)

    /** Forgets the histories of tabs that aren't among these. For the start of the app. */
    fun keepOnly(tabIds: Set<String>) = states.keepOnly(tabIds)

    /** A peek has become a tab: from now on it has a history on disk. */
    fun saveHistory(tabId: String) {
        live[tabId]?.save()
        icons.keep(tabId)
    }

    /** The site a live page was at before the one that is there now. */
    fun siteBefore(tabId: String): String? = live[tabId]?.siteBefore

    /** Writes page histories to disk; called when the app goes to the background. */
    fun save() = live.values.forEach(Page::save)

    /** Now and then while pages change: the app can also end without going to the background. */
    internal fun saveSoon() {
        if (saving) return
        saving = true
        main.postDelayed({
            saving = false
            live.values.forEach(Page::write)
        }, SAVE_MS)
    }

    /** A site icon, from memory or disk; null while unknown. Observable by Compose. */
    fun icon(iconUrl: String?): ImageBitmap? = iconUrl?.let(icons::get)

    /** Icons that came with the computer's tabs, as `data:` addresses. */
    fun learnIcons(pictures: Collection<String>) = icons.learn(pictures)

    /** A deleted container takes along what sites kept in it. Its tabs are gone already. */
    fun forgetContainer(id: String) = runtime.storageController.clearDataForSessionContext(id)

    private fun add(
        tab: Tab,
        url: String,
    ): Page {
        val page = Page(tab.id, url, tab.container, tab.desktop, this)
        live[tab.id] = page
        liveIds = live.keys.toSet()
        icons.listen(page)
        linkTargets.listen(page)
        sidewaysRoom.listen(page)
        extensions.listen(page)
        page.tellShown()
        leastNeeded(live.values.map { it.tabId to it.playing }, keep = shown.toSet() + tab.id + video.source?.tabId, max = MAX_LIVE).forEach(::unload)
        return page
    }

    private fun start(page: Page) {
        page.open()
        states.read(page.tabId, page::begin)
    }

    private fun drop(
        page: Page,
        keep: Boolean = true,
    ) {
        page.close(keep)
        extensions.closed(page.tabId)
        icons.closed(page.tabId)
        live.remove(page.tabId)
        liveIds = live.keys.toSet()
    }

    /** A new window for a page. Gecko opens the session it gets: that is how the two pages stay connected. */
    internal fun openWindow(
        opener: Page,
        url: String,
    ): GeckoSession? {
        val page = newPage(opener, url, Opening.FRONT) ?: return null
        if (page.session.isOpen) return null
        // What one container knows isn't for another one, so these two can't be connected.
        if (page.container != opener.container) {
            page.open()
            page.beginFrom(opener)
            return null
        }
        page.leaveToGecko(opener)
        return page.session
    }

    /** The same for an extension. */
    internal fun openForExtension(
        url: String,
        inFront: Boolean,
    ): GeckoSession? {
        val page = newPage(url) { owner.onExtensionOpens(url, inFront) } ?: return null
        if (page.session.isOpen) return null
        page.leaveToGecko(null)
        return page.session
    }

    /** Opens a link of a page in a new tab. */
    internal fun openLink(
        opener: Page,
        url: String,
        where: Opening,
    ) {
        val page = newPage(opener, url, where) ?: return
        page.open()
        page.beginFrom(opener)
    }

    /** The page of a new tab for an address in another page. It hasn't begun to load. */
    private fun newPage(
        opener: Page,
        url: String,
        where: Opening,
    ): Page? = newPage(url) { owner.onPageOpens(opener.tabId, url, where) }

    /** The page of the tab that [open] makes. */
    private fun newPage(
        url: String,
        open: () -> Tab?,
    ): Page? {
        val made = mutableListOf<Page>()
        unopened = made
        val tab =
            try {
                open()
            } finally {
                unopened = null
            }
        made.filter { it.tabId != tab?.id }.forEach(::start)
        return tab?.let { live[it.id] ?: add(it, url) }
    }

    /** Android took the page's process. It isn't closed: it comes back by itself when it is needed again. */
    internal fun killed(page: Page) {
        // Gecko tells the same about a page that crashed.
        if (page.justCameBack) return crashed(page)
        if (page.tabId in shown) page.comeBack() else drop(page)
    }

    /** Not reloaded by itself while the user looks at it: the same page could crash again, forever. */
    internal fun crashed(page: Page) {
        if (page.tabId !in shown) return drop(page)
        page.comeBack(now = false)
        if (page.visible) say(R.string.pages_crashed)
    }

    /** Pages that weren't let into it before the user answered are loaded again. */
    internal fun localNetworkAllowed() = live.values.forEach(Page::localNetworkAllowed)

    /** Once, when the first file comes: Android asks whether its progress may be shown while the user is elsewhere. */
    internal fun askToNotify(tabId: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || !owner.downloads.mayAskToNotify) return
        phone.need(listOf(Manifest.permission.POST_NOTIFICATIONS), tabId) { if (it != null) owner.downloads.mayAskToNotify = false }
    }

    /** After Gecko has the answer it waits for now. */
    internal fun later(action: () -> Unit) {
        main.post(action)
    }

    internal fun say(
        @StringRes text: Int,
    ) = owner.onPageMessage(context.getString(text))

    private companion object {
        const val MAX_LIVE = 8
        const val SAVE_MS = 10_000L
    }
}

/**
 * Which pages to unload so that at most [max] are left. The [pages] come as tab id and whether it plays
 * something, the one shown longest ago first; silent ones go before those that play.
 */
internal fun leastNeeded(
    pages: List<Pair<String, Boolean>>,
    keep: Set<String?>,
    max: Int,
): List<String> =
    pages
        .filter { (id) -> id !in keep }
        .sortedBy { (_, playing) -> playing }
        .take((pages.size - max).coerceAtLeast(0))
        .map { (id) -> id }
