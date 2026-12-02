package com.ngstudio.lumosort.ui

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathDashPathEffect
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import com.ngstudio.lumosort.engine.BirdPainter
import com.ngstudio.lumosort.engine.Col
import com.ngstudio.lumosort.engine.Ease
import com.ngstudio.lumosort.engine.FlaskGeom
import com.ngstudio.lumosort.engine.NutPainter
import com.ngstudio.lumosort.engine.Palette
import com.ngstudio.lumosort.engine.lerp
import com.ngstudio.lumosort.engine.strokePaint
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Looping animated "mini game" vignettes used on the Home world cards and in onboarding.
 * Every function is a pure function of time, so each card can be drawn at any size.
 */
object MiniScenes {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val s = strokePaint(Color.WHITE, 2f)
    private val path = Path()
    private val holeClip = Path()
    private val rect = RectF()

    private fun seg(t: Float, a: Float, b: Float) = ((t - a) / (b - a)).coerceIn(0f, 1f)
    private fun io(x: Float) = Ease.inOutCubic(x.coerceIn(0f, 1f))

    private fun vgrad(c: Canvas, w: Float, h: Float, top: Int, bottom: Int) {
        p.color = Color.WHITE; p.shader = LinearGradient(0f, 0f, 0f, h, top, bottom, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, p); p.shader = null
    }

    private fun glow(c: Canvas, x: Float, y: Float, r: Float, color: Int, a: Float) {
        if (r <= 0f || a <= 0f) return
        p.color = Color.WHITE; p.shader = RadialGradient(x, y, r, Col.alpha(color, a), Col.alpha(color, 0f), Shader.TileMode.CLAMP)
        c.drawCircle(x, y, r, p); p.shader = null
    }

    /** Burst of 4-point sparkles expanding from (x, y) with progress [k] 0..1. */
    private fun sparkles(c: Canvas, x: Float, y: Float, radius: Float, k: Float, n: Int, color: Int, size: Float) {
        if (k <= 0f || k >= 1f) return
        val e = Ease.outCubic(k)
        p.color = Col.alpha(color, 1f - k)
        for (i in 0 until n) {
            val a = i * 2f * PI.toFloat() / n + 0.4f
            val px = x + cos(a) * radius * e; val py = y + sin(a) * radius * e
            path.rewind(); Palette.star(path, px, py, size * (1f - k * 0.6f), size * 0.4f, 4); c.drawPath(path, p)
        }
    }

    private fun fadeLoop(c: Canvas, w: Float, h: Float, t: Float, cycle: Float, color: Int) {
        val a = when { t < 0.25f -> 1f - t / 0.25f; t > cycle - 0.3f -> (t - (cycle - 0.3f)) / 0.3f; else -> 0f }
        if (a > 0f) { p.color = Col.alpha(color, a); c.drawRect(0f, 0f, w, h, p) }
    }

    // =====================================================================  Aqua Lab
    private var geomW = -1f; private var geomH = -1f; private var geom: FlaskGeom? = null
    private val cum = FloatArray(8); private val ys = FloatArray(8)

    private fun flaskGeom(tw: Float, th: Float): FlaskGeom {
        if (geom == null || tw != geomW || th != geomH) { geom = FlaskGeom(0, tw, th); geomW = tw; geomH = th }
        return geom!!
    }

    /** Draws a flask; returns the world-space y of the liquid surface. */
    private fun flask(c: Canvas, g: FlaskGeom, ox: Float, oy: Float, ang: Float, cols: IntArray, units: FloatArray, n: Int, cap: Int, cork: Float, glowA: Float, dp: Float): Float {
        val tw = g.tw
        if (ang == 0f) { p.color = Col.alpha(Color.BLACK, 0.22f); rect.set(ox - tw * 0.55f, oy + g.th - 2 * dp, ox + tw * 0.55f, oy + g.th + 5 * dp); c.drawOval(rect, p) }
        c.save(); c.translate(ox, oy); c.rotate(ang)
        if (glowA > 0f) { s.color = Col.alpha(0xFFFFE066.toInt(), 0.5f * glowA); s.strokeWidth = 7 * dp; c.drawPath(g.outline, s) }
        p.color = Col.alpha(Color.WHITE, 0.10f); c.drawPath(g.interior, p)
        var surface = oy + g.th
        var count = 0
        for (k in 0 until n) if (units[k] > 0.001f) count = k + 1
        if (count > 0) {
            val ua = g.unitAreaOf(cap)
            var acc = 0f
            for (k in 0 until count) { acc += units[k] * ua; cum[k] = acc }
            g.levels(ang, cum, count, ys)
            c.save(); c.clipPath(g.interior); c.rotate(-ang)
            var lower = g.th * 2f
            for (k in 0 until count) {
                p.color = cols[k]
                c.drawRect(g.minX - 4, ys[k], g.maxX + 4, lower, p)
                s.color = Col.alpha(Col.light(cols[k], 0.55f), 0.7f); s.strokeWidth = 1.4f * dp
                c.drawLine(g.minX, ys[k] + dp, g.maxX, ys[k] + dp, s)
                lower = ys[k]
            }
            c.restore()
            surface = oy + ys[count - 1]
        }
        p.color = Color.WHITE; p.shader = LinearGradient(-tw / 2, 0f, tw / 2, 0f, intArrayOf(Col.alpha(Color.BLACK, 0.28f), 0, Col.alpha(Color.WHITE, 0.12f), 0, Col.alpha(Color.BLACK, 0.3f)), floatArrayOf(0f, 0.2f, 0.42f, 0.7f, 1f), Shader.TileMode.CLAMP)
        c.drawPath(g.interior, p); p.shader = null
        s.color = Col.alpha(Color.WHITE, 0.8f); s.strokeWidth = 2 * dp; c.drawPath(g.outline, s)
        s.color = Col.alpha(Color.WHITE, 0.45f); s.strokeWidth = tw * 0.08f; c.drawLine(-tw * 0.25f, g.th * 0.14f, -tw * 0.25f, g.th * 0.7f, s)
        rect.set(-tw * 0.58f, -tw * 0.06f, tw * 0.58f, tw * 0.1f); p.color = Col.alpha(Color.WHITE, 0.55f); c.drawRoundRect(rect, tw * 0.08f, tw * 0.08f, p)
        if (cork > 0f) {
            val drop = (1f - Ease.outBack(cork)) * -tw * 1.4f
            rect.set(-tw * 0.4f, -tw * 0.26f + drop, tw * 0.4f, tw * 0.16f + drop)
            p.color = Color.WHITE; p.shader = LinearGradient(rect.left, 0f, rect.right, 0f, intArrayOf(0xFFB07A45.toInt(), 0xFFD9A066.toInt(), 0xFF8A5A2E.toInt()), null, Shader.TileMode.CLAMP)
            c.drawRoundRect(rect, tw * 0.1f, tw * 0.1f, p); p.shader = null
        }
        c.restore()
        return surface
    }

