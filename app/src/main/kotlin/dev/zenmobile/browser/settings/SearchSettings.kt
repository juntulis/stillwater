package dev.zenmobile.browser.settings

import android.content.SharedPreferences
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import dev.zenmobile.browser.search.SearchEngines

/** Where words typed in the address field are searched for, and what is suggested there. */
class SearchSettings(store: SharedPreferences) : SettingsGroup(store) {
    /** What is typed is sent to the engine at once: `browser.search.suggest.enabled` */
    var suggestions by flag("searchSuggestions", false)

    /** `browser.urlbar.suggest.openpage` */
    var suggestTabs by flag("suggestTabs", true)

    /** `browser.urlbar.suggest.bookmark` */
    var suggestBookmarks by flag("suggestBookmarks", true)

    /** `browser.urlbar.suggest.history` */
    var suggestHistory by flag("suggestHistory", true)

    /** Whether pages visited on the phone are remembered: `places.history.enabled` */
    var rememberHistory by flag("rememberHistory", true)

    private var savedEngines by text("searchEngines", "")
    private val readEngines by derivedStateOf { SearchEngines.parse(savedEngines) }

    /** The engines, their keywords and which of them is the default. */
    var engines: SearchEngines
        get() = readEngines
        set(value) {
            savedEngines = value.toJson()
        }
}
