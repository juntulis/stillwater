/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

// Ported from Zen's `ZenGradientGenerator.mjs` and `zen-browser-ui.css` (zen-browser/desktop,
// commit 77ebce8), only the branches of a window that isn't translucent.

package dev.zenmobile.browser.theme

import kotlin.math.abs
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/** Range of the intensity slider. */
const val MIN_OPACITY = 0.25
const val MAX_OPACITY = 0.8

const val TEXT_OPACITY = 0.9

/** Columns and rows of the small image a gradient is computed on. Zen draws the third colour in as many strips. */
internal const val GRID = 64

private const val STOPS = 12
private const val BASE_END = 0.75
private const val OVERLAY_ALPHA = 0.9
private const val OVERLAY_ASPECT = 16.0 / 10
private const val CUSTOM_ANGLE = -30.0

/** Red, green and blue, 0–255, rounded only where Zen rounds. */
internal typealias Rgb = DoubleArray

private val BLACK = rgb(0, 0, 0)
private val WHITE = rgb(255, 255, 255)

/** Zen takes the accent of a theme without colours from the system; here it is Zen's own coral. */
private val SYSTEM_ACCENT = rgb(247, 111, 83)

internal fun rgb(
    red: Int,
    green: Int,
    blue: Int,
): Rgb = doubleArrayOf(red.toDouble(), green.toDouble(), blue.toDouble())

private val ThemeDot.rgb get() = rgb(red, green, blue)

private inline fun channels(value: (Int) -> Double): Rgb = doubleArrayOf(value(0), value(1), value(2))

/** The part of a theme everything on top of the background is coloured by. */
internal class ThemeTones(
    val dark: Boolean,
    val text: Rgb,
    val accent: Rgb,
)

internal fun themeTones(
    theme: SpaceTheme,
    systemDark: Boolean,
): ThemeTones {
    val primary = theme.dots.find { it.primary } ?: theme.dots.firstOrNull()
    // Zen doesn't look into a colour typed in as text.
    val color = primary?.takeIf { it.custom == null }?.rgb ?: systemAccent(systemDark)
    val dark =
        when {
            primary == null -> systemDark
            // Unlike Zen: it would put black text on a typed in black.
            primary.custom != null -> needsLightText(color, primary.rgb)
            else -> needsLightText(color, ColorLayer(systemDark, theme.opacity).cover(color).rounded())
        }
    return ThemeTones(dark, titleColor(color, dark), accentForUi(color, dark, systemDark))
}

private fun systemAccent(systemDark: Boolean): Rgb =
    if (systemDark) {
        blend(blend(SYSTEM_ACCENT, rgb(23, 23, 26), 0.8), BLACK, 0.4)
    } else {
        blend(SYSTEM_ACCENT, rgb(240, 240, 244), 0.5)
    }

private fun titleColor(
    color: Rgb,
    dark: Boolean,
) = blend(color, if (dark) WHITE else BLACK, 0.14)

private fun needsLightText(
    color: Rgb,
    background: Rgb,
): Boolean {
    fun contrast(dark: Boolean) = contrastRatio(background, blend(titleColor(color, dark), background, TEXT_OPACITY))
    return contrast(true) > contrast(false)
}

private fun accentForUi(
    color: Rgb,
    dark: Boolean,
    systemDark: Boolean,
): Rgb {
    if (dark || color[0] == color[1] && color[1] == color[2]) return color
    val (hue, saturation, lightness) = rgbToHsl(color)
    return hslToRgb(hue / 360, min(1.0, saturation + 0.3), lightness * 0.4 + (if (systemDark) 0.62 else 0.42) * 0.6)
}

/** A theme's colours over the near black or white Zen puts under them; the intensity slider sets how much shows through. */
internal class ColorLayer(
    systemDark: Boolean,
    opacity: Double,
) {
    private val under = if (systemDark) 19.0 else 255.0
    private val intensity = ((opacity - MIN_OPACITY) / (MAX_OPACITY - MIN_OPACITY)).coerceIn(0.0, 1.0).pow(2)
    private val alpha = 0.2 + (0.88 - 0.2) * intensity
    private val mix = 0.18 * intensity

    fun cover(color: Rgb): Rgb = channels { color[it] * alpha + under * (1 - alpha) }

    /** [color] as it ends up on the screen. */
    fun paint(color: Rgb): Rgb = cover(channels { color[it] * (1 - mix) + under * mix })
}

/** What fills the space behind everything: one colour or a gradient. */
internal sealed interface Backdrop {
    class Plain(
        val color: Rgb,
    ) : Backdrop

    /** [pixels] are [GRID]×[GRID] opaque ARGB values for an area of the given size, row by row. */
    fun interface Gradient : Backdrop {
        fun pixels(
            width: Float,
            height: Float,
        ): IntArray
    }
}

