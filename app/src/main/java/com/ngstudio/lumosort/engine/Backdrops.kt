package com.ngstudio.lumosort.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import com.ngstudio.core.World
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Procedural, resolution-independent scenery for every world.
 * Rendered once into a bitmap per level; animated layers are drawn by the scenes.
 */
object Backdrops {

    /** Palette per (world variant, chapter): top, middle, bottom, accent, glow. */
    private class Pal(val top: Int, val mid: Int, val bottom: Int, val accent: Int, val glow: Int)

    private fun c(s: Long) = s.toInt()

    private val water = arrayOf(
        arrayOf( // Lagoon Lab
            Pal(c(0xFF0B3A5C), c(0xFF0E5E72), c(0xFF06283D), c(0xFF2EC4B6), c(0xFF8FF7E8)),
            Pal(c(0xFF14315E), c(0xFF1B4C82), c(0xFF0A1A38), c(0xFF4CC9F0), c(0xFFB0E8FF)),
            Pal(c(0xFF2A1C5E), c(0xFF34418A), c(0xFF120C30), c(0xFF8E5CFF), c(0xFFD4C2FF)),
            Pal(c(0xFF0B4A3E), c(0xFF0E6E5A), c(0xFF05281F), c(0xFF5EE6A8), c(0xFFC4FFE6)),
        ),
        arrayOf( // Midnight Reef
            Pal(c(0xFF0A0F2E), c(0xFF151A4A), c(0xFF05071A), c(0xFF6B5CFF), c(0xFF9AF3FF)),
            Pal(c(0xFF120A2E), c(0xFF2A1458), c(0xFF07031A), c(0xFFB3368C), c(0xFFFFB3E6)),
            Pal(c(0xFF04192B), c(0xFF0A2F4A), c(0xFF020B14), c(0xFF1ED6E0), c(0xFFA6FFF9)),
            Pal(c(0xFF0F0A24), c(0xFF201A48), c(0xFF06041A), c(0xFF9B59FF), c(0xFFE0C9FF)),
        ),
        arrayOf( // Aurora Ice
            Pal(c(0xFF0E2A4A), c(0xFF1F5C7E), c(0xFF0A1C33), c(0xFF7CF5D9), c(0xFFE8FFFB)),
            Pal(c(0xFF1A2350), c(0xFF35508C), c(0xFF0D1330), c(0xFFB18CFF), c(0xFFF2E8FF)),
            Pal(c(0xFF103446), c(0xFF2C7590), c(0xFF0A2130), c(0xFF9CF0FF), c(0xFFFFFFFF)),
            Pal(c(0xFF221A44), c(0xFF4A3F86), c(0xFF120D28), c(0xFF6EF5B0), c(0xFFEAFFF3)),
        ),
    )

    private val bird = arrayOf(
        arrayOf( // Dawn Meadow: dawn, day, sunset, dusk
            Pal(c(0xFF6EC6FF), c(0xFFFFD6B8), c(0xFF7BC67B), c(0xFF4E9F5B), c(0xFFFFF1C2)),
            Pal(c(0xFF4FB3F6), c(0xFFBFE7FF), c(0xFF6CC56E), c(0xFF3F9150), c(0xFFFFFFFF)),
            Pal(c(0xFF7D5BD6), c(0xFFFF9F7A), c(0xFF8A9E52), c(0xFF5E7A3A), c(0xFFFFD08A)),
            Pal(c(0xFF2C2F6E), c(0xFF8A5CA8), c(0xFF3F5E58), c(0xFF2B4A44), c(0xFFFFC6E6)),
        ),
        arrayOf( // Cherry Blossom
            Pal(c(0xFFFFB6D5), c(0xFFFFE3EE), c(0xFF9ED39A), c(0xFFE989B5), c(0xFFFFF4FA)),
            Pal(c(0xFFFF9EC7), c(0xFFFFD1E3), c(0xFF8FC98B), c(0xFFD9739F), c(0xFFFFFFFF)),
            Pal(c(0xFFB57BD9), c(0xFFFFB3C8), c(0xFF7FA77B), c(0xFFC4639A), c(0xFFFFE1F0)),
            Pal(c(0xFF4B3A7A), c(0xFFB27BB4), c(0xFF4E6E64), c(0xFF9A4F87), c(0xFFFFD6EE)),
        ),
        arrayOf( // Snowy Pines
            Pal(c(0xFF8CC9F2), c(0xFFE4F3FF), c(0xFFF4FAFF), c(0xFF2F6E5E), c(0xFFFFFFFF)),
            Pal(c(0xFF6FB2E8), c(0xFFD4ECFF), c(0xFFEAF5FF), c(0xFF2A5E52), c(0xFFFFFFFF)),
            Pal(c(0xFF8F7BD6), c(0xFFFFC9C2), c(0xFFF3ECFA), c(0xFF34564E), c(0xFFFFE4D6)),
            Pal(c(0xFF233B6E), c(0xFF5F7CB8), c(0xFFC8D6F0), c(0xFF1F3B36), c(0xFFDCE8FF)),
        ),
    )

