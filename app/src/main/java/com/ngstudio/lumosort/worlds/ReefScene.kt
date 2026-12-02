package com.ngstudio.lumosort.worlds

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.view.MotionEvent
import com.ngstudio.core.World
import com.ngstudio.core.reef.ReefGame
import com.ngstudio.core.reef.ReefLevel
import com.ngstudio.core.reef.ReefPos
import com.ngstudio.lumosort.audio.Audio
import com.ngstudio.lumosort.audio.Haptics
import com.ngstudio.lumosort.audio.Sfx
import com.ngstudio.lumosort.engine.Col
import com.ngstudio.lumosort.engine.Ease
import com.ngstudio.lumosort.engine.FishPainter
import com.ngstudio.lumosort.engine.Particles
import com.ngstudio.lumosort.engine.dist
import com.ngstudio.lumosort.engine.fillPaint
import com.ngstudio.lumosort.engine.lerp
import com.ngstudio.lumosort.engine.strokePaint
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/** Bubble Reef: tap fish in bubbles; pearl shells collect three of a kind, others wait in the tray. */
class ReefScene(val game: ReefGame, listener: SceneListener, variant: Int, chapter: Int) : PuzzleBase(World.REEF, listener, variant, chapter) {
    private val lvl = game.level
    private val nSpots = lvl.spots.size
    private val nShells = lvl.shells
    private val sx = FloatArray(nSpots); private val sy = FloatArray(nSpots)
    private var R = 40f
    private val appear = FloatArray(nSpots) { 1f }
    private var shellW = 90f; private var shellY = 0f
    private val shellX = FloatArray(nShells)
    private var trayY = 0f; private var cell = 40f
    private var trayFlash = 0f
    private val shellClose = FloatArray(nShells) { 1f }   // closing animation 0..1 (1 = idle)
    private val shellOld = IntArray(nShells) { -1 }        // species shown while closing
    private val shellIn = FloatArray(nShells) { 1f }       // new request pop-in
    private val inflightShell = IntArray(nShells)
    private var inflightTray = 0

    private class Swim(val sp: Int, val fx: Float, val fy: Float, val toShell: Int, val trayIdx: Int, var delay: Float) { var t = 0f }
    private val swims = ArrayList<Swim>()

