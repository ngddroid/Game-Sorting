package com.ngstudio.lumosort.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** Lumo – the glowing firefly-spirit mascot. */
object LumoPainter {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val oval = RectF()

    /** [blink] 0..1, [wing] phase radians, [mood] 0 calm, 1 happy. */
    fun draw(c: Canvas, x: Float, y: Float, r: Float, t: Float, mood: Int = 0) {
        val bob = sin(t * 2.2f) * r * 0.06f
        val cy = y + bob
        // outer glow
        p.color = Color.WHITE; p.shader = RadialGradient(x, cy, r * 2.6f, intArrayOf(Col.alpha(0xFFFFE27A.toInt(), 0.55f), Col.alpha(0xFFFFC23D.toInt(), 0.18f), Col.alpha(0xFFFFC23D.toInt(), 0f)), floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
        c.drawCircle(x, cy, r * 2.6f, p)
        // wings: translucent, behind the body, angled up and out
        val flap = sin(t * 14f) * 0.5f + 0.5f
        for (s in intArrayOf(-1, 1)) {
            c.save(); c.translate(x + s * r * 0.7f, cy - r * 0.25f); c.rotate(s * (52f + 18f * flap))
            oval.set(-r * 0.3f, -r * 1.05f, r * 0.3f, r * 0.05f)
            p.color = Color.WHITE; p.shader = RadialGradient(0f, -r * 0.45f, r * 0.75f, intArrayOf(Col.alpha(Color.WHITE, 0.95f), Col.alpha(0xFFD8FBFF.toInt(), 0.8f), Col.alpha(0xFF9BE7FF.toInt(), 0.55f)), null, Shader.TileMode.CLAMP)
            c.drawOval(oval, p); p.shader = null
            c.drawOval(oval, strokePaint(Col.alpha(Color.WHITE, 0.7f), r * 0.04f))
            c.drawLine(0f, -r * 0.05f, 0f, -r * 0.85f, strokePaint(Col.alpha(Color.WHITE, 0.45f), r * 0.03f))
            c.restore()
        }
        // antennae
        val ap = strokePaint(0xFF6B4A1A.toInt(), r * 0.08f)
        for (s in intArrayOf(-1, 1)) {
            path.rewind(); path.moveTo(x + s * r * 0.25f, cy - r * 0.85f)
            path.quadTo(x + s * r * 0.35f, cy - r * 1.35f, x + s * r * 0.55f, cy - r * 1.45f)
            c.drawPath(path, ap)
            p.color = Color.WHITE; p.shader = RadialGradient(x + s * r * 0.55f, cy - r * 1.45f, r * 0.3f, 0xFFFFFFFF.toInt(), Col.alpha(0xFFFFE066.toInt(), 0f), Shader.TileMode.CLAMP)
            c.drawCircle(x + s * r * 0.55f, cy - r * 1.45f, r * 0.3f, p)
            p.shader = null; p.color = 0xFFFFF3B0.toInt(); c.drawCircle(x + s * r * 0.55f, cy - r * 1.45f, r * 0.11f, p)
        }
        // body
        p.color = Color.WHITE; p.shader = RadialGradient(x - r * 0.3f, cy - r * 0.35f, r * 1.25f, intArrayOf(0xFFFFFBE0.toInt(), 0xFFFFE066.toInt(), 0xFFFFB020.toInt()), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        c.drawCircle(x, cy, r, p)
        p.shader = null
        // eyes
        val blink = if ((t % 3.7f) > 3.55f) 0.15f else 1f
        for (s in intArrayOf(-1, 1)) {
            val ex = x + s * r * 0.34f; val ey = cy - r * 0.05f
            p.color = 0xFF2A1458.toInt()
            oval.set(ex - r * 0.17f, ey - r * 0.24f * blink, ex + r * 0.17f, ey + r * 0.24f * blink); c.drawOval(oval, p)
            if (blink > 0.5f) {
                p.color = Color.WHITE
                c.drawCircle(ex + r * 0.05f, ey - r * 0.09f, r * 0.07f, p)
                c.drawCircle(ex - r * 0.05f, ey + r * 0.07f, r * 0.035f, p)
            }
        }
        // cheeks + smile
        p.color = Col.alpha(0xFFFF8FA3.toInt(), 0.55f)
        c.drawCircle(x - r * 0.58f, cy + r * 0.22f, r * 0.13f, p); c.drawCircle(x + r * 0.58f, cy + r * 0.22f, r * 0.13f, p)
        val sp = strokePaint(0xFF6B3A1A.toInt(), r * 0.07f)
        path.rewind()
        if (mood == 1) { path.moveTo(x - r * 0.2f, cy + r * 0.25f); path.quadTo(x, cy + r * 0.55f, x + r * 0.2f, cy + r * 0.25f) }
        else { path.moveTo(x - r * 0.13f, cy + r * 0.3f); path.quadTo(x, cy + r * 0.42f, x + r * 0.13f, cy + r * 0.3f) }
        c.drawPath(path, sp)
    }
}

/** Original round "puffball" birds, 14 species (one per palette color). */
object BirdPainter {
    /** Where the feet sit inside a cached bird bitmap (fraction of its height). */
    const val FEET = 0.9f
    private val spriteRect = RectF()
    private val spritePaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val oval = RectF()
    private val cache = HashMap<Long, Bitmap>()
    private val qp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }

    fun clearCache() { cache.values.forEach { it.recycle() }; cache.clear() }

    /**
     * Draws a bird with its feet at (x, y). Size = body height in px. [wing] 0 folded .. 1 fully raised.
     * [eyes] 0 closed, 1 open. [hidden] grey silhouette with "?". [asleep] closed eyes + nightcap.
     */
    fun draw(c: Canvas, x: Float, y: Float, size: Float, color: Int, faceRight: Boolean, wing: Float = 0f, eyes: Float = 1f,
             hidden: Boolean = false, asleep: Boolean = false, squash: Float = 1f, symbols: Boolean = false) {
        val frame = when { wing > 0.6f -> 1; wing > 0.22f -> 2; else -> 0 }
        val path = when { hidden -> "bird/bird_hidden"; asleep -> "bird/bird_${color.coerceIn(0, 13)}_sleep"; else -> "bird/bird_${color.coerceIn(0, 13)}_$frame" }
        val bmp = Sprites.get(path)
        if (bmp != null) {
            val hgt = size * 1.45f
            val wid = hgt * bmp.width / bmp.height
            c.save()
            c.scale(if (faceRight) 1f else -1f, squash, x, y)
            spriteRect.set(x - wid * 0.5f, y - hgt * 0.98f, x + wid * 0.5f, y + hgt * 0.02f)
            c.drawBitmap(bmp, null, spriteRect, spritePaint)
            c.restore()
            if (symbols && !hidden) Palette.drawSymbol(c, color, x + (if (faceRight) 1 else -1) * size * 0.04f, y - size * 0.32f, size * 0.08f)
            return
        }
        c.save()
        c.translate(x, y)
        c.scale((if (faceRight) 1f else -1f) * size / 100f, size / 100f * squash)
        drawUnit(c, color, wing, eyes, hidden, asleep, symbols)
        c.restore()
    }

    /** Bitmap of a sitting bird (cached). Origin of the bitmap: feet at (w/2, h*0.86). */
    fun bitmap(color: Int, sizePx: Int, faceRight: Boolean, eyesOpen: Boolean, hidden: Boolean, asleep: Boolean, symbols: Boolean): Bitmap {
        val key = (color.toLong() shl 40) or (sizePx.toLong() shl 16) or ((if (faceRight) 1L else 0L) shl 0) or ((if (eyesOpen) 1L else 0L) shl 1) or
            ((if (hidden) 1L else 0L) shl 2) or ((if (asleep) 1L else 0L) shl 3) or ((if (symbols) 1L else 0L) shl 4)
        cache[key]?.let { return it }
        val bw = (sizePx * 1.7f).toInt().coerceAtLeast(4); val bh = (sizePx * 1.7f).toInt().coerceAtLeast(4)
        val b = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        val cv = Canvas(b)
        draw(cv, bw / 2f, bh * FEET, sizePx.toFloat(), color, faceRight, 0f, if (eyesOpen) 1f else 0f, hidden, asleep, 1f, symbols)
        cache[key] = b
        return b
    }

    private fun drawUnit(c: Canvas, ci: Int, wing: Float, eyes: Float, hidden: Boolean, asleep: Boolean, symbols: Boolean) {
        val base = if (hidden) 0xFF6E7488.toInt() else Palette.of(ci)
        val lightC = Col.light(base, 0.4f)
        val darkC = Col.dark(base, 0.35f)
        val outline = Col.dark(base, 0.55f)
        val crest = if (hidden) 4 else ci % 5
        val bellyType = if (hidden) 0 else ci % 3
        val beakType = if (hidden) 0 else (ci / 5) % 3
        val ol = strokePaint(Col.alpha(outline, 0.55f), 3.2f)

        // feet
        val fp = strokePaint(0xFFFF9F2E.toInt(), 3.4f)
        c.drawLine(-9f, -8f, -11f, 0f, fp); c.drawLine(7f, -8f, 9f, 0f, fp)
        c.drawLine(-15f, 0f, -6f, 0f, fp); c.drawLine(3f, 0f, 13f, 0f, fp)
        // tail
        p.shader = null; p.color = darkC
        path.rewind(); path.moveTo(-26f, -30f); path.lineTo(-48f, -22f); path.lineTo(-44f, -14f); path.lineTo(-24f, -18f); path.close()
        c.drawPath(path, p); c.drawPath(path, ol)
        // crest (behind body top)
        drawCrest(c, crest, base, darkC, ol)
        // body
        oval.set(-34f, -80f, 34f, -6f)
        p.color = Color.WHITE; p.shader = RadialGradient(-12f, -60f, 52f, intArrayOf(lightC, base, darkC), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        c.drawOval(oval, p); p.shader = null
        c.drawOval(oval, ol)
        // belly
        val bellyC = if (hidden) 0xFF8D93A6.toInt() else Col.light(base, 0.62f)
        oval.set(-6f, -46f, 28f, -9f)
        p.color = bellyC; c.drawOval(oval, p)
        when (bellyType) {
            1 -> { p.color = Col.alpha(base, 0.45f); c.drawCircle(8f, -32f, 2.6f, p); c.drawCircle(16f, -24f, 2.6f, p); c.drawCircle(4f, -20f, 2.4f, p); c.drawCircle(18f, -36f, 2.2f, p) }
            2 -> { val sp = strokePaint(Col.alpha(base, 0.45f), 2.2f); for (k in 0 until 3) { val yy = -36f + k * 8f; path.rewind(); path.moveTo(2f, yy); path.lineTo(10f, yy + 4f); path.lineTo(18f, yy); c.drawPath(path, sp) } }
        }
        // wing
        c.save()
        c.translate(-6f, -40f)
        c.rotate(-10f - wing * 75f)
        path.rewind(); path.moveTo(0f, -12f); path.cubicTo(-30f, -14f, -34f, 10f, -14f, 16f); path.cubicTo(-2f, 18f, 8f, 4f, 0f, -12f); path.close()
        p.color = Color.WHITE; p.shader = LinearGradient(0f, -14f, -20f, 16f, base, darkC, Shader.TileMode.CLAMP)
        c.drawPath(path, p); p.shader = null
        c.drawPath(path, ol)
        c.restore()
        // cheek
        p.color = Col.alpha(0xFFFF7A9A.toInt(), if (hidden) 0f else 0.45f)
        c.drawCircle(20f, -46f, 6f, p)
        // eye
        if (asleep || eyes < 0.5f) {
            val ep = strokePaint(0xFF2A1458.toInt(), 3f)
            path.rewind(); path.moveTo(9f, -58f); path.quadTo(14f, -53f, 20f, -58f); c.drawPath(path, ep)
        } else {
            p.color = Color.WHITE; oval.set(6f, -68f, 24f, -50f); c.drawOval(oval, p)
            p.color = 0xFF1E1240.toInt(); oval.set(11f, -65f, 23f, -52f); c.drawOval(oval, p)
            p.color = Color.WHITE; c.drawCircle(19f, -62f, 2.6f, p); c.drawCircle(14f, -55f, 1.3f, p)
        }
        // beak
        p.color = Color.WHITE; p.shader = LinearGradient(26f, -56f, 26f, -42f, 0xFFFFD25A.toInt(), 0xFFFF8C1A.toInt(), Shader.TileMode.CLAMP)
        path.rewind()
        when (beakType) {
            0 -> { path.moveTo(26f, -56f); path.lineTo(42f, -50f); path.lineTo(26f, -43f); path.close() }
            1 -> { path.moveTo(25f, -57f); path.quadTo(44f, -56f, 40f, -44f); path.lineTo(26f, -44f); path.close() }
            else -> { path.moveTo(26f, -54f); path.lineTo(50f, -50f); path.lineTo(26f, -46f); path.close() }
        }
        c.drawPath(path, p); p.shader = null
        c.drawPath(path, strokePaint(Col.alpha(0xFF8A4A10.toInt(), 0.6f), 1.8f))
        if (asleep) {
            // nightcap
            p.color = 0xFF5B6CFF.toInt()
            path.rewind(); path.moveTo(-18f, -72f); path.quadTo(0f, -98f, 26f, -74f); path.quadTo(30f, -96f, 44f, -98f); path.quadTo(30f, -84f, 22f, -70f); path.close()
            c.drawPath(path, p)
            p.color = Color.WHITE; c.drawCircle(44f, -98f, 5f, p)
        }
        if (hidden) {
            qp.textSize = 34f
            c.drawText("?", 0f, -30f, qp)
        } else if (symbols) {
            Palette.drawSymbol(c, ci, -12f, -24f, 7f)
        }
    }

    private fun drawCrest(c: Canvas, type: Int, base: Int, darkC: Int, ol: Paint) {
        p.shader = null
        p.color = darkC
        path.rewind()
        when (type) {
            0 -> { // tuft
                for (k in -1..1) {
                    path.rewind(); path.moveTo(k * 7f - 3f, -74f); path.quadTo(k * 10f, -98f, k * 12f + 4f, -92f); path.quadTo(k * 6f + 4f, -82f, k * 7f + 4f, -74f); path.close()
                    c.drawPath(path, p)
                }
            }
            1 -> { // curl
                val sp = strokePaint(darkC, 5f)
                path.moveTo(0f, -76f); path.cubicTo(-4f, -96f, 18f, -100f, 16f, -88f); path.cubicTo(14f, -80f, 4f, -84f, 8f, -90f)
                c.drawPath(path, sp)
            }
            2 -> { // crown of three round spikes
                p.color = Col.light(base, 0.15f)
                for (k in -1..1) { c.drawCircle(k * 10f, -84f - (1 - abs(k)) * 5f, 6f, p) }
            }
            3 -> { // plume
                path.moveTo(-4f, -76f); path.cubicTo(-20f, -100f, -40f, -104f, -46f, -96f); path.cubicTo(-30f, -96f, -16f, -88f, 4f, -76f); path.close()
                c.drawPath(path, p)
            }
            else -> {}
        }
    }
}

/** Glossy 3D hex nuts: chamfered top, rounded corners, lit side faces, threaded hole. */
object NutPainter {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val round = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val oval = RectF()
    private val vx = FloatArray(6); private val vy = FloatArray(6)
    private val ix = FloatArray(6); private val iy = FloatArray(6)
    private val seam = strokePaint(Color.BLACK, 2f)
    private val edge = strokePaint(Color.WHITE, 2f)
    private val cache = HashMap<Long, Bitmap>()
    private val qp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }
    private var cornerFor = -1f

    fun clearCache() { cache.values.forEach { it.recycle() }; cache.clear() }

    /** Height of the side band for a nut of width [w]. */
    fun sideH(w: Float) = w * 0.30f
    const val SQ = 0.40f

    /**
     * Nut whose top-face centre is at (x, yTop). finish: 0 gloss, 1 chrome, 2 gem.
     * [onRod] draws the bolt's threaded rod through the hole.
     */
    fun draw(c: Canvas, x: Float, yTop: Float, w: Float, color: Int, phase: Float, finish: Int, hidden: Boolean, symbols: Boolean,
             golden: Boolean = false, onRod: Boolean = true) {
        if (finish == 0 || golden || hidden) {
            val f = ((((phase % 60f) + 60f) % 60f) / 10f).toInt().coerceIn(0, 5)
            val path = when { golden -> "nut/nut_gold_$f"; hidden -> "nut/nut_hidden_$f"; else -> "nut/nut_${color.coerceIn(0, 13)}_$f" }
            val sw = w * 1.04f
            val b = Sprites.scaled(path, sw.toInt().coerceAtLeast(4))
            if (b != null) {
                c.drawBitmap(b, x - b.width / 2f, yTop - b.height * 0.31f, null)
                if (symbols && !hidden && !golden) Palette.drawSymbol(c, color, x, yTop + b.height * 0.42f, w * 0.09f)
                return
            }
        }
        val base = when { golden -> 0xFFFFC23D.toInt(); hidden -> 0xFF454B60.toInt(); else -> Palette.of(color) }
        val r = w / 2f
        val hgt = sideH(w)
        if (cornerFor != w) { round.pathEffect = android.graphics.CornerPathEffect(w * 0.07f); cornerFor = w }
        for (k in 0 until 6) {
            val a = Math.toRadians((phase + k * 60.0 + 30.0)).toFloat()
            vx[k] = x + cos(a) * r; vy[k] = yTop + sin(a) * r * SQ
            ix[k] = x + cos(a) * r * 0.8f; iy[k] = yTop + sin(a) * r * SQ * 0.8f
        }
        // ---- side faces (front-facing only)
        var bestLight = -1f; var bestK = -1
        for (k in 0 until 6) {
            val k2 = (k + 1) % 6
            val mid = Math.toRadians((phase + k * 60.0 + 60.0)).toFloat()
            if (sin(mid) <= 0.02f) continue
            val light = (0.5f + 0.5f * cos(mid - 2.2f)).coerceIn(0f, 1f)
            val fc = when {
                hidden -> Col.mix(0xFF262A38.toInt(), 0xFF5A6075.toInt(), light)
                finish == 1 -> Col.mix(Col.dark(base, 0.55f), Col.light(base, 0.5f), light * light)
                finish == 2 -> Col.mix(Col.dark(base, 0.35f), Col.light(base, 0.4f), light)
                else -> Col.mix(Col.dark(base, 0.42f), Col.light(base, 0.08f), light)
            }
            path.rewind()
            path.moveTo(vx[k], vy[k]); path.lineTo(vx[k2], vy[k2]); path.lineTo(vx[k2], vy[k2] + hgt); path.lineTo(vx[k], vy[k] + hgt); path.close()
            round.color = Color.WHITE; round.shader = LinearGradient(0f, yTop, 0f, yTop + r * SQ + hgt, intArrayOf(Col.light(fc, 0.18f), fc, Col.dark(fc, 0.22f)), floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
            c.drawPath(path, round)
            round.shader = null
            seam.strokeWidth = max(1f, w * 0.028f)
            seam.color = Col.alpha(Col.dark(fc, 0.65f), 0.6f)
            c.drawLine(vx[k], vy[k] + hgt, vx[k2], vy[k2] + hgt, seam)
            // vertical crease between faces
            edge.strokeWidth = max(1f, w * 0.012f); edge.color = Col.alpha(Color.WHITE, 0.18f + 0.25f * light)
            c.drawLine(vx[k2], vy[k2] + hgt * 0.1f, vx[k2], vy[k2] + hgt * 0.9f, edge)
            if (light > bestLight) { bestLight = light; bestK = k }
        }
        // specular stripe on the brightest face
        if (bestK >= 0 && !hidden) {
            val k2 = (bestK + 1) % 6
            val sx = vx[bestK] + (vx[k2] - vx[bestK]) * 0.32f; val sy = vy[bestK] + (vy[k2] - vy[bestK]) * 0.32f
            val ex = vx[bestK] + (vx[k2] - vx[bestK]) * 0.5f; val ey = vy[bestK] + (vy[k2] - vy[bestK]) * 0.5f
            path.rewind(); path.moveTo(sx, sy + hgt * 0.12f); path.lineTo(ex, ey + hgt * 0.12f); path.lineTo(ex, ey + hgt * 0.8f); path.lineTo(sx, sy + hgt * 0.8f); path.close()
            p.color = Color.WHITE; p.shader = LinearGradient(0f, sy, 0f, sy + hgt, Col.alpha(Color.WHITE, if (finish == 1) 0.75f else 0.5f), Col.alpha(Color.WHITE, 0.05f), Shader.TileMode.CLAMP)
            c.drawPath(path, p); p.shader = null
        }
        // ---- top face: bevel ring + chamfered inner face
        val topC = if (hidden) 0xFF575D72.toInt() else Col.light(base, if (finish == 1) 0.3f else 0.16f)
        path.rewind(); for (k in 0 until 6) if (k == 0) path.moveTo(vx[k], vy[k]) else path.lineTo(vx[k], vy[k]); path.close()
        round.color = Color.WHITE; round.shader = LinearGradient(x - r, yTop - r * SQ, x + r, yTop + r * SQ, Col.light(topC, 0.35f), Col.dark(topC, 0.18f), Shader.TileMode.CLAMP)
        c.drawPath(path, round); round.shader = null
        path.rewind(); for (k in 0 until 6) if (k == 0) path.moveTo(ix[k], iy[k]) else path.lineTo(ix[k], iy[k]); path.close()
        round.color = Color.WHITE; round.shader = RadialGradient(x - r * 0.3f, yTop - r * SQ * 0.5f, r * 1.1f, Col.light(topC, 0.3f), topC, Shader.TileMode.CLAMP)
        c.drawPath(path, round); round.shader = null
        edge.strokeWidth = max(1f, w * 0.02f); edge.color = Col.alpha(Color.WHITE, 0.55f)
        c.drawLine(vx[2], vy[2], vx[3], vy[3], edge); c.drawLine(vx[3], vy[3], vx[4], vy[4], edge)
        // ---- threaded hole
        oval.set(x - r * 0.42f, yTop - r * 0.42f * SQ, x + r * 0.42f, yTop + r * 0.42f * SQ)
        p.color = Col.dark(base, if (hidden) 0.5f else 0.62f); c.drawOval(oval, p)
        oval.inset(r * 0.05f, r * 0.02f)
        p.color = Col.dark(base, 0.78f); c.drawOval(oval, p)
        edge.strokeWidth = max(1f, w * 0.012f); edge.color = Col.alpha(Color.WHITE, 0.22f)
        oval.inset(r * 0.04f, r * 0.016f); c.drawArc(oval, 200f, 140f, false, edge)
        if (onRod) {
            oval.set(x - r * 0.27f, yTop - r * 0.27f * SQ, x + r * 0.27f, yTop + r * 0.27f * SQ)
            p.color = Color.WHITE; p.shader = LinearGradient(oval.left, 0f, oval.right, 0f, intArrayOf(0xFF8E99A8.toInt(), 0xFFF2F5F8.toInt(), 0xFF6E7886.toInt()), null, Shader.TileMode.CLAMP)
            c.drawOval(oval, p); p.shader = null
        }
        // ---- gloss
        if (!hidden) {
            p.color = Col.alpha(Color.WHITE, if (finish == 1) 0.45f else 0.32f)
            oval.set(x - r * 0.72f, yTop - r * SQ * 0.62f, x - r * 0.28f, yTop - r * SQ * 0.18f); c.drawOval(oval, p)
            if (finish == 2) { p.color = Col.alpha(Color.WHITE, 0.85f); c.drawCircle(x + r * 0.5f, yTop - r * SQ * 0.2f, w * 0.035f, p) }
        }
        if (hidden) {
            qp.textSize = hgt * 1.1f
            c.drawText("?", x, yTop + r * SQ + hgt * 0.78f, qp)
        } else if (symbols) {
            Palette.drawSymbol(c, color, x, yTop + r * SQ + hgt * 0.5f, hgt * 0.32f)
        }
    }

    /** Cached bitmap of a resting nut. Top-face centre is at (bw/2, bh*0.3). */
    fun bitmap(color: Int, w: Int, finish: Int, hidden: Boolean, symbols: Boolean): Bitmap {
        val key = (color.toLong() shl 32) or (w.toLong() shl 8) or (finish.toLong() shl 4) or ((if (hidden) 1L else 0L) shl 1) or (if (symbols) 1L else 0L)
        cache[key]?.let { return it }
        val bw = (w * 1.1f).toInt().coerceAtLeast(4); val bh = (w * 0.9f).toInt().coerceAtLeast(4)
        val b = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        draw(Canvas(b), bw / 2f, bh * 0.3f, w.toFloat(), color, 0f, finish, hidden, symbols)
        cache[key] = b
        return b
    }
}

/** Flask shapes for the water world; geometry helper for level-preserving liquid. */
class FlaskGeom(val shape: Int, val tw: Float, val th: Float) {
    /** Interior polygon in local coords (origin = mouth centre, y down). */
    val poly: FloatArray
    val interior = Path()
    val outline = Path()
    val fillTop: Float
    val unitAreaOf: (Int) -> Float
    private val glass = tw * 0.07f
    private val work = FloatArray(512)
    private val work2 = FloatArray(512)
    private val rot = FloatArray(256)
    var minX = 0f; var maxX = 0f

    /** Half-width of the interior at depth y (0 = mouth). */
    private fun half(y: Float): Float {
        val iw = tw / 2f - glass
        val bottom = th - glass
        return when (shape) {
            1 -> { // round-bottom flask: short neck, curved shoulder, wide rounded body
                val neck = th * 0.16f
                val shoulder = th * 0.34f
                val r = iw
                when {
                    y < neck -> iw * 0.46f
                    y < shoulder -> iw * (0.46f + 0.54f * Ease.inOutSine((y - neck) / (shoulder - neck)))
                    y > bottom - r -> { val d = y - (bottom - r); sqrt(max(0f, r * r - d * d)) }
                    else -> iw
                }
            }
            2 -> { // potion bottle: short neck, shoulder, straight body, soft corners
                val neck = th * 0.14f
                val shoulder = th * 0.26f
                val corner = iw * 0.35f
                when {
                    y < neck -> iw * 0.48f
                    y < shoulder -> iw * (0.48f + 0.52f * Ease.inOutSine((y - neck) / (shoulder - neck)))
                    y > bottom - corner -> { val d = y - (bottom - corner); (iw - corner) + sqrt(max(0f, corner * corner - d * d)) }
                    else -> iw
                }
            }
            else -> { // classic test tube
                val r = iw
                if (y < bottom - r) iw else { val d = y - (bottom - r); sqrt(max(0f, r * r - d * d)) }
            }
        }
    }

    init {
        val top = glass * 0.6f
        val bottom = th - glass
        val n = 48
        val pts = ArrayList<Float>()
        val ys = FloatArray(n + 1) { i -> top + (bottom - top) * (i / n.toFloat()) }
        for (i in 0..n) { val y = ys[i]; pts.add(half(y)); pts.add(y) }
        for (i in n downTo 0) { val y = ys[i]; pts.add(-half(y)); pts.add(y) }
        poly = pts.toFloatArray()
        interior.rewind()
        for (i in 0 until poly.size / 2) if (i == 0) interior.moveTo(poly[0], poly[1]) else interior.lineTo(poly[i * 2], poly[i * 2 + 1])
        interior.close()
        // open glass outline: left top -> down -> around the bottom -> right top
        outline.rewind()
        val count = poly.size / 2
        for (i in count - 1 downTo 0) {
            val x = poly[i * 2]; val y = poly[i * 2 + 1]
            if (i == count - 1) outline.moveTo(x, y) else outline.lineTo(x, y)
        }
        fillTop = when (shape) { 1 -> th * 0.2f; 2 -> th * 0.2f; else -> th * 0.12f }
        val full = areaBelowUpright(fillTop)
        unitAreaOf = { cap -> full / cap }
    }

    private fun areaBelowUpright(y: Float): Float = clipArea(poly, poly.size / 2, y)

    /** Area of polygon (pairs) below horizontal line Y (y >= Y). */
    private fun clipArea(src: FloatArray, n: Int, yLine: Float): Float {
        var m = 0
        for (i in 0 until n) {
            val ax = src[i * 2]; val ay = src[i * 2 + 1]
            val j = (i + 1) % n
            val bx = src[j * 2]; val by = src[j * 2 + 1]
            val aIn = ay >= yLine; val bIn = by >= yLine
            if (aIn) { work[m * 2] = ax; work[m * 2 + 1] = ay; m++ }
            if (aIn != bIn) {
                val t = (yLine - ay) / (by - ay)
                work[m * 2] = ax + (bx - ax) * t; work[m * 2 + 1] = yLine; m++
            }
        }
        var area = 0f
        for (i in 0 until m) {
            val j = (i + 1) % m
            area += work[i * 2] * work[j * 2 + 1] - work[j * 2] * work[i * 2 + 1]
        }
        return abs(area) / 2f
    }

    /**
     * For a flask rotated by [deg], computes world-aligned boundary lines (relative to the origin)
     * for cumulative volumes [cum] (area units). out[k] = y of the top of layer k.
     */
    fun levels(deg: Float, cum: FloatArray, count: Int, out: FloatArray): Boolean {
        val a = Math.toRadians(deg.toDouble())
        val cs = cos(a).toFloat(); val sn = sin(a).toFloat()
        val n = poly.size / 2
        var lo = Float.MAX_VALUE; var hi = -Float.MAX_VALUE
        minX = Float.MAX_VALUE; maxX = -Float.MAX_VALUE
        for (i in 0 until n) {
            val x = poly[i * 2]; val y = poly[i * 2 + 1]
            val rx = x * cs - y * sn; val ry = x * sn + y * cs
            rot[i * 2] = rx; rot[i * 2 + 1] = ry
            lo = min(lo, ry); hi = max(hi, ry); minX = min(minX, rx); maxX = max(maxX, rx)
        }
        System.arraycopy(rot, 0, work2, 0, n * 2)
        for (k in 0 until count) {
            val target = cum[k]
            var l = lo; var h = hi
            for (it in 0 until 22) {
                val m = (l + h) / 2
                if (clipArea(work2, n, m) > target) l = m else h = m
            }
            out[k] = (l + h) / 2
        }
        return true
    }
}
