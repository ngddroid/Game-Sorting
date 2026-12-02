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
import kotlin.math.cos
import kotlin.math.sin

/** 16 original reef fish species drawn procedurally (facing right). */
object FishPainter {
    private val colors = intArrayOf(
        0xFFFF8A3D.toInt(), 0xFFFFD23F.toInt(), 0xFF3F7BFF.toInt(), 0xFF7AD94A.toInt(),
        0xFFFF6FB5.toInt(), 0xFF9B6BFF.toInt(), 0xFF22C7C0.toInt(), 0xFFF0453F.toInt(),
        0xFFF4F6FA.toInt(), 0xFF2B3A8F.toInt(), 0xFF7FF0C8.toInt(), 0xFFD3339A.toInt(),
        0xFFFFB31A.toInt(), 0xFF59C8FF.toInt(), 0xFFFFA98A.toInt(), 0xFF6A3FD1.toInt(),
    )
    private val accents = intArrayOf(
        0xFFFFFFFF.toInt(), 0xFF2B3A8F.toInt(), 0xFFFFE066.toInt(), 0xFF1F7A3A.toInt(),
        0xFFFFFFFF.toInt(), 0xFFFFE066.toInt(), 0xFFFFFFFF.toInt(), 0xFFFFFFFF.toInt(),
        0xFF2A2A3A.toInt(), 0xFFFFD23F.toInt(), 0xFF1E8F78.toInt(), 0xFFFFC2E6.toInt(),
        0xFFB5530A.toInt(), 0xFFFFFFFF.toInt(), 0xFFE0434F.toInt(), 0xFF7FF0C8.toInt(),
    )
    fun color(sp: Int) = colors[sp % 16]
    /** 0 round puffer, 1 oval, 2 tall disc, 3 long slim. */
    private fun shape(sp: Int) = intArrayOf(1, 2, 3, 0, 2, 1, 3, 1, 0, 2, 3, 0, 1, 3, 0, 2)[sp % 16]
    /** 0 plain, 1 stripes, 2 spots, 3 two-tone belly, 4 bold band. */
    private fun pattern(sp: Int) = intArrayOf(1, 3, 2, 0, 4, 1, 2, 3, 2, 1, 4, 3, 0, 1, 4, 2)[sp % 16]

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val s = strokePaint(Color.WHITE, 2f)
    private val body = Path()
    private val path = Path()
    private val oval = RectF()
    private val cache = HashMap<Long, Bitmap>()
    private val qp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }

    fun clearCache() { cache.values.forEach { it.recycle() }; cache.clear() }

    /** Fish centred at (x, y), [len] = body length in px. [tail] wiggle -1..1. */
    fun draw(c: Canvas, x: Float, y: Float, len: Float, sp: Int, faceRight: Boolean = true, tail: Float = 0f, hidden: Boolean = false, symbols: Boolean = false) {
        val frame = when { tail < -0.35f -> 0; tail > 0.35f -> 2; else -> 1 }
        val path = if (hidden) "fish/fish_${sp % 16}_ghost" else "fish/fish_${sp % 16}_$frame"
        if (Sprites.drawCentered(c, path, x, y, len * 1.62f, flip = !faceRight)) {
            if (symbols && !hidden) Palette.drawSymbol(c, sp % 14, x - (if (faceRight) len * 0.12f else -len * 0.12f), y + len * 0.04f, len * 0.09f)
            return
        }
        c.save()
        c.translate(x, y)
        c.scale((if (faceRight) 1f else -1f) * len / 100f, len / 100f)
        unit(c, sp, tail, hidden, symbols)
        c.restore()
    }

    /** Cached resting fish bitmap, centred. */
    fun bitmap(sp: Int, len: Int, faceRight: Boolean, hidden: Boolean, symbols: Boolean): Bitmap {
        val key = (sp.toLong() shl 32) or (len.toLong() shl 4) or ((if (faceRight) 1L else 0L) shl 1) or (if (hidden) 1L else 0L) or ((if (symbols) 1L else 0L) shl 2)
        cache[key]?.let { return it }
        val b = Bitmap.createBitmap((len * 1.25f).toInt().coerceAtLeast(4), (len * 1.05f).toInt().coerceAtLeast(4), Bitmap.Config.ARGB_8888)
        draw(Canvas(b), b.width / 2f, b.height / 2f, len.toFloat(), sp, faceRight, 0f, hidden, symbols)
        cache[key] = b
        return b
    }

    private fun unit(c: Canvas, sp: Int, tail: Float, hidden: Boolean, symbols: Boolean) {
        val base = if (hidden) 0xFF5F6B85.toInt() else color(sp)
        val acc = if (hidden) 0xFF8A94AC.toInt() else accents[sp % 16]
        val dark = Col.dark(base, 0.35f)
        val sh = shape(sp)
        val (hw, hh) = when (sh) { 0 -> 34f to 30f; 2 -> 30f to 36f; 3 -> 44f to 18f; else -> 38f to 24f }
        // tail
        c.save(); c.translate(-hw + 4f, 0f); c.rotate(tail * 14f)
        path.rewind()
        if (sh == 3) { path.moveTo(0f, 0f); path.lineTo(-22f, -16f); path.quadTo(-16f, 0f, -22f, 16f); path.close() }
        else { path.moveTo(2f, 0f); path.cubicTo(-14f, -6f, -22f, -22f, -26f, -20f); path.quadTo(-16f, 0f, -26f, 20f); path.cubicTo(-22f, 22f, -14f, 6f, 2f, 0f); path.close() }
        p.color = Color.WHITE; p.shader = LinearGradient(0f, 0f, -26f, 0f, base, dark, Shader.TileMode.CLAMP)
        c.drawPath(path, p); p.shader = null
        s.color = Col.alpha(dark, 0.7f); s.strokeWidth = 2.2f; c.drawPath(path, s)
        c.restore()
        // dorsal fin
        path.rewind()
        path.moveTo(-hw * 0.4f, -hh * 0.82f); path.quadTo(-hw * 0.05f, -hh * 1.55f, hw * 0.35f, -hh * 0.9f); path.close()
        p.color = Col.light(base, 0.1f); c.drawPath(path, p)
        s.color = Col.alpha(dark, 0.7f); c.drawPath(path, s)
        if (sh == 2) { // tall disc also has a long ventral fin
            path.rewind(); path.moveTo(-hw * 0.3f, hh * 0.8f); path.quadTo(-hw * 0.05f, hh * 1.5f, hw * 0.3f, hh * 0.85f); path.close()
            c.drawPath(path, p); c.drawPath(path, s)
        }
        // body
        body.rewind()
        oval.set(-hw, -hh, hw, hh)
        if (sh == 3) body.addRoundRect(oval, hh, hh, Path.Direction.CW) else body.addOval(oval, Path.Direction.CW)
        p.color = Color.WHITE
        p.shader = RadialGradient(-hw * 0.1f, -hh * 0.45f, hw * 1.25f, intArrayOf(Col.light(base, 0.45f), base, dark), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        c.drawPath(body, p); p.shader = null
        // pattern clipped to body
        c.save(); c.clipPath(body)
        when (pattern(sp)) {
            1 -> { p.color = Col.alpha(acc, 0.92f); for (k in 0 until 3) { val bx = -hw * 0.55f + k * hw * 0.5f; oval.set(bx - 4.5f, -hh * 1.2f, bx + 4.5f, hh * 1.2f); c.drawRoundRect(oval, 4f, 4f, p) } }
            2 -> { p.color = Col.alpha(acc, 0.9f); for ((dx, dy) in listOf(-0.4f to -0.3f, 0.05f to -0.45f, -0.1f to 0.2f, 0.35f to 0.05f, -0.55f to 0.35f)) c.drawCircle(hw * dx, hh * dy, hh * 0.16f, p) }
            3 -> { p.color = Col.alpha(acc, 0.85f); oval.set(-hw * 1.1f, hh * 0.15f, hw * 1.1f, hh * 1.6f); c.drawOval(oval, p) }
            4 -> { p.color = Col.alpha(acc, 0.9f); oval.set(-hw * 0.1f, -hh * 1.2f, hw * 0.18f, hh * 1.2f); c.drawRect(oval, p) }
        }
        c.restore()
        s.color = Col.alpha(dark, 0.75f); s.strokeWidth = 2.4f; c.drawPath(body, s)
        // gloss
        p.color = Col.alpha(Color.WHITE, 0.4f)
        oval.set(-hw * 0.5f, -hh * 0.78f, hw * 0.25f, -hh * 0.38f); c.drawOval(oval, p)
        // pectoral fin
        c.save(); c.translate(-hw * 0.05f, hh * 0.25f); c.rotate(20f + tail * 10f)
        oval.set(-10f, -5f, 6f, 6f); p.color = Col.alpha(Col.light(base, 0.3f), 0.9f); c.drawOval(oval, p)
        s.strokeWidth = 1.6f; c.drawOval(oval, s)
        c.restore()
        // eye
        val ex = hw * 0.48f; val ey = -hh * 0.18f; val er = if (sh == 3) 8f else 10f
        p.color = Color.WHITE; c.drawCircle(ex, ey, er, p)
        p.color = 0xFF1A1030.toInt(); c.drawCircle(ex + er * 0.18f, ey + er * 0.08f, er * 0.62f, p)
        p.color = Color.WHITE; c.drawCircle(ex + er * 0.38f, ey - er * 0.2f, er * 0.24f, p); c.drawCircle(ex - er * 0.05f, ey + er * 0.3f, er * 0.12f, p)
        // mouth + cheek
        s.color = Col.alpha(0xFF5A2030.toInt(), 0.8f); s.strokeWidth = 2f
        path.rewind(); path.moveTo(hw * 0.86f, hh * 0.18f); path.quadTo(hw * 0.78f, hh * 0.32f, hw * 0.68f, hh * 0.22f); c.drawPath(path, s)
        p.color = Col.alpha(0xFFFF7A9A.toInt(), if (hidden) 0f else 0.45f); c.drawCircle(hw * 0.5f, hh * 0.32f, 5f, p)
        if (hidden) { qp.textSize = 30f; c.drawText("?", -hw * 0.15f, 11f, qp) }
        else if (symbols) Palette.drawSymbol(c, sp % 14, -hw * 0.2f, 2f, 9f)
    }
}

