package com.ngstudio.lumosort.ui

import android.content.res.AssetManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ngstudio.lumosort.audio.Audio
import com.ngstudio.lumosort.audio.Haptics
import com.ngstudio.lumosort.audio.Sfx
import com.ngstudio.lumosort.engine.LumoPainter
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

object LColors {
    val Night = Color(0xFF1B0B3B)
    val NightDeep = Color(0xFF12072A)
    val Violet = Color(0xFF2A1458)
    val Plum = Color(0xFF3C1D78)
    val Magenta = Color(0xFFB3368C)
    val Gold = Color(0xFFFFC23D)
    val GoldDark = Color(0xFFC98A1A)
    val Teal = Color(0xFF2EC4B6)
    val Purple = Color(0xFF8E5CFF)
    val Coral = Color(0xFFFF6B6B)
    val Sky = Color(0xFF4CC9F0)
    val Green = Color(0xFF3FD07A)
    val Cream = Color(0xFFFFF3D6)
    val Ink = Color(0xFF2A1458)
    val TextDim = Color(0xFFC9B8F2)
}

object Fonts {
    lateinit var display: FontFamily
    lateinit var body: FontFamily

    fun init(am: AssetManager) {
        display = FontFamily(
            Font("fonts/fredoka.ttf", am, FontWeight.Medium),
            Font("fonts/fredoka.ttf", am, FontWeight.SemiBold),
            Font("fonts/fredoka.ttf", am, FontWeight.Bold),
        )
        body = FontFamily(
            Font("fonts/nunito.ttf", am, FontWeight.Normal),
            Font("fonts/nunito.ttf", am, FontWeight.SemiBold),
            Font("fonts/nunito.ttf", am, FontWeight.Bold),
            Font("fonts/nunito.ttf", am, FontWeight.ExtraBold),
        )
    }
}

fun titleStyle(size: TextUnit = 28.sp, color: Color = Color.White) = TextStyle(
    fontFamily = Fonts.display, fontWeight = FontWeight.Bold, fontSize = size, color = color,
    shadow = Shadow(Color(0x88000000), Offset(0f, 4f), 6f), textAlign = TextAlign.Center,
)

fun bodyStyle(size: TextUnit = 15.sp, color: Color = Color.White, weight: FontWeight = FontWeight.SemiBold) =
    TextStyle(fontFamily = Fonts.body, fontWeight = weight, fontSize = size, color = color)

/** Plays the standard UI tap feedback. */
fun uiTap() { Audio.play(Sfx.TAP); Haptics.tick() }

/** Glossy 3D "candy" button with a pressed state. */
@Composable
fun CandyButton(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = LColors.Gold,
    textColor: Color = LColors.Ink,
    height: Dp = 58.dp,
    fontSize: TextUnit = 22.sp,
    icon: Icon? = null,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val depth = 6.dp
    Box(
        modifier
            .height(height + depth)
            .clickable(src, null, enabled = enabled) { uiTap(); onClick() },
        contentAlignment = Alignment.TopCenter,
    ) {
        val base = if (enabled) color else Color(0xFF6E6688)
        Box(
            Modifier
                .matchParentSizeCompat()
                .drawBehind {
                    val d = depth.toPx()
                    val r = CornerRadius(size.height * 0.42f)
                    drawRoundRect(Color(0x55000000), topLeft = Offset(0f, d + 3f), size = Size(size.width, size.height - d), cornerRadius = r)
                    drawRoundRect(darken(base, 0.35f), topLeft = Offset(0f, d), size = Size(size.width, size.height - d), cornerRadius = r)
                },
        )
        Box(
            Modifier
                .offset(y = if (pressed) depth - 1.dp else 0.dp)
                .height(height)
                .fillMaxWidthCompat()
                .drawBehind {
                    val r = CornerRadius(size.height * 0.42f)
                    drawRoundRect(Brush.verticalGradient(listOf(lighten(base, 0.3f), base, darken(base, 0.08f))), cornerRadius = r)
                    drawRoundRect(Color.White.copy(alpha = 0.35f), topLeft = Offset(size.width * 0.06f, size.height * 0.1f),
                        size = Size(size.width * 0.88f, size.height * 0.32f), cornerRadius = CornerRadius(size.height * 0.2f))
                    drawRoundRect(Color.White.copy(alpha = 0.55f), style = Stroke(2.dp.toPx()), cornerRadius = r)
                },
            contentAlignment = Alignment.Center,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                if (icon != null) { GameIcon(icon, Modifier.size(height * 0.42f), textColor); Spacer(Modifier.width(8.dp)) }
                Text(text, style = titleStyle(fontSize, textColor).copy(shadow = Shadow(Color.White.copy(alpha = 0.4f), Offset(0f, 2f), 0f)))
            }
        }
    }
}

