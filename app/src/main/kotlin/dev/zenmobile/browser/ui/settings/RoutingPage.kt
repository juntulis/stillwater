package dev.zenmobile.browser.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.zenmobile.browser.Browser
import dev.zenmobile.browser.model.Patterns
import dev.zenmobile.browser.model.Route
import dev.zenmobile.browser.model.Routing
import dev.zenmobile.browser.model.Space
import dev.zenmobile.browser.tr
import dev.zenmobile.browser.ui.IconButton
import dev.zenmobile.browser.ui.Icons
import dev.zenmobile.browser.ui.SpaceIcon
import java.util.UUID

/** Zen's window of the same name: which links open in which workspace. */
internal fun Cards.routing(
    browser: Browser,
    nav: SettingsNav,
) {
    val settings = browser.settings
    val routing = settings.routing
    val spaces = browser.state.spaces
    card(tr("Rules", "Taisyklės"), tr("The first rule that fits a link is used.", "Nuorodai galioja pirma jai tinkanti taisyklė.")) {
        if (routing.routes.isEmpty()) nothing(tr("No rules yet", "Taisyklių dar nėra"), tr("Add a site you always want to open in the same space.", "Pridėk svetainei, kurią visada nori atidaryti toje pačioje erdvėje."))
        routing.routes.forEach { route ->
            row(route.reference) {
                Line(
                    route.reference,
                    "${route.match.text} · ${placeName(route.openIn, spaces)}",
                    Modifier.clickable(role = Role.Button, onClickLabel = tr("Change", "Keisti")) { nav.dialog = { close -> RouteDialog(browser, route, close) } },
                ) {
                    IconButton(Icons.Trash, tr("Remove rule “${route.reference}”", "Pašalinti taisyklę „${route.reference}“"), size = 48.dp, iconSize = 20.dp, tint = LocalSettingsColors.current.muted) {
                        settings.routing = settings.routing.without(route.id)
                    }
                }
            }
        }
        button(tr("New rule…", "Nauja taisyklė…")) { nav.dialog = { close -> RouteDialog(browser, null, close) } }
    }
    card(tr("When there is no rule", "Kai taisyklės nėra")) {
        choice(
            tr("Links from other apps", "Nuorodos iš kitų programų"),
            (listOf(Routing.LITTLE, Routing.RECENT) + spaces.map { it.id }).map { it to placeName(it, spaces) },
            placeNow(routing.external, spaces),
            tr("Other links open in the current space.", "Kitos nuorodos atsidaro dabartinėje erdvėje."),
        ) { settings.routing = settings.routing.copy(external = it) }
    }
}

private val Route.Match.text: String
    get() =
        when (this) {
            Route.Match.CONTAINS -> tr("Address contains", "Adrese yra")
            Route.Match.EQUAL -> tr("Full address", "Visas adresas")
            Route.Match.REGEX -> "RegEx"
        }

/** A workspace that is gone counts as the one in use, as in Zen. */
internal fun placeNow(
    openIn: String,
    spaces: List<Space>,
): String = if (openIn == Routing.LITTLE || spaces.any { it.id == openIn }) openIn else Routing.RECENT

private fun placeName(
    openIn: String,
    spaces: List<Space>,
): String = if (openIn == Routing.LITTLE) "Little Zen" else spaces.firstOrNull { it.id == openIn }?.name ?: tr("Current space", "Dabartinė erdvė")

/** Adds a rule or changes an [old] one. */
@Composable
private fun RouteDialog(
    browser: Browser,
    old: Route?,
    onClose: () -> Unit,
) {
    val settings = browser.settings
    val id = remember { old?.id ?: UUID.randomUUID().toString() }
    val typed = rememberTextFieldState(old?.reference.orEmpty())
    var match by remember { mutableStateOf(old?.match ?: Route.Match.CONTAINS) }
    var openIn by remember { mutableStateOf(old?.openIn ?: Routing.RECENT) }
    val reference = typed.text.trim().toString()
    val wrong = match == Route.Match.REGEX && reference.isNotEmpty() && !Patterns.isValid(reference)
    val ready = reference.isNotEmpty() && !wrong

    fun done() {
        if (!ready) return
        settings.routing = settings.routing.with(Route(id, reference, openIn, match))
        onClose()
    }
    SettingsDialog(
        if (old == null) tr("New rule", "Nauja taisyklė") else tr("Rule", "Taisyklė"),
        onClose,
        {
            if (old != null) {
                SettingsButton(tr("Remove", "Pašalinti")) {
                    onClose()
                    settings.routing = settings.routing.without(id)
                }
            }
            SettingsButton(tr("Cancel", "Atšaukti"), onClick = onClose)
            SettingsButton(if (old == null) tr("Add", "Pridėti") else tr("Save", "Išsaugoti"), primary = true, enabled = ready, onClick = ::done)
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(tr("What to match", "Ką lyginti"), fontSize = 14.sp)
            FlowRow(Modifier.selectableGroup(), Arrangement.spacedBy(8.dp)) {
                Route.Match.entries.forEach {
                    ButtonFace(
                        it.text,
                        Modifier.minimumInteractiveComponentSize().clip(PaneShape).selectable(it == match, role = Role.RadioButton) { match = it },
                        primary = it == match,
                    )
                }
            }
        }
        SettingsField(
            typed,
            if (match == Route.Match.REGEX) tr("Regex pattern", "RegEx šablonas") else tr("Address", "Adresas"),
            placeholder = if (match == Route.Match.REGEX) "zen-browser\\.app" else "zen-browser.app",
            problem = if (wrong) tr("Invalid pattern.", "Šablonas neteisingas.") else null,
            keyboard = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Uri),
            onDone = ::done,
        )
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(tr("Where to open", "Kur atidaryti"), fontSize = 14.sp)
            PlacePicker(openIn, browser.state.spaces) { openIn = it }
            if (openIn == Routing.LITTLE) Note(tr("Only for links from other apps. Others open in the current space.", "Tik nuorodoms iš kitų programų. Kitos atsidarys dabartinėje erdvėje."))
        }
    }
}

@Composable
private fun PlacePicker(
    chosen: String,
    spaces: List<Space>,
    onChoose: (String) -> Unit,
) {
    val colors = LocalSettingsColors.current
    val name = placeName(chosen, spaces)
    var open by remember { mutableStateOf(false) }

    @Composable
    fun Place(
        id: String,
        icon: @Composable () -> Unit = {},
    ) = DropdownMenuItem(
        { Text(placeName(id, spaces)) },
        {
            open = false
            onChoose(id)
        },
        leadingIcon = { Box(Modifier.size(20.dp)) { icon() } },
        trailingIcon = if (id == placeNow(chosen, spaces)) ({ Icon(Icons.Check, tr("Selected", "Pasirinkta"), Modifier.size(18.dp)) }) else null,
    )
    Box {
        ButtonFace(
            name,
            Modifier.fillMaxWidth().minimumInteractiveComponentSize().clip(PaneShape).clickable(role = Role.DropdownList) { open = true }.semantics { contentDescription = tr("Where to open: $name", "Kur atidaryti: $name") },
        ) { Icon(Icons.Unfold, null, Modifier.size(16.dp), tint = colors.muted) }
        DropdownMenu(open, { open = false }, shape = CardShape, containerColor = colors.sidebar) {
            Place(Routing.LITTLE) { Icon(Icons.Link, null, tint = colors.text) }
            HorizontalDivider()
            Place(Routing.RECENT)
            spaces.forEach { space -> Place(space.id) { SpaceIcon(space.icon, colors.text) } }
        }
    }
}
