package dev.zenmobile.browser.pages

import android.util.Log
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import dev.zenmobile.browser.R
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSession.ContentDelegate
import org.mozilla.geckoview.GeckoSession.NavigationDelegate
import org.mozilla.geckoview.WebExtension
import org.mozilla.geckoview.WebExtension.InstallException
import org.mozilla.geckoview.WebExtension.InstallException.ErrorCodes
import org.mozilla.geckoview.WebExtension.PermissionPromptResponse
import org.mozilla.geckoview.WebExtensionController
import org.mozilla.geckoview.WebResponse
import java.time.LocalDate

/** What an extension may do, by the names Gecko has for it. */
class Wants(
    val permissions: List<String> = emptyList(),
    val origins: List<String> = emptyList(),
    /** Kinds of data it sends to whoever made it. */
    val data: List<String> = emptyList(),
) {
    val isEmpty: Boolean get() = permissions.isEmpty() && origins.isEmpty() && data.isEmpty()

    internal constructor(permissions: Array<String>, origins: Array<String>, data: Array<String>) : this(permissions.toList(), origins.toList(), data.toList())
}

/** An installed extension as it was when Gecko told about it. */
class Extension internal constructor(internal val gecko: WebExtension) {
    /** Why it is off though the user hasn't turned it off. */
    enum class Lock {
        /** Mozilla has found it harmful. */
        BLOCKED,
        UNSIGNED,

        /** Made for another version of the browser. */
        UNFIT,
        APP,
    }

    private val about = gecko.metaData
    val id: String = gecko.id
    val name: String = about.name?.ifBlank { null } ?: id
    val version: String = about.version
    val description: String? = about.description?.ifBlank { null }
    val author: String? = about.creatorName?.ifBlank { null }
    val enabled: Boolean = about.enabled
    val lock: Lock? = lock(about.disabledFlags)

    /** Mozilla advises against it, but leaves it to the user. */
    val isRisky: Boolean = about.disabledFlags and WebExtension.DisabledFlags.SOFT_BLOCKLIST != 0
    val optionsUrl: String? = about.optionsPageUrl?.ifBlank { null }
    val storeUrl: String? = about.amoListingUrl?.takeIf(Links::isWeb)

    /** Where its own pages are. */
    internal val base: String = about.baseUrl
    val required = Wants(about.requiredPermissions, about.requiredOrigins, about.requiredDataCollectionPermissions)
    val optional = Wants(about.optionalPermissions, about.optionalOrigins, about.optionalDataCollectionPermissions)
    val granted = Wants(about.grantedOptionalPermissions, about.grantedOptionalOrigins, about.grantedOptionalDataCollectionPermissions)

    internal companion object {
        fun lock(flags: Int): Lock? =
            when {
                flags and WebExtension.DisabledFlags.BLOCKLIST != 0 -> Lock.BLOCKED
                flags and WebExtension.DisabledFlags.SIGNATURE != 0 -> Lock.UNSIGNED
                flags and WebExtension.DisabledFlags.APP_VERSION != 0 -> Lock.UNFIT
                flags and WebExtension.DisabledFlags.APP != 0 -> Lock.APP
                else -> null
            }
    }
}

/** What an extension has next to the address of a page. */
class ExtensionButton internal constructor(
    val extension: Extension,
    /** Its own name when it hasn't given the button another one. */
    val title: String,
    /** Null: the same as the extension's. */
    val picture: ImageBitmap?,
    /** A few signs over the picture, such as how much was blocked. */
    val badge: String?,
    val enabled: Boolean,
    private val action: WebExtension.Action,
) {
    fun press() = action.click()
}

/** Something about an extension that only the user can allow. */
class ExtensionQuestion internal constructor(
    val kind: Kind,
    val extension: Extension,
    /** What it would be allowed; for an update only what is new. */
    val wants: Wants,
    private val extensions: Extensions,
    private val onAnswer: (isAllowed: Boolean, tellsAboutUse: Boolean) -> Unit,
) {
    enum class Kind { INSTALL, UPDATE, MORE }

    /** Whether the user is asked to let its maker know how it is used: it works without that too. */
    val asksAboutUse: Boolean get() = kind == Kind.INSTALL && USE in wants.data

    fun allow(tellsAboutUse: Boolean = false) = answer(true, tellsAboutUse)

    fun refuse() = answer(false, false)

    private fun answer(
        isAllowed: Boolean,
        tellsAboutUse: Boolean,
    ) {
        if (extensions.answered(this)) onAnswer(isAllowed, tellsAboutUse)
    }

    companion object {
        const val USE = "technicalAndInteraction"
    }
}

