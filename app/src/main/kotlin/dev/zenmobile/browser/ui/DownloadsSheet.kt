package dev.zenmobile.browser.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import dev.zenmobile.browser.Browser
import dev.zenmobile.browser.MainActivity
import dev.zenmobile.browser.pages.Download
import dev.zenmobile.browser.pages.Downloads
import dev.zenmobile.browser.pages.Links
import dev.zenmobile.browser.pages.progress
import dev.zenmobile.browser.percent
import dev.zenmobile.browser.tr

/** How it is with the file; how big things are is told by [size]. */
internal fun stateText(
    download: Download,
    isMissing: Boolean,
    size: (Long) -> String,
): String =
    when (download.state) {
        Download.State.GOING ->
            when {
                download.got == 0L -> tr("Starting…", "Pradedama…")
                download.size != null -> tr("${size(download.got)} of ${size(download.size)}", "${size(download.got)} iš ${size(download.size)}")
                else -> size(download.got)
            }
        Download.State.DONE -> if (isMissing) tr("File no longer exists", "Failo nebėra") else size(download.got)
        Download.State.CANCELLED -> tr("Cancelled", "Atšaukta")
        Download.State.BROKEN -> tr("Connection lost", "Nutrūko ryšys")
        Download.State.CUT -> tr("Incomplete download", "Atsiųsta ne viskas")
        Download.State.FULL -> tr("No room on the phone", "Telefone nėra vietos")
        Download.State.UNWRITTEN -> tr("Couldn't write the file", "Nepavyko įrašyti")
        Download.State.REFUSED -> tr("The site didn't provide the file", "Svetainė failo nedavė")
        Download.State.INTERRUPTED -> tr("Interrupted when the app closed", "Nutrūko užsidarius programai")
    }

private const val PROGRAM = "application/vnd.android.package-archive"
private val archives = listOf("zip", "compressed", "rar", "tar", "bzip", "x-xz")
private val documents = listOf("text/", "pdf", "document", "msword", "excel", "powerpoint", "sheet", "presentation", "epub", "rtf")

internal fun fileIcon(type: String): ImageVector =
    when {
        type.startsWith("image/") -> Icons.Image
        type.startsWith("video/") -> Icons.Film
        type.startsWith("audio/") -> Icons.Music
        type == PROGRAM -> Icons.Program
        documents.any { it in type } -> Icons.Document
        archives.any { it in type } -> Icons.Archive
        else -> Icons.File
    }

/** Is there as long as there is something to show. While files come, a ring tells how much of them is here. */
@Composable
internal fun DownloadsButton(
    downloads: Downloads,
    tint: Color,
    onClick: () -> Unit,
) {
    if (downloads.list.isEmpty()) return
    val going = downloads.going
    val progress = going.progress()
    val state = if (going.isEmpty()) "" else if (progress != null) tr(", downloading ", ", siunčiama ") + percent((progress * 100).toInt()) else tr(", downloading", ", siunčiama")
    Box(contentAlignment = Alignment.Center) {
        if (going.isNotEmpty()) {
            // The button itself tells it to those who can't see.
            val ring = Modifier.size(32.dp).clearAndSetSemantics {}
            val color = LocalChrome.current.mark
            if (progress != null) CircularProgressIndicator({ progress }, ring, color, 2.dp) else CircularProgressIndicator(ring, color, 2.dp)
        }
        IconButton(Icons.Download, tr("Downloads$state", "Atsisiuntimai$state"), iconSize = if (going.isEmpty()) 22.dp else 16.dp, tint = tint, onClick = onClick)
    }
}