    private val nut = arrayOf(
        arrayOf( // Teal Workshop
            Pal(c(0xFF123844), c(0xFF1C5563), c(0xFF0B232B), c(0xFFFFC23D), c(0xFFFFE6A6)),
            Pal(c(0xFF1A2F4A), c(0xFF27486A), c(0xFF0D1828), c(0xFFFF8C1A), c(0xFFFFD9A6)),
            Pal(c(0xFF20304A), c(0xFF384F72), c(0xFF101828), c(0xFF4CC9F0), c(0xFFCDEFFF)),
            Pal(c(0xFF143A30), c(0xFF22594A), c(0xFF0A221C), c(0xFFB5E61D), c(0xFFEFFFC2)),
        ),
        arrayOf( // Copper Forge
            Pal(c(0xFF3A1E12), c(0xFF6A3A22), c(0xFF1E0E08), c(0xFFFF8C1A), c(0xFFFFC98A)),
            Pal(c(0xFF3A1A24), c(0xFF6A2E3C), c(0xFF1E0A10), c(0xFFFF6B6B), c(0xFFFFC2C2)),
            Pal(c(0xFF2E2414), c(0xFF5C4A26), c(0xFF17110A), c(0xFFFFD23F), c(0xFFFFF0B3)),
            Pal(c(0xFF2A1A30), c(0xFF4E3058), c(0xFF140A18), c(0xFFFF6EC7), c(0xFFFFD1EE)),
        ),
    )

    private val rope = arrayOf(
        arrayOf( // Sunset Harbor
            Pal(c(0xFF5B3DA8), c(0xFFFF8E6E), c(0xFF2C3F7A), c(0xFFFFC23D), c(0xFFFFE2A8)),
            Pal(c(0xFF3D6FD0), c(0xFFFFC28A), c(0xFF1F5A8C), c(0xFFFFE066), c(0xFFFFF3C4)),
            Pal(c(0xFF7A2D78), c(0xFFFF6F61), c(0xFF3A2860), c(0xFFFF9E3D), c(0xFFFFD0A0)),
            Pal(c(0xFF2A2468), c(0xFFC0569A), c(0xFF1A1F4E), c(0xFFFF7AB8), c(0xFFFFC6E0)),
        ),
        arrayOf( // Moonlit Pier
            Pal(c(0xFF0D1638), c(0xFF27306E), c(0xFF0A1230), c(0xFFDCE6FF), c(0xFFFFFFFF)),
            Pal(c(0xFF14102E), c(0xFF3A2A6A), c(0xFF0C0A24), c(0xFFFFE9A8), c(0xFFFFF6D6)),
            Pal(c(0xFF0A1E30), c(0xFF1C4560), c(0xFF061420), c(0xFFA8F0FF), c(0xFFE8FDFF)),
            Pal(c(0xFF1A0E2E), c(0xFF46286A), c(0xFF100820), c(0xFFFFB3E6), c(0xFFFFE6F6)),
        ),
    )

    private val candy = arrayOf(
        arrayOf( // Candy Factory
            Pal(c(0xFFFFC6E0), c(0xFFE7B8FF), c(0xFFB28DFF), c(0xFFFF6FB5), c(0xFFFFFFFF)),
            Pal(c(0xFFC2F0FF), c(0xFFB8D4FF), c(0xFF8EA8FF), c(0xFF3FA7FF), c(0xFFFFFFFF)),
            Pal(c(0xFFFFE3B0), c(0xFFFFC2A8), c(0xFFFF9A8A), c(0xFFFF7A1A), c(0xFFFFFFFF)),
            Pal(c(0xFFD2F7C8), c(0xFFB8EFD8), c(0xFF7FD8C0), c(0xFF22B573), c(0xFFFFFFFF)),
        ),
        arrayOf( // Midnight Sweets
            Pal(c(0xFF3A1F6E), c(0xFF5B2E8C), c(0xFF22114A), c(0xFFFF6FB5), c(0xFFFFC6E6)),
            Pal(c(0xFF1F2A6E), c(0xFF33428C), c(0xFF10184A), c(0xFF4CC9F0), c(0xFFC8F0FF)),
            Pal(c(0xFF4A1F4A), c(0xFF7A2E6A), c(0xFF2A0F2A), c(0xFFFFB31A), c(0xFFFFE6A6)),
            Pal(c(0xFF1F4A4A), c(0xFF2E6A6A), c(0xFF0F2A2A), c(0xFF7FF0C8), c(0xFFD8FFF2)),
        ),
    )

    private val market = arrayOf(
        arrayOf( // Lantern Market
            Pal(c(0xFF1C1440), c(0xFF4A2458), c(0xFFB0552E), c(0xFFFFB347), c(0xFFFFE2A8)),
            Pal(c(0xFF141C40), c(0xFF2E3A6E), c(0xFF8A4A3E), c(0xFFFF8F5A), c(0xFFFFD6B0)),
            Pal(c(0xFF22143A), c(0xFF5A2A5A), c(0xFFC0603A), c(0xFFFFC94D), c(0xFFFFF0B0)),
            Pal(c(0xFF0F1A30), c(0xFF27406A), c(0xFF6A4A6A), c(0xFF9AE0FF), c(0xFFE0F6FF)),
        ),
        arrayOf( // Festival Night
            Pal(c(0xFF2A0F2A), c(0xFF6A1F4A), c(0xFFD0445A), c(0xFFFFE066), c(0xFFFFF4C2)),
            Pal(c(0xFF0F2A2A), c(0xFF1F5A5A), c(0xFF3A8A6A), c(0xFFFFB347), c(0xFFFFE2A8)),
            Pal(c(0xFF1A0F3A), c(0xFF3A1F7A), c(0xFF7A3AAA), c(0xFFFF8FD0), c(0xFFFFD6F0)),
            Pal(c(0xFF2A1A0F), c(0xFF5A3A1F), c(0xFFAA6A2A), c(0xFFFFD23F), c(0xFFFFF0B0)),
        ),
    )

