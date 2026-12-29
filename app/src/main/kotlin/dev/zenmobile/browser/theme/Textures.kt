package dev.zenmobile.browser.theme

import android.graphics.Bitmap
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.random.Random

/** `textureType` of a theme without a texture. */
const val NO_TEXTURE = "none"

/** What Zen turns a texture on with. */
private const val FIRST_STRENGTH = 10.0 / 16

/**
 * A texture over the background: black pixels of varying [opacity], repeated. Zen ships pictures;
 * these are drawn in code with the same average darkness and contrast.
 */
internal enum class Texture(
    val id: String,
    /** How strong it is at full strength (Zen's `--zen-grain-alpha`). */
    val alpha: Float,
    /** Opacity, 0–255, of every pixel of the [TILE]×[TILE] tile. */
    val opacity: () -> IntArray,
) {
    GRAIN("grain", 0.7f, ::grain),
    SAND("sand", 0.3f, ::sand),
    DENIM("denim", 0.85f, ::denim),
    TWEED("tweed", 0.85f, ::tweed),
    ;

    val brush: Brush by lazy {
        val pixels = opacity().also { for (i in it.indices) it[i] = it[i] shl 24 }
        val tile = Bitmap.createBitmap(pixels, TILE, TILE, Bitmap.Config.ARGB_8888)
        ShaderBrush(ImageShader(tile.asImageBitmap(), TileMode.Repeated, TileMode.Repeated))
    }

    companion object {
        const val PIXELS_PER_DP = 2f
        const val TILE = 200

        /** Null for no texture. A type this version doesn't know is grain, as in Zen. */
        fun of(id: String): Texture? = if (id == NO_TEXTURE) null else entries.find { it.id == id } ?: GRAIN
    }
}

fun SpaceTheme.withTextureType(type: String): SpaceTheme =
    copy(
        textureType = type,
        texture = if (type == NO_TEXTURE) 0.0 else if (texture > 0) texture else FIRST_STRENGTH,
    )

fun SpaceTheme.withTextureStrength(strength: Double): SpaceTheme =
    copy(texture = strength, textureType = if (strength > 0 && textureType == NO_TEXTURE) Texture.GRAIN.id else textureType)

private inline fun tile(opacity: (x: Int, y: Int) -> Double) =
    IntArray(Texture.TILE * Texture.TILE) {
        opacity(it % Texture.TILE, it / Texture.TILE).roundToInt().coerceIn(0, 255)
    }

/** Bell-shaped noise around zero, within ±1.5. */
private fun Random.noise() = nextDouble() + nextDouble() + nextDouble() - 1.5

private fun grain(): IntArray {
    val random = Random(1)
    return tile { _, _ -> 68 + 72 * random.noise() }
}

/** Little stones: every pixel belongs to the nearest of scattered points, with a dark line between two of them. */
private fun sand(): IntArray {
    val random = Random(2)
    val size = 8
    val count = Texture.TILE / size
    val shiftX = DoubleArray(count * count) { random.nextDouble() }
    val shiftY = DoubleArray(count * count) { random.nextDouble() }
    val shade = DoubleArray(count * count) { 5 + 60 * random.nextDouble() }
    return tile { x, y ->
        var nearest = Double.MAX_VALUE
        var second = Double.MAX_VALUE
        var stone = 0
        for (row in y / size - 1..y / size + 1) {
            for (column in x / size - 1..x / size + 1) {
                val index = row.mod(count) * count + column.mod(count)
                val dx = (column + shiftX[index]) * size - x
                val dy = (row + shiftY[index]) * size - y
                val distance = sqrt(dx * dx + dy * dy)
                if (distance < nearest) {
                    second = nearest
                    nearest = distance
                    stone = index
                } else if (distance < second) {
                    second = distance
                }
            }
        }
        if (second - nearest < 0.9) 95.0 else shade[stone]
    }
}

/** Diagonal ribs. */
private fun denim(): IntArray {
    val random = Random(3)
    return tile { x, y -> 56 + 40 * cos((x + y) * 2 * PI / 10) + 14 * random.noise() }
}

/** Herringbone, barely visible: ribs that change direction every 20 pixels. */
private fun tweed(): IntArray {
    val random = Random(4)
    return tile { x, y ->
        val along = if (floor(x / 20.0).toInt() % 2 == 0) x + y else y - x
        75 + 5 * cos(along * 2 * PI / 10) + 7 * random.noise()
    }
}
