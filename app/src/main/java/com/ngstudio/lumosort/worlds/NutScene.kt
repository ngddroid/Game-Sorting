package com.ngstudio.lumosort.worlds

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import com.ngstudio.core.World
import com.ngstudio.core.sort.Locks
import com.ngstudio.core.sort.SortGame
import com.ngstudio.core.sort.SortMove
import com.ngstudio.lumosort.audio.Audio
import com.ngstudio.lumosort.audio.Haptics
import com.ngstudio.lumosort.audio.Sfx
import com.ngstudio.lumosort.engine.Col
import com.ngstudio.lumosort.engine.Ease
import com.ngstudio.lumosort.engine.NutPainter
import com.ngstudio.lumosort.engine.Palette
import com.ngstudio.lumosort.engine.Particles
import com.ngstudio.lumosort.engine.fillPaint
import com.ngstudio.lumosort.engine.lerp
import com.ngstudio.lumosort.engine.strokePaint
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/** Bolt Forge: nuts spin up off their bolt, glide over and screw down onto another. */
class NutScene(game: SortGame, listener: SceneListener, variant: Int, chapter: Int, private val finish: Int) :
    SortScene(World.NUT, game, listener, variant, chapter) {

    private var nw = 40f
    private var s = 14f
    private val inFlight = BooleanArray(game.pieceCount)
    private val capT = FloatArray(n) { 1f }
    /** Bolt completed by a move whose nuts are still flying: no cap until they have landed. */
    private val capPending = BooleanArray(n)
    private val p = fillPaint()
    private val rod = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = strokePaint(Color.WHITE, 2f)
    private val path = Path()
    private val holeClip = Path()
    private val rect = RectF()
    private var rodShader: Shader? = null
    private val rowOf = IntArray(n)
    private var rowCount = 1
    private var dustTimer = 0f

    override fun layout(order: List<Int>) {
        val count = order.size.coerceAtLeast(1)
        val top = topInset + 20 * dp
        val bottom = h - bottomInset - 14 * dp
        val availH = bottom - top
        var best = 0f; var bestPer = 4
        for (per in 3..6) {
            val rows = ceil(count / per.toFloat()).toInt()
            if (rows > 4) continue
            val byW = (w * 0.94f) / (per * 1.28f)
            val unitH = (cap * 0.32f + 1.05f) // bolt height in nut widths
            val byH = availH / (rows * unitH + (rows - 1) * 0.55f + 0.9f)
            val v = min(byW, byH).coerceAtMost(86 * dp)
            if (v > best * 1.03f) { best = v; bestPer = per }
        }
        nw = best; s = nw * 0.32f
        NutPainter.clearCache()
        val rows = ceil(count / bestPer.toFloat()).toInt()
        val boltH = nw * (cap * 0.32f + 1.05f)
        val gap = nw * 0.55f
        val blockH = rows * boltH + (rows - 1) * gap
        val startY = top + nw * 0.9f + (availH - nw * 0.9f - blockH) / 2f
        for ((idx, i) in order.withIndex()) {
            val r = idx / bestPer
            val inRow = if (r == rows - 1) count - r * bestPer else bestPer
            val col = idx % bestPer
            val stepX = nw * 1.28f
            val x0 = (w - (inRow - 1) * stepX) / 2f
            tgtX[i] = x0 + col * stepX
            tgtY[i] = startY + r * (boltH + gap) + boltH
            rowOf[i] = r
        }
        rowCount = rows
        for (i in 0 until n) if (i !in order) { tgtX[i] = w / 2; tgtY[i] = h + boltH }
        rodShader = LinearGradient(-nw * 0.13f, 0f, nw * 0.13f, 0f, intArrayOf(0xFF5E6874.toInt(), 0xFFDDE4EB.toInt(), 0xFFF7F9FB.toInt(), 0xFF9AA5B2.toInt(), 0xFF4E5864.toInt()), floatArrayOf(0f, 0.3f, 0.45f, 0.7f, 1f), Shader.TileMode.CLAMP)
    }

    private fun nutY(i: Int, k: Int) = curY[i] - nw * 0.62f - k * s
    private fun rodTop(i: Int) = nutY(i, cap - 1) - nw * 0.42f
    private fun hoverY(i: Int, j: Int, count: Int) = rodTop(i) - nw * 0.5f - (count - 1 - j) * s

    override fun hit(x: Float, y: Float): Int {
        var res = -1
        for (i in visible) {
            if (x in curX[i] - nw * 0.7f..curX[i] + nw * 0.7f && y in rodTop(i) - nw * 1.2f..curY[i] + nw * 0.4f) res = i
        }
        return res
    }

    override fun topOf(i: Int) = floatArrayOf(curX[i], rodTop(i))

    override fun drawBoard(c: Canvas) {
        val sym = colorBlind
        for (i in visible) {
            val x = curX[i] + shakeOffset(i); val base = curY[i]
            drawBoltBase(c, i, x, base)
            // nuts
            val hgt = game.height(i)
            val pick = if (i == selected) game.pickCount(i) else 0
            // nuts resting on the rod
            var topOnRod = -1
            for (k in 0 until hgt - pick) {
                val id = game.idAt(i, k)
                if (inFlight[id]) continue
                val bmp = NutPainter.bitmap(game.colorOf[id], nw.toInt(), finish, game.isHidden(id), sym)
                c.drawBitmap(bmp, x - bmp.width / 2f, nutY(i, k) - bmp.height * 0.3f, null)
                topOnRod = k
            }
            if (topOnRod >= 0) drawRodThroughHole(c, i, x, base, nutY(i, topOnRod))
            // picked-up nuts hover above the tip, in front of the rod
            for (k in hgt - pick until hgt) {
                val id = game.idAt(i, k)
                if (inFlight[id]) continue
                val j = k - (hgt - pick)
                NutPainter.draw(c, x, hoverY(i, j, pick) + sin(time * 4f) * 2 * dp, nw, game.colorOf[id], time * 90f, finish, game.isHidden(id), sym, onRod = false)
            }
            if (game.isComplete(i) && !capPending[i]) drawCap(c, i, x)
            if (game.isLocked(i) && Locks.type(game.pos.lockSpec[i]) == Locks.COLOR) drawPadlock(c, i, x, base)
        }
    }

    /** Contact shadow, round steel base and a chunky threaded rod. */
    private fun drawBoltBase(c: Canvas, i: Int, x: Float, base: Float) {
        val S = com.ngstudio.lumosort.engine.Sprites
        if (S.get("nut/bolt_base") != null && S.get("nut/rod_tile") != null) {
            p.color = Col.alpha(Color.BLACK, 0.35f)
            rect.set(x - nw * 0.8f, base - nw * 0.08f, x + nw * 0.8f, base + nw * 0.22f); c.drawOval(rect, p)
            if (glow[i] > 0 || lift[i] > 0.05f) {
                val a = maxOf(glow[i], lift[i] * 0.5f).coerceAtMost(1f)
                val gy = base - nw * cap * 0.18f
                p.color = Color.WHITE
                p.shader = RadialGradient(x, gy, nw * 1.5f, Col.alpha(if (glow[i] > lift[i]) 0xFFFFE066.toInt() else Color.WHITE, 0.32f * a), Col.alpha(Color.WHITE, 0f), Shader.TileMode.CLAMP)
                c.drawCircle(x, gy, nw * 1.5f, p); p.shader = null
            }
            val bw = nw * 1.34f
            val bh = bw * S.aspect("nut/bolt_base")
            S.drawRect(c, "nut/bolt_base", x - bw / 2, base - bh * 0.62f, x + bw / 2, base + bh * 0.38f)
            drawRod(c, i, x, base)
            return
        }
        val dr = nw * 0.58f; val dh = nw * 0.11f; val sq = 0.34f
        p.color = Col.alpha(Color.BLACK, 0.38f)
        rect.set(x - dr * 1.25f, base - dr * sq * 0.6f, x + dr * 1.25f, base + dr * sq * 1.3f); c.drawOval(rect, p)
        // selection / completion glow
        if (glow[i] > 0 || lift[i] > 0.05f) {
            val a = maxOf(glow[i], lift[i] * 0.5f).coerceAtMost(1f)
            val gy = base - nw * cap * 0.18f
            p.color = Color.WHITE; p.shader = RadialGradient(x, gy, nw * 1.5f, Col.alpha(if (glow[i] > lift[i]) 0xFFFFE066.toInt() else Color.WHITE, 0.32f * a), Col.alpha(Color.WHITE, 0f), Shader.TileMode.CLAMP)
            c.drawCircle(x, gy, nw * 1.5f, p); p.shader = null
        }
        // base cylinder
        path.rewind()
        path.addRect(x - dr, base - dh, x + dr, base, Path.Direction.CW)
        rect.set(x - dr, base - dr * sq, x + dr, base + dr * sq); path.addOval(rect, Path.Direction.CW)
        p.color = Color.WHITE; p.shader = LinearGradient(x - dr, 0f, x + dr, 0f, intArrayOf(0xFF6E7886.toInt(), 0xFFE9EEF3.toInt(), 0xFFB9C3CE.toInt(), 0xFF5E6874.toInt()), floatArrayOf(0f, 0.35f, 0.65f, 1f), Shader.TileMode.CLAMP)
        c.drawPath(path, p)
        rect.set(x - dr, base - dh - dr * sq, x + dr, base - dh + dr * sq)
        p.color = Color.WHITE; p.shader = RadialGradient(x - dr * 0.3f, base - dh - dr * sq * 0.4f, dr * 1.2f, 0xFFFFFFFF.toInt(), 0xFFAEB8C4.toInt(), Shader.TileMode.CLAMP)
        c.drawOval(rect, p); p.shader = null
        line.color = Col.alpha(Color.WHITE, 0.7f); line.strokeWidth = 1.2f * dp
        c.drawArc(rect, 180f, 180f, false, line)
        drawRod(c, i, x, base)
    }

    /** The threaded rod and its domed tip (sprite version when the 3D art is present). */
    private fun drawRod(c: Canvas, i: Int, x: Float, base: Float) {
        val S = com.ngstudio.lumosort.engine.Sprites
        if (S.get("nut/bolt_base") != null && S.get("nut/rod_tile") != null) {
            val bh = nw * 1.34f * S.aspect("nut/bolt_base")
            val rt = rodTop(i)
            val tw = nw * 0.3f
            val th = tw * S.aspect("nut/rod_tile")
            var y = base - bh * 0.45f
            c.save(); c.clipRect(x - tw, rt, x + tw, base)
            while (y > rt - th) { S.drawRect(c, "nut/rod_tile", x - tw / 2, y - th, x + tw / 2, y); y -= th * 0.98f }
            c.restore()
            S.drawCentered(c, "nut/rod_tip", x, rt + tw * 0.05f, tw * 1.05f)
            return
        }
        val dh = nw * 0.11f
        val rt = rodTop(i)
        val rw = nw * 0.13f
        val rodBottom = base - dh
        c.save(); c.translate(x, 0f)
        rod.shader = rodShader
        rect.set(-rw, rt, rw, rodBottom)
        c.drawRect(rect, rod)
        var ty = rt + nw * 0.07f
        while (ty < rodBottom - nw * 0.02f) {
            line.color = Col.alpha(0xFF2E3640.toInt(), 0.45f); line.strokeWidth = 1.6f * dp
            path.rewind(); path.moveTo(-rw, ty + nw * 0.028f); path.quadTo(0f, ty + nw * 0.012f, rw, ty - nw * 0.024f); c.drawPath(path, line)
            line.color = Col.alpha(Color.WHITE, 0.55f); line.strokeWidth = 1.1f * dp
            path.rewind(); path.moveTo(-rw, ty + nw * 0.008f); path.quadTo(0f, ty - nw * 0.008f, rw, ty - nw * 0.044f); c.drawPath(path, line)
            ty += nw * 0.075f
        }
        // domed tip
        rect.set(-rw * 1.05f, rt - rw * 0.55f, rw * 1.05f, rt + rw * 0.45f)
        p.color = Color.WHITE; p.shader = RadialGradient(-rw * 0.4f, rt - rw * 0.2f, rw * 1.4f, 0xFFFFFFFF.toInt(), 0xFF7C8796.toInt(), Shader.TileMode.CLAMP)
        c.drawOval(rect, p); p.shader = null
        c.restore()
    }

    /**
     * The nut art has an open hole, so a nut drawn over the rod hides it and looks like it is floating in front.
     * Redraw the rod where it really shows: above the nut's top face and inside the hole, so the nut reads as threaded on.
     * [holeY] is the centre of the nut's top face (= its hole).
     */
    private fun drawRodThroughHole(c: Canvas, i: Int, x: Float, base: Float, holeY: Float) {
        if (holeY <= rodTop(i)) return
        val hw = nw * 0.19f; val hh = nw * 0.09f   // inner hole of the nut sprite, a little inside its rim
        holeClip.rewind()
        holeClip.addRect(x - nw * 0.4f, rodTop(i) - nw * 0.6f, x + nw * 0.4f, holeY, Path.Direction.CW)
        rect.set(x - hw, holeY - hh, x + hw, holeY + hh); holeClip.addOval(rect, Path.Direction.CW)
        c.save(); c.clipPath(holeClip)
        drawRod(c, i, x, base)
        c.restore()
    }

    private fun drawCap(c: Canvas, i: Int, x: Float) {
        val t = capT[i]
        val e = Ease.outBack(t.coerceIn(0f, 1f))
        val y = lerp(rodTop(i) - nw * 1.2f, rodTop(i) + nw * 0.02f, e)
        NutPainter.draw(c, x, y, nw * 0.62f, 0, (1f - t) * 540f, 1, false, false, golden = true, onRod = true)
        p.color = Col.alpha(0xFFFFE066.toInt(), 0.9f)
        Palette.star(path.apply { rewind() }, x, y - nw * 0.02f, nw * 0.11f, nw * 0.05f, 5)
        c.drawPath(path, p)
    }

    private fun drawPadlock(c: Canvas, i: Int, x: Float, base: Float) {
        val top = rodTop(i) - nw * 0.2f
        line.color = Col.alpha(0xFFB0BCC9.toInt(), 0.9f); line.strokeWidth = nw * 0.06f
        for (k in -1..1) c.drawLine(x + k * nw * 0.55f, top, x + k * nw * 0.55f, base - nw * 0.12f, line)
        c.drawLine(x - nw * 0.6f, top, x + nw * 0.6f, top, line)
        val ly = (top + base) / 2f
        line.color = 0xFFC9D2DC.toInt(); line.strokeWidth = nw * 0.08f
        rect.set(x - nw * 0.2f, ly - nw * 0.45f, x + nw * 0.2f, ly - nw * 0.05f)
        c.drawArc(rect, 180f, 180f, false, line)
        rect.set(x - nw * 0.32f, ly - nw * 0.22f, x + nw * 0.32f, ly + nw * 0.28f)
        p.color = Color.WHITE; p.shader = LinearGradient(0f, rect.top, 0f, rect.bottom, 0xFFFFD25A.toInt(), 0xFFC98A1A.toInt(), Shader.TileMode.CLAMP)
        c.drawRoundRect(rect, nw * 0.08f, nw * 0.08f, p); p.shader = null
        val key = Locks.value(game.pos.lockSpec[i])
        p.color = Palette.of(key); c.drawCircle(x, ly + nw * 0.03f, nw * 0.12f, p)
        p.color = Col.alpha(Color.WHITE, 0.6f); c.drawCircle(x - nw * 0.04f, ly - nw * 0.01f, nw * 0.035f, p)
        if (colorBlind) Palette.drawSymbol(c, key, x, ly + nw * 0.03f, nw * 0.07f)
    }

    private inner class NutMove(val m: SortMove, val fromHover: Boolean) : Anim() {
        val count = m.amount
        val sx = curX[m.from]; val ex = curX[m.to]
        val startY = FloatArray(count); val endY = FloatArray(count)
        val t1 = if (fromHover) 0.06f else 0.18f
        val t2 = 0.30f; val t3 = 0.26f
        var phase = 0f
        var dropped = false

        init {
            val h0 = game.height(m.from) + count
            val startH = game.height(m.to) - count
            for (k in 0 until count) {
                inFlight[m.ids[k]] = true
                // ids[0] was the top piece; it lands lowest
                val j = count - 1 - k
                startY[k] = if (fromHover) hoverY(m.from, j, count) else nutY(m.from, h0 - 1 - k)
                endY[k] = nutY(m.to, startH + k)
            }
            if (m.completed) capPending[m.to] = true
            Audio.play(Sfx.NUT_LIFT, 0.8f)
        }

        private fun hy(i: Int, k: Int) = hoverY(i, count - 1 - k, count)

        override fun step(dt: Float) {
            phase += dt * (if (t < t1 || t > t1 + t2) 900f else 200f)
            if (!dropped && t > t1 + t2) { dropped = true; Audio.play(Sfx.NUT_DROP, 0.9f) }
            if (t >= t1 + t2 + t3) finishMove()
        }

        private fun finishMove() {
            for (k in 0 until count) inFlight[m.ids[k]] = false
            busy[m.from] = false; busy[m.to] = false
            Audio.play(Sfx.CLINK, 0.8f)
            Haptics.tick()
            particles.burst(ex, endY[count - 1] + nw * 0.3f, 6, 120 * dp, 2.5f * dp, intArrayOf(0xFFFFE066.toInt(), Color.WHITE), Particles.SPARK, 0.35f)
            if (m.completed) {
                capPending[m.to] = false
                capT[m.to] = 0f; glow[m.to] = 1f
                Audio.play(Sfx.BOLT_DONE, 0.8f); Haptics.click()
                particles.burst(ex, rodTop(m.to), 20, 230 * dp, 5 * dp, intArrayOf(Palette.light(m.color), 0xFFFFE066.toInt(), Color.WHITE), Particles.STAR, 0.9f)
                particles.emit(ex, curY[m.to] - nw * cap * 0.2f, 0f, 0f, 0.6f, nw * 0.9f, Col.alpha(0xFFFFE066.toInt(), 0.9f), Particles.RING)
            }
            for (u in m.unlocked) {
                Audio.play(Sfx.UNLOCK)
                particles.burst(curX[u], (rodTop(u) + curY[u]) / 2f, 22, 240 * dp, 5 * dp, intArrayOf(0xFFFFD25A.toInt(), 0xFFC9D2DC.toInt(), Color.WHITE), Particles.CONFETTI, 1f, 500f * dp)
            }
            done = true
        }

        override fun draw(c: Canvas) {
            for (k in 0 until count) {
                val id = m.ids[k]
                val y: Float; val x: Float
                when {
                    t < t1 -> { val e = Ease.outCubic(t / t1); x = sx; y = lerp(startY[k], hy(m.from, k), e) }
                    t < t1 + t2 -> {
                        val q = (t - t1) / t2; val e = Ease.inOutCubic(q)
                        x = lerp(sx, ex, e); y = lerp(hy(m.from, k), hy(m.to, k), e) - sin(q * Math.PI.toFloat()) * nw * 0.5f
                    }
                    else -> { val e = Ease.inCubic(((t - t1 - t2) / t3).coerceIn(0f, 1f)); x = ex; y = lerp(hy(m.to, k), endY[k], e) }
                }
                NutPainter.draw(c, x, y, nw, game.colorOf[id], phase + k * 7f, finish, game.isHidden(id), colorBlind, onRod = t > t1 + t2 + t3 * 0.5f)
                // once it is lowered over the tip, keep the rod visible through the hole of the top nut of the falling group
                if (k == count - 1 && t > t1 + t2 && y > rodTop(m.to)) drawRodThroughHole(c, m.to, ex, curY[m.to], y)
            }
        }

        override fun finish() {
            for (k in 0 until count) inFlight[m.ids[k]] = false
            capPending[m.to] = false
            done = true
        }
    }

    private var lastSelected = -1
    override fun onSelect(i: Int) { lastSelected = i; Audio.play(Sfx.NUT_LIFT, 0.5f, 1.3f) }

    override fun startMove(m: SortMove) {
        anims.add(NutMove(m, lift[m.from] > 0.5f))
    }

    override fun resetVisuals() {
        java.util.Arrays.fill(inFlight, false)
        for (i in 0 until n) { capT[i] = 1f; capPending[i] = false }
    }

    override fun ambient(dt: Float) {
        for (i in 0 until n) if (capT[i] < 1f) capT[i] = min(1f, capT[i] + dt * 2.4f)
        dustTimer -= dt
        if (dustTimer <= 0f) {
            dustTimer = 0.25f
            particles.emit(Random.nextFloat() * w, Random.nextFloat() * h, (Random.nextFloat() - 0.5f) * 8 * dp, -(4 + Random.nextFloat() * 8) * dp,
                6f, (1.2f + Random.nextFloat() * 2f) * dp, Col.alpha(glowColor, 0.7f), Particles.GLOW)
        }
    }

    override fun celebrate() {
        super.celebrate()
        for (i in visible) if (game.isComplete(i)) capT[i] = 0.5f
    }

    override fun dispose() { super.dispose(); NutPainter.clearCache() }
}
