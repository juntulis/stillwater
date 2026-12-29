package dev.zenmobile.browser.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.zenmobile.browser.Browser
import dev.zenmobile.browser.sync.ComputerSync
import dev.zenmobile.browser.sync.SyncProblem
import dev.zenmobile.browser.tr
import dev.zenmobile.browser.ui.WITH_PASSWORD
import dev.zenmobile.browser.ui.problemText
import dev.zenmobile.browser.ui.statusText
import java.time.ZoneId

internal fun Cards.general(
    browser: Browser,
    nav: SettingsNav,
) {
    card { defaultBrowser() }
    account(browser, nav)
    card(tr("Startup", "Paleidimas")) {
        val settings = browser.settings
        switch(
            tr("Continue where you left off", "Tęsti nuo ten, kur baigta"),
            settings.continueWhereLeft,
            tr(
                "Shows the last tab you used at startup. When off, you start with an empty page, and the tabs stay in the list.",
                "Paleidus rodomas paskutinis naudotas skirtukas. Išjungus pradedama nuo tuščio, o skirtukai lieka sąraše.",
            ),
            "atkurti startas pradžia",
        ) { settings.continueWhereLeft = it }
        switch(
            tr("Check if Stillwater is your default browser", "Tikrinti, ar Stillwater yra numatytoji naršyklė"),
            settings.checkDefault,
            tr("If it isn't, you'll sometimes be offered to make it the default at startup.", "Jei ne, paleidus kartais bus pasiūlyta ją tokia padaryti."),
            "default browser klausti siūlyti",
        ) { settings.checkDefault = it }
    }
    downloads(browser, nav)
}

private const val SYNC_WORDS = "sinchronizavimas kompiuteris zen mozilla firefox paskyra slaptažodžiai žymės istorija atnaujinti siųsti pakeitimus split view prisijungti atsijungti"

/** Who is signed in and how the sync goes; without an account, the way to one. */
private fun Cards.account(
    browser: Browser,
    nav: SettingsNav,
) {
    val sync = browser.sync
    if (!sync.signedIn) return card { signIn(sync, nav) }
    card(tr("Account", "Paskyra")) {
        val profile = sync.profile
        val name = profile?.let { it.name ?: it.email } ?: tr("Mozilla account", "Mozilla paskyra")
        val email = profile?.email?.takeIf { it != name }
        row(name, email, "$SYNC_WORDS tvarkyti") {
            LaunchedEffect(Unit) { sync.learnProfile() }
            Line(name, email, start = { Avatar(name) }) {
                SettingsButton(tr("Manage account", "Tvarkyti paskyrą")) {
                    nav.close()
                    browser.open(ACCOUNT_PAGE)
                }
            }
        }
        val problem = sync.problem.takeUnless { sync.running || sync.signingIn }
        if (needsSignIn(sync)) signInAgain(sync, nav)
        val status = statusText(sync.report, problem, sync.running, System.currentTimeMillis(), ZoneId.systemDefault())
        action("Sync", tr("Sync settings…", "Sync nustatymai…"), status, SYNC_WORDS, mood = moodOf(sync)) { nav.open("Sync") { sync(browser, nav) } }
    }
}

private const val ACCOUNT_PAGE = "https://accounts.firefox.com/settings"

/** Only another sign-in helps, or one has begun. */
internal fun needsSignIn(sync: ComputerSync): Boolean = sync.signingIn || sync.problem == SyncProblem.SIGN_IN || sync.problem == SyncProblem.NO_PASSWORD

internal fun moodOf(sync: ComputerSync): Mood =
    when {
        sync.running || sync.signingIn -> Mood.CALM
        sync.problem != null -> Mood.WARNING
        sync.report != null -> Mood.SUCCESS
        else -> Mood.CALM
    }

private val SIGNING_IN: String
    get() = tr("Sign-in started: finish it in the page that opened.", "Prisijungimas pradėtas: užbaik jį atidarytame puslapyje.")

/** The page for signing in opens in a tab. */
private fun begin(
    sync: ComputerSync,
    nav: SettingsNav,
) {
    nav.close()
    sync.signIn()
}

internal fun CardRows.signIn(
    sync: ComputerSync,
    nav: SettingsNav,
) {
    val problem = sync.problem.takeUnless { sync.running || sync.signingIn }
    action(
        tr("Take Zen with you", "Pasiimk Zen su savimi"),
        tr("Sign in…", "Prisijungti…"),
        when {
            sync.signingIn -> SIGNING_IN
            problem != null -> problemText(problem, signedIn = false)
            else -> tr(
                "Signing in brings spaces, tabs, passwords, bookmarks and history from the computer. The phone changes nothing there until you turn on sending yourself. When signing in, $WITH_PASSWORD",
                "Prisijungus iš kompiuterio ateis erdvės, skirtukai, slaptažodžiai, žymės ir istorija. Telefonas ten nieko nekeičia, kol pats neįjungi siuntimo. Jungdamasis $WITH_PASSWORD",
            )
        },
        SYNC_WORDS,
        primary = true,
        mood = Mood.WARNING.takeIf { problem != null },
    ) { begin(sync, nav) }
    row(EXPERIMENT) { Note(EXPERIMENT, Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) }
}

/** The account knows this app by the id of Mozilla's own sample browser. */
private val EXPERIMENT: String
    get() =
        tr(
            "Sync is experimental: it connects with Mozilla's public test ID. If Mozilla turns it off, sync won't work until a new version of the app is out. The tabs on the phone and the computer will stay.",
            "Sinchronizavimas eksperimentinis: jungiamasi viešu bandomuoju Mozillos ID. Jei Mozilla jį išjungs, sinchronizavimas neveiks, kol išeis nauja programos versija. Telefone ir kompiuteryje esantys skirtukai liks.",
        )

internal fun CardRows.signInAgain(
    sync: ComputerSync,
    nav: SettingsNav,
) {
    val problem = sync.problem.takeUnless { sync.signingIn }
    action(
        tr("You need to sign in again", "Reikia prisijungti iš naujo"),
        tr("Sign in…", "Prisijungti…"),
        problem?.let { problemText(it, signedIn = true) } ?: SIGNING_IN,
        SYNC_WORDS,
        primary = true,
        mood = Mood.WARNING.takeIf { problem != null },
    ) { begin(sync, nav) }
}

@Composable
private fun Avatar(name: String) {
    val colors = LocalSettingsColors.current
    Box(Modifier.size(36.dp).background(colors.accent, CircleShape), Alignment.Center) {
        Text(name.take(1).uppercase(), color = colors.onAccent, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
    }
}
