package com.ngstudio.lumosort.engine

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/** A full-screen animated scene drawn by [GameView]. */
abstract class Scene {
    var w = 0f; protected set
    var h = 0f; protected set
    var dp = 1f
    /** Insets (px) the scene must keep free for the HUD. */
    var topInset = 0f
    var bottomInset = 0f
    var time = 0f; protected set
    var reducedMotion = false

    open fun resize(width: Float, height: Float) { w = width; h = height }
    open fun update(dt: Float) { time += dt }
    abstract fun draw(c: Canvas)
    open fun touch(e: MotionEvent): Boolean = false
    open fun dispose() {}
}

/** Hardware-accelerated view that runs a [Scene] at the display refresh rate. */
class GameView(ctx: Context) : View(ctx) {
    var scene: Scene? = null
        set(v) {
            field = v
            if (v != null && width > 0) v.resize(width.toFloat(), height.toFloat())
            invalidate()
        }
    private var last = 0L
    var running = true
    private var perfU = 0L; private var perfD = 0L; private var perfN = 0
    companion object { var PERF = false; /** Debug QA: animation speed multiplier. */ var SPEED = 1f }

    // no forced hardware layer: the view redraws every frame, so a layer would only add a full-screen copy per frame

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        scene?.resize(w.toFloat(), h.toFloat())
    }

    override fun onDraw(canvas: Canvas) {
        val s = scene ?: return
        val now = System.nanoTime()
        val dt = (if (last == 0L) 0.016f else ((now - last) / 1e9f).coerceIn(0f, 0.05f)) * SPEED
        last = now
        val t0 = System.nanoTime()
        android.os.Trace.beginSection("scene.update"); s.update(dt); android.os.Trace.endSection()
        val t1 = System.nanoTime()
        android.os.Trace.beginSection("scene.draw"); s.draw(canvas); android.os.Trace.endSection()
        val t2 = System.nanoTime()
        if (PERF) {
            perfU += t1 - t0; perfD += t2 - t1; perfN++
            if (perfN == 120) { android.util.Log.i("LumoPerf", "update ${perfU / perfN / 1000}us draw ${perfD / perfN / 1000}us"); perfU = 0; perfD = 0; perfN = 0 }
        }
        if (running) postInvalidateOnAnimation()
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); last = 0L; running = true; invalidate() }
    override fun onDetachedFromWindow() { running = false; super.onDetachedFromWindow() }

    fun resume() { if (!running) { running = true; last = 0L; invalidate() } }
    fun pause() { running = false }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean = scene?.touch(event) ?: false
}

object Ease {
    fun outCubic(t: Float) = 1f - (1f - t).pow(3)
    fun inOutCubic(t: Float) = if (t < 0.5f) 4f * t * t * t else 1f - (-2f * t + 2f).pow(3) / 2f
    fun inCubic(t: Float) = t * t * t
    fun outBack(t: Float, s: Float = 1.70158f): Float { val u = t - 1f; return 1f + (s + 1f) * u * u * u + s * u * u }
    fun outElastic(t: Float): Float {
        if (t <= 0f) return 0f; if (t >= 1f) return 1f
        return (2.0.pow(-10.0 * t) * sin((t * 10 - 0.75) * (2 * PI / 3)) + 1).toFloat()
    }
    fun outQuad(t: Float) = 1f - (1f - t) * (1f - t)
    fun inOutSine(t: Float) = (-(cos(PI * t) - 1) / 2).toFloat()
    fun clamp01(t: Float) = t.coerceIn(0f, 1f)
}

fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t
fun dist(x1: Float, y1: Float, x2: Float, y2: Float): Float { val dx = x2 - x1; val dy = y2 - y1; return sqrt(dx * dx + dy * dy) }