    private val reef = arrayOf(
        arrayOf( // Coral Lagoon
            Pal(c(0xFF3FD6E0), c(0xFF1E9FC8), c(0xFF0B4A7A), c(0xFFFF7A8A), c(0xFFE8FFFF)),
            Pal(c(0xFF5CE0C0), c(0xFF22A8A0), c(0xFF0B5A6A), c(0xFFFFB347), c(0xFFF0FFF8)),
            Pal(c(0xFF6AB8FF), c(0xFF3A7AD8), c(0xFF15307A), c(0xFFFF8FD0), c(0xFFE8F2FF)),
            Pal(c(0xFF2AC8B0), c(0xFF168C8A), c(0xFF0A3A4A), c(0xFFFFE066), c(0xFFE8FFF6)),
        ),
        arrayOf( // Twilight Deep
            Pal(c(0xFF1E4A8A), c(0xFF15306A), c(0xFF060F2A), c(0xFF8E5CFF), c(0xFFB8E8FF)),
            Pal(c(0xFF2A3A8A), c(0xFF1F2466), c(0xFF0A0A2A), c(0xFFFF6FB5), c(0xFFFFD6F0)),
            Pal(c(0xFF1A5A7A), c(0xFF0F3A5A), c(0xFF041A2A), c(0xFF7FF0C8), c(0xFFD8FFF2)),
            Pal(c(0xFF2A2A6A), c(0xFF1A1A4A), c(0xFF08082A), c(0xFFFFB347), c(0xFFFFE6C2)),
        ),
    )

    private fun pal(world: World, variant: Int, chapter: Int): Pal {
        val set = when (world) {
            World.WATER -> water; World.BIRD -> bird; World.NUT -> nut; World.ROPE -> rope
            World.LOOP -> candy; World.GOODS -> market; World.REEF -> reef
        }
        val v = set[variant.coerceIn(0, set.size - 1)]
        return v[chapter.mod(v.size)]
    }

    fun accent(world: World, variant: Int, chapter: Int) = pal(world, variant, chapter).accent
    fun fallback(world: World, variant: Int, chapter: Int) = pal(world, variant, chapter).let { Col.mix(it.top, it.mid, 0.5f) }
    fun glow(world: World, variant: Int, chapter: Int) = pal(world, variant, chapter).glow

