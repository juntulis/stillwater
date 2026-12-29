package dev.zenmobile.browser.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.zenmobile.browser.Browser
import dev.zenmobile.browser.sync.ComputerSync
import dev.zenmobile.browser.sync.Proposal
import dev.zenmobile.browser.sync.SavedData
import dev.zenmobile.browser.sync.SyncProblem
import dev.zenmobile.browser.tr
import dev.zenmobile.browser.ui.counted
import dev.zenmobile.browser.ui.planText
import dev.zenmobile.browser.ui.problemText
import dev.zenmobile.browser.ui.reportHints
import dev.zenmobile.browser.ui.reportText
import dev.zenmobile.browser.ui.savedText
import dev.zenmobile.browser.ui.sentText
import dev.zenmobile.browser.ui.timeText
import java.time.ZoneId

/** The page about what goes between the phone and the computer. */
internal fun Cards.sync(
    browser: Browser,
    nav: SettingsNav,
) {
    val sync = browser.sync
    if (!sync.signedIn) return card { signIn(sync, nav) }
    card(tr("Status", "Būsena")) {
        if (needsSignIn(sync)) signInAgain(sync, nav) else row(tr("Refresh", "Atnaujinti")) { SyncState(sync) }
        notes(sync).forEach { note -> row(note) { Note(note, Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) } }
    }
    card(tr("Synced from the computer", "Sinchronizuojama iš kompiuterio"), tr(
        "Spaces and tabs always come. The phone only reads the other data: on the computer it doesn't change. When you turn it off or sign out, it's deleted from the phone.",
        "Erdvės ir skirtukai ateina visada. Kitus duomenis telefonas tik skaito: kompiuteryje jie nesikeičia. Išjungus ar atsijungus iš telefono jie ištrinami.",
    )) {
        fun <T : Any> saved(
            data: SavedData<T>,
            title: String,
            note: String,
            name: String,
            count: (Int) -> String,
        ) = switch(title, data.wanted, if (data.wanted) savedText(data.state, count(data.saved?.items?.size ?: 0), data.saved?.unreadable?.size ?: 0, name) else note, "sinchronizuoti $name") { sync.want(data, it) }
        saved(sync.logins, tr("Passwords", "Slaptažodžiai"), tr(
            "You'll be able to sign in to sites with the passwords saved on the computer. On the phone they're kept encrypted.",
            "Svetainėse galėsi prisijungti kompiuteryje išsaugotais slaptažodžiais. Telefone jie laikomi užšifruoti.",
        ), "Passwords") {
            counted(it, "login", "logins", "prisijungimas", "prisijungimai", "prisijungimų")
        }
        saved(sync.bookmarks, tr("Bookmarks", "Žymės"), tr(
            "Pages bookmarked on the computer would be suggested and completed as you type an address.",
            "Kompiuteryje pažymėti puslapiai būtų siūlomi ir užbaigiami rašant adresą.",
        ), "Bookmarks") { counted(it, "bookmark", "bookmarks", "žymė", "žymės", "žymių") }
        saved(sync.history, tr("History", "Istorija"), tr(
            "Pages visited on the computer would be suggested and completed as you type an address.",
            "Kompiuteryje aplankyti puslapiai būtų siūlomi ir užbaigiami rašant adresą.",
        ), "History") { counted(it, "page", "pages", "puslapis", "puslapiai", "puslapių") }
    }
    if (sync.sending || sync.canSend) {
        card(tr("Sending to the computer", "Siunčiama į kompiuterį")) {
            switch(tr("Send changes", "Siųsti pakeitimus"), sync.sending, if (sync.sending) SENDING else tr(
                "While off, tabs you close or open on the phone don't change anything on the computer.",
                "Kol išjungta, telefone uždaryti ar atidaryti skirtukai kompiuteryje nesikeičia.",
            )) {
                if (it) sync.proposeSending() else sync.stopSending()
            }
            if (sync.sending) {
                switch(
                    tr("Send Split View too", "Siųsti ir Split View"),
                    sync.sendingSplits,
                    if (sync.sendingSplits) {
                        tr(
                            "What is side by side on the phone will be side by side on the computer too. Each keeps its own pane sizes and order.",
                            "Kas telefone rodoma greta, bus greta ir kompiuteryje. Skydelių dydžiai ir tvarka kiekvienur savi.",
                        )
                    } else {
                        tr("While off, making or undoing a Split View on the phone doesn't change the computer.", "Kol išjungta, telefone sudėti ar išardyti Split View kompiuterio nekeičia.")
                    },
                    part = true,
                ) { if (it) sync.proposeSplits() else sync.sendSplits(false) }
            }
        }
    }
    card(tr("Account", "Paskyra"), tr(
        "Data is encrypted on your devices: nobody else can read it on Mozilla's servers.",
        "Duomenys šifruojami tavo įrenginiuose: Mozilla serveryje jų perskaityti negali niekas kitas.",
    )) {
        button(tr("Sign out…", "Atsijungti…")) {
            nav.question =
                Question(
                    tr("Sign out?", "Atsijungti nuo paskyros?"),
                    tr("Spaces and tabs that came from the computer stay on the phone but won't refresh anymore.", "Iš kompiuterio atėjusios erdvės ir skirtukai lieka telefone, bet nebeatsinaujins."),
                    tr("Sign out", "Atsijungti"),
                    sync::signOut,
                )
        }
    }
}

