package dev.zenmobile.browser.ui

import android.content.res.Resources
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.zenmobile.browser.AddressInput
import dev.zenmobile.browser.R
import dev.zenmobile.browser.model.Tab

/** Line icons of the interface, drawn on a 24×24 grid. */
object Icons {
    val Sidebar = line("M6 4.5h12a2.5 2.5 0 0 1 2.5 2.5v10a2.5 2.5 0 0 1 -2.5 2.5h-12a2.5 2.5 0 0 1 -2.5 -2.5v-10a2.5 2.5 0 0 1 2.5 -2.5zM9.5 4.5v15")
    val Back = line("M19.5 12h-15M10.5 6l-6 6l6 6")
    val Forward = line("M4.5 12h15M13.5 6l6 6l-6 6")
    val Reload = line("M19.5 12a7.5 7.5 0 1 1 -2.2 -5.3M19.5 4v4h-4")
    val Close = line("M6.5 6.5l11 11M17.5 6.5l-11 11")
    val Plus = line("M12 5v14M5 12h14")
    val Minus = line("M5.5 12h13")
    val More = line("M5.5 12h.01M12 12h.01M18.5 12h.01", 2.6f)
    val Search = line("M10.5 4a6.5 6.5 0 1 1 0 13a6.5 6.5 0 1 1 0 -13zM15.3 15.3l4.7 4.7")
    val Lock = line("M7 10.5h10a1.5 1.5 0 0 1 1.5 1.5v6a1.5 1.5 0 0 1 -1.5 1.5h-10a1.5 1.5 0 0 1 -1.5 -1.5v-6a1.5 1.5 0 0 1 1.5 -1.5zM8 10.5v-2.5a4 4 0 0 1 8 0v2.5")
    val Globe = line("M12 4a8 8 0 1 1 0 16a8 8 0 1 1 0 -16zM4.3 12h15.4M12 4c3.4 4 3.4 12 0 16c-3.4 -4 -3.4 -12 0 -16z")
    val Unsafe = line("M12 4.5l8.5 15h-17zM12 10v4M12 16.8h.01")
    val Folder = line("M3.5 7.5a2 2 0 0 1 2 -2h3.4a2 2 0 0 1 1.5 .7l1.1 1.3h7a2 2 0 0 1 2 2v7a2 2 0 0 1 -2 2h-13a2 2 0 0 1 -2 -2z")
    val Sound = line("M4 9.5v5h3.5l5 4v-13l-5 4zM16 9a4.2 4.2 0 0 1 0 6M18.5 6.5a7.8 7.8 0 0 1 0 11")
    val Chevron = line("M9.5 6.5l5.5 5.5l-5.5 5.5")
    val Pin = line("M9 4h6l-.8 6l3.3 3.5h-11l3.3 -3.5zM12 13.5v6.5")
    val Star = line("M12 4l2.4 5.1l5.6 .7l-4.1 3.8l1.1 5.5l-5 -2.8l-5 2.8l1.1 -5.5l-4.1 -3.8l5.6 -.7z")
    val Edit = line("M5 19l.8 -3.7l10.4 -10.4a1.5 1.5 0 0 1 2.1 0l.8 .8a1.5 1.5 0 0 1 0 2.1l-10.4 10.4z")
    val Palette = line("M12 4a8 8 0 1 0 0 16c1.4 0 1.9 -.9 1.6 -1.9c-.5 -1.6 .4 -2.6 1.9 -2.6h1.6a2.9 2.9 0 0 0 2.9 -3c0 -4.7 -3.6 -8.5 -8 -8.5zM8.2 11.5h.01M11 8h.01M15 8.6h.01")
    val Share = line("M12 15v-11M8 7.5l4 -4l4 4M6 11.5h-.5v8h13v-8h-.5")
    val Copy = line("M9 8.5h9a1 1 0 0 1 1 1v9a1 1 0 0 1 -1 1h-9a1 1 0 0 1 -1 -1v-9a1 1 0 0 1 1 -1zM5 15.5v-10a1 1 0 0 1 1 -1h9")
    val Trash = line("M4.5 7h15M9.5 7v-2.5h5v2.5M6.5 7l.8 12.5h9.4l.8 -12.5")
    val Move = line("M4 12h12M11.5 7.5l4.5 4.5l-4.5 4.5M20 5v14")
    val Home = line("M4.5 11l7.5 -6.5l7.5 6.5v8.5h-5v-5h-5v5h-5z")
    val Sleep = line("M19 14.5a7.5 7.5 0 1 1 -8.5 -10a6 6 0 0 0 8.5 10z")
    val Unfold = line("M8 9.5l4 -4l4 4M8 14.5l4 4l4 -4")
    val Split = line("M6 4.5h12a2.5 2.5 0 0 1 2.5 2.5v10a2.5 2.5 0 0 1 -2.5 2.5h-12a2.5 2.5 0 0 1 -2.5 -2.5v-10a2.5 2.5 0 0 1 2.5 -2.5zM12 4.5v15")
    val SplitBelow = line("M6 4.5h12a2.5 2.5 0 0 1 2.5 2.5v10a2.5 2.5 0 0 1 -2.5 2.5h-12a2.5 2.5 0 0 1 -2.5 -2.5v-10a2.5 2.5 0 0 1 2.5 -2.5zM3.5 12h17")
    val Expand = line("M14 4.5h5.5v5.5M19.5 4.5l-6 6M10 19.5h-5.5v-5.5M4.5 19.5l6 -6")
    val Picture = line("M10 18.5h-4a2.5 2.5 0 0 1 -2.5 -2.5v-8a2.5 2.5 0 0 1 2.5 -2.5h12a2.5 2.5 0 0 1 2.5 2.5v3M14 14h5.5a1 1 0 0 1 1 1v3.5a1 1 0 0 1 -1 1h-5.5a1 1 0 0 1 -1 -1v-3.5a1 1 0 0 1 1 -1z")
    val Turn = line("M4.5 9.5h14M14.5 5.5l4 4l-4 4M19.5 14.5h-14M9.5 18.5l-4 -4")
    val Up = line("M12 19.5v-15M6 10.5l6 -6l6 6")
    val Down = line("M12 4.5v15M6 13.5l6 6l6 -6")
    val Tabs = line("M4 6.5a2 2 0 0 1 2 -2h12a2 2 0 0 1 2 2v2.5h-16zM4 12.5h16M4 16h16M4 19.5h16")
    val Check = line("M5 12.5l4.5 4.5l9.5 -10")
    val Info = line("M12 4a8 8 0 1 1 0 16a8 8 0 1 1 0 -16zM12 11v5M12 8h.01")
    val Sliders = line("M4 8h7M15.5 8h4.5M13.2 5.8a2.2 2.2 0 1 1 0 4.4a2.2 2.2 0 1 1 0 -4.4zM4 16h3.5M12 16h8M9.8 13.8a2.2 2.2 0 1 1 0 4.4a2.2 2.2 0 1 1 0 -4.4z")
    val Shield = line("M12 3.8l7 2.7v5c0 4.2 -2.8 7.2 -7 8.7c-4.2 -1.5 -7 -4.5 -7 -8.7v-5z")
    val Download = line("M12 4.5v10.5M7.5 10.5l4.5 4.5l4.5 -4.5M5 19.5h14")
    val File = line("M7 3.5h6.5l5 5v10a2 2 0 0 1 -2 2h-9.5a2 2 0 0 1 -2 -2v-13a2 2 0 0 1 2 -2zM13.5 3.5v5h5")
    val Document = line("M7 3.5h6.5l5 5v10a2 2 0 0 1 -2 2h-9.5a2 2 0 0 1 -2 -2v-13a2 2 0 0 1 2 -2zM13.5 3.5v5h5M8.5 13h7M8.5 16.5h4.5")
    val Image = line("M6 4.5h12a2 2 0 0 1 2 2v11a2 2 0 0 1 -2 2h-12a2 2 0 0 1 -2 -2v-11a2 2 0 0 1 2 -2zM4.5 16.5l4.5 -4.5l3.5 3.5l2.5 -2.5l4.5 4.5M15 8.8h.01")
    val Film = line("M6 5h12a2 2 0 0 1 2 2v10a2 2 0 0 1 -2 2h-12a2 2 0 0 1 -2 -2v-10a2 2 0 0 1 2 -2zM10.3 9v6l4.7 -3z")
    val Music = line("M9 17.5v-11l10 -2v11M6.5 15a2.5 2.5 0 1 1 0 5a2.5 2.5 0 1 1 0 -5zM16.5 13a2.5 2.5 0 1 1 0 5a2.5 2.5 0 1 1 0 -5z")
    val Archive = line("M4 4.5h16v4h-16zM5.5 8.5v11h13v-11M10 12.5h4")
    val Program = line("M5 5h5.5v5.5h-5.5zM13.5 5h5.5v5.5h-5.5zM5 13.5h5.5v5.5h-5.5zM13.5 13.5h5.5v5.5h-5.5z")
    val Language = line("M3.5 6.5h10M8.5 4.5v2M11.5 6.5c-.8 4.2 -3.6 7.2 -7.5 8.5M5.8 9.5c1 2.4 3.2 4.4 6 5.5M12 19.5l4 -9.5l4 9.5M13.3 16.5h5.4")
    val Accessibility = line("M12 4a8 8 0 1 1 0 16a8 8 0 1 1 0 -16zM12 7.8h.01M8 10.5l4 .8l4 -.8M12 11.3v2.4M9.8 17l2.2 -3.3l2.2 3.3")
    val Link = line("M10.5 13.5a3.7 3.7 0 0 0 5.3 0l2.9 -2.9a3.7 3.7 0 0 0 -5.3 -5.3l-1.2 1.2M13.5 10.5a3.7 3.7 0 0 0 -5.3 0l-2.9 2.9a3.7 3.7 0 0 0 5.3 5.3l1.2 -1.2")
    val Container = line("M12 3.8l7.5 4v8.4l-7.5 4l-7.5 -4v-8.4zM4.5 7.8l7.5 4l7.5 -4M12 11.8v8.4")
    val Fingerprint = line("M6 9.5a6.5 6.5 0 0 1 12 0M5.5 13a14 14 0 0 1 .2 -1.2M8.5 18.5c.6 -2 .8 -3.9 .8 -6a2.8 2.8 0 0 1 5.6 0c0 .9 0 1.7 -.1 2.5M12 12.5c0 2.9 -.3 5.2 -1.1 7.3M14.3 18.4l-.4 1.4M18.4 12.5c0 2 -.1 3.7 -.5 5.4M6 16.8l.3 -1.3")
    val Puzzle = line("M5.5 8h3.8a2.4 2.4 0 1 1 4.7 0h3a1.5 1.5 0 0 1 1.5 1.5v3a2.4 2.4 0 1 0 0 4.7v2.3h-13a1.5 1.5 0 0 1 -1.5 -1.5v-8.5a1.5 1.5 0 0 1 1.5 -1.5z")
    val Key = line("M8 11.5a4 4 0 1 1 0 8a4 4 0 1 1 0 -8zM10.9 12.7l8.1 -8.2M15.5 8l2.8 2.8")
    val Permissions = line("M4 6.5h9M17.5 6.5h2.5M15.2 4.3a2.2 2.2 0 1 1 0 4.4a2.2 2.2 0 1 1 0 -4.4zM5.5 13l1.8 1.8l3.2 -3.3M14 13.2h6M5.8 17.5l4 4M9.8 17.5l-4 4M14 19.5h6")
    val Heart = line("M12 19.5c-4.6 -3 -8 -6.2 -8 -10a4.3 4.3 0 0 1 8 -2.2a4.3 4.3 0 0 1 8 2.2c0 3.8 -3.4 7 -8 10z")
    val Computer = line("M5.5 5h13a2 2 0 0 1 2 2v7.5a2 2 0 0 1 -2 2h-13a2 2 0 0 1 -2 -2v-7.5a2 2 0 0 1 2 -2zM12 16.5v3.5M8.5 20h7")
    val Phone = line("M8.5 3.5h7a2 2 0 0 1 2 2v13a2 2 0 0 1 -2 2h-7a2 2 0 0 1 -2 -2v-13a2 2 0 0 1 2 -2zM10.8 17.5h2.4")
    val Clock = line("M12 4a8 8 0 1 1 0 16a8 8 0 1 1 0 -16zM12 7.5v4.8l3.2 1.9")
    val Settings =
        line(
            "M9.9 5.9L10.3 3.6L13.7 3.6L14.1 5.9L16.3 7.1L18.4 6.3L20.2 9.3L18.4 10.7L18.4 13.3L20.2 14.7L18.4 17.7L16.3 16.9L14.1 18.1L13.7 20.4L10.3 20.4L9.9 18.1L7.7 16.9L5.6 17.7L3.8 14.7L5.6 13.3L5.6 10.7L3.8 9.3L5.6 6.3L7.7 7.1z" +
                "M12 9.3a2.7 2.7 0 1 1 0 5.4a2.7 2.7 0 1 1 0 -5.4z",
        )