/** Color helpers. */
object Col {
    fun argb(a: Int, c: Int) = (a.coerceIn(0, 255) shl 24) or (c and 0xFFFFFF)
    fun alpha(c: Int, a: Float) = argb((a * 255).toInt(), c)
    fun mix(a: Int, b: Int, t: Float): Int {
        val tt = t.coerceIn(0f, 1f)
        val ar = Color.red(a); val ag = Color.green(a); val ab = Color.blue(a); val aa = Color.alpha(a)
        return Color.argb(
            (aa + (Color.alpha(b) - aa) * tt).toInt(), (ar + (Color.red(b) - ar) * tt).toInt(),
            (ag + (Color.green(b) - ag) * tt).toInt(), (ab + (Color.blue(b) - ab) * tt).toInt()
        )
    }
    fun light(c: Int, t: Float) = mix(c, Color.WHITE, t)
    fun dark(c: Int, t: Float) = mix(c, Color.BLACK, t)
}

/** The 14 piece colors + per-color symbol for color-blind mode. */
object Palette {
    val base = intArrayOf(
        0xFFF23A4A.toInt(), // 0 red
        0xFF2F8CFF.toInt(), // 1 blue
        0xFFFFCF2E.toInt(), // 2 yellow
        0xFF2ECC71.toInt(), // 3 green
        0xFF9B59FF.toInt(), // 4 purple
        0xFFFF8C1A.toInt(), // 5 orange
        0xFFFF6EC7.toInt(), // 6 pink
        0xFF1ED6E0.toInt(), // 7 cyan
        0xFFB5E61D.toInt(), // 8 lime
        0xFF9C6233.toInt(), // 9 brown
        0xFF3443B8.toInt(), // 10 navy
        0xFFF2F4F8.toInt(), // 11 white
        0xFF7D8799.toInt(), // 12 gray
        0xFF8E1F4F.toInt(), // 13 wine
    )
    val names = arrayOf("Red", "Blue", "Yellow", "Green", "Purple", "Orange", "Pink", "Cyan", "Lime", "Brown", "Navy", "White", "Gray", "Wine")
    fun of(i: Int) = base[i.coerceIn(0, base.size - 1)]
    fun light(i: Int) = Col.light(of(i), 0.35f)
    fun dark(i: Int) = Col.dark(of(i), 0.32f)

    private val symbolPath = Path()
    private val sp = Paint(Paint.ANTI_ALIAS_FLAG)

    /** Draws a small white/dark symbol identifying color [i] centred at (x,y) with radius r. */
    fun drawSymbol(c: Canvas, i: Int, x: Float, y: Float, r: Float, alpha: Float = 0.9f) {
        val ink = if (i == 11 || i == 2 || i == 8) 0xFF2A1458.toInt() else Color.WHITE
        sp.color = Col.alpha(ink, alpha)
        sp.style = Paint.Style.FILL
        val p = symbolPath
        p.rewind()
        when (i % 14) {
            0 -> c.drawCircle(x, y, r * 0.75f, sp)
            1 -> c.drawRect(x - r * 0.7f, y - r * 0.7f, x + r * 0.7f, y + r * 0.7f, sp)
            2 -> { p.moveTo(x, y - r); p.lineTo(x + r * 0.9f, y + r * 0.7f); p.lineTo(x - r * 0.9f, y + r * 0.7f); p.close(); c.drawPath(p, sp) }
            3 -> { p.moveTo(x, y - r); p.lineTo(x + r, y); p.lineTo(x, y + r); p.lineTo(x - r, y); p.close(); c.drawPath(p, sp) }
            4 -> { star(p, x, y, r, r * 0.45f, 5); c.drawPath(p, sp) }
            5 -> { sp.style = Paint.Style.STROKE; sp.strokeWidth = r * 0.35f; c.drawCircle(x, y, r * 0.6f, sp) }
            6 -> { heart(p, x, y, r); c.drawPath(p, sp) }
            7 -> { c.drawRect(x - r * 0.25f, y - r, x + r * 0.25f, y + r, sp); c.drawRect(x - r, y - r * 0.25f, x + r, y + r * 0.25f, sp) }
            8 -> { p.moveTo(x, y + r); p.lineTo(x + r * 0.9f, y - r * 0.7f); p.lineTo(x - r * 0.9f, y - r * 0.7f); p.close(); c.drawPath(p, sp) }
            9 -> { star(p, x, y, r, r * 0.6f, 6); c.drawPath(p, sp) }
            10 -> { sp.style = Paint.Style.STROKE; sp.strokeWidth = r * 0.3f; c.drawRect(x - r * 0.6f, y - r * 0.6f, x + r * 0.6f, y + r * 0.6f, sp) }
            11 -> { c.drawRect(x - r, y - r * 0.18f, x + r, y + r * 0.18f, sp); c.drawRect(x - r, y - r * 0.7f, x + r, y - r * 0.38f, sp); c.drawRect(x - r, y + r * 0.38f, x + r, y + r * 0.7f, sp) }
            12 -> { sp.style = Paint.Style.STROKE; sp.strokeWidth = r * 0.32f; sp.strokeCap = Paint.Cap.ROUND
                c.drawLine(x - r * 0.65f, y - r * 0.65f, x + r * 0.65f, y + r * 0.65f, sp); c.drawLine(x + r * 0.65f, y - r * 0.65f, x - r * 0.65f, y + r * 0.65f, sp) }
            else -> { hexagon(p, x, y, r * 0.85f); c.drawPath(p, sp) }
        }
        sp.style = Paint.Style.FILL
    }

