package dev.zenmobile.browser.ui.settings

import androidx.compose.ui.unit.dp
import dev.zenmobile.browser.Browser
import dev.zenmobile.browser.model.allContainers
import dev.zenmobile.browser.tr
import dev.zenmobile.browser.ui.ContainerIcon

/** What containers there are and where. They are made and changed on the computer. */
internal fun Cards.containers(browser: Browser) {
    val state = browser.state
    val all = state.allContainers
    card(
        tr("Containers", "Konteineriai"),
        tr(
            "Each container has its own cookies and logins, so you can use multiple accounts on the same site. ",
            "Kiekvienas konteineris turi savo slapukus ir prisijungimus, tad toje pačioje svetainėje gali naudoti kelias paskyras. ",
        ) +
            tr(
                "New tabs get your space's container, and you can open a tab in another one from its menu. Containers are created, edited, and assigned to spaces on the computer.",
                "Nauji skirtukai gauna savo erdvės konteinerį, o kitame skirtuką atidarysi iš jo meniu. Konteineriai kuriami, keičiami ir erdvėms priskiriami kompiuteryje.",
            ),
    ) {
        if (all.isEmpty()) nothing(tr("None yet", "Kol kas nėra nė vieno"), tr("They'll appear once you sync with the computer.", "Jie atsiras susinchronizavus su kompiuteriu."))
        all.forEach { container ->
            val spaces = state.spaces.filter { it.container == container.id }.joinToString { it.name }
            val note = if (spaces.isEmpty()) tr("Has no space of its own", "Neturi savo erdvės") else tr("Spaces: $spaces", "Erdvės: $spaces")
            row(container.name, note, "container slapukai paskyros") { Line(container.name, note, start = { ContainerIcon(container, LocalSettingsColors.current.text, 22.dp) }) }
        }
    }
}