    fun render(world: World, variant: Int, chapter: Int, w: Int, h: Int, dp: Float): Bitmap {
        val bmp = Bitmap.createBitmap(w.coerceAtLeast(1), h.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        val p = pal(world, variant, chapter)
        val rnd = Random(world.ordinal * 1000 + variant * 100 + chapter)
        when (world) {
            World.WATER -> drawWater(cv, w.toFloat(), h.toFloat(), dp, p, variant, rnd)
            World.BIRD -> drawMeadow(cv, w.toFloat(), h.toFloat(), dp, p, variant, rnd)
            World.NUT -> drawWorkshop(cv, w.toFloat(), h.toFloat(), dp, p, variant, rnd)
            World.ROPE -> drawHarbor(cv, w.toFloat(), h.toFloat(), dp, p, variant, rnd)
            World.LOOP -> drawCandy(cv, w.toFloat(), h.toFloat(), dp, p, variant, rnd)
            World.GOODS -> drawMarket(cv, w.toFloat(), h.toFloat(), dp, p, variant, rnd)
            World.REEF -> drawReef(cv, w.toFloat(), h.toFloat(), dp, p, variant, rnd)
        }
        return bmp
    }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    private fun vgrad(c: Canvas, w: Float, h: Float, vararg stops: Pair<Float, Int>) {
        paint.color = Color.WHITE; paint.shader = LinearGradient(0f, 0f, 0f, h, stops.map { it.second }.toIntArray(), stops.map { it.first }.toFloatArray(), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, paint)
        paint.shader = null
    }

    private fun glowAt(c: Canvas, x: Float, y: Float, r: Float, color: Int, a: Float) {
        paint.color = Color.WHITE; paint.shader = RadialGradient(x, y, r, intArrayOf(Col.alpha(color, a), Col.alpha(color, a * 0.35f), Col.alpha(color, 0f)), floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
        c.drawCircle(x, y, r, paint)
        paint.shader = null
    }

    private fun bokeh(c: Canvas, w: Float, h: Float, dp: Float, color: Int, n: Int, rnd: Random, yMax: Float = 1f) {
        repeat(n) {
            val x = rnd.nextFloat() * w; val y = rnd.nextFloat() * h * yMax
            val r = (6 + rnd.nextFloat() * 26) * dp
            glowAt(c, x, y, r, color, 0.08f + rnd.nextFloat() * 0.1f)
        }
    }

    private fun drawWater(c: Canvas, w: Float, h: Float, dp: Float, p: Pal, variant: Int, rnd: Random) {
        vgrad(c, w, h, 0f to Col.light(p.top, 0.08f), 0.45f to p.mid, 1f to p.bottom)
        glowAt(c, w * 0.5f, -h * 0.05f, h * 0.55f, p.glow, 0.35f)
        // light rays
        val path = Path()
        for (i in 0 until 6) {
            val x0 = w * (0.1f + i * 0.17f) + rnd.nextFloat() * 20 * dp
            val spread = w * (0.06f + rnd.nextFloat() * 0.06f)
            path.rewind()
            path.moveTo(x0 - spread * 0.3f, 0f); path.lineTo(x0 + spread * 0.3f, 0f)
            path.lineTo(x0 + spread * 1.6f + w * 0.1f, h * 0.85f); path.lineTo(x0 - spread * 1.2f + w * 0.1f, h * 0.85f); path.close()
            paint.color = Color.WHITE; paint.shader = LinearGradient(0f, 0f, 0f, h * 0.85f, Col.alpha(p.glow, 0.13f), Col.alpha(p.glow, 0f), Shader.TileMode.CLAMP)
            c.drawPath(path, paint)
        }
        paint.shader = null
        if (variant == 2) aurora(c, w, h, dp, p, rnd)
        bokeh(c, w, h, dp, p.glow, 18, rnd, 0.8f)
        // seabed rocks and kelp silhouettes
        val floorY = h * 0.9f
        paint.color = Col.dark(p.bottom, 0.2f)
        path.rewind(); path.moveTo(0f, h)
        var x = 0f
        path.lineTo(0f, floorY)
        while (x < w) {
            val nx = x + (30 + rnd.nextFloat() * 60) * dp
            path.quadTo((x + nx) / 2, floorY - (10 + rnd.nextFloat() * 40) * dp, nx, floorY + rnd.nextFloat() * 12 * dp)
            x = nx
        }
        path.lineTo(w, h); path.close()
        c.drawPath(path, paint)
        val kelp = strokePaint(Col.alpha(Col.mix(p.bottom, p.accent, 0.25f), 0.55f), 7 * dp)
        repeat(7) {
            val kx = rnd.nextFloat() * w
            val kh = h * (0.1f + rnd.nextFloat() * 0.18f)
            path.rewind(); path.moveTo(kx, h)
            path.cubicTo(kx - 20 * dp, h - kh * 0.3f, kx + 24 * dp, h - kh * 0.6f, kx + rnd.nextFloat() * 20 * dp - 10 * dp, h - kh)
            kelp.strokeWidth = (4 + rnd.nextFloat() * 6) * dp
            c.drawPath(path, kelp)
        }
        if (variant == 1) { // bioluminescent dots
            repeat(60) { glowAt(c, rnd.nextFloat() * w, rnd.nextFloat() * h, (2 + rnd.nextFloat() * 4) * dp, p.accent, 0.8f) }
        }
        vignette(c, w, h)
    }

    private fun aurora(c: Canvas, w: Float, h: Float, dp: Float, p: Pal, rnd: Random) {
        val path = Path()
        for (band in 0 until 3) {
            path.rewind()
            val y0 = h * (0.08f + band * 0.07f)
            path.moveTo(0f, y0)
            var x = 0f
            while (x <= w) { path.lineTo(x, y0 + sin(x / w * 6.28f * 1.3f + band) * 30 * dp); x += 12 * dp }
            path.lineTo(w, y0 + 90 * dp); path.lineTo(0f, y0 + 90 * dp); path.close()
            paint.color = Color.WHITE; paint.shader = LinearGradient(0f, y0, 0f, y0 + 90 * dp, Col.alpha(p.accent, 0.28f), Col.alpha(p.accent, 0f), Shader.TileMode.CLAMP)
            c.drawPath(path, paint)
        }
        paint.shader = null
        repeat(rnd.nextInt(40, 70)) { glowAt(c, rnd.nextFloat() * w, rnd.nextFloat() * h * 0.4f, 2 * dp, Color.WHITE, 0.7f) }
    }

    private fun hills(c: Canvas, w: Float, h: Float, baseY: Float, amp: Float, color: Int, rnd: Random, waves: Int) {
        val path = Path()
        path.moveTo(0f, h); path.lineTo(0f, baseY)
        val seg = w / waves
        for (i in 0 until waves) {
            val x0 = i * seg
            path.quadTo(x0 + seg / 2, baseY - amp * (0.5f + rnd.nextFloat()), x0 + seg, baseY + (rnd.nextFloat() - 0.5f) * amp * 0.4f)
        }
        path.lineTo(w, h); path.close()
        paint.color = color
        c.drawPath(path, paint)
    }

    private fun cloud(c: Canvas, x: Float, y: Float, s: Float, color: Int) {
        paint.color = color
        c.drawCircle(x, y, s * 0.5f, paint)
        c.drawCircle(x + s * 0.45f, y + s * 0.08f, s * 0.38f, paint)
        c.drawCircle(x - s * 0.45f, y + s * 0.1f, s * 0.34f, paint)
        c.drawRoundRect(RectF(x - s * 0.8f, y, x + s * 0.8f, y + s * 0.38f), s * 0.2f, s * 0.2f, paint)
    }

    private fun drawMeadow(c: Canvas, w: Float, h: Float, dp: Float, p: Pal, variant: Int, rnd: Random) {
        vgrad(c, w, h, 0f to p.top, 0.55f to p.mid, 1f to Col.light(p.mid, 0.2f))
        val sunX = w * (0.25f + rnd.nextFloat() * 0.5f); val sunY = h * 0.32f
        glowAt(c, sunX, sunY, w * 0.7f, p.glow, 0.55f)
        paint.color = Col.alpha(p.glow, 0.95f)
        c.drawCircle(sunX, sunY, 34 * dp, paint)
        repeat(5) { cloud(c, rnd.nextFloat() * w, h * (0.08f + rnd.nextFloat() * 0.3f), (50 + rnd.nextFloat() * 60) * dp, Col.alpha(Color.WHITE, 0.55f + rnd.nextFloat() * 0.25f)) }
        if (variant == 2) {
            // pine silhouettes
            val path = Path()
            repeat(12) {
                val x = rnd.nextFloat() * w; val base = h * (0.62f + rnd.nextFloat() * 0.08f); val th = (60 + rnd.nextFloat() * 90) * dp
                path.rewind(); path.moveTo(x, base - th); path.lineTo(x + th * 0.32f, base); path.lineTo(x - th * 0.32f, base); path.close()
                paint.color = Col.alpha(Col.mix(p.accent, p.top, 0.45f), 0.7f); c.drawPath(path, paint)
            }
        }
        hills(c, w, h, h * 0.66f, 50 * dp, Col.mix(p.bottom, p.top, 0.35f), rnd, 3)
        hills(c, w, h, h * 0.75f, 40 * dp, Col.mix(p.bottom, p.mid, 0.15f), rnd, 4)
        hills(c, w, h, h * 0.86f, 30 * dp, p.bottom, rnd, 5)
        // flowers / snow dots on the near hill
        repeat(70) {
            val x = rnd.nextFloat() * w; val y = h * (0.86f + rnd.nextFloat() * 0.14f)
            val col = when (variant) { 2 -> Color.WHITE; 1 -> intArrayOf(0xFFFFFFFF.toInt(), 0xFFFFB6D5.toInt(), 0xFFFF8FBF.toInt())[rnd.nextInt(3)]
                else -> intArrayOf(0xFFFFFFFF.toInt(), 0xFFFFE066.toInt(), 0xFFFF8FA3.toInt(), 0xFFB18CFF.toInt())[rnd.nextInt(4)] }
            paint.color = Col.alpha(col, 0.85f)
            c.drawCircle(x, y, (1.5f + rnd.nextFloat() * 2.5f) * dp, paint)
        }
        if (variant == 1) {
            repeat(10) { // blossom blobs near top corners
                val left = rnd.nextBoolean()
                glowAt(c, if (left) rnd.nextFloat() * w * 0.25f else w - rnd.nextFloat() * w * 0.25f, rnd.nextFloat() * h * 0.25f, (40 + rnd.nextFloat() * 40) * dp, 0xFFFF9EC7.toInt(), 0.5f)
            }
        }
        // soft light at the top for HUD readability
        paint.color = Color.WHITE; paint.shader = LinearGradient(0f, 0f, 0f, h * 0.14f, Col.alpha(Color.BLACK, 0.22f), Col.alpha(Color.BLACK, 0f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h * 0.14f, paint); paint.shader = null
    }

    private fun drawWorkshop(c: Canvas, w: Float, h: Float, dp: Float, p: Pal, variant: Int, rnd: Random) {
        vgrad(c, w, h, 0f to p.top, 0.5f to p.mid, 1f to p.bottom)
        // faint brushed metal grain
        val lp = strokePaint(Col.alpha(Color.WHITE, 0.02f), 1f * dp)
        var y = 0f
        while (y < h) { lp.alpha = (3 + rnd.nextInt(6)); c.drawLine(0f, y, w, y + rnd.nextFloat() * 3 * dp, lp); y += (5 + rnd.nextFloat() * 8) * dp }
        // subtle honeycomb pattern (hex nuts!)
        val hp = strokePaint(Col.alpha(Color.WHITE, 0.045f), 1.4f * dp)
        val hr = 22 * dp
        val hpath = Path()
        var row = 0
        var hy = 0f
        while (hy < h + hr) {
            var hx = if (row % 2 == 0) 0f else hr * 0.866f
            while (hx < w + hr) {
                hpath.rewind()
                for (k in 0 until 6) {
                    val a = Math.toRadians(30.0 + k * 60.0)
                    val px = hx + (cos(a) * hr).toFloat(); val py = hy + (sin(a) * hr).toFloat()
                    if (k == 0) hpath.moveTo(px, py) else hpath.lineTo(px, py)
                }
                hpath.close(); c.drawPath(hpath, hp)
                hx += hr * 1.732f
            }
            hy += hr * 1.5f; row++
        }
        // spotlight
        glowAt(c, w * 0.5f, h * 0.42f, h * 0.55f, p.glow, 0.28f)
        glowAt(c, w * 0.5f, -h * 0.1f, w * 0.9f, p.accent, 0.18f)
        // rivet frame
        val inset = 14 * dp
        val fr = strokePaint(Col.alpha(Color.BLACK, 0.25f), 3 * dp)
        c.drawRoundRect(RectF(inset, inset, w - inset, h - inset), 18 * dp, 18 * dp, fr)
        val rp = Paint(Paint.ANTI_ALIAS_FLAG)
        val n = 9
        for (i in 0..n) for (side in 0..1) {
            val rx = inset + (w - 2 * inset) * i / n; val ry = if (side == 0) inset else h - inset
            rp.color = Color.WHITE; rp.shader = RadialGradient(rx - 1.5f * dp, ry - 1.5f * dp, 5 * dp, Col.light(p.mid, 0.5f), Col.dark(p.mid, 0.4f), Shader.TileMode.CLAMP)
            c.drawCircle(rx, ry, 4.5f * dp, rp)
        }
        if (variant == 1) bokeh(c, w, h, dp, p.accent, 20, rnd, 1f)
        vignette(c, w, h)
    }

    private fun drawHarbor(c: Canvas, w: Float, h: Float, dp: Float, p: Pal, variant: Int, rnd: Random) {
        val horizon = h * 0.42f
        vgrad(c, w, horizon, 0f to p.top, 1f to p.mid)
        if (variant == 1) {
            repeat(80) { glowAt(c, rnd.nextFloat() * w, rnd.nextFloat() * horizon * 0.9f, 1.8f * dp, Color.WHITE, 0.8f) }
            paint.color = p.glow; c.drawCircle(w * 0.72f, horizon * 0.35f, 26 * dp, paint)
            glowAt(c, w * 0.72f, horizon * 0.35f, 120 * dp, p.glow, 0.35f)
        } else {
            glowAt(c, w * 0.5f, horizon, w * 0.8f, p.glow, 0.6f)
            paint.color = Col.alpha(p.accent, 0.95f); c.drawCircle(w * 0.5f, horizon - 6 * dp, 40 * dp, paint)
        }
        repeat(4) { cloud(c, rnd.nextFloat() * w, horizon * (0.2f + rnd.nextFloat() * 0.5f), (40 + rnd.nextFloat() * 50) * dp, Col.alpha(p.glow, 0.25f)) }
        // sea
        paint.color = Color.WHITE; paint.shader = LinearGradient(0f, horizon, 0f, h, Col.mix(p.mid, p.bottom, 0.55f), p.bottom, Shader.TileMode.CLAMP)
        c.drawRect(0f, horizon, w, h, paint); paint.shader = null
        // reflection shimmer
        val sp = strokePaint(Col.alpha(p.glow, 0.35f), 2 * dp)
        repeat(40) {
            val yy = horizon + rnd.nextFloat() * (h - horizon) * 0.6f
            val len = (10 + rnd.nextFloat() * 50) * dp * (1f - (yy - horizon) / h)
            val xx = w * 0.5f + (rnd.nextFloat() - 0.5f) * w * 0.5f
            sp.alpha = (40 + rnd.nextInt(80)); c.drawLine(xx - len, yy, xx + len, yy, sp)
        }
        // distant pier + lighthouse silhouette
        paint.color = Col.alpha(Col.dark(p.bottom, 0.4f), 0.85f)
        c.drawRect(0f, horizon - 10 * dp, w * 0.35f, horizon - 4 * dp, paint)
        for (i in 0 until 6) c.drawRect(i * w * 0.06f, horizon - 10 * dp, i * w * 0.06f + 4 * dp, horizon + 10 * dp, paint)
        val lx = w * 0.86f
        val path = Path(); path.moveTo(lx - 12 * dp, horizon); path.lineTo(lx - 7 * dp, horizon - 70 * dp); path.lineTo(lx + 7 * dp, horizon - 70 * dp); path.lineTo(lx + 12 * dp, horizon); path.close()
        c.drawPath(path, paint)
        glowAt(c, lx, horizon - 76 * dp, 30 * dp, p.glow, 0.8f)
        // gentle wave lines across the whole sea
        val wp = strokePaint(Col.alpha(Color.WHITE, 0.10f), 1.5f * dp)
        var wy = horizon + 18 * dp
        while (wy < h * 0.86f) {
            val amp = 3 * dp + (wy - horizon) / h * 10 * dp
            val wl = path(); var x = -rnd.nextFloat() * 40 * dp
            wl.moveTo(x, wy)
            while (x < w + 40 * dp) { wl.quadTo(x + 18 * dp, wy - amp, x + 36 * dp, wy); wl.quadTo(x + 54 * dp, wy + amp, x + 72 * dp, wy); x += 72 * dp }
            wp.alpha = 14 + rnd.nextInt(18)
            c.drawPath(wl, wp)
            wy += (16 + (wy - horizon) / h * 30) * dp
        }
        // foreground dock planks the board rests on
        val dockTop = h * 0.86f
        val dock = if (variant == 1) 0xFF3E3226.toInt() else 0xFF8A5A34.toInt()
        paint.color = Color.WHITE; paint.shader = LinearGradient(0f, dockTop, 0f, h, Col.light(dock, 0.12f), Col.dark(dock, 0.35f), Shader.TileMode.CLAMP)
        c.drawRect(0f, dockTop, w, h, paint); paint.shader = null
        val seam = strokePaint(Col.alpha(Color.BLACK, 0.35f), 2 * dp)
        var px = -rnd.nextFloat() * 30 * dp
        while (px < w) { c.drawLine(px, dockTop, px - 20 * dp, h, seam); px += 64 * dp }
        val edge = strokePaint(Col.alpha(Color.WHITE, 0.3f), 2 * dp)
        c.drawLine(0f, dockTop + 1 * dp, w, dockTop + 1 * dp, edge)
        paint.color = Col.alpha(Color.BLACK, 0.3f); c.drawRect(0f, dockTop - 6 * dp, w, dockTop, paint)
        for (k in 0 until 4) {
            val nx = w * (0.12f + k * 0.26f)
            paint.color = Col.alpha(0xFF2A1C10.toInt(), 0.6f); c.drawCircle(nx, dockTop + 14 * dp, 2.6f * dp, paint)
        }
        vignette(c, w, h)
    }

    private fun path() = Path()

    private fun drawCandy(c: Canvas, w: Float, h: Float, dp: Float, p: Pal, variant: Int, rnd: Random) {
        vgrad(c, w, h, 0f to p.top, 0.55f to p.mid, 1f to p.bottom)
        // soft diagonal candy stripes
        val sp = strokePaint(Col.alpha(Color.WHITE, if (variant == 1) 0.04f else 0.16f), 26 * dp)
        var x = -h
        while (x < w + h) { c.drawLine(x, 0f, x + h * 0.6f, h, sp); x += 70 * dp }
        // polka dots
        for (k in 0 until 50) {
            val col = intArrayOf(p.accent, Color.WHITE, p.glow)[k % 3]
            paint.color = Col.alpha(col, if (variant == 1) 0.18f else 0.35f)
            c.drawCircle(rnd.nextFloat() * w, rnd.nextFloat() * h, (3 + rnd.nextFloat() * 6) * dp, paint)
        }
        if (variant == 1) repeat(70) { glowAt(c, rnd.nextFloat() * w, rnd.nextFloat() * h * 0.6f, 2 * dp, Color.WHITE, 0.8f) }
        // cotton-candy clouds along the bottom
        for (k in 0 until 9) {
            val cx = w * (k / 8f) + (rnd.nextFloat() - 0.5f) * 30 * dp
            val r = (50 + rnd.nextFloat() * 40) * dp
            paint.shader = RadialGradient(cx, h + r * 0.2f, r, intArrayOf(Col.alpha(Col.light(p.accent, 0.6f), 0.85f), Col.alpha(Col.light(p.accent, 0.3f), 0.6f)), null, Shader.TileMode.CLAMP)
            c.drawCircle(cx, h + r * 0.2f, r, paint); paint.shader = null
        }
        glowAt(c, w * 0.5f, h * 0.45f, w * 0.8f, p.glow, 0.25f)
        vignette(c, w, h)
    }

    private fun lantern(c: Canvas, x: Float, y: Float, r: Float, col: Int, glowCol: Int) {
        glowAt(c, x, y, r * 3.2f, glowCol, 0.45f)
        val rect = RectF(x - r * 0.8f, y - r, x + r * 0.8f, y + r)
        paint.shader = RadialGradient(x - r * 0.2f, y - r * 0.3f, r * 1.4f, intArrayOf(Col.light(col, 0.6f), col, Col.dark(col, 0.35f)), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        c.drawOval(rect, paint); paint.shader = null
        val rib = strokePaint(Col.alpha(Col.dark(col, 0.4f), 0.6f), 1.2f * (r / 10f))
        for (k in -1..1) c.drawArc(RectF(x - r * 0.8f * (1 - abs(k) * 0.45f), y - r, x + r * 0.8f * (1 - abs(k) * 0.45f), y + r), -90f, 180f, false, rib)
        paint.color = 0xFF3A2414.toInt()
        c.drawRect(x - r * 0.45f, y - r * 1.15f, x + r * 0.45f, y - r * 0.92f, paint)
        c.drawRect(x - r * 0.45f, y + r * 0.92f, x + r * 0.45f, y + r * 1.15f, paint)
    }

    private fun drawMarket(c: Canvas, w: Float, h: Float, dp: Float, p: Pal, variant: Int, rnd: Random) {
        vgrad(c, w, h, 0f to p.top, 0.6f to p.mid, 1f to p.bottom)
        repeat(60) { glowAt(c, rnd.nextFloat() * w, rnd.nextFloat() * h * 0.35f, 1.6f * dp, Color.WHITE, 0.7f) }
        // distant stall silhouettes with warm windows
        val baseY = h * 0.78f
        var x = -20 * dp
        while (x < w) {
            val bw = (60 + rnd.nextFloat() * 70) * dp; val bh = (60 + rnd.nextFloat() * 90) * dp
            paint.color = Col.alpha(Col.dark(p.top, 0.3f), 0.9f)
            c.drawRect(x, baseY - bh, x + bw, h, paint)
            val roof = Path(); roof.moveTo(x - 8 * dp, baseY - bh); roof.lineTo(x + bw / 2, baseY - bh - 26 * dp); roof.lineTo(x + bw + 8 * dp, baseY - bh); roof.close()
            c.drawPath(roof, paint)
            repeat(2 + rnd.nextInt(3)) {
                val wx = x + 8 * dp + rnd.nextFloat() * (bw - 26 * dp); val wy = baseY - bh + 14 * dp + rnd.nextFloat() * (bh - 40 * dp)
                paint.color = Col.alpha(p.glow, 0.85f); c.drawRect(wx, wy, wx + 12 * dp, wy + 14 * dp, paint)
                glowAt(c, wx + 6 * dp, wy + 7 * dp, 22 * dp, p.accent, 0.35f)
            }
            x += bw + (6 + rnd.nextFloat() * 20) * dp
        }
        // warm ground glow
        glowAt(c, w * 0.5f, h * 1.05f, w * 0.9f, p.accent, 0.45f)
        // two strings of paper lanterns
        val lanternCols = intArrayOf(0xFFFF5A4A.toInt(), 0xFFFFB347.toInt(), 0xFFFF7AB8.toInt(), 0xFFFFE066.toInt())
        for (row in 0..1) {
            val y0 = h * (0.07f + row * 0.09f); val sag = 26 * dp
            val cord = strokePaint(Col.alpha(0xFF2A1A10.toInt(), 0.8f), 1.5f * dp)
            val path = Path(); path.moveTo(-10 * dp, y0); path.quadTo(w / 2, y0 + sag * 2, w + 10 * dp, y0); c.drawPath(path, cord)
            val n = 7
            for (k in 0 until n) {
                val t = (k + 0.5f + row * 0.5f) / (n + row * 0.5f)
                val lx = -10 * dp + (w + 20 * dp) * t
                val ly = y0 + sag * 2 * (4 * t * (1 - t)) * 0.5f * 2 * 0.5f + sag * (4 * t * (1 - t))
                c.drawLine(lx, ly, lx, ly + 6 * dp, cord)
                lantern(c, lx, ly + 18 * dp, 11 * dp, lanternCols[(k + row) % 4], p.glow)
            }
        }
        vignette(c, w, h)
    }

    private fun drawReef(c: Canvas, w: Float, h: Float, dp: Float, p: Pal, variant: Int, rnd: Random) {
        vgrad(c, w, h, 0f to p.top, 0.45f to p.mid, 1f to p.bottom)
        glowAt(c, w * 0.5f, -h * 0.05f, h * 0.6f, p.glow, 0.45f)
        val path = Path()
        for (i in 0 until 7) {
            val x0 = w * (0.05f + i * 0.15f)
            path.rewind(); path.moveTo(x0 - w * 0.02f, 0f); path.lineTo(x0 + w * 0.03f, 0f); path.lineTo(x0 + w * 0.14f, h * 0.8f); path.lineTo(x0 - w * 0.02f, h * 0.8f); path.close()
            paint.shader = LinearGradient(0f, 0f, 0f, h * 0.8f, Col.alpha(p.glow, 0.16f), Col.alpha(p.glow, 0f), Shader.TileMode.CLAMP)
            c.drawPath(path, paint)
        }
        paint.shader = null
        // sand floor
        val floor = h * 0.86f
        path.rewind(); path.moveTo(0f, h); path.lineTo(0f, floor)
        var x = 0f
        while (x < w) { val nx = x + (40 + rnd.nextFloat() * 50) * dp; path.quadTo((x + nx) / 2, floor - (6 + rnd.nextFloat() * 20) * dp, nx, floor + rnd.nextFloat() * 8 * dp); x = nx }
        path.lineTo(w, h); path.close()
        paint.shader = LinearGradient(0f, floor - 20 * dp, 0f, h, if (variant == 1) 0xFF3A3A6A.toInt() else 0xFFF2D9A0.toInt(), if (variant == 1) 0xFF1A1A3A.toInt() else 0xFFC9A26A.toInt(), Shader.TileMode.CLAMP)
        c.drawPath(path, paint); paint.shader = null
        // coral fans and branches
        val corals = intArrayOf(p.accent, Col.light(p.accent, 0.3f), 0xFFFF9A5A.toInt(), 0xFFB18CFF.toInt())
        repeat(9) {
            val cx = rnd.nextFloat() * w; val cy = floor + rnd.nextFloat() * 10 * dp
            val col = Col.alpha(corals[rnd.nextInt(corals.size)], if (variant == 1) 0.55f else 0.85f)
            val br = strokePaint(col, (5 + rnd.nextFloat() * 4) * dp)
            val hgt = (40 + rnd.nextFloat() * 60) * dp
            for (k in 0 until 4) {
                val a = -PI / 2 + (k - 1.5) * 0.45
                val ex = cx + (cos(a) * hgt).toFloat(); val ey = cy + (sin(a) * hgt).toFloat()
                path.rewind(); path.moveTo(cx, cy); path.quadTo(cx + (ex - cx) * 0.3f, cy - hgt * 0.6f, ex, ey); c.drawPath(path, br)
                paint.color = col; c.drawCircle(ex, ey, br.strokeWidth * 0.8f, paint)
            }
        }
        // seaweed
        repeat(8) {
            val sx = rnd.nextFloat() * w; val sh = h * (0.12f + rnd.nextFloat() * 0.15f)
            val sw = strokePaint(Col.alpha(0xFF2E9E5A.toInt(), 0.7f), (5 + rnd.nextFloat() * 4) * dp)
            path.rewind(); path.moveTo(sx, h); path.cubicTo(sx - 22 * dp, h - sh * 0.35f, sx + 22 * dp, h - sh * 0.7f, sx, h - sh); c.drawPath(path, sw)
        }
        bokeh(c, w, h, dp, p.glow, 16, rnd, 0.8f)
        vignette(c, w, h)
    }

    private fun vignette(c: Canvas, w: Float, h: Float) {
        paint.color = Color.WHITE; paint.shader = RadialGradient(w / 2, h * 0.48f, h * 0.75f, intArrayOf(Col.alpha(Color.BLACK, 0f), Col.alpha(Color.BLACK, 0f), Col.alpha(Color.BLACK, 0.42f)), floatArrayOf(0f, 0.6f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, paint)
        paint.shader = null
    }

    /** Caustic light shader (Android 13+). Original interference pattern. */
    private const val CAUSTICS = """
        uniform float2 res;
        uniform float t;
        layout(color) uniform half4 tint;
        half4 main(float2 fc) {
            float2 uv = fc / res.y;
            float w = 0.0;
            w += sin(uv.x * 9.0 + t * 1.1 + sin(uv.y * 5.0 + t * 0.7) * 1.5);
            w += sin(uv.y * 11.0 - t * 0.9 + sin(uv.x * 6.0 - t * 0.5) * 1.4);
            w += sin((uv.x + uv.y) * 7.0 + t * 1.3);
            float v = pow(clamp(1.0 - abs(w) * 0.55, 0.0, 1.0), 6.0);
            float fadeY = clamp(1.15 - fc.y / res.y, 0.0, 1.0);
            float a = v * 0.22 * fadeY;
            return half4(tint.rgb * a, a);
        }
    """

    /**
     * The pattern is soft, so it is shaded at 1/4 resolution into a small hardware layer and scaled up
     * (1/16 of the pixel work; full-screen shading cost ~20 ms of GPU per frame on entry-level phones).
     */
    class Caustics {
        private val shader: Any? = if (Build.VERSION.SDK_INT >= 33) runCatching { RuntimeShader(CAUSTICS) }.getOrNull() else null
        private val p = Paint()
        private var node: Any? = null
        fun draw(c: Canvas, w: Float, h: Float, t: Float, tint: Int) {
            if (Build.VERSION.SDK_INT < 33) return
            val s = shader as? RuntimeShader ?: return
            s.setFloatUniform("t", t)
            s.setColorUniform("tint", tint)
            p.shader = s
            if (!c.isHardwareAccelerated) { s.setFloatUniform("res", w, h); c.drawRect(0f, 0f, w, h, p); return }
            val lw = kotlin.math.ceil(w / 4f).toInt().coerceAtLeast(1); val lh = kotlin.math.ceil(h / 4f).toInt().coerceAtLeast(1)
            val n = (node as android.graphics.RenderNode?) ?: android.graphics.RenderNode("caustics").also {
                it.setUseCompositingLayer(true, null); node = it
            }
            n.setPosition(0, 0, lw, lh)
            n.pivotX = 0f; n.pivotY = 0f
            n.scaleX = w / lw; n.scaleY = h / lh
            s.setFloatUniform("res", lw.toFloat(), lh.toFloat())
            val rc = n.beginRecording(lw, lh)
            rc.drawRect(0f, 0f, lw.toFloat(), lh.toFloat(), p)
            n.endRecording()
            c.drawRenderNode(n)
        }
        fun release() { if (Build.VERSION.SDK_INT >= 33) (node as android.graphics.RenderNode?)?.discardDisplayList() }
    }

    @Suppress("unused")
    private fun unused() = cos(PI)
}
