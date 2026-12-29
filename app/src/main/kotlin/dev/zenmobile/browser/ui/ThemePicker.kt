package dev.zenmobile.browser.ui

import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.zenmobile.browser.theme.ChromePaint
import dev.zenmobile.browser.theme.Harmony
import dev.zenmobile.browser.theme.MAX_DOTS
import dev.zenmobile.browser.theme.MAX_OPACITY
import dev.zenmobile.browser.theme.MIN_OPACITY
import dev.zenmobile.browser.theme.NO_TEXTURE
import dev.zenmobile.browser.theme.PRESET_PAGES
import dev.zenmobile.browser.theme.SpaceTheme
import dev.zenmobile.browser.theme.Texture
import dev.zenmobile.browser.theme.ThemeDot
import dev.zenmobile.browser.theme.WHEEL_SIZE
import dev.zenmobile.browser.theme.chromePaint
import dev.zenmobile.browser.theme.drawTexture
import dev.zenmobile.browser.theme.harmony
import dev.zenmobile.browser.theme.insideWheel
import dev.zenmobile.browser.theme.wheelDots
import dev.zenmobile.browser.theme.withDotAdded
import dev.zenmobile.browser.theme.withDotRemoved
import dev.zenmobile.browser.theme.withMainAt
import dev.zenmobile.browser.theme.withNextHarmony
import dev.zenmobile.browser.theme.withTextureStrength
import dev.zenmobile.browser.theme.withTextureType
import dev.zenmobile.browser.tr
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

private const val PRESETS_IN_ROW = 5
private const val HALF_WAVES = 12

/** The knob stops at this many places around the circle. */
private const val KNOB_STEPS = 16

private val textures: List<Pair<String, String>>
    get() =
        listOf(
            NO_TEXTURE to tr("None", "Nėra"),
            Texture.GRAIN.id to tr("Grain", "Grūdai"),
            Texture.SAND.id to tr("Sand", "Smėlis"),
            Texture.DENIM.id to tr("Denim", "Džinsas"),
            Texture.TWEED.id to tr("Tweed", "Tvidas"),
        )

/** Zen's theme picker. It has no background of its own: it lies on one painted with [theme]. */
@Composable
fun ThemePicker(
    theme: SpaceTheme,
    systemDark: Boolean,
    onChange: (SpaceTheme) -> Unit,
    modifier: Modifier = Modifier,
) {
    val paint = remember(theme, systemDark) { chromePaint(theme, systemDark) }
    CompositionLocalProvider(LocalContentColor provides paint.text) {
        Column(modifier, Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
            Wheel(theme, paint.dark, onChange)
            Presets(theme, onChange)
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(20.dp), Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Label(tr("Brightness", "Ryškumas"))
                    IntensitySlider(theme, onChange)
                }
                TextureKnob(theme, paint, onChange)
            }
            Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
                Label(tr("Texture", "Tekstūra"))
                TextureChoice(theme, onChange)
            }
        }
    }
}

@Composable
private fun Label(text: String) = Text(text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)

@Composable
private fun Wheel(
    theme: SpaceTheme,
    dark: Boolean,
    onChange: (SpaceTheme) -> Unit,
) {
    val color = if (dark) Color.White else Color.Black
    val dots = theme.wheelDots
    // On an unfolded screen the whole picker should fit without scrolling.
    val side = (LocalWindowInfo.current.containerDpSize.height * 0.42f).coerceIn(240.dp, 380.dp)
    Box(
        Modifier
            .widthIn(max = side)
            .fillMaxWidth()
            .aspectRatio(1f)
            .clip(RoundedCornerShape(16.dp))
            .background(color.copy(alpha = if (dark) 0.03f else 0.05f))
            .drawWithCache {
                val step = 6.dp.toPx()
                val count = (size.width / step).toInt() + 1
                val points = List(count * count) { Offset((it % count + 0.5f) * step, (it / count + 0.5f) * step) }
                onDrawBehind {
                    drawPoints(points, PointMode.Points, color.copy(alpha = if (dark) 0.05f else 0.1f), 2.dp.toPx(), StrokeCap.Round)
                }
            },
    ) {
        WheelDots(theme, dots, onChange)
        if (theme.dots.isEmpty()) {
            Text(
                tr("Tap to add a color", "Palieskite, kad pridėtumėte spalvą"),
                Modifier.align(Alignment.Center),
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp)) {
            IconButton({ onChange(theme.withDotAdded()) }, enabled = dots.isNotEmpty() && theme.dots.size < MAX_DOTS) {
                Icon(Icons.Plus, tr("Add color", "Pridėti spalvą"))
            }
            IconButton({ onChange(theme.withDotRemoved()) }, enabled = dots.isNotEmpty()) {
                Icon(Icons.Minus, tr("Remove color", "Pašalinti spalvą"))
            }
            IconButton({ onChange(theme.withNextHarmony()) }, enabled = dots.size > 1) { HarmonyIcon(theme.harmony) }
        }
    }
}