    private val wCols = IntArray(4); private val wUnits = FloatArray(4)

    fun water(c: Canvas, w: Float, h: Float, time: Float, dp: Float) {
        val cycle = 5.2f
        val t = time % cycle
        vgrad(c, w, h, 0xFF0F6A7E.toInt(), 0xFF082B45.toInt())
        // light rays
        for (i in 0 until 3) {
            val x0 = w * (0.2f + i * 0.3f) + sin(time * 0.4f + i) * w * 0.03f
            path.rewind(); path.moveTo(x0 - w * 0.04f, 0f); path.lineTo(x0 + w * 0.04f, 0f); path.lineTo(x0 + w * 0.2f, h); path.lineTo(x0 - w * 0.02f, h); path.close()
            p.color = Color.WHITE; p.shader = LinearGradient(0f, 0f, 0f, h, Col.alpha(0xFFB8FFF6.toInt(), 0.14f), 0, Shader.TileMode.CLAMP); c.drawPath(path, p); p.shader = null
        }
        // background bubbles
        for (i in 0 until 9) {
            val k = (time * 0.14f + i * 0.137f) % 1f
            s.color = Col.alpha(Color.WHITE, 0.35f * (1f - k)); s.strokeWidth = 1f * dp
            c.drawCircle(w * ((i * 0.113f + 0.05f) % 1f) + sin(time * 2f + i) * 3 * dp, h * (1.05f - k * 1.1f), (1.5f + (i % 3)) * dp, s)
        }
        val tw = w * 0.15f; val th = h * 0.66f
        val g = flaskGeom(tw, th)
        val baseY = h * 0.9f; val top = baseY - th
        // glass shelf
        p.color = Col.alpha(Color.WHITE, 0.28f); rect.set(w * 0.06f, baseY + dp, w * 0.94f, baseY + 6 * dp); c.drawRoundRect(rect, 3 * dp, 3 * dp, p)
        val xs = floatArrayOf(w * 0.2f, w * 0.5f, w * 0.8f)
        val red = Palette.of(0); val purple = Palette.of(4); val yellow = Palette.of(2); val cyan = Palette.of(7)
        // timeline
        val lift = io(seg(t, 0.4f, 0.65f))
        val travel = io(seg(t, 0.65f, 1.15f))
        val tilt = io(seg(t, 1.15f, 1.45f))
        val pour = seg(t, 1.45f, 2.35f)
        val untilt = io(seg(t, 2.35f, 2.65f))
        val back = io(seg(t, 2.65f, 3.15f))
        val corkT = seg(t, 2.35f, 2.75f)
        // middle flask (static)
        wCols[0] = cyan; wCols[1] = cyan; wCols[2] = purple; wCols[3] = cyan
        wUnits[0] = 1f; wUnits[1] = 1f; wUnits[2] = 1f; wUnits[3] = 1f
        flask(c, g, xs[1], top, 0f, wCols, wUnits, 4, 4, 0f, 0f, dp)
        // target flask (right): 2 red -> 4 red
        wCols[0] = red; wUnits[0] = 2f + 2f * pour
        val surface = flask(c, g, xs[2], top, 0f, wCols, wUnits, 1, 4, if (t >= 2.35f) corkT.coerceAtLeast(0.001f) else 0f, if (t in 2.35f..3.6f) 1f - seg(t, 2.6f, 3.6f) else 0f, dp)
        // source flask (left): yellow, purple, red red -> pours 2 red
        wCols[0] = yellow; wCols[1] = purple; wCols[2] = red
        wUnits[0] = 1f; wUnits[1] = 1f; wUnits[2] = 2f * (1f - pour)
        val plx = tw / 2f - tw * 0.04f
        val pivX = xs[2] - tw * 0.1f; val pivY = top - tw * 1.05f
        val ang = 52f * tilt + 22f * pour - (52f + 22f) * untilt
        val r = Math.toRadians(ang.toDouble())
        val restX = xs[0]; val restY = top - lift * tw * 0.5f
        val pourX = pivX - plx * cos(r).toFloat(); val pourY = pivY - plx * sin(r).toFloat()
        val ox: Float; val oy: Float
        if (t < 1.15f) { ox = lerp(restX, pivX - plx, travel); oy = lerp(restY, pivY, travel) - sin(travel * PI.toFloat()) * tw * 0.4f }
        else if (t < 2.65f) { ox = pourX; oy = pourY }
        else { ox = lerp(pivX - plx, restX, back); oy = lerp(pivY, top, back) }
        flask(c, g, ox, oy, if (t in 1.15f..2.65f) ang else 0f, wCols, wUnits, 3, 4, 0f, if (t < 0.65f) lift else 0f, dp)
        if (pour > 0f && pour < 1f) {
            s.color = red; s.strokeWidth = tw * 0.14f * (0.6f + 0.4f * sin(pour * PI.toFloat()))
            path.rewind(); path.moveTo(pivX, pivY + 2 * dp); path.quadTo(pivX + tw * 0.03f, (pivY + surface) / 2, xs[2] - tw * 0.03f, surface)
            c.drawPath(path, s)
            s.color = Col.alpha(Color.WHITE, 0.45f); s.strokeWidth *= 0.3f; c.drawPath(path, s)
            for (i in 0 until 4) {
                val k = (time * 3f + i * 0.25f) % 1f
                p.color = Col.alpha(Palette.light(0), 1f - k)
                c.drawCircle(xs[2] + (i - 1.5f) * 3 * dp, surface - k * 10 * dp, 1.6f * dp, p)
            }
        }
        sparkles(c, xs[2], top + th * 0.3f, tw * 1.3f, seg(t, 2.4f, 3.3f), 8, 0xFFFFE066.toInt(), 5 * dp)
        fadeLoop(c, w, h, t, cycle, 0xFF0B3A5C.toInt())
    }