/** The small window an extension opens from its button. */
class ExtensionPopup internal constructor(
    val extension: Extension,
    internal val session: GeckoSession,
)

/**
 * The extensions from Mozilla's store: which there are, their buttons and windows, and what they ask
 * the user. Gecko runs them; their pages are ordinary tabs. Main thread only, observable by Compose.
 */
class Extensions internal constructor(private val pages: Pages) {
    enum class Update { LOOKING, NONE, DONE, FAILED }

    /** One for the whole browser has no tab. One that is only for certain pages is told apart: [inPage]. */
    private data class Key(
        val extension: String,
        val tabId: String?,
        val inPage: Boolean,
    )

    private class Told(
        val action: WebExtension.Action,
        picture: ImageBitmap?,
    ) {
        var picture by mutableStateOf(picture)
    }

    private val controller = pages.runtime.webExtensionController
    private val settings = pages.settings

    /** By name; null until Gecko has told. */
    var all by mutableStateOf<List<Extension>?>(null)
        private set
    private var reading = 0
    private val icons = mutableStateMapOf<String, ImageBitmap>()
    private val told = mutableStateMapOf<Key, Told>()
    private val asked = mutableStateListOf<ExtensionQuestion>()

    /** What the user has to decide before the extension goes on. */
    val question: ExtensionQuestion? get() = asked.firstOrNull()

    var popup by mutableStateOf<ExtensionPopup?>(null)
        private set

    private var installation: GeckoResult<WebExtension>? = null

    /** The address something is being installed from. */
    var installing by mutableStateOf<String?>(null)
        private set

    /** Why the last thing the user wanted didn't work. */
    var problem by mutableStateOf<String?>(null)
        private set

    /** Their process has ended too often to be started again without the user. */
    var stopped by mutableStateOf(false)
        private set

    /** What came of looking for newer versions, by the extension's id. */
    private val updates = mutableStateMapOf<String, Update>()

    init {
        controller.setPromptDelegate(Asking())
        controller.setAddonManagerDelegate(Changing())
        controller.setExtensionProcessDelegate(
            object : WebExtensionController.ExtensionProcessDelegate {
                override fun onDisabledProcessSpawning() {
                    stopped = true
                    closePopup()
                    say(R.string.pages_extensions_stopped)
                }
            },
        )
        read()
    }

    fun find(id: String): Extension? = all?.firstOrNull { it.id == id }

    fun icon(id: String): ImageBitmap? = icons[id]

    fun updateOf(id: String): Update? = updates[id]

    /** Whose page it is; null when it isn't an extension's. */
    fun owner(address: String): Extension? = if (address.startsWith(SCHEME)) all?.firstOrNull { it.owns(address) } else null

    private fun Extension.owns(address: String): Boolean = base.isNotEmpty() && address.startsWith(base)

    /** The buttons for the page of this tab, or for none. */
    fun buttons(tabId: String?): List<ExtensionButton> =
        all.orEmpty().filter { it.enabled }.flatMap { extension ->
            // One that is only for certain pages is there only on them.
            listOfNotNull(button(extension, tabId, inPage = false), button(extension, tabId, inPage = true)?.takeIf { it.enabled })
        }

    private fun button(
        extension: Extension,
        tabId: String?,
        inPage: Boolean,
    ): ExtensionButton? {
        val common = told[Key(extension.id, null, inPage)]
        val own = tabId?.let { told[Key(extension.id, it, inPage)] }
        val action = if (own != null && common != null) own.action.withDefault(common.action) else (own ?: common)?.action ?: return null
        return ExtensionButton(
            extension,
            buttonTitle(action.title, action.badgeText) ?: extension.name,
            own?.picture ?: common?.picture,
            action.badgeText?.ifBlank { null },
            action.enabled ?: !inPage,
            action,
        )
    }

    /** Asks Gecko what there is. Only the latest answer counts. */
    private fun read() {
        val turn = ++reading
        controller.list().accept({ if (turn == reading) take(it.orEmpty()) }, { Log.w(TAG, "Can't list the extensions", it) })
    }