/** Files from sites, the newest first. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DownloadsSheet(
    browser: Browser,
    onClose: () -> Unit,
) {
    val downloads = browser.downloads
    var deleting by remember { mutableStateOf<Download?>(null) }
    LaunchedEffect(downloads.list.count { it.isDone }) { downloads.look() }
    ModalBottomSheet(onClose, sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded))) {
        ClearNavigationBar()
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(tr("Downloads", "Atsisiuntimai"), Modifier.weight(1f).semantics { heading() }, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            if (downloads.list.any { !it.isGoing }) {
                TextButton({
                    downloads.clear()
                    if (downloads.list.isEmpty()) onClose()
                }) { Text(tr("Clear list", "Išvalyti sąrašą")) }
            }
        }
        LazyColumn(Modifier.navigationBarsPadding(), contentPadding = PaddingValues(start = 8.dp, end = 8.dp, bottom = 12.dp)) {
            if (downloads.list.isEmpty()) item { Text(tr("No downloads", "Atsisiuntimų nėra"), Modifier.padding(12.dp), color = LocalChrome.current.onPopup.copy(alpha = 0.6f)) }
            items(downloads.list, key = { it.id }) { download ->
                DownloadRow(browser, download, onDelete = { deleting = download }, onSaid = onClose)
            }
        }
    }
    deleting?.let { download ->
        AlertDialog(
            { deleting = null },
            title = { Text(tr("Delete file?", "Ištrinti failą?")) },
            text = { Text(tr("“${download.name}” will be deleted from your phone.", "„${download.name}“ bus ištrintas iš telefono.")) },
            confirmButton = {
                TextButton({
                    deleting = null
                    downloads.delete(download.id)
                }) { Text(tr("Delete", "Ištrinti")) }
            },
            dismissButton = { TextButton({ deleting = null }) { Text(tr("Cancel", "Atšaukti")) } },
        )
    }
}

@Composable
private fun DownloadRow(
    browser: Browser,
    download: Download,
    onDelete: () -> Unit,
    /** Something is told under the sheet. */
    onSaid: () -> Unit,
) {
    val context = LocalContext.current
    val downloads = browser.downloads
    val text = LocalChrome.current.onPopup
    val isMissing = download.id in downloads.missing
    val isHere = download.isDone && !isMissing
    val open = { if (!openDownload(context, browser, download)) onSaid() }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(TileShape)
            .clickable(isHere, tr("Open", "Atidaryti"), Role.Button, onClick = open)
            .heightIn(min = 60.dp)
            .padding(start = 12.dp),
        Arrangement.spacedBy(14.dp),
        Alignment.CenterVertically,
    ) {
        Icon(fileIcon(downloads.type(download)), null, Modifier.size(24.dp), tint = text.copy(alpha = if (isHere || download.isGoing) 0.9f else 0.45f))
        Column(Modifier.weight(1f).padding(vertical = 8.dp), Arrangement.spacedBy(2.dp)) {
            // The end tells what kind of file it is.
            Text(download.name, color = text, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
            val state = stateText(download, isMissing) { Formatter.formatShortFileSize(context, it) }
            Text(listOfNotNull(state, download.site?.let(Links::shortened)).joinToString(" · "), color = text.copy(alpha = 0.6f), fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (download.isGoing) {
                val progress = listOf(download).progress()
                val bar = Modifier.fillMaxWidth().padding(top = 4.dp).clearAndSetSemantics {}
                if (progress != null) LinearProgressIndicator({ progress }, bar) else LinearProgressIndicator(bar)
            }
        }
        if (download.isGoing) {
            IconButton(Icons.Close, tr("Cancel: ${download.name}", "Atšaukti: ${download.name}"), size = 48.dp, tint = text) { downloads.cancel(download.id) }
        } else {
            Box {
                var isOpen by remember { mutableStateOf(false) }

                fun act(action: () -> Unit) {
                    isOpen = false
                    action()
                }
                IconButton(Icons.More, tr("Actions: ${download.name}", "Veiksmai: ${download.name}"), size = 48.dp, tint = text) { isOpen = true }
                DropdownMenu(isOpen, { isOpen = false }) {
                    if (isHere) {
                        Entry(tr("Open", "Atidaryti"), Icons.Expand) { act(open) }
                        Entry(tr("Share", "Bendrinti"), Icons.Share) { act { if (!shareDownload(context, browser, download)) onSaid() } }
                    }
                    if (download.canRetry) Entry(tr("Try again", "Bandyti dar kartą"), Icons.Reload) { act { downloads.retry(download.id) } }
                    Entry(tr("Remove from list", "Pašalinti iš sąrašo"), Icons.Close) { act { downloads.forget(download.id) } }
                    if (isHere) {
                        HorizontalDivider()
                        Entry(tr("Delete file", "Ištrinti failą"), Icons.Trash) { act(onDelete) }
                    }
                }
            }
        }
    }
}

/** Opens the file in the app that is for such files. Returns whether it is opened; if not, the user is told why. */
internal fun openDownload(
    context: Context,
    browser: Browser,
    download: Download,
): Boolean {
    val type = browser.downloads.type(download)
    val problem =
        if (type == PROGRAM) {
            // Android installs only for apps with a permission for that. A browser that has it is an easier way in for bad ones.
            tr("Install the app from the phone's file manager", "Programą įdiek per telefono failų programą")
        } else {
            hand(context, download, tr("No app can open this file", "Nėra programos, kuri atidarytų šį failą")) { file -> Intent(Intent.ACTION_VIEW).setDataAndType(file.toUri(), type) }
        }
    problem?.let(browser::onPageMessage)
    return problem == null
}

private fun shareDownload(
    context: Context,
    browser: Browser,
    download: Download,
): Boolean {
    val problem =
        hand(context, download, tr("No app can accept this file", "Nėra programos, kuri priimtų šį failą")) { file ->
            val send = Intent(Intent.ACTION_SEND).setType(browser.downloads.type(download)).putExtra(Intent.EXTRA_STREAM, file.toUri())
            // The chooser passes the right to read only for what is here.
            send.clipData = ClipData.newRawUri(null, file.toUri())
            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            Intent.createChooser(send, null).putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(ComponentName(context, MainActivity::class.java)))
        }
    problem?.let(browser::onPageMessage)
    return problem == null
}

/** Starts what is made for the file, with the right to read it. Returns what to tell the user if that can't be done. */
private fun hand(
    context: Context,
    download: Download,
    nobody: String,
    intent: (file: String) -> Intent,
): String? =
    try {
        context.startActivity(intent(download.file.orEmpty()).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
        null
    } catch (_: ActivityNotFoundException) {
        nobody
    } catch (_: RuntimeException) {
        // It isn't ours to give any more.
        tr("Couldn't open the file", "Failo atidaryti nepavyko")
    }

/** Lets the user find a place for a file, when that is what they want for each. */
@Composable
internal fun AskWhere(downloads: Downloads) {
    // The system's screen may still be open while ours is made anew.
    var asked by rememberSaveable { mutableStateOf<String?>(null) }
    val choose =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val file = result.data?.data?.takeIf { it.scheme == "content" }
            downloads.asking?.takeIf { it.id == asked }?.answer(file) ?: downloads.forgetChosen(file)
        }
    val asking = downloads.asking ?: return
    LaunchedEffect(asking) {
        if (asked == asking.id) return@LaunchedEffect
        asked = asking.id
        try {
            choose.launch(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(asking.type).putExtra(Intent.EXTRA_TITLE, asking.name))
        } catch (_: ActivityNotFoundException) {
            asking.fail()
        }
    }
}
