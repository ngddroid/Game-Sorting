package com.ngstudio.lumosort.worlds

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.view.MotionEvent
import com.ngstudio.core.World
import com.ngstudio.core.goods.GoodsGame
import com.ngstudio.core.goods.GoodsLevel
import com.ngstudio.core.goods.GoodsPos
import com.ngstudio.lumosort.audio.Audio
import com.ngstudio.lumosort.audio.Haptics
import com.ngstudio.lumosort.audio.Sfx
import com.ngstudio.lumosort.engine.Col
import com.ngstudio.lumosort.engine.Ease
import com.ngstudio.lumosort.engine.GoodsPainter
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

/** Lantern Market: wooden cubbies with three front slots; three alike pop and the next layer slides forward. */
class GoodsScene(val game: GoodsGame, listener: SceneListener, variant: Int, chapter: Int) : PuzzleBase(World.GOODS, listener, variant, chapter) {
    private val n = game.pos.n
    private val cx = FloatArray(n); private val cy = FloatArray(n)   // cubby centre
    private var cw = 100f; private var ch = 70f
    private var isz = 30f
    private val appear = FloatArray(n) { 1f }   // next-layer slide-in progress (negative = waiting)
    private val shake = FloatArray(n)
    private val glow = FloatArray(n)

    private var selShelf = -1; private var selSlot = -1
    private var downShelf = -1; private var downSlot = -1
    private var downX = 0f; private var downY = 0f
    private var dragging = false
    private var dragX = 0f; private var dragY = 0f

    private class Fly(val type: Int, val fx: Float, val fy: Float, val shelf: Int, val slot: Int, val dur: Float) { var t = 0f }
    private class Pop(val type: Int, val xs: FloatArray, val y: Float, val cx: Float) { var t = 0f }
    private val flies = ArrayList<Fly>()
    private val pops = ArrayList<Pop>()
    /** Slots whose item is still in flight (hidden). */
    private val hidden = HashSet<Int>()