/** 24 original market goods. Each fits a unit box; drawn centred, standing on y = +size/2. */
object GoodsPainter {
    const val TYPES = 24
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val s = strokePaint(Color.WHITE, 2f)
    private val path = Path()
    private val r = RectF()
    private val cache = HashMap<Long, Bitmap>()
    private val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }

    fun clearCache() { cache.values.forEach { it.recycle() }; cache.clear() }

    /** Main colour of a good (for particles). */
    fun color(t: Int) = intArrayOf(
        0xFFE8343F.toInt(), 0xFF9BCB3B.toInt(), 0xFFFFD93B.toInt(), 0xFFC81D3A.toInt(), 0xFFF0384D.toInt(), 0xFF8E4BD6.toInt(),
        0xFFFF8A1F.toInt(), 0xFFFF8FC6.toInt(), 0xFF8A5530.toInt(), 0xFFFFE0B8.toInt(), 0xFF3F8CFF.toInt(), 0xFFFF5FA8.toInt(),
        0xFFF2F6FA.toInt(), 0xFFFF9F1C.toInt(), 0xFF1FC2B4.toInt(), 0xFFB99BFF.toInt(), 0xFFE5484D.toInt(), 0xFFD93465.toInt(),
        0xFFD9A35B.toInt(), 0xFFFFC93C.toInt(), 0xFFFFF4E0.toInt(), 0xFFD8914A.toInt(), 0xFFF5B21A.toInt(), 0xFFFF7A1A.toInt(),
    )[t % TYPES]

    fun bitmap(t: Int, size: Int, dim: Float = 0f): Bitmap {
        val key = (t.toLong() shl 40) or (size.toLong() shl 8) or (dim * 100).toLong()
        cache[key]?.let { return it }
        val b = Bitmap.createBitmap(size.coerceAtLeast(4), size.coerceAtLeast(4), Bitmap.Config.ARGB_8888)
        val cv = Canvas(b)
        draw(cv, size / 2f, size / 2f, size.toFloat(), t)
        if (dim > 0f) { p.color = Col.alpha(0xFF1A1030.toInt(), dim); p.xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.SRC_ATOP); cv.drawRect(0f, 0f, size.toFloat(), size.toFloat(), p); p.xfermode = null }
        cache[key] = b
        return b
    }

    private fun shade(c: Canvas, pth: Path, base: Int, cx: Float, cy: Float, rad: Float) {
        p.color = Color.WHITE
        p.shader = RadialGradient(cx - rad * 0.35f, cy - rad * 0.4f, rad * 1.5f, intArrayOf(Col.light(base, 0.45f), base, Col.dark(base, 0.3f)), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        c.drawPath(pth, p); p.shader = null
        s.color = Col.dark(base, 0.45f); s.strokeWidth = rad * 0.07f; c.drawPath(pth, s)
    }

    private fun gloss(c: Canvas, x: Float, y: Float, w: Float, h: Float, a: Float = 0.55f) { p.color = Col.alpha(Color.WHITE, a); r.set(x - w / 2, y - h / 2, x + w / 2, y + h / 2); c.drawOval(r, p) }

    private fun leaf(c: Canvas, x: Float, y: Float, sz: Float, rot: Float) {
        c.save(); c.translate(x, y); c.rotate(rot)
        path.rewind(); path.moveTo(0f, 0f); path.quadTo(sz * 0.5f, -sz * 0.5f, sz, 0f); path.quadTo(sz * 0.5f, sz * 0.3f, 0f, 0f); path.close()
        shade(c, path, 0xFF4CAF50.toInt(), sz * 0.5f, 0f, sz * 0.5f)
        c.restore()
    }

    private fun label(c: Canvas, text: String, x: Float, y: Float, size: Float, color: Int) { tp.color = color; tp.textSize = size; c.drawText(text, x, y + size * 0.35f, tp) }

    /** Draws good [t] centred at (x, y) inside a box of [sz]. */
    fun draw(c: Canvas, x: Float, y: Float, sz: Float, t: Int) {
        if (Sprites.drawFit(c, "goods/good_${t % TYPES}", x, y + sz * 0.47f, sz * 0.96f)) return
        c.save(); c.translate(x, y)
        val u = sz / 100f
        c.scale(u, u)
        val col = color(t)
        when (t % TYPES) {
            0 -> { path.rewind(); path.addCircle(-10f, 8f, 30f, Path.Direction.CW); path.addCircle(10f, 8f, 30f, Path.Direction.CW); shade(c, path, col, 0f, 8f, 36f)
                s.color = 0xFF6B3A1A.toInt(); s.strokeWidth = 5f; c.drawLine(0f, -18f, 4f, -34f, s); leaf(c, 4f, -28f, 22f, -20f); gloss(c, -16f, -6f, 14f, 9f) }
            1 -> { path.rewind(); path.addCircle(0f, 18f, 28f, Path.Direction.CW); path.addCircle(0f, -10f, 17f, Path.Direction.CW); shade(c, path, col, 0f, 8f, 34f)
                s.color = 0xFF6B3A1A.toInt(); s.strokeWidth = 5f; c.drawLine(0f, -26f, 3f, -40f, s); leaf(c, 3f, -34f, 20f, -30f); gloss(c, -10f, 4f, 10f, 14f) }
            2 -> { r.set(-36f, -22f, 36f, 30f); path.rewind(); path.addOval(r, Path.Direction.CW); path.addCircle(-36f, 4f, 7f, Path.Direction.CW); path.addCircle(36f, 4f, 7f, Path.Direction.CW)
                shade(c, path, col, 0f, 4f, 36f); gloss(c, -12f, -8f, 20f, 9f) }
            3 -> { s.color = 0xFF3E7D2A.toInt(); s.strokeWidth = 4f; path.rewind(); path.moveTo(-16f, 18f); path.quadTo(-10f, -20f, 6f, -38f); path.moveTo(16f, 20f); path.quadTo(14f, -12f, 6f, -38f); c.drawPath(path, s)
                leaf(c, 6f, -38f, 22f, 10f)
                for (cx in floatArrayOf(-18f, 18f)) { path.rewind(); path.addCircle(cx, 24f, 18f, Path.Direction.CW); shade(c, path, col, cx, 24f, 18f); gloss(c, cx - 6f, 18f, 7f, 5f) } }
            4 -> { path.rewind(); path.moveTo(0f, 42f); path.cubicTo(-40f, 10f, -36f, -26f, 0f, -24f); path.cubicTo(36f, -26f, 40f, 10f, 0f, 42f); path.close(); shade(c, path, col, 0f, 6f, 36f)
                p.color = 0xFFFFE9A8.toInt(); for ((sx, sy) in listOf(-14f to -6f, 8f to -10f, -4f to 10f, 14f to 6f, -12f to 22f, 6f to 26f)) { r.set(sx - 2.5f, sy - 3.5f, sx + 2.5f, sy + 3.5f); c.drawOval(r, p) }
                for (k in -1..1) leaf(c, k * 8f, -26f, 16f, -90f + k * 35f) }
            5 -> { s.color = 0xFF6B3A1A.toInt(); s.strokeWidth = 4f; c.drawLine(0f, -34f, 2f, -44f, s)
                val pts = listOf(-14f to -24f, 0f to -26f, 14f to -24f, -20f to -6f, -6f to -8f, 8f to -8f, 20f to -6f, -12f to 10f, 2f to 10f, 14f to 10f, -6f to 26f, 8f to 26f, 0f to 40f)
                for ((px, py) in pts) { path.rewind(); path.addCircle(px, py, 10f, Path.Direction.CW); shade(c, path, col, px, py, 10f); gloss(c, px - 3f, py - 3f, 4f, 3f, 0.6f) } }
            6 -> { path.rewind(); path.moveTo(-16f, -22f); path.quadTo(0f, -28f, 16f, -22f); path.lineTo(2f, 44f); path.quadTo(0f, 46f, -2f, 44f); path.close(); shade(c, path, col, 0f, 0f, 30f)
                s.color = Col.dark(col, 0.3f); s.strokeWidth = 2.5f; for (yy in floatArrayOf(-6f, 8f, 22f)) c.drawLine(-9f + (yy + 6) * 0.12f, yy, 0f, yy + 3f, s)
                for (k in -1..1) leaf(c, k * 6f, -24f, 22f, -90f + k * 28f) }
            7 -> { path.rewind(); path.moveTo(-26f, 6f); path.lineTo(26f, 6f); path.lineTo(20f, 42f); path.lineTo(-20f, 42f); path.close(); shade(c, path, 0xFFF2C38A.toInt(), 0f, 24f, 26f)
                s.color = 0xFFC9925B.toInt(); s.strokeWidth = 2.5f; for (k in -2..2) c.drawLine(k * 8f, 8f, k * 6f, 40f, s)
                path.rewind(); path.addCircle(-14f, 0f, 16f, Path.Direction.CW); path.addCircle(14f, 0f, 16f, Path.Direction.CW); path.addCircle(0f, -16f, 18f, Path.Direction.CW); shade(c, path, col, 0f, -6f, 30f)
                p.color = 0xFFE8343F.toInt(); c.drawCircle(0f, -34f, 8f, p); gloss(c, -6f, -22f, 10f, 6f) }
            8 -> { path.rewind(); path.addCircle(0f, 6f, 38f, Path.Direction.CW); shade(c, path, 0xFFE0A86A.toInt(), 0f, 6f, 38f)
                path.rewind(); path.addCircle(0f, 4f, 32f, Path.Direction.CW); shade(c, path, col, 0f, 4f, 32f)
                p.color = 0xFF3A2010.toInt(); c.drawCircle(0f, 6f, 11f, p)
                val sc = intArrayOf(0xFFFF6FB5.toInt(), 0xFFFFE066.toInt(), 0xFF4CC9F0.toInt(), Color.WHITE)
                for (k in 0 until 10) { val a = k * 0.63f; s.color = sc[k % 4]; s.strokeWidth = 3.5f; val rr = 22f; c.drawLine(cos(a) * rr, 4f + sin(a) * rr, cos(a) * rr + 4f, 4f + sin(a) * rr + 3f, s) } }
            9 -> { path.rewind(); path.moveTo(-20f, 0f); path.lineTo(20f, 0f); path.lineTo(0f, 46f); path.close(); shade(c, path, 0xFFE8B070.toInt(), 0f, 18f, 22f)
                s.color = 0xFFB57F4B.toInt(); s.strokeWidth = 2f; c.drawLine(-12f, 6f, 6f, 30f, s); c.drawLine(12f, 6f, -6f, 30f, s)
                path.rewind(); path.addCircle(0f, -14f, 22f, Path.Direction.CW); path.addCircle(-14f, -2f, 10f, Path.Direction.CW); path.addCircle(14f, -2f, 10f, Path.Direction.CW); shade(c, path, 0xFF8FE3FF.toInt(), 0f, -10f, 26f)
                gloss(c, -8f, -22f, 10f, 6f) }
            10 -> { r.set(-22f, -16f, 22f, 16f); path.rewind(); path.addOval(r, Path.Direction.CW)
                path.moveTo(-20f, 0f); path.lineTo(-42f, -16f); path.lineTo(-38f, 0f); path.lineTo(-42f, 16f); path.close()
                path.moveTo(20f, 0f); path.lineTo(42f, -16f); path.lineTo(38f, 0f); path.lineTo(42f, 16f); path.close()
                shade(c, path, col, 0f, 0f, 30f); p.color = Col.alpha(Color.WHITE, 0.85f); for (k in -1..1) { r.set(k * 12f - 3f, -14f, k * 12f + 3f, 14f); c.drawRoundRect(r, 3f, 3f, p) }; gloss(c, -8f, -8f, 12f, 5f) }
            11 -> { s.color = 0xFFF5E6D3.toInt(); s.strokeWidth = 6f; c.drawLine(0f, 10f, 0f, 46f, s)
                path.rewind(); path.addCircle(0f, -8f, 28f, Path.Direction.CW); shade(c, path, col, 0f, -8f, 28f)
                s.color = Color.WHITE; s.strokeWidth = 5f; path.rewind(); var a = 0f; path.moveTo(0f, -8f)
                while (a < 12f) { val rr = a * 2.1f; path.lineTo(cos(a) * rr, -8f + sin(a) * rr); a += 0.2f }; c.drawPath(path, s) }
            12 -> { path.rewind(); path.moveTo(-22f, -16f); path.lineTo(0f, -38f); path.lineTo(22f, -16f); path.lineTo(22f, 44f); path.lineTo(-22f, 44f); path.close(); shade(c, path, col, 0f, 6f, 34f)
                p.color = 0xFF3F7BFF.toInt(); r.set(-22f, 2f, 22f, 26f); c.drawRect(r, p); label(c, "MILK", 0f, 14f, 13f, Color.WHITE)
                p.color = 0xFF3F7BFF.toInt(); r.set(-6f, -46f, 6f, -36f); c.drawRect(r, p) }
            13 -> { r.set(-22f, -28f, 22f, 44f); path.rewind(); path.addRoundRect(r, 6f, 6f, Path.Direction.CW); shade(c, path, col, 0f, 8f, 34f)
                p.color = 0xFFFFE9A8.toInt(); c.drawCircle(0f, 12f, 13f, p); p.color = 0xFFFF8A1F.toInt(); c.drawCircle(0f, 12f, 9f, p)
                s.color = 0xFFF5F5F5.toInt(); s.strokeWidth = 4f; c.drawLine(10f, -28f, 18f, -46f, s); gloss(c, -12f, -14f, 6f, 16f, 0.45f) }
            14 -> { r.set(-22f, -34f, 22f, 44f); path.rewind(); path.addRoundRect(r, 10f, 10f, Path.Direction.CW); shade(c, path, col, 0f, 4f, 36f)
                p.color = 0xFFDDE6EE.toInt(); r.set(-20f, -38f, 20f, -30f); c.drawRoundRect(r, 4f, 4f, p); r.set(-20f, 40f, 20f, 47f); c.drawRoundRect(r, 3f, 3f, p)
                p.color = Col.alpha(Color.WHITE, 0.9f); r.set(-22f, -2f, 22f, 16f); c.drawRect(r, p); label(c, "FIZZ", 0f, 7f, 12f, col); gloss(c, -12f, -16f, 6f, 20f, 0.5f) }
            15 -> { path.rewind(); r.set(-30f, -16f, 30f, 38f); path.addOval(r, Path.Direction.CW); shade(c, path, col, 0f, 10f, 34f)
                s.color = Col.dark(col, 0.2f); s.strokeWidth = 7f; path.rewind(); path.moveTo(26f, 0f); path.quadTo(46f, 4f, 30f, 26f); c.drawPath(path, s)
                path.rewind(); path.moveTo(-26f, 8f); path.lineTo(-48f, -10f); path.lineTo(-42f, -14f); path.lineTo(-22f, 0f); path.close(); shade(c, path, col, -36f, -4f, 14f)
                r.set(-18f, -24f, 18f, -12f); path.rewind(); path.addOval(r, Path.Direction.CW); shade(c, path, Col.light(col, 0.2f), 0f, -18f, 18f); p.color = Col.dark(col, 0.3f); c.drawCircle(0f, -26f, 5f, p); gloss(c, -12f, 2f, 10f, 14f) }
            16 -> { r.set(-26f, -22f, 22f, 40f); path.rewind(); path.addRoundRect(r, 8f, 8f, Path.Direction.CW); shade(c, path, col, -2f, 10f, 32f)
                s.color = Col.dark(col, 0.15f); s.strokeWidth = 8f; r.set(12f, -8f, 40f, 24f); c.drawArc(r, -90f, 180f, false, s)
                p.color = 0xFFFFFFFF.toInt(); c.drawCircle(-2f, 10f, 9f, p); p.color = col; Palette.heart(path.apply { rewind() }, -2f, 10f, 6f); c.drawPath(path, p) }
            17 -> { r.set(-24f, -14f, 24f, 42f); path.rewind(); path.addRoundRect(r, 8f, 8f, Path.Direction.CW); shade(c, path, col, 0f, 14f, 30f)
                p.color = 0xFFFFF4E0.toInt(); r.set(-26f, -28f, 26f, -12f); c.drawRoundRect(r, 4f, 4f, p)
                p.color = 0xFFE8343F.toInt(); for (k in -2..2) c.drawCircle(k * 10f, -20f, 3f, p)
                p.color = Col.alpha(Color.WHITE, 0.85f); r.set(-16f, 4f, 16f, 26f); c.drawRoundRect(r, 4f, 4f, p); label(c, "JAM", 0f, 15f, 11f, col) }
            18 -> { path.rewind(); path.addCircle(0f, 6f, 36f, Path.Direction.CW); shade(c, path, col, 0f, 6f, 36f)
                p.color = 0xFF4A2A14.toInt(); for ((cx, cy) in listOf(-14f to -6f, 10f to -12f, -2f to 12f, 16f to 14f, -18f to 18f, 4f to -22f)) c.drawCircle(cx, cy, 5f, p) }
            19 -> { path.rewind(); path.moveTo(-36f, 36f); path.lineTo(36f, 36f); path.lineTo(36f, 4f); path.lineTo(-30f, -22f); path.close(); shade(c, path, col, 0f, 14f, 36f)
                p.color = 0xFFE8A51A.toInt(); for ((cx, cy, rr) in listOf(Triple(-8f, 16f, 6f), Triple(14f, 24f, 5f), Triple(20f, 8f, 4f), Triple(-22f, 26f, 4f))) c.drawCircle(cx, cy, rr, p) }
            20 -> { r.set(-26f, -36f, 26f, 40f); path.rewind(); path.addOval(r, Path.Direction.CW); shade(c, path, col, 0f, 2f, 38f); gloss(c, -10f, -16f, 12f, 18f, 0.7f) }
            21 -> { path.rewind(); path.moveTo(-38f, 36f); path.lineTo(38f, 36f); path.lineTo(38f, 0f); path.cubicTo(38f, -32f, -38f, -32f, -38f, 0f); path.close(); shade(c, path, col, 0f, 6f, 38f)
                s.color = Col.light(col, 0.4f); s.strokeWidth = 4f; for (k in -1..1) c.drawLine(k * 18f - 6f, -12f, k * 18f + 6f, -2f, s) }
            22 -> { path.rewind(); r.set(-32f, -16f, 32f, 44f); path.addRoundRect(r, 26f, 26f, Path.Direction.CW); shade(c, path, col, 0f, 14f, 34f)
                p.color = 0xFFC98A1A.toInt(); r.set(-28f, -24f, 28f, -12f); c.drawRoundRect(r, 6f, 6f, p)
                path.rewind(); path.moveTo(-28f, -14f); path.quadTo(-20f, 4f, -12f, -14f); path.quadTo(-2f, 10f, 8f, -14f); path.lineTo(-28f, -14f); p.color = 0xFFFFD23F.toInt(); c.drawPath(path, p)
                label(c, "HONEY", 0f, 22f, 10f, 0xFF7A4A0A.toInt()) }
            23 -> { path.rewind(); for (k in -1..1) { r.set(k * 20f - 22f, -18f, k * 20f + 22f, 40f); path.addOval(r, Path.Direction.CW) }; shade(c, path, col, 0f, 12f, 40f)
                s.color = Col.dark(col, 0.25f); s.strokeWidth = 2.5f; for (k in -1..1) c.drawLine(k * 13f, -14f, k * 13f, 36f, s)
                p.color = 0xFF5A7A2A.toInt(); r.set(-4f, -32f, 4f, -14f); c.drawRoundRect(r, 3f, 3f, p); leaf(c, 2f, -26f, 18f, -20f) }
        }
        c.restore()
    }
}

