package dev.zenmobile.browser.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.zenmobile.browser.Browser
import dev.zenmobile.browser.model.container
import dev.zenmobile.browser.pages.Certificate
import dev.zenmobile.browser.pages.Connection
import dev.zenmobile.browser.pages.Connection.Safety
import dev.zenmobile.browser.pages.Links
import dev.zenmobile.browser.pages.Page
import dev.zenmobile.browser.pages.SitePermissions
import dev.zenmobile.browser.pages.Want
import dev.zenmobile.browser.tr
import java.time.Instant
import java.time.ZoneId

/** What stands before an address: how the page came from there. */
internal fun safetyIcon(connection: Connection?): ImageVector =
    when (connection?.safety) {
        Safety.SECURE -> Icons.Lock
        // Not known yet, or not from the web at all.
        null -> Icons.Globe
        Safety.WEAK, Safety.NONE, Safety.REFUSED -> Icons.Unsafe
    }

/** The same as a button that opens [SiteSheet], when there is a site to tell about. */
@Composable
internal fun SiteButton(
    page: Page?,
    tint: Color,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val icon = safetyIcon(page?.connection)
    if (page == null || !Links.isWeb(page.address)) {
        Box(Modifier.size(PILL_BUTTON), Alignment.Center) { Icon(icon, null, Modifier.size(16.dp), tint = tint) }
        return
    }
    val state =
        when (icon) {
            Icons.Lock -> tr(": secure connection", ": ryšys saugus")
            Icons.Unsafe -> tr(": insecure connection", ": ryšys nesaugus")
            else -> ""
        }
    IconButton(icon, tr("About this site$state", "Apie svetainę$state"), enabled, PILL_BUTTON, 16.dp, tint, onClick = onClick)
}