    // =====================================================================  Nest Grove
    fun birds(c: Canvas, w: Float, h: Float, time: Float, dp: Float) {
        val cycle = 6f
        val t = time % cycle
        vgrad(c, w, h, 0xFF7CC8F5.toInt(), 0xFFFFE0C2.toInt())
        glow(c, w * 0.8f, h * 0.22f, w * 0.45f, 0xFFFFF1C2.toInt(), 0.7f)
        p.color = 0xFFFFF4C8.toInt(); c.drawCircle(w * 0.8f, h * 0.22f, w * 0.08f, p)
        // drifting cloud
        val cx = ((time * 0.04f) % 1.4f - 0.2f) * w
        p.color = Col.alpha(Color.WHITE, 0.85f)
        c.drawCircle(cx, h * 0.18f, w * 0.06f, p); c.drawCircle(cx + w * 0.06f, h * 0.2f, w * 0.05f, p); c.drawCircle(cx - w * 0.06f, h * 0.21f, w * 0.045f, p)
        // hills
        p.color = 0xFF8ED08A.toInt(); path.rewind(); path.moveTo(0f, h); path.lineTo(0f, h * 0.82f); path.quadTo(w * 0.3f, h * 0.7f, w * 0.6f, h * 0.84f); path.quadTo(w * 0.85f, h * 0.76f, w, h * 0.8f); path.lineTo(w, h); path.close(); c.drawPath(path, p)
        p.color = 0xFF5FB65F.toInt(); path.rewind(); path.moveTo(0f, h); path.lineTo(0f, h * 0.92f); path.quadTo(w * 0.5f, h * 0.84f, w, h * 0.93f); path.lineTo(w, h); path.close(); c.drawPath(path, p)
        val bs = h * 0.27f
        val ly = h * 0.68f   // left branch
        val ry = h * 0.42f   // right branch
        branch(c, 0f, ly, w * 0.78f, dp, 1f)
        branch(c, w, ry, w * 0.66f, dp, -1f)
        val blue = 1
        val slots = FloatArray(4) { w * 0.12f + it * bs * 0.82f }
        val loneX = w * 0.84f
        // timeline
        val hopSel = seg(t, 0.4f, 0.7f)
        val fly = seg(t, 0.7f, 1.35f)
        val cheer = seg(t, 1.35f, 1.8f)
        val away = seg(t, 1.8f, 3.1f)
        val comeBack = seg(t, 4.2f, 5.4f)
        val flap = 0.5f + 0.5f * sin(time * 40f)
        if (t < 1.8f) {
            for (k in 0 until 3) {
                val hop = if (cheer > 0f) abs(sin((cheer * 3f - k * 0.2f) * PI.toFloat())) * bs * 0.2f else 0f
                BirdPainter.draw(c, slots[k], ly - hop, bs, blue, true, if (hop > 0) 0.3f else 0f, eyes(time, k))
            }
            if (t < 0.7f) {
                val hop = abs(sin(hopSel * PI.toFloat() * 2f)) * bs * 0.15f
                BirdPainter.draw(c, loneX, ry - hop, bs, blue, false, if (hopSel > 0) 0.3f else 0f, eyes(time, 3))
            } else if (t < 1.35f) {
                val e = io(fly)
                val x = lerp(loneX, slots[3], e); val y = lerp(ry, ly, e) - sin(fly * PI.toFloat()) * h * 0.18f
                BirdPainter.draw(c, x, y, bs, blue, false, flap, 1f)
            } else {
                val hop = abs(sin((cheer * 3f - 0.6f) * PI.toFloat())) * bs * 0.2f
                BirdPainter.draw(c, slots[3], ly - hop, bs, blue, true, 0.3f, 1f)
            }
        } else if (t < 3.1f) {
            for (k in 0 until 4) {
                val q = ((away - k * 0.06f) / 0.8f).coerceIn(0f, 1f)
                val e = Ease.inCubic(q) * 0.5f + q * 0.5f
                val x = lerp(slots[k], slots[k] + w * 0.6f, e); val y = lerp(ly, -bs * 1.5f, e)
                BirdPainter.draw(c, x, y, bs * (1f - q * 0.2f), blue, true, if (q > 0f) flap else 0.3f, 1f)
                // feathers
                if (q in 0.01f..0.6f) {
                    p.color = Col.alpha(Palette.light(blue), 1f - q / 0.6f)
                    rect.set(slots[k] - 2 * dp, ly - bs * 0.4f + q * 30 * dp, slots[k] + 2 * dp, ly - bs * 0.4f + q * 30 * dp + 7 * dp)
                    c.save(); c.rotate(q * 300f + k * 40f, rect.centerX(), rect.centerY()); c.drawOval(rect, p); c.restore()
                }
            }
            sparkles(c, (slots[0] + slots[3]) / 2, ly - bs * 0.5f, w * 0.3f, seg(t, 1.8f, 2.6f), 10, 0xFFFFE066.toInt(), 5 * dp)
        } else if (t >= 4.2f) {
            // flock returns: three to the left branch, one to the right
            for (k in 0 until 4) {
                val q = ((comeBack - k * 0.08f) / 0.75f).coerceIn(0f, 1f)
                val tx = if (k < 3) slots[k] else loneX
                val ty = if (k < 3) ly else ry
                val e = Ease.outCubic(q)
                val x = lerp(-bs * 1.5f - k * bs * 0.4f, tx, e); val y = lerp(-bs, ty, e) - sin(q * PI.toFloat()) * h * 0.1f
                BirdPainter.draw(c, x, y, bs, blue, if (k < 3) true else q < 0.9f, if (q < 0.95f) flap else 0f, 1f)
            }
        }
    }

    private fun eyes(time: Float, k: Int) = if (((time + k * 0.9f) % 3.3f) < 0.12f) 0f else 1f

    private fun branch(c: Canvas, x0: Float, y: Float, x1: Float, dp: Float, dir: Float) {
        path.rewind()
        path.moveTo(x0, y - 5 * dp); path.quadTo((x0 + x1) / 2, y - 3 * dp, x1, y - 1.5f * dp); path.lineTo(x1 + dir * 3 * dp, y); path.lineTo(x1, y + 1.5f * dp)
        path.quadTo((x0 + x1) / 2, y + 4 * dp, x0, y + 5 * dp); path.close()
        p.color = Color.WHITE; p.shader = LinearGradient(0f, y - 5 * dp, 0f, y + 5 * dp, 0xFFA87B4F.toInt(), 0xFF5A3A20.toInt(), Shader.TileMode.CLAMP)
        c.drawPath(path, p); p.shader = null
        p.color = 0xFF4CAF50.toInt()
        val lx = x1 - dir * 8 * dp
        rect.set(lx - 3 * dp, y - 14 * dp, lx + 3 * dp, y - 2 * dp); c.save(); c.rotate(dir * 30f, lx, y - 8 * dp); c.drawOval(rect, p); c.restore()
    }