    private fun take(list: List<WebExtension>) {
        val before = all.orEmpty()
        val now = list.filter { !it.isBuiltIn }.map(::Extension).sortedBy { it.name.lowercase() }
        all = now
        val on = now.filter { it.enabled }
        val ids = on.map { it.id }.toSet()
        told.keys.filter { it.extension !in ids }.forEach(told::remove)
        if (popup?.extension?.id?.let { it !in ids } == true) closePopup()
        // Its pages can't do anything without it.
        before.filter { it.enabled && it.id !in ids && it.base.isNotEmpty() }.forEach { pages.owner.onExtensionLeaves(it.base) }
        now.forEach(::learnIcon)
        on.forEach { extension ->
            pages.all.forEach { listen(it, extension) }
            extension.gecko.setTabDelegate(Tabs())
            extension.gecko.setDownloadDelegate(NoDownloads)
            extension.gecko.setBrowsingDataDelegate(NoClearing)
            // The last one: then it tells how its buttons are.
            extension.gecko.setActionDelegate(Buttons(null))
        }
        keepUpToDate()
    }

    private fun learnIcon(extension: Extension) {
        extension.gecko.metaData.icon
            .getBitmap(ICON_PX)
            .accept({ if (it != null) icons[extension.id] = it.asImageBitmap() }, {})
    }

    /** A new page: extensions can have something of their own for it. */
    internal fun listen(page: Page) = all.orEmpty().filter { it.enabled }.forEach { listen(page, it) }

    private fun listen(
        page: Page,
        extension: Extension,
    ) = with(page.session.webExtensionController) {
        setActionDelegate(extension.gecko, Buttons(page.tabId))
        setTabDelegate(extension.gecko, OneTab(page.tabId))
    }

    internal fun closed(tabId: String) = told.keys.filter { it.tabId == tabId }.forEach(told::remove)

    // What the user does

    /** Installs from an address, if the user agrees to what the extension wants. */
    fun install(address: String) {
        if (installing != null) return
        installing = address
        problem = null
        val result = controller.install(address, WebExtensionController.INSTALLATION_METHOD_MANAGER)
        installation = result

        fun ended(): Boolean {
            if (installation !== result) return false
            installation = null
            installing = null
            return true
        }
        // The usual errors are told apart where all installing is watched.
        result.accept({ ended() }, { error -> if (ended() && error !is InstallException) failed(R.string.pages_extension_failed) })
    }

    fun stopInstalling() {
        val result = installation ?: return
        installation = null
        installing = null
        result.cancel()
    }

    fun enable(
        extension: Extension,
        on: Boolean,
    ) {
        val user = WebExtensionController.EnableSource.USER
        change(extension, if (on) controller.enable(extension.gecko, user) else controller.disable(extension.gecko, user))
    }

    fun uninstall(extension: Extension) = change(extension, controller.uninstall(extension.gecko))

    private fun <T : Any> change(
        extension: Extension,
        done: GeckoResult<T>,
    ) {
        problem = null
        done.accept({ read() }, { failed(R.string.pages_extension_unchanged) })
    }

    /** Gives an installed extension something it can do without, or takes that back. */
    fun allow(
        extension: Extension,
        what: Wants,
        isAllowed: Boolean,
    ) {
        problem = null
        val permissions = what.permissions.toTypedArray()
        val origins = what.origins.toTypedArray()
        val data = what.data.toTypedArray()
        val done =
            if (isAllowed) {
                controller.addOptionalPermissions(extension.id, permissions, origins, data)
            } else {
                controller.removeOptionalPermissions(extension.id, permissions, origins, data)
            }
        done.accept({ read() }, { failed(R.string.pages_extension_unchanged) })
    }

    /** Looks for a newer version and installs it. */
    fun update(extension: Extension) = update(extension) {}

    /** [onLooked] is called when it is known whether there is one. */
    private fun update(
        extension: Extension,
        onLooked: () -> Unit,
    ) {
        val id = extension.id
        if (updates[id] == Update.LOOKING) return
        updates[id] = Update.LOOKING
        controller.update(extension.gecko).accept(
            {
                updates[id] = if (it == null) Update.NONE else Update.DONE
                onLooked()
                if (it != null) read()
            },
            { error ->
                if ((error as? InstallException)?.code == ErrorCodes.ERROR_USER_CANCELED) {
                    updates -= id
                    onLooked()
                } else {
                    Log.w(TAG, "Can't update an extension", error)
                    updates[id] = Update.FAILED
                }
            },
        )
    }