    private fun line(
        path: String,
        width: Float = 1.7f,
    ): ImageVector =
        ImageVector
            .Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
            .addPath(
                addPathNodes(path),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = width,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ).build()
}

/** The icons Zen offers for workspaces and folders (Ionicons, MIT), one `name<tab>path` per line. */
object ZenIcons {
    private const val PREFIX = "chrome://browser/skin/zen-icons/selectable/"
    private var paths: Map<String, String> = emptyMap()
    private val built = HashMap<String, ImageVector>()

    fun names(resources: Resources): List<String> = paths(resources).keys.toList()

    /** What Zen stores for the icon called [name]. */
    fun address(name: String): String = "$PREFIX$name.svg"

    fun isAddress(icon: String): Boolean = icon.startsWith("chrome://")

    /** Null for an icon this version doesn't know. */
    fun find(
        address: String,
        resources: Resources,
    ): ImageVector? {
        val name = address.removePrefix(PREFIX).removeSuffix(".svg")
        built[name]?.let { return it }
        val path = paths(resources)[name] ?: return null
        return ImageVector
            .Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 512f, viewportHeight = 512f)
            .addPath(addPathNodes(path), fill = SolidColor(Color.Black))
            .build()
            .also { built[name] = it }
    }

    private fun paths(resources: Resources): Map<String, String> {
        if (paths.isEmpty()) {
            paths =
                resources.openRawResource(R.raw.zen_icons).bufferedReader().useLines { lines ->
                    lines.filter { '\t' in it }.associate { it.substringBefore('\t') to it.substringAfter('\t') }
                }
        }
        return paths
    }
}

