package dev.zenmobile.browser.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.net.Uri
import android.text.format.DateFormat
import android.webkit.MimeTypeMap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.zenmobile.browser.R
import dev.zenmobile.browser.pages.AppQuestion
import dev.zenmobile.browser.pages.FieldValues
import dev.zenmobile.browser.pages.FilesQuestion
import dev.zenmobile.browser.pages.LinkQuestion
import dev.zenmobile.browser.pages.Links
import dev.zenmobile.browser.pages.Pages
import dev.zenmobile.browser.pages.PermissionQuestion
import dev.zenmobile.browser.pages.PromptQuestion
import dev.zenmobile.browser.pages.Question
import dev.zenmobile.browser.pages.share
import kotlinx.coroutines.delay
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.GeckoSession.PromptDelegate.AlertPrompt
import org.mozilla.geckoview.GeckoSession.PromptDelegate.AuthPrompt
import org.mozilla.geckoview.GeckoSession.PromptDelegate.BeforeUnloadPrompt
import org.mozilla.geckoview.GeckoSession.PromptDelegate.ButtonPrompt
import org.mozilla.geckoview.GeckoSession.PromptDelegate.ChoicePrompt
import org.mozilla.geckoview.GeckoSession.PromptDelegate.ColorPrompt
import org.mozilla.geckoview.GeckoSession.PromptDelegate.DateTimePrompt
import org.mozilla.geckoview.GeckoSession.PromptDelegate.FilePrompt
import org.mozilla.geckoview.GeckoSession.PromptDelegate.RepostConfirmPrompt
import org.mozilla.geckoview.GeckoSession.PromptDelegate.TextPrompt
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.ChronoUnit
import android.graphics.Color as AndroidColor

/** Dialogs the page on screen asks for: alert, confirm, text, sign-in, choice, date, colour, file, link menu. */
@Composable
fun PagePrompts(pages: Pages) {
    // Always here, so that a picked file finds its way back.
    val pickFile = rememberFilePicker(pages)
    AskPhone(pages)
    AskWhere(pages.owner.downloads)
    val question = pages.question ?: return
    key(question) {
        when (question) {
            is LinkQuestion -> LinkMenu(question)
            is AppQuestion -> AppDialog(question)
            is FilesQuestion -> FilesDialog(question)
            is PermissionQuestion -> PermissionDialog(question)
            is PromptQuestion -> Prompt(question, pickFile)
        }
    }
}

@Composable
private fun Prompt(
    question: PromptQuestion,
    pickFile: (PromptQuestion, FilePrompt) -> Unit,
) {
    val cancel = stringResource(R.string.pages_cancel)
    when (val prompt = question.prompt) {
        is AlertPrompt -> PageDialog(question, onYes = question::dismiss) { Text(prompt.message.orEmpty()) }
        is ButtonPrompt ->
            PageDialog(
                question,
                onYes = { question.answer { prompt.confirm(ButtonPrompt.Type.POSITIVE) } },
                no = cancel,
                onNo = { question.answer { prompt.confirm(ButtonPrompt.Type.NEGATIVE) } },
            ) { Text(prompt.message.orEmpty()) }
        is TextPrompt -> TextDialog(question, prompt)
        is AuthPrompt -> SignInDialog(question, prompt)
        is ChoicePrompt -> ChoiceDialog(question, prompt)
        is DateTimePrompt -> DateTimeDialog(question, prompt)
        is ColorPrompt -> ColorDialog(question, prompt)
        is FilePrompt -> LaunchedEffect(question) { pickFile(question, prompt) }
        is BeforeUnloadPrompt ->
            PageDialog(
                question,
                title = stringResource(R.string.pages_leave),
                yes = stringResource(R.string.pages_leave_yes),
                onYes = { question.answer { prompt.confirm(AllowOrDeny.ALLOW) } },
                no = stringResource(R.string.pages_leave_no),
                onNo = { question.answer { prompt.confirm(AllowOrDeny.DENY) } },
            ) { Text(stringResource(R.string.pages_leave_text)) }
        is RepostConfirmPrompt ->
            PageDialog(
                question,
                title = stringResource(R.string.pages_repost),
                yes = stringResource(R.string.pages_repost_yes),
                onYes = { question.answer { prompt.confirm(AllowOrDeny.ALLOW) } },
                no = cancel,
                onNo = { question.answer { prompt.confirm(AllowOrDeny.DENY) } },
            ) { Text(stringResource(R.string.pages_repost_text)) }
    }
}