    /** GeckoView doesn't do it by itself: once a day, all of them. A day without a network doesn't count. */
    fun keepUpToDate() {
        val some = all?.filter { it.lock != Extension.Lock.BLOCKED }?.ifEmpty { null } ?: return
        val today = LocalDate.now().toEpochDay().toFloat()
        if (!settings.updateExtensions || settings.extensionsUpdated == today) return
        some.forEach { update(it) { settings.extensionsUpdated = today } }
    }

    fun startAgain() {
        stopped = false
        controller.enableExtensionProcessSpawning()
        read()
    }

    fun closePopup() {
        val old = popup ?: return
        popup = null
        pages.questions.dismissAll(POPUP)
        old.session.close()
    }

    internal fun answered(question: ExtensionQuestion): Boolean = asked.remove(question)

    private fun failed(
        @StringRes text: Int,
        vararg about: String,
    ) {
        problem = pages.context.getString(text, *about)
        say(text, *about)
    }

    private fun say(
        @StringRes text: Int,
        vararg about: String,
    ) = pages.owner.onPageMessage(pages.context.getString(text, *about))

    // What Gecko tells

    private inner class Changing : WebExtensionController.AddonManagerDelegate {
        override fun onDisabled(extension: WebExtension) = read()

        override fun onEnabled(extension: WebExtension) = read()

        override fun onUninstalled(extension: WebExtension) {
            icons -= extension.id
            updates -= extension.id
            read()
        }

        override fun onInstalled(extension: WebExtension) {
            if (extension.isBuiltIn) return
            read()
            // A newer version of one that is here already isn't news.
            if (updates[extension.id].let { it != Update.LOOKING && it != Update.DONE }) say(R.string.pages_extension_installed, Extension(extension).name)
        }

        /** Only now it is known where its own pages are. */
        override fun onReady(extension: WebExtension) {
            if (!extension.isBuiltIn) read()
        }

        override fun onOptionalPermissionsChanged(extension: WebExtension) = read()

        override fun onInstallationFailed(
            extension: WebExtension?,
            installException: InstallException,
        ) {
            val text = installProblem(installException.code) ?: return
            failed(text, extension?.metaData?.name ?: installException.extensionName ?: pages.context.getString(R.string.pages_extension_nameless))
        }
    }

    private inner class Asking : WebExtensionController.PromptDelegate {
        override fun onInstallPromptRequest(
            extension: WebExtension,
            permissions: Array<String>,
            origins: Array<String>,
            dataCollectionPermissions: Array<String>,
        ): GeckoResult<PermissionPromptResponse> {
            val result = GeckoResult<PermissionPromptResponse>()
            // There are no private tabs for it to see.
            ask(ExtensionQuestion.Kind.INSTALL, extension, Wants(permissions, origins, dataCollectionPermissions)) { isAllowed, tellsAboutUse ->
                result.complete(PermissionPromptResponse(isAllowed, false, tellsAboutUse))
            }
            return result
        }

        override fun onUpdatePrompt(
            extension: WebExtension,
            newPermissions: Array<String>,
            newOrigins: Array<String>,
            newDataCollectionPermissions: Array<String>,
        ): GeckoResult<AllowOrDeny> {
            val wants = Wants(newPermissions, newOrigins, newDataCollectionPermissions)
            return if (wants.isEmpty) GeckoResult.allow() else ask(ExtensionQuestion.Kind.UPDATE, extension, wants)
        }

        override fun onOptionalPrompt(
            extension: WebExtension,
            permissions: Array<String>,
            origins: Array<String>,
            dataCollectionPermissions: Array<String>,
        ) = ask(ExtensionQuestion.Kind.MORE, extension, Wants(permissions, origins, dataCollectionPermissions))

        private fun ask(
            kind: ExtensionQuestion.Kind,
            extension: WebExtension,
            wants: Wants,
        ): GeckoResult<AllowOrDeny> {
            val result = GeckoResult<AllowOrDeny>()
            ask(kind, extension, wants) { isAllowed, _ -> result.complete(if (isAllowed) AllowOrDeny.ALLOW else AllowOrDeny.DENY) }
            return result
        }

        private fun ask(
            kind: ExtensionQuestion.Kind,
            extension: WebExtension,
            wants: Wants,
            onAnswer: (Boolean, Boolean) -> Unit,
        ) {
            val about = Extension(extension)
            learnIcon(about)
            asked += ExtensionQuestion(kind, about, wants, this@Extensions, onAnswer)
        }
    }

