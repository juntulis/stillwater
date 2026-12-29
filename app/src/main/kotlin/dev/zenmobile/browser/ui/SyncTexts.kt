package dev.zenmobile.browser.ui

import dev.zenmobile.browser.inLithuanian
import dev.zenmobile.browser.sync.SavedData
import dev.zenmobile.browser.sync.SendingPlan
import dev.zenmobile.browser.sync.SyncProblem
import dev.zenmobile.browser.sync.SyncReport
import dev.zenmobile.browser.tr
import dev.zenmobile.sync.ZenConnection
import dev.zenmobile.sync.ZenSummary
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** How things are with the computer, in a line or so; what to do about a [problem] is told on the Sync page itself. */
internal fun statusText(
    report: SyncReport?,
    problem: SyncProblem?,
    running: Boolean,
    now: Long,
    zone: ZoneId,
): String =
    when {
        running -> tr("Refreshing…", "Atnaujinama…")
        problem != null -> tr("Couldn't refresh. See inside what happened and what to do.", "Nepavyko atnaujinti. Kas nutiko ir ką daryti – viduje.")
        report != null -> reportText(report, now, zone)
        else -> tr("Not refreshed yet.", "Dar neatnaujinta.")
    }

/** When the computer's side was last seen and what was there. */
internal fun reportText(
    report: SyncReport,
    now: Long,
    zone: ZoneId,
): String = tr("Refreshed ${timeText(report.at, now, zone)} · ${summaryText(report.summary)}", "Atnaujinta ${timeText(report.at, now, zone)} · ${summaryText(report.summary)}")

/**
 * When the computer last sent something: what changed there later can't be here yet. While the phone is
 * [sending] too, it may have been the last one.
 */
internal fun sentText(
    report: SyncReport,
    now: Long,
    zone: ZoneId,
    sending: Boolean,
): String? =
    report.sent?.let {
        val time = timeText(it, now, zone)
        if (sending) tr("Last change in the account: $time.", "Paskutinis pakeitimas paskyroje – $time.") else tr("Last changes from the computer: $time.", "Kompiuteris paskutinį kartą pakeitimų atsiuntė $time.")
    }

/** What happens on the computer as soon as the phone begins to send. */
internal fun planText(plan: SendingPlan): List<String> {
    fun tabs(names: List<String>) = counted(names.size, "tab", "tabs", "skirtukas", "skirtukai", "skirtukų")

    fun list(names: List<String>) = names.take(MAX_NAMES).joinToString(", ") { if (it.length > MAX_NAME) it.take(MAX_NAME) + "…" else it } + if (names.size > MAX_NAMES) tr(" and more.", " ir kt.") else "."
    return buildList {
        if (plan.closed.isNotEmpty()) add(tr("${tabs(plan.closed)} will close on the computer: ${list(plan.closed)}", "Kompiuteryje užsidarys ${tabs(plan.closed)}: ${list(plan.closed)}"))
        if (plan.opened.isNotEmpty()) add(tr("${tabs(plan.opened)} will appear: ${list(plan.opened)}", "Atsiras ${tabs(plan.opened)}: ${list(plan.opened)}"))
        if (plan.changed.isNotEmpty()) add(tr("${tabs(plan.changed)} will change: ${list(plan.changed)}", "Pasikeis ${tabs(plan.changed)}: ${list(plan.changed)}"))
        if (plan.split.isNotEmpty()) add(tr("Will be side by side in Split View: ${list(plan.split)}", "Split View bus rodomi greta: ${list(plan.split)}"))
        if (plan.parted.isNotEmpty()) add(tr("Will leave Split View but stay open: ${list(plan.parted)}", "Iš Split View išsiskirs, bet liks atidaryti: ${list(plan.parted)}"))
        if (isEmpty()) add(tr(
            "Nothing will change on the computer now: only what you do from here on will be sent.",
            "Kompiuteryje dabar niekas nepasikeis: bus siunčiama tik tai, ką darysi nuo šiol.",
        ))
    }
}

private const val MAX_NAMES = 8
private const val MAX_NAME = 40

internal fun timeText(
    time: Long,
    now: Long,
    zone: ZoneId,
): String {
    val at = Instant.ofEpochMilli(time).atZone(zone)
    val today = at.toLocalDate() == Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    return at.format(if (today) TIME else DATE_TIME)
}

private val TIME = DateTimeFormatter.ofPattern("HH:mm")
private val DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

internal fun summaryText(summary: ZenSummary): String =
    listOfNotNull(
        counted(summary.spaces, "space", "spaces", "erdvė", "erdvės", "erdvių"),
        summary.normalTabs.takeIf { it > 0 }?.let { counted(it, "tab", "tabs", "skirtukas", "skirtukai", "skirtukų") },
        summary.pinnedTabs.takeIf { it > 0 }?.let { counted(it, "pinned", "pinned", "prisegtas", "prisegti", "prisegtų") },
        summary.essentials.takeIf { it > 0 }?.let { "$it Essentials" },
    ).joinToString(", ")

/** A number with its noun, in both languages as in [tr]: 1 [one], 2 [other]; 1 [vienas], 2 [keli], 10 [daug], 21 [vienas]. */
internal fun counted(
    count: Int,
    one: String,
    other: String,
    vienas: String,
    keli: String,
    daug: String,
): String {
    val form =
        when {
            !inLithuanian -> if (count == 1) one else other
            count % 10 == 0 || count % 100 in 11..19 -> daug
            count % 10 == 1 -> vienas
            else -> keli
        }
    return "$count $form"
}

