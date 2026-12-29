package dev.zenmobile.browser.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

/** The expected values come from running Zen's own `ZenGradientGenerator.mjs` (commit 77ebce8). */
class ThemeHarmonyTest {
    @Test
    fun `presets become the colours Zen makes of them`() =
        """
        0|242,234,228,floating,1,95,330,248,explicit-lightness
        12|242,94,107,analogous,1,95,244,165,explicit-lightness;242,206,93,analogous,0,95,223,223,explicit-lightness;242,95,232,analogous,0,95,213,111,explicit-lightness
        20|241,209,236,floating,1,95,274,47,explicit-lightness
        43|34,97,73,floating,1,38,112,197,explicit-lightness
        54|230,230,230,floating,1,90,340,180,explicit-black-white
        62|15,15,15,floating,1,6,180,180,explicit-black-white
        """.trimIndent().lines().forEach {
            assertEquals(it.substringAfter('|'), describe(SpaceTheme(preset(it.substringBefore('|').toInt()).dots)))
        }

    @Test
    fun `the wheel changes colours as Zen's does`() =
        checkActions(
            """
            new move 203.5 71.6|205,35,250,-,1,56,204,72,undefined
            preset 48|177,109,64,analogous,1,69,233,199,explicit-lightness;148,176,63,analogous,0,69,189,236,explicit-lightness;176,64,114,analogous,0,69,232,142,explicit-lightness
            preset 38|143,64,66,floating,1,56,255,170,explicit-lightness
            remove|-
            preset 12|242,94,107,analogous,1,95,244,165,explicit-lightness;242,206,93,analogous,0,95,223,223,explicit-lightness;242,95,232,analogous,0,95,213,111,explicit-lightness
            next|242,94,108,triadic,1,95,244,165,explicit-lightness;104,242,95,triadic,0,95,140,237,explicit-lightness;97,109,242,triadic,0,95,129,111,explicit-lightness
            move 228.1 49|236,176,242,triadic,1,95,228,49,explicit-lightness;242,237,173,triadic,0,95,248,281,explicit-lightness;176,242,237,triadic,0,95,37,183,explicit-lightness
            new move 330.2 28.5|255,214,243,-,1,92,298,57,undefined
            remove|-
            move 335.9 101.3|255,214,230,-,1,92,329,104,undefined
            add|255,214,230,complementary,1,92,329,104,undefined;214,255,240,complementary,0,92,14,238,undefined
            """.trimIndent().lines(),
        )

    @Test
    fun `there are seven pages of nine presets`() = assertEquals(List(7) { 9 }, PRESET_PAGES.map { it.size })

    @Test
    fun `a colour typed in as text stays as it is`() {
        val typed = ThemeDot(1, 2, 3, custom = "#010203", primary = true)
        val moved = SpaceTheme(listOf(typed)).withMainAt(50.0, 50.0)
        assertEquals(listOf(null, "#010203"), moved.dots.map { it.custom })
        assertEquals(listOf(true, false), moved.dots.map { it.primary })
        assertEquals(listOf("#010203"), moved.withDotRemoved().dots.map { it.custom })
    }

    @Test
    fun `there are at most three colours`() {
        val full = SpaceTheme(preset(9).dots)
        assertSame(full, full.withDotAdded())
        val typed = SpaceTheme(List(MAX_DOTS) { ThemeDot(1, 2, 3, custom = "#010203") })
        assertSame(typed, typed.withMainAt(50.0, 50.0))
        assertNull(SpaceTheme().harmony)
        assertEquals(SpaceTheme(), SpaceTheme().withDotAdded())
    }

    @Test
    fun `a harmony of another number of colours is not followed`() {
        val typed = ThemeDot(1, 2, 3, custom = "#010203")
        val moved = SpaceTheme(listOf(ThemeDot(200, 40, 40, algorithm = "triadic", primary = true), typed, typed)).withMainAt(50.0, 50.0)
        assertEquals(listOf(null, "#010203", "#010203"), moved.dots.map { it.custom })
    }

    @Test
    fun `the main colour is moved wherever it stands in the list`() {
        val theme = SpaceTheme(listOf(ThemeDot(1, 1, 1, x = 100.0, y = 100.0), ThemeDot(2, 2, 2, x = 200.0, y = 100.0, primary = true)))
        assertEquals(200.0, theme.wheelDots.first().x, 0.0)
        val moved = theme.withMainAt(210.0, 120.0).dots
        assertEquals(listOf(true, false), moved.map { it.primary })
        assertEquals(210.0, moved[0].x, 0.0)
    }

    @Test
    fun `choosing a texture turns it on and choosing none turns it off`() {
        val sand = SpaceTheme().withTextureType("sand")
        assertEquals(0.625, sand.texture, 0.0)
        assertEquals(0.25, sand.withTextureStrength(0.25).withTextureType("denim").texture, 0.0)
        val none = sand.withTextureType(NO_TEXTURE)
        assertEquals(0.0, none.texture, 0.0)
        assertEquals("grain", none.withTextureStrength(0.5).textureType)
    }

    @Test
    fun `drawn textures are as dark and as strong as Zen's pictures`() {
        val zen = mapOf(Texture.GRAIN to (68.3 to 35.6), Texture.SAND to (50.2 to 28.7), Texture.DENIM to (56.2 to 30.2), Texture.TWEED to (75.1 to 4.9))
        zen.forEach { (texture, picture) ->
            val opacity = texture.opacity()
            val mean = opacity.average()
            assertEquals("$texture", picture.first, mean, 3.0)
            assertEquals("$texture", picture.second, kotlin.math.sqrt(opacity.sumOf { (it - mean) * (it - mean) } / opacity.size), 3.0)
        }
    }
}

/** `action|colours after it`; `new` starts from a theme without colours. */
internal fun checkActions(lines: List<String>) {
    var theme = SpaceTheme()
    for (line in lines) {
        val (action, expected) = line.split('|')
        if (action.startsWith("new ")) theme = SpaceTheme()
        val words = action.removePrefix("new ").split(' ')
        theme =
            when (words[0]) {
                "move" -> theme.withMainAt(words[1].toDouble(), words[2].toDouble())
                "preset" -> theme.copy(dots = preset(words[1].toInt()).dots)
                "add" -> theme.withDotAdded()
                "remove" -> theme.withDotRemoved()
                else -> theme.withNextHarmony()
            }
        assertEquals(line, expected, describe(theme))
    }
}

internal fun preset(number: Int) = PRESET_PAGES.flatten()[number]

internal fun describe(theme: SpaceTheme) =
    theme.dots
        .joinToString(";") {
            listOf(it.red, it.green, it.blue, it.algorithm.ifEmpty { "-" }, if (it.primary) 1 else 0, it.lightness, it.x.toInt(), it.y.toInt(), it.type).joinToString(",")
        }.ifEmpty { "-" }
