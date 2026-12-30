package dev.zenmobile.browser.pages

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.zenmobile.browser.R
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSession.ContentDelegate
import org.mozilla.geckoview.GeckoSession.HistoryDelegate
import org.mozilla.geckoview.GeckoSession.NavigationDelegate
import org.mozilla.geckoview.GeckoSession.PermissionDelegate
import org.mozilla.geckoview.GeckoSession.PermissionDelegate.ContentPermission
import org.mozilla.geckoview.GeckoSession.ProgressDelegate
import org.mozilla.geckoview.GeckoSession.SessionState
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.GeckoView
import org.mozilla.geckoview.MediaSession
import org.mozilla.geckoview.TranslationsController.SessionTranslation
import org.mozilla.geckoview.WebRequestError
import org.mozilla.geckoview.WebResponse

private const val BLANK = "about:blank"

/** How long a page that is being unloaded stays open, for Gecko to hand over its history. */
internal const val LAST_WORDS_MS = 500L

/** A live page. Its properties are observable by Compose. */
class Page internal constructor(
    val tabId: String,
    url: String,
    /** Sites know who the user is only among pages of the same one; null is a container too. */
    internal val container: String?,
    desktop: Boolean,
    private val pages: Pages,
) {
    var url by mutableStateOf(url)
        private set

    /** 0–100; 100 when not loading. */
    var progress by mutableIntStateOf(100)
        private set
    var canGoBack by mutableStateOf(false)
        private set
    var canGoForward by mutableStateOf(false)
        private set

    /** Null while it isn't known, and for what isn't from the web. */
    internal var connection by mutableStateOf<Connection?>(null)
        private set

    /** The page asked for the whole screen (a video). */
    var fullscreen by mutableStateOf(false)
        private set

    /** Plays sound or video, maybe behind other pages. */
    var playing by mutableStateOf(false)
        private set

    /** The video that has the whole screen, or had it last; null when it isn't known. */
    internal var video by mutableStateOf<VideoSize?>(null)
        private set
    private var media: MediaSession? = null

    internal val session = GeckoSession(GeckoSessionSettings.Builder().contextId(container).build()).also { it.settings.show(desktop) }
    private val permissions = Permissions(pages, tabId) { address }
    internal val translation = Translation(GeckoTranslation(session))

    /** The page with its history, to bring it back later. */
    private var state: SessionState? = null
    private var written: SessionState? = null
    private var writeNext = false

    private var title: String? = null

    /** The next address has nothing to do with the current title. */
    private var titleIsOld = false

    /** The saved history was looked for, whether there was one or not. */
    private var looked = false

    /** Gecko was told what to load. */
    private var begun = false

    /** The tab's own page has arrived, and not just the blank one every session starts on. */
    private var arrived by mutableStateOf(url == BLANK)

    /** The error page is on screen. */
    internal var failed by mutableStateOf(false)
        private set

    /** Android doesn't let the app into the local network yet, where the page is. */
    private var needsNetwork = false

    /** The process is gone, and the page comes back when somebody comes to look at it or reloads it. */
    private var waiting = false

    /** When it was brought back, as long as the user hasn't left since. */
    private var revivedAt: Long? = null
    private var closed = false

    /** What extensions think: whether this is the tab they are for now. */
    private var toldActive = false

    /** A link brought the user here, and nothing has been in the tab yet. */
    private var openedByLink by mutableStateOf(false)

    private val limit = FileLimit()

    /** Whose files those that come here are: a window with nothing in it yet belongs to the page that opened it. */
    private var giver: Page = this
    private var filesQuestion: FilesQuestion? = null

    /** The tab is a window of another page, so what is in it may close it. Any other only the user closes, here and so on the computer. */
    private var window by mutableStateOf(false)

    /**
     * What is really in the tab. In a window that is still on its way somewhere the page that opened
     * it can write what it likes: that isn't from the address it goes to.
     */
    val address: String
        get() = if (window && !arrived && !failed) BLANK else url

    /** The last site before the page that is here now. */
    internal val siteBefore: String?
        get() = state?.let { history -> (history.currentIndex - 1 downTo 0).firstNotNullOfOrNull { history.getOrNull(it)?.uri?.takeIf(Links::isWeb) } }

    /** Nothing comes before this page. False while a saved history is still being brought back. */
    val atStart: Boolean
        get() = !canGoBack && (arrived || failed || openedByLink)

    /** Gecko's note of whether trackers are let through at the site that is here. */
    private var trackers by mutableStateOf<ContentPermission?>(null)

    /** Null where there is nothing to protect from: no site is here. Observable by Compose. */
    val isProtected: Boolean?
        get() = trackers?.let { it.value != ContentPermission.VALUE_ALLOW }

    /** The current load goes back to something the user did. */
    private var byUser = false

    /**
     * The user is on the way to another address: until the first one that comes. Not when the tab is
     * only brought back, even if its site then sends it elsewhere, for example to sign in.
     */
    private var going = false

    /** Whether the user can see the page now; told by its view. */
    internal var visible = false
        set(value) {
            field = value
            // Until the user is here again Android may well take it once more.
            if (!value) revivedAt = null
            if (value && waiting) revive()
        }

    init {
        session.navigationDelegate = Navigation()
        session.progressDelegate = Progress()
        session.contentDelegate = Content()
        session.promptDelegate = Prompts(pages, tabId) { address }
        session.permissionDelegate = permissions
        session.mediaSessionDelegate = Media()
        session.translationsSessionDelegate = Translating()
        session.historyDelegate = Visits()
        pages.video.listen(this)
    }

    fun load(url: String) = load(url, GeckoSession.LOAD_FLAGS_NONE)

    private fun load(
        url: String,
        flags: Int,
    ) {
        if (closed) return
        begun = true
        waiting = false
        going = true
        touched()
        permissions.forget()
        open()
        session.load(GeckoSession.Loader().uri(url).flags(flags))
    }

    fun reload() = reload(GeckoSession.LOAD_FLAGS_NONE)

    private fun reload(flags: Int) {
        touched()
        permissions.forget()
        when {
            closed -> Unit
            waiting -> revive()
            !begun -> restart()
            // Gecko would reload the error page itself.
            failed -> session.load(GeckoSession.Loader().uri(url).flags(GeckoSession.LOAD_FLAGS_REPLACE_HISTORY))
            else -> session.reload(flags)
        }
    }

    /** Turns the protection from trackers on or off for the site that is here, in all tabs and until it is changed. */
    fun protect(on: Boolean) {
        SitePermissions.protect(pages.runtime, trackers ?: return, on)
        reload()
    }

    /** Loads the page again, now as a computer or as a phone. */
    internal fun showDesktop(on: Boolean) {
        session.settings.show(on)
        val whole = forComputer
        // What is kept from before was made for the other one.
        if (whole == null || closed) return reload(GeckoSession.LOAD_FLAGS_BYPASS_CACHE)
        load(whole, GeckoSession.LOAD_FLAGS_BYPASS_CACHE or GeckoSession.LOAD_FLAGS_REPLACE_HISTORY)
    }

    /** The page that needed it can be loaded now. */
    internal fun localNetworkAllowed() {
        if (failed && needsNetwork) reload()
    }

    fun stop() {
        going = false
        session.stop()
    }

    fun goBack() {
        going = canGoBack
        session.goBack()
    }

    fun goForward() {
        going = canGoForward
        session.goForward()
    }

    fun exitFullscreen() = session.exitFullScreen()

    internal fun pause() {
        media?.pause()
    }

    internal fun playOrPause() {
        if (playing) media?.pause() else media?.play()
    }

    internal fun open() {
        if (session.isOpen) return
        session.open(pages.runtime)
        // One that is opened again has forgotten this.
        tellShown()
    }

    /** Brings the tab back as it was, or just loads its address. */
    internal fun begin(saved: SessionState?) {
        looked = true
        if (begun || closed) return
        state = saved
        if (waiting) return
        begun = true
        if (saved != null && Links.sameAddress(saved.current?.uri.orEmpty(), url)) return session.restoreState(saved)
        openedByLink = saved == null && pages.owner.cameByLink(tabId)
        // The site may trust what another app opens less than what the user typed.
        val flags = if (pages.owner.isFromOutside(tabId)) GeckoSession.LOAD_FLAGS_EXTERNAL else GeckoSession.LOAD_FLAGS_NONE
        session.load(GeckoSession.Loader().uri(forComputer ?: url).flags(flags))
    }

    /** Where the whole site is, when the page is to be shown as on a computer but its address is of the one for phones. */
    private val forComputer: String?
        get() = if (session.settings.userAgentMode == GeckoSessionSettings.USER_AGENT_MODE_DESKTOP) Links.withoutMobile(url) else null

    /** Gecko opens and loads the page itself, for the page or, without an [opener], the extension that wanted it. */
    internal fun leaveToGecko(opener: Page?) {
        window = true
        if (opener != null) giver = opener.giver
        looked = true
        openedByLink = true
        begun = true
    }

    /** Loads the address as a link of [opener], which the site may want to know. */
    internal fun beginFrom(opener: Page) {
        looked = true
        openedByLink = true
        begun = true
        val load = GeckoSession.Loader().uri(url)
        // Another container isn't to know where the user comes from.
        if (container == opener.container) load.referrer(opener.session)
        session.load(load)
    }

    /** Brings back a page whose process is gone: [now], or as soon as somebody comes to look at it. */
    internal fun comeBack(now: Boolean = visible) {
        waiting = true
        if (now) revive()
    }

    private fun revive() {
        if (closed) return
        waiting = false
        revivedAt = SystemClock.elapsedRealtime()
        open()
        restart()
    }

    /** Brought back only a moment ago and looked at since: gone again so soon, it isn't Android that takes it. */
    internal val justCameBack: Boolean
        get() = revivedAt?.let { SystemClock.elapsedRealtime() - it < 30_000 } == true

    /** While the saved history is still being read, the page begins when that is done. */
    private fun restart() {
        if (looked) begin(state)
    }

    internal fun tellShown() {
        val shown = pages.isShown(tabId)
        session.setActive(shown || pages.video.keeps(this))
        session.setFocused(pages.isActive(tabId))
        session.setPriorityHint(if (shown) GeckoSession.PRIORITY_HIGH else GeckoSession.PRIORITY_DEFAULT)
        if (shown) translation.shown()
        tellExtensions(pages.isActive(tabId))
    }

    /** Only changes: extensions are told about each as if the user had gone to the tab. */
    private fun tellExtensions(isActive: Boolean) {
        if (isActive == toldActive) return
        toldActive = isActive
        pages.runtime.webExtensionController.setTabActive(session, isActive)
    }

    internal fun save() {
        write()
        // Gecko tells about changes with a delay: ask for the latest ones too.
        if (session.isOpen) {
            writeNext = true
            session.flushSessionState()
        }
    }

    internal fun write() {
        val state = state ?: return
        if (state === written) return
        if (pages.states.write(tabId, state)) written = state
    }

    /** Ends the page. To [keep] its history, Gecko gets a moment to hand over the latest of it. */
    internal fun close(keep: Boolean) {
        permissions.close()
        pages.video.ended(this)
        closed = true
        // What Gecko still has on the way isn't about this tab any more.
        session.navigationDelegate = null
        session.progressDelegate = null
        session.contentDelegate = null
        session.promptDelegate = null
        session.translationsSessionDelegate = null
        session.historyDelegate = null
        if (keep) write()
        if (keep && arrived && session.isOpen) {
            session.progressDelegate = LastWords()
            session.flushSessionState()
            Handler(Looper.getMainLooper()).postDelayed(session::close, LAST_WORDS_MS)
        } else {
            session.close()
        }
    }

    private inner class LastWords : ProgressDelegate {
        override fun onSessionStateChange(
            session: GeckoSession,
            sessionState: SessionState,
        ) {
            pages.states.write(tabId, sessionState)
        }
    }

    internal fun iconFound(key: String) {
        if (!closed) pages.owner.onPageIcon(tabId, key)
    }

    /** The one view that shows this page, and its color until the page has something to show. */
    private var view: GeckoView? = null
    private var cover = 0

    internal fun attach(
        view: GeckoView,
        cover: Int,
    ) {
        this.cover = cover
        if (this.view === view) return
        // While the screen is rebuilt, the old view may still be there.
        this.view?.releaseSession()
        this.view = view
        showIn(view)
    }

    private fun showIn(view: GeckoView) {
        view.releaseSession()
        view.coverUntilFirstPaint(cover)
        view.setSession(session)
    }

    internal fun detach(view: GeckoView) {
        if (this.view !== view) return
        view.releaseSession()
        this.view = null
        onHiddenSides = null
    }

    /** The user does something with the page. */
    internal fun touched() = limit.touched()

    /** Hears from the page about the last touch. Pages of the browser itself tell nothing. */
    internal var onHiddenSides: ((HiddenSides) -> Unit)? = null

    private fun changed(byUser: Boolean = false) = pages.owner.onPageChanged(tabId, url, title, byUser)

    private fun arriveAt(
        address: String,
        byUser: Boolean = false,
    ) {
        if (Links.origin(address) != Links.origin(this.address)) {
            // The page before this one could ask until now.
            permissions.left()
            // How this one came is told next.
            connection = null
        }
        val wanted = byUser || going
        going = false
        arrived = true
        openedByLink = false
        giver = this
        val newTitle = title.takeUnless { titleIsOld || failed }
        titleIsOld = false
        if (address == url && newTitle == title) return
        url = address
        title = newTitle
        changed(wanted)
    }

    private fun rename(newTitle: String?) {
        titleIsOld = false
        if (newTitle.isNullOrBlank() || newTitle == title) return
        title = newTitle
        changed()
    }

    /** The process is gone, and Gecko has already closed the session. */
    private fun lost() {
        progress = 100
        canGoBack = false
        canGoForward = false
        connection = null
        fullscreen = false
        mediaIs(playing = false, null)
        pages.video.ended(this)
        trackers = null
        begun = false
        going = false
        arrived = url == BLANK
        failed = false
        toldActive = false
        permissions.left()
        translation.left(url)
        // Gecko let go of what it draws on, and opened again it would load the page but never show it.
        view?.let(::showIn)
    }

    private inner class Navigation : NavigationDelegate {
        override fun onLocationChange(
            session: GeckoSession,
            url: String?,
            perms: List<ContentPermission>,
            hasUserGesture: Boolean,
        ) {
            trackers = perms.firstOrNull { it.permission == PermissionDelegate.PERMISSION_TRACKING && Links.isWeb(it.uri) }
            if (url == null || ErrorPage.matches(url) || (url == BLANK && !arrived)) return
            arriveAt(url, hasUserGesture)
            translation.arrived(url)
        }

        override fun onCanGoBack(
            session: GeckoSession,
            canGoBack: Boolean,
        ) {
            this@Page.canGoBack = canGoBack
        }

        override fun onCanGoForward(
            session: GeckoSession,
            canGoForward: Boolean,
        ) {
            this@Page.canGoForward = canGoForward
        }

        override fun onLoadRequest(
            session: GeckoSession,
            request: NavigationDelegate.LoadRequest,
        ): GeckoResult<AllowOrDeny>? {
            if (pages.owner.onPageGoes(tabId, request.uri, request.hasUserGesture || request.isDirectNavigation, request.isRedirect)) return GeckoResult.deny()
            if (!request.isRedirect) byUser = request.hasUserGesture || request.isDirectNavigation
            if (request.hasUserGesture && !request.isDirectNavigation && Links.target(request.uri) == Links.Target.PAGE) going = true
            return when (Links.target(request.uri)) {
                Links.Target.PAGE -> GeckoResult.allow()
                Links.Target.APP -> {
                    if (byUser || request.hasUserGesture) askToOpenApp(request.uri)
                    GeckoResult.deny()
                }
                Links.Target.BLOCKED -> {
                    if (request.isDirectNavigation) pages.say(R.string.pages_cannot_open)
                    GeckoResult.deny()
                }
            }
        }

        override fun onSubframeLoadRequest(
            session: GeckoSession,
            request: NavigationDelegate.LoadRequest,
        ): GeckoResult<AllowOrDeny>? = if (Links.target(request.uri) == Links.Target.PAGE) GeckoResult.allow() else GeckoResult.deny()

        override fun onNewSession(
            session: GeckoSession,
            uri: String,
        ): GeckoResult<GeckoSession>? = pages.openWindow(this@Page, uri.ifEmpty { BLANK })?.let { GeckoResult.fromValue(it) }

        override fun onLoadError(
            session: GeckoSession,
            uri: String?,
            error: WebRequestError,
        ): GeckoResult<String>? {
            val address = uri?.let(Links::withoutUser) ?: url
            // Refused links to other apps end up here too, with the page still in place.
            if (Links.target(address) != Links.Target.PAGE) return null
            failed = true
            needsNetwork = error.code == WebRequestError.ERROR_LOCAL_NETWORK_ACCESS_DENIED
            if (!Links.sameAddress(address, url)) arriveAt(address)
            connection = Connection.of(error)
            return GeckoResult.fromValue(ErrorPage.uri(pages.context, address, error))
        }
    }

    private fun askToOpenApp(link: String) {
        if (pages.questions.asksForApp(tabId)) return
        val external = ExternalLink.parse(link) ?: return pages.say(R.string.pages_cannot_open)
        pages.questions.add(
            AppQuestion(tabId, Links.site(address), link, pages.questions) {
                if (!external.open(pages.context)) external.fallback?.let(::load) ?: pages.say(R.string.pages_no_app)
            },
        )
    }

    /** Takes a file from the page, unless it has given one already and the user has done nothing since. */
    private fun offer(response: WebResponse) {
        filesQuestion?.let { return it.add(response) }
        val from = address
        val origin = Links.origin(from)
        when (limit.next(origin)) {
            FileLimit.Answer.YES -> take(response, from)
            FileLimit.Answer.NO -> response.drop()
            FileLimit.Answer.ASK -> {
                val question =
                    FilesQuestion(tabId, Links.site(from), pages.questions) { files, isAllowed ->
                        filesQuestion = null
                        if (isAllowed != null) limit.answered(origin, isAllowed)
                        files.forEach { if (isAllowed == true) take(it, from) else it.drop() }
                    }
                question.add(response)
                filesQuestion = question
                pages.questions.add(question)
            }
        }
    }

    private fun take(
        response: WebResponse,
        from: String,
    ) {
        pages.owner.downloads.take(response, from, inContainer = container != null)
        pages.askToNotify(tabId)
    }

    /** Fetches what the user has pointed at. Not in a container: Gecko can fetch only as who the user is outside them. */
    private fun download(
        link: String,
        isImage: Boolean,
    ) {
        pages.owner.downloads.fetch(link, address, isImage)
        pages.askToNotify(tabId)
    }

    private inner class Progress : ProgressDelegate {
        override fun onPageStart(
            session: GeckoSession,
            url: String,
        ) {
            translation.left(this@Page.url)
            if (ErrorPage.matches(url)) return
            failed = false
            titleIsOld = true
            permissions.leaving()
        }

        override fun onProgressChange(
            session: GeckoSession,
            progress: Int,
        ) {
            this@Page.progress = progress
        }

        override fun onPageStop(
            session: GeckoSession,
            success: Boolean,
        ) {
            progress = 100
            // Stopped for the next one, it is still on the way there.
            if (success) going = false
            if (!failed) translation.ended(url)
        }

        override fun onSecurityChange(
            session: GeckoSession,
            securityInfo: ProgressDelegate.SecurityInformation,
        ) {
            // The error page has nothing to tell, nor the blank one before the tab's own.
            if (arrived && !failed) connection = Connection.of(address, securityInfo)
        }

        override fun onSessionStateChange(
            session: GeckoSession,
            sessionState: SessionState,
        ) {
            if (!arrived) return
            state = sessionState
            if (writeNext) {
                writeNext = false
                write()
            } else {
                pages.saveSoon()
            }
            // Going back, Gecko may not repeat the title: the history has it.
            val current = sessionState.current ?: return
            if (title == null && !failed && current.title != current.uri && Links.sameAddress(current.uri, url)) rename(current.title)
        }
    }

    private inner class Content : ContentDelegate {
        override fun onTitleChange(
            session: GeckoSession,
            title: String?,
        ) {
            if (arrived && !failed) rename(title)
        }

        override fun onCloseRequest(session: GeckoSession) {
            if (window) pages.owner.onPageCloses(tabId)
        }

        override fun onFullScreen(
            session: GeckoSession,
            fullScreen: Boolean,
        ) {
            fullscreen = fullScreen
        }

        override fun onContextMenu(
            session: GeckoSession,
            screenX: Int,
            screenY: Int,
            element: ContentDelegate.ContextElement,
        ) {
            val link = element.linkUri
            val image = element.srcUri?.takeIf { element.type == ContentDelegate.ContextElement.TYPE_IMAGE && Links.isWeb(it) }
            if (link == null && image == null) return
            val question =
                LinkQuestion(tabId, Links.site(url), link, image, pages.owner.hasRoomBeside(tabId), pages.owner.offersGlance, pages.questions, onSave = if (container == null) ::download else null) { address, where ->
                    pages.openLink(this@Page, address, where)
                }
            pages.questions.add(question)
        }

        override fun onExternalResponse(
            session: GeckoSession,
            response: WebResponse,
        ) {
            going = false
            (if (giver.closed) this@Page else giver).offer(response)
            // A tab opened only for the file would stay empty.
            if (openedByLink) pages.owner.onPageCloses(tabId)
        }

        override fun onKill(session: GeckoSession) {
            lost()
            pages.killed(this@Page)
        }

        override fun onCrash(session: GeckoSession) {
            lost()
            pages.crashed(this@Page)
        }
    }

    private inner class Visits : HistoryDelegate {
        override fun onVisited(
            session: GeckoSession,
            url: String,
            lastVisitedURL: String?,
            flags: Int,
        ): GeckoResult<Boolean> {
            val counts = flags and HistoryDelegate.VISIT_TOP_LEVEL != 0 && flags and NO_PAGE == 0 && url != lastVisitedURL
            return GeckoResult.fromValue(counts && pages.owner.onVisited(tabId, url))
        }

        override fun getVisited(
            session: GeckoSession,
            urls: Array<String>,
        ): GeckoResult<BooleanArray> = GeckoResult.fromValue(BooleanArray(urls.size) { pages.owner.wasVisited(urls[it]) })
    }

    private inner class Translating : SessionTranslation.Delegate {
        override fun onOfferTranslate(session: GeckoSession) = translation.offered()

        override fun onTranslationStateChange(
            session: GeckoSession,
            translationState: SessionTranslation.TranslationState?,
        ) {
            if (translationState != null) translation.told(translationState, seen = pages.isShown(tabId))
        }
    }

    private fun mediaIs(
        playing: Boolean,
        media: MediaSession?,
    ) {
        this.playing = playing
        this.media = media
        if (media == null) video = null
        pages.video.changed(this)
    }

    private inner class Media : MediaSession.Delegate {
        override fun onPlay(
            session: GeckoSession,
            mediaSession: MediaSession,
        ) = mediaIs(playing = true, mediaSession)

        override fun onPause(
            session: GeckoSession,
            mediaSession: MediaSession,
        ) = mediaIs(playing = false, mediaSession)

        override fun onStop(
            session: GeckoSession,
            mediaSession: MediaSession,
        ) = mediaIs(playing = false, mediaSession)

        override fun onDeactivated(
            session: GeckoSession,
            mediaSession: MediaSession,
        ) = mediaIs(playing = false, null)

        override fun onFullscreen(
            session: GeckoSession,
            mediaSession: MediaSession,
            enabled: Boolean,
            meta: MediaSession.ElementMetadata?,
        ) {
            if (enabled && meta != null && meta.width > 0 && meta.height > 0) video = VideoSize(meta.width, meta.height)
        }
    }
}

/** As what the browser introduces itself, and how wide it lays pages out. */
private fun GeckoSessionSettings.show(desktop: Boolean) {
    userAgentMode = if (desktop) GeckoSessionSettings.USER_AGENT_MODE_DESKTOP else GeckoSessionSettings.USER_AGENT_MODE_MOBILE
    viewportMode = if (desktop) GeckoSessionSettings.VIEWPORT_MODE_DESKTOP else GeckoSessionSettings.VIEWPORT_MODE_MOBILE
}

/** Only leads elsewhere, or isn't there. */
private const val NO_PAGE = HistoryDelegate.VISIT_REDIRECT_SOURCE or HistoryDelegate.VISIT_REDIRECT_SOURCE_PERMANENT or HistoryDelegate.VISIT_UNRECOVERABLE_ERROR

/** The entry of the history the page is on. */
private val SessionState.current: HistoryDelegate.HistoryItem?
    get() = if (isEmpty()) null else getOrNull(currentIndex)
