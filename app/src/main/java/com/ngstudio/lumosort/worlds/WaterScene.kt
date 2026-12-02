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
import com.ngstudio.lumosort.engine.Backdrops
import com.ngstudio.lumosort.engine.Col
import com.ngstudio.lumosort.engine.Ease
import com.ngstudio.lumosort.engine.FlaskGeom
import com.ngstudio.lumosort.engine.Palette
import com.ngstudio.lumosort.engine.Particles
import com.ngstudio.lumosort.engine.fillPaint
import com.ngstudio.lumosort.engine.lerp
import com.ngstudio.lumosort.engine.strokePaint
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/** Aqua Lab: glass flasks with level-preserving liquid and real tilted pours. */
class WaterScene(game: SortGame, listener: SceneListener, variant: Int, chapter: Int, private val flaskShape: Int) :
    SortScene(World.WATER, game, listener, variant, chapter) {

    private var geom: FlaskGeom? = null
    private var tw = 40f
    private var th = 120f
    private var rows = 1
    private val rowOf = IntArray(n)

    // drawing overrides for the tube being poured
    private val drawX = FloatArray(n); private val drawY = FloatArray(n); private val drawAng = FloatArray(n)
    private val overridden = BooleanArray(n)
    private val adjust = FloatArray(n)
    private val adjColor = IntArray(n)
    private val wave = FloatArray(n)
    private val surfaceY = FloatArray(n)
    private val cork = FloatArray(n) { 1f }
    /** Flask became complete by a move whose pour is still animating: no cork until the liquid has landed. */
    private val corkPending = BooleanArray(n)
    private val wasComplete = BooleanArray(n)

    private val caustics = Backdrops.Caustics()
    private val p = fillPaint()
    private val glassBack = fillPaint()
    private val glassLine = strokePaint(Color.WHITE, 2f)
    private val shade = Paint(Paint.ANTI_ALIAS_FLAG)
    private var shadeShader: Shader? = null
    private val path = Path()
    private val rect = RectF()
    private val qPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }

    private val layColor = IntArray(16); private val layHidden = BooleanArray(16); private val layUnits = FloatArray(16)
    private val cum = FloatArray(16); private val ys = FloatArray(16)
    private var bubbleTimer = 0f

    init {
        for (i in 0 until n) wasComplete[i] = game.isComplete(i)
    }

    override fun dispose() { super.dispose(); caustics.release() }

    override fun layout(order: List<Int>) {
        val top = topInset + 24 * dp
        val bottom = h - bottomInset - 12 * dp
        val availH = bottom - top
        val availW = w * 0.94f
        val count = order.size.coerceAtLeast(1)
        var bestTw = 0f; var bestRows = 1
        for (r in 1..3) {
            val per = ceil(count / r.toFloat()).toInt()
            val twW = availW / (per + (per - 1) * 0.5f)
            val unitsTall = cap * 0.66f + 1.05f
            val twH = availH / (r * unitsTall + (r - 1) * 1.1f + 1.45f)
            val t = min(twW, twH).coerceAtMost(78 * dp)
            if (t > bestTw * 1.05f) { bestTw = t; bestRows = r }
        }
        tw = bestTw; rows = bestRows
        th = tw * (cap * 0.66f + 1.05f)
        geom = FlaskGeom(flaskShape, tw, th)
        glassBack.color = Color.WHITE; glassBack.shader = LinearGradient(-tw / 2, 0f, tw / 2, 0f, intArrayOf(Col.alpha(Color.WHITE, 0.10f), Col.alpha(Color.WHITE, 0.04f), Col.alpha(Color.WHITE, 0.12f)), null, Shader.TileMode.CLAMP)
        shadeShader = LinearGradient(-tw / 2, 0f, tw / 2, 0f, intArrayOf(Col.alpha(Color.BLACK, 0.28f), Col.alpha(Color.BLACK, 0f), Col.alpha(Color.WHITE, 0.10f), Col.alpha(Color.BLACK, 0f), Col.alpha(Color.BLACK, 0.32f)), floatArrayOf(0f, 0.2f, 0.42f, 0.7f, 1f), Shader.TileMode.CLAMP)
        val per = ceil(count / rows.toFloat()).toInt()
        val gapY = tw * 1.1f
        val blockH = rows * th + (rows - 1) * gapY
        val startY = top + tw * 1.3f + (availH - tw * 1.3f - blockH) / 2f
        for ((idx, i) in order.withIndex()) {
            val r = idx / per
            val inRow = if (r == rows - 1) count - r * per else per
            val col = idx % per
            val rowW = inRow * tw + (inRow - 1) * tw * 0.5f
            val x0 = (w - rowW) / 2f + tw / 2f
            tgtX[i] = x0 + col * tw * 1.5f
            tgtY[i] = startY + r * (th + gapY)
            rowOf[i] = r
        }
        // hidden spare sits where it will appear
        for (i in 0 until n) if (i !in order) { tgtX[i] = w / 2; tgtY[i] = h + th }
    }

    override fun hit(x: Float, y: Float): Int {
        var best = -1
        for (i in visible) {
            val l = curX[i] - tw * 0.85f; val r = curX[i] + tw * 0.85f
            val t = curY[i] - tw * 0.9f; val b = curY[i] + th + tw * 0.4f
            if (x in l..r && y in t..b) best = i
        }
        return best
    }

    override fun topOf(i: Int) = floatArrayOf(curX[i], curY[i] - lift[i] * tw * 0.5f)

    // ---------------- liquid model ----------------
    private fun buildLayers(i: Int): Int {
        var count = 0
        val hgt = game.height(i)
        for (k in 0 until hgt) {
            val id = game.idAt(i, k)
            val col = game.colorOf[id]; val hid = game.isHidden(id)
            if (count > 0 && layColor[count - 1] == col && layHidden[count - 1] == hid) layUnits[count - 1] += 1f
            else { layColor[count] = col; layHidden[count] = hid; layUnits[count] = 1f; count++ }
        }
        val adj = adjust[i]
        if (adj > 0.001f) {
            if (count > 0 && layColor[count - 1] == adjColor[i] && !layHidden[count - 1]) layUnits[count - 1] += adj
            else { layColor[count] = adjColor[i]; layHidden[count] = false; layUnits[count] = adj; count++ }
        } else if (adj < -0.001f) {
            var rem = -adj
            while (rem > 0.0001f && count > 0) {
                val take = min(rem, layUnits[count - 1])
                layUnits[count - 1] -= take; rem -= take
                if (layUnits[count - 1] <= 0.0001f) count--
            }
        }
        return count
    }

    private fun theta(units: Float) = 50f + 52f * (1f - (units / cap).coerceIn(0f, 1f))

    // ---------------- drawing ----------------
    override fun drawAmbientBack(c: Canvas) {
        if (!reducedMotion) caustics.draw(c, w, h, time, glowColor)
        drawShelves(c)
    }

    private fun drawShelves(c: Canvas) {
        val g = geom ?: return
        val order = visible
        if (order.isEmpty()) return
        for (r in 0 until rows) {
            val inRow = order.filter { rowOf[it] == r }
            if (inRow.isEmpty()) continue
            val l = inRow.minOf { tgtX[it] } - tw * 0.95f
            val rr = inRow.maxOf { tgtX[it] } + tw * 0.95f
            val y = tgtY[inRow[0]] + g.th + 2 * dp
            rect.set(l, y, rr, y + 9 * dp)
            shade.color = Color.WHITE; shade.shader = LinearGradient(0f, y, 0f, y + 9 * dp, Col.alpha(Color.WHITE, 0.32f), Col.alpha(glowColor, 0.08f), Shader.TileMode.CLAMP)
            c.drawRoundRect(rect, 5 * dp, 5 * dp, shade)
            shade.shader = null
            glassLine.color = Col.alpha(Color.WHITE, 0.55f); glassLine.strokeWidth = 1.5f * dp
            c.drawLine(l + 6 * dp, y + 1.5f * dp, rr - 6 * dp, y + 1.5f * dp, glassLine)
            p.color = Col.alpha(glowColor, 0.10f)
            rect.set(l + 10 * dp, y + 9 * dp, rr - 10 * dp, y + 22 * dp); c.drawOval(rect, p)
        }
    }

    override fun drawBoard(c: Canvas) {
        val g = geom ?: return
        val order = visible
        for (i in order) if (!overridden[i]) drawTube(c, g, i, curX[i] + shakeOffset(i), curY[i] - lift[i] * tw * 0.5f, 0f)
        for (i in order) if (overridden[i]) drawTube(c, g, i, drawX[i], drawY[i], drawAng[i])
    }

    private fun drawTube(c: Canvas, g: FlaskGeom, i: Int, ox: Float, oy: Float, ang: Float) {
        val locked = game.isLocked(i)
        val complete = game.isComplete(i)
        // shadow
        if (ang == 0f) {
            p.color = Col.alpha(Color.BLACK, 0.22f)
            rect.set(ox - tw * 0.55f, oy + g.th - 2 * dp, ox + tw * 0.55f, oy + g.th + 7 * dp); c.drawOval(rect, p)
        }
        c.save()
        c.translate(ox, oy)
        c.rotate(ang)
        // selection / completion glow
        val gl = max(lift[i] * 0.9f, glow[i])
        if (gl > 0.01f) {
            glassLine.color = Col.alpha(if (glow[i] > lift[i]) 0xFFFFE066.toInt() else Color.WHITE, 0.45f * min(1f, gl))
            glassLine.strokeWidth = 9f * dp
            c.drawPath(g.outline, glassLine)
        }
        c.drawPath(g.interior, glassBack)
        // liquid
        val count = buildLayers(i)
        if (count > 0) {
            val ua = g.unitAreaOf(cap)
            var acc = 0f
            for (k in 0 until count) { acc += layUnits[k] * ua; cum[k] = acc }
            g.levels(ang, cum, count, ys)
            c.save()
            c.clipPath(g.interior)
            c.rotate(-ang)
            var lower = g.th * 2f
            val minX = g.minX - 4; val maxX = g.maxX + 4
            for (k in 0 until count) {
                val top = ys[k]
                val baseC = if (layHidden[k]) 0xFF3B4058.toInt() else Palette.of(layColor[k])
                p.shader = null
                p.color = baseC
                if (k == count - 1) {
                    val amp = (wave[i] + 0.6f) * dp * (if (ang != 0f) 1.6f else 1f)
                    path.rewind(); path.moveTo(minX, lower); path.lineTo(minX, top)
                    var x = minX
                    while (x <= maxX) { path.lineTo(x, top + sin(x * 0.18f / dp + time * 5f + i) * amp); x += 3 * dp }
                    path.lineTo(maxX, lower); path.close()
                    c.drawPath(path, p)
                    p.shader = null
                    glassLine.color = Col.alpha(Col.light(baseC, 0.6f), 0.75f); glassLine.strokeWidth = 1.6f * dp
                    c.drawLine(minX, top + 1f * dp, maxX, top + 1f * dp, glassLine)
                } else {
                    c.drawRect(minX, top, maxX, lower, p)
                    p.shader = null
                    glassLine.color = Col.alpha(Col.light(baseC, 0.5f), 0.45f); glassLine.strokeWidth = 1.2f * dp
                    c.drawLine(minX, top, maxX, top, glassLine)
                }
                if (ang == 0f && (lower - top) > tw * 0.45f) {
                    val my = (top + min(lower, g.th)) / 2f
                    if (layHidden[k]) { qPaint.textSize = tw * 0.42f; qPaint.color = Col.alpha(Color.WHITE, 0.85f); c.drawText("?", 0f, my + tw * 0.15f, qPaint) }
                    else if (colorBlind) Palette.drawSymbol(c, layColor[k], 0f, my, tw * 0.17f)
                }
                lower = top
            }
            c.restore()
            surfaceY[i] = oy + ys[count - 1]
        } else surfaceY[i] = oy + g.th - tw * 0.1f
        // cylinder shading
        shade.shader = shadeShader
        c.drawPath(g.interior, shade)
        shade.shader = null
        // glass edge + highlights
        glassLine.color = Col.alpha(Color.WHITE, 0.75f); glassLine.strokeWidth = 2.4f * dp
        c.drawPath(g.outline, glassLine)
        glassLine.color = Col.alpha(Color.WHITE, 0.45f); glassLine.strokeWidth = tw * 0.08f
        c.drawLine(-tw * 0.26f, g.th * 0.12f, -tw * 0.26f, g.th * 0.72f, glassLine)
        glassLine.color = Col.alpha(Color.WHITE, 0.2f); glassLine.strokeWidth = tw * 0.04f
        c.drawLine(tw * 0.25f, g.th * 0.18f, tw * 0.25f, g.th * 0.5f, glassLine)
        // rim
        rect.set(-tw * 0.58f, -tw * 0.06f, tw * 0.58f, tw * 0.1f)
        p.color = Col.alpha(Color.WHITE, 0.5f); c.drawRoundRect(rect, tw * 0.08f, tw * 0.08f, p)
        // cork when complete
        if (complete && !corkPending[i]) drawCork(c, cork[i])
        if (locked) drawIce(c, g, i)
        c.restore()
    }

    private fun drawCork(c: Canvas, t: Float) {
        val drop = (1f - Ease.outBack(t.coerceIn(0f, 1f))) * -tw * 1.2f
        rect.set(-tw * 0.4f, -tw * 0.26f + drop, tw * 0.4f, tw * 0.16f + drop)
        p.color = Color.WHITE; p.shader = LinearGradient(rect.left, 0f, rect.right, 0f, intArrayOf(0xFFB07A45.toInt(), 0xFFD9A066.toInt(), 0xFF8A5A2E.toInt()), null, Shader.TileMode.CLAMP)
        c.drawRoundRect(rect, tw * 0.1f, tw * 0.1f, p)
        p.shader = null
        p.color = Col.alpha(0xFF6B4423.toInt(), 0.6f)
        c.drawCircle(-tw * 0.15f, -tw * 0.08f + drop, tw * 0.035f, p); c.drawCircle(tw * 0.12f, -tw * 0.02f + drop, tw * 0.03f, p)
        c.drawCircle(0f, tw * 0.07f + drop, tw * 0.025f, p)
    }

    private fun drawIce(c: Canvas, g: FlaskGeom, i: Int) {
        p.color = Col.alpha(0xFFDDF6FF.toInt(), 0.22f)
        c.drawPath(g.interior, p)
        rect.set(-tw * 0.62f, -tw * 0.35f, tw * 0.62f, g.th * 0.3f)
        p.color = Color.WHITE; p.shader = LinearGradient(0f, rect.top, 0f, rect.bottom, intArrayOf(Col.alpha(0xFFFFFFFF.toInt(), 0.92f), Col.alpha(0xFFB8ECFF.toInt(), 0.82f), Col.alpha(0xFF7FD3F5.toInt(), 0.7f)), null, Shader.TileMode.CLAMP)
        c.drawRoundRect(rect, tw * 0.18f, tw * 0.18f, p)
        p.shader = null
        glassLine.color = Col.alpha(Color.WHITE, 0.9f); glassLine.strokeWidth = 1.5f * dp
        c.drawLine(rect.left + tw * 0.2f, rect.top + tw * 0.15f, rect.left + tw * 0.5f, rect.bottom - tw * 0.2f, glassLine)
        c.drawLine(rect.right - tw * 0.25f, rect.top + tw * 0.3f, rect.right - tw * 0.4f, rect.top + tw * 0.7f, glassLine)
        // key color gem
        val key = Locks.value(game.pos.lockSpec[i])
        val gy = (rect.top + rect.bottom) / 2
        p.color = Col.dark(Palette.of(key), 0.2f); c.drawCircle(0f, gy, tw * 0.24f, p)
        p.color = Palette.of(key); c.drawCircle(0f, gy, tw * 0.19f, p)
        p.color = Col.alpha(Color.WHITE, 0.7f); c.drawCircle(-tw * 0.07f, gy - tw * 0.07f, tw * 0.06f, p)
        if (colorBlind) Palette.drawSymbol(c, key, 0f, gy, tw * 0.1f)
    }

    // ---------------- pour animation ----------------
    private inner class Pour(val m: SortMove) : Anim() {
        val s = m.from; val d = m.to
        val dir = if (tgtX[d] >= tgtX[s]) 1f else -1f
        val g = geom!!
        val plx = dir * (tw / 2f - tw * 0.04f)
        val sx = curX[s]; val sy = curY[s] - lift[s] * tw * 0.5f
        val pivX = tgtX[d] - dir * tw * 0.08f
        val pivY = tgtY[d] - tw * 1.1f
        val ax = pivX - plx; val ay = pivY
        val before = game.height(s) + m.amount
        val a0 = dir * theta(before.toFloat())
        val a1 = dir * theta(game.height(s).toFloat())
        val t1 = 0.26f; val t2 = 0.16f; val t3 = 0.22f + 0.09f * m.amount; val t4 = 0.16f; val t5 = 0.24f
        var poured = 0f
        var started = false; var ended = false

        init {
            overridden[s] = true
            adjust[s] = m.amount.toFloat(); adjColor[s] = m.color
            adjust[d] = -m.amount.toFloat(); adjColor[d] = m.color
            drawX[s] = sx; drawY[s] = sy; drawAng[s] = 0f
            if (m.completed) corkPending[d] = true
        }

        override fun step(dt: Float) {
            var tt = t
            if (tt < t1) {
                val k = Ease.inOutCubic(tt / t1)
                drawX[s] = lerp(sx, ax, k); drawY[s] = lerp(sy, ay, k) - sin(k * Math.PI.toFloat()) * tw * 0.4f; drawAng[s] = 0f
                return
            }
            tt -= t1
            if (tt < t2) {
                val k = Ease.outCubic(tt / t2); setAngle(a0 * k); return
            }
            tt -= t2
            if (tt < t3) {
                if (!started) { started = true; Audio.play(Sfx.POUR, 1f, 1.1f - 0.05f * m.amount) }
                val k = tt / t3
                poured = k
                setAngle(lerp(a0, a1, k))
                adjust[s] = m.amount * (1f - k); adjust[d] = -m.amount * (1f - k)
                wave[d] = 2.2f
                if (Random.nextFloat() < 0.5f) {
                    particles.emit(pivX + (Random.nextFloat() - 0.5f) * tw * 0.3f, surfaceY[d], (Random.nextFloat() - 0.5f) * 60 * dp, -(40 + Random.nextFloat() * 70) * dp,
                        0.35f, 2.2f * dp, Palette.light(m.color), Particles.CIRCLE, 500f * dp)
                }
                return
            }
            if (!ended) { ended = true; poured = 1f; adjust[s] = 0f; adjust[d] = 0f; onPoured() }
            tt -= t3
            if (tt < t4) { setAngle(lerp(a1, 0f, Ease.inOutCubic(tt / t4))); return }
            tt -= t4
            val k = Ease.inOutCubic((tt / t5).coerceIn(0f, 1f))
            drawAng[s] = 0f
            drawX[s] = lerp(ax, curX[s], k); drawY[s] = lerp(ay, curY[s], k)
            if (tt >= t5) finish()
        }

        private fun setAngle(a: Float) {
            drawAng[s] = a
            val r = Math.toRadians(a.toDouble())
            drawX[s] = pivX - plx * cos(r).toFloat()
            drawY[s] = pivY - plx * sin(r).toFloat()
        }

        private fun onPoured() {
            busy[d] = false
            Audio.play(Sfx.SPLASH, 0.6f)
            particles.emit(tgtX[d], surfaceY[d], 0f, 0f, 0.5f, tw * 0.45f, Col.alpha(Color.WHITE, 0.8f), Particles.RING)
            if (m.completed) {
                corkPending[d] = false
                cork[d] = 0f
                glow[d] = 1f
                Audio.play(Sfx.CORK)
                Audio.play(Sfx.FLASK_DONE, 0.8f)
                Haptics.click()
                particles.burst(tgtX[d], tgtY[d], 18, 220 * dp, 5 * dp, intArrayOf(Palette.light(m.color), 0xFFFFE066.toInt(), Color.WHITE), Particles.STAR, 0.9f)
            } else Haptics.tick()
            for (u in m.unlocked) {
                Audio.play(Sfx.UNLOCK)
                particles.burst(tgtX[u], tgtY[u] + tw * 0.2f, 26, 260 * dp, 6 * dp, intArrayOf(0xFFFFFFFF.toInt(), 0xFFB8ECFF.toInt(), 0xFF7FD3F5.toInt()), Particles.CONFETTI, 1f, 600f * dp)
            }
            for (id in m.revealed) Audio.play(Sfx.HINT, 0.4f)
        }

        override fun draw(c: Canvas) {
            if (!started || ended) return
            // stream from lip to surface
            val lipX = pivX; val lipY = pivY
            val endY = surfaceY[d]
            val col = Palette.of(m.color)
            val wdt = tw * 0.13f * (0.6f + 0.4f * sin(poured * Math.PI.toFloat()))
            glassLine.color = col; glassLine.strokeWidth = wdt
            path.rewind(); path.moveTo(lipX, lipY + 2 * dp); path.quadTo(lipX + dir * tw * 0.04f, (lipY + endY) / 2, tgtX[d] - dir * tw * 0.04f, endY)
            c.drawPath(path, glassLine)
            glassLine.color = Col.alpha(Color.WHITE, 0.45f); glassLine.strokeWidth = wdt * 0.3f
            c.drawPath(path, glassLine)
        }

        override fun finish() {
            if (!ended) { ended = true; adjust[s] = 0f; adjust[d] = 0f; if (m.completed) cork[d] = 1f }
            corkPending[d] = false
            overridden[s] = false; drawAng[s] = 0f
            busy[s] = false; busy[d] = false
            done = true
        }
    }

    override fun startMove(m: SortMove) {
        anims.add(Pour(m))
    }

    override fun resetVisuals() {
        for (i in 0 until n) { adjust[i] = 0f; overridden[i] = false; drawAng[i] = 0f; cork[i] = 1f; corkPending[i] = false }
    }

    override fun syncState() {
        super.syncState()
        for (i in 0 until n) wasComplete[i] = game.isComplete(i)
    }

    override fun ambient(dt: Float) {
        for (i in 0 until n) if (wave[i] > 0) wave[i] = max(0f, wave[i] - dt * 2.5f)
        for (i in 0 until n) if (cork[i] < 1f) cork[i] = min(1f, cork[i] + dt * 2.2f)
        bubbleTimer -= dt
        if (bubbleTimer <= 0f) {
            bubbleTimer = 0.18f
            val order = visible.filter { game.height(it) > 0 && !overridden[it] && !game.isLocked(it) }
            if (order.isNotEmpty()) {
                val i = order[Random.nextInt(order.size)]
                val g = geom ?: return
                val bx = curX[i] + (Random.nextFloat() - 0.5f) * tw * 0.5f
                val by = curY[i] + g.th - tw * 0.3f
                val travel = (by - surfaceY[i]).coerceAtLeast(4 * dp)
                val speed = 38f * dp
                particles.emit(bx, by, 0f, -speed, (travel / speed).coerceAtMost(3f), (1.4f + Random.nextFloat() * 1.6f) * dp, Col.alpha(Color.WHITE, 0.8f), Particles.BUBBLE)
            }
            if (Random.nextFloat() < 0.35f) {
                particles.emit(Random.nextFloat() * w, h + 10 * dp, (Random.nextFloat() - 0.5f) * 10 * dp, -(12 + Random.nextFloat() * 20) * dp,
                    8f, (1.5f + Random.nextFloat() * 2.5f) * dp, glowColor, Particles.GLOW)
            }
        }
    }

    override fun celebrate() {
        super.celebrate()
        for (i in visible) if (game.isComplete(i)) cork[i] = 0.4f
    }
}