    /** Listens to the buttons of a tab, or to those that are the same in all. */
    private inner class Buttons(private val tabId: String?) : WebExtension.ActionDelegate {
        override fun onBrowserAction(
            extension: WebExtension,
            session: GeckoSession?,
            action: WebExtension.Action,
        ) = tell(Key(extension.id, tabId, inPage = false), action)

        override fun onPageAction(
            extension: WebExtension,
            session: GeckoSession?,
            action: WebExtension.Action,
        ) = tell(Key(extension.id, tabId, inPage = true), action)

        override fun onTogglePopup(
            extension: WebExtension,
            action: WebExtension.Action,
        ) = openPopup(extension)

        override fun onOpenPopup(
            extension: WebExtension,
            action: WebExtension.Action,
        ) = openPopup(extension)
    }

    private fun tell(
        key: Key,
        action: WebExtension.Action,
    ) {
        val icon = action.icon
        // The old picture stays until the new one is here.
        val new = Told(action, told[key]?.picture.takeIf { icon != null })
        told[key] = new
        icon?.getBitmap(ICON_PX)?.accept({ if (it != null) new.picture = it.asImageBitmap() }, {})
    }

    /** Gecko loads into it what the extension wants to show. */
    private fun openPopup(gecko: WebExtension): GeckoResult<GeckoSession>? {
        val extension = find(gecko.id)?.takeIf { it.enabled } ?: return null
        closePopup()
        val session = GeckoSession()
        session.contentDelegate =
            object : ContentDelegate {
                override fun onCloseRequest(session: GeckoSession) = ended(session)

                override fun onCrash(session: GeckoSession) = ended(session)

                override fun onKill(session: GeckoSession) = ended(session)

                override fun onExternalResponse(
                    session: GeckoSession,
                    response: WebResponse,
                ) = pages.owner.downloads.take(response, extension.base, inContainer = false)
            }
        session.navigationDelegate = InPopup()
        session.promptDelegate = Prompts(pages, POPUP, extension.name) { extension.base }
        session.open(pages.runtime)
        session.setActive(true)
        session.setFocused(true)
        popup = ExtensionPopup(extension, session)
        return GeckoResult.fromValue(session)
    }

    private fun ended(session: GeckoSession) {
        if (popup?.session === session) closePopup()
    }

    /** Only the extension itself is in its window: sites open in tabs. */
    private inner class InPopup : NavigationDelegate {
        override fun onLoadRequest(
            session: GeckoSession,
            request: NavigationDelegate.LoadRequest,
        ): GeckoResult<AllowOrDeny> {
            if (Links.isWeb(request.uri)) {
                openFromPopup(session, request.uri)
                return GeckoResult.deny()
            }
            return if (Links.target(request.uri) == Links.Target.PAGE) GeckoResult.allow() else GeckoResult.deny()
        }

        override fun onSubframeLoadRequest(
            session: GeckoSession,
            request: NavigationDelegate.LoadRequest,
        ): GeckoResult<AllowOrDeny> = if (Links.target(request.uri) == Links.Target.PAGE) GeckoResult.allow() else GeckoResult.deny()

        override fun onNewSession(
            session: GeckoSession,
            uri: String,
        ): GeckoResult<GeckoSession>? {
            if (Links.isWeb(uri) || uri.startsWith(SCHEME)) openFromPopup(session, uri)
            return null
        }
    }

    /** Gecko waits for the answer: the window can't close until it has it. */
    private fun openFromPopup(
        session: GeckoSession,
        url: String,
    ) = pages.later {
        if (popup?.session !== session) return@later
        closePopup()
        pages.owner.onExtensionOpens(url, inFront = true)
    }