@Composable
private fun siteOf(question: Question): String = question.site?.let(Links::shortened) ?: stringResource(R.string.pages_this_page)

/** The look all questions share. The title is the site that asks, unless there is a better one. */
@Composable
private fun PageDialog(
    question: Question,
    onYes: () -> Unit,
    title: String = siteOf(question),
    yes: String = stringResource(R.string.pages_ok),
    no: String? = null,
    onNo: () -> Unit = question::dismiss,
    /** The user went away from it without any answer. */
    onLeave: () -> Unit = onNo,
    onClear: (() -> Unit)? = null,
    /** Yes gives something away: a tap meant for the page, where this has just appeared, mustn't be taken for it. */
    guarded: Boolean = false,
    content: @Composable () -> Unit,
) {
    var ready by remember { mutableStateOf(!guarded) }
    if (!ready) {
        LaunchedEffect(Unit) {
            delay(GUARD_MS)
            ready = true
        }
    }
    AlertDialog(
        onDismissRequest = onLeave,
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = { Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) { content() } },
        confirmButton = { TextButton(onYes, enabled = ready) { Text(yes) } },
        dismissButton = {
            Row {
                onClear?.let { TextButton(it) { Text(stringResource(R.string.pages_clear)) } }
                no?.let { TextButton(onNo) { Text(it) } }
            }
        },
    )
}

/** `security.notification_enable_delay` */
internal const val GUARD_MS = 500L

@Composable
private fun AppDialog(question: AppQuestion) =
    PageDialog(
        question,
        title = stringResource(R.string.pages_app),
        yes = stringResource(R.string.pages_app_yes),
        onYes = question::open,
        no = stringResource(R.string.pages_cancel),
        guarded = true,
    ) {
        Text(stringResource(R.string.pages_app_text, siteOf(question)))
        Text(question.url, Modifier.padding(top = 8.dp), maxLines = 4, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
    }

@Composable
private fun FilesDialog(question: FilesQuestion) =
    PageDialog(
        question,
        title = question.site?.let { stringResource(R.string.pages_files, Links.shortened(it)) } ?: stringResource(R.string.pages_files_nameless),
        yes = stringResource(R.string.pages_allow),
        onYes = question::allow,
        no = stringResource(R.string.pages_refuse),
        guarded = true,
    ) { Text(stringResource(R.string.pages_files_text)) }

@Composable
private fun PermissionDialog(question: PermissionQuestion) {
    var camera by remember { mutableIntStateOf(0) }
    PageDialog(
        question,
        yes = stringResource(R.string.pages_allow),
        onYes = { question.allow(camera) },
        no = stringResource(R.string.pages_refuse),
        onNo = question::refuse,
        onLeave = question::dismiss,
        guarded = true,
    ) {
        val inside = question.inside
        val asker =
            when {
                inside == null -> stringResource(R.string.pages_wants_site)
                inside.isEmpty() -> stringResource(R.string.pages_wants_nameless)
                else -> stringResource(R.string.pages_wants_inside, Links.shortened(inside))
            }
        Text(stringResource(question.want.text, asker))
        if (question.isRemembered) Text(stringResource(R.string.pages_wants_remembered), Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodySmall)
        if (question.cameras.size > 1) {
            val names = cameraNames(question.cameras, stringResource(R.string.pages_camera_front), stringResource(R.string.pages_camera_back), stringResource(R.string.pages_camera))
            Column(Modifier.padding(top = 8.dp).selectableGroup()) {
                names.forEachIndexed { index, name ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .selectable(index == camera, role = Role.RadioButton) { camera = index }
                            .heightIn(min = 48.dp),
                        Arrangement.spacedBy(12.dp),
                        Alignment.CenterVertically,
                    ) {
                        RadioButton(index == camera, onClick = null)
                        Text(name)
                    }
                }
            }
        }
    }
}

