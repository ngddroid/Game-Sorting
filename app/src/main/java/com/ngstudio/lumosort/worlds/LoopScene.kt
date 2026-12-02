package com.ngstudio.lumosort.worlds

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.view.MotionEvent
import com.ngstudio.core.World
import com.ngstudio.core.loop.LoopGame
import com.ngstudio.core.sort.Locks
import com.ngstudio.lumosort.audio.Audio
import com.ngstudio.lumosort.audio.Haptics
import com.ngstudio.lumosort.audio.Sfx
import com.ngstudio.lumosort.engine.CandyPainter
import com.ngstudio.lumosort.engine.Col
import com.ngstudio.lumosort.engine.Ease
import com.ngstudio.lumosort.engine.Palette
import com.ngstudio.lumosort.engine.Particles
import com.ngstudio.lumosort.engine.dist
import com.ngstudio.lumosort.engine.fillPaint
import com.ngstudio.lumosort.engine.lerp
import com.ngstudio.lumosort.engine.strokePaint
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/** Candy Loop: glass canisters dock on a conveyor loop; gumballs ride the belt into matching canisters. */
class LoopScene(val game: LoopGame, listener: SceneListener, variant: Int, chapter: Int) : PuzzleBase(World.LOOP, listener, variant, chapter) {
    private val n = game.n
    private val cap = game.cap
    private val jx = FloatArray(n); private val jy = FloatArray(n)   // jar mouth centre (on the belt edge)
    private val top = BooleanArray(n)                               // true = docked above the belt (drawn upside down)
    private val dockS = FloatArray(n)
    private val pending = IntArray(n)
    private val shake = FloatArray(n)
    private val bounce = FloatArray(n)
    private val glow = FloatArray(n)
    private val lidT = FloatArray(n) { 1f }
    private var jw = 40f; private var jh = 120f
    private var bw = 24f
    private val belt = RectF()
    private val track = Path()
    private val pm = PathMeasure()
    private var trackLen = 1f
    private val pt = FloatArray(2)
    private var beltFlash = 0f

    private class VU(val color: Int, var s: Float, var state: Int, var delay: Float, val jar: Int, val seed: Int) {
        var t = 0f; var target = -1; var x = 0f; var y = 0f
    }
    private val units = ArrayList<VU>()
    private var seedCounter = 0