/** A workspace's or a folder's own icon; a small dot when it has none. */
@Composable
fun SpaceIcon(
    icon: String?,
    color: Color,
    size: Dp = 20.dp,
    modifier: Modifier = Modifier,
) {
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        val vector = if (icon != null && ZenIcons.isAddress(icon)) ZenIcons.find(icon, LocalResources.current) else null
        when {
            vector != null -> Icon(vector, null, Modifier.fillMaxSize(), tint = color)
            icon.isNullOrBlank() || ZenIcons.isAddress(icon) -> Box(Modifier.size(size * 0.4f).background(color, CircleShape))
            else -> Text(icon, fontSize = with(LocalDensity.current) { (size * 0.8f).toSp() }, maxLines = 1, softWrap = false)
        }
    }
}

/** A tab's site icon, or its first letter on a colour of its own while there is none. */
@Composable
fun SiteIcon(
    tab: Tab,
    bitmap: ImageBitmap?,
    size: Dp = 18.dp,
) {
    val shape = RoundedCornerShape(size * 0.24f)
    if (bitmap != null) {
        Image(bitmap, null, Modifier.size(size).clip(shape), contentScale = ContentScale.Fit, filterQuality = FilterQuality.Medium)
        return
    }
    val host = AddressInput.site(tab.url)
    Box(Modifier.size(size).background(Color.hsl((host.hashCode() and 0xFFFF) % 360f, 0.42f, 0.46f), shape), contentAlignment = Alignment.Center) {
        val letter = host.firstOrNull { it.isLetterOrDigit() } ?: '•'
        Text(letter.uppercase(), color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = with(LocalDensity.current) { (size * 0.6f).toSp() }, lineHeight = with(LocalDensity.current) { size.toSp() })
    }
}
