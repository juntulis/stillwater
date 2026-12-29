/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

// Ported from Zen's `ZenGradientGenerator.mjs` and `theme-picker.inc` (zen-browser/desktop, commit 77ebce8).

package dev.zenmobile.browser.theme

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Side of the square all dot positions are measured on: Zen's picker, 364 wide, without its padding and border. */
const val WHEEL_SIZE = 342.0
const val MAX_DOTS = 3

private const val CENTER = WHEEL_SIZE / 2

/** Dots from the presets: moving them changes the hue and saturation, their lightness stays. */
private const val EXPLICIT_LIGHTNESS = "explicit-lightness"
private const val BLACK_WHITE = "explicit-black-white"

/** What Zen really stores for a dot put on the wheel by hand. */
private const val NO_TYPE = "undefined"

/** How the other colours follow the main one: the angles they are turned by around the wheel. */
enum class Harmony(
    /** Zen's `algorithm`. */
    val id: String,
    val angles: List<Int>,
) {
    COMPLEMENTARY("complementary", listOf(180)),
    SINGLE_ANALOGOUS("singleAnalogous", listOf(310)),
    SPLIT_COMPLEMENTARY("splitComplementary", listOf(150, 210)),
    ANALOGOUS("analogous", listOf(50, 310)),
    TRIADIC("triadic", listOf(120, 240)),
    FLOATING("floating", emptyList()),
    ;

    companion object {
        /** All harmonies of [count] colours, the one Zen starts with first. */
        fun of(count: Int): List<Harmony> = entries.filter { it.angles.size + 1 == count }

        internal fun find(
            id: String,
            count: Int,
        ): Harmony = (of(count) + FLOATING).let { choices -> choices.find { it.id == id } ?: choices.first() }
    }
}

/** The colours on the wheel, the main one first. Colours typed in as text have no place there; no change here touches them. */
val SpaceTheme.wheelDots: List<ThemeDot> get() = dots.filter { it.custom == null }.sortedByDescending { it.primary }

/** Null until there are colours on the wheel. */
val SpaceTheme.harmony: Harmony? get() = wheelDots.let { if (it.isEmpty()) null else Harmony.find(it[0].algorithm, it.size) }

/** The nearest place to ([x], [y]) a dot can be dragged to. */
fun insideWheel(
    x: Double,
    y: Double,
): Pair<Double, Double> {
    val distance = length(x - CENTER, y - CENTER)
    if (distance <= CENTER) return x to y
    return CENTER + (x - CENTER) / distance * CENTER to CENTER + (y - CENTER) / distance * CENTER
}

/** Moves the main colour, and the others after it; without any colours puts the first one there. */
fun SpaceTheme.withMainAt(
    x: Double,
    y: Double,
): SpaceTheme {
    val (insideX, insideY) = insideWheel(x, y)
    val wheel = wheelDots
    if (wheel.isEmpty()) {
        if (dots.size >= MAX_DOTS) return this
        val first = ThemeDot(0, 0, 0, x = insideX, y = insideY, type = NO_TYPE)
        return withWheel(listOf(first), dots.firstOrNull()?.algorithm.orEmpty())
    }
    return arranged(listOf(wheel[0].copy(x = insideX, y = insideY)) + wheel.drop(1), Harmony.find(wheel[0].algorithm, wheel.size))
}

fun SpaceTheme.withDotAdded(): SpaceTheme {
    val wheel = wheelDots
    if (wheel.isEmpty() || dots.size >= MAX_DOTS) return this
    return arranged(wheel, Harmony.of(wheel.size + 1).first())
}

fun SpaceTheme.withDotRemoved(): SpaceTheme {
    val rest = wheelDots.dropLast(1)
    if (rest.isEmpty()) return copy(dots = dots.filter { it.custom != null })
    return arranged(rest, Harmony.find("", rest.size))
}

fun SpaceTheme.withNextHarmony(): SpaceTheme {
    val choices = Harmony.of(wheelDots.size)
    if (choices.isEmpty()) return this
    return arranged(wheelDots, choices[(choices.indexOf(harmony) + 1) % choices.size])
}

/** Places the colours of [harmony] around the first of [wheel]. */
private fun SpaceTheme.arranged(
    wheel: List<ThemeDot>,
    harmony: Harmony,
): SpaceTheme {
    if (harmony.angles.isEmpty()) return withWheel(wheel, harmony.id)
    val main = wheel[0]
    val angle = degrees(main.x - CENTER, main.y - CENTER)
    val distance = min(length(main.x - CENTER, main.y - CENTER), CENTER)
    val others =
        harmony.angles.map {
            val turned = (angle + it) % 360 * PI / 180
            main.copy(x = CENTER + distance * cos(turned), y = CENTER + distance * sin(turned))
        }
    return withWheel(listOf(main) + others, harmony.id)
}