    private val p = fillPaint()
    private val s = strokePaint(Color.WHITE, 2f)
    private val path = Path()
    private val rect = RectF()
    private val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }

    fun isVisible(j: Int) = !(Locks.type(game.pos.lockSpec[j]) == Locks.BOOSTER && game.pos.extra == 0)
    private val visible get() = (0 until n).filter { isVisible(it) }

    override val animating get() = units.any { it.state != RIDE } || pending.any { it > 0 }

    override fun layout() {
        val order = visible
        val cnt = order.size.coerceAtLeast(1)
        val perTop = ceil(cnt / 2f).toInt()
        val perRow = perTop.coerceAtLeast(cnt - perTop)
        val areaTop = topInset + 12 * dp
        val areaBottom = h - bottomInset - 8 * dp
        val availH = areaBottom - areaTop
        jw = min(w * 0.86f / (perRow * 1.22f), 66 * dp)
        jh = jw * (0.5f * cap + 0.7f)
        var beltH = availH - 2 * jh - 24 * dp
        if (beltH < jw * 2.4f) { // shrink jars to keep a healthy belt
            val k = (availH - jw * 2.4f - 24 * dp) / (2 * jh)
            if (k < 1f) { jw *= k.coerceAtLeast(0.55f); jh = jw * (0.5f * cap + 0.7f) }
            beltH = (availH - 2 * jh - 24 * dp).coerceAtLeast(jw * 2f)
        }
        bw = jw * 0.62f
        val beltTop = areaTop + jh + 12 * dp + (availH - 2 * jh - 24 * dp - beltH) / 2f
        belt.set(w * 0.05f, beltTop, w * 0.95f, beltTop + beltH)
        val cr = min(bw * 1.6f, beltH / 2f - 2 * dp)
        track.rewind()
        rect.set(belt.left + bw / 2, belt.top + bw / 2, belt.right - bw / 2, belt.bottom - bw / 2)
        track.addRoundRect(rect, cr, cr, Path.Direction.CW)
        pm.setPath(track, true)
        trackLen = pm.length
        for ((idx, j) in order.withIndex()) {
            val isTop = idx < perTop
            val inRow = if (isTop) perTop else cnt - perTop
            val col = if (isTop) idx else idx - perTop
            val span = w * 0.8f
            val x = w / 2 - span / 2 + span * (col + 0.5f) / inRow
            top[j] = isTop
            jx[j] = x; jy[j] = if (isTop) belt.top else belt.bottom
            dockS[j] = nearestS(x, if (isTop) belt.top + bw / 2 else belt.bottom - bw / 2)
        }
        for (j in 0 until n) if (j !in order) { jx[j] = w / 2; jy[j] = h + jh; top[j] = false }
        rebuildBelt()
    }

    private fun nearestS(x: Float, y: Float): Float {
        var best = 0f; var bd = Float.MAX_VALUE
        for (i in 0 until 400) {
            val sv = i / 400f
            pm.getPosTan(sv * trackLen, pt, null)
            val d = dist(pt[0], pt[1], x, y)
            if (d < bd) { bd = d; best = sv }
        }
        return best
    }

    private fun pos(sv: Float): FloatArray { pm.getPosTan(((sv % 1f + 1f) % 1f) * trackLen, pt, null); return pt }

    /** Recreates the riding units from the logical queue (after undo / restore). */
    private fun rebuildBelt() {
        units.clear()
        val q = game.pos
        for (i in 0 until q.qn) units.add(VU(q.queue[i], i / q.qn.coerceAtLeast(1).toFloat(), RIDE, 0f, -1, seedCounter++))
        java.util.Arrays.fill(pending, 0)
    }

    override fun syncState() { clearHint(); rebuildBelt(); settleNow() }
    override fun finishAll() { rebuildBelt() }

    // ---------------- input ----------------
    private fun jarAt(x: Float, y: Float): Int {
        for (j in visible) {
            val l = jx[j] - jw * 0.7f; val r = jx[j] + jw * 0.7f
            val t = if (top[j]) jy[j] - jh - 6 * dp else jy[j] - 6 * dp
            val b = if (top[j]) jy[j] + 6 * dp else jy[j] + jh + 6 * dp
            if (x in l..r && y in t..b) return j
        }
        return -1
    }

    override fun touch(e: MotionEvent): Boolean {
        if (e.actionMasked != MotionEvent.ACTION_DOWN || winning) return true
        val j = jarAt(e.x, e.y)
        if (j < 0) return true
        tapJar(j)
        return true
    }

    override fun perform(move: Int) = tapJar(move)

    private fun tapJar(j: Int) {
        val pos = game.pos
        if (pos.h[j] > 0 && !pos.isLocked(j) && !pos.uniformFull(j) && pos.qn + pos.runLength(j) > pos.beltCap) {
            beltFlash = 1f; shake[j] = 0.35f; Audio.play(Sfx.BELT_FULL); Haptics.bump(); listener.onInvalid(); return
        }
        val r = game.tap(j)
        if (r == null) { shake[j] = 0.35f; Audio.play(Sfx.INVALID); Haptics.bump(); listener.onInvalid(); return }
        clearHint()
        bounce[j] = 1f; lidT[j] = 0f
        Audio.play(Sfx.CANDY_POUR); Haptics.tick()
        // spawn the poured units at the jar mouth
        val spawned = ArrayList<VU>()
        for (k in 0 until r.count) {
            val u = VU(r.color, dockS[j] - k * 0.018f, SPAWN, k * 0.07f, j, seedCounter++)
            u.x = jx[j]; u.y = jy[j]
            units.add(u); spawned.add(u)
        }
        // assign deliveries: oldest matching units first
        for (d in r.deliveries) {
            var left = d.count
            for (u in units) {
                if (left == 0) break
                if (u.target >= 0 || u.color != d.color || (u.state != RIDE && u.state != SPAWN)) continue
                u.target = d.jar; left--
                pending[d.jar]++
            }
        }
        for (u in r.unlocked) glow[u] = 1.2f
        listener.onMoved()
    }

    // ---------------- animation ----------------
    override fun step(dt: Float) {
        for (j in 0 until n) {
            if (shake[j] > 0) shake[j] = (shake[j] - dt).coerceAtLeast(0f)
            if (bounce[j] > 0) bounce[j] = (bounce[j] - dt * 3f).coerceAtLeast(0f)
            if (glow[j] > 0) glow[j] = (glow[j] - dt * 0.8f).coerceAtLeast(0f)
            if (lidT[j] < 1f) lidT[j] = (lidT[j] + dt * 2.5f).coerceAtMost(1f)
        }
        if (beltFlash > 0) beltFlash = (beltFlash - dt * 2f).coerceAtLeast(0f)
        val it = units.iterator()
        while (it.hasNext()) {
            val u = it.next()
            when (u.state) {
                SPAWN -> {
                    if (u.delay > 0) { u.delay -= dt; continue }
                    u.t += dt / 0.28f
                    val bp = pos(u.s)
                    val e = Ease.outCubic(u.t.coerceAtMost(1f))
                    u.x = lerp(jx[u.jar], bp[0], e); u.y = lerp(jy[u.jar], bp[1], e)
                    if (u.t >= 1f) { u.state = if (u.target >= 0) TRAVEL else RIDE; u.t = 0f }
                }
                RIDE -> if (u.target >= 0) u.state = TRAVEL else u.s += dt * RIDE_SPEED
                TRAVEL -> {
                    val target = dockS[u.target]
                    var d = (target - u.s) % 1f; if (d < 0) d += 1f
                    val stepS = dt * TRAVEL_SPEED
                    if (d <= stepS) { u.s = target; u.state = HOP; u.t = 0f; val bp = pos(u.s); u.x = bp[0]; u.y = bp[1] }
                    else u.s += stepS
                }
                HOP -> {
                    u.t += dt / 0.24f
                    if (u.t >= 1f) {
                        val j = u.target
                        pending[j] = (pending[j] - 1).coerceAtLeast(0)
                        Audio.play(Sfx.CANDY_LAND, 0.8f); Haptics.tick()
                        particles.burst(jx[j], jy[j], 5, 90 * dp, 3 * dp, intArrayOf(Palette.light(u.color.toPaletteIndex()), Color.WHITE), Particles.STAR, 0.4f)
                        if (pending[j] == 0 && game.pos.uniformFull(j)) {
                            lidT[j] = 0f; glow[j] = 1.2f; bounce[j] = 1f
                            Audio.play(Sfx.JAR_DONE, 0.8f); Haptics.click()
                            particles.burst(jx[j], if (top[j]) jy[j] - jh / 2 else jy[j] + jh / 2, 18, 220 * dp, 5 * dp, intArrayOf(0xFFFFE066.toInt(), Color.WHITE, Palette.of(u.color)), Particles.STAR, 0.9f)
                        }
                        it.remove()
                    }
                }
            }
        }
        // keep riders evenly spaced: gently push apart units that bunch up
        val riders = units.filter { it.state == RIDE }.sortedBy { (it.s % 1f + 1f) % 1f }
        if (riders.size > 1) {
            val gap = 1f / riders.size
            for (k in riders.indices) {
                val a = riders[k]; val b = riders[(k + 1) % riders.size]
                var d = (b.s - a.s) % 1f; if (d < 0) d += 1f
                if (d < gap * 0.8f) a.s -= dt * 0.05f
            }
        }
    }

    private fun Int.toPaletteIndex() = this

    override fun ambient(dt: Float) {
        if (Random.nextFloat() < dt * 1.5f) particles.emit(Random.nextFloat() * w, h + 6 * dp, 0f, -(14 + Random.nextFloat() * 18) * dp, 8f, (2 + Random.nextFloat() * 3) * dp, Col.alpha(glowColor, 0.7f), Particles.GLOW)
    }

    // ---------------- drawing ----------------
    override fun drawBoard(c: Canvas) {
        drawBelt(c)
        for (j in visible) drawJar(c, j)
        for (u in units) drawUnit(c, u)
        drawHintMark(c)
    }

    private fun drawBelt(c: Canvas) {
        // base plate under the loop
        p.color = Col.alpha(Color.BLACK, 0.22f)
        rect.set(belt.left + 4 * dp, belt.top + 8 * dp, belt.right + 4 * dp, belt.bottom + 8 * dp); c.drawRoundRect(rect, bw * 1.8f, bw * 1.8f, p)
        s.pathEffect = null; s.strokeCap = Paint.Cap.ROUND
        s.color = 0xFF7A5CC8.toInt(); s.strokeWidth = bw + 8 * dp; c.drawPath(track, s)
        s.color = 0xFFF4EEFF.toInt(); s.strokeWidth = bw; c.drawPath(track, s)
        // moving candy-cane stripes
        s.color = Col.alpha(0xFFFF8FC6.toInt(), 0.55f); s.strokeWidth = bw * 0.86f; s.strokeCap = Paint.Cap.BUTT
        s.pathEffect = DashPathEffect(floatArrayOf(bw * 0.35f, bw * 0.55f), -time * RIDE_SPEED * trackLen)
        c.drawPath(track, s); s.pathEffect = null; s.strokeCap = Paint.Cap.ROUND
        // rails
        s.color = Col.alpha(Color.WHITE, 0.9f); s.strokeWidth = 2 * dp
        rect.set(belt.left, belt.top, belt.right, belt.bottom); c.drawRoundRect(rect, bw * 1.9f, bw * 1.9f, s)
        rect.set(belt.left + bw, belt.top + bw, belt.right - bw, belt.bottom - bw)
        if (rect.height() > 0) c.drawRoundRect(rect, bw, bw, s)
        // inner panel + belt counter
        if (rect.height() > bw) {
            p.color = Color.WHITE; p.shader = LinearGradient(0f, rect.top, 0f, rect.bottom, Col.alpha(accent, 0.16f), Col.alpha(accent, 0.05f), Shader.TileMode.CLAMP)
            c.drawRoundRect(rect, bw, bw, p); p.shader = null
            val q = game.pos.qn; val capB = game.pos.beltCap
            val warn = beltFlash > 0 || q >= capB
            val cx = rect.centerX(); val cy = rect.centerY()
            val pillW = 120 * dp; val pillH = 40 * dp
            rect.set(cx - pillW / 2, cy - pillH / 2, cx + pillW / 2, cy + pillH / 2)
            p.color = if (warn) Col.mix(0xFFFF5A6E.toInt(), Color.WHITE, 1f - beltFlash) else Col.alpha(Color.WHITE, 0.85f)
            c.drawRoundRect(rect, pillH / 2, pillH / 2, p)
            CandyPainter.ball(c, rect.left + pillH / 2, cy, pillH * 0.3f, 0xFFFF6FB5.toInt())
            tp.color = if (warn && beltFlash > 0.3f) Color.WHITE else 0xFF3A1F6E.toInt(); tp.textSize = 18 * dp
            c.drawText("$q / $capB", cx + 12 * dp, cy + 6.5f * dp, tp)
            // slot dots
            val dotR = 3.2f * dp
            for (k in 0 until capB) {
                p.color = if (k < q) 0xFFFF6FB5.toInt() else Col.alpha(Color.WHITE, 0.6f)
                c.drawCircle(cx - (capB - 1) * dotR * 1.6f + k * dotR * 3.2f, cy + pillH * 0.85f, dotR, p)
            }
        }
        // direction chevrons on the straight parts
        s.color = Col.alpha(0xFF7A5CC8.toInt(), 0.5f); s.strokeWidth = 2.2f * dp
        val ch = bw * 0.18f
        for (k in 0 until 4) {
            val x = belt.left + (belt.width()) * (0.2f + k * 0.2f)
            val ty = belt.top + bw / 2; val by = belt.bottom - bw / 2
            c.drawLine(x - ch, ty - ch, x + ch * 0.4f, ty, s); c.drawLine(x - ch, ty + ch, x + ch * 0.4f, ty, s)
            c.drawLine(x + ch, by - ch, x - ch * 0.4f, by, s); c.drawLine(x + ch, by + ch, x - ch * 0.4f, by, s)
        }
    }

    private fun drawJar(c: Canvas, j: Int) {
        val pos = game.pos
        val shk = if (shake[j] > 0) sin(shake[j] * 60f) * 6 * dp * (shake[j] / 0.35f) else 0f
        val bnc = 1f + sin(bounce[j] * Math.PI.toFloat()) * 0.06f
        c.save()
        c.translate(jx[j] + shk, jy[j])
        if (top[j]) c.rotate(180f)
        c.scale(bnc, bnc)
        // local coords: mouth at y=0, body extends to y=jh (downwards)
        val hw = jw / 2
        // shadow
        p.color = Col.alpha(Color.BLACK, 0.2f); rect.set(-hw * 1.05f, 6 * dp, hw * 1.15f, jh + 8 * dp); c.drawRoundRect(rect, hw, hw, p)
        // glow
        if (glow[j] > 0) { s.color = Col.alpha(0xFFFFE066.toInt(), 0.55f * min(1f, glow[j])); s.strokeWidth = 8 * dp; rect.set(-hw, 4 * dp, hw, jh); c.drawRoundRect(rect, hw * 0.9f, hw * 0.9f, s) }
        // glass body
        rect.set(-hw, 4 * dp, hw, jh)
        p.color = Color.WHITE; p.shader = LinearGradient(-hw, 0f, hw, 0f, intArrayOf(Col.alpha(Color.WHITE, 0.32f), Col.alpha(Color.WHITE, 0.12f), Col.alpha(Color.WHITE, 0.28f)), null, Shader.TileMode.CLAMP)
        c.drawRoundRect(rect, hw * 0.9f, hw * 0.9f, p); p.shader = null
        // contents: unit 0 at the far end (y = jh), last unit near the mouth
        val shown = (pos.h[j] - pending[j]).coerceAtLeast(0)
        val innerTop = 4 * dp + jw * 0.28f
        val uh = (jh - innerTop - jw * 0.12f) / cap
        for (k in 0 until shown) {
            val col = pos.cells[j * cap + k]
            val cy = jh - jw * 0.12f - (k + 0.5f) * uh
            CandyPainter.row(c, 0f, cy, jw * 0.84f, Palette.of(col), game.isHidden(j, k), colorBlind, k % 2 == 0)
        }
        // glass edge + highlights
        s.color = Col.alpha(Color.WHITE, 0.85f); s.strokeWidth = 2.2f * dp; c.drawRoundRect(rect, hw * 0.9f, hw * 0.9f, s)
        s.color = Col.alpha(Color.WHITE, 0.5f); s.strokeWidth = jw * 0.07f; c.drawLine(-hw * 0.55f, jh * 0.2f, -hw * 0.55f, jh * 0.8f, s)
        // collar (mouth) at the belt end
        val done = pos.uniformFull(j) && pending[j] == 0
        val collarCol = if (done) 0xFFFFC23D.toInt() else 0xFFB28DFF.toInt()
        rect.set(-hw * 1.08f, -2 * dp, hw * 1.08f, jw * 0.3f)
        p.shader = LinearGradient(0f, rect.top, 0f, rect.bottom, Col.light(collarCol, 0.3f), Col.dark(collarCol, 0.2f), Shader.TileMode.CLAMP)
        c.drawRoundRect(rect, jw * 0.12f, jw * 0.12f, p); p.shader = null
        s.color = Col.alpha(Color.WHITE, 0.7f); s.strokeWidth = 1.4f * dp; c.drawLine(-hw * 0.9f, 2 * dp, hw * 0.9f, 2 * dp, s)
        if (done) {
            // bow on a sealed, finished canister
            val lt = Ease.outBack(lidT[j])
            c.save(); c.translate(0f, jh * 0.55f); c.scale(lt, lt)
            p.color = 0xFFFF5A8A.toInt()
            path.rewind(); path.moveTo(0f, 0f); path.lineTo(-hw * 0.8f, -hw * 0.45f); path.lineTo(-hw * 0.8f, hw * 0.45f); path.close(); c.drawPath(path, p)
            path.rewind(); path.moveTo(0f, 0f); path.lineTo(hw * 0.8f, -hw * 0.45f); path.lineTo(hw * 0.8f, hw * 0.45f); path.close(); c.drawPath(path, p)
            p.color = 0xFFFFE066.toInt(); c.drawCircle(0f, 0f, hw * 0.22f, p)
            c.restore()
        }
        if (pos.isLocked(j) && Locks.type(pos.lockSpec[j]) == Locks.COLOR) drawWrap(c, j, hw)
        c.restore()
    }

    /** Sealed canister: wrapped in ribbon with a tag showing the colour that opens it. */
    private fun drawWrap(c: Canvas, j: Int, hw: Float) {
        rect.set(-hw, 4 * dp, hw, jh)
        p.color = Col.alpha(0xFFFFF4FA.toInt(), 0.72f); c.drawRoundRect(rect, hw * 0.9f, hw * 0.9f, p)
        p.color = 0xFFFF5A8A.toInt()
        c.drawRect(-hw * 0.18f, 4 * dp, hw * 0.18f, jh, p)
        c.drawRect(-hw, jh * 0.5f - hw * 0.18f, hw, jh * 0.5f + hw * 0.18f, p)
        val key = Locks.value(game.pos.lockSpec[j])
        val ty = jh * 0.5f
        p.color = Color.WHITE; c.drawCircle(0f, ty, hw * 0.48f, p)
        c.save(); if (top[j]) c.rotate(180f, 0f, ty)
        CandyPainter.ball(c, 0f, ty, hw * 0.36f, Palette.of(key))
        if (colorBlind) Palette.drawSymbol(c, key, 0f, ty, hw * 0.18f)
        c.restore()
    }

    private fun drawUnit(c: Canvas, u: VU) {
        if (u.state == SPAWN && u.delay > 0) return
        val r = jw * 0.15f
        var x: Float; var y: Float
        when (u.state) {
            SPAWN -> { x = u.x; y = u.y }
            HOP -> {
                val e = Ease.inOutCubic(u.t.coerceIn(0f, 1f))
                x = lerp(u.x, jx[u.target], e); y = lerp(u.y, jy[u.target], e) - sin(e * Math.PI.toFloat()) * jw * 0.6f
            }
            else -> { val bp = pos(u.s); x = bp[0]; y = bp[1] }
        }
        val col = Palette.of(u.color)
        // a little cluster of three gumballs
        val a = (u.seed * 1.7f) % 6.28f + time * 0.6f
        val rr = r * 0.78f
        for (k in 0 until 6) {
            val ang = a + k * 1.047f
            val d = if (k % 2 == 0) rr * 1.05f else rr * 0.55f
            CandyPainter.ball(c, x + kotlin.math.cos(ang) * d, y + sin(ang) * d * 0.7f, rr, col, false, (u.seed + k) % 3)
        }
        CandyPainter.ball(c, x, y - rr * 0.2f, rr, col, false, u.seed % 3)
        if (colorBlind) Palette.drawSymbol(c, u.color, x, y, r * 0.45f)
    }

    private fun drawHintMark(c: Canvas) {
        val j = hint
        if (j < 0 || j >= n) return
        val pulse = 0.5f + 0.5f * sin(hintT * 6f)
        val cy = if (top[j]) jy[j] - jh / 2 else jy[j] + jh / 2
        s.color = Col.alpha(0xFFFFE066.toInt(), 0.5f + 0.4f * pulse); s.strokeWidth = 5 * dp
        rect.set(jx[j] - jw * 0.75f, cy - jh * 0.6f, jx[j] + jw * 0.75f, cy + jh * 0.6f)
        c.drawRoundRect(rect, jw * 0.6f, jw * 0.6f, s)
        // pointing hand
        val hx = jx[j] + jw * 0.55f; val hy = cy + jh * 0.25f + pulse * 6 * dp
        p.color = Color.WHITE; c.drawCircle(hx, hy, 11 * dp, p)
        p.color = 0xFF3A1F6E.toInt(); c.drawCircle(hx, hy, 4 * dp, p)
    }

    override fun celebrate() {
        super.celebrate()
        for (j in visible) { bounce[j] = 1f; glow[j] = 1.2f }
    }

    @Suppress("unused") private fun keep() = RadialGradient(0f, 0f, 1f, 0, 0, Shader.TileMode.CLAMP)

    companion object {
        const val SPAWN = 0; const val RIDE = 1; const val TRAVEL = 2; const val HOP = 3
        const val RIDE_SPEED = 0.05f
        const val TRAVEL_SPEED = 0.55f
    }
}