    fun star(p: Path, x: Float, y: Float, ro: Float, ri: Float, n: Int) {
        for (k in 0 until n * 2) {
            val a = -PI / 2 + k * PI / n
            val r = if (k % 2 == 0) ro else ri
            val px = x + (cos(a) * r).toFloat(); val py = y + (sin(a) * r).toFloat()
            if (k == 0) p.moveTo(px, py) else p.lineTo(px, py)
        }
        p.close()
    }

    fun heart(p: Path, x: Float, y: Float, r: Float) {
        p.moveTo(x, y + r * 0.85f)
        p.cubicTo(x - r * 1.3f, y - r * 0.1f, x - r * 0.6f, y - r * 1.1f, x, y - r * 0.4f)
        p.cubicTo(x + r * 0.6f, y - r * 1.1f, x + r * 1.3f, y - r * 0.1f, x, y + r * 0.85f)
        p.close()
    }

    fun hexagon(p: Path, x: Float, y: Float, r: Float) {
        for (k in 0 until 6) {
            val a = PI / 6 + k * PI / 3
            val px = x + (cos(a) * r).toFloat(); val py = y + (sin(a) * r).toFloat()
            if (k == 0) p.moveTo(px, py) else p.lineTo(px, py)
        }
        p.close()
    }
}

/** Pooled 2D particle system (no allocations per frame). */
class Particles(private val capacity: Int = 600) {
    companion object {
        const val CIRCLE = 0; const val STAR = 1; const val CONFETTI = 2; const val BUBBLE = 3
        const val SPARK = 4; const val FEATHER = 5; const val RING = 6; const val GLOW = 7
    }
    private val x = FloatArray(capacity); private val y = FloatArray(capacity)
    private val vx = FloatArray(capacity); private val vy = FloatArray(capacity)
    private val life = FloatArray(capacity); private val maxLife = FloatArray(capacity)
    private val size = FloatArray(capacity); private val rot = FloatArray(capacity); private val vr = FloatArray(capacity)
    private val color = IntArray(capacity); private val type = IntArray(capacity)
    private val grav = FloatArray(capacity); private val drag = FloatArray(capacity)
    private var count = 0
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val rect = RectF()

    val active get() = count

    fun emit(px: Float, py: Float, pvx: Float, pvy: Float, lifeS: Float, sz: Float, col: Int, t: Int, gravity: Float = 0f, dragK: Float = 0f) {
        if (count >= capacity) return
        val i = count++
        x[i] = px; y[i] = py; vx[i] = pvx; vy[i] = pvy; life[i] = lifeS; maxLife[i] = lifeS
        size[i] = sz; color[i] = col; type[i] = t; grav[i] = gravity; drag[i] = dragK
        rot[i] = Random.nextFloat() * 360f; vr[i] = (Random.nextFloat() - 0.5f) * 540f
    }

    /** Radial burst. */
    fun burst(px: Float, py: Float, n: Int, speed: Float, sz: Float, colors: IntArray, t: Int, lifeS: Float = 0.8f, gravity: Float = 0f) {
        repeat(n) {
            val a = Random.nextFloat() * 2f * PI.toFloat()
            val s = speed * (0.35f + Random.nextFloat() * 0.65f)
            emit(px, py, cos(a) * s, sin(a) * s, lifeS * (0.6f + Random.nextFloat() * 0.6f), sz * (0.6f + Random.nextFloat() * 0.7f),
                colors[Random.nextInt(colors.size)], t, gravity, 1.6f)
        }
    }