    // =====================================================================  Bolt Forge
    private fun bolt(c: Canvas, x: Float, base: Float, nw: Float, rodTop: Float, dp: Float) {
        val dr = nw * 0.58f; val dh = nw * 0.11f; val sq = 0.34f
        p.color = Col.alpha(Color.BLACK, 0.35f); rect.set(x - dr * 1.2f, base - dr * sq * 0.5f, x + dr * 1.2f, base + dr * sq * 1.2f); c.drawOval(rect, p)
        path.rewind(); path.addRect(x - dr, base - dh, x + dr, base, Path.Direction.CW)
        rect.set(x - dr, base - dr * sq, x + dr, base + dr * sq); path.addOval(rect, Path.Direction.CW)
        p.color = Color.WHITE; p.shader = LinearGradient(x - dr, 0f, x + dr, 0f, intArrayOf(0xFF6E7886.toInt(), 0xFFE9EEF3.toInt(), 0xFF5E6874.toInt()), null, Shader.TileMode.CLAMP)
        c.drawPath(path, p)
        rect.set(x - dr, base - dh - dr * sq, x + dr, base - dh + dr * sq)
        p.color = Color.WHITE; p.shader = RadialGradient(x - dr * 0.3f, base - dh, dr * 1.2f, Color.WHITE, 0xFFAEB8C4.toInt(), Shader.TileMode.CLAMP)
        c.drawOval(rect, p); p.shader = null
        val rw = nw * 0.13f
        p.color = Color.WHITE; p.shader = LinearGradient(x - rw, 0f, x + rw, 0f, intArrayOf(0xFF5E6874.toInt(), 0xFFF7F9FB.toInt(), 0xFF4E5864.toInt()), null, Shader.TileMode.CLAMP)
        c.drawRect(x - rw, rodTop, x + rw, base - dh, p); p.shader = null
        var ty = rodTop + nw * 0.07f
        s.strokeWidth = 1.2f * dp
        while (ty < base - dh) {
            s.color = Col.alpha(0xFF2E3640.toInt(), 0.45f); c.drawLine(x - rw, ty + nw * 0.026f, x + rw, ty - nw * 0.024f, s)
            ty += nw * 0.075f
        }
        rect.set(x - rw * 1.05f, rodTop - rw * 0.55f, x + rw * 1.05f, rodTop + rw * 0.45f)
        p.color = Color.WHITE; p.shader = RadialGradient(x - rw * 0.4f, rodTop - rw * 0.2f, rw * 1.4f, Color.WHITE, 0xFF7C8796.toInt(), Shader.TileMode.CLAMP)
        c.drawOval(rect, p); p.shader = null
    }

    /** Redraws the rod above a nut's top face and inside its hole, so the nut reads as threaded onto it (see NutScene). */
    private fun rodThroughHole(c: Canvas, x: Float, base: Float, nw: Float, rodTop: Float, holeY: Float, dp: Float) {
        if (holeY <= rodTop) return
        holeClip.rewind()
        holeClip.addRect(x - nw * 0.4f, rodTop - nw * 0.6f, x + nw * 0.4f, holeY, Path.Direction.CW)
        rect.set(x - nw * 0.19f, holeY - nw * 0.09f, x + nw * 0.19f, holeY + nw * 0.09f); holeClip.addOval(rect, Path.Direction.CW)
        c.save(); c.clipPath(holeClip)
        bolt(c, x, base, nw, rodTop, dp)
        c.restore()
    }

    fun nuts(c: Canvas, w: Float, h: Float, time: Float, dp: Float) {
        val cycle = 5.6f
        val t = time % cycle
        vgrad(c, w, h, 0xFF1C5563.toInt(), 0xFF0B232B.toInt())
        // honeycomb
        s.color = Col.alpha(Color.WHITE, 0.06f); s.strokeWidth = 1 * dp
        val hr = w * 0.09f
        var row = 0; var hy = 0f
        while (hy < h + hr) {
            var hx = if (row % 2 == 0) 0f else hr * 0.866f
            while (hx < w + hr) {
                path.rewind()
                for (k in 0 until 6) { val a = PI / 6 + k * PI / 3; val px = hx + (cos(a) * hr).toFloat(); val py = hy + (sin(a) * hr).toFloat(); if (k == 0) path.moveTo(px, py) else path.lineTo(px, py) }
                path.close(); c.drawPath(path, s); hx += hr * 1.732f
            }
            hy += hr * 1.5f; row++
        }
        glow(c, w * 0.5f, h * 0.45f, w * 0.7f, 0xFFFFE6A6.toInt(), 0.22f)
        val nw = w * 0.27f
        val sp = nw * 0.32f
        val base = h * 0.9f
        val xa = w * 0.3f; val xb = w * 0.7f
        fun nutY(k: Int) = base - nw * 0.62f - k * sp
        val rodTop = nutY(3) - nw * 0.42f
        bolt(c, xa, base, nw, rodTop, dp); bolt(c, xb, base, nw, rodTop, dp)
        val yellow = 2; val blue = 1; val green = 3
        // forward 0.3..1.9, cap 1.9..2.4, hold, reverse 3.8..5.2
        val fwd = t < 3.8f
        val k = if (fwd) seg(t, 0.3f, 1.9f) else 1f - seg(t, 3.8f, 5.0f)
        // A: yellow, blue (+ moving green). B: 3 green (+ moving green)
        for ((i, col) in intArrayOf(yellow, blue).withIndex()) NutPainter.draw(c, xa, nutY(i), nw, col, 0f, 0, false, false)
        for (i in 0 until 3) NutPainter.draw(c, xb, nutY(i), nw, green, 0f, 0, false, false)
        rodThroughHole(c, xa, base, nw, rodTop, nutY(1), dp)
        rodThroughHole(c, xb, base, nw, rodTop, nutY(2), dp)
        // moving nut: lift -> arc -> screw down
        val hover = rodTop - nw * 0.5f
        val (mx, my) = when {
            k < 0.25f -> { val e = io(k / 0.25f); xa to lerp(nutY(2), hover, e) }
            k < 0.7f -> { val q = (k - 0.25f) / 0.45f; val e = io(q); lerp(xa, xb, e) to hover - sin(q * PI.toFloat()) * nw * 0.45f }
            else -> { val e = Ease.inCubic((k - 0.7f) / 0.3f); xb to lerp(hover, nutY(3), e) }
        }
        val spin = if (k in 0.01f..0.99f) time * 600f else 0f
        NutPainter.draw(c, mx, my, nw, green, spin, 0, false, false, onRod = k < 0.12f || k > 0.85f)
        // while the moving nut is on a rod (before lift-off / after it is lowered over the tip) the rod shows through it too
        if (my > rodTop) rodThroughHole(c, mx, base, nw, rodTop, my, dp)
        // golden cap
        val capK = if (fwd) seg(t, 1.95f, 2.4f) else 1f - seg(t, 3.5f, 3.8f)
        if (capK > 0f) {
            val cy = lerp(rodTop - nw * 1.2f, rodTop + nw * 0.02f, Ease.outBack(capK))
            NutPainter.draw(c, xb, cy, nw * 0.6f, 0, (1f - capK) * 540f, 1, false, false, golden = true)
        }
        if (fwd) {
            glow(c, xb, nutY(1), nw * 1.4f, 0xFFFFE066.toInt(), 0.45f * (1f - seg(t, 2.2f, 3.4f)) * seg(t, 1.9f, 2.0f))
            sparkles(c, xb, rodTop, nw * 1.1f, seg(t, 2.3f, 3.1f), 8, 0xFFFFE066.toInt(), 5 * dp)
            // clink sparks
            val sk = seg(t, 1.85f, 2.15f)
            if (sk > 0f && sk < 1f) for (i in 0 until 6) {
                val a = PI.toFloat() * (1.1f + i * 0.16f)
                s.color = Col.alpha(0xFFFFE066.toInt(), 1f - sk); s.strokeWidth = 1.6f * dp
                val r0 = nw * 0.5f + sk * nw * 0.4f
                c.drawLine(xb + cos(a) * r0, nutY(3) + nw * 0.3f + sin(a) * r0 * 0.4f, xb + cos(a) * (r0 + 5 * dp), nutY(3) + nw * 0.3f + sin(a) * (r0 + 5 * dp) * 0.4f, s)
            }
        }
    }

