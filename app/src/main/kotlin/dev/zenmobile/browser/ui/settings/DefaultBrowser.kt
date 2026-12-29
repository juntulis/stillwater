package dev.zenmobile.browser.ui.settings

import android.app.role.RoleManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.zenmobile.browser.Browser
import dev.zenmobile.browser.tr
import dev.zenmobile.browser.ui.Icons
import java.time.LocalDate

private val TITLE: String
    get() = tr("Stillwater works best as the default browser", "Stillwater geriausiai veikia kaip numatytoji naršyklė")

/** Whether links from other apps open here, and the way to have it so. */
internal fun CardRows.defaultBrowser() =
    row(TITLE, words = "nuorodos iš kitų programų default browser nustatyti numatytąja") {
        val choice = defaultBrowserChoice()
        val colors = LocalSettingsColors.current
        if (choice.chosen) {
            Line(tr("Stillwater is the default browser", "Stillwater yra numatytoji naršyklė"), tr("Links from other apps open here.", "Nuorodos iš kitų programų atsidaro čia."), start = { Icon(Icons.Heart, null, Modifier.size(20.dp), tint = colors.heart) }) {
                SettingsButton(tr("Change…", "Keisti…"), onClick = choice.change)
            }
        } else {
            Line(
                TITLE,
                if (choice.refused) tr("Not changed. Tapping opens Android settings, where you can choose it.", "Nepakeista. Paspaudus atsidarys Android nustatymai, kur ją gali pasirinkti.") else tr(
                    "Links from other apps now open in another browser.",
                    "Nuorodos iš kitų programų dabar atsidaro kitoje naršyklėje.",
                ),
                start = { Icon(Icons.Heart, null, Modifier.size(20.dp), tint = colors.heart) },
            ) { SettingsButton(if (choice.refused) tr("Open…", "Atidaryti…") else tr("Set as default", "Nustatyti numatytąja"), primary = true, onClick = choice.change) }
        }
    }

/** Offers the same when the browser is started, if the user hasn't given that up. Not when it was started for a link: then the user is after something else. */
@Composable
internal fun DefaultBrowserQuestion(browser: Browser) {
    val settings = browser.settings
    val context = LocalContext.current
    var asked by remember { mutableStateOf(false) }
    var asks by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        val today = LocalDate.now().toEpochDay()
        if (!settings.checkDefault || browser.arrivals > 0 || !isTimeToAsk(settings.defaultAsked, today)) return@LaunchedEffect
        // The very first time there is hardly anything to say about it yet.
        asked = settings.defaultAsked > 0 && !isDefaultBrowser(context)
        asks = asked
        settings.defaultAsked = today.toFloat()
    }
    if (!asked) return
    // Stays after the question: Android's answer comes only then.
    val choice = defaultBrowserChoice()
    if (!asks) return
    AlertDialog(
        { asks = false },
        title = { Text(tr("Make Stillwater the default browser?", "Padaryti Stillwater numatytąja naršykle?")) },
        text = { Text(tr("Then links from other apps will open here too.", "Tada čia atsidarys ir nuorodos iš kitų programų.")) },
        confirmButton = {
            TextButton({
                choice.change()
                asks = false
            }) { Text(tr("Set", "Nustatyti")) }
        },
        dismissButton = {
            TextButton({
                settings.checkDefault = false
                asks = false
            }) { Text(tr("Don't ask again", "Nebeklausti")) }
            TextButton({ asks = false }) { Text(tr("Not now", "Ne dabar")) }
        },
    )
}

private const val DAYS_BETWEEN = 7

/** Nobody can read Android's question and answer it so soon. */
private const val ANSWERED_BY_ITSELF_MS = 600L

/** Days are counted from 1970; [last] is 0 when it wasn't asked yet. */
internal fun isTimeToAsk(
    last: Float,
    today: Long,
): Boolean = today - last.toLong() !in 0 until DAYS_BETWEEN

private class DefaultBrowserChoice(
    val chosen: Boolean,
    /** Android asks only a few times, and then says no by itself. */
    val refused: Boolean,
    val change: () -> Unit,
)

@Composable
private fun defaultBrowserChoice(): DefaultBrowserChoice {
    val context = LocalContext.current
    var chosen by remember { mutableStateOf(isDefaultBrowser(context)) }
    var refused by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        chosen = isDefaultBrowser(context)
        onPauseOrDispose {}
    }
    val all =
        rememberLauncherForActivityResult(StartActivityForResult()) {
            chosen = isDefaultBrowser(context)
            refused = !chosen
        }
    val chooseInSettings = {
        try {
            all.launch(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
        } catch (_: ActivityNotFoundException) {
            refused = true
        }
    }
    val askedAt = remember { mutableLongStateOf(0) }
    val ask =
        rememberLauncherForActivityResult(StartActivityForResult()) {
            chosen = isDefaultBrowser(context)
            refused = !chosen
            if (refused && SystemClock.elapsedRealtime() - askedAt.longValue < ANSWERED_BY_ITSELF_MS) chooseInSettings()
        }
    return DefaultBrowserChoice(chosen, refused) {
        val request = if (chosen || refused) null else roleRequest(context)
        if (request == null) {
            chooseInSettings()
        } else {
            askedAt.longValue = SystemClock.elapsedRealtime()
            try {
                ask.launch(request)
            } catch (_: ActivityNotFoundException) {
                chooseInSettings()
            }
        }
    }
}

/** Android's own question, with all browsers of the phone in it. */
private fun roleRequest(context: Context): Intent? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
    val roles = context.getSystemService(RoleManager::class.java) ?: return null
    return if (roles.isRoleAvailable(RoleManager.ROLE_BROWSER)) roles.createRequestRoleIntent(RoleManager.ROLE_BROWSER) else null
}

private fun isDefaultBrowser(context: Context): Boolean {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        return context.getSystemService(RoleManager::class.java)?.isRoleHeld(RoleManager.ROLE_BROWSER) == true
    }
    val link = Intent(Intent.ACTION_VIEW, "https://example.com/".toUri()).addCategory(Intent.CATEGORY_BROWSABLE)
    return context.packageManager.resolveActivity(link, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName == context.packageName
}