private fun Modifier.matchParentSizeCompat() = this.then(Modifier.fillMaxSize())
private fun Modifier.fillMaxWidthCompat() = this.then(Modifier.fillMaxSize())

/** Round glossy icon button with optional badge. */
@Composable
fun RoundButton(
    icon: Icon,
    modifier: Modifier = Modifier,
    size: Dp = 52.dp,
    color: Color = LColors.Purple,
    badge: String? = null,
    badgeColor: Color = LColors.Coral,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val scale = if (pressed) 0.9f else 1f
    Box(modifier.size(size + 8.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .size(size)
                .scale(scale)
                .clickable(src, null, enabled = enabled) { uiTap(); onClick() }
                .drawBehind {
                    val c = if (enabled) color else Color(0xFF5E5878)
                    drawCircle(Color(0x55000000), radius = this.size.minDimension / 2, center = center + Offset(0f, 4.dp.toPx()))
                    drawCircle(Brush.verticalGradient(listOf(lighten(c, 0.35f), c, darken(c, 0.2f))))
                    drawCircle(Color.White.copy(alpha = 0.3f), radius = this.size.minDimension * 0.3f, center = center + Offset(-this.size.width * 0.08f, -this.size.height * 0.16f))
                    drawCircle(Color.White.copy(alpha = 0.6f), style = Stroke(2.dp.toPx()))
                },
            contentAlignment = Alignment.Center,
        ) { GameIcon(icon, Modifier.size(size * 0.5f), Color.White) }
        if (badge != null) {
            Box(
                Modifier.align(Alignment.TopEnd).widthIn(min = 22.dp).height(22.dp)
                    .background(badgeColor, RoundedCornerShape(11.dp)).border(2.dp, Color.White, RoundedCornerShape(11.dp))
                    .padding(horizontal = 5.dp),
                contentAlignment = Alignment.Center,
            ) { Text(badge, style = titleStyle(12.sp)) }
        }
    }
}

/** Glowing rounded panel. */
@Composable
fun Panel(modifier: Modifier = Modifier, glow: Color = LColors.Purple, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier
            .drawBehind {
                val r = CornerRadius(28.dp.toPx())
                drawRoundRect(glow.copy(alpha = 0.25f), topLeft = Offset(-6f, -6f), size = Size(size.width + 12f, size.height + 12f), cornerRadius = CornerRadius(32.dp.toPx()))
                drawRoundRect(Brush.verticalGradient(listOf(Color(0xFF4A2A8C), LColors.Violet, Color(0xFF1E0E44))), cornerRadius = r)
                drawRoundRect(Color.White.copy(alpha = 0.22f), style = Stroke(2.dp.toPx()), cornerRadius = r)
            }
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        content = content,
    )
}

/** Small currency / stat chip. */
@Composable
fun Chip(icon: Icon, value: String, color: Color, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    Row(
        modifier
            .height(36.dp)
            .background(Color(0x66000000), RoundedCornerShape(18.dp))
            .border(1.5.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(18.dp))
            .then(if (onClick != null) Modifier.clickable { uiTap(); onClick() } else Modifier)
            .padding(start = 4.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(28.dp).background(color, CircleShape), contentAlignment = Alignment.Center) { GameIcon(icon, Modifier.size(18.dp), Color.White) }
        Spacer(Modifier.width(6.dp))
        Text(value, style = titleStyle(16.sp))
    }
}