    // =====================================================================  Knot Harbor
    private var ropeW = -1f
    private var strand: PathDashPathEffect? = null
    private var strandLight: PathDashPathEffect? = null

    private fun ropeEffects(q: Float) {
        if (q == ropeW) return
        ropeW = q
        strand = PathDashPathEffect(Path().apply {
            moveTo(-0.36f * q, -0.5f * q); quadTo(0.02f * q, -0.12f * q, 0.16f * q, 0.5f * q); lineTo(0.36f * q, 0.5f * q); quadTo(0.06f * q, 0.02f * q, -0.14f * q, -0.5f * q); close()
        }, q * 0.62f, 0f, PathDashPathEffect.Style.ROTATE)
        strandLight = PathDashPathEffect(Path().apply {
            moveTo(-0.3f * q, -0.42f * q); quadTo(-0.02f * q, -0.12f * q, 0.06f * q, 0.1f * q); lineTo(0.14f * q, 0.1f * q); quadTo(0.04f * q, -0.14f * q, -0.18f * q, -0.42f * q); close()
        }, q * 0.62f, q * 0.31f, PathDashPathEffect.Style.ROTATE)
    }

    private fun rope(c: Canvas, x0: Float, y0: Float, x1: Float, y1: Float, col: Int, q: Float, glowA: Float) {
        val len = kotlin.math.hypot(x1 - x0, y1 - y0)
        path.rewind(); path.moveTo(x0, y0); path.quadTo((x0 + x1) / 2, (y0 + y1) / 2 + len * 0.07f, x1, y1)
        s.pathEffect = null
        if (glowA > 0f) { s.color = Col.alpha(Col.light(col, 0.5f), 0.45f * glowA); s.strokeWidth = q * 2.4f; c.drawPath(path, s) }
        c.save(); c.translate(q * 0.25f, q * 0.5f); s.color = Col.alpha(Color.BLACK, 0.25f); s.strokeWidth = q * 1.1f; c.drawPath(path, s); c.restore()
        s.color = Col.dark(col, 0.5f); s.strokeWidth = q * 1.18f; c.drawPath(path, s)
        s.color = col; s.strokeWidth = q; c.drawPath(path, s)
        s.pathEffect = strand; s.color = Col.alpha(Col.dark(col, 0.38f), 0.62f); c.drawPath(path, s)
        s.pathEffect = strandLight; s.color = Col.alpha(Col.light(col, 0.45f), 0.55f); c.drawPath(path, s)
        s.pathEffect = null
    }