private val SENDING: String
    get() =
        tr(
            "What you open, close or move on the phone changes on the computer too. It picks up the changes by itself: usually within 10 minutes, the first time sometimes up to an hour, and right away if you click “Sync Now”.",
            "Ką telefone atidarai, uždarai ar perkeli, pasikeičia ir kompiuteryje. Jis pakeitimus pasiima pats: dažniausiai per 10 minučių, pirmą kartą kartais iki valandos, o paspaudus „Sync Now“ – iškart.",
        )

@Composable
private fun SyncState(sync: ComputerSync) {
    val now = System.currentTimeMillis()
    val zone = ZoneId.systemDefault()
    // While something is going on, the last failure is old news.
    val problem = sync.problem.takeUnless { sync.running }
    val report = sync.report
    val title =
        when {
            sync.running -> tr("Refreshing…", "Atnaujinama…")
            problem == SyncProblem.NOTHING_THERE -> tr("No computer data yet", "Kompiuterio duomenų dar nėra")
            problem != null -> tr("Couldn't refresh", "Atnaujinti nepavyko")
            report != null -> tr("Synced", "Sinchronizuota")
            else -> tr("Not refreshed yet", "Dar neatnaujinta")
        }
    val note = problem?.let { problemText(it, signedIn = true) } ?: report?.let { reportText(it, now, zone) }
    Line(title, note, start = { Dot(moodOf(sync)) }) { SettingsButton(tr("Refresh", "Atnaujinti"), enabled = !sync.running, onClick = sync::refresh) }
}

/** What else is worth knowing about the last look. */
private fun notes(sync: ComputerSync): List<String> {
    val report = sync.report?.takeIf { sync.problem != SyncProblem.NOTHING_THERE } ?: return emptyList()
    val now = System.currentTimeMillis()
    val zone = ZoneId.systemDefault()
    val times = listOfNotNull(sentText(report, now, zone, sync.sending), sync.sentAt?.takeIf { sync.sending }?.let { tr(
        "The phone last sent changes: ${timeText(it, now, zone)}.",
        "Telefonas pakeitimus išsiuntė ${timeText(it, now, zone)}.",
    ) })
    return listOfNotNull(times.joinToString(" ").ifEmpty { null }) + reportHints(report)
}

/** Nothing is sent before the user has seen what it does to the computer. */
@Composable
internal fun SyncQuestions(sync: ComputerSync) {
    sync.proposal?.let { SendingQuestion(it, sync::startSending, sync::dismissProposal) }
    sync.splitsProposal?.let { plan ->
        SettingsDialog(
            tr("Send Split View too?", "Siųsti ir Split View?"),
            sync::dismissSplits,
            {
                SettingsButton(tr("Don't send", "Nesiųsti"), onClick = sync::dismissSplits)
                SettingsButton(tr("Send", "Siųsti"), primary = true) { sync.sendSplits(true) }
            },
        ) { planText(plan).forEach { Text(it, fontSize = 15.sp) } }
    }
}

@Composable
private fun SendingQuestion(
    proposal: Proposal,
    onStart: (openTabs: Boolean, replacing: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var confirmed by remember(proposal) { mutableStateOf(false) }
    val openTabs = proposal.openTabs ?: confirmed
    SettingsDialog(
        tr("Send changes to the computer?", "Siųsti pakeitimus į kompiuterį?"),
        onDismiss,
        {
            SettingsButton(tr("Don't send", "Nesiųsti"), onClick = onDismiss)
            SettingsButton(tr("Keep only the computer's tabs on the phone", "Telefone palikti tik kompiuterio"), enabled = proposal.complete) { onStart(confirmed, true) }
            SettingsButton(tr("Merge and send", "Sujungti ir siųsti"), primary = true) { onStart(confirmed, false) }
        },
    ) {
        @Composable
        fun Say(text: String) = Text(text, fontSize = 15.sp)
        planText(if (openTabs) proposal.all else proposal.pinned).forEach { Say(it) }
        when (proposal.openTabs) {
            null ->
                Row(
                    Modifier.fillMaxWidth().toggleable(confirmed, role = Role.Switch) { confirmed = it },
                    Arrangement.spacedBy(12.dp),
                    Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Say(tr("zen.spaces-sync.normal-tabs is turned on in about:config of Zen on the computer", "Kompiuterio Zen about:config puslapyje įjungta zen.spaces-sync.normal-tabs"))
                        Note(tr("While this is off, only pinned tabs and Essentials are sent.", "Kol čia išjungta, siunčiami tik prisegti skirtukai ir Essentials."))
                    }
                    Toggle(confirmed)
                }
            false -> Say(tr(
                "Zen on the computer doesn't sync open tabs, so only pinned ones and Essentials are sent. Once it starts to, open ones will be sent too.",
                "Atvirų skirtukų kompiuterio Zen nesinchronizuoja, todėl siunčiami tik prisegti ir Essentials. Pradėjus – ir atviri.",
            ))
            true -> Unit
        }
        if (!proposal.complete) {
            Say(tr(
                "Some of the computer's tabs couldn't be read. If you closed one of them on the phone, it will close on the computer later, once it can be read.",
                "Dalies kompiuterio skirtukų perskaityti nepavyko. Jei kurį nors iš jų telefone uždarei, kompiuteryje jis užsidarys vėliau, kai pavyks jį perskaityti.",
            ))
        }
        Say(tr("The phone will show up in your Mozilla account's Sync device list.", "Telefonas atsiras tavo Mozilla paskyros Sync įrenginių sąraše."))
    }
}