/** Animated night sky with twinkling stars and an aurora ribbon. */
@Composable
fun NightSky(modifier: Modifier = Modifier, tint: Color = LColors.Magenta, content: @Composable BoxScope.() -> Unit = {}) {
    val stars = remember { List(90) { Triple(Random.nextFloat(), Random.nextFloat(), Random.nextFloat()) } }
    val t by rememberInfiniteTransition(label = "sky").animateFloat(0f, 1000f, infiniteRepeatable(tween(1_000_000, easing = LinearEasing)), label = "t")
    Box(modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            drawRect(Brush.verticalGradient(listOf(Color(0xFF0E0526), LColors.Night, Color(0xFF2A0F4E), Color(0xFF3A1258))))
            // soft drifting nebula glows
            val blobs = listOf(Triple(0.2f, 0.18f, LColors.Teal), Triple(0.8f, 0.3f, tint), Triple(0.45f, 0.55f, LColors.Purple))
            for ((k, b) in blobs.withIndex()) {
                val c = Offset(size.width * (b.first + 0.08f * sin(t * 0.12f + k * 2f)), size.height * (b.second + 0.04f * sin(t * 0.09f + k)))
                val r = size.width * 0.75f
                drawCircle(Brush.radialGradient(listOf(b.third.copy(alpha = 0.16f), Color.Transparent), center = c, radius = r), radius = r, center = c)
            }
            drawCircle(Brush.radialGradient(listOf(tint.copy(alpha = 0.25f), Color.Transparent), center = Offset(size.width * 0.5f, size.height * 1.05f), radius = size.width), radius = size.width, center = Offset(size.width * 0.5f, size.height * 1.05f))
            for ((x, y, s) in stars) {
                val tw = 0.35f + 0.65f * (0.5f + 0.5f * sin(t * (1.5f + s * 2f) + s * 40f))
                drawCircle(Color.White.copy(alpha = tw * (0.4f + s * 0.6f)), radius = (0.6f + s * 1.6f).dp.toPx(), center = Offset(x * size.width, y * size.height * 0.85f))
            }
        }
        content()
    }
}

/** The mascot, animated. */
@Composable
fun Lumo(modifier: Modifier = Modifier, size: Dp = 64.dp, mood: Int = 0) {
    val t by rememberInfiniteTransition(label = "lumo").animateFloat(0f, 10_000f, infiniteRepeatable(tween(10_000_000, easing = LinearEasing)), label = "t")
    // own layer: Lumo animates every frame; whatever panel it sits in must not be re-recorded with it
    Canvas(modifier.size(size).graphicsLayer()) {
        drawIntoCanvas { LumoPainter.draw(it.nativeCanvas, this.size.width / 2, this.size.height * 0.58f, this.size.minDimension * 0.24f, t, mood) }
    }
}

/** Pop-in animation for dialogs. */
@Composable
fun PopIn(content: @Composable () -> Unit) {
    val s = remember { Animatable(0.6f) }
    LaunchedEffect(Unit) { s.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 500f)) }
    // scale is read in the layer phase: the dialog is not recomposed on every animation frame
    Box(Modifier.graphicsLayer { scaleX = s.value; scaleY = s.value }) { content() }
}

/** Dimmed full-screen layer that centres a dialog. */
@Composable
fun Scrim(onDismiss: (() -> Unit)? = null, content: @Composable BoxScope.() -> Unit) {
    Box(
        Modifier.fillMaxSize().background(Color(0xB30A0418))
            .clickable(remember { MutableInteractionSource() }, null) { onDismiss?.invoke() },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.clickable(remember { MutableInteractionSource() }, null) {}) { content() }
    }
}

fun lighten(c: Color, t: Float) = Color(c.red + (1 - c.red) * t, c.green + (1 - c.green) * t, c.blue + (1 - c.blue) * t, c.alpha)
fun darken(c: Color, t: Float) = Color(c.red * (1 - t), c.green * (1 - t), c.blue * (1 - t), c.alpha)

// ---------------- icons ----------------
enum class Icon { PAUSE, RESTART, UNDO, HINT, PLUS, SCISSORS, GEAR, BACK, HOME, PLAY, STAR, COIN, LOCK, TROPHY, CALENDAR, PALETTE, CHECK, CLOSE, MUSIC, SOUND, VIBRATE, EYE, DOC, SHIELD, GIFT, FLAME, MAP, NEXT, INFO, HAND, MOTION }

@Composable
fun GameIcon(icon: Icon, modifier: Modifier = Modifier, tint: Color = Color.White) {
    Canvas(modifier) { drawIcon(icon, tint) }
}

