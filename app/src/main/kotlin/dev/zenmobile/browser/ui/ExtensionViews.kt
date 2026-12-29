package dev.zenmobile.browser.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import dev.zenmobile.browser.pages.ExtensionButton
import dev.zenmobile.browser.pages.ExtensionQuestion
import dev.zenmobile.browser.pages.Extensions
import dev.zenmobile.browser.tr
import dev.zenmobile.browser.ui.settings.SettingsPane
import kotlinx.coroutines.delay
import org.mozilla.geckoview.GeckoView

internal val SCRIPTS_RISK: String
    get() = tr("Unverified scripts can be malicious or track what you do on sites. Only allow them if you trust the extension and the script source.", "Nepatikrinti scenarijai gali būti kenkėjiški arba sekti, ką veiki svetainėse. Leisk tik tada, jei plėtiniu ir scenarijų šaltiniu pasitiki.")

/** The picture of an extension, or a piece of a puzzle while there is none. */
@Composable
internal fun ExtensionIcon(
    picture: ImageBitmap?,
    tint: Color,
    size: Dp = 24.dp,
) = if (picture != null) Image(picture, null, Modifier.size(size)) else Icon(Icons.Puzzle, null, Modifier.size(size), tint = tint)

/** What extensions have for this page: a menu with a line for each of them. */
@Composable
internal fun ExtensionsButton(
    extensions: Extensions,
    buttons: List<ExtensionButton>,
    ui: ScreenUi,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(Icons.Puzzle, tr("Extensions", "Plėtiniai"), size = PILL_BUTTON, iconSize = 20.dp, tint = LocalChrome.current.faint) { open = true }
        DropdownMenu(open, { open = false }) {
            buttons.forEach { button ->
                DropdownMenuItem(
                    { Text(button.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    {
                        open = false
                        button.press()
                    },
                    leadingIcon = { ExtensionIcon(button.picture ?: extensions.icon(button.extension.id), MaterialTheme.colorScheme.onSurfaceVariant) },
                    trailingIcon = button.badge?.let { { Badge(it) } },
                    enabled = button.enabled,
                )
            }
            if (buttons.isNotEmpty()) HorizontalDivider()
            Entry(tr("Manage extensions", "Tvarkyti plėtinius"), Icons.Settings) {
                open = false
                ui.sheet = Sheet.Settings(SettingsPane.EXTENSIONS)
            }
        }
    }
}

@Composable
private fun Badge(text: String) =
    Text(
        text,
        Modifier.background(MaterialTheme.colorScheme.secondaryContainer, RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 1.dp),
        MaterialTheme.colorScheme.onSecondaryContainer,
        fontSize = 12.sp,
        maxLines = 1,
    )

/** The window an extension has opened from its button. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ExtensionWindow(extensions: Extensions) {
    val popup = extensions.popup ?: return
    key(popup) {
        // What is in it is scrolled, not the window: only its button or a touch beside it closes it.
        ModalBottomSheet(
            extensions::closePopup,
            sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded)),
            sheetMaxWidth = 480.dp,
            sheetGesturesEnabled = false,
            dragHandle = null,
        ) {
            ClearNavigationBar()
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp).heightIn(min = 52.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                ExtensionIcon(extensions.icon(popup.extension.id), MaterialTheme.colorScheme.onSurfaceVariant)
                Text(popup.extension.name, Modifier.weight(1f).semantics { heading() }, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                IconButton(Icons.Close, tr("Close", "Uždaryti"), tint = MaterialTheme.colorScheme.onSurface, onClick = extensions::closePopup)
            }
            val cover = MaterialTheme.colorScheme.surfaceContainerLow.toArgb()
            AndroidView(
                factory = { context ->
                    GeckoView(context).apply {
                        coverUntilFirstPaint(cover)
                        setSession(popup.session)
                    }
                },
                modifier = Modifier.fillMaxWidth().fillMaxHeight(0.75f).imePadding().navigationBarsPadding(),
                onRelease = { it.releaseSession() },
            )
        }
    }
}

/** What only the user can allow an extension. */
@Composable
internal fun ExtensionQuestions(extensions: Extensions) {
    val question = extensions.question ?: return
    key(question) {
        val name = question.extension.name
        val can = if (question.kind == ExtensionQuestion.Kind.INSTALL) texts(question.wants) else askedTexts(question.wants)
        val told = question.wants.data.filter { it != ExtensionQuestion.USE || !question.asksAboutUse }
        val data = told.mapNotNull(::dataText)
        var tellsAboutUse by remember { mutableStateOf(false) }
        // A tap meant for what was here a moment ago mustn't be taken for the answer.
        var ready by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            delay(GUARD_MS)
            ready = true
        }
        AlertDialog(
            question::refuse,
            icon = { ExtensionIcon(extensions.icon(question.extension.id), MaterialTheme.colorScheme.secondary, 32.dp) },
            title = {
                Text(
                    when (question.kind) {
                        ExtensionQuestion.Kind.INSTALL -> tr("Install “$name”?", "Įdiegti „$name“?")
                        ExtensionQuestion.Kind.UPDATE -> tr("Update “$name”?", "Atnaujinti „$name“?")
                        ExtensionQuestion.Kind.MORE -> tr("“$name” wants more permissions", "„$name“ prašo daugiau leidimų")
                    },
                )
            },
            text = {
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                    if (can.isNotEmpty()) {
                        Text(if (question.kind == ExtensionQuestion.Kind.UPDATE) tr("The new version will also be able to:", "Naujoji versija galės ir:") else tr("It will be able to:", "Jis galės:"))
                        can.forEach { Point(it) }
                    }
                    if ("userScripts" in question.wants.permissions) Text(SCRIPTS_RISK)
                    when {
                        data.isNotEmpty() -> {
                            Text(tr("The developer says it collects:", "Kūrėjas teigia, kad renka:"))
                            data.forEach { Point(it) }
                        }
                        "none" in told -> Text(tr("The developer says it collects no data.", "Kūrėjas teigia, kad jokių duomenų nerenka."))
                    }
                    if (can.isEmpty() && question.kind == ExtensionQuestion.Kind.INSTALL) Text(tr("It doesn't need any special permissions.", "Ypatingų leidimų jam nereikia."))
                    if (question.asksAboutUse) {
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(tellsAboutUse, role = Role.Checkbox) { tellsAboutUse = it },
                            Arrangement.spacedBy(12.dp),
                            Alignment.CenterVertically,
                        ) {
                            Checkbox(tellsAboutUse, null)
                            Text(tr("Send technical and usage data to the developer", "Siųsti kūrėjui techninius ir naudojimo duomenis"))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton({ question.allow(tellsAboutUse) }, enabled = ready) {
                    Text(
                        when (question.kind) {
                            ExtensionQuestion.Kind.INSTALL -> tr("Install", "Įdiegti")
                            ExtensionQuestion.Kind.UPDATE -> tr("Update", "Atnaujinti")
                            ExtensionQuestion.Kind.MORE -> tr("Allow", "Leisti")
                        },
                    )
                }
            },
            dismissButton = { TextButton(question::refuse) { Text(if (question.kind == ExtensionQuestion.Kind.MORE) tr("Don't allow", "Neleisti") else tr("Cancel", "Atšaukti")) } },
        )
    }
}

/** One of several things in a text. */
@Composable
private fun Point(text: String) =
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("•")
        Text(text, Modifier.weight(1f))
    }