/** Android calls them something like `Camera 1, Facing front`. Those that would be called the same get numbers. */
internal fun cameraNames(
    cameras: List<String>,
    front: String,
    back: String,
    other: String,
): List<String> {
    val names = cameras.map { if (it.contains("front", ignoreCase = true)) front else if (it.contains("back", ignoreCase = true)) back else other }
    return names.mapIndexed { index, name -> if (names.count { it == name } == 1) name else "$name ${names.take(index).count { it == name } + 1}" }
}

/** Shows Android's own question when something it guards is needed. */
@Composable
private fun AskPhone(pages: Pages) {
    val phone = pages.phone
    // Android may still be asking while the screen is made anew.
    var asked by rememberSaveable { mutableStateOf<String?>(null) }
    val ask =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            phone.next?.takeIf { it.id == asked }?.let(phone::answered)
        }
    val request = phone.next ?: return
    LaunchedEffect(request) {
        if (asked == request.id) return@LaunchedEffect
        asked = request.id
        request.isAsked = true
        ask.launch(request.permissions.toTypedArray())
    }
}

@Composable
private fun TextDialog(
    question: PromptQuestion,
    prompt: TextPrompt,
) {
    var text by remember { mutableStateOf(prompt.defaultValue.orEmpty()) }
    val focus = remember { FocusRequester() }
    val done = { question.answer { prompt.confirm(text) } }
    PageDialog(question, onYes = done, no = stringResource(R.string.pages_cancel)) {
        LaunchedEffect(Unit) { focus.requestFocus() }
        prompt.message?.takeIf(String::isNotBlank)?.let { Text(it, Modifier.padding(bottom = 12.dp)) }
        OutlinedTextField(
            text,
            { text = it },
            Modifier.fillMaxWidth().focusRequester(focus),
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions { done() },
        )
    }
}

