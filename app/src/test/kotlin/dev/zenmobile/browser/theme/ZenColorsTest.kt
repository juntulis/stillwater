package dev.zenmobile.browser.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The expected values come from running Zen's own `ZenGradientGenerator.mjs` (commit 77ebce8). */
class ZenColorsTest {
    @Test
    fun `themes look as in Zen`() =
        """
        0|0.25|412|260|-|0|34,25,23|255,69,37|233.0,233.0,233.0 233.0,233.0,233.0 233.0,233.0,233.0 233.0,233.0,233.0 233.0,233.0,233.0 233.0,233.0,233.0
        1|0.5|412|915|-|1|231,224,223|81,37,29|19.0,19.0,19.0 19.0,19.0,19.0 19.0,19.0,19.0 19.0,19.0,19.0 19.0,19.0,19.0 19.0,19.0,19.0
        0|0.4|412|915|198,83,154|0|28,12,22|217,24,143|241.0,212.0,230.0 241.0,212.0,230.0 241.0,212.0,230.0 241.0,212.0,230.0 241.0,212.0,230.0 241.0,212.0,230.0
        1|0.8|412|915|181,167,74|0|25,23,10|224,204,67|136.0,126.0,59.0 136.0,126.0,59.0 136.0,126.0,59.0 136.0,126.0,59.0 136.0,126.0,59.0 136.0,126.0,59.0
        0|0.5|412|915|118,150,68;81,13,44|0|17,21,10|124,181,35|210.0,221.0,194.0 210.0,216.4,193.2 208.7,208.6,192.7 203.9,191.7,189.5 198.8,177.7,186.0 198.0,176.0,186.0
        1|0.8|412|260|127,165,209;11,159,6|0|18,23,29|90,157,234|97.0,124.0,156.0 13.0,120.0,10.0 73.2,124.9,114.5 39.8,122.3,56.9 79.9,125.0,125.6 13.0,120.0,10.0
        1|0.8|412|260|52,160,236;19,170,36;148,34,247|0|7,22,33|50,170,255|43.9,120.6,176.1 20.9,127.6,33.2 56.2,115.5,142.1 79.3,100.6,135.3 99.1,76.3,174.8 106.8,54.0,175.0
        0|0.8|412|915|16,0,121;206,105,83|1|222,219,236|16,0,121|83.0,71.0,158.0 92.3,88.0,158.0 114.4,107.5,156.5 169.8,132.3,147.8 215.8,146.2,132.7 220.0,147.0,131.0
        0|0.65|412|260|119,212,186;86,40,181;239,203,24|0|17,30,26|28,233,175|186.7,233.0,219.7 170.0,147.2,217.7 198.8,209.4,213.4 215.6,201.9,198.1 233.6,225.0,181.3 241.6,223.8,160.2
        0|0.4|412|915|#7c97d1|0|34,25,23|255,69,37|124.0,151.0,209.0 124.0,151.0,209.0 124.0,151.0,209.0 124.0,151.0,209.0 124.0,151.0,209.0 124.0,151.0,209.0
        1|0.5|412|260|#7aaed5;#da2694;183,216,8|0|11,5,4|207,54,27|75.3,83.3,17.1 211.7,40.0,142.2 149.3,59.8,85.0 206.6,54.1,155.7 204.4,42.3,135.5 123.5,171.9,212.0
        """.trimIndent().lines().forEach(::checkLook)

    @Test
    fun `text is slightly see-through and a theme without colours follows the system`() {
        val dark = chromePaint(SpaceTheme(), systemDark = true)
        assertTrue(dark.dark)
        assertEquals(Color(231, 224, 223).copy(alpha = 0.9f), dark.text)
        assertFalse(chromePaint(SpaceTheme(), systemDark = false).dark)
    }

    /** Zen looks at the system's accent instead, so its text can disappear. */
    @Test
    fun `text can be read on a colour typed in as text`() {
        fun dark(color: String) = chromePaint(SpaceTheme(listOf(ThemeDot(0, 0, 0, custom = color).withRgb(color))), systemDark = color == "#ffffff").dark
        assertTrue(dark("#000000"))
        assertFalse(dark("#ffffff"))
    }

    @Test
    fun `without a main colour the first one counts`() {
        val dots = listOf(ThemeDot(10, 20, 90), ThemeDot(250, 240, 200))
        val marked = listOf(dots[0].copy(primary = true), dots[1])
        assertEquals(chromePaint(SpaceTheme(marked), false).accent, chromePaint(SpaceTheme(dots), false).accent)
    }
}

private fun ThemeDot.withRgb(hex: String) = SpaceTheme.hexToRgb(hex)!!.let { (r, g, b) -> copy(red = r, green = g, blue = b) }

/** `system dark|intensity|width|height|colours|dark|text|accent|colours at PLACES of the grid`. */
internal fun checkLook(line: String) {
    val field = line.split('|')
    val systemDark = field[0] == "1"
    val dots =
        field[4].split(';').filter { it != "-" }.mapIndexed { index, color ->
            val (r, g, b) = if (color.startsWith("#")) SpaceTheme.hexToRgb(color)!! else color.split(',').map(String::toInt)
            ThemeDot(r, g, b, custom = color.takeIf { it.startsWith("#") }, primary = index == 0)
        }
    val theme = SpaceTheme(dots, opacity = field[1].toDouble())
    val tones = themeTones(theme, systemDark)
    assertEquals(line, field[5] == "1", tones.dark)
    assertArrayEquals(line, numbers(field[6]), tones.text, 0.0)
    assertArrayEquals(line, numbers(field[7]), tones.accent, 0.0)
    val backdrop = backdrop(theme, systemDark)
    val pixels = (backdrop as? Backdrop.Gradient)?.pixels(field[2].toFloat(), field[3].toFloat())
    field[8].split(' ').zip(PLACES) { expected, (column, row) ->
        val actual = if (pixels == null) (backdrop as Backdrop.Plain).color else channels(pixels[row * GRID + column])
        assertArrayEquals("$line at $column, $row", numbers(expected), actual, 0.6)
    }
}

private val PLACES = listOf(0 to 0, 63 to 0, 20 to 13, 40 to 31, 5 to 50, 63 to 63)

private fun numbers(text: String) = text.split(',').map(String::toDouble).toDoubleArray()

private fun channels(argb: Int) = rgb(argb shr 16 and 0xFF, argb shr 8 and 0xFF, argb and 0xFF)
