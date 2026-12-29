package dev.zenmobile.browser.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.zenmobile.browser.pages.Links
import dev.zenmobile.browser.pages.Pages
import dev.zenmobile.browser.pages.isInsecure
import dev.zenmobile.browser.pages.logins
import dev.zenmobile.browser.pages.saved
import dev.zenmobile.browser.tr

/**
 * The saved logins for the form in use, over the keyboard: the page goes on, and the user may just as
 * well type. Picking one fills the form in.
 */
@Composable
fun LoginChoice(
    pages: Pages,
    modifier: Modifier,
) {
    val question = pages.loginQuestion ?: return
    val request = question.logins ?: return
    val colors = LocalChrome.current
    val shape = RoundedCornerShape(20.dp)
    val scroll = remember(question) { ScrollState(0) }
    BackHandler { question.dismiss() }
    Column(modifier.shadow(16.dp, shape).background(colors.popup, shape).clip(shape).padding(6.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(tr("Saved logins", "Išsaugoti prisijungimai"), Modifier.weight(1f).semantics { heading() }, color = colors.onPopup.copy(alpha = 0.7f), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            IconButton(Icons.Close, tr("Don't show", "Nerodyti"), iconSize = 18.dp, tint = colors.onPopup.copy(alpha = 0.6f)) { question.dismiss() }
        }
        if (request.isInsecure) {
            Text(
                tr("Your connection to this site isn't encrypted: others could see your password.", "Ryšys su šia svetaine nešifruotas: slaptažodį gali pamatyti kiti."),
                Modifier.padding(start = 12.dp, end = 12.dp, bottom = 6.dp),
                color = MaterialTheme.colorScheme.error,
                fontSize = 13.sp,
            )
        }
        Column(Modifier.heightIn(max = 184.dp).verticalScroll(scroll)) {
            request.saved.forEach { option ->
                val login = option.value
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(TileShape)
                        .clickable(role = Role.Button, onClickLabel = tr("Fill", "Užpildyti")) { question.answer { request.confirm(option) } }
                        .heightIn(min = 56.dp)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Key, null, Modifier.size(20.dp), tint = colors.onPopup.copy(alpha = 0.6f))
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(login.username.ifEmpty { tr("No username", "Be vardo") }, color = colors.onPopup, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        // It may be saved for another part of the site, or the form may be another site's.
                        val here = Links.sameHost(login.origin, "https://${question.site}")
                        Text(
                            login.origin.removePrefix("https://").let { if (here) it else tr("Saved for another address: $it", "Išsaugota kitam adresui: $it") },
                            color = if (here) colors.onPopup.copy(alpha = 0.6f) else MaterialTheme.colorScheme.error,
                            fontSize = 13.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