    private inner class Tabs : WebExtension.TabDelegate {
        override fun onNewTab(
            source: WebExtension,
            createDetails: WebExtension.CreateTabDetails,
        ): GeckoResult<GeckoSession>? {
            val inFront = createDetails.active != false
            if (inFront) pages.later(::closePopup)
            return pages.openForExtension(createDetails.url ?: "about:blank", inFront)?.let { GeckoResult.fromValue(it) }
        }

        override fun onOpenOptionsPage(source: WebExtension) {
            pages.later(::closePopup)
            find(source.id)?.optionsUrl?.let { pages.owner.onExtensionOpens(it, inFront = true) }
        }
    }

    private inner class OneTab(private val tabId: String) : WebExtension.SessionTabDelegate {
        override fun onCloseTab(
            source: WebExtension?,
            session: GeckoSession,
        ): GeckoResult<AllowOrDeny> {
            // Its pages are nowhere else, whatever is known of it.
            val base = source?.id?.let(::find)?.base.orEmpty().ifEmpty { SCHEME }
            pages.later { pages.owner.onExtensionCloses(tabId, base) }
            return GeckoResult.allow()
        }

        override fun onUpdateTab(
            extension: WebExtension,
            session: GeckoSession,
            details: WebExtension.UpdateTabDetails,
        ): GeckoResult<AllowOrDeny> {
            if (details.active == true) {
                pages.later {
                    closePopup()
                    pages.owner.onTabWanted(tabId)
                }
            }
            return GeckoResult.allow()
        }
    }

    // Gecko waits for an answer about these without end: an extension is told that they can't be done here.

    private object NoDownloads : WebExtension.DownloadDelegate

    private object NoClearing : WebExtension.BrowsingDataDelegate {
        override fun onClearDownloads(sinceUnixTimestamp: Long) = refused()

        override fun onClearFormData(sinceUnixTimestamp: Long) = refused()

        override fun onClearHistory(sinceUnixTimestamp: Long) = refused()

        override fun onClearPasswords(sinceUnixTimestamp: Long) = refused()

        private fun refused(): GeckoResult<Void> = GeckoResult.fromException(UnsupportedOperationException("Not supported"))
    }

    companion object {
        /** `ZenWelcome.mjs` of Zen offers it when the browser is started for the first time. */
        const val AD_BLOCKER = "uBlock0@raymondhill.net"
        const val AD_BLOCKER_ADDRESS = "https://addons.mozilla.org/firefox/downloads/latest/ublock-origin/latest.xpi"
        const val STORE = "https://addons.mozilla.org/android/"

        /** Stands for a tab in the questions of an extension's window. */
        internal const val POPUP = "extension popup"
        private const val SCHEME = "moz-extension:"
        private const val ICON_PX = 96
        private const val TAG = "Extensions"

        /** Without the number that is shown next to it anyway: uBlock Origin repeats it. Null when it has no title. */
        internal fun buttonTitle(
            title: String?,
            badge: String?,
        ): String? = title?.run { if (badge.isNullOrBlank()) this else removeSuffix(" ($badge)") }?.ifBlank { null }

        /** What to say about an installation that failed; null when the user has stopped it. */
        @StringRes
        internal fun installProblem(code: Int): Int? =
            when (code) {
                ErrorCodes.ERROR_USER_CANCELED -> null
                ErrorCodes.ERROR_NETWORK_FAILURE -> R.string.pages_extension_no_network
                ErrorCodes.ERROR_INCORRECT_HASH, ErrorCodes.ERROR_CORRUPT_FILE, ErrorCodes.ERROR_INCORRECT_ID, ErrorCodes.ERROR_UNEXPECTED_ADDON_TYPE, ErrorCodes.ERROR_UNEXPECTED_ADDON_VERSION -> R.string.pages_extension_broken
                ErrorCodes.ERROR_FILE_ACCESS -> R.string.pages_extension_not_written
                ErrorCodes.ERROR_SIGNEDSTATE_REQUIRED -> R.string.pages_extension_unsigned
                ErrorCodes.ERROR_INCOMPATIBLE, ErrorCodes.ERROR_UNSUPPORTED_ADDON_TYPE -> R.string.pages_extension_unfit
                ErrorCodes.ERROR_BLOCKLISTED, ErrorCodes.ERROR_SOFT_BLOCKED -> R.string.pages_extension_blocked
                ErrorCodes.ERROR_POSTPONED -> R.string.pages_extension_postponed
                else -> R.string.pages_extension_failed
            }
    }
}