    private fun pin(c: Canvas, x: Float, y: Float, col: Int, r: Float, lifted: Boolean) {
        val rad = if (lifted) r * 1.2f else r
        p.color = Col.alpha(Color.BLACK, if (lifted) 0.35f else 0.3f); c.drawCircle(x + rad * 0.15f, y + rad * (if (lifted) 0.6f else 0.3f), rad, p)
        p.color = Color.WHITE; p.shader = RadialGradient(x - rad * 0.4f, y - rad * 0.45f, rad * 1.6f, intArrayOf(Color.WHITE, 0xFFE4E0EE.toInt(), 0xFF9A93AE.toInt()), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        c.drawCircle(x, y, rad, p)
        p.color = Color.WHITE; p.shader = RadialGradient(x - rad * 0.25f, y - rad * 0.3f, rad * 0.95f, intArrayOf(Col.light(col, 0.5f), col, Col.dark(col, 0.4f)), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        c.drawCircle(x, y, rad * 0.7f, p); p.shader = null
        p.color = Col.alpha(Color.WHITE, 0.8f); rect.set(x - rad * 0.48f, y - rad * 0.52f, x - rad * 0.08f, y - rad * 0.22f); c.drawOval(rect, p)
    }

    fun ropes(c: Canvas, w: Float, h: Float, time: Float, dp: Float) {
        val cycle = 5.6f
        val t = time % cycle
        // sunset sky + sea behind the board
        vgrad(c, w, h, 0xFF6A47B8.toInt(), 0xFFFF9A7A.toInt())
        glow(c, w * 0.5f, h * 0.2f, w * 0.6f, 0xFFFFD08A.toInt(), 0.5f)
        // wooden board
        val pad = w * 0.07f
        rect.set(pad, h * 0.08f, w - pad, h * 0.94f)
        val board = RectF(rect)
        p.color = Col.alpha(Color.BLACK, 0.3f); rect.offset(2 * dp, 4 * dp); c.drawRoundRect(rect, 12 * dp, 12 * dp, p)
        c.save(); c.clipPath(Path().apply { addRoundRect(board, 12 * dp, 12 * dp, Path.Direction.CW) })
        var py = board.top; var k = 0
        val plank = board.height() / 4f
        while (py < board.bottom) {
            p.color = Color.WHITE; p.shader = LinearGradient(0f, py, 0f, py + plank, if (k % 2 == 0) 0xFFCF9A62.toInt() else 0xFFBD8853.toInt(), if (k % 2 == 0) 0xFFB57F4B.toInt() else 0xFFA87443.toInt(), Shader.TileMode.CLAMP)
            c.drawRect(board.left, py, board.right, py + plank, p); p.shader = null
            s.color = Col.alpha(Color.BLACK, 0.22f); s.strokeWidth = 1.2f * dp; c.drawLine(board.left, py, board.right, py, s)
            py += plank; k++
        }
        c.restore()
        s.color = 0xFF7A4E26.toInt(); s.strokeWidth = 3 * dp; c.drawRoundRect(board, 12 * dp, 12 * dp, s)
        // 3x3 holes
        val gx = FloatArray(3) { board.left + board.width() * (0.2f + it * 0.3f) }
        val gy = FloatArray(3) { board.top + board.height() * (0.2f + it * 0.3f) }
        val holeR = board.width() * 0.055f
        for (i in 0..2) for (j in 0..2) {
            p.color = Col.alpha(Color.WHITE, 0.28f); c.drawCircle(gx[i], gy[j] + 1.5f * dp, holeR, p)
            p.color = 0xFF2A170C.toInt(); c.drawCircle(gx[i], gy[j], holeR, p)
        }
        val q = board.width() * 0.07f
        ropeEffects(q)
        val pink = Palette.of(6); val blue = Palette.of(1)
        // timeline: drag blue pin (0,2) -> (2,1), celebrate, drag back
        val fwd = t < 3.8f
        val dk = if (fwd) io(seg(t, 0.8f, 1.8f)) else 1f - io(seg(t, 3.8f, 4.8f))
        val sx = gx[0]; val sy = gy[2]; val ex = gx[2]; val ey = gy[1]
        val bx = lerp(sx, ex, dk); val by = lerp(sy, ey, dk) - sin(dk * PI.toFloat()) * board.height() * 0.12f
        val dragging = (fwd && t in 0.6f..1.9f) || (!fwd && t in 3.6f..4.9f)
        val free = dk > 0.98f
        val glowA = if (free && fwd) 1f - seg(t, 2.6f, 3.6f) else 0f
        rope(c, gx[0], gy[0], gx[2], gy[2], pink, q, glowA)
        rope(c, gx[2], gy[0], bx, by, blue, q, glowA)
        if (!free && !dragging) {
            // pulsing crossing marker
            val pulse = 0.6f + 0.4f * sin(time * 6f)
            p.color = Col.alpha(0xFFFF3B5C.toInt(), 0.9f * pulse); c.drawCircle((gx[0] + gx[2]) / 2, (gy[0] + gy[2]) / 2 + q * 0.6f, q * 0.35f, p)
        }
        val pr = q * 1.25f
        pin(c, gx[0], gy[0], pink, pr, false); pin(c, gx[2], gy[2], pink, pr, false)
        pin(c, gx[2], gy[0], blue, pr, false); pin(c, bx, by, blue, pr, dragging)
        if (dragging) {
            // touch indicator
            val ring = (time * 2f) % 1f
            s.color = Col.alpha(Color.WHITE, 0.9f * (1f - ring)); s.strokeWidth = 2 * dp
            c.drawCircle(bx, by, pr * (1.3f + ring * 0.8f), s)
            p.color = Col.alpha(Color.WHITE, 0.55f); c.drawCircle(bx + pr * 0.9f, by + pr * 1.1f, pr * 0.45f, p)
        }
        if (fwd) sparkles(c, w / 2, h / 2, w * 0.4f, seg(t, 1.85f, 2.8f), 10, 0xFFFFE066.toInt(), 5 * dp)
        if (glowA > 0f) {
            // check badge
            val a = seg(t, 1.9f, 2.1f) * glowA
            p.color = Col.alpha(0xFF3FD07A.toInt(), a); c.drawCircle(board.right - q * 1.6f, board.top + q * 1.6f, q * 1.1f, p)
            s.color = Col.alpha(Color.WHITE, a); s.strokeWidth = 2.4f * dp
            val cx = board.right - q * 1.6f; val cy = board.top + q * 1.6f
            c.drawLine(cx - q * 0.5f, cy, cx - q * 0.1f, cy + q * 0.4f, s); c.drawLine(cx - q * 0.1f, cy + q * 0.4f, cx + q * 0.55f, cy - q * 0.4f, s)
        }
    }

    // =====================================================================  Candy Loop
    fun loop(c: Canvas, w: Float, h: Float, time: Float, dp: Float) {
        val cycle = 5f
        val t = time % cycle
        vgrad(c, w, h, 0xFFFFC6E0.toInt(), 0xFFB28DFF.toInt())
        p.color = Col.alpha(Color.WHITE, 0.25f)
        for (k in 0 until 14) c.drawCircle((k * 53 % 100) / 100f * w, (k * 37 % 100) / 100f * h, (2 + k % 3) * dp, p)
        // belt loop
        val bw = h * 0.13f
        rect.set(w * 0.1f, h * 0.36f, w * 0.9f, h * 0.7f)
        val track = Path().apply { addRoundRect(RectF(rect.left + bw / 2, rect.top + bw / 2, rect.right - bw / 2, rect.bottom - bw / 2), bw * 1.2f, bw * 1.2f, Path.Direction.CW) }
        s.pathEffect = null
        s.color = 0xFF7A5CC8.toInt(); s.strokeWidth = bw + 4 * dp; c.drawPath(track, s)
        s.color = 0xFFF4EEFF.toInt(); s.strokeWidth = bw; c.drawPath(track, s)
        val pm = android.graphics.PathMeasure(track, true)
        s.color = Col.alpha(0xFFFF8FC6.toInt(), 0.55f); s.strokeWidth = bw * 0.8f; s.strokeCap = Paint.Cap.BUTT
        s.pathEffect = android.graphics.DashPathEffect(floatArrayOf(bw * 0.35f, bw * 0.55f), -time * 0.06f * pm.length)
        c.drawPath(track, s); s.pathEffect = null; s.strokeCap = Paint.Cap.ROUND
        val pt = FloatArray(2)
        // canisters: source top-left (pink), target bottom-right (blue)
        val jw = w * 0.17f; val jh = h * 0.3f
        fun canister(x: Float, yMouth: Float, upside: Boolean, cols: IntArray, units: Float) {
            c.save(); c.translate(x, yMouth); if (upside) c.rotate(180f)
            rect.set(-jw / 2, 2 * dp, jw / 2, jh)
            p.color = Col.alpha(Color.WHITE, 0.3f); c.drawRoundRect(rect, jw * 0.45f, jw * 0.45f, p)
            val uh = (jh - jw * 0.3f) / 4
            var k = 0
            while (k < units.toInt() + 1 && k < cols.size) {
                val frac = (units - k).coerceIn(0f, 1f)
                if (frac > 0.05f) com.ngstudio.lumosort.engine.CandyPainter.row(c, 0f, jh - jw * 0.12f - (k + 0.5f) * uh, jw * 0.82f * frac.coerceAtLeast(0.6f), cols[k], false, false, k % 2 == 0)
                k++
            }
            s.color = Col.alpha(Color.WHITE, 0.85f); s.strokeWidth = 1.6f * dp; c.drawRoundRect(rect, jw * 0.45f, jw * 0.45f, s)
            rect.set(-jw * 0.55f, -2 * dp, jw * 0.55f, jw * 0.26f); p.color = 0xFFB28DFF.toInt(); c.drawRoundRect(rect, 4 * dp, 4 * dp, p)
            c.restore()
        }
        val pink = Palette.of(6); val blue = Palette.of(1)
        val pourT = seg(t, 0.5f, 0.9f)
        val travel = seg(t, 0.9f, 2.6f)
        val hop = seg(t, 2.6f, 3.0f)
        val back = 1f - seg(t, 4.2f, 4.8f)
        canister(w * 0.3f, rect.top + 0f * dp + h * 0.0f + (h * 0.36f) - (h * 0.36f), true, intArrayOf(blue, pink, blue, pink), 4f - (if (t < 4.2f) pourT else back))
        canister(w * 0.7f, h * 0.7f, false, intArrayOf(blue, blue, blue, blue), 3f + (if (t < 4.2f) hop else back))
        // the travelling gumball cluster
        if (t in 0.5f..3.0f) {
            val s0 = 0.08f; val s1 = 0.62f
            val sv = s0 + (s1 - s0) * io(travel)
            pm.getPosTan(sv * pm.length, pt, null)
            var x = pt[0]; var y = pt[1]
            if (t < 0.9f) { x = lerp(w * 0.3f, x, io(pourT)); y = lerp(h * 0.36f, y, io(pourT)) }
            if (t > 2.6f) { x = lerp(x, w * 0.7f, io(hop)); y = lerp(y, h * 0.7f, io(hop)) - sin(hop * PI.toFloat()) * h * 0.08f }
            for (k in 0 until 3) { val a = k * 2.09f + time; com.ngstudio.lumosort.engine.CandyPainter.ball(c, x + cos(a) * h * 0.03f, y + sin(a) * h * 0.03f, h * 0.045f, blue) }
        }
        sparkles(c, w * 0.7f, h * 0.82f, w * 0.25f, seg(t, 3.0f, 3.8f), 8, 0xFFFFE066.toInt(), 4 * dp)
        fadeLoop(c, w, h, t, cycle, 0xFFE7B8FF.toInt())
    }

    // =====================================================================  Lantern Market
    fun goods(c: Canvas, w: Float, h: Float, time: Float, dp: Float) {
        val cycle = 5f
        val t = time % cycle
        vgrad(c, w, h, 0xFF2A1A4A.toInt(), 0xFFB0552E.toInt())
        // lantern string
        s.color = 0xFF2A1A10.toInt(); s.strokeWidth = 1.2f * dp
        path.rewind(); path.moveTo(0f, h * 0.08f); path.quadTo(w / 2, h * 0.22f, w, h * 0.08f); c.drawPath(path, s)
        val lc = intArrayOf(0xFFFF5A4A.toInt(), 0xFFFFB347.toInt(), 0xFFFF7AB8.toInt(), 0xFFFFE066.toInt())
        for (k in 0 until 4) {
            val lx = w * (0.15f + k * 0.23f); val ly = h * (0.1f + 0.1f * (1 - kotlin.math.abs(lx / w - 0.5f) * 2)) + h * 0.06f
            glow(c, lx, ly, w * 0.12f, lc[k], 0.4f + 0.1f * sin(time * 2f + k))
            p.color = lc[k]; rect.set(lx - w * 0.035f, ly - w * 0.045f, lx + w * 0.035f, ly + w * 0.045f); c.drawOval(rect, p)
        }
        // two cubbies
        val cw = w * 0.4f; val ch = h * 0.42f
        val isz = cw / 3f * 0.9f
        fun cubby(cx: Float, cy: Float) {
            rect.set(cx - cw / 2, cy - ch / 2, cx + cw / 2, cy + ch / 2)
            p.shader = LinearGradient(0f, rect.top, 0f, rect.bottom, 0xFFD9A066.toInt(), 0xFF9A6334.toInt(), Shader.TileMode.CLAMP); c.drawRoundRect(rect, 6 * dp, 6 * dp, p); p.shader = null
            rect.inset(cw * 0.06f, cw * 0.06f); p.color = 0xFF3A1F12.toInt(); c.drawRoundRect(rect, 4 * dp, 4 * dp, p)
            p.color = 0xFFF0C08A.toInt(); c.drawRect(cx - cw / 2 + 3 * dp, cy + ch * 0.28f, cx + cw / 2 - 3 * dp, cy + ch * 0.36f, p)
        }
        val ax = w * 0.27f; val bx = w * 0.73f; val cy = h * 0.6f
        cubby(ax, cy); cubby(bx, cy)
        fun slot(cx: Float, k: Int) = cx - cw * 0.42f + cw * 0.84f * (k + 0.5f) / 3f
        val iy = cy + ch * 0.28f - isz / 2
        val apple = 0; val cup = 7; val can = 14
        val move = seg(t, 0.6f, 1.3f)
        val pop = seg(t, 1.4f, 2.0f)
        val fresh = seg(t, 2.1f, 2.5f)
        val reset = t > 4.4f
        // source cubby: cupcake, apple(moving), can
        com.ngstudio.lumosort.engine.GoodsPainter.draw(c, slot(ax, 0), iy, isz, cup)
        com.ngstudio.lumosort.engine.GoodsPainter.draw(c, slot(ax, 2), iy, isz, can)
        if (t < 0.6f || reset) com.ngstudio.lumosort.engine.GoodsPainter.draw(c, slot(ax, 1), iy, isz, apple)
        // target cubby: apple, apple, empty
        if (t < 1.4f || reset) {
            com.ngstudio.lumosort.engine.GoodsPainter.draw(c, slot(bx, 0), iy, isz, apple)
            com.ngstudio.lumosort.engine.GoodsPainter.draw(c, slot(bx, 1), iy, isz, apple)
        } else if (t < 2.0f) {
            val e = io(pop); val sc = 1f - e
            for (k in 0..2) { c.save(); c.translate(lerp(slot(bx, k), bx, e), iy); c.scale(sc, sc); com.ngstudio.lumosort.engine.GoodsPainter.draw(c, 0f, 0f, isz, apple); c.restore() }
        }
        if (t in 0.6f..1.4f) {
            val e = io(move)
            com.ngstudio.lumosort.engine.GoodsPainter.draw(c, lerp(slot(ax, 1), slot(bx, 2), e), iy - sin(e * PI.toFloat()) * h * 0.18f, isz * 1.1f, apple)
        }
        if (t >= 2.1f && !reset) {
            val e = Ease.outBack(fresh)
            for ((k, ty) in intArrayOf(4, 11, 19).withIndex()) { c.save(); c.translate(slot(bx, k), iy); c.scale(0.7f + 0.3f * e, 0.7f + 0.3f * e); com.ngstudio.lumosort.engine.GoodsPainter.draw(c, 0f, 0f, isz, ty); c.restore() }
        }
        sparkles(c, bx, iy, cw * 0.6f, seg(t, 1.8f, 2.6f), 10, 0xFFFFE066.toInt(), 5 * dp)
        fadeLoop(c, w, h, t, cycle, 0xFF4A2458.toInt())
    }

    // =====================================================================  Bubble Reef
    fun reef(c: Canvas, w: Float, h: Float, time: Float, dp: Float) {
        val cycle = 5f
        val t = time % cycle
        vgrad(c, w, h, 0xFF3FD6E0.toInt(), 0xFF0B4A7A.toInt())
        for (i in 0 until 3) {
            val x0 = w * (0.2f + i * 0.3f)
            path.rewind(); path.moveTo(x0 - w * 0.03f, 0f); path.lineTo(x0 + w * 0.03f, 0f); path.lineTo(x0 + w * 0.15f, h); path.lineTo(x0 - w * 0.03f, h); path.close()
            p.shader = LinearGradient(0f, 0f, 0f, h, Col.alpha(Color.WHITE, 0.16f), 0, Shader.TileMode.CLAMP); c.drawPath(path, p); p.shader = null
        }
        p.color = 0xFFF2D9A0.toInt(); rect.set(-w * 0.1f, h * 0.88f, w * 1.1f, h * 1.2f); c.drawOval(rect, p)
        // shell
        val shx = w * 0.5f; val shy = h * 0.2f; val hw = w * 0.16f
        path.rewind(); path.moveTo(shx - hw, shy); path.quadTo(shx - hw, shy + hw * 0.75f, shx, shy + hw * 0.7f); path.quadTo(shx + hw, shy + hw * 0.75f, shx + hw, shy); path.close()
        p.color = 0xFFFFE0EA.toInt(); c.drawPath(path, p)
        s.color = 0xFFD98AA8.toInt(); s.strokeWidth = 1.5f * dp; c.drawPath(path, s)
        val filled = when { t < 1.2f -> 1; t < 2.6f -> 2; t < 4.4f -> 3; else -> 1 }
        for (j in 0 until 3) {
            val b = com.ngstudio.lumosort.engine.FishPainter.bitmap(0, (hw * 0.6f).toInt(), true, false, false)
            val ap = Paint(Paint.FILTER_BITMAP_FLAG).apply { alpha = if (j < filled) 255 else 70 }
            c.drawBitmap(b, shx + (j - 1) * hw * 0.5f - b.width / 2f, shy + hw * 0.15f - b.height / 2f, ap)
        }
        // bubbles with fish
        val bubbles = listOf(Triple(w * 0.28f, h * 0.6f, intArrayOf(0, 3)), Triple(w * 0.72f, h * 0.62f, intArrayOf(5, 0)))
        for ((bi, b) in bubbles.withIndex()) {
            val by = b.second + sin(time * 1.3f + bi) * 3 * dp
            val r = w * 0.17f
            p.shader = RadialGradient(b.first, by, r, intArrayOf(Col.alpha(Color.WHITE, 0.04f), Col.alpha(0xFFBFF6FF.toInt(), 0.14f), Col.alpha(Color.WHITE, 0.4f)), floatArrayOf(0f, 0.75f, 1f), Shader.TileMode.CLAMP)
            c.drawCircle(b.first, by, r, p); p.shader = null
            s.color = Col.alpha(Color.WHITE, 0.6f); c.drawCircle(b.first, by, r, s)
            for ((k, sp) in b.third.withIndex()) {
                val gone = (bi == 0 && k == 0 && t in 0.4f..4.4f) || (bi == 1 && k == 1 && t in 1.8f..4.4f)
                if (gone) continue
                com.ngstudio.lumosort.engine.FishPainter.draw(c, b.first + (if (k == 0) -0.36f else 0.36f) * r, by + (if (k == 0) -0.1f else 0.12f) * r, r * 0.8f, sp, k == 0, sin(time * 4f + k))
            }
        }
        // swimming fish
        fun swim(t0: Float, fromX: Float, fromY: Float, slot: Int) {
            val e = io(seg(t, t0, t0 + 0.7f))
            if (t < t0 || t > t0 + 0.7f) return
            val tx = shx + (slot - 1) * hw * 0.5f; val ty = shy + hw * 0.15f
            com.ngstudio.lumosort.engine.FishPainter.draw(c, lerp(fromX, tx, e), lerp(fromY, ty, e) - sin(e * PI.toFloat()) * h * 0.12f, lerp(w * 0.14f, hw * 0.6f, e), 0, tx > fromX, sin(time * 18f))
        }
        swim(0.4f, w * 0.22f, h * 0.58f, 1)
        swim(1.8f, w * 0.78f, h * 0.64f, 2)
        sparkles(c, shx, shy, hw * 1.4f, seg(t, 2.6f, 3.4f), 10, 0xFFFFE066.toInt(), 4 * dp)
        // rising bubbles
        for (i in 0 until 8) {
            val k = (time * 0.2f + i * 0.13f) % 1f
            s.color = Col.alpha(Color.WHITE, 0.5f * (1 - k)); s.strokeWidth = 1 * dp
            c.drawCircle(w * ((i * 0.137f + 0.07f) % 1f), h * (1.02f - k), (1.5f + i % 3) * dp, s)
        }
        fadeLoop(c, w, h, t, cycle, 0xFF1E9FC8.toInt())
    }
}