/** What Firefox has under the lock: how safe the connection is, who vouches for the site, and what it may do here. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SiteSheet(
    browser: Browser,
    page: Page,
    onClose: () -> Unit,
) {
    val runtime = browser.pages.runtime
    LaunchedEffect(page) { SitePermissions.read(runtime) }
    ModalBottomSheet(onClose, sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded))) {
        ClearNavigationBar()
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(start = 8.dp, end = 8.dp, bottom = 12.dp)) {
            // Whole, however long it is: its end tells whose it is.
            Text(Links.site(page.address).orEmpty(), Modifier.padding(start = 12.dp, end = 12.dp, bottom = 4.dp).semantics { heading() }, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            page.container?.let { SmallText(tr("Container: ", "Konteineris: ") + browser.state.container(it).name, Modifier.padding(horizontal = 12.dp)) }
            val connection = page.connection
            val (title, note) = safetyText(connection, page.failed)
            Part(safetyIcon(connection), title, note, Modifier.semantics(mergeDescendants = true) {})
            connection?.certificate?.let { CertificatePart(it, Links.site(page.address).orEmpty()) }
            page.isProtected?.let { ProtectionPart(it, page::protect) }
            val given = SitePermissions.at(page.address, page.container)
            if (given.isNotEmpty()) {
                SmallText(tr("Permissions", "Leidimai"), Modifier.padding(start = 12.dp, top = 12.dp).semantics { heading() })
                given.forEach { one ->
                    val name = permissionName(one.want) ?: return@forEach
                    Part(Icons.Permissions, name, permissionState(one)) {
                        IconButton(Icons.Close, tr("Forget: $name", "Pamiršti: $name"), size = 48.dp, iconSize = 18.dp, tint = LocalChrome.current.onPopup) { SitePermissions.forget(runtime, listOf(one)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun CertificatePart(
    certificate: Certificate,
    site: String,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    val issuer = certificate.issuer
    val note = listOfNotNull((issuer.organization ?: issuer.name)?.let { tr("Issued by $it", "Išdavė $it") }, tr("valid until ${dateText(certificate.until)}", "galioja iki ${dateText(certificate.until)}")).joinToString(" · ")
    Part(
        Icons.Document,
        tr("Certificate", "Sertifikatas"),
        note,
        Modifier
            .clickable(onClickLabel = if (open) tr("Hide details", "Slėpti išsamiau") else tr("Show details", "Rodyti išsamiau"), role = Role.Button) { open = !open }
            .semantics { stateDescription = if (open) tr("Expanded", "Išskleista") else tr("Collapsed", "Suskleista") },
    ) {
        Icon(Icons.Chevron, null, Modifier.padding(horizontal = 14.dp).size(20.dp).rotate(if (open) 90f else 0f), tint = LocalChrome.current.onPopup.copy(alpha = 0.6f))
    }
    if (!open) return
    SelectionContainer {
        Column(Modifier.fillMaxWidth().padding(start = 50.dp, end = 12.dp, bottom = 8.dp), Arrangement.spacedBy(10.dp)) {
            Fact(tr("Issued to", "Kam išduotas"), nameText(certificate.owner))
            Fact(tr("Issued by", "Išdavė"), nameText(issuer))
            Fact(tr("Valid from", "Galioja nuo"), dateText(certificate.from))
            Fact(tr("Valid until", "Galioja iki"), dateText(certificate.until))
            Fact(tr("For sites", "Skirtas svetainėms"), sitesText(certificate.sites, site))
            Fact(tr("SHA-256 fingerprint", "SHA-256 atspaudas"), certificate.fingerprint, FontFamily.Monospace)
        }
    }
}

@Composable
private fun Fact(
    title: String,
    value: String?,
    font: FontFamily? = null,
) {
    if (value == null) return
    Column {
        SmallText(title)
        Text(value, color = LocalChrome.current.onPopup, fontSize = 14.sp, fontFamily = font)
    }
}

@Composable
private fun ProtectionPart(
    isProtected: Boolean,
    onChange: (Boolean) -> Unit,
) {
    // The page tells how it is only when it has loaded again.
    var on by remember(isProtected) { mutableStateOf(isProtected) }
    Part(
        Icons.Shield,
        tr("Tracking protection", "Apsauga nuo sekimo"),
        if (on) tr("If the site doesn't work as it should, try turning this off.", "Jei svetainė neveikia, kaip turėtų, pabandyk išjungti.") else tr("Turned off for this site.", "Šiai svetainei išjungta."),
        Modifier.toggleable(on, role = Role.Switch) {
            on = it
            onChange(it)
        },
    ) { Switch(on, null) }
}

@Composable
private fun Part(
    icon: ImageVector,
    title: String,
    note: String?,
    modifier: Modifier = Modifier,
    end: @Composable () -> Unit = {},
) {
    val text = LocalChrome.current.onPopup
    Row(
        Modifier.fillMaxWidth().clip(TileShape).then(modifier).heightIn(min = 60.dp).padding(start = 12.dp),
        Arrangement.spacedBy(14.dp),
        Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(24.dp), tint = text.copy(alpha = 0.9f))
        Column(Modifier.weight(1f).padding(vertical = 8.dp), Arrangement.spacedBy(2.dp)) {
            Text(title, color = text, fontSize = 15.sp)
            if (note != null) SmallText(note)
        }
        Box(Modifier.padding(end = 4.dp)) { end() }
    }
}

@Composable
private fun SmallText(
    text: String,
    modifier: Modifier = Modifier,
) = Text(text, modifier, color = LocalChrome.current.onPopup.copy(alpha = 0.65f), fontSize = 13.sp)

/** How safe the connection is, and what that means for the user. */
internal fun safetyText(
    connection: Connection?,
    failed: Boolean,
): Pair<String, String?> =
    when (connection?.safety) {
        Safety.SECURE -> tr("Secure connection", "Ryšys saugus") to tr(
            "What you send to the site and what it sends you can't be read by others on the way.",
            "Ką siunti svetainei ir ką gauni iš jos, pakeliui kiti perskaityti negali.",
        )
        Safety.WEAK -> tr("Connection only partly secure", "Ryšys saugus tik iš dalies") to tr(
            "Part of the page came unencrypted, or the site couldn't prove that it is who it says.",
            "Dalis puslapio atkeliavo nešifruota arba svetainė neįrodė, kad tikrai yra ta, kuria prisistato.",
        )
        Safety.NONE -> tr("Insecure connection", "Ryšys nesaugus") to tr(
            "Don't enter passwords or card numbers here: others can read them on the way.",
            "Nerašyk čia slaptažodžių ir kortelės duomenų: pakeliui juos gali perskaityti kiti.",
        )
        Safety.REFUSED -> tr("Insecure connection", "Ryšys nesaugus") to tr(
            "Couldn't verify that this is really the site: its certificate isn't valid. That's why the page wasn't opened.",
            "Nepavyko patikrinti, ar tai tikrai ši svetainė: jos sertifikatas netinkamas. Todėl puslapis neatidarytas.",
        )
        null -> if (failed) tr("The page didn't open", "Puslapis neatsidarė") to null else tr("Connecting…", "Jungiamasi…") to null
    }

internal fun dateText(
    at: Instant,
    zone: ZoneId = ZoneId.systemDefault(),
): String = at.atZone(zone).toLocalDate().toString()

private fun nameText(name: Certificate.Name): String? = listOfNotNull(name.organization, name.name).distinct().joinToString(" · ").ifEmpty { null }

/** A big company may have a hundred of them in one certificate. */
private const val MOST_SITES = 12

/** Begins with those that are for the [site] the user is at. */
internal fun sitesText(
    sites: List<String>,
    site: String,
): String? {
    val host = site.replace(PORT, "")
    val sorted = sites.sortedByDescending { it.equals(host, ignoreCase = true) || it.startsWith("*.") && it.drop(2).equals(host.substringAfter('.'), ignoreCase = true) }
    val left = sites.size - MOST_SITES
    return if (left <= 0) sorted.joinToString(", ").ifEmpty { null } else sorted.take(MOST_SITES).joinToString(", ") + tr(" and $left more", " ir dar $left")
}

private val PORT = Regex(":[0-9]+$")

/** Null for what isn't remembered. */
internal fun permissionName(want: Want): String? =
    when (want) {
        Want.LOCATION -> tr("Location", "Vieta")
        Want.PHONE -> tr("Apps on this phone", "Šio telefono programos")
        Want.NETWORK -> tr("Local network", "Vietinis tinklas")
        Want.COOKIES, Want.CAMERA, Want.MICROPHONE, Want.CAMERA_AND_MICROPHONE -> null
    }

internal fun permissionState(given: SitePermissions.Given): String = if (given.allowed) tr("Allowed", "Leista") else tr("Blocked", "Uždrausta")