    private val p = fillPaint()
    private val s = strokePaint(Color.WHITE, 2f)
    private val path = Path()
    private val rect = RectF()
    private val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }
    private val bmp = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)

    private fun isVisible(sh: Int) = !(game.level.locks[sh] == GoodsLevel.SPARE && game.pos.extra == 0)
    private val visible get() = (0 until n).filter { isVisible(it) }

    override val animating get() = flies.isNotEmpty() || pops.isNotEmpty() || appear.any { it < 1f }

    override fun layout() {
        val order = visible
        val cnt = order.size.coerceAtLeast(1)
        val areaTop = topInset + 18 * dp
        val areaBottom = h - bottomInset - 10 * dp
        val gap = 10 * dp
        val pad = 14 * dp
        // pick 2 or 3 columns, whichever gives bigger cubbies that still fit
        var cols = 3; var bestW = 0f
        for (cc in 2..3) {
            var cwc = min((w - 2 * pad - (cc - 1) * gap) / cc, 170 * dp)
            val rr = ceil(cnt / cc.toFloat()).toInt()
            val need = rr * cwc * 0.74f + (rr - 1) * gap
            if (need > areaBottom - areaTop) cwc *= (areaBottom - areaTop) / need
            if (cwc > bestW * 1.04f) { bestW = cwc; cols = cc }
        }
        val rows = ceil(cnt / cols.toFloat()).toInt()
        cw = bestW
        ch = cw * 0.74f
        isz = min(cw / 3f * 1.06f, ch * 0.74f)
        val totalW = cols * cw + (cols - 1) * gap
        val totalH = rows * ch + (rows - 1) * gap
        val x0 = (w - totalW) / 2 + cw / 2
        val y0 = areaTop + (areaBottom - areaTop - totalH) / 2 + ch / 2
        for ((idx, sh) in order.withIndex()) {
            val r = idx / cols; val c = idx % cols
            val inRow = if (r == rows - 1) cnt - r * cols else cols
            val rowOff = (cols - inRow) * (cw + gap) / 2
            cx[sh] = x0 + rowOff + c * (cw + gap); cy[sh] = y0 + r * (ch + gap)
        }
        for (sh in 0 until n) if (sh !in order) { cx[sh] = w / 2; cy[sh] = h + ch }
        GoodsPainter.clearCache()
    }

    private fun slotX(sh: Int, k: Int) = cx[sh] - cw / 2 + cw * 0.08f + (cw * 0.84f) * (k + 0.5f) / 3f
    private fun floorY(sh: Int) = cy[sh] + ch * 0.32f
    private fun itemY(sh: Int) = floorY(sh) - isz / 2

    override fun syncState() {
        flies.clear(); pops.clear(); hidden.clear(); java.util.Arrays.fill(appear, 1f)
        selShelf = -1; dragging = false; clearHint(); settleNow()
    }
    override fun finishAll() { flies.clear(); pops.clear(); hidden.clear(); java.util.Arrays.fill(appear, 1f) }

    // ---------------- input ----------------
    private fun shelfAt(x: Float, y: Float): Int {
        for (sh in visible) if (x in cx[sh] - cw / 2..cx[sh] + cw / 2 && y in cy[sh] - ch / 2..cy[sh] + ch / 2) return sh
        return -1
    }

    private fun slotAt(sh: Int, x: Float): Int {
        var best = 0; var bd = Float.MAX_VALUE
        for (k in 0 until 3) { val d = kotlin.math.abs(slotX(sh, k) - x); if (d < bd) { bd = d; best = k } }
        return best
    }

    private fun nearestEmpty(sh: Int, x: Float): Int {
        var best = -1; var bd = Float.MAX_VALUE
        for (k in 0 until 3) if (game.pos.front[sh * 3 + k] < 0) { val d = kotlin.math.abs(slotX(sh, k) - x); if (d < bd) { bd = d; best = k } }
        return best
    }

    override fun touch(e: MotionEvent): Boolean {
        if (winning) return true
        val x = e.x; val y = e.y
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = x; downY = y; dragging = false
                val sh = shelfAt(x, y)
                downShelf = -1
                if (sh >= 0 && !game.pos.isLocked(sh) && appear[sh] >= 1f) {
                    val k = slotAt(sh, x)
                    if (game.pos.front[sh * 3 + k] >= 0 && (sh * 3 + k) !in hidden) { downShelf = sh; downSlot = k }
                }
            }
            MotionEvent.ACTION_MOVE -> if (downShelf >= 0) {
                if (!dragging && dist(downX, downY, x, y) > 10 * dp) { dragging = true; selShelf = -1; Audio.play(Sfx.GOODS_PICK); Haptics.tick() }
                if (dragging) { dragX = x; dragY = y - 24 * dp }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (dragging) {
                    dragging = false
                    val target = shelfAt(x, y - 24 * dp).let { if (it < 0) shelfAt(x, y) else it }
                    val fromX = dragX; val fromY = dragY
                    if (target >= 0 && target != downShelf) tryMove(downShelf, downSlot, target, nearestEmpty(target, x), fromX, fromY)
                    else flies.add(Fly(game.pos.front[downShelf * 3 + downSlot], fromX, fromY, downShelf, downSlot, 0.18f)).also { hidden.add(downShelf * 3 + downSlot) }
                } else {
                    val sh = shelfAt(x, y)
                    if (selShelf >= 0) {
                        if (sh == selShelf && downShelf == sh && downSlot == selSlot) { selShelf = -1 }
                        else if (sh >= 0 && sh != selShelf) tryMove(selShelf, selSlot, sh, nearestEmpty(sh, x), slotX(selShelf, selSlot), itemY(selShelf) - isz * 0.25f)
                        else if (downShelf >= 0) { selShelf = downShelf; selSlot = downSlot; Audio.play(Sfx.GOODS_PICK); Haptics.tick() }
                        else selShelf = -1
                    } else if (downShelf >= 0) { selShelf = downShelf; selSlot = downSlot; Audio.play(Sfx.GOODS_PICK); Haptics.tick() }
                    else if (sh >= 0 && game.pos.isLocked(sh)) { shake[sh] = 0.35f; Audio.play(Sfx.INVALID); Haptics.bump(); listener.onInvalid() }
                }
                downShelf = -1
            }
        }
        return true
    }

    override fun perform(move: Int) {
        val a = GoodsPos.from(move); val k = GoodsPos.slot(move); val b = GoodsPos.to(move)
        tryMove(a, k, b, nearestEmpty(b, cx[b]), slotX(a, k), itemY(a))
    }

    private fun tryMove(a: Int, ka: Int, b: Int, kb: Int, fromX: Float, fromY: Float) {
        selShelf = -1
        if (kb < 0 || !game.canMove(a, ka, b)) { shake[b] = 0.35f; Audio.play(Sfx.INVALID); Haptics.bump(); listener.onInvalid(); return }
        val before = game.pos.front.copyOf()
        val type = before[a * 3 + ka]
        val step = game.move(a, ka, b, kb) ?: return
        clearHint()
        Audio.play(Sfx.GOODS_PLACE, 0.9f); Haptics.tick()
        val fly = Fly(type, fromX, fromY, b, step.slotB, 0.22f)
        flies.add(fly)
        if (step.matched) {
            // the three match after the flight lands
            val xs = FloatArray(3) { slotX(b, it) }
            pendingPop[b] = Pop(type, xs, itemY(b), cx[b])
            for (k in 0 until 3) hidden.add(b * 3 + k)
        } else hidden.add(b * 3 + step.slotB)
        if (step.advancedA) { appear[a] = -0.12f; Audio.play(Sfx.STOCK_ADVANCE, 0.7f) }
        if (step.advancedB) appear[b] = -0.7f
        listener.onMoved()
    }
    private val pendingPop = HashMap<Int, Pop>()

    // ---------------- animation ----------------
    override fun step(dt: Float) {
        for (sh in 0 until n) {
            if (shake[sh] > 0) shake[sh] = (shake[sh] - dt).coerceAtLeast(0f)
            if (glow[sh] > 0) glow[sh] = (glow[sh] - dt * 0.8f).coerceAtLeast(0f)
            if (appear[sh] < 1f) {
                val before = appear[sh]
                appear[sh] = if (appear[sh] < 0f) (appear[sh] + dt) else (appear[sh] + dt / 0.32f).coerceAtMost(1f)
                if (before < 0f && appear[sh] >= 0f) Audio.play(Sfx.STOCK_ADVANCE, 0.6f)
            }
        }
        val fi = flies.iterator()
        while (fi.hasNext()) {
            val f = fi.next()
            f.t += dt / f.dur
            if (f.t >= 1f) {
                fi.remove()
                val pop = pendingPop.remove(f.shelf)
                if (pop != null) { pops.add(pop); Audio.play(Sfx.GOODS_MATCH); Haptics.click() }
                else hidden.remove(f.shelf * 3 + f.slot)
            }
        }
        val pi = pops.iterator()
        while (pi.hasNext()) {
            val po = pi.next()
            po.t += dt / 0.5f
            if (po.t >= 1f) {
                pi.remove()
                val sh = (0 until n).minByOrNull { kotlin.math.abs(cx[it] - po.cx) + kotlin.math.abs(itemY(it) - po.y) } ?: 0
                for (k in 0 until 3) hidden.remove(sh * 3 + k)
                glow[sh] = 1f
                particles.burst(po.cx, po.y, 22, 260 * dp, 6 * dp, intArrayOf(GoodsPainter.color(po.type), 0xFFFFE066.toInt(), Color.WHITE), Particles.STAR, 0.9f)
                particles.emit(po.cx, po.y, 0f, 0f, 0.55f, isz * 1.4f, Col.alpha(0xFFFFE066.toInt(), 0.9f), Particles.RING)
            }
        }
    }

    override fun ambient(dt: Float) {
        if (Random.nextFloat() < dt * 2f) particles.emit(Random.nextFloat() * w, Random.nextFloat() * h * 0.3f, (Random.nextFloat() - 0.5f) * 8 * dp, (4 + Random.nextFloat() * 6) * dp, 6f, (1.5f + Random.nextFloat() * 2f) * dp, Col.alpha(glowColor, 0.8f), Particles.GLOW)
    }

    // ---------------- drawing ----------------
    override fun drawBoard(c: Canvas) {
        for (sh in visible) drawShelf(c, sh)
        for (sh in visible) drawItems(c, sh)
        for (f in flies) {
            val e = Ease.outCubic(f.t.coerceIn(0f, 1f))
            val x = lerp(f.fx, slotX(f.shelf, f.slot), e); val y = lerp(f.fy, itemY(f.shelf), e) - sin(e * Math.PI.toFloat()) * isz * 0.6f
            drawItem(c, f.type, x, y, 1.08f - 0.08f * e)
        }
        for (po in pops) {
            val e = Ease.inOutCubic(po.t)
            for (k in 0 until 3) {
                val x = lerp(po.xs[k], po.cx, e)
                val sc = if (po.t < 0.6f) 1f + 0.2f * sin(po.t / 0.6f * Math.PI.toFloat()) else 1f - (po.t - 0.6f) / 0.4f
                drawItem(c, po.type, x, po.y - sin(e * Math.PI.toFloat()) * isz * 0.25f, sc.coerceAtLeast(0f))
            }
        }
        if (dragging && downShelf >= 0) {
            val t = game.pos.front[downShelf * 3 + downSlot]
            if (t >= 0) {
                val target = shelfAt(dragX, dragY)
                if (target >= 0 && target != downShelf) {
                    val k = nearestEmpty(target, dragX)
                    if (k >= 0) { s.color = Col.alpha(0xFF7CFFB2.toInt(), 0.9f); s.strokeWidth = 3 * dp; c.drawCircle(slotX(target, k), itemY(target), isz * 0.55f, s) }
                }
                drawItem(c, t, dragX, dragY, 1.15f)
            }
        }
        drawHintMark(c)
    }

    private fun drawShelf(c: Canvas, sh: Int) {
        val shk = if (shake[sh] > 0) sin(shake[sh] * 60f) * 5 * dp * (shake[sh] / 0.35f) else 0f
        val l = cx[sh] - cw / 2 + shk; val t = cy[sh] - ch / 2; val r = cx[sh] + cw / 2 + shk; val b = cy[sh] + ch / 2
        val spare = game.level.locks[sh] == GoodsLevel.SPARE
        // shadow
        p.color = Col.alpha(Color.BLACK, 0.35f); rect.set(l + 3 * dp, t + 6 * dp, r + 3 * dp, b + 8 * dp); c.drawRoundRect(rect, 10 * dp, 10 * dp, p)
        // frame
        rect.set(l, t, r, b)
        p.shader = LinearGradient(0f, t, 0f, b, if (spare) 0xFF9AD6FF.toInt() else 0xFFD9A066.toInt(), if (spare) 0xFF4A8AD0.toInt() else 0xFF9A6334.toInt(), Shader.TileMode.CLAMP)
        c.drawRoundRect(rect, 10 * dp, 10 * dp, p); p.shader = null
        // inner back panel with lantern-warm light
        val inset = cw * 0.06f
        rect.set(l + inset, t + inset, r - inset, floorY(sh) + 2 * dp)
        p.shader = RadialGradient(cx[sh], t + ch * 0.2f, cw * 0.8f, intArrayOf(0xFF6A3A22.toInt(), 0xFF3A1F12.toInt()), null, Shader.TileMode.CLAMP)
        c.drawRoundRect(rect, 6 * dp, 6 * dp, p); p.shader = null
        if (glow[sh] > 0) { p.color = Col.alpha(0xFFFFE066.toInt(), 0.35f * min(1f, glow[sh])); c.drawRoundRect(rect, 6 * dp, 6 * dp, p) }
        // shelf floor lip
        rect.set(l + inset * 0.5f, floorY(sh), r - inset * 0.5f, floorY(sh) + ch * 0.1f)
        p.shader = LinearGradient(0f, rect.top, 0f, rect.bottom, 0xFFF0C08A.toInt(), 0xFFB57F4B.toInt(), Shader.TileMode.CLAMP)
        c.drawRoundRect(rect, 3 * dp, 3 * dp, p); p.shader = null
        s.color = Col.alpha(Color.WHITE, 0.4f); s.strokeWidth = 1.2f * dp; c.drawLine(rect.left + 3 * dp, rect.top + 1 * dp, rect.right - 3 * dp, rect.top + 1 * dp, s)
        // remaining stock pips
        val left = game.level.shelves[sh].size - 1 - game.pos.layer[sh]
        if (left > 0) for (k in 0 until min(left, 6)) {
            p.color = 0xFFFFE066.toInt(); c.drawCircle(l + cw * 0.12f + k * 9 * dp, b - ch * 0.07f, 3.2f * dp, p)
        }
        if (game.pos.isLocked(sh) && !spare) drawLock(c, sh)
    }

    private fun drawItems(c: Canvas, sh: Int) {
        val pos = game.pos
        val sel = selShelf == sh
        // back layer preview
        val layers = game.level.shelves[sh]
        val next = pos.layer[sh] + 1
        if (next < layers.size && appear[sh] >= 1f) {
            for (k in 0 until 3) {
                val t = layers[next][k]
                if (t < 0) continue
                val x = slotX(sh, k) + cw * 0.04f; val y = itemY(sh) - isz * 0.24f
                if (game.level.hiddenBack) {
                    rect.set(x - isz * 0.32f, y - isz * 0.32f, x + isz * 0.32f, y + isz * 0.38f)
                    p.color = 0xFF2A1810.toInt(); c.drawRoundRect(rect, 4 * dp, 4 * dp, p)
                    tp.color = Col.alpha(Color.WHITE, 0.4f); tp.textSize = isz * 0.4f; c.drawText("?", x, y + isz * 0.16f, tp)
                } else {
                    val b = GoodsPainter.bitmap(t, (isz * 0.78f).toInt(), 0.55f)
                    c.drawBitmap(b, x - b.width / 2f, y - b.height / 2f, bmp)
                }
            }
        }
        val a = appear[sh]
        if (a < 0f) return
        val e = Ease.outBack(a.coerceIn(0f, 1f))
        for (k in 0 until 3) {
            val t = pos.front[sh * 3 + k]
            if (t < 0 || (sh * 3 + k) in hidden) continue
            if (dragging && downShelf == sh && downSlot == k) continue
            val lifted = sel && selSlot == k
            val y = itemY(sh) - (if (lifted) isz * 0.22f + sin(time * 6f) * 2 * dp else 0f) - (1f - e) * isz * 0.25f
            if (lifted) { p.color = Col.alpha(Color.WHITE, 0.25f); c.drawCircle(slotX(sh, k), itemY(sh), isz * 0.55f, p) }
            drawItem(c, t, slotX(sh, k), y, (0.75f + 0.25f * e) * (if (lifted) 1.1f else 1f))
        }
    }

    private fun drawItem(c: Canvas, t: Int, x: Float, y: Float, scale: Float) {
        if (scale <= 0.01f) return
        // contact shadow
        p.color = Col.alpha(Color.BLACK, 0.3f); rect.set(x - isz * 0.32f * scale, y + isz * 0.42f * scale, x + isz * 0.32f * scale, y + isz * 0.52f * scale); c.drawOval(rect, p)
        val b = GoodsPainter.bitmap(t, isz.toInt())
        c.save(); c.translate(x, y); c.scale(scale, scale)
        c.drawBitmap(b, -b.width / 2f, -b.height / 2f, bmp)
        c.restore()
        if (colorBlind) { tp.color = Color.WHITE; tp.textSize = isz * 0.22f; c.drawText(('A' + t).toString(), x + isz * 0.36f, y - isz * 0.28f, tp) }
    }

    private fun drawLock(c: Canvas, sh: Int) {
        val l = cx[sh] - cw / 2; val t = cy[sh] - ch / 2; val r = cx[sh] + cw / 2; val b = cy[sh] + ch / 2
        p.color = Col.alpha(0xFF0A0614.toInt(), 0.55f); rect.set(l, t, r, b); c.drawRoundRect(rect, 10 * dp, 10 * dp, p)
        s.color = 0xFFB0BCC9.toInt(); s.strokeWidth = 4 * dp; s.pathEffect = DashPathEffect(floatArrayOf(7 * dp, 4 * dp), 0f)
        c.drawLine(l + 6 * dp, t + 6 * dp, r - 6 * dp, b - 6 * dp, s); c.drawLine(r - 6 * dp, t + 6 * dp, l + 6 * dp, b - 6 * dp, s); s.pathEffect = null
        val lx = cx[sh]; val ly = cy[sh]
        s.color = 0xFFC9D2DC.toInt(); s.strokeWidth = 5 * dp; rect.set(lx - 11 * dp, ly - 24 * dp, lx + 11 * dp, ly - 2 * dp); c.drawArc(rect, 180f, 180f, false, s)
        rect.set(lx - 18 * dp, ly - 12 * dp, lx + 18 * dp, ly + 16 * dp)
        p.shader = LinearGradient(0f, rect.top, 0f, rect.bottom, 0xFFFFD25A.toInt(), 0xFFC98A1A.toInt(), Shader.TileMode.CLAMP); c.drawRoundRect(rect, 5 * dp, 5 * dp, p); p.shader = null
        val need = (game.level.locks[sh] - game.pos.matches).coerceAtLeast(0)
        tp.color = 0xFF5A3510.toInt(); tp.textSize = 15 * dp; c.drawText("$need", lx, ly + 8 * dp, tp)
    }

    private fun drawHintMark(c: Canvas) {
        val m = hint
        if (m < 0) return
        val a = GoodsPos.from(m); val k = GoodsPos.slot(m); val b = GoodsPos.to(m)
        if (a >= n || b >= n) return
        val pulse = 0.5f + 0.5f * sin(hintT * 6f)
        s.color = Col.alpha(0xFFFFE066.toInt(), 0.5f + 0.45f * pulse); s.strokeWidth = 4 * dp
        c.drawCircle(slotX(a, k), itemY(a), isz * (0.6f + 0.06f * pulse), s)
        rect.set(cx[b] - cw / 2 - 3 * dp, cy[b] - ch / 2 - 3 * dp, cx[b] + cw / 2 + 3 * dp, cy[b] + ch / 2 + 3 * dp)
        c.drawRoundRect(rect, 12 * dp, 12 * dp, s)
        s.pathEffect = DashPathEffect(floatArrayOf(10 * dp, 8 * dp), -hintT * 50 * dp)
        c.drawLine(slotX(a, k), itemY(a), cx[b], cy[b], s); s.pathEffect = null
    }

    override fun celebrate() {
        super.celebrate()
        for (sh in visible) glow[sh] = 1.2f
    }

    @Suppress("unused") private fun keep() = Palette.of(0)
}