    fun update(dt: Float) {
        var i = 0
        while (i < count) {
            life[i] -= dt
            if (life[i] <= 0f) {
                val last = --count
                if (i != last) {
                    x[i] = x[last]; y[i] = y[last]; vx[i] = vx[last]; vy[i] = vy[last]; life[i] = life[last]; maxLife[i] = maxLife[last]
                    size[i] = size[last]; rot[i] = rot[last]; vr[i] = vr[last]; color[i] = color[last]; type[i] = type[last]
                    grav[i] = grav[last]; drag[i] = drag[last]
                }
                continue
            }
            val d = 1f - min(0.9f, drag[i] * dt)
            vx[i] *= d; vy[i] = vy[i] * d + grav[i] * dt
            x[i] += vx[i] * dt; y[i] += vy[i] * dt
            rot[i] += vr[i] * dt
            i++
        }
    }

    fun draw(c: Canvas) {
        for (i in 0 until count) {
            val t = life[i] / maxLife[i]
            val a = when (type[i]) { BUBBLE -> min(1f, t * 3f) * 0.8f; GLOW -> t * 0.6f; else -> min(1f, t * 2.5f) }
            paint.color = Col.alpha(color[i], a)
            paint.style = Paint.Style.FILL
            when (type[i]) {
                CIRCLE -> c.drawCircle(x[i], y[i], size[i] * (0.4f + 0.6f * t), paint)
                GLOW -> c.drawCircle(x[i], y[i], size[i] * (1.4f - 0.4f * t), paint)
                STAR -> {
                    c.save(); c.translate(x[i], y[i]); c.rotate(rot[i])
                    path.rewind(); Palette.star(path, 0f, 0f, size[i], size[i] * 0.42f, 4); c.drawPath(path, paint)
                    c.restore()
                }
                CONFETTI -> {
                    c.save(); c.translate(x[i], y[i]); c.rotate(rot[i])
                    val sx = size[i] * (0.4f + 0.6f * kotlin.math.abs(sin(rot[i] * 0.05f)))
                    rect.set(-sx, -size[i] * 0.45f, sx, size[i] * 0.45f); c.drawRoundRect(rect, size[i] * 0.15f, size[i] * 0.15f, paint)
                    c.restore()
                }
                BUBBLE -> {
                    paint.style = Paint.Style.STROKE; paint.strokeWidth = max(1f, size[i] * 0.18f)
                    c.drawCircle(x[i], y[i], size[i], paint)
                    paint.style = Paint.Style.FILL; paint.color = Col.alpha(Color.WHITE, a * 0.7f)
                    c.drawCircle(x[i] - size[i] * 0.35f, y[i] - size[i] * 0.35f, size[i] * 0.25f, paint)
                }
                SPARK -> {
                    paint.strokeWidth = size[i] * 0.4f; paint.strokeCap = Paint.Cap.ROUND
                    c.drawLine(x[i], y[i], x[i] - vx[i] * 0.03f, y[i] - vy[i] * 0.03f, paint)
                }
                FEATHER -> {
                    c.save(); c.translate(x[i], y[i]); c.rotate(rot[i] * 0.3f)
                    rect.set(-size[i] * 0.35f, -size[i], size[i] * 0.35f, size[i]); c.drawOval(rect, paint)
                    c.restore()
                }
                RING -> {
                    paint.style = Paint.Style.STROKE; paint.strokeWidth = max(1.5f, size[i] * 0.12f * t)
                    c.drawCircle(x[i], y[i], size[i] * (1.6f - t), paint)
                }
            }
        }
    }

    fun clear() { count = 0 }
}

/** Reusable paints. */
fun fillPaint(color: Int = Color.WHITE) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; style = Paint.Style.FILL }
fun strokePaint(color: Int = Color.WHITE, width: Float = 2f) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    this.color = color; style = Paint.Style.STROKE; strokeWidth = width; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
}