@Composable
private fun WheelDots(
    theme: SpaceTheme,
    dots: List<ThemeDot>,
    onChange: (SpaceTheme) -> Unit,
) {
    val latest by rememberUpdatedState(theme)
    val change by rememberUpdatedState(onChange)
    // Where exactly the main dot is dragged: the theme keeps whole units, which would make it move in steps.
    var finger by remember { mutableStateOf<Offset?>(null) }
    val places =
        dots.mapIndexed { index, dot ->
            val target = finger.takeIf { index == 0 } ?: Offset(dot.x.toFloat(), dot.y.toFloat())
            animateOffsetAsState(target, if (finger == null) spring(0.7f, 250f) else snap(), label = "dot")
        }
    Canvas(
        Modifier
            .fillMaxSize()
            .graphicsLayer()
            .semantics { contentDescription = tr("Color field: drag the dot to change the color", "Spalvų laukas: vilkite tašką spalvai pakeisti") }
            .pointerInput(Unit) {
                awaitEachGesture {
                    fun unit() = size.width / WHEEL_SIZE.toFloat()

                    fun move(to: Offset) = change(latest.withMainAt(to.x.toDouble(), to.y.toDouble()))
                    val down = awaitFirstDown()
                    val main = latest.wheelDots.firstOrNull()?.let { Offset(it.x.toFloat(), it.y.toFloat()) }
                    val grabbed = main?.minus(down.position / unit())?.takeIf { it.getDistance() * unit() < 28.dp.toPx() }
                    if (grabbed == null) {
                        // Only a tap: the sheet is scrolled by dragging from here.
                        waitForUpOrCancellation()?.let { move(it.position / unit()) }
                        return@awaitEachGesture
                    }
                    down.consume()
                    try {
                        drag(down.id) {
                            it.consume()
                            val to = it.position / unit() + grabbed
                            val (x, y) = insideWheel(to.x.toDouble(), to.y.toDouble())
                            finger = Offset(x.toFloat(), y.toFloat())
                            move(to)
                        }
                    } finally {
                        finger = null
                    }
                }
            },
    ) {
        for (index in dots.indices.reversed()) {
            val center = places[index].value * (size.width / WHEEL_SIZE.toFloat())
            val radius = (if (index == 0) 22.dp else 11.dp).toPx()
            // The thin dark edge keeps the white ring visible on a light theme.
            drawCircle(Color.Black.copy(alpha = 0.15f), radius + 1.dp.toPx(), center)
            drawCircle(Color.White, radius, center)
            drawCircle(dots[index].color, radius * 0.73f, center)
        }
    }
}

private val ThemeDot.color get() = Color(red, green, blue)

/** Shows how the colours lie around the wheel now. */
@Composable
private fun HarmonyIcon(harmony: Harmony?) {
    val color = LocalContentColor.current
    val name =
        when (harmony) {
            Harmony.COMPLEMENTARY -> tr(", now complementary", ", dabar papildomas")
            Harmony.SINGLE_ANALOGOUS -> tr(", now neighboring", ", dabar gretimas")
            Harmony.SPLIT_COMPLEMENTARY -> tr(", now split complementary", ", dabar skaidytas")
            Harmony.ANALOGOUS -> tr(", now analogous", ", dabar analoginis")
            Harmony.TRIADIC -> tr(", now triadic", ", dabar triadinis")
            Harmony.FLOATING, null -> ""
        }
    Canvas(Modifier.size(24.dp).semantics { contentDescription = tr("Change color harmony$name", "Keisti spalvų derinį$name") }) {
        val radius = 8.dp.toPx()
        drawCircle(color.copy(alpha = color.alpha * 0.4f), radius, style = Stroke(1.5.dp.toPx()))
        (listOf(0) + harmony?.angles.orEmpty()).forEachIndexed { index, angle ->
            drawCircle(color, (if (index == 0) 3.5.dp else 2.5.dp).toPx(), center + direction(angle - 90f) * radius)
        }
    }
}

/** One unit from the centre at [degrees], clockwise from the right. */
private fun direction(degrees: Float): Offset {
    val angle = degrees * PI.toFloat() / 180
    return Offset(cos(angle), sin(angle))
}