fun DrawScope.drawIcon(icon: Icon, tint: Color) {
    val w = size.width; val h = size.height
    val sw = w * 0.13f
    val stroke = Stroke(sw, cap = StrokeCap.Round)
    val p = Path()
    when (icon) {
        Icon.PAUSE -> { drawRoundRect(tint, Offset(w * 0.22f, h * 0.15f), Size(w * 0.2f, h * 0.7f), CornerRadius(w * 0.06f)); drawRoundRect(tint, Offset(w * 0.58f, h * 0.15f), Size(w * 0.2f, h * 0.7f), CornerRadius(w * 0.06f)) }
        Icon.PLAY, Icon.NEXT -> { p.moveTo(w * 0.28f, h * 0.15f); p.lineTo(w * 0.85f, h * 0.5f); p.lineTo(w * 0.28f, h * 0.85f); p.close(); drawPath(p, tint) }
        Icon.RESTART, Icon.UNDO -> {
            drawArc(tint, if (icon == Icon.UNDO) 200f else -60f, 260f, false, Offset(w * 0.15f, h * 0.15f), Size(w * 0.7f, h * 0.7f), style = stroke)
            val a = if (icon == Icon.UNDO) 200.0 else -60.0
            val cx = w * 0.5f + cos(Math.toRadians(a)).toFloat() * w * 0.35f; val cy = h * 0.5f + sin(Math.toRadians(a)).toFloat() * h * 0.35f
            p.moveTo(cx - w * 0.16f, cy - h * 0.02f); p.lineTo(cx + w * 0.06f, cy - h * 0.18f); p.lineTo(cx + w * 0.08f, cy + h * 0.1f); p.close()
            drawPath(p, tint)
        }
        Icon.HINT -> {
            drawCircle(tint, w * 0.28f, Offset(w * 0.5f, h * 0.4f))
            drawRoundRect(tint, Offset(w * 0.36f, h * 0.6f), Size(w * 0.28f, h * 0.22f), CornerRadius(w * 0.05f))
            drawLine(darken(tint, 0.6f).copy(alpha = 0.5f), Offset(w * 0.38f, h * 0.72f), Offset(w * 0.62f, h * 0.72f), w * 0.05f)
            drawCircle(Color.White.copy(alpha = 0.6f), w * 0.07f, Offset(w * 0.42f, h * 0.32f))
        }
        Icon.PLUS -> { drawLine(tint, Offset(w * 0.5f, h * 0.18f), Offset(w * 0.5f, h * 0.82f), sw * 1.4f, StrokeCap.Round); drawLine(tint, Offset(w * 0.18f, h * 0.5f), Offset(w * 0.82f, h * 0.5f), sw * 1.4f, StrokeCap.Round) }
        Icon.SCISSORS -> {
            drawCircle(tint, w * 0.13f, Offset(w * 0.28f, h * 0.72f), style = Stroke(sw * 0.8f)); drawCircle(tint, w * 0.13f, Offset(w * 0.72f, h * 0.72f), style = Stroke(sw * 0.8f))
            drawLine(tint, Offset(w * 0.36f, h * 0.62f), Offset(w * 0.72f, h * 0.12f), sw, StrokeCap.Round); drawLine(tint, Offset(w * 0.64f, h * 0.62f), Offset(w * 0.28f, h * 0.12f), sw, StrokeCap.Round)
        }
        Icon.GEAR -> {
            for (k in 0 until 8) rotate(k * 45f) { drawRoundRect(tint, Offset(w * 0.42f, h * 0.04f), Size(w * 0.16f, h * 0.24f), CornerRadius(w * 0.04f)) }
            drawCircle(tint, w * 0.32f); drawCircle(Color.Black.copy(alpha = 0.35f), w * 0.13f)
        }
        Icon.BACK -> { p.moveTo(w * 0.62f, h * 0.15f); p.lineTo(w * 0.27f, h * 0.5f); p.lineTo(w * 0.62f, h * 0.85f); drawPath(p, tint, style = Stroke(sw * 1.3f, cap = StrokeCap.Round)) }
        Icon.HOME -> {
            p.moveTo(w * 0.5f, h * 0.12f); p.lineTo(w * 0.9f, h * 0.48f); p.lineTo(w * 0.78f, h * 0.48f); p.lineTo(w * 0.78f, h * 0.86f); p.lineTo(w * 0.22f, h * 0.86f); p.lineTo(w * 0.22f, h * 0.48f); p.lineTo(w * 0.1f, h * 0.48f); p.close()
            drawPath(p, tint); drawRoundRect(Color.Black.copy(alpha = 0.3f), Offset(w * 0.42f, h * 0.6f), Size(w * 0.16f, h * 0.26f), CornerRadius(w * 0.03f))
        }
        Icon.STAR -> { starPath(p, w / 2, h * 0.53f, w * 0.48f, w * 0.2f); drawPath(p, tint) }
        Icon.COIN -> {
            drawCircle(tint, w * 0.44f); drawCircle(darken(tint, 0.25f), w * 0.32f, style = Stroke(w * 0.07f))
            starPath(p, w / 2, h * 0.52f, w * 0.18f, w * 0.08f); drawPath(p, darken(tint, 0.25f))
        }
        Icon.LOCK -> {
            drawArc(tint, 180f, 180f, false, Offset(w * 0.28f, h * 0.12f), Size(w * 0.44f, h * 0.48f), style = Stroke(sw))
            drawRoundRect(tint, Offset(w * 0.2f, h * 0.42f), Size(w * 0.6f, h * 0.46f), CornerRadius(w * 0.08f))
            drawCircle(Color.Black.copy(alpha = 0.35f), w * 0.07f, Offset(w * 0.5f, h * 0.62f))
        }
        Icon.TROPHY -> {
            p.moveTo(w * 0.22f, h * 0.12f); p.lineTo(w * 0.78f, h * 0.12f); p.cubicTo(w * 0.78f, h * 0.55f, w * 0.6f, h * 0.6f, w * 0.5f, h * 0.6f); p.cubicTo(w * 0.4f, h * 0.6f, w * 0.22f, h * 0.55f, w * 0.22f, h * 0.12f); p.close()
            drawPath(p, tint)
            drawArc(tint, 90f, 180f, false, Offset(w * 0.06f, h * 0.18f), Size(w * 0.26f, h * 0.26f), style = Stroke(sw * 0.7f))
            drawArc(tint, -90f, 180f, false, Offset(w * 0.68f, h * 0.18f), Size(w * 0.26f, h * 0.26f), style = Stroke(sw * 0.7f))
            drawRect(tint, Offset(w * 0.44f, h * 0.58f), Size(w * 0.12f, h * 0.18f)); drawRoundRect(tint, Offset(w * 0.28f, h * 0.76f), Size(w * 0.44f, h * 0.12f), CornerRadius(w * 0.04f))
        }
        Icon.CALENDAR -> {
            drawRoundRect(tint, Offset(w * 0.12f, h * 0.2f), Size(w * 0.76f, h * 0.68f), CornerRadius(w * 0.1f), style = Stroke(sw))
            drawRect(tint, Offset(w * 0.12f, h * 0.2f), Size(w * 0.76f, h * 0.16f))
            for (i in 0..2) for (j in 0..1) drawCircle(tint, w * 0.05f, Offset(w * (0.3f + i * 0.2f), h * (0.52f + j * 0.18f)))
        }
        Icon.PALETTE -> {
            drawCircle(tint, w * 0.42f)
            val cols = listOf(Color(0xFFF23A4A), Color(0xFF2F8CFF), Color(0xFFFFCF2E), Color(0xFF2ECC71))
            cols.forEachIndexed { i, c -> drawCircle(c, w * 0.08f, Offset(w * (0.32f + (i % 2) * 0.3f), h * (0.32f + (i / 2) * 0.28f))) }
            drawCircle(Color.Black.copy(alpha = 0.25f), w * 0.07f, Offset(w * 0.66f, h * 0.7f))
        }
        Icon.CHECK -> { p.moveTo(w * 0.18f, h * 0.52f); p.lineTo(w * 0.42f, h * 0.75f); p.lineTo(w * 0.84f, h * 0.25f); drawPath(p, tint, style = Stroke(sw * 1.4f, cap = StrokeCap.Round)) }
        Icon.CLOSE -> { drawLine(tint, Offset(w * 0.22f, h * 0.22f), Offset(w * 0.78f, h * 0.78f), sw * 1.3f, StrokeCap.Round); drawLine(tint, Offset(w * 0.78f, h * 0.22f), Offset(w * 0.22f, h * 0.78f), sw * 1.3f, StrokeCap.Round) }
        Icon.MUSIC -> {
            drawCircle(tint, w * 0.13f, Offset(w * 0.3f, h * 0.76f)); drawCircle(tint, w * 0.13f, Offset(w * 0.72f, h * 0.66f))
            drawLine(tint, Offset(w * 0.42f, h * 0.76f), Offset(w * 0.42f, h * 0.2f), sw); drawLine(tint, Offset(w * 0.84f, h * 0.66f), Offset(w * 0.84f, h * 0.12f), sw)
            drawLine(tint, Offset(w * 0.42f, h * 0.22f), Offset(w * 0.84f, h * 0.12f), sw * 1.3f)
        }
        Icon.SOUND -> {
            p.moveTo(w * 0.12f, h * 0.38f); p.lineTo(w * 0.3f, h * 0.38f); p.lineTo(w * 0.52f, h * 0.18f); p.lineTo(w * 0.52f, h * 0.82f); p.lineTo(w * 0.3f, h * 0.62f); p.lineTo(w * 0.12f, h * 0.62f); p.close()
            drawPath(p, tint)
            drawArc(tint, -45f, 90f, false, Offset(w * 0.4f, h * 0.3f), Size(w * 0.36f, h * 0.4f), style = Stroke(sw * 0.8f, cap = StrokeCap.Round))
            drawArc(tint, -45f, 90f, false, Offset(w * 0.36f, h * 0.16f), Size(w * 0.56f, h * 0.68f), style = Stroke(sw * 0.8f, cap = StrokeCap.Round))
        }
        Icon.VIBRATE -> {
            drawRoundRect(tint, Offset(w * 0.32f, h * 0.12f), Size(w * 0.36f, h * 0.76f), CornerRadius(w * 0.08f), style = Stroke(sw))
            drawLine(tint, Offset(w * 0.14f, h * 0.35f), Offset(w * 0.14f, h * 0.65f), sw, StrokeCap.Round); drawLine(tint, Offset(w * 0.86f, h * 0.35f), Offset(w * 0.86f, h * 0.65f), sw, StrokeCap.Round)
        }
        Icon.EYE -> {
            p.moveTo(w * 0.06f, h * 0.5f); p.quadraticTo(w * 0.5f, h * 0.05f, w * 0.94f, h * 0.5f); p.quadraticTo(w * 0.5f, h * 0.95f, w * 0.06f, h * 0.5f); p.close()
            drawPath(p, tint, style = Stroke(sw)); drawCircle(tint, w * 0.14f)
        }
        Icon.DOC -> {
            drawRoundRect(tint, Offset(w * 0.2f, h * 0.1f), Size(w * 0.6f, h * 0.8f), CornerRadius(w * 0.08f), style = Stroke(sw))
            for (i in 0..2) drawLine(tint, Offset(w * 0.33f, h * (0.35f + i * 0.17f)), Offset(w * 0.67f, h * (0.35f + i * 0.17f)), sw * 0.8f, StrokeCap.Round)
        }
        Icon.SHIELD -> {
            p.moveTo(w * 0.5f, h * 0.08f); p.lineTo(w * 0.86f, h * 0.22f); p.cubicTo(w * 0.86f, h * 0.62f, w * 0.66f, h * 0.84f, w * 0.5f, h * 0.92f)
            p.cubicTo(w * 0.34f, h * 0.84f, w * 0.14f, h * 0.62f, w * 0.14f, h * 0.22f); p.close()
            drawPath(p, tint)
            val c = Path(); c.moveTo(w * 0.32f, h * 0.5f); c.lineTo(w * 0.46f, h * 0.64f); c.lineTo(w * 0.7f, h * 0.36f)
            drawPath(c, Color.Black.copy(alpha = 0.35f), style = Stroke(sw, cap = StrokeCap.Round))
        }
        Icon.GIFT -> {
            drawRoundRect(tint, Offset(w * 0.14f, h * 0.38f), Size(w * 0.72f, h * 0.5f), CornerRadius(w * 0.06f))
            drawRoundRect(lighten(tint, 0.2f), Offset(w * 0.08f, h * 0.28f), Size(w * 0.84f, h * 0.16f), CornerRadius(w * 0.05f))
            drawRect(Color(0xFFFF6B6B), Offset(w * 0.44f, h * 0.28f), Size(w * 0.12f, h * 0.6f))
            drawCircle(Color(0xFFFF6B6B), w * 0.1f, Offset(w * 0.38f, h * 0.2f)); drawCircle(Color(0xFFFF6B6B), w * 0.1f, Offset(w * 0.62f, h * 0.2f))
        }
        Icon.FLAME -> {
            p.moveTo(w * 0.5f, h * 0.06f); p.cubicTo(w * 0.9f, h * 0.4f, w * 0.88f, h * 0.92f, w * 0.5f, h * 0.92f); p.cubicTo(w * 0.12f, h * 0.92f, w * 0.12f, h * 0.5f, w * 0.34f, h * 0.36f)
            p.cubicTo(w * 0.34f, h * 0.52f, w * 0.44f, h * 0.56f, w * 0.48f, h * 0.5f); p.cubicTo(w * 0.42f, h * 0.3f, w * 0.44f, h * 0.16f, w * 0.5f, h * 0.06f); p.close()
            drawPath(p, tint); drawCircle(Color.White.copy(alpha = 0.45f), w * 0.13f, Offset(w * 0.5f, h * 0.7f))
        }
        Icon.MAP -> {
            p.moveTo(w * 0.1f, h * 0.22f); p.lineTo(w * 0.36f, h * 0.12f); p.lineTo(w * 0.64f, h * 0.24f); p.lineTo(w * 0.9f, h * 0.14f); p.lineTo(w * 0.9f, h * 0.8f); p.lineTo(w * 0.64f, h * 0.9f); p.lineTo(w * 0.36f, h * 0.78f); p.lineTo(w * 0.1f, h * 0.88f); p.close()
            drawPath(p, tint, style = Stroke(sw * 0.8f)); drawLine(tint, Offset(w * 0.36f, h * 0.12f), Offset(w * 0.36f, h * 0.78f), sw * 0.6f); drawLine(tint, Offset(w * 0.64f, h * 0.24f), Offset(w * 0.64f, h * 0.9f), sw * 0.6f)
        }
        Icon.INFO -> { drawCircle(tint, w * 0.44f, style = Stroke(sw)); drawCircle(tint, w * 0.06f, Offset(w * 0.5f, h * 0.3f)); drawLine(tint, Offset(w * 0.5f, h * 0.45f), Offset(w * 0.5f, h * 0.74f), sw * 1.1f, StrokeCap.Round) }
        Icon.HAND -> {
            drawRoundRect(tint, Offset(w * 0.4f, h * 0.06f), Size(w * 0.18f, h * 0.55f), CornerRadius(w * 0.09f))
            drawRoundRect(tint, Offset(w * 0.24f, h * 0.42f), Size(w * 0.56f, h * 0.5f), CornerRadius(w * 0.2f))
        }
        Icon.MOTION -> { for (i in 0..2) drawLine(tint, Offset(w * 0.12f, h * (0.28f + i * 0.22f)), Offset(w * (0.88f - i * 0.18f), h * (0.28f + i * 0.22f)), sw, StrokeCap.Round) }
    }
}

fun starPath(p: Path, cx: Float, cy: Float, ro: Float, ri: Float) {
    for (k in 0 until 10) {
        val a = -PI / 2 + k * PI / 5
        val r = if (k % 2 == 0) ro else ri
        val x = cx + (cos(a) * r).toFloat(); val y = cy + (sin(a) * r).toFloat()
        if (k == 0) p.moveTo(x, y) else p.lineTo(x, y)
    }
    p.close()
}

/** Three stars (filled = earned). */
@Composable
fun StarRow(count: Int, modifier: Modifier = Modifier, size: Dp = 14.dp) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(1.dp)) {
        for (i in 0 until 3) GameIcon(Icon.STAR, Modifier.size(size), if (i < count) LColors.Gold else Color.White.copy(alpha = 0.25f))
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, style = titleStyle(20.sp, LColors.Cream).copy(textAlign = TextAlign.Start), modifier = modifier)
}

/** Clip helper to keep imports tidy. */
fun Modifier.rounded(r: Dp) = this.clip(RoundedCornerShape(r))

@Suppress("unused") private fun DrawScope.unusedTranslate() = translate(0f, 0f) {}