internal fun backdrop(
    theme: SpaceTheme,
    systemDark: Boolean,
): Backdrop {
    val dots = theme.dots
    if (dots.isEmpty()) return Backdrop.Plain(if (systemDark) rgb(0x13, 0x13, 0x13) else rgb(0xE9, 0xE9, 0xE9))
    val layer = ColorLayer(systemDark, theme.opacity)

    fun single(dot: ThemeDot) = if (dot.custom != null) dot.rgb else layer.paint(dot.rgb).rounded()
    return when {
        dots.size == 1 -> Backdrop.Plain(single(dots[0]))
        dots.any { it.custom != null } -> customGradient(dots.map(::single))
        else -> zenGradient(dots.sortedByDescending { it.primary }.map { it.rgb }, layer)
    }
}

private fun customGradient(stops: List<Rgb>) =
    Backdrop.Gradient { width, height ->
        val angle = Math.toRadians(CUSTOM_ANGLE)
        val dx = sin(angle)
        val dy = -cos(angle)
        val length = abs(width * dx) + abs(height * dy)
        gridPixels { u, v ->
            val along = ((u - 0.5) * width * dx + (v - 0.5) * height * dy) / length + 0.5
            stops.at(along)
        }
    }

/** From the first colour to the second across the area, the third growing stronger from top to bottom. */
private fun zenGradient(
    colors: List<Rgb>,
    layer: ColorLayer,
): Backdrop.Gradient {
    val from = rgbToOklab(colors[0])
    val to = rgbToOklab(colors[1])

    fun base(position: Double): Rgb = oklabToRgb(mix(from, to, (position / BASE_END).coerceIn(0.0, 1.0)))
    val baseStops = List(STOPS) { layer.paint(base(it / (STOPS - 1.0))).rounded() }
    val overlay = colors.getOrNull(2)?.let { third -> List(GRID) { column -> overlayStrip((column + 0.5) / GRID, ::base, third, layer) } }
    return Backdrop.Gradient { width, height ->
        val direction = Diagonal(width.toDouble(), height.toDouble())
        gridPixels { u, v ->
            val color = baseStops.at(direction.along(u * width, v * height))
            val over = overlay?.get((u * GRID).toInt())?.at(v) ?: return@gridPixels color
            channels { color[it] * (1 - over[3]) + over[it] }
        }
    }
}

/** The line Zen's base gradient runs along: a diagonal of the area that leans towards its longer side. */
private class Diagonal(
    width: Double,
    height: Double,
) {
    private val dx = min(width, width * width / height)
    private val dy = min(height, height * height / width)
    private val x0 = (width - dx) / 2
    private val y0 = (height - dy) / 2

    fun along(
        x: Double,
        y: Double,
    ): Double = ((x - x0) * dx + (y - y0) * dy) / (dx * dx + dy * dy)
}

/** Stops, top to bottom, of the third colour: red, green and blue already multiplied by the alpha in the fourth place. */
private fun overlayStrip(
    u: Double,
    base: (Double) -> Rgb,
    third: Rgb,
    layer: ColorLayer,
): List<DoubleArray> {
    // Zen works this layer out for a 16:10 window whatever the real shape is.
    val height = 1 / OVERLAY_ASPECT
    return List(STOPS) { stop ->
        val v = stop / (STOPS - 1.0)
        if (stop == 0) return@List DoubleArray(4)
        val along = (u + (v - 0.5 + height / 2) * height) / (1 + height * height)
        val color = base(along.coerceIn(0.0, 1.0))
        val under = layer.paint(color)
        val target = layer.paint(mixLinear(color, third, v * OVERLAY_ALPHA))
        var alpha = v * OVERLAY_ALPHA
        for (i in 0..2) {
            if (target[i] < under[i]) alpha = max(alpha, (under[i] - target[i]) / under[i])
            if (target[i] > under[i]) alpha = max(alpha, (target[i] - under[i]) / (255 - under[i]))
        }
        alpha = min(1.0, alpha)
        DoubleArray(4) { if (it == 3) alpha else (target[it] - under[it] * (1 - alpha)).coerceIn(0.0, 255 * alpha) }
    }
}

private inline fun gridPixels(colorAt: (Double, Double) -> Rgb): IntArray =
    IntArray(GRID * GRID) {
        val color = colorAt((it % GRID + 0.5) / GRID, (it / GRID + 0.5) / GRID)
        (0xFF shl 24) or (color[0].roundToInt() shl 16) or (color[1].roundToInt() shl 8) or color[2].roundToInt()
    }

/** The value at [position], 0–1, between evenly spaced stops. */
private fun List<DoubleArray>.at(position: Double): DoubleArray {
    val scaled = position.coerceIn(0.0, 1.0) * lastIndex
    val index = min(scaled.toInt(), lastIndex - 1)
    return mix(this[index], this[index + 1], scaled - index)
}

private fun mix(
    first: DoubleArray,
    second: DoubleArray,
    share: Double,
) = DoubleArray(first.size) { first[it] + (second[it] - first[it]) * share }