@Composable
private fun Presets(
    theme: SpaceTheme,
    onChange: (SpaceTheme) -> Unit,
) {
    val color = LocalContentColor.current
    val pager = rememberPagerState { PRESET_PAGES.size }
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        HorizontalPager(pager) { page ->
            Column {
                // Nine presets and, in the last place, the way back to no colours.
                (PRESET_PAGES[page].map { it.dots } + listOf(emptyList())).chunked(PRESETS_IN_ROW).forEachIndexed { row, line ->
                    Row {
                        line.forEachIndexed { column, dots ->
                            val number = page * PRESET_PAGES[page].size + row * PRESETS_IN_ROW + column + 1
                            Swatch(dots, dots == theme.dots, number, Modifier.weight(1f)) { onChange(theme.copy(dots = dots)) }
                        }
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(PRESET_PAGES.size) {
                Spacer(
                    Modifier.size(6.dp).drawBehind {
                        drawCircle(color.copy(alpha = if (it == pager.currentPage) 0.8f else 0.25f))
                    },
                )
            }
        }
    }
}

/** A preset's colours as Zen shows them, or a crossed-out circle for none. */
@Composable
private fun Swatch(
    dots: List<ThemeDot>,
    chosen: Boolean,
    number: Int,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val line = LocalContentColor.current
    val name =
        when (dots.size) {
            0 -> tr("No colors", "Be spalvų")
            1 -> tr("Color $number", "Spalva $number")
            else -> tr("Harmony $number", "Derinys $number")
        }
    Box(
        modifier
            .height(48.dp)
            .clip(CircleShape)
            .selectable(chosen, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = name },
        Alignment.Center,
    ) {
        Spacer(
            Modifier
                .size(34.dp)
                .clip(CircleShape)
                .drawWithCache {
                    fun corner(
                        color: Color,
                        x: Float,
                    ) = Brush.radialGradient(listOf(color, color.copy(alpha = 0f)), Offset(x, 0f), hypot(size.width, size.height))
                    val layers =
                        when (dots.size) {
                            0 -> emptyList()
                            MAX_DOTS ->
                                listOf(
                                    Brush.verticalGradient(0.4f to dots[2].color.copy(alpha = 0f), 1f to dots[2].color),
                                    corner(dots[1].color, size.width),
                                    corner(dots[0].color, 0f),
                                )
                            else -> listOf(SolidColor(dots[0].color))
                        }
                    onDrawBehind {
                        layers.forEach { drawRect(it) }
                        if (layers.isEmpty()) drawLine(line, Offset(0f, size.height), Offset(size.width, 0f), 1.5.dp.toPx())
                    }
                }.border(if (chosen) 2.dp else 1.dp, line.copy(alpha = if (chosen) 0.8f else 0.15f), CircleShape),
        )
    }
}

@Composable
private fun IntensitySlider(
    theme: SpaceTheme,
    onChange: (SpaceTheme) -> Unit,
) {
    val color = LocalContentColor.current
    val haptics = LocalHapticFeedback.current
    // Colours typed in as text are painted as they are.
    val enabled = theme.wheelDots.isNotEmpty()
    val value = theme.opacity.coerceIn(MIN_OPACITY, MAX_OPACITY)
    val progress = if (enabled) ((value - MIN_OPACITY) / (MAX_OPACITY - MIN_OPACITY)).toFloat() else 1f
    val state = remember { SliderState(value.toFloat(), trackRange = MIN_OPACITY.toFloat()..MAX_OPACITY.toFloat()) }
    state.value = value.toFloat()
    Slider(
        state,
        onValueChange = {
            val opacity = (it * 1000).roundToInt() / 1000.0
            if ((opacity * 10).roundToInt() != (value * 10).roundToInt()) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
            onChange(theme.copy(opacity = opacity))
        },
        modifier = Modifier.semantics { contentDescription = tr("Color brightness", "Spalvų ryškumas") },
        enabled = enabled,
        thumb = {
            // The box keeps one size, so that the growing thumb does not shift the track under the finger.
            Box(Modifier.size(25.dp, 55.dp), Alignment.Center) {
                if (enabled) Spacer(Modifier.size((10 + 15 * progress).dp, (40 + 15 * progress).dp).background(color, CircleShape))
            }
        },
        track = { Wave(progress, enabled) },
    )
}

/** A line that grows into a wave as [progress] goes from 0 to 1. */
@Composable
private fun Wave(
    progress: Float,
    enabled: Boolean,
) {
    val color = LocalContentColor.current
    val path = remember { Path() }
    Canvas(Modifier.fillMaxWidth().height(44.dp)) {
        val middle = size.height / 2
        val thickness = 18.dp.toPx()
        drawRoundRect(
            color.copy(alpha = 0.1f),
            Offset(0f, middle - thickness / 2),
            Size(size.width, thickness),
            CornerRadius(thickness / 2),
        )
        val step = size.width / HALF_WAVES
        // A curve's top lies at three quarters of the way to its control points.
        val reach = 16.dp.toPx() * progress * 4 / 3
        path.rewind()
        path.moveTo(0f, middle)
        for (i in 0 until HALF_WAVES) {
            val y = if (i % 2 == 0) middle - reach else middle + reach
            path.cubicTo((i + 1 / 3f) * step, y, (i + 2 / 3f) * step, y, (i + 1) * step, middle)
        }
        val passed = color.copy(alpha = if (enabled) 0.9f else 0.35f)
        val ahead = color.copy(alpha = 0.35f)
        drawPath(
            path,
            Brush.horizontalGradient(0f to passed, progress to passed, progress to ahead, 1f to ahead),
            style = Stroke(5.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

@Composable
private fun TextureKnob(
    theme: SpaceTheme,
    paint: ChromePaint,
    onChange: (SpaceTheme) -> Unit,
) {
    val color = LocalContentColor.current
    val haptics = LocalHapticFeedback.current
    val current = (theme.texture * KNOB_STEPS).roundToInt().coerceAtMost(KNOB_STEPS - 1)
    val strength = current / KNOB_STEPS.toFloat()

    // Not a function: references to one are equal whatever theme they hold, so the first would be kept.
    val turn = { step: Int ->
        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
        onChange(theme.withTextureStrength(step / KNOB_STEPS.toDouble()))
    }
    val latest by rememberUpdatedState(current)
    val turnLatest by rememberUpdatedState(turn)
    Box(
        Modifier
            .size(92.dp)
            .semantics {
                contentDescription = tr("Texture strength", "Tekstūros stiprumas")
                progressBarRangeInfo = ProgressBarRangeInfo(strength, 0f..1f - 1f / KNOB_STEPS, KNOB_STEPS - 2)
                setProgress {
                    turn((it * KNOB_STEPS).roundToInt().coerceIn(0, KNOB_STEPS - 1))
                    true
                }
            }.pointerInput(Unit) {
                awaitEachGesture {
                    // Kept here: several moves can come before the theme is drawn again.
                    var at = latest

                    fun turnTo(position: Offset) {
                        val degrees = atan2(position.y - size.height / 2f, position.x - size.width / 2f) * 180 / PI.toFloat()
                        // A full turn is no texture again, as in Zen.
                        val step = ((degrees + 450) % 360 / 360 * KNOB_STEPS).roundToInt() % KNOB_STEPS
                        if (step == at) return
                        at = step
                        turnLatest(step)
                    }
                    val down = awaitFirstDown()
                    down.consume()
                    turnTo(down.position)
                    drag(down.id) {
                        it.consume()
                        turnTo(it.position)
                    }
                }
            }.drawBehind {
                val radius = size.minDimension / 2 - 8.dp.toPx()
                for (step in 0 until KNOB_STEPS) {
                    val active = step <= current
                    val place = center + direction(step * 360f / KNOB_STEPS - 90) * radius
                    drawCircle(color.copy(alpha = if (active) 0.6f else 0.2f), 2.dp.toPx(), place)
                }
                val hand = direction(strength * 360 - 90)
                val half = 6.dp.toPx()
                drawLine(color, center + hand * (radius - half), center + hand * (radius + half), half, StrokeCap.Round)
            },
        Alignment.Center,
    ) {
        Spacer(
            Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(Brush.linearGradient(listOf(color.copy(alpha = 0.14f), color.copy(alpha = 0f))))
                .drawBehind { paint.texture?.let { drawTexture(it, max(0.5f, strength)) } }
                .border(1.dp, color.copy(alpha = 0.15f), CircleShape),
        )
    }
}

@Composable
private fun TextureChoice(
    theme: SpaceTheme,
    onChange: (SpaceTheme) -> Unit,
) {
    val color = LocalContentColor.current
    val chosen = Texture.of(theme.textureType)?.id?.takeIf { theme.texture > 0 } ?: NO_TEXTURE
    Row(Modifier.fillMaxWidth()) {
        for ((type, name) in textures) {
            Box(
                Modifier
                    .weight(1f)
                    .height(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (type == chosen) color.copy(alpha = 0.14f) else Color.Transparent)
                    .selectable(type == chosen, role = Role.RadioButton) { onChange(theme.withTextureType(type)) },
                Alignment.Center,
            ) { Text(name, fontSize = 13.sp, maxLines = 1, softWrap = false) }
        }
    }
}
