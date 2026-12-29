package dev.zenmobile.browser.ui.settings

import android.content.ActivityNotFoundException
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import dev.zenmobile.browser.Browser
import dev.zenmobile.browser.settings.Settings.DownloadPlace
import dev.zenmobile.browser.tr

/** Zen's list has the folder in use, a way to choose another one and asking. */
private enum class Location { DOWNLOADS, FOLDER, OTHER, ASK }

internal fun Cards.downloads(
    browser: Browser,
    nav: SettingsNav,
) = card(tr("Downloads", "Atsisiuntimai")) {
    val settings = browser.settings
    val options =
        buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) add(Location.DOWNLOADS to tr("Downloads folder", "Atsisiuntimų aplankas"))
            if (settings.downloadFolder.isNotEmpty()) add(Location.FOLDER to settings.downloadFolderName)
            add(Location.OTHER to tr("Another folder…", "Kitas aplankas…"))
            add(Location.ASK to tr("Ask every time", "Klausti kaskart"))
        }
    val chosen =
        when (settings.downloadPlace) {
            DownloadPlace.DOWNLOADS -> Location.DOWNLOADS
            DownloadPlace.FOLDER -> Location.FOLDER
            DownloadPlace.ASK -> Location.ASK
        }
    choice(tr("Where to save files", "Kur dėti failus"), options, chosen, words = "siuntimai parsisiųsti vieta atsisiuntimo") { location ->
        when (location) {
            Location.DOWNLOADS -> settings.downloadPlace = DownloadPlace.DOWNLOADS
            Location.FOLDER -> settings.downloadPlace = DownloadPlace.FOLDER
            Location.ASK -> settings.downloadPlace = DownloadPlace.ASK
            Location.OTHER ->
                nav.dialog = { close ->
                    PickFolder { folder ->
                        close()
                        folder?.let(browser.downloads::useFolder)
                    }
                }
        }
    }
}

/** The system's own screen for that. */
@Composable
private fun PickFolder(onPicked: (Uri?) -> Unit) {
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree(), onPicked)
    LaunchedEffect(Unit) {
        try {
            pick.launch(null)
        } catch (_: ActivityNotFoundException) {
            onPicked(null)
        }
    }
}