    private val p = fillPaint()
    private val s = strokePaint(Color.WHITE, 2f)
    private val path = Path()
    private val rect = RectF()
    private val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }
    private val bmp = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)

    override val animating get() = swims.isNotEmpty() || shellClose.any { it < 1f } || shellIn.any { it < 1f } || appear.any { it < 1f }

    override fun layout() {
        val top = topInset + 2 * dp
        shellW = min(w * 0.36f, 128 * dp)
        shellY = top + shellW * 0.6f
        for (k in 0 until nShells) shellX[k] = w / 2 + (k - (nShells - 1) / 2f) * (shellW * 1.12f)
        val trayCap = lvl.tray + 1
        cell = min(w * 0.88f / trayCap, 50 * dp)
        trayY = shellY + shellW * 0.66f + cell * 0.62f
        val areaTop = trayY + cell * 0.7f + 8 * dp
        val areaBottom = h - bottomInset - 6 * dp
        val cols = when { nSpots <= 4 -> 2; nSpots <= 9 -> 3; else -> 4 }
        val rows = ceil(nSpots / cols.toFloat()).toInt()
        val cellW = w * 0.94f / cols
        val cellH = (areaBottom - areaTop) / rows
        R = min(cellW, cellH) * 0.5f
        for (i in 0 until nSpots) {
            val r = i / cols; val c = i % cols
            val inRow = if (r == rows - 1) nSpots - r * cols else cols
            val off = (cols - inRow) * cellW / 2 + (if (r % 2 == 1 && inRow == cols) cellW * 0.12f else 0f)
            val jitterX = sin(i * 12.9898f) * cellW * 0.05f; val jitterY = cos(i * 78.233f) * cellH * 0.05f
            sx[i] = w * 0.03f + off + cellW * (c + 0.5f) + jitterX
            sy[i] = areaTop + cellH * (r + 0.5f) + jitterY
        }
        FishPainter.clearCache()
    }

    private fun bubbleR(i: Int, count: Int) = R * (0.66f + 0.085f * count)
    private fun bob(i: Int) = sin(time * 1.3f + i * 1.7f) * 3 * dp

    /** Fish offset inside a bubble with [count] fish. */
    private fun fishOff(count: Int, k: Int, r: Float): Pair<Float, Float> = when (count) {
        1 -> 0f to 0f
        2 -> (if (k == 0) -0.38f * r else 0.38f * r) to (if (k == 0) -0.1f * r else 0.12f * r)
        3 -> when (k) { 0 -> 0f to -0.38f * r; 1 -> -0.4f * r to 0.25f * r; else -> 0.4f * r to 0.25f * r }
        else -> ((if (k % 2 == 0) -0.36f else 0.36f) * r) to ((if (k < 2) -0.32f else 0.32f) * r)
    }
    private fun fishLen(count: Int, r: Float) = r * when (count) { 1 -> 1.35f; 2 -> 1.0f; 3 -> 0.88f; else -> 0.8f }

    private fun trayX(i: Int): Float { val capN = game.pos.trayCap; return w / 2 + (i - (capN - 1) / 2f) * cell * 1.04f }
    private fun shellSlot(k: Int, j: Int) = shellX[k] to (shellY + shellW * 0.09f)

    override fun syncState() {
        swims.clear(); java.util.Arrays.fill(inflightShell, 0); inflightTray = 0
        java.util.Arrays.fill(shellClose, 1f); java.util.Arrays.fill(shellIn, 1f); java.util.Arrays.fill(appear, 1f)
        clearHint(); settleNow()
    }
    override fun finishAll() { syncState() }

    // ---------------- input ----------------
    override fun touch(e: MotionEvent): Boolean {
        if (e.actionMasked != MotionEvent.ACTION_DOWN || winning) return true
        val pos = game.pos
        var best = -1; var bestK = -1; var bd = Float.MAX_VALUE
        for (i in 0 until nSpots) {
            if (pos.layer[i] >= lvl.spots[i].size || appear[i] < 0.6f) continue
            val bub = lvl.spots[i][pos.layer[i]]
            val r = bubbleR(i, bub.size)
            val fl = fishLen(bub.size, r)
            for (k in bub.indices) {
                if ((pos.mask[i] shr k) and 1 == 0) continue
                val (ox, oy) = fishOff(bub.size, k, r)
                val d = dist(e.x, e.y, sx[i] + ox, sy[i] + oy + bob(i))
                if (d < fl * 0.6f && d < bd) { bd = d; best = i; bestK = k }
            }
        }
        if (best < 0) return true
        tapFish(best, bestK)
        return true
    }

    override fun perform(move: Int) = tapFish(ReefPos.spot(move), ReefPos.fish(move))

    private fun tapFish(i: Int, k: Int) {
        val pos = game.pos
        val bub = lvl.spots[i][pos.layer[i]]
        val sp = bub[k]
        val r = bubbleR(i, bub.size)
        val (ox, oy) = fishOff(bub.size, k, r)
        val fx = sx[i] + ox; val fy = sy[i] + oy + bob(i)
        if (!pos.canTap(i, k)) { trayFlash = 1f; Audio.play(Sfx.BELT_FULL); Haptics.bump(); listener.onInvalid(); return }
        val trayBefore = pos.tray.copyOf(pos.trayN)
        val shellSpBefore = IntArray(nShells) { pos.shellSpecies(it) }
        val e = game.tap(i, k) ?: return
        clearHint()
        Audio.play(Sfx.SELECT, 0.7f); Haptics.tick()
        if (e.popped) {
            appear[i] = -0.15f
            particles.emit(sx[i], sy[i], 0f, 0f, 0.4f, r, Col.alpha(Color.WHITE, 0.9f), Particles.RING)
            particles.burst(sx[i], sy[i], 12, 200 * dp, 3 * dp, intArrayOf(Color.WHITE, 0xFFBFF6FF.toInt()), Particles.BUBBLE, 0.6f)
            Audio.play(Sfx.SPLASH, 0.7f)
        }
        if (e.toTray) {
            inflightTray++
            swims.add(Swim(sp, fx, fy, -1, pos.trayN - 1, 0f))
        } else {
            inflightShell[e.toShell]++
            swims.add(Swim(sp, fx, fy, e.toShell, -1, 0f))
        }
        // tray fish that jumped into (new) shells
        val used = BooleanArray(trayBefore.size)
        for ((q, sh) in e.fromTray.withIndex()) {
            val spc = e.fromTraySpecies[q]
            var idx = -1
            for (t in trayBefore.indices) if (!used[t] && trayBefore[t] == spc) { idx = t; break }
            if (idx >= 0) used[idx] = true
            inflightShell[sh]++
            swims.add(Swim(spc, trayX(idx.coerceAtLeast(0)), trayY, sh, -1, if (sh in e.closed) 1.2f + q * 0.1f else 0.15f + q * 0.08f))
        }
        for (sh in e.closed) { shellOld[sh] = shellSpBefore[sh]; shellClose[sh] = -0.45f; shellIn[sh] = -1.1f }
        listener.onMoved()
    }

    // ---------------- animation ----------------
    override fun step(dt: Float) {
        if (trayFlash > 0) trayFlash = (trayFlash - dt * 2f).coerceAtLeast(0f)
        for (i in 0 until nSpots) if (appear[i] < 1f) appear[i] = if (appear[i] < 0f) appear[i] + dt else (appear[i] + dt / 0.35f).coerceAtMost(1f)
        for (k in 0 until nShells) {
            if (shellClose[k] < 1f) {
                val before = shellClose[k]
                shellClose[k] = if (shellClose[k] < 0f) shellClose[k] + dt else (shellClose[k] + dt / 0.6f).coerceAtMost(1f)
                if (before < 0.5f && shellClose[k] >= 0.5f) {
                    Audio.play(Sfx.JAR_DONE, 0.8f); Haptics.click()
                    particles.burst(shellX[k], shellY, 18, 220 * dp, 5 * dp, intArrayOf(0xFFFFE066.toInt(), Color.WHITE, 0xFFFFC6E6.toInt()), Particles.STAR, 0.9f)
                }
            }
            if (shellIn[k] < 1f) shellIn[k] = if (shellIn[k] < 0f) shellIn[k] + dt else (shellIn[k] + dt / 0.35f).coerceAtMost(1f)
        }
        val it = swims.iterator()
        while (it.hasNext()) {
            val sw = it.next()
            if (sw.delay > 0) { sw.delay = 0f.coerceAtLeast(sw.delay - dt); continue }
            sw.t += dt / 0.42f
            if (sw.t >= 1f) {
                it.remove()
                if (sw.toShell >= 0) { inflightShell[sw.toShell] = (inflightShell[sw.toShell] - 1).coerceAtLeast(0); Audio.play(Sfx.FLASK_DONE, 0.35f, 1.4f) }
                else { inflightTray = (inflightTray - 1).coerceAtLeast(0); Audio.play(Sfx.GOODS_PLACE, 0.6f) }
                Haptics.tick()
            }
        }
    }

    override fun ambient(dt: Float) {
        if (Random.nextFloat() < dt * 3f) particles.emit(Random.nextFloat() * w, h + 6 * dp, (Random.nextFloat() - 0.5f) * 10 * dp, -(20 + Random.nextFloat() * 30) * dp, 7f, (2 + Random.nextFloat() * 3) * dp, Col.alpha(Color.WHITE, 0.7f), Particles.BUBBLE)
    }

    // ---------------- drawing ----------------
    override fun drawBoard(c: Canvas) {
        drawShelf(c)
        for (k in 0 until nShells) drawShell(c, k)
        drawTray(c)
        for (i in 0 until nSpots) drawSpot(c, i)
        for (sw in swims) drawSwim(c, sw)
        drawHintMark(c)
    }

    private fun drawShelf(c: Canvas) {
        // a coral-stone ledge the shells rest on
        val l = shellX[0] - shellW * 0.65f; val r = shellX[nShells - 1] + shellW * 0.65f
        val y = shellY + shellW * 0.28f
        rect.set(l, y, r, y + 12 * dp)
        p.shader = LinearGradient(0f, rect.top, 0f, rect.bottom, 0xFFFFC9A8.toInt(), 0xFFD98A6A.toInt(), Shader.TileMode.CLAMP)
        c.drawRoundRect(rect, 6 * dp, 6 * dp, p); p.shader = null
        p.color = Col.alpha(Color.BLACK, 0.2f); rect.set(l + 6 * dp, y + 12 * dp, r - 6 * dp, y + 18 * dp); c.drawRoundRect(rect, 4 * dp, 4 * dp, p)
    }

    private fun drawShell(c: Canvas, k: Int) {
        val pos = game.pos
        val x = shellX[k]; val y = shellY
        val closing = shellClose[k] < 1f
        val sp = if (closing) shellOld[k] else pos.shellSpecies(k)
        val inS = if (closing) 1f else Ease.outBack(shellIn[k].coerceIn(0f, 1f))
        if (!closing && shellIn[k] < 0f) return
        c.save(); c.translate(x, y); c.scale(inS, inS)
        val hw = shellW * 0.48f
        // bottom half (pearly bowl)
        path.rewind(); path.moveTo(-hw, 0f); path.quadTo(-hw, hw * 0.75f, 0f, hw * 0.7f); path.quadTo(hw, hw * 0.75f, hw, 0f); path.close()
        p.shader = LinearGradient(0f, 0f, 0f, hw * 0.7f, 0xFFFFF2F6.toInt(), 0xFFF2B8CC.toInt(), Shader.TileMode.CLAMP)
        c.drawPath(path, p); p.shader = null
        s.color = 0xFFD98AA8.toInt(); s.strokeWidth = 2 * dp; c.drawPath(path, s)
        for (r in -2..2) c.drawLine(r * hw * 0.32f, hw * 0.02f, r * hw * 0.18f, hw * 0.62f, s)
        // the lid
        val closeK = if (closing) Ease.inOutCubic(((shellClose[k] - 0f) / 0.5f).coerceIn(0f, 1f)) else 0f
        c.save(); c.rotate(-30f * (1f - closeK), -hw, 0f)
        c.scale(1f, -1f)
        path.rewind(); path.moveTo(-hw, 0f); path.quadTo(-hw, hw * 0.75f, 0f, hw * 0.7f); path.quadTo(hw, hw * 0.75f, hw, 0f); path.close()
        p.shader = LinearGradient(0f, 0f, 0f, hw * 0.7f, 0xFFFFE0EA.toInt(), 0xFFE89AB8.toInt(), Shader.TileMode.CLAMP)
        c.drawPath(path, p); p.shader = null
        c.drawPath(path, s)
        for (r in -2..2) c.drawLine(r * hw * 0.32f, hw * 0.02f, r * hw * 0.18f, hw * 0.62f, s)
        c.restore()
        if (sp >= 0 && closeK < 0.6f) {
            // requested species (ghost) + collected fish
            val shown = if (closing) 3 else (pos.shellCount[k] - inflightShell[k]).coerceAtLeast(0)
            // one big, clear target fish, with three progress pearls under it
            p.color = Col.alpha(0xFF0A2A4A.toInt(), 0.18f); c.drawOval(-hw * 0.62f, -hw * 0.05f, hw * 0.62f, hw * 0.5f, p)
            val big = FishPainter.bitmap(sp, (hw * 1.25f).toInt(), true, false, colorBlind)
            c.drawBitmap(big, -big.width / 2f, hw * 0.18f - big.height / 2f, bmp)
            for (j in 0 until 3) {
                val px = (j - 1) * hw * 0.24f; val py = hw * 0.52f
                p.color = if (j < shown) 0xFFFFE066.toInt() else Col.alpha(Color.WHITE, 0.45f)
                c.drawCircle(px, py, hw * 0.075f, p)
                if (j < shown) { p.color = Col.alpha(Color.WHITE, 0.8f); c.drawCircle(px - hw * 0.025f, py - hw * 0.025f, hw * 0.025f, p) }
            }
            bmp.alpha = 255
            if (!closing) {
                rect.set(-hw * 0.4f, hw * 0.7f, hw * 0.4f, hw * 1.08f)
                p.color = if (shown > 0) 0xFF22A86A.toInt() else 0xFF2A4A8A.toInt(); c.drawRoundRect(rect, hw * 0.19f, hw * 0.19f, p)
                s.color = Col.alpha(Color.WHITE, 0.8f); s.strokeWidth = 1.5f * dp; c.drawRoundRect(rect, hw * 0.19f, hw * 0.19f, s)
                tp.color = Color.WHITE; tp.textSize = hw * 0.28f; c.drawText("$shown/3", 0f, hw * 0.99f, tp)
            }
        } else if (sp < 0) {
            // all requests done: pearl
            p.shader = RadialGradient(-hw * 0.1f, hw * 0.1f, hw * 0.3f, Color.WHITE, 0xFFD8D0F0.toInt(), Shader.TileMode.CLAMP)
            c.drawCircle(0f, hw * 0.2f, hw * 0.22f, p); p.shader = null
        }
        c.restore()
    }

    private fun drawTray(c: Canvas) {
        val pos = game.pos
        val capN = pos.trayCap
        val warn = trayFlash > 0 || pos.trayN >= capN - 1
        val l = trayX(0) - cell * 0.55f; val r = trayX(capN - 1) + cell * 0.55f
        rect.set(l, trayY - cell * 0.55f, r, trayY + cell * 0.55f)
        p.color = Col.alpha(if (warn) Col.mix(0xFFFF5A6E.toInt(), 0xFF0A2A4A.toInt(), 1f - trayFlash) else 0xFF0A2A4A.toInt(), 0.55f)
        c.drawRoundRect(rect, 12 * dp, 12 * dp, p)
        s.color = Col.alpha(Color.WHITE, 0.55f); s.strokeWidth = 2 * dp; c.drawRoundRect(rect, 12 * dp, 12 * dp, s)
        val shown = pos.trayN - inflightTray
        for (i in 0 until capN) {
            val x = trayX(i)
            rect.set(x - cell * 0.46f, trayY - cell * 0.46f, x + cell * 0.46f, trayY + cell * 0.46f)
            p.color = Col.alpha(Color.WHITE, 0.12f); c.drawRoundRect(rect, 8 * dp, 8 * dp, p)
            if (i >= lvl.tray) { s.color = Col.alpha(0xFF7CFFB2.toInt(), 0.8f); s.strokeWidth = 2 * dp; c.drawRoundRect(rect, 8 * dp, 8 * dp, s) }
            if (i < shown) {
                val b = FishPainter.bitmap(pos.tray[i], (cell * 0.8f).toInt(), true, false, colorBlind)
                c.drawBitmap(b, x - b.width / 2f, trayY - b.height / 2f, bmp)
            }
        }
    }

    private fun drawSpot(c: Canvas, i: Int) {
        val pos = game.pos
        val layers = lvl.spots[i]
        val L = pos.layer[i]
        if (L >= layers.size) return
        val y0 = sy[i] + bob(i)
        // deeper bubbles peek from behind
        val deep = layers.size - L - 1
        for (d in minOf(deep, 2) downTo 1) {
            val dx = R * 0.28f * d; val dy = -R * 0.24f * d
            val rr = bubbleR(i, layers[L + d].size) * (1f - 0.12f * d)
            drawBubbleShell(c, sx[i] + dx, y0 + dy, rr, 0.35f)
            if (lvl.hiddenDeep) { tp.color = Col.alpha(Color.WHITE, 0.45f); tp.textSize = rr * 0.5f; c.drawText("?", sx[i] + dx + rr * 0.45f, y0 + dy - rr * 0.35f, tp) }
            else {
                val sp0 = layers[L + d][0]
                val b = FishPainter.bitmap(sp0, (rr * 0.6f).toInt(), true, false, false)
                bmp.alpha = 90; c.drawBitmap(b, sx[i] + dx + rr * 0.4f - b.width / 2f, y0 + dy - rr * 0.4f - b.height / 2f, bmp); bmp.alpha = 255
            }
        }
        val a = appear[i]
        if (a < 0f) return
        val e = Ease.outBack(a.coerceIn(0f, 1f))
        val bub = layers[L]
        val r = bubbleR(i, bub.size) * (0.6f + 0.4f * e)
        drawBubbleShell(c, sx[i], y0, r, 1f)
        val fl = fishLen(bub.size, r)
        for (k in bub.indices) {
            if ((pos.mask[i] shr k) and 1 == 0) continue
            val (ox, oy) = fishOff(bub.size, k, r)
            val face = ((i + k) % 2 == 0)
            val wig = sin(time * 4f + i + k * 1.3f)
            FishPainter.draw(c, sx[i] + ox + wig * 1.5f * dp, y0 + oy, fl, bub[k], face, wig, false, colorBlind)
        }
        if (deep > 0) {
            tp.color = Color.WHITE; tp.textSize = 12 * dp
            p.color = Col.alpha(0xFF0A2A4A.toInt(), 0.7f); c.drawCircle(sx[i] + r * 0.78f, y0 + r * 0.72f, 10 * dp, p)
            c.drawText("+$deep", sx[i] + r * 0.78f, y0 + r * 0.72f + 4 * dp, tp)
        }
    }

    private fun drawBubbleShell(c: Canvas, x: Float, y: Float, r: Float, alpha: Float) {
        p.shader = RadialGradient(x, y, r, intArrayOf(Col.alpha(Color.WHITE, 0.04f * alpha), Col.alpha(0xFFBFF6FF.toInt(), 0.12f * alpha), Col.alpha(Color.WHITE, 0.32f * alpha)), floatArrayOf(0f, 0.75f, 1f), Shader.TileMode.CLAMP)
        c.drawCircle(x, y, r, p); p.shader = null
        s.color = Col.alpha(Color.WHITE, 0.55f * alpha); s.strokeWidth = 1.8f * dp; c.drawCircle(x, y, r, s)
        s.color = Col.alpha(Color.WHITE, 0.75f * alpha); s.strokeWidth = r * 0.07f
        rect.set(x - r * 0.72f, y - r * 0.72f, x + r * 0.72f, y + r * 0.72f); c.drawArc(rect, 200f, 50f, false, s)
        p.color = Col.alpha(Color.WHITE, 0.8f * alpha); c.drawCircle(x + r * 0.5f, y - r * 0.55f, r * 0.07f, p)
    }

    private fun drawSwim(c: Canvas, sw: Swim) {
        if (sw.delay > 0) return
        val e = Ease.inOutCubic(sw.t.coerceIn(0f, 1f))
        val (tx, ty) = if (sw.toShell >= 0) shellSlot(sw.toShell, (game.pos.shellCount[sw.toShell] - inflightShell[sw.toShell]).coerceIn(0, 2)) else trayX(sw.trayIdx) to trayY
        val x = lerp(sw.fx, tx, e); val y = lerp(sw.fy, ty, e) - sin(e * Math.PI.toFloat()) * 60 * dp
        val len = lerp(R * 0.75f, if (sw.toShell >= 0) shellW * 0.3f else cell * 0.8f, e)
        FishPainter.draw(c, x, y, len, sw.sp, tx >= sw.fx, sin(time * 18f), false, colorBlind)
        if (Random.nextFloat() < 0.3f) particles.emit(x, y, 0f, -20 * dp, 0.5f, 2 * dp, Col.alpha(Color.WHITE, 0.8f), Particles.BUBBLE)
    }

    private fun drawHintMark(c: Canvas) {
        val m = hint
        if (m < 0) return
        val i = ReefPos.spot(m); val k = ReefPos.fish(m)
        if (i >= nSpots || game.pos.layer[i] >= lvl.spots[i].size) return
        val bub = lvl.spots[i][game.pos.layer[i]]
        if (k >= bub.size) return
        val r = bubbleR(i, bub.size)
        val (ox, oy) = fishOff(bub.size, k, r)
        val pulse = 0.5f + 0.5f * sin(hintT * 6f)
        s.color = Col.alpha(0xFFFFE066.toInt(), 0.5f + 0.45f * pulse); s.strokeWidth = 4 * dp
        c.drawCircle(sx[i] + ox, sy[i] + oy + bob(i), fishLen(bub.size, r) * (0.62f + 0.06f * pulse), s)
    }

    @Suppress("unused") private fun keep() = ReefLevel.PER_SHELL
}