/** Why something of the computer's may be missing here, and what helps. */
internal fun reportHints(report: SyncReport): List<String> =
    buildList {
        // Tabs that did come say more than a setting, which is seen only when the computer syncs its settings too.
        if (report.openTabs != true && report.summary.normalTabs == 0) {
            add(tr(
                "For now only pinned tabs and Essentials come through. To see open tabs too, turn on zen.spaces-sync.normal-tabs in about:config of Zen on the computer, and “Settings” in its Sync settings.",
                "Kol kas ateina tik prisegti skirtukai ir Essentials. Kad matytųsi ir atviri, kompiuterio Zen about:config puslapyje įjunk zen.spaces-sync.normal-tabs, o Sync nustatymuose – „Settings“.",
            ))
        }
        // Firefox sends every change at once only when it knows of another device.
        if (report.devices != null && report.devices < 2) {
            add(tr(
                "The computer doesn't know there is a phone, so it may send individual changes much later. To get them right away, click “Sync Now” next to the account in the menu of Zen on the computer.",
                "Kompiuteris nežino, kad yra ir telefonas, todėl pavienius pakeitimus gali atsiųsti gerokai vėliau. Kad ateitų iškart, kompiuterio Zen meniu prie paskyros paspausk „Sync Now“.",
            ))
        }
        if (report.summary.unreadable > 0) add(tr(
            "Entries that couldn't be read: ${report.summary.unreadable}. You won't see them on the phone.",
            "Neperskaityta įrašų: ${report.summary.unreadable}. Jų telefone nematysi.",
        ))
        if ((report.version ?: 0) > ZenConnection.SUPPORTED_ENGINE_VERSION) {
            add(tr(
                "Zen on the computer uses a newer data format (${report.version}), so some things may be missing. You'll need to update this browser.",
                "Kompiuterio Zen naudoja naujesnį duomenų formatą (${report.version}), todėl kai ko gali trūkti. Reikės atnaujinti šią naršyklę.",
            ))
        }
    }

internal fun problemText(
    problem: SyncProblem,
    signedIn: Boolean,
): String =
    when (problem) {
        SyncProblem.NETWORK -> tr("Couldn't reach Mozilla. Check your internet connection and try again.", "Nepavyko susisiekti su Mozilla. Patikrink internetą ir bandyk dar kartą.")
        SyncProblem.SIGN_IN -> if (signedIn) tr(
            "Mozilla asks you to sign in again. Spaces and tabs stay on the phone.",
            "Mozilla prašo prisijungti iš naujo. Erdvės ir skirtukai telefone lieka.",
        ) else tr("Couldn't sign in. Try again.", "Prisijungti nepavyko. Bandyk dar kartą.")
        SyncProblem.NO_PASSWORD -> tr(
            "You're signed in without the Mozilla password (for example, through “Google”), so the computer's data can't be unlocked. Sign in again: $WITH_PASSWORD",
            "Prisijungta be Mozilla slaptažodžio (pvz. per „Google“), todėl kompiuterio duomenų atrakinti nepavyksta. Prisijunk iš naujo: $WITH_PASSWORD",
        )
        SyncProblem.NOTHING_THERE -> tr("There are no spaces from the computer on this account yet. $TURN_ON", "Paskyroje dar nėra kompiuterio erdvių. $TURN_ON")
        SyncProblem.KEYS_MISSING -> tr(
            "Nothing has been synced on this account yet. Sign in to the same account in Zen on the computer. $TURN_ON",
            "Šioje paskyroje dar niekas nesinchronizuota. Kompiuterio Zen prisijunk prie tos pačios paskyros. $TURN_ON",
        )
        SyncProblem.OTHER -> if (signedIn) tr(
            "Couldn't read the computer's data. Try again later.",
            "Nepavyko perskaityti kompiuterio duomenų. Bandyk dar kartą vėliau.",
        ) else tr("Couldn't sign in. Try again later.", "Prisijungti nepavyko. Bandyk dar kartą vėliau.")
    }

/** How things are with something the computer saved, which its Sync settings call [name]. */
internal fun savedText(
    state: SavedData.State,
    count: String,
    unreadable: Int,
    name: String,
): String =
    when (state) {
        SavedData.State.WAITING -> tr("Waiting for an update.", "Laukia atnaujinimo.")
        SavedData.State.READING -> tr("Reading…", "Skaitoma…")
        SavedData.State.HERE -> tr("On the phone: $count.", "Telefone: $count.") + if (unreadable > 0) tr(" Couldn't be read: $unreadable.", " Neperskaityta: $unreadable.") else ""
        SavedData.State.OFF -> tr(
            "The computer doesn't sync this: in its Zen settings → Sync, turn on “$name” and click “Sync Now”.",
            "Kompiuteris to nesinchronizuoja: jo Zen nustatymuose → Sync įjunk „$name“ ir paspausk „Sync Now“.",
        )
        SavedData.State.NEWER -> tr("The computer uses a newer format. You'll need to update this browser.", "Kompiuteris naudoja naujesnį formatą. Reikės atnaujinti šią naršyklę.")
        SavedData.State.FAILED -> tr("Couldn't refresh. It will be tried again in a few minutes.", "Nepavyko atnaujinti. Už kelių minučių bus bandoma dar kartą.")
    }

internal val WITH_PASSWORD: String
    get() = tr("use your email and Mozilla account password, not “Google”.", "įrašyk el. paštą ir Mozilla paskyros slaptažodį, ne per „Google“.")

private val TURN_ON: String
    get() = tr("In Zen on the computer, open Settings → Sync, turn on “Spaces” (about:config: services.sync.engine.spaces) and wait for it to sync.", "Kompiuterio Zen atidaryk Nustatymai → Sync, įjunk „Spaces“ (about:config: services.sync.engine.spaces) ir palauk, kol susinchronizuos.")
