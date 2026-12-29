package dev.zenmobile.browser.ui.settings

import dev.zenmobile.browser.Browser
import dev.zenmobile.browser.percent
import dev.zenmobile.browser.settings.EngineSettings
import dev.zenmobile.browser.tr
import kotlin.math.roundToInt

internal fun Cards.accessibility(browser: Browser) {
    val engine = browser.settings.engine
    card(tr("Sites", "Svetainės"), note = tr("Pages already open change once reloaded.", "Jau atidaryti puslapiai pasikeičia įkelti iš naujo.")) {
        choice(
            tr("Text size", "Teksto dydis"),
            listOf(EngineSettings.AS_PHONE to tr("Same as phone", "Kaip telefono")) + TEXT_SIZES.map { it to percent((it * 100).roundToInt()) },
            engine.textSize,
            tr("Follow the phone's font size setting, or pick your own.", "Pagal telefono šrifto dydžio nustatymą arba savas."),
            "šriftas raidės didesnis mažesnis",
        ) { engine.textSize = it }
        switch(
            tr("Always allow zooming", "Visada leisti didinti"),
            engine.alwaysZoom,
            tr("You can pinch-zoom a page even where the site blocks it.", "Puslapį pirštais priartinsi ir ten, kur svetainė to neleidžia."),
            "zoom priartinti mastelis",
        ) { engine.alwaysZoom = it }
    }
}

private val TEXT_SIZES = listOf(0.75f, 0.9f, 1f, 1.1f, 1.25f, 1.5f, 1.75f, 2f)
