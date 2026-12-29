package dev.zenmobile.browser.theme

import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.withSaveLayer
import kotlin.math.roundToInt

/** How a workspace's theme looks: the colours everything around the page is painted with. */
class ChromePaint internal constructor(
    theme: SpaceTheme,
    systemDark: Boolean,
    tones: ThemeTones,
) {
    /** Light text on a dark background. */
    val dark: Boolean = tones.dark
    val text: Color = tones.text.toColor().copy(alpha = TEXT_OPACITY.toFloat())
    val accent: Color = tones.accent.toColor()

    internal val background: Brush by lazy(LazyThreadSafetyMode.NONE) {
        when (val backdrop = backdrop(theme, systemDark)) {
            is Backdrop.Plain -> SolidColor(backdrop.color.toColor())
            is Backdrop.Gradient -> GradientBrush(backdrop)
        }
    }
    internal val texture: Texture? = Texture.of(theme.textureType)
    internal val textureStrength: Float = theme.texture.toFloat()
}

fun chromePaint(
    theme: SpaceTheme,
    systemDark: Boolean,
): ChromePaint = ChromePaint(theme, systemDark, themeTones(theme, systemDark))

/** Paints the whole drawing area with the theme's background. */
fun DrawScope.drawChrome(
    paint: ChromePaint,
    alpha: Float = 1f,
) {
    if (alpha >= 1f || paint.texture == null || paint.textureStrength <= 0f) {
        drawRect(paint.background, alpha = alpha)
        if (alpha >= 1f) paint.texture?.let { drawTexture(it, paint.textureStrength) }
        return
    }
    // Faded as one picture: a texture faded on its own would also lie on whatever is painted below.
    drawIntoCanvas { canvas ->
        canvas.withSaveLayer(size.toRect(), Paint().apply { this.alpha = alpha }) { drawChrome(paint) }
    }
}

internal fun DrawScope.drawTexture(
    texture: Texture,
    strength: Float,
) {
    if (strength <= 0f) return
    val scale = density / Texture.PIXELS_PER_DP
    scale(scale, scale, Offset.Zero) { drawRect(texture.brush, size = size / scale, alpha = strength * texture.alpha) }
}

/** One small opaque picture stretched over the area, so that fading it fades every colour of the gradient equally. */
private class GradientBrush(
    private val gradient: Backdrop.Gradient,
) : ShaderBrush() {
    override fun createShader(size: Size): Shader {
        val pixels = gradient.pixels(size.width, size.height)
        val bitmap = Bitmap.createBitmap(pixels, GRID, GRID, Bitmap.Config.ARGB_8888)
        return ImageShader(bitmap.asImageBitmap()).apply {
            setLocalMatrix(Matrix().apply { setScale(size.width / GRID, size.height / GRID) })
        }
    }
}

private fun Rgb.toColor() = Color(this[0].roundToInt(), this[1].roundToInt(), this[2].roundToInt())