/** Glossy gumball candies for Candy Loop. */
object CandyPainter {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF6E6688.toInt(); textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }

    fun ball(c: Canvas, x: Float, y: Float, r: Float, color: Int, hidden: Boolean = false, variant: Int = -1) {
        val idx = Palette.base.indexOf(color)
        if (idx >= 0 || hidden) {
            val v = if (variant >= 0) variant % 3 else (idx and 0x7fffffff) % 3
            val path = if (hidden) "candy/candy_hidden" else "candy/candy_${idx}_$v"
            val sz = (r * 2.3f).toInt()
            val b = Sprites.scaled(path, sz.coerceAtLeast(4))
            if (b != null) { c.drawBitmap(b, x - b.width / 2f, y - b.height / 2f, null); return }
        }
        val base = if (hidden) 0xFFE6E2F0.toInt() else color
        p.color = Color.WHITE
        p.shader = RadialGradient(x - r * 0.35f, y - r * 0.4f, r * 1.4f, intArrayOf(Col.light(base, 0.55f), base, Col.dark(base, 0.3f)), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        c.drawCircle(x, y, r, p); p.shader = null
        p.color = Col.alpha(Color.WHITE, 0.75f); c.drawCircle(x - r * 0.35f, y - r * 0.38f, r * 0.24f, p)
        if (hidden) { tp.textSize = r * 1.2f; c.drawText("?", x, y + r * 0.42f, tp) }
    }

    /** A horizontal row of candies representing one unit inside a jar. */
    fun row(c: Canvas, cx: Float, cy: Float, width: Float, color: Int, hidden: Boolean, symbols: Boolean, stagger: Boolean) {
        val n = 3
        val r = width / (n * 2f) * 0.98f
        for (k in 0 until n) {
            val x = cx - width / 2 + r + k * r * 2 + (if (stagger) r * 0.15f else -r * 0.15f)
            ball(c, x, cy, r, color, hidden, k)
        }
        if (symbols && !hidden) Palette.drawSymbol(c, Palette.base.indexOf(color).coerceAtLeast(0), cx, cy, r * 0.42f)
    }

    @Suppress("unused") private fun keep() = PI + sin(0.0) + cos(0.0)
}
