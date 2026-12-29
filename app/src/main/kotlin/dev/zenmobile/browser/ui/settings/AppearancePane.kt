package dev.zenmobile.browser.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.zenmobile.browser.Browser
import dev.zenmobile.browser.settings.EngineSettings.SiteColors
import dev.zenmobile.browser.settings.Settings.Compact
import dev.zenmobile.browser.settings.Settings.Layout
import dev.zenmobile.browser.tr

internal fun Cards.appearance(browser: Browser) {
    val settings = browser.settings
    card(tr("Layout", "Išdėstymas")) {
        val note = tr(
            "For wide screens, like when your phone is unfolded. On narrow screens, the sidebar always slides over the page.",
            "Plačiam ekranui, pvz., kai telefonas išlankstytas. Siaurame šoninė juosta visada išslenka virš puslapio.",
        )
        row(tr("Toolbar layout", "Juostų išdėstymas"), note, "layout toolbar sidebar" + Layout.entries.joinToString("") { " ${it.title}" }) {
            Column(Modifier.padding(12.dp), Arrangement.spacedBy(8.dp)) {
                LayoutPicker(settings.layout, settings.sidebarOnRight) { settings.layout = it }
                Note(note, Modifier.padding(horizontal = 4.dp))
            }
        }
        choice(
            tr("Compact Mode", "Kompaktinis režimas"),
            listOf(Compact.OFF to tr("Off", "Išjungtas"), Compact.SIDEBAR to tr("Hide sidebar", "Be šoninės juostos"), Compact.TOOLBAR to tr("Hide address bar", "Be adreso juostos"), Compact.BOTH to tr("Hide both", "Be abiejų"))
                .filter { (compact, _) -> settings.layout != Layout.SINGLE || !compact.toolbar },
            settings.compact,
            tr("On a wide screen. A hidden bar appears over the page when you need it.", "Plačiame ekrane. Paslėpta juosta atsiranda virš puslapio, kai jos prireikia."),
            "compact sidebar toolbar paslėpti slėpti prišvartuota kompaktiškas",
        ) { settings.compact = it }
        switch(tr("Sidebar on the right", "Šoninė juosta dešinėje"), settings.sidebarOnRight, words = "sidebar skirtukai kairėje pusė") { settings.sidebarOnRight = it }
        switch(
            tr("Pull out the sidebar by swiping across the page", "Ištraukti juostą braukiant per puslapį"),
            settings.sidebarOverPage,
            tr(
                "When the sidebar is hidden. Pages that scroll sideways on their own keep the swipe for themselves.",
                "Kai šoninės juostos nematyti. Puslapiai, kurie patys slenka į šoną, braukimą pasilieka sau.",
            ),
            "sidebar gestas swipe perbraukti",
        ) { settings.sidebarOverPage = it }
        choice(
            tr("Address bar", "Adreso juosta"),
            listOf(false to tr("At the bottom", "Apačioje"), true to tr("At the top", "Viršuje")),
            settings.toolbarOnTop,
            tr("On a narrow screen, or when “Single toolbar” is hidden.", "Siaurame ekrane arba kai „Viena juosta“ paslėpta."),
            "url toolbar",
        ) { settings.toolbarOnTop = it }
    }
    card(tr("New tab button", "Naujo skirtuko mygtukas")) {
        switch(tr("Show in the tab list", "Rodyti skirtukų sąraše"), settings.newTabButton, tr(
            "When it's off, the button stays at the top of the sidebar.",
            "Išjungus jis lieka šoninės juostos viršuje.",
        ), "pliusas") { settings.newTabButton = it }
        switch(tr("Keep above the tabs", "Laikyti virš skirtukų"), settings.newTabButtonOnTop, tr("When it's off, the button is below them.", "Išjungus jis yra po jais."), enabled = settings.newTabButton) { settings.newTabButtonOnTop = it }
    }
    card(tr("Sites", "Svetainės")) {
        val engine = settings.engine
        choice(
            tr("Site colors", "Svetainių spalvos"),
            listOf(SiteColors.SYSTEM to tr("Same as system", "Kaip sistemos"), SiteColors.LIGHT to tr("Light", "Šviesios"), SiteColors.DARK to tr("Dark", "Tamsios")),
            engine.siteColors,
            tr("For sites that can be either light or dark.", "Svetainėms, kurios moka būti ir šviesios, ir tamsios."),
            "tema dark mode tamsus režimas",
        ) { engine.siteColors = it }
    }
}