private fun Rgb.rounded(): Rgb = channels { this[it].roundToInt().toDouble() }

/** [share] of [first] and the rest of [second]. */
private fun blend(
    first: Rgb,
    second: Rgb,
    share: Double,
): Rgb = channels { first[it] * share + second[it] * (1 - share) }.rounded()

private fun mixLinear(
    first: Rgb,
    second: Rgb,
    share: Double,
): Rgb =
    channels {
        val from = toLinear(first[it])
        toGamma(from + (toLinear(second[it]) - from) * share)
    }

private fun toLinear(channel: Double): Double = (channel / 255).let { if (it <= 0.04045) it / 12.92 else ((it + 0.055) / 1.055).pow(2.4) }

private fun toGamma(linear: Double): Double =
    ((if (linear <= 0.0031308) linear * 12.92 else 1.055 * linear.pow(1 / 2.4) - 0.055) * 255).coerceIn(0.0, 255.0)

private fun rgbToOklab(color: Rgb): DoubleArray {
    val r = toLinear(color[0])
    val g = toLinear(color[1])
    val b = toLinear(color[2])
    val l = cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b)
    val m = cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b)
    val s = cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b)
    return doubleArrayOf(
        0.2104542553 * l + 0.793617785 * m - 0.0040720468 * s,
        1.9779984951 * l - 2.428592205 * m + 0.4505937099 * s,
        0.0259040371 * l + 0.7827717662 * m - 0.808675766 * s,
    )
}

private fun oklabToRgb(lab: DoubleArray): Rgb {
    val l = (lab[0] + 0.3963377774 * lab[1] + 0.2158037573 * lab[2]).pow(3)
    val m = (lab[0] - 0.1055613458 * lab[1] - 0.0638541728 * lab[2]).pow(3)
    val s = (lab[0] - 0.0894841775 * lab[1] - 1.291485548 * lab[2]).pow(3)
    return doubleArrayOf(
        toGamma(4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s),
        toGamma(-1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s),
        toGamma(-0.0041960863 * l - 0.7034186147 * m + 1.707614701 * s),
    )
}

private fun contrastRatio(
    first: Rgb,
    second: Rgb,
): Double {
    val a = luminance(first)
    val b = luminance(second)
    return (max(a, b) + 0.05) / (min(a, b) + 0.05)
}

private fun luminance(color: Rgb): Double = toLinear(color[0]) * 0.2126 + toLinear(color[1]) * 0.7152 + toLinear(color[2]) * 0.0722

/** Hue in degrees, −60 to 300; saturation and lightness 0–1. */
private fun rgbToHsl(color: Rgb): DoubleArray {
    val (r, g, b) = channels { color[it] / 255 }
    val highest = maxOf(r, g, b)
    val lowest = minOf(r, g, b)
    val range = highest - lowest
    val lightness = (lowest + highest) / 2
    if (range == 0.0) return doubleArrayOf(0.0, 0.0, lightness)
    val hue =
        when (highest) {
            r -> (g - b) / range
            g -> (b - r) / range + 2
            else -> (r - g) / range + 4
        }
    return doubleArrayOf(hue * 60, range / (1 - abs(2 * lightness - 1)), lightness)
}

/** All three from 0 to 1. */
internal fun hslToRgb(
    hue: Double,
    saturation: Double,
    lightness: Double,
): Rgb {
    val high = if (lightness < 0.5) lightness * (1 + saturation) else lightness + saturation - lightness * saturation
    val low = 2 * lightness - high

    fun channel(shift: Double): Double {
        val t = (hue + shift).let { if (it < 0) it + 1 else if (it > 1) it - 1 else it }
        return when {
            t < 1.0 / 6 -> low + (high - low) * 6 * t
            t < 0.5 -> high
            t < 2.0 / 3 -> low + (high - low) * (2.0 / 3 - t) * 6
            else -> low
        } * 255
    }
    return doubleArrayOf(channel(1.0 / 3), channel(0.0), channel(-1.0 / 3)).rounded()
}

/** Hue in degrees, 0–360; the others 0–1. */
internal fun hsbToRgb(
    hue: Double,
    saturation: Double,
    brightness: Double,
): Rgb {
    val chroma = brightness * saturation
    val second = chroma * (1 - abs((hue / 60) % 2 - 1))
    val (r, g, b) =
        when (floor(hue % 360 / 60).toInt()) {
            0 -> doubleArrayOf(chroma, second, 0.0)
            1 -> doubleArrayOf(second, chroma, 0.0)
            2 -> doubleArrayOf(0.0, chroma, second)
            3 -> doubleArrayOf(0.0, second, chroma)
            4 -> doubleArrayOf(second, 0.0, chroma)
            else -> doubleArrayOf(chroma, 0.0, second)
        }
    val rest = brightness - chroma
    return doubleArrayOf((r + rest) * 255, (g + rest) * 255, (b + rest) * 255).rounded()
}
