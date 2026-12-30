package dev.zenmobile.browser

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import dev.zenmobile.browser.model.BrowserState
import dev.zenmobile.browser.model.MAX_PANES
import dev.zenmobile.browser.model.Patterns
import dev.zenmobile.browser.model.Peek
import dev.zenmobile.browser.model.Place
import dev.zenmobile.browser.model.Routing
import dev.zenmobile.browser.model.Side
import dev.zenmobile.browser.model.Space
import dev.zenmobile.browser.model.StateStore
import dev.zenmobile.browser.model.Tab
import dev.zenmobile.browser.model.canShow
import dev.zenmobile.browser.model.closeTab
import dev.zenmobile.browser.model.containersInUse
import dev.zenmobile.browser.model.edit
import dev.zenmobile.browser.model.editTab
import dev.zenmobile.browser.model.elsewhere
import dev.zenmobile.browser.model.following
import dev.zenmobile.browser.model.hasRoomBeside
import dev.zenmobile.browser.model.inUse
import dev.zenmobile.browser.model.leadsAway
import dev.zenmobile.browser.model.leave
import dev.zenmobile.browser.model.move
import dev.zenmobile.browser.model.onScreen
import dev.zenmobile.browser.model.openPeek
import dev.zenmobile.browser.model.openTab
import dev.zenmobile.browser.model.over
import dev.zenmobile.browser.model.remembering
import dev.zenmobile.browser.model.routedContainer
import dev.zenmobile.browser.model.selectNothing
import dev.zenmobile.browser.model.selectTab
import dev.zenmobile.browser.model.sendHome
import dev.zenmobile.browser.model.showIn
import dev.zenmobile.browser.model.splitOf
import dev.zenmobile.browser.model.splitWith
import dev.zenmobile.browser.model.staysOnSite
import dev.zenmobile.browser.model.withLittle
import dev.zenmobile.browser.pages.Download
import dev.zenmobile.browser.pages.Downloads
import dev.zenmobile.browser.pages.Links
import dev.zenmobile.browser.pages.LoginStorage
import dev.zenmobile.browser.pages.Page
import dev.zenmobile.browser.pages.Pages
import dev.zenmobile.browser.search.PhoneHistory
import dev.zenmobile.browser.settings.Settings
import dev.zenmobile.browser.sync.ComputerSync
import dev.zenmobile.browser.sync.Known
import dev.zenmobile.browser.sync.MozillaAccount
import dev.zenmobile.browser.sync.RecordStore
import dev.zenmobile.browser.sync.SyncProblem
import dev.zenmobile.browser.sync.Taken
import dev.zenmobile.browser.sync.ToSend
import dev.zenmobile.browser.sync.replacedBy
import dev.zenmobile.browser.sync.take
import dev.zenmobile.browser.sync.toSend
import dev.zenmobile.browser.sync.wrote
import dev.zenmobile.browser.ui.Icons
import dev.zenmobile.browser.ui.SavedPages
import dev.zenmobile.browser.ui.problemText
import dev.zenmobile.browser.ui.summaryText
import dev.zenmobile.sync.ZenSnapshot
import dev.zenmobile.sync.ZenTab
import dev.zenmobile.sync.ZenView
import dev.zenmobile.sync.ZenWire
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/**
 * A short note over the page; with [undo] it offers to take the last removal back, with a [file] to open that.
 * One with an [icon] only confirms what the user has just done, so it doesn't stay for long.
 */
class Message(
    val text: String,
    val undo: Boolean = false,
    val file: Download? = null,
    val icon: ImageVector? = null,
)

/** What becomes of a tab when an extension's page in it ends. */
internal sealed interface PageEnd {
    /** The site the page had taken the place of comes back. */
    data class Site(val url: String) : PageEnd

    /** The computer has the tab too, and closing it would close it there. */
    data object Stays : PageEnd

    /** There was nothing but the page. */
    data object Closes : PageEnd

    companion object {
        /** From where the tab was going or was before, the likeliest first. */
        fun of(
            before: List<String?>,
            onComputer: Boolean,
        ): PageEnd = before.firstOrNull { it != null && Links.isWeb(it) }?.let(::Site) ?: if (onComputer) Stays else Closes
    }
}