/** Gives [wheel] the colours of its places. All colours share one lightness value, the last one worked out, as in Zen. */
private fun SpaceTheme.withWheel(
    wheel: List<ThemeDot>,
    algorithm: String,
): SpaceTheme {
    var lightness = wheel[0].lightness
    val placed =
        wheel.map { dot ->
            val color = wheelColor(dot.x, dot.y, dot.type, lightness)
            lightness = color.lightness
            dot.copy(
                red = color.rgb[0].toInt(),
                green = color.rgb[1].toInt(),
                blue = color.rgb[2].toInt(),
                x = dot.x.roundToInt().toDouble(),
                y = dot.y.roundToInt().toDouble(),
            )
        }
    return copy(
        dots =
            (placed + dots.filter { it.custom != null }).mapIndexed { index, dot ->
                dot.copy(algorithm = algorithm, primary = index == 0, lightness = lightness)
            },
    )
}

private fun length(
    x: Double,
    y: Double,
) = sqrt(x * x + y * y)

/** Direction from the centre, 0–360, clockwise from the right. */
private fun degrees(
    x: Double,
    y: Double,
) = (atan2(y, x) * (180 / PI) + 360) % 360

private class WheelColor(
    val rgb: Rgb,
    val lightness: Int,
)

private fun wheelColor(
    x: Double,
    y: Double,
    type: String?,
    lightness: Int,
): WheelColor {
    // Zen adds half a dot to the position and 30 to every side of the wheel: the middle is 1 off.
    val dx = x + 29 - (CENTER + 30)
    val dy = y + 29 - (CENTER + 30)
    val inward = 1 - min((length(dx, dy) - 0.2) / (CENTER + 15), 1.0)
    val hue = degrees(dx, dy)
    val outward = ((1 - inward) * 100).roundToInt()
    return when (type) {
        EXPLICIT_LIGHTNESS -> WheelColor(hsbToRgb(hue, inward, lightness / 100.0).inRange(), lightness)
        BLACK_WHITE -> WheelColor(hslToRgb(0.0, 0.0, outward / 100.0).inRange(), outward)
        else -> WheelColor(hslToRgb(hue / 360, 0.9 + (1 - inward) * 0.1, outward / 100.0).inRange(), outward)
    }
}

private fun Rgb.inRange(): Rgb = DoubleArray(3) { this[it].coerceIn(0.0, 255.0) }

/** A ready-made theme: Zen keeps where its main colour lies and derives the rest. */
class ThemePreset internal constructor(
    x: Int,
    y: Int,
    lightness: Int,
    /** 0xRRGGBB, or null for the colour of the place. */
    color: Int?,
    harmony: Harmony,
) {
    val dots: List<ThemeDot> =
        SpaceTheme()
            .arranged(
                listOf(
                    ThemeDot(0, 0, 0, x = x.toDouble(), y = y.toDouble(), lightness = lightness, type = if (color == null) BLACK_WHITE else EXPLICIT_LIGHTNESS),
                ),
                harmony,
            ).dots
            .let { dots ->
                if (color == null) return@let dots
                listOf(dots[0].copy(red = color shr 16, green = color shr 8 and 0xFF, blue = color and 0xFF)) + dots.drop(1)
            }
}

/** Zen's pages of ready-made themes, nine on each. */
val PRESET_PAGES: List<List<ThemePreset>> by lazy {
    val colorful =
        listOf(
            Swatch(330, 248, 95, 0xF2EAE4),
            Swatch(282, 127, 95, 0xF29BBB),
            Swatch(255, 75, 65, 0xA6729D),
            Swatch(244, 165, 95, 0xF25E6B),
            Swatch(234, 190, 100, 0xFF8558),
            Swatch(217, 220, 97, 0xF8D558),
            Swatch(135, 191, 91, 0x34E895),
            Swatch(84, 145, 85, 0x6CBAD9),
            Swatch(99, 54, 54, 0x666789),
        )
    val light =
        listOf(
            Swatch(349, 219, 100, 0xFEFBFA),
            Swatch(323, 94, 100, 0xFFE9F3),
            Swatch(274, 47, 95, 0xF1D1EC),
            Swatch(319, 154, 100, 0xFFCBD1),
            Swatch(319, 219, 100, 0xFFE0D3),
            Swatch(288, 292, 100, 0xFFF9E5),
            Swatch(38, 265, 99, 0xDEFDEB),
            Swatch(17, 125, 99, 0xDCF3FC),
            Swatch(88, 36, 90, 0xC5C6E5),
        )
    val dark =
        listOf(
            Swatch(188, 53, 35, 0x4E3A5A),
            Swatch(244, 111, 41, 0x693558),
            Swatch(255, 170, 56, 0x8F4042),
            Swatch(233, 199, 69, 0xB16D40),
            Swatch(232, 226, 84, 0xD7B35D),
            Swatch(250, 299, 80, 0xCDCCA4),
            Swatch(85, 275, 66, 0x7AA982),
            Swatch(112, 197, 38, 0x226149),
            Swatch(117, 136, 42, 0x26456B),
        )
    val blackWhite = listOf(340, 337, 315, 292, 270, 247, 225, 202, 180)
    listOf(colorful, light, dark).flatMap { page ->
        listOf(Harmony.FLOATING, Harmony.ANALOGOUS).map { harmony ->
            page.map { ThemePreset(it.x, it.y, it.lightness, it.color, harmony) }
        }
    } + listOf(blackWhite.map { ThemePreset(it, 180, 50, null, Harmony.FLOATING) })
}

private class Swatch(
    val x: Int,
    val y: Int,
    val lightness: Int,
    val color: Int,
)
