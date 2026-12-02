package com.ngstudio.lumosort.worlds

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import com.ngstudio.core.World
import com.ngstudio.core.sort.Locks
import com.ngstudio.core.sort.SortGame
import com.ngstudio.core.sort.SortMove
import com.ngstudio.lumosort.audio.Audio
import com.ngstudio.lumosort.audio.Haptics
import com.ngstudio.lumosort.audio.Sfx
import com.ngstudio.lumosort.engine.BirdPainter
import com.ngstudio.lumosort.engine.Col
import com.ngstudio.lumosort.engine.Ease
import com.ngstudio.lumosort.engine.Palette
import com.ngstudio.lumosort.engine.Particles
import com.ngstudio.lumosort.engine.fillPaint
import com.ngstudio.lumosort.engine.lerp
import com.ngstudio.lumosort.engine.strokePaint
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/** Nest Grove: branches from both edges, birds hop between them and flocks fly away. */
class BirdScene(game: SortGame, listener: SceneListener, variant: Int, chapter: Int) :
    SortScene(World.BIRD, game, listener, variant, chapter) {

    private var bs = 40f            // bird body size (px)
    private var rowH = 80f
    private var step = 38f
    private val side = IntArray(n)  // 0 left, 1 right
    private val inFlight = BooleanArray(game.pieceCount)
    private val ghosts = arrayOfNulls<IntArray>(n)
    private val ghostLift = FloatArray(game.pieceCount)

    private val p = fillPaint()
    private val bark = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = strokePaint(Color.WHITE, 2f)
    private val path = Path()
    private val rect = RectF()
    private val zPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }
    private var petalTimer = 0f

    override fun layout(order: List<Int>) {
        val count = order.size.coerceAtLeast(1)
        val rows = ceil(count / 2f).toInt()
        val top = topInset + 30 * dp
        val bottom = h - bottomInset - 4 * dp
        val halfW = w * 0.5f - 6 * dp
        bs = min(halfW / (cap * 0.8f + 0.62f), 62 * dp)
        rowH = min((bottom - top) / rows, bs * 2.0f)
        if (rowH < bs * 1.55f) bs = rowH / 1.55f
        step = bs * 0.8f
        BirdPainter.clearCache()
        val blockTop = top + ((bottom - top) - rows * rowH) / 2f
        for ((idx, i) in order.withIndex()) {
            val r = idx / 2
            side[i] = idx % 2
            tgtY[i] = blockTop + r * rowH + rowH * 0.8f
            tgtX[i] = if (side[i] == 0) 0f else w
        }
        for (i in 0 until n) if (i !in order) { tgtY[i] = h + rowH; side[i] = 0 }
    }

    private fun slotX(i: Int, k: Int): Float {
        val pad = 10 * dp + bs * 0.5f
        return if (side[i] == 0) pad + k * step else w - pad - k * step
    }

    private fun faceRight(i: Int) = side[i] == 0

    override fun hit(x: Float, y: Float): Int {
        for (i in visible) {
            val by = curY[i]
            if (y < by - rowH * 0.86f || y > by + rowH * 0.16f) continue
            if (side[i] == 0 && x < w * 0.5f) return i
            if (side[i] == 1 && x >= w * 0.5f) return i
        }
        return -1
    }

    override fun topOf(i: Int) = floatArrayOf(slotX(i, cap - 1), curY[i] - bs * 1.05f)

    // ---------------- drawing ----------------
    override fun drawAmbientBack(c: Canvas) {
        val order = visible
        if (order.isEmpty()) return
        val topY = order.minOf { curY[it] } - rowH * 1.05f
        for (s in 0..1) {
            val tw = 30 * dp
            val x0 = if (s == 0) -tw * 0.45f else w - tw * 0.55f
            rect.set(x0, topY, x0 + tw, h)
            bark.color = Color.WHITE; bark.shader = LinearGradient(rect.left, 0f, rect.right, 0f, intArrayOf(0xFF3E2614.toInt(), 0xFF7A5232.toInt(), 0xFF5A3A20.toInt(), 0xFF2E1A0C.toInt()), floatArrayOf(0f, 0.4f, 0.7f, 1f), Shader.TileMode.CLAMP)
            c.drawRoundRect(rect, 12 * dp, 12 * dp, bark)
            bark.shader = null
            // bark grooves and knots
            line.color = Col.alpha(0xFF2A170A.toInt(), 0.55f); line.strokeWidth = 1.6f * dp
            var gy = topY + 20 * dp; var k = 0
            while (gy < h) {
                val gx = x0 + tw * (0.3f + 0.4f * ((k * 37) % 10) / 10f)
                path.rewind(); path.moveTo(gx, gy); path.quadTo(gx + 4 * dp, gy + 22 * dp, gx - 2 * dp, gy + 44 * dp)
                c.drawPath(path, line)
                if (k % 3 == 1) { p.color = Col.alpha(0xFF2A170A.toInt(), 0.5f); rect.set(gx - 4 * dp, gy + 50 * dp, gx + 5 * dp, gy + 58 * dp); c.drawOval(rect, p) }
                gy += 70 * dp; k++
            }
            // canopy
            val cx = if (s == 0) x0 + tw * 0.8f else x0 + tw * 0.2f
            val blobs = arrayOf(floatArrayOf(0f, 0f, 46f), floatArrayOf(-30f, 14f, 34f), floatArrayOf(30f, 16f, 36f), floatArrayOf(-8f, -26f, 32f), floatArrayOf(22f, -18f, 28f))
            for (b in blobs) {
                val bx = cx + b[0] * dp * (if (s == 0) 1f else -1f); val by = topY + b[1] * dp; val br = b[2] * dp
                p.color = Color.WHITE; p.shader = android.graphics.RadialGradient(bx - br * 0.35f, by - br * 0.4f, br * 1.3f, intArrayOf(0xFF7BD66E.toInt(), 0xFF3E9B4A.toInt(), 0xFF24663A.toInt()), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
                c.drawCircle(bx, by, br, p)
            }
            p.shader = null
            p.color = Col.alpha(Color.WHITE, 0.25f)
            c.drawCircle(cx - 12 * dp * (if (s == 0) 1f else -1f), topY - 22 * dp, 9 * dp, p)
        }
    }

    private fun drawBranch(c: Canvas, i: Int) {
        val y = curY[i]
        val dir = if (side[i] == 0) 1f else -1f
        val x0 = if (side[i] == 0) 0f else w
        val x1 = slotX(i, cap - 1) + dir * bs * 0.72f
        val sway = sin(time * 1.3f + i) * 1.2f * dp
        val thick0 = 11 * dp; val thick1 = 4.5f * dp
        path.rewind()
        path.moveTo(x0, y - thick0 / 2)
        path.quadTo((x0 + x1) / 2, y - thick0 * 0.3f + sway, x1, y - thick1 / 2 + sway)
        path.lineTo(x1 + dir * 4 * dp, y + sway)
        path.lineTo(x1, y + thick1 / 2 + sway)
        path.quadTo((x0 + x1) / 2, y + thick0 * 0.4f + sway, x0, y + thick0 / 2)
        path.close()
        bark.color = Color.WHITE; bark.shader = LinearGradient(0f, y - thick0, 0f, y + thick0, intArrayOf(0xFFA87B4F.toInt(), 0xFF7A5232.toInt(), 0xFF4A2E1A.toInt()), null, Shader.TileMode.CLAMP)
        p.color = Col.alpha(Color.BLACK, 0.18f)
        c.save(); c.translate(0f, 6 * dp); c.drawPath(path, p); c.restore()
        c.drawPath(path, bark)
        bark.shader = null
        // twig + leaves near the tip
        line.color = 0xFF6B4423.toInt(); line.strokeWidth = 3 * dp
        val tx = x1 - dir * bs * 0.5f
        c.drawLine(tx, y + sway, tx + dir * 14 * dp, y - 16 * dp + sway, line)
        leaf(c, tx + dir * 16 * dp, y - 18 * dp + sway, dir * 30f, 0xFF4CAF50.toInt())
        leaf(c, tx + dir * 6 * dp, y - 10 * dp + sway, dir * -20f, 0xFF66BB6A.toInt())
        leaf(c, x0 + dir * bs * 0.9f, y + 6 * dp, dir * 120f, 0xFF388E3C.toInt())
        if (game.isLocked(i) && Locks.type(game.pos.lockSpec[i]) == Locks.FLOCK) drawVines(c, i, x0, x1, y)
    }

    private fun leaf(c: Canvas, x: Float, y: Float, rot: Float, col: Int) {
        c.save(); c.translate(x, y); c.rotate(rot + sin(time * 2f + x) * 6f)
        p.color = col
        rect.set(-5 * dp, -10 * dp, 5 * dp, 10 * dp); c.drawOval(rect, p)
        line.color = Col.alpha(Color.WHITE, 0.35f); line.strokeWidth = 1 * dp
        c.drawLine(0f, -8 * dp, 0f, 8 * dp, line)
        c.restore()
    }

    private fun drawVines(c: Canvas, i: Int, x0: Float, x1: Float, y: Float) {
        line.color = 0xFF2E7D32.toInt(); line.strokeWidth = 4 * dp
        path.rewind()
        val len = x1 - x0
        var t = 0f
        path.moveTo(x0, y)
        while (t <= 1f) { val x = x0 + len * t; path.lineTo(x, y + sin(t * 26f) * bs * 0.55f - bs * 0.35f); t += 0.01f }
        c.drawPath(path, line)
        for (k in 1..6) leaf(c, x0 + len * k / 7f, y + sin(k / 7f * 26f) * bs * 0.55f - bs * 0.35f, k * 50f, 0xFF388E3C.toInt())
        // wooden sign with flocks still needed
        val need = Locks.value(game.pos.lockSpec[i]) - game.pos.flocks
        val sx = (x0 + x1) / 2; val sy = y - bs * 1.2f
        rect.set(sx - 18 * dp, sy - 14 * dp, sx + 18 * dp, sy + 14 * dp)
        p.color = 0xFFD9A066.toInt(); c.drawRoundRect(rect, 6 * dp, 6 * dp, p)
        line.color = 0xFF8A5A2E.toInt(); line.strokeWidth = 2 * dp; c.drawRoundRect(rect, 6 * dp, 6 * dp, line)
        zPaint.color = 0xFF5A3510.toInt(); zPaint.textSize = 16 * dp
        c.drawText("×$need", sx, sy + 6 * dp, zPaint)
    }

    override fun drawBoard(c: Canvas) {
        val order = visible
        for (i in order) drawBranch(c, i)
        val sym = colorBlind
        for (i in order) {
            val y = curY[i]
            val hgt = game.height(i)
            val pick = if (i == selected) game.pickCount(i) else 0
            val ghost = ghosts[i]
            val count = if (ghost != null) ghost.size else hgt
            for (k in 0 until count) {
                val id = if (ghost != null) ghost[k] else game.idAt(i, k)
                if (id < 0 || inFlight[id]) continue
                val x = slotX(i, k) + shakeOffset(i)
                p.color = Col.alpha(Color.BLACK, 0.22f)
                rect.set(x - bs * 0.28f, y - bs * 0.02f, x + bs * 0.28f, y + bs * 0.09f); c.drawOval(rect, p)
                val hidden = game.isHidden(id); val asleep = game.isAsleep(id)
                val col = game.colorOf[id]
                val selectedBird = pick > 0 && k >= hgt - pick && ghost == null
                if (selectedBird) {
                    val hop = abs(sin(time * 9f + k)) * bs * 0.16f
                    BirdPainter.draw(c, x, y - hop, bs, col, faceRight(i), 0.25f + 0.25f * abs(sin(time * 9f)), 1f, hidden, asleep, 1f, sym)
                } else {
                    val blink = ((time + id * 0.37f) % 4.1f) < 0.13f
                    val bmp = BirdPainter.bitmap(col, bs.toInt(), faceRight(i), !blink, hidden, asleep, sym)
                    val bob = sin(time * 2.4f + id) * bs * 0.015f
                    val gl = if (ghost != null) ghostLift[id] else 0f
                    c.drawBitmap(bmp, x - bmp.width / 2f, y - bmp.height * BirdPainter.FEET + bob - gl, null)
                    if (asleep) {
                        val zt = (time * 0.6f + id * 0.3f) % 1f
                        zPaint.color = Col.alpha(Color.WHITE, 1f - zt); zPaint.textSize = bs * (0.22f + zt * 0.15f)
                        c.drawText("z", x + (if (faceRight(i)) bs * 0.3f else -bs * 0.3f) + zt * 8 * dp, y - bs * (1.0f + zt * 0.5f), zPaint)
                    }
                }
            }
            if (glow[i] > 0) {
                p.color = Col.alpha(0xFFFFE066.toInt(), 0.25f * min(1f, glow[i]))
                rect.set(if (side[i] == 0) 0f else w * 0.5f, y - bs * 1.3f, if (side[i] == 0) w * 0.5f else w, y + 10 * dp)
                c.drawRoundRect(rect, 20 * dp, 20 * dp, p)
            }
        }
    }

    // ---------------- animations ----------------
    private inner class Hop(val m: SortMove) : Anim() {
        val count = m.amount
        val sx = FloatArray(count); val sy = FloatArray(count); val ex = FloatArray(count); val ey = FloatArray(count)
        val delay = FloatArray(count); val dur = FloatArray(count)
        val landed = BooleanArray(count)
        val flew = m.flewIds.isNotEmpty()

        init {
            val h0 = game.height(m.from) + count
            val startH = if (flew) cap - count else game.height(m.to) - count
            if (flew) ghosts[m.to] = m.flewIds.copyOf()
            for (k in 0 until count) {
                val id = m.ids[k]
                inFlight[id] = true
                sx[k] = slotX(m.from, h0 - 1 - k); sy[k] = curY[m.from]
                ex[k] = slotX(m.to, startH + k); ey[k] = curY[m.to]
                delay[k] = k * 0.07f
                dur[k] = 0.40f + abs(ex[k] - sx[k]) / w * 0.18f + abs(ey[k] - sy[k]) / h * 0.3f
            }
            Audio.play(Sfx.FLAP, 0.8f)
        }

        override fun step(dt: Float) {
            var all = true
            for (k in 0 until count) {
                if (t >= delay[k] + dur[k]) {
                    if (!landed[k]) {
                        landed[k] = true
                        inFlight[m.ids[k]] = false
                        Audio.play(Sfx.HOP, 0.7f)
                        if (k == count - 1) Audio.play(Sfx.chirps[m.color % 6], 0.9f)
                        Haptics.tick()
                    }
                } else all = false
            }
            if (all) { onLanded(); done = true }
        }

        private fun onLanded() {
            for (u in m.unlocked) {
                Audio.play(Sfx.UNLOCK)
                particles.burst(w * (if (side[u] == 0) 0.25f else 0.75f), curY[u] - bs * 0.4f, 24, 220 * dp, 6 * dp,
                    intArrayOf(0xFF4CAF50.toInt(), 0xFF2E7D32.toInt(), 0xFF8BC34A.toInt()), Particles.FEATHER, 1.1f, 400f * dp)
            }
            for (id in m.woke) Audio.play(Sfx.CHIRP3, 0.8f, 1.2f)
            if (flew) anims.add(FlyAway(m.to, ghosts[m.to]!!, m.color))
            else { busy[m.from] = false; busy[m.to] = false }
            if (flew) busy[m.from] = false
        }

        override fun draw(c: Canvas) {
            for (k in 0 until count) {
                if (landed[k] || t < delay[k]) {
                    if (!landed[k]) {
                        // waiting birds sit at the source
                        val id = m.ids[k]
                        BirdPainter.draw(c, sx[k], sy[k], bs, game.colorOf[id], faceRight(m.from), 0.2f, 1f, game.isHidden(id), false, 1f, colorBlind)
                    }
                    continue
                }
                val q = ((t - delay[k]) / dur[k]).coerceIn(0f, 1f)
                val e = Ease.inOutCubic(q)
                val x = lerp(sx[k], ex[k], e)
                val arc = 34 * dp + abs(ex[k] - sx[k]) * 0.18f + abs(ey[k] - sy[k]) * 0.25f
                val y = lerp(sy[k], ey[k], e) - sin(q * Math.PI.toFloat()) * arc
                val face = if (q > 0.85f) faceRight(m.to) else ex[k] >= sx[k]
                val wing = if (q > 0.88f) 0.2f else 0.5f + 0.5f * sin(t * 42f + k)
                val squash = if (q > 0.92f) 0.9f else 1f
                val id = m.ids[k]
                BirdPainter.draw(c, x, y, bs, game.colorOf[id], face, wing, 1f, game.isHidden(id), false, squash, colorBlind)
            }
        }

        override fun finish() {
            for (k in 0 until count) inFlight[m.ids[k]] = false
            ghosts[m.to] = null
            done = true
        }
    }

    private inner class FlyAway(val tube: Int, val ids: IntArray, val color: Int) : Anim() {
        val sx = FloatArray(ids.size) { slotX(tube, it) }
        val sy = curY[tube]
        val delay = FloatArray(ids.size) { it * 0.06f }
        var launched = false

        init {
            glow[tube] = 1f
            Audio.play(Sfx.chirps[(color + 2) % 6], 1f)
            Haptics.click()
        }

        override fun step(dt: Float) {
            if (!launched && t > 0.28f) {
                launched = true
                ghosts[tube] = null
                busy[tube] = false
                Audio.play(Sfx.FLYAWAY)
                for (k in ids.indices) {
                    particles.burst(sx[k], sy - bs * 0.5f, 3, 120 * dp, 5 * dp, intArrayOf(Palette.of(color), Palette.light(color)), Particles.FEATHER, 1.3f, 120f * dp)
                }
                particles.burst((sx.first() + sx.last()) / 2, sy - bs * 0.6f, 14, 200 * dp, 5 * dp, intArrayOf(0xFFFFE066.toInt(), Color.WHITE), Particles.STAR, 0.8f)
            }
            if (!launched) {
                // happy hop in place
                for ((k, id) in ids.withIndex()) ghostLift[id] = abs(sin((t - delay[k]).coerceAtLeast(0f) * 16f)) * bs * 0.18f
            }
            if (t > 1.5f) { for (id in ids) ghostLift[id] = 0f; done = true }
        }

        override fun draw(c: Canvas) {
            if (!launched) return
            val tt = t - 0.28f
            for (k in ids.indices) {
                val q = ((tt - delay[k]) / 1.1f).coerceIn(0f, 1f)
                if (q <= 0f) {
                    BirdPainter.draw(c, sx[k], sy, bs, color, faceRight(tube), 0.6f, 1f, false, false, 1f, colorBlind); continue
                }
                val dir = if (side[tube] == 0) 1f else -1f
                val ex = sx[k] + dir * w * 0.55f
                val ey = -bs * 2f
                val e = Ease.inCubic(q) * 0.6f + q * 0.4f
                val x = lerp(sx[k], ex, e)
                val y = lerp(sy, ey, e) - sin(q * Math.PI.toFloat()) * 30 * dp
                BirdPainter.draw(c, x, y, bs * (1f - q * 0.25f), color, dir > 0, 0.5f + 0.5f * sin(t * 46f + k), 1f, false, false, 1f, colorBlind)
            }
        }

        override fun finish() {
            ghosts[tube] = null
            for (id in ids) ghostLift[id] = 0f
            done = true
        }
    }

    override fun startMove(m: SortMove) { anims.add(Hop(m)) }

    override fun onSelect(i: Int) { Audio.play(Sfx.chirps[Random.nextInt(6)], 0.5f) }

    override fun resetVisuals() {
        java.util.Arrays.fill(inFlight, false)
        for (i in 0 until n) ghosts[i] = null
        java.util.Arrays.fill(ghostLift, 0f)
    }

    override fun ambient(dt: Float) {
        petalTimer -= dt
        if (petalTimer <= 0f) {
            petalTimer = 0.35f
            val col = when (variant) { 1 -> 0xFFFFB6D5.toInt(); 2 -> Color.WHITE; else -> intArrayOf(0xFFFFE066.toInt(), 0xFF8BC34A.toInt(), 0xFFFFB6D5.toInt())[Random.nextInt(3)] }
            particles.emit(Random.nextFloat() * w, -10 * dp, (20 + Random.nextFloat() * 30) * dp * (if (Random.nextBoolean()) 1 else -1), (25 + Random.nextFloat() * 25) * dp,
                14f, (3 + Random.nextFloat() * 3) * dp, Col.alpha(col, 0.85f), if (variant == 2) Particles.CIRCLE else Particles.FEATHER)
        }
    }

    override fun dispose() { super.dispose(); BirdPainter.clearCache() }
}