/** The browser itself: its state, its live pages and saving. One per process, main thread only. */
class Browser private constructor(
    context: Context,
    returning: Boolean,
) : Pages.Owner {
    val settings = Settings(context.getSharedPreferences("settings", Context.MODE_PRIVATE))
    private val store = StateStore(File(context.filesDir, "state.json"))
    private val writer = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val save = Runnable { startSaving() }
    private val saved = store.read()

    var state by mutableStateOf((saved ?: BrowserState.initial()).let { if (returning) it else it.started() })
        private set

    /** The page in use; null in an empty workspace. */
    var page by mutableStateOf<Page?>(null)
        private set

    /** The pages on screen: [page] and, in a split, those beside it. */
    var panes by mutableStateOf(emptyList<Page>())
        private set

    /** Pages that aren't tabs yet: only here, neither in [state] nor on disk. The later ones are over the earlier ones. */
    private var peeks by mutableStateOf(emptyList<Peek>())

    /** The one over the tab on screen, if any: then it is in use, not [page]. */
    val peek: Peek? get() = peeks.over(state.selectedTab?.id)

    var peekPage by mutableStateOf<Page?>(null)
        private set

    var message by mutableStateOf<Message?>(null)
        private set

    override val downloads = Downloads(context.applicationContext, settings) { text, file -> tell(Message(text, file = file)) }
    val pages = Pages(context.applicationContext, settings.engine, this)

    private val computer = Computer(RecordStore(File(context.filesDir, "computer.json")))

    /** Keeps the phone and Zen on the computer alike. */
    val sync = ComputerSync(context.applicationContext, MozillaAccount(context.applicationContext), computer)

    /** Where the user has been on this phone. */
    val history = PhoneHistory(File(context.filesDir, "history.json"), writer, { main.post(it) })

    /** What the user wants to be offered while typing an address. */
    val savedPages by derivedStateOf {
        SavedPages(
            bookmarks = sync.bookmarks.saved?.items?.values.orEmpty().takeIf { settings.search.suggestBookmarks }.orEmpty(),
            history = if (settings.search.suggestHistory) history.pages.values + sync.history.saved?.items?.values.orEmpty() else emptyList(),
        )
    }

    /** Which tab's page opened which tab, by the id of the new one. */
    private val openers = mutableMapOf<String, String>()

    /** Tabs and peeks opened by other apps. */
    private val outside = mutableSetOf<String>()

    private val patterns = Patterns()

    /** Tabs whose pages went by themselves where a rule sent it elsewhere. Once is enough: such a page could open tabs without end. */
    private val sentAway = mutableSetOf<String>()

    /** How many times another app has opened something here. */
    var arrivals by mutableIntStateOf(0)
        private set

    /**
     * The tab on screen when it is at its first page and what opened it is still there, a page or
     * another app: going back means closing it, if the user wants so. Observable by Compose.
     */
    val returning: String?
        get() {
            if (!settings.closeOnBack) return null
            val tab = state.selectedTab?.id ?: return null
            val leads = isFromOutside(tab) || openers[tab] in state.tabs
            return tab.takeIf { leads && state.positionOf(tab)?.place is Place.Open && page?.atStart == true }
        }

    /** What a page said while the undo was on offer. */
    private var waiting: Message? = null

    /** The state before the last removal, while it can still be undone. */
    private var beforeRemoval: BrowserState? = null

    /** What sites have kept is being deleted: until then no page may see it. */
    private var forgetting = false

    init {
        pages.runtime.autocompleteStorageDelegate = LoginStorage(sync.logins)
        sync.logins.onForgotten = pages::forgetLogins
        // Without a readable state it isn't known what is no longer needed.
        if (saved != null) pages.keepOnly(saved.tabs.keys)
        if (returning) showSelected() else forgetSites()
    }

    /** The user has closed the browser and opened it again, while the process lived on. */
    private fun startAgain() {
        dropPeeks { true }
        forgetSites()
    }

    /** Shows pages without what sites had kept before the browser was closed, if the user wants so. */
    private fun forgetSites() {
        // Once more would take from pages that are shown by then.
        if (forgetting) return
        if (!settings.clearOnClose) return showSelected()
        forgetting = true
        panes = emptyList()
        page = null
        peekPage = null
        pages.forgetSites {
            forgetting = false
            showSelected()
        }
    }

    /** How it is when the browser is started anew. */
    private fun BrowserState.started(): BrowserState {
        val home = if (settings.pinnedStartAtHome) sendHome() else this
        return if (settings.continueWhereLeft) home else home.selectNothing()
    }

    /** Changes what is open. Tabs that disappear are closed; that can be undone until the next change. */
    fun update(change: BrowserState.() -> BrowserState) {
        val old = state
        val new = old.change()
        if (new == old) return
        forgetRemoved()
        state = (if (sync.signedIn || computer.met) new.remembering(old) else new).inUse()
        val removed = old.tabs.keys - new.tabs.keys
        if (removed.isNotEmpty()) {
            beforeRemoval = old
            message = Message(if (removed.size == 1) tr("Tab closed", "Skirtukas uždarytas") else tr("Tabs closed: ${removed.size}", "Uždaryta skirtukų: ${removed.size}"), undo = true)
        }
        showSelected()
        // Unloaded only now: a page on screen can't be.
        removed.forEach(pages::unload)
        saveSoon()
        sync.changed()
    }

    fun undoRemoval() {
        val before = beforeRemoval ?: return
        beforeRemoval = null
        message = waiting.also { waiting = null }
        // Pages kept loading meanwhile.
        keepingLittle { state = before.copy(tabs = before.tabs + state.tabs.filterKeys { it in before.tabs }) }
        saveSoon()
        computer.takeLater()
    }

    fun dismissMessage(shown: Message) {
        if (message !== shown) return
        forgetRemoved()
        if (message === shown) message = null
    }

    /** Opens an address in a new tab, of the current workspace if no rule names another one. */
    fun open(url: String) {
        val there = state.space(destination(url)) ?: state.currentSpace
        val away = there.id != state.currentSpaceId
        update { openTab(Tab(BrowserState.newId(), url), there.id) }
        if (away) onPageMessage(openedIn(there))
    }

    /** The same for another app, over whatever is on screen: in Little Zen, if the user wants so. */
    fun openFromOutside(url: String) {
        val tab = Tab(BrowserState.newId(), url)
        val destination = destination(url, fromOutside = true)
        outside += tab.id
        arrivals++
        pages.extensions.closePopup()
        if (destination == Routing.LITTLE) {
            leaveFullscreen()
            peeks = peeks.withLittle(tab.copy(container = state.currentSpace.container), state.selectedTab?.id)
            return showSelected()
        }
        update { openTab(tab, (space(destination) ?: currentSpace).id, after = aside) }
    }

    /** What a link from another app is opened after; null is on top. */
    private val aside: String? get() = state.selectedTab?.id?.takeIf { settings.outsideAfterActive }

    private fun destination(
        url: String,
        fromOutside: Boolean = false,
    ): String = settings.routing.destination(url, patterns, fromOutside)

    private fun openedIn(space: Space) = tr("Opened in the “${space.name}” space", "Atidaryta erdvėje „${space.name}“")

    /** Closes a page that isn't a tab yet. Returns whether the user came for it from another app, to which they go back now. */
    fun closePeek(id: String): Boolean {
        val peek = peeks.firstOrNull { it.tab.id == id } ?: return false
        dropPeeks { it == peek }
        return peek.leadsBack
    }

    /** Makes it a tab: in a workspace of the user's choice, or [beside] the tab it is over. Its page goes on as it is. */
    fun keepPeek(
        id: String,
        spaceId: String? = null,
        beside: Boolean = false,
    ) {
        val peek = peeks.firstOrNull { it.tab.id == id } ?: return
        if (beside && !hasRoomBeside(peek.over.orEmpty())) return onPageMessage(NO_ROOM)
        peeks = peeks - peek
        outside -= id
        if (peek.little) {
            val after = aside
            update { openPeek(peek, spaceId ?: currentSpaceId, after) }
        } else {
            peek.over?.let { openers[id] = it }
            update { openPeek(peek, (peek.over?.let(::spaceOf) ?: currentSpace).id, beside = beside) }
        }
        pages.saveHistory(id)
        // While it was only looked at, that wasn't remembered.
        val tab = state.tabs[id] ?: return
        if (onVisited(id, tab.url)) history.named(tab.url, tab.title)
    }

    /** Ends pages that aren't tabs yet. Nothing is left of them. */
    private fun dropPeeks(which: (Peek) -> Boolean) {
        val gone = peeks.filter(which)
        if (gone.isEmpty()) return
        peeks = peeks - gone.toSet()
        showSelected()
        gone.forEach {
            outside -= it.tab.id
            pages.close(it.tab.id)
        }
    }

    /** What comes over the page has to be seen. */
    private fun leaveFullscreen() {
        page?.takeIf { it.fullscreen }?.exitFullscreen()
    }

    override fun isFromOutside(tabId: String): Boolean = tabId in outside

    override fun cameByLink(tabId: String): Boolean = tabId in outside || tabId in openers

    /** Shows a tab beside another one, or beside everything on screen. */
    fun split(
        tabId: String,
        beside: String? = null,
        side: Side? = null,
    ) {
        val there = beside ?: state.selectedTab?.id ?: return
        if (state.hasRoomBeside(there)) update { splitWith(tabId, there, side, whole = beside == null) } else onPageMessage(NO_ROOM)
    }

    /** Opens the same page once more, in a [container] or without any. */
    fun duplicate(
        tab: Tab,
        container: String? = tab.container,
    ) = update {
        // As in Zen, only when it is clear which workspace is the container's.
        val own = if (settings.containersInOwnSpace && container != null) spaces.singleOrNull { it.container == container } else null
        openTab(tab.copy(id = BrowserState.newId(), homeUrl = null, unsent = null), own?.id ?: currentSpaceId, after = tab.id, container = container)
    }

    /** Asks sites for the pages they give to a computer, or to a phone again. It stays so for the tab. */
    fun showDesktop(
        tab: Tab,
        on: Boolean,
    ) {
        update { editTab(tab.id) { it.copy(desktop = on) } }
        pages.showDesktop(tab.id, on)
        // Many sites look much the same either way, and the others take a while to load.
        tell(if (on) Message(tr("Switched to the desktop version", "Perjungta į kompiuterio versiją"), icon = Icons.Computer) else Message(tr("Switched to the mobile version", "Perjungta į mobilią versiją"), icon = Icons.Phone))
    }

    /**
     * Opens an address in a new tab beside another one: in its workspace's container, or as a [link] in
     * that of the page. Returns the new tab, or null when there is no room.
     */
    fun openBeside(
        url: String,
        beside: String,
        side: Side? = null,
        link: Boolean = false,
    ): Tab? {
        if (!state.hasRoomBeside(beside)) {
            onPageMessage(NO_ROOM)
            return null
        }
        val tab = Tab(BrowserState.newId(), url, desktop = link && state.tabs[beside]?.desktop == true)
        val space = state.spaceOf(beside) ?: state.currentSpace
        val container = if (link) state.tabs[beside]?.container else space.container
        openers[tab.id] = beside
        update { openTab(tab, space.id, after = beside, select = false, container = container).splitWith(tab.id, beside, side) }
        return state.tabs[tab.id]
    }

    /** Closes a tab. If a page opened it, that page is shown again. */
    fun close(tabId: String) = update { closeTab(tabId, next = openers[tabId], lastUsed = settings.lastUsedAfterClosing) }

    /** Closes the tab in use: the user goes back to the page that opened it, even if a rule sent them here from another workspace. */
    fun goBackFrom(tabId: String) =
        update {
            val opener = openers[tabId]
            val left = closeTab(tabId, next = opener, lastUsed = settings.lastUsedAfterClosing)
            if (opener == null || canShow(currentSpace, opener)) left else left.selectTab(opener)
        }

    /** Goes to an address in the tab on screen, or in a new one when there is none or a rule wants the address elsewhere. */
    fun go(url: String) {
        val page = page
        if (page == null || state.elsewhere(page.tabId, url, destination(url)) != null) open(url) else page.load(url)
    }

    /** Returns a pinned tab, with those it is split with, to its own address and frees its memory. */
    fun resetPinned(tabId: String) = unload(tabId) { sendHome(it) }

    /** Only frees the memory: the tab, with those it is split with, stays at the page it was at. */
    fun putToSleep(tabId: String) {
        unload(tabId) { this }
        tell(Message(tr("Unloaded", "Užmigdyta"), icon = Icons.Sleep))
    }

    private fun unload(
        tabId: String,
        change: BrowserState.(together: List<String>) -> BrowserState,
    ) {
        val together = state.splitOf(tabId)?.tabs ?: listOf(tabId)
        update { change(together).leave(together, pages::isLive) }
        together.forEach(pages::unload)
    }

    /** Called when the app leaves the screen: Android may end the process any time after. */
    fun saveNow() {
        pages.save()
        main.removeCallbacks(save)
        startSaving()
        history.save(now = true)
        try {
            // One after another: the tabs, then the history.
            writer.submit {}.get(2, TimeUnit.SECONDS)
        } catch (_: TimeoutException) {
            // Slow storage: it is still being written, but the screen can't wait longer.
        }
    }

    /** Tells [then], on the main thread, whether everything is saved. */
    private fun startSaving(then: (Boolean) -> Unit = {}) {
        // The page for signing in is of no use after a restart.
        val current = computer.signInTab?.let(state::closeTab) ?: state
        val known = computer.known
        writer.submit {
            // In this order: a change of the computer's that seems new again does no harm, a forgotten one would.
            val done = store.write(current) && computer.write(known)
            main.post {
                if (!done) onPageMessage(tr("Couldn't save your tabs. Is there room on the phone?", "Nepavyko išsaugoti skirtukų. Ar telefone yra vietos?"))
                then(done)
            }
        }
        // After the tabs: it takes longer, and isn't missed as much.
        history.save(now = false)
    }

    private fun saveSoon() {
        main.removeCallbacks(save)
        main.postDelayed(save, 1_000)
    }

    private fun forgetRemoved() {
        val before = beforeRemoval ?: return
        beforeRemoval = null
        if (message?.undo == true) message = waiting.also { waiting = null }
        val removed = before.tabs.keys - state.tabs.keys
        forgetPages(removed)
        if (computer.signInTab in removed) {
            computer.signInTab = null
            sync.cancelSignIn()
        }
        computer.takeLater()
        sync.changed()
    }

    private fun forgetPages(tabIds: Set<String>) {
        openers.entries.removeAll { (tab, opener) -> tab in tabIds || opener in tabIds }
        outside -= tabIds
        sentAway -= tabIds
        tabIds.forEach(pages::close)
        dropPeeks { it.over in tabIds && it.over !in state.tabs }
    }

    private fun showSelected() {
        if (forgetting) return
        val selected = state.selectedTab?.id
        val over = peek?.tab
        val shown = pages.show(state.onScreen.map(state.tabs::getValue) + listOfNotNull(over), over?.id ?: selected)
        panes = shown.filter { it.tabId != over?.id }
        page = panes.firstOrNull { it.tabId == selected }
        peekPage = shown.firstOrNull { it.tabId == over?.id }
    }

    // What pages report. Doesn't go through update(): a title change must not take the undo away.

    override fun onPageChanged(
        tabId: String,
        url: String,
        title: String?,
        byUser: Boolean,
    ) {
        if (!title.isNullOrBlank() && !isPeek(tabId)) history.named(url, title)
        edit(tabId) { it.at(url, title, byUser) }
    }

    override fun onVisited(
        tabId: String,
        url: String,
    ): Boolean {
        if (!settings.search.rememberHistory || isPeek(tabId) || tabId == computer.signInTab || !history.visited(url)) return false
        saveSoon()
        return true
    }

    override fun wasVisited(url: String): Boolean = url in history.pages

    override fun onPageIcon(
        tabId: String,
        iconUrl: String,
    ) = edit(tabId) { it.copy(iconUrl = iconUrl) }

    private fun edit(
        tabId: String,
        change: (Tab) -> Tab,
    ) {
        if (isPeek(tabId)) {
            peeks = peeks.edit(tabId, change)
            return
        }
        val new = state.editTab(tabId, change)
        if (new == state) return
        state = new
        saveSoon()
    }

    override fun onPageOpens(
        openerId: String,
        url: String,
        where: Pages.Opening,
    ): Tab? {
        val from = peeks.firstOrNull { it.tab.id == openerId }
        val opener = from?.tab ?: state.tabs[openerId] ?: return null
        if (where == Pages.Opening.BESIDE) return openBeside(url, openerId, link = true)
        // Only the page in use may bring something to the front.
        val inUse = (peek?.tab ?: state.selectedTab)?.id == openerId
        val routed = if (openerId == computer.signInTab) null else state.space(destination(url))
        val over =
            when (where) {
                Pages.Opening.OVER -> true
                // What a rule says about the address comes before what the page is.
                Pages.Opening.FRONT -> from != null || (inUse && routed == null && goesOver(opener, url))
                else -> false
            }
        // The user goes on being who they are on the page.
        val tab = Tab(BrowserState.newId(), url, container = opener.container, desktop = opener.desktop)
        if (over) {
            if (!inUse) return null
            leaveFullscreen()
            peeks = peeks + Peek(tab, state.selectedTab?.id, little = from?.little == true)
            showSelected()
            return tab
        }
        val parent = if (from == null) openerId else from.over
        val space = parent?.let(state::spaceOf) ?: state.currentSpace
        val there = routed ?: space
        val select = from == null && inUse && (where == Pages.Opening.FRONT || settings.showNewTabs)
        if (parent != null) openers[tab.id] = parent
        update {
            val container = if (routed == null) tab.container else routedContainer(tab.container, routed)
            val opened = openTab(tab, there.id, after = parent, select = select, container = container)
            if (routed == null) opened else opened.showIn(tab.id, there.id, now = select)
        }
        if (there.id != space.id) onPageMessage(openedIn(there)) else if (!select) onPageMessage(tr("Opened in the background", "Atidaryta fone"))
        return state.tabs[tab.id]
    }

    /** Whether a link of a tab that stays on its site opens over it. */
    private fun goesOver(
        from: Tab,
        url: String,
    ): Boolean = settings.glanceOtherSites && state.staysOnSite(from.id) && leadsAway(from.url, url)

    override fun hasRoomBeside(tabId: String): Boolean = state.hasRoomBeside(tabId)

    override val offersGlance: Boolean get() = settings.glanceInMenu

    override fun isPeek(tabId: String): Boolean = peeks.any { it.tab.id == tabId }

    override fun staysOnSite(tabId: String): Boolean = state.staysOnSite(tabId)

    override fun onPageGoes(
        tabId: String,
        url: String,
        byUser: Boolean,
        redirected: Boolean,
    ): Boolean {
        if (tabId == computer.signInTab) return sync.takesAnswer(url)
        if (redirected || !Links.isWeb(url)) return false
        val there = state.elsewhere(tabId, url, destination(url)) ?: return false
        if (byUser) sentAway -= tabId else if (!sentAway.add(tabId)) return false
        // Gecko waits for the answer: nothing can be opened or closed until it has it.
        if (state.tabs.getValue(tabId).url == "about:blank") {
            main.post { moveAway(tabId, there.id) }
            return false
        }
        main.post { openAway(tabId, url, there.id) }
        return true
    }

    /** A new tab goes along with its page to the workspace a rule names. */
    private fun moveAway(
        tabId: String,
        spaceId: String,
    ) {
        val there = state.space(spaceId) ?: return
        if (tabId !in state.tabs) return
        val inUse = state.selectedTab?.id == tabId
        val next = openers[tabId]
        update {
            // The workspace it leaves goes back to the page it was opened from.
            val left = if (inUse && next != null && canShow(currentSpace, next)) selectTab(next) else this
            left.move(tabId, Place.Open(spaceId), 0).showIn(tabId, spaceId, now = inUse)
        }
        onPageMessage(openedIn(there))
    }

    /** The page stays, and a rule sends the address it was going to into another workspace. */
    private fun openAway(
        from: String,
        url: String,
        spaceId: String,
    ) {
        val there = state.space(spaceId) ?: return
        val tab = Tab(BrowserState.newId(), url, desktop = state.tabs[from]?.desktop == true)
        val inUse = peek == null && state.selectedTab?.id == from
        if (from in state.tabs) openers[tab.id] = from
        // The page there may send the user back by itself, and so on without end.
        if (from in sentAway) sentAway += tab.id
        update { openTab(tab, there.id, select = false).showIn(tab.id, there.id, now = inUse) }
        onPageMessage(openedIn(there))
    }

    override fun onPageCloses(tabId: String) = if (isPeek(tabId)) dropPeeks { it.tab.id == tabId } else keepingLittle { if (state.selectedTab?.id == tabId) goBackFrom(tabId) else close(tabId) }

    /** Little Zen stays in front of the user when the tab under it goes away without them. */
    private fun keepingLittle(change: () -> Unit) {
        val under = state.selectedTab?.id
        change()
        peeks = peeks.following(under, state.selectedTab?.id)
        showSelected()
    }

    override fun onPageMessage(text: String) = tell(Message(text))

    /** The undo stays as long as it is on offer. */
    private fun tell(new: Message) {
        if (message?.undo == true) waiting = new else message = new
    }

    override val floatsVideo: Boolean get() = settings.floatFromTab

    override fun onTabWanted(tabId: String) {
        val peek = peeks.firstOrNull { it.tab.id == tabId }
        // It would be under what was opened over it.
        if (peek == null) dropPeeks { it.over == tabId && !it.little }
        // A peek is seen where it was opened.
        update { selectTab(if (peek == null) tabId else peek.over) }
    }

    override fun onExtensionOpens(
        url: String,
        inFront: Boolean,
    ): Tab? {
        val tab = Tab(BrowserState.newId(), url)
        val routed = state.space(destination(url))
        val away = routed != null && routed.id != state.currentSpaceId
        update {
            if (routed == null) {
                openTab(tab, select = inFront, container = null)
            } else {
                openTab(tab, routed.id, select = inFront, container = routedContainer(null, routed)).showIn(tab.id, routed.id, now = inFront)
            }
        }
        if (routed != null && away) onPageMessage(openedIn(routed))
        return state.tabs[tab.id]
    }

    override fun onExtensionCloses(
        tabId: String,
        base: String,
    ) {
        val tab = state.tabs[tabId]?.takeIf { it.url.startsWith(base) } ?: return onPageCloses(tabId)
        when (val end = endOf(tab)) {
            is PageEnd.Site -> bringBack(mapOf(tabId to end.url))
            PageEnd.Stays -> Unit
            PageEnd.Closes -> onPageCloses(tabId)
        }
    }

    override fun onExtensionLeaves(base: String) {
        dropPeeks { it.tab.url.startsWith(base) }
        val ends = state.tabs.values.filter { it.url.startsWith(base) }.associate { it.id to endOf(it) }
        bringBack(ends.mapNotNull { (id, end) -> (end as? PageEnd.Site)?.let { id to it.url } }.toMap())
        val own = ends.filterValues { it == PageEnd.Closes }.keys
        if (own.isNotEmpty()) update { own.fold(this) { left, id -> left.closeTab(id) } }
    }

    private fun endOf(tab: Tab): PageEnd = PageEnd.of(listOf(tab.unsent, tab.homeUrl, computer.addressOf(tab.id), pages.siteBefore(tab.id)), computer.has(tab.id))

    /** Shows sites in these tabs again, by the tab's id. */
    private fun bringBack(sites: Map<String, String>) {
        if (sites.isEmpty()) return
        state = sites.entries.fold(state) { state, (id, url) -> state.editTab(id) { it.at(url, null) } }
        sites.keys.forEach(pages::close)
        showSelected()
        saveSoon()
    }

    /** Takes over what comes from Zen on the computer. */
    private inner class Computer(private val store: RecordStore) : ComputerSync.Owner {
        /** The tab with the page for signing in. */
        var signInTab: String? = null

        /** What is on disk. Of the writer's thread. */
        private var written: Known? = null

        /** Read behind the screen: it isn't needed at once. */
        private val stored = writer.submit(Callable { store.read().also { written = it } })

        /** What the phone has already taken over; null while it wasn't needed. */
        var known: Known? = null
            private set

        /** What the computer had when it was last asked. */
        private var seen: ZenSnapshot? = null

        /** Whether [seen] still has to be taken over. */
        private var waits = false

        /** Something here may have come from the computer. */
        val met: Boolean get() = (known ?: stored.get()).records.isNotEmpty()

        /** Whether it knows the tab: closed here, it would be closed there too. */
        fun has(tabId: String): Boolean = tabId in (known ?: stored.get()).records

        /** Where the tab was on the computer when it was last asked. */
        fun addressOf(tabId: String): String? = ((known ?: stored.get()).records[tabId]?.let(ZenWire::decode) as? ZenTab)?.url

        /** On the writer's thread. Returns whether it is on disk now. */
        fun write(known: Known?): Boolean {
            if (known == null || known === written) return true
            return store.write(known).also { if (it) written = known }
        }

        override fun onComputerSeen(snapshot: ZenSnapshot) {
            seen = snapshot
            waits = true
            take()
        }

        /** Tabs that were in use when the computer changed or closed them may be free by now. */
        override fun onComputerSame() {
            val known = known ?: return
            val seen = seen ?: return
            val used = state.containersInUse
            val left =
                known.late.isNotEmpty() ||
                    seen.tombstones.any { (it in state.tabs && it in known.records) || (it in known.containers && it !in used) } ||
                    seen.records.any { it is ZenTab && state.tabs[it.id]?.run { container != it.containerGuid } == true }
            if (left) waits = true
            take()
        }

        fun takeLater() {
            if (waits) main.post(::take)
        }

        private fun take() {
            // Taking a removal back would also take back what came after it.
            if (!waits || beforeRemoval != null) return
            val now = seen ?: return
            waits = false
            val before = known ?: stored.get()
            pages.learnIcons(now.records.filterIsInstance<ZenTab>().mapNotNull { it.icon }.filter { it.startsWith("data:image/") }.toSet())
            show(state.take(before, now, pages::isPlaying))
            if (before.records.isEmpty() && now.records.isNotEmpty()) onPageMessage(tr("From the computer: ${summaryText(now.summary())}", "Iš kompiuterio: ${summaryText(now.summary())}"))
        }

        private fun show(taken: Taken) {
            val old = state
            known = taken.known
            state = taken.state
            peeks = peeks.following(old.selectedTab?.id, state.selectedTab?.id)
            // Closed, or sent elsewhere: then what the tab had before is not wanted either.
            forgetPages(
                old.tabs.keys.filterTo(mutableSetOf()) {
                    val (was, now) = old.tabs[it] to state.tabs[it]
                    was?.url != now?.url || was?.container != now?.container
                },
            )
            // Sites are to forget the user there: no page may stay.
            dropPeeks { it.tab.container in taken.dropped }
            taken.dropped.forEach(pages::forgetContainer)
            showSelected()
            saveSoon()
        }

        override fun settle() {
            forgetRemoved()
            take()
        }

        override fun changes(
            view: ZenView,
            openTabs: Boolean,
            splits: Boolean,
        ): ToSend? {
            // What is still to be undone or taken over isn't settled yet.
            val known = known?.takeIf { !waits && beforeRemoval == null } ?: return null
            return state.toSend(known, view, openTabs, except = setOfNotNull(signInTab), splits)
        }

        /** If the app is stopped before the answer comes, this is how it is understood later. */
        override fun onSending(
            changes: ToSend,
            records: Map<String, JSONObject>,
            then: (saved: Boolean) -> Unit,
        ) {
            state = changes.state
            known = known?.copy(sent = records)
            startSaving(then)
        }

        override fun onSent(
            records: Map<String, JSONObject>,
            now: ZenSnapshot,
        ) {
            known = known?.wrote(records)?.copy(sent = emptyMap())
            seen = now
            state = state.wrote(records)
            beforeRemoval = beforeRemoval?.wrote(records)
            saveSoon()
        }

        override fun onReplace(
            now: ZenSnapshot,
            then: (saved: Boolean) -> Unit,
        ) {
            forgetRemoved()
            waits = false
            show(state.replacedBy(now))
            startSaving(then)
        }

        override fun onSignInPage(url: String) {
            signInTab?.let(::drop)
            val tab = Tab(BrowserState.newId(), url)
            state.selectedTab?.let { openers[tab.id] = it.id }
            signInTab = tab.id
            update { openTab(tab) }
            pages.keepOffDisk(tab.id)
        }

        override fun onSignInOver(signedIn: Boolean) {
            signInTab?.let(::drop)
            signInTab = null
            if (signedIn) forgetAccount() else onPageMessage(problemText(sync.problem ?: SyncProblem.OTHER, signedIn = false))
        }

        override fun onSignedOut() {
            // What is known of the computer stays: signing in again goes on from there.
            seen = null
            waits = false
            forgetAccount()
            signInTab?.let(::drop)
            signInTab = null
        }

        /** The next account may be another one. */
        private fun forgetAccount() {
            known = (known ?: stored.get()).copy(containers = emptySet())
            saveSoon()
        }

        /** Closes a tab the user hasn't opened, so there is nothing to undo. */
        private fun drop(tabId: String) {
            forgetRemoved()
            keepingLittle { state = state.closeTab(tabId, next = openers[tabId]) }
            forgetPages(setOf(tabId))
            saveSoon()
        }
    }

    companion object {
        private val NO_ROOM: String
            get() = tr("No more than $MAX_PANES tabs fit side by side", "Greta telpa ne daugiau kaip $MAX_PANES skirtukai")
        private var instance: Browser? = null

        /** Null while nothing has started it in this process. */
        val running: Browser? get() = instance

        /** Android may end the process of an app that isn't on screen: then the user is [returning], not starting anew. */
        fun get(
            context: Context,
            returning: Boolean,
        ): Browser =
            // The process may outlive the browser the user has closed.
            instance?.also { if (!returning) it.startAgain() } ?: Browser(context, returning).also { instance = it }
    }
}