@Composable
private fun SignInDialog(
    question: PromptQuestion,
    prompt: AuthPrompt,
) {
    val options = prompt.authOptions
    val onlyPassword = options.flags and AuthPrompt.AuthOptions.Flags.ONLY_PASSWORD != 0
    var user by remember { mutableStateOf(options.username.orEmpty()) }
    // Not the kind that is saved with the screen: a password shouldn't leave the memory.
    val password = remember { TextFieldState(options.password.orEmpty()) }
    val done = {
        val word = password.text.toString()
        question.answer { if (onlyPassword) prompt.confirm(word) else prompt.confirm(user, word) }
    }
    PageDialog(question, onYes = done, yes = stringResource(R.string.pages_sign_in_button), no = stringResource(R.string.pages_cancel)) {
        Text(stringResource(R.string.pages_sign_in))
        if (options.flags and AuthPrompt.AuthOptions.Flags.PREVIOUS_FAILED != 0) Warning(R.string.pages_sign_in_wrong)
        if (options.level == AuthPrompt.AuthOptions.Level.NONE) Warning(R.string.pages_sign_in_plain)
        if (!onlyPassword) {
            OutlinedTextField(
                user,
                { user = it },
                Modifier.fillMaxWidth().padding(top = 12.dp),
                label = { Text(stringResource(R.string.pages_user)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
            )
        }
        OutlinedSecureTextField(
            password,
            Modifier.fillMaxWidth().padding(top = 8.dp),
            label = { Text(stringResource(R.string.pages_password)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
            onKeyboardAction = { done() },
        )
    }
}

@Composable
private fun Warning(
    @StringRes text: Int,
) = Text(stringResource(text), Modifier.padding(top = 4.dp), color = MaterialTheme.colorScheme.error)

/** A choice in a flat list: groups are headings with their items below. */
private class ChoiceRow(
    val choice: ChoicePrompt.Choice,
    val inGroup: Boolean,
    val enabled: Boolean,
)

private fun rows(
    choices: Array<out ChoicePrompt.Choice>,
    inGroup: Boolean = false,
    enabled: Boolean = true,
): List<ChoiceRow> =
    choices.flatMap { choice ->
        val usable = enabled && !choice.disabled
        listOf(ChoiceRow(choice, inGroup, usable)) + choice.items?.let { rows(it, inGroup = true, enabled = usable) }.orEmpty()
    }

@Composable
private fun ChoiceDialog(
    question: PromptQuestion,
    prompt: ChoicePrompt,
) {
    val rows = remember(prompt) { rows(prompt.choices) }
    val multiple = prompt.type == ChoicePrompt.Type.MULTIPLE
    var picked by remember(prompt) {
        mutableStateOf(rows.filter { it.choice.selected && it.choice.items == null }.map { it.choice.id }.toSet())
    }
    val message = prompt.message?.takeIf(String::isNotBlank)
    AlertDialog(
        onDismissRequest = question::dismiss,
        title = message?.let { { Text(it, style = MaterialTheme.typography.titleLarge) } },
        text = {
            LazyColumn {
                items(rows) { row ->
                    val choice = row.choice
                    when {
                        choice.separator -> HorizontalDivider(Modifier.padding(vertical = 4.dp))
                        choice.items != null -> Text(choice.label, Modifier.padding(top = 16.dp, bottom = 4.dp), style = MaterialTheme.typography.labelLarge)
                        else ->
                            ChoiceItem(row, choice.id in picked, multiple, plain = prompt.type == ChoicePrompt.Type.MENU) {
                                when {
                                    !multiple -> question.answer { prompt.confirm(choice.id) }
                                    choice.id in picked -> picked -= choice.id
                                    else -> picked += choice.id
                                }
                            }
                    }
                }
            }
        },
        confirmButton = {
            if (multiple) {
                TextButton({ question.answer { prompt.confirm(picked.toTypedArray()) } }) { Text(stringResource(R.string.pages_done)) }
            }
        },
        dismissButton = { TextButton(question::dismiss) { Text(stringResource(R.string.pages_cancel)) } },
    )
}

@Composable
private fun ChoiceItem(
    row: ChoiceRow,
    picked: Boolean,
    multiple: Boolean,
    plain: Boolean,
    onPick: () -> Unit,
) {
    val pickable =
        when {
            multiple -> Modifier.toggleable(picked, row.enabled, Role.Checkbox) { onPick() }
            plain -> Modifier.clickable(row.enabled, role = Role.Button, onClick = onPick)
            else -> Modifier.selectable(picked, row.enabled, Role.RadioButton, onClick = onPick)
        }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .then(pickable)
            .heightIn(min = 48.dp)
            .padding(start = if (row.inGroup) 12.dp else 0.dp),
        Arrangement.spacedBy(12.dp),
        Alignment.CenterVertically,
    ) {
        if (multiple) Checkbox(picked, null, enabled = row.enabled) else if (!plain) RadioButton(picked, null, enabled = row.enabled)
        Text(row.choice.label, Modifier.padding(vertical = 8.dp).alpha(if (row.enabled) 1f else 0.4f), style = MaterialTheme.typography.bodyLarge)
    }
}

/** The day, then the time, whichever the field has. */
@Composable
private fun DateTimeDialog(
    question: PromptQuestion,
    prompt: DateTimePrompt,
) {
    val type = prompt.type
    var day by remember { mutableStateOf(if (type == DateTimePrompt.Type.TIME) LocalDate.now() else null) }

    fun answer(
        date: LocalDate,
        time: LocalTime,
    ) = question.answer { prompt.confirm(FieldValues.format(type, date, time)) }

    val clear = { question.answer { prompt.confirm("") } }
    val picked = day
    if (picked != null) {
        TimeDialog(question, FieldValues.time(type, prompt.defaultValue) ?: LocalTime.now().truncatedTo(ChronoUnit.MINUTES), clear) { answer(picked, it) }
    } else {
        val hasTime = type == DateTimePrompt.Type.DATETIME_LOCAL
        DayDialog(question, prompt, stringResource(if (hasTime) R.string.pages_next else R.string.pages_ok), clear) {
            if (hasTime) day = it else answer(it, LocalTime.MIDNIGHT)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeDialog(
    question: PromptQuestion,
    start: LocalTime,
    onClear: () -> Unit,
    onPick: (LocalTime) -> Unit,
) {
    val state = rememberTimePickerState(start.hour, start.minute, DateFormat.is24HourFormat(LocalContext.current))
    PageDialog(
        question,
        title = stringResource(R.string.pages_time),
        // Left as it was, it keeps the seconds that can't be seen here.
        onYes = { onPick(start.takeIf { it.hour == state.hour && it.minute == state.minute } ?: LocalTime.of(state.hour, state.minute)) },
        no = stringResource(R.string.pages_cancel),
        onClear = onClear,
    ) { TimePicker(state) }
}

private const val DAY_MS = 86_400_000L

@OptIn(ExperimentalMaterial3Api::class)
private class Limits(
    private val type: Int,
    private val min: LocalDate?,
    private val max: LocalDate?,
) : SelectableDates {
    fun allows(day: LocalDate) = FieldValues.allows(type, day, min, max)

    /** The day the calendar opens on when the field is empty. */
    fun start(): LocalDate? = LocalDate.now().takeIf(::allows) ?: min ?: max

    override fun isSelectableDate(utcTimeMillis: Long) = allows(day(utcTimeMillis))

    override fun isSelectableYear(year: Int) = (min == null || year >= min.year) && (max == null || year <= max.year)
}

private fun day(utcMillis: Long): LocalDate = LocalDate.ofEpochDay(Math.floorDiv(utcMillis, DAY_MS))

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DayDialog(
    question: PromptQuestion,
    prompt: DateTimePrompt,
    yes: String,
    onClear: () -> Unit,
    onPick: (LocalDate) -> Unit,
) {
    val type = prompt.type
    val limits = remember { Limits(type, FieldValues.date(type, prompt.minValue), FieldValues.date(type, prompt.maxValue)) }
    val start = remember { FieldValues.date(type, prompt.defaultValue) ?: limits.start() }
    val state =
        rememberDatePickerState(
            initialSelectedDateMillis = start?.takeIf { it.year in DatePickerDefaults.YearRange }?.let { it.toEpochDay() * DAY_MS },
            selectableDates = limits,
        )
    val chosen = state.selectedDateMillis?.let(::day)?.takeIf(limits::allows)
    DatePickerDialog(
        onDismissRequest = question::dismiss,
        confirmButton = { TextButton({ chosen?.let(onPick) }, enabled = chosen != null) { Text(yes) } },
        dismissButton = {
            Row {
                TextButton(onClear) { Text(stringResource(R.string.pages_clear)) }
                TextButton(question::dismiss) { Text(stringResource(R.string.pages_cancel)) }
            }
        },
    ) { DatePicker(state, Modifier.verticalScroll(rememberScrollState())) }
}

private val palette =
    listOf("#d92121", "#f76f53", "#f9a03f", "#f7d046", "#4caf50", "#26a69a", "#2196f3", "#5c6bc0", "#9c27b0", "#ec407a", "#000000", "#808080", "#ffffff")

private fun hsv(color: String?): FloatArray = FloatArray(3).also { AndroidColor.colorToHSV(FieldValues.color(color), it) }

@Composable
private fun ColorDialog(
    question: PromptQuestion,
    prompt: ColorPrompt,
) {
    val start = remember { hsv(prompt.defaultValue) }
    val hue = remember { SliderState(start[0], trackRange = 0f..360f) }
    val saturation = remember { SliderState(start[1]) }
    val brightness = remember { SliderState(start[2]) }
    val color = Color.hsv(hue.value, saturation.value, brightness.value)
    PageDialog(
        question,
        title = stringResource(R.string.pages_color),
        onYes = { question.answer { prompt.confirm(FieldValues.hex(color.toArgb())) } },
        no = stringResource(R.string.pages_cancel),
    ) {
        Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp)).background(color))
        FlowRow(Modifier.padding(vertical = 12.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) {
            (prompt.predefinedValues?.takeIf { it.isNotEmpty() }?.toList() ?: palette).forEach { value ->
                Box(
                    Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color(FieldValues.color(value) or (0xff shl 24)))
                        .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                        .semantics { contentDescription = value }
                        .clickable(role = Role.Button) {
                            hsv(value).let { (h, s, v) ->
                                hue.value = h
                                saturation.value = s
                                brightness.value = v
                            }
                        },
                )
            }
        }
        ColorSlider(R.string.pages_color_hue, hue)
        ColorSlider(R.string.pages_color_saturation, saturation)
        ColorSlider(R.string.pages_color_brightness, brightness)
    }
}

@Composable
private fun ColorSlider(
    @StringRes name: Int,
    state: SliderState,
) {
    val label = stringResource(name)
    Text(label)
    Slider(state, onValueChange = { state.value = it }, modifier = Modifier.semantics { contentDescription = label })
}

/** Opens the system's file picker for a question, once. */
@Composable
private fun rememberFilePicker(pages: Pages): (PromptQuestion, FilePrompt) -> Unit {
    val context = LocalContext.current.applicationContext

    fun picked(files: List<Uri>) {
        val question = pages.questions.pickingFile() ?: return
        val prompt = question.prompt as? FilePrompt ?: return
        when {
            files.isEmpty() -> question.dismiss()
            prompt.type == FilePrompt.Type.SINGLE -> question.answer { prompt.confirm(context, files.first()) }
            else -> question.answer { prompt.confirm(context, files.toTypedArray()) }
        }
    }
    val one = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { picked(listOfNotNull(it)) }
    val many = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { picked(it) }
    return { question, prompt ->
        if (!question.pickingFile) {
            question.pickingFile = true
            val extensions = MimeTypeMap.getSingleton()
            val types = FieldValues.mimeTypes(prompt.mimeTypes?.toList().orEmpty(), extensions::getMimeTypeFromExtension).toTypedArray()
            try {
                if (prompt.type == FilePrompt.Type.SINGLE) one.launch(types) else many.launch(types)
            } catch (_: ActivityNotFoundException) {
                question.dismiss()
            }
        }
    }
}

/** What to do with the link or the picture under a long press. */
@Composable
private fun LinkMenu(question: LinkQuestion) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = question::dismiss,
        title = { Text(question.link ?: question.image.orEmpty(), maxLines = 3, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium) },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                question.link?.let { link ->
                    if (question.opensInTab) {
                        MenuItem(R.string.pages_open_tab) { question.open(link) }
                        if (question.opensOver) MenuItem(R.string.pages_open_over) { question.open(link, Pages.Opening.OVER) }
                        if (question.opensBeside) MenuItem(R.string.pages_open_beside) { question.open(link, Pages.Opening.BESIDE) }
                        if (question.canSave) MenuItem(R.string.pages_save_link) { question.save(link, isImage = false) }
                    }
                    MenuItem(R.string.pages_copy_link) {
                        question.dismiss()
                        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(null, link))
                    }
                    MenuItem(R.string.pages_share) {
                        question.dismiss()
                        share(context, link)
                    }
                }
                question.image?.let { image ->
                    MenuItem(R.string.pages_open_image) { question.open(image) }
                    if (question.canSave) MenuItem(R.string.pages_save_image) { question.save(image, isImage = true) }
                }
            }
        },
        confirmButton = {},
    )
}

@Composable
private fun MenuItem(
    @StringRes text: Int,
    onClick: () -> Unit,
) = Row(
    Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(12.dp))
        .clickable(role = Role.Button, onClick = onClick)
        .heightIn(min = 52.dp),
    verticalAlignment = Alignment.CenterVertically,
) { Text(stringResource(text), style = MaterialTheme.typography.bodyLarge) }
