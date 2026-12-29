package dev.zenmobile.browser.settings

import android.content.SharedPreferences
import android.os.Build
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import dev.zenmobile.browser.model.Routing

/**
 * What the user has chosen. The names and the defaults are Zen's where it has the same setting; its
 * preference is told next to each. What belongs to one part of the browser is in a group of its own.
 */
class Settings(store: SharedPreferences) : SettingsGroup(store) {
    /** Whether what sites keep is deleted when the browser is opened anew: `privacy.clearOnShutdown_v2.cookiesAndStorage` */
    var clearOnClose by flag("clearOnClose", false)

    // Layout

    /** Zen's three layouts, for a screen wide enough for a sidebar next to the page. */
    enum class Layout {
        /** The address is in the sidebar. */
        SINGLE,

        /** The address is in a toolbar above the page. */
        MULTIPLE,

        /** The same, and the sidebar is only as wide as its icons. */
        COLLAPSED,
    }

    /** `zen.view.use-single-toolbar` and `zen.view.sidebar-expanded` */
    var layout by choice("layout", Layout.SINGLE)

    /** On a wide screen the sidebar stands next to the page instead of sliding over it: `zen.view.compact.hide-tabbar`, the other way round. */
    var sidebarDocked by flag("sidebarDocked", true)

    /** On a wide screen the toolbar above the page is out of sight: `zen.view.compact.hide-toolbar` */
    var toolbarHidden by flag("toolbarHidden", false)

    /** What is out of sight on a wide screen until it is needed, as one choice. */
    enum class Compact(
        internal val sidebar: Boolean,
        internal val toolbar: Boolean,
    ) {
        OFF(false, false),
        SIDEBAR(true, false),
        TOOLBAR(false, true),
        BOTH(true, true),
    }

    /** With the address in the sidebar there is no toolbar to hide; what was chosen for it waits for another layout. */
    var compact: Compact
        get() = Compact.entries.first { it.sidebar == !sidebarDocked && it.toolbar == (toolbarHidden && layout != Layout.SINGLE) }
        set(value) {
            sidebarDocked = !value.sidebar
            if (layout != Layout.SINGLE) toolbarHidden = value.toolbar
        }

    /** `zen.tabs.vertical.right-side` */
    var sidebarOnRight by flag("sidebarOnRight", false)

    /** A swipe anywhere on a page pulls out a sidebar that isn't there. Zen has no such thing: it is for a finger. */
    var sidebarOverPage by flag("sidebarOverPage", true)

    /** Where nothing stands next to the page, the toolbar with the address is at the top, not at the bottom. */
    var toolbarOnTop by flag("toolbarOnTop", false)

    /** `zen.tabs.show-newtab-vertical` */
    var newTabButton by flag("newTabButton", true)

    /** `zen.view.show-newtab-button-top` */
    var newTabButtonOnTop by flag("newTabButtonOnTop", true)

    // Tabs

    /** A link opened in a new tab is shown at once: `browser.tabs.loadInBackground`, the other way round. */
    var showNewTabs by flag("showNewTabs", false)

    /** `browser.tabs.selectMRUOnClose` */
    var lastUsedAfterClosing by flag("lastUsedAfterClosing", true)

    /** `zen.tabs.close-on-back-with-no-history` */
    var closeOnBack by flag("closeOnBack", true)

    /** `browser.tabs.warnOnClose` */
    var askBeforeClosing by flag("askBeforeClosing", false)

    /** `zen.pinned-tab-manager.restore-pinned-tabs-to-pinned-url` */
    var pinnedStartAtHome by flag("pinnedStartAtHome", false)

    /** `zen.workspaces.force-container-workspace` */
    var containersInOwnSpace by flag("containersInOwnSpace", false)

    /** `zen.workspaces.hide-default-container-indicator` */
    var hideSpaceContainer by flag("hideSpaceContainer", true)

    // Starting and links

    /** `zen.workspaces.continue-where-left-off`. Zen has it off; but Android starts an app anew far more often than a computer. */
    var continueWhereLeft by flag("continueWhereLeft", true)

    /** Whether the user is asked to make this the phone's browser: `browser.shell.checkDefaultBrowser` */
    var checkDefault by flag("checkDefault", true)

    /** The day it was last asked, counted from 1970; 0: not yet. */
    var defaultAsked by number("defaultAsked", 0f)

    /** `browser.link.open_newwindow.override.external` */
    var outsideAfterActive by flag("outsideAfterActive", false)

    // Video in a small window

    /** A button for it next to the address: `media.videocontrols.picture-in-picture.video-toggle.enabled` */
    var floatButton by flag("floatButton", true)

    /** When another tab is shown: `media.videocontrols.picture-in-picture.enable-when-switching-tabs.enabled` */
    var floatFromTab by flag("floatFromTab", false)

    /** When the browser is left while a video has the whole screen. Only a phone has that. */
    var floatFromApp by flag("floatFromApp", true)

    // Downloads

    enum class DownloadPlace {
        /** The phone's own folder for them. */
        DOWNLOADS,

        /** [downloadFolder] */
        FOLDER,
        ASK,
    }

    /** `browser.download.useDownloadDir` and `browser.download.folderList` */
    var downloadPlace by choice("downloadPlace", usualDownloadPlace)

    /** `browser.download.dir`: the `content:` address of the folder the user has chosen last; empty when there is none. */
    var downloadFolder by text("downloadFolder", "")
    var downloadFolderName by text("downloadFolderName", "")

    /** The user was asked whether the phone may show how a download goes. Once is enough: it isn't needed for more. */
    var askedToNotify by flag("askedToNotify", false)

    // Links

    /** The menu of a link offers Glance. On the computer that is a click with a key held: `zen.glance.activation-modifiers` */
    var glanceInMenu by flag("glanceInMenu", true)

    /** Essentials and pinned tabs open links to other sites in Glance: `zen.glance.open-essential-external-links` */
    var glanceOtherSites by flag("glanceOtherSites", true)

    private var savedRouting by text("routing", "")
    private val readRouting by derivedStateOf { Routing.parse(savedRouting) }

    /** In which workspace a link opens, and whether one from another app opens in Little Zen. Zen's `zen-space-routing.jsonlz4`. */
    var routing: Routing
        get() = readRouting
        set(value) {
            savedRouting = value.toJson()
        }

    val engine = EngineSettings(store)
    val search = SearchSettings(store)

    companion object {
        /** Before Android 10 an app needs a permission for all the user's files to put one among the downloads. */
        val usualDownloadPlace = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) DownloadPlace.DOWNLOADS else DownloadPlace.ASK
    }
}
