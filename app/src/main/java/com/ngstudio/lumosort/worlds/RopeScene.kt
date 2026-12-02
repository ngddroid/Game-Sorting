package com.ngstudio.lumosort.worlds

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathDashPathEffect
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.view.MotionEvent
import com.ngstudio.core.World
import com.ngstudio.core.rope.RopeBoard
import com.ngstudio.core.rope.RopeLevel
import com.ngstudio.lumosort.audio.Audio
import com.ngstudio.lumosort.audio.Haptics
import com.ngstudio.lumosort.audio.Sfx
import com.ngstudio.lumosort.engine.Backdrops
import com.ngstudio.lumosort.engine.Col
import com.ngstudio.lumosort.engine.Ease
import com.ngstudio.lumosort.engine.Palette
import com.ngstudio.lumosort.engine.Particles
import com.ngstudio.lumosort.engine.Scene
import com.ngstudio.lumosort.engine.dist
import com.ngstudio.lumosort.engine.fillPaint
import com.ngstudio.lumosort.engine.lerp
import com.ngstudio.lumosort.engine.strokePaint
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/** Player-facing rope state with undo. */
class RopeGame(val level: RopeLevel) {
    val board: RopeBoard = RopeBoard.from(level)
    private val history = ArrayList<Long>()  // packed peg/from/to
    private val historyLayer = ArrayList<Int>() // rope's stacking value before the move
    var moves = 0; private set
    val moveLog = ArrayList<Int>()
    val undoAvailable get() = history.isNotEmpty()

    fun canMove(peg: Int, hole: Int) = board.canMove(peg, hole)

    fun move(peg: Int, hole: Int): Boolean {
        if (!board.canMove(peg, hole)) return false
        history.add((peg.toLong() shl 40) or (board.pegHole[peg].toLong() shl 20) or hole.toLong())
        historyLayer.add(board.layer[board.pegRope[peg]])
        board.move(peg, hole)
        moves++
        moveLog.add(peg * 4096 + hole)
        return true
    }

    fun undo(): Boolean {
        if (history.isEmpty()) return false
        val h = history.removeAt(history.size - 1)
        val peg = (h shr 40).toInt(); val from = ((h shr 20) and 0xFFFFF).toInt()
        board.move(peg, from, raise = false)
        board.setLayer(board.pegRope[peg], historyLayer.removeAt(historyLayer.size - 1))
        if (moveLog.isNotEmpty()) moveLog.removeAt(moveLog.size - 1)
        return true
    }

    fun snip(r: Int) {
        board.remove(r)
        history.clear(); historyLayer.clear()
        moveLog.add(-1 - r)
    }

    fun isWon() = board.isSolved()

    fun restore(log: List<Int>, movesUsed: Int) {
        for (m in log) {
            if (m < 0) snip(-1 - m) else move(m / 4096, m % 4096)
        }
        moves = movesUsed.coerceAtLeast(moves)
    }
}

/** Knot Harbor: drag rope pins between holes until no ropes cross. */
class RopeScene(val game: RopeGame, val listener: SceneListener, val variant: Int, val chapter: Int, private val ropeStyle: Int) : Scene() {
    private val b get() = game.board
    private var sp = 50f
    private var ox = 0f
    private var oy = 0f
    private var ropeW = 8f
    private var layer: Bitmap? = null
    val particles = Particles(500)
    var colorBlind = false
    var showCrossings = true
    var snipMode = false

    // per peg animated positions
    private lateinit var px: FloatArray
    private lateinit var py: FloatArray
    private val wobble = FloatArray(b.ropeCount)
    private val freeGlow = FloatArray(b.ropeCount)
    private val wasFree = BooleanArray(b.ropeCount)
    private val fade = FloatArray(b.ropeCount) { 1f }

    private var dragPeg = -1
    private var dragX = 0f; private var dragY = 0f
    private var downX = 0f; private var downY = 0f
    private var selectedPeg = -1
    private var hoverHole = -1
    var hintPeg = -1; private set
    var hintHole = -1; private set
    private var hintT = 0f
    var winning = false; private set
    private var winT = 0f
    private var settleTimer = -1f
    val animating get() = settleTimer > 0f

    private val p = fillPaint()
    private val ropeP = strokePaint(Color.WHITE, 8f)
    private val line = strokePaint(Color.WHITE, 2f)
    private val path = Path()
    private val rect = RectF()
    private var twist: PathDashPathEffect? = null
    private var twistLight: PathDashPathEffect? = null
    private var braid: PathDashPathEffect? = null

    init {
        for (r in 0 until b.ropeCount) wasFree[r] = b.ropeConflicts(r) == 0
    }

    private fun holeX(h: Int) = ox + b.hx(h) * sp
    private fun holeY(h: Int) = oy + b.hy(h) * sp

    override fun resize(width: Float, height: Float) {
        super.resize(width, height)
        if (width <= 0 || height <= 0) return
        val top = topInset + 26 * dp
        val bottom = h - bottomInset - 14 * dp
        sp = min(w * 0.8f / max(1, b.cols - 1), (bottom - top - 40 * dp) / max(1, b.rows - 1)).coerceAtMost(100 * dp)
        ropeW = sp * 0.19f
        ox = (w - (b.cols - 1) * sp) / 2f
        oy = top + ((bottom - top) - (b.rows - 1) * sp) / 2f
        px = FloatArray(b.pegCount) { holeX(b.pegHole[it]) }
        py = FloatArray(b.pegCount) { holeY(b.pegHole[it]) }
        // diagonal lens-shaped strands: alternating dark/light passes read as a twisted rope
        val q = ropeW
        val strand = Path().apply {
            moveTo(-0.36f * q, -0.5f * q); quadTo(0.02f * q, -0.12f * q, 0.16f * q, 0.5f * q)
            lineTo(0.36f * q, 0.5f * q); quadTo(0.06f * q, 0.02f * q, -0.14f * q, -0.5f * q); close()
        }
        twist = PathDashPathEffect(strand, q * 0.62f, 0f, PathDashPathEffect.Style.ROTATE)
        twistLight = PathDashPathEffect(Path().apply {
            moveTo(-0.3f * q, -0.42f * q); quadTo(-0.02f * q, -0.12f * q, 0.06f * q, 0.1f * q); lineTo(0.14f * q, 0.1f * q); quadTo(0.04f * q, -0.14f * q, -0.18f * q, -0.42f * q); close()
        }, q * 0.62f, q * 0.31f, PathDashPathEffect.Style.ROTATE)
        val stamp2 = Path().apply { addOval(RectF(-q * 0.3f, -q * 0.48f, q * 0.3f, q * 0.02f), Path.Direction.CW) }
        braid = PathDashPathEffect(stamp2, q * 0.55f, 0f, PathDashPathEffect.Style.ROTATE)
        val token = ++renderToken
        Bg.worker.execute {
            val bmp = renderLayer()
            Bg.main.post { if (token == renderToken) { layer?.recycle(); layer = bmp; layerAlpha = 0f } else bmp.recycle() }
        }
    }

    private var renderToken = 0
    private var layerAlpha = 0f
    private val layerPaint = Paint(Paint.FILTER_BITMAP_FLAG)

    /** Runs on the background thread: uses only local paints. */
    private fun renderLayer(): Bitmap {
        val p = fillPaint()
        val line = strokePaint(Color.WHITE, 2f)
        val rect = RectF()
        val bmp = Backdrops.render(World.ROPE, variant, chapter, w.toInt(), h.toInt(), dp)
        val c = Canvas(bmp)
        val pad = sp * 0.62f
        rect.set(ox - pad, oy - pad, ox + (b.cols - 1) * sp + pad, oy + (b.rows - 1) * sp + pad)
        // drop shadow
        p.color = Col.alpha(Color.BLACK, 0.35f)
        c.drawRoundRect(RectF(rect.left + 4 * dp, rect.top + 10 * dp, rect.right + 4 * dp, rect.bottom + 12 * dp), 22 * dp, 22 * dp, p)
        // planks
        val night = variant == 1
        val c1 = if (night) 0xFF5B4A3A.toInt() else 0xFFC9925B.toInt()
        val c2 = if (night) 0xFF4A3B2E.toInt() else 0xFFB57F4B.toInt()
        c.save()
        val clip = Path().apply { addRoundRect(rect, 22 * dp, 22 * dp, Path.Direction.CW) }
        c.clipPath(clip)
        val plankH = sp * 0.62f
        var y = rect.top; var k = 0
        val rnd = Random(7)
        while (y < rect.bottom) {
            p.color = Color.WHITE; p.shader = LinearGradient(0f, y, 0f, y + plankH, Col.light(if (k % 2 == 0) c1 else c2, 0.08f), Col.dark(if (k % 2 == 0) c1 else c2, 0.08f), Shader.TileMode.CLAMP)
            c.drawRect(rect.left, y, rect.right, y + plankH, p)
            p.shader = null
            line.color = Col.alpha(Color.BLACK, 0.25f); line.strokeWidth = 1.5f * dp
            c.drawLine(rect.left, y, rect.right, y, line)
            line.color = Col.alpha(Color.BLACK, 0.08f); line.strokeWidth = 1f * dp
            repeat(5) {
                val gy = y + rnd.nextFloat() * plankH
                val gx = rect.left + rnd.nextFloat() * rect.width()
                c.drawLine(gx, gy, gx + (40 + rnd.nextFloat() * 120) * dp, gy + (rnd.nextFloat() - 0.5f) * 4 * dp, line)
            }
            y += plankH; k++
        }
        c.restore()
        line.color = if (night) 0xFF2E2418.toInt() else 0xFF7A4E26.toInt(); line.strokeWidth = 5 * dp
        c.drawRoundRect(rect, 22 * dp, 22 * dp, line)
        line.color = Col.alpha(Color.WHITE, 0.25f); line.strokeWidth = 1.5f * dp
        c.drawRoundRect(RectF(rect.left + 4 * dp, rect.top + 4 * dp, rect.right - 4 * dp, rect.bottom - 4 * dp), 18 * dp, 18 * dp, line)
        // brass corner screws
        for ((cx, cy) in listOf(rect.left + 14 * dp to rect.top + 14 * dp, rect.right - 14 * dp to rect.top + 14 * dp, rect.left + 14 * dp to rect.bottom - 14 * dp, rect.right - 14 * dp to rect.bottom - 14 * dp)) {
            p.color = Color.WHITE; p.shader = RadialGradient(cx - 2 * dp, cy - 2 * dp, 7 * dp, 0xFFFFE6A0.toInt(), 0xFFB07A2A.toInt(), Shader.TileMode.CLAMP)
            c.drawCircle(cx, cy, 6 * dp, p); p.shader = null
            line.color = 0xFF6B4A1A.toInt(); line.strokeWidth = 1.5f * dp; c.drawLine(cx - 3.5f * dp, cy, cx + 3.5f * dp, cy, line)
        }
        // holes and rocks
        for (hIdx in 0 until b.holes) {
            val x = holeX(hIdx); val yy = holeY(hIdx)
            if (b.occ[hIdx] == -2) {
                if (!com.ngstudio.lumosort.engine.Sprites.drawCentered(c, "rope/rock", x, yy, sp * 0.62f)) drawRock(c, x, yy, p, line)
                continue
            }
            // recessed hole: bevel highlight below, inner shadow above
            p.color = Col.alpha(Color.WHITE, 0.28f); c.drawCircle(x, yy + 1.8f * dp, sp * 0.19f, p)
            p.color = Col.alpha(0xFF3A2414.toInt(), 0.9f); c.drawCircle(x, yy, sp * 0.19f, p)
            p.color = Color.WHITE; p.shader = RadialGradient(x, yy + sp * 0.05f, sp * 0.19f, intArrayOf(0xFF4A3020.toInt(), 0xFF1E1008.toInt()), null, Shader.TileMode.CLAMP)
            c.drawCircle(x, yy, sp * 0.155f, p); p.shader = null
        }
        return bmp
    }

    private fun drawRock(c: Canvas, x: Float, y: Float, p: Paint, line: Paint) {
        val r = sp * 0.26f
        val path = Path()
        val rnd = Random((x * 31 + y).toInt())
        for (k in 0 until 9) {
            val a = k / 9f * 6.283f
            val rr = r * (0.75f + rnd.nextFloat() * 0.3f)
            val xx = x + kotlin.math.cos(a) * rr; val yy = y + kotlin.math.sin(a) * rr * 0.85f
            if (k == 0) path.moveTo(xx, yy) else path.lineTo(xx, yy)
        }
        path.close()
        p.color = Color.WHITE; p.shader = RadialGradient(x - r * 0.3f, y - r * 0.4f, r * 1.4f, 0xFFB8BEC8.toInt(), 0xFF555B66.toInt(), Shader.TileMode.CLAMP)
        c.drawPath(path, p); p.shader = null
        line.color = Col.alpha(Color.BLACK, 0.3f); line.strokeWidth = 1.5f * dp; c.drawPath(path, line)
    }

    // ---------------- update ----------------
    override fun update(dt: Float) {
        super.update(dt)
        if (!::px.isInitialized) return
        val k = 1f - exp(-dt * 22f)
        for (peg in 0 until b.pegCount) {
            if (peg == dragPeg) continue
            val tx = holeX(b.pegHole[peg]); val ty = holeY(b.pegHole[peg])
            px[peg] = if (kotlin.math.abs(tx - px[peg]) < 0.3f) tx else px[peg] + (tx - px[peg]) * k
            py[peg] = if (kotlin.math.abs(ty - py[peg]) < 0.3f) ty else py[peg] + (ty - py[peg]) * k
        }
        for (r in 0 until b.ropeCount) {
            if (wobble[r] > 0) wobble[r] = max(0f, wobble[r] - dt * 1.6f)
            val free = b.ropeConflicts(r) == 0
            freeGlow[r] += ((if (free) 1f else 0f) - freeGlow[r]) * (1f - exp(-dt * 6f))
            if (b.removed[r] && fade[r] > 0) fade[r] = max(0f, fade[r] - dt * 2.5f)
        }
        if (hintPeg >= 0) hintT += dt
        if (settleTimer > 0) {
            settleTimer -= dt
            if (settleTimer <= 0) listener.onSettled()
        }
        particles.update(dt)
        if (winning) {
            winT += dt
            if (winT > 0.15f && winT - dt <= 0.15f) celebrate()
            if (winT > 1.7f && winT - dt <= 1.7f) listener.onWinShown()
        }
    }

    // ---------------- drawing ----------------
    override fun draw(c: Canvas) {
        c.drawColor(Backdrops.fallback(World.ROPE, variant, chapter))
        val l = layer ?: return
        layerAlpha = (layerAlpha + 0.08f).coerceAtMost(1f)
        layerPaint.alpha = (layerAlpha * 255).toInt()
        c.drawBitmap(l, 0f, 0f, layerPaint)
        if (!::px.isInitialized || layerAlpha < 1f) return
        val pegHoleTarget = if (dragPeg >= 0 || selectedPeg >= 0) (if (dragPeg >= 0) dragPeg else selectedPeg) else -1
        if (pegHoleTarget >= 0) drawValidHoles(c, pegHoleTarget)
        drawHintHole(c)
        // ropes in stacking order (bottom first); the rope being dragged is held above everything
        val dragged = if (dragPeg >= 0) b.pegRope[dragPeg] else -1
        val order = (0 until b.ropeCount).sortedBy { if (it == dragged) Int.MAX_VALUE else b.layer[it] }
        for (r in order) if (fade[r] > 0f) drawRope(c, r)
        if (showCrossings && !winning) drawCrossings(c)
        for (r in order) if (fade[r] > 0f) for (peg in b.pegsOf(r)) drawPeg(c, peg)
        particles.draw(c)
    }

    private fun ropeColor(r: Int) = Palette.of(colorIndex(r))
    private fun colorIndex(r: Int) = intArrayOf(0, 1, 2, 3, 4, 5, 6, 7, 8, 10, 13, 9, 11, 12)[r % 14]

    private fun pegPos(peg: Int): Pair<Float, Float> = if (peg == dragPeg) dragX to dragY else px[peg] to py[peg]

    /**
     * Per-rope geometry cache. A rope that is not moving keeps the same Path objects frame after frame, so the
     * twisted-strand stamps (hundreds of small shapes) are built once instead of every frame, and the GPU can reuse
     * their tessellation. Moving ropes (dragged / wobbling) are rebuilt each frame.
     */
    private class RopeGeo { val path = Path(); val fx1 = Path(); val fx2 = Path(); var key = Float.NaN; var valid = false }
    private val geo = Array(b.ropeCount) { RopeGeo() }
    private val fxP = fillPaint()
    private val effP = strokePaint(Color.WHITE, 8f)

    private fun ropeGeometry(r: Int): RopeGeo {
        val g = geo[r]
        val moving = wobble[r] > 0f || (dragPeg >= 0 && b.pegRope[dragPeg] == r)
        var key = ropeW
        var i = 1
        for (peg in b.pegsOf(r)) {
            val x = if (peg == dragPeg) dragX else px[peg]; val y = if (peg == dragPeg) dragY else py[peg]
            key += (x * 1.37f + y * 2.11f) * i; i++
        }
        if (!moving && g.valid && g.key == key) return g
        val path = g.path
        path.rewind()
        var first = true
        var prevX = 0f; var prevY = 0f
        for (peg in b.pegsOf(r)) {
            val x = if (peg == dragPeg) dragX else px[peg]; val y = if (peg == dragPeg) dragY else py[peg]
            if (first) { path.moveTo(x, y); first = false }
            else {
                val len = dist(prevX, prevY, x, y)
                val sag = len * 0.07f + wobble[r] * sin(time * 18f + r) * sp * 0.12f
                path.quadTo((prevX + x) / 2, (prevY + y) / 2 + sag, x, y)
            }
            prevX = x; prevY = y
        }
        g.fx1.rewind(); g.fx2.rewind()
        if (ropeStyle != 2) {
            effP.strokeWidth = ropeW
            effP.pathEffect = if (ropeStyle == 1) braid else twist
            effP.getFillPath(path, g.fx1)
            if (ropeStyle == 0) { effP.pathEffect = twistLight; effP.getFillPath(path, g.fx2) }
            effP.pathEffect = null
        }
        g.key = key; g.valid = !moving
        return g
    }

    /*
     * Settled ropes are recorded once into their own hardware layer (RenderNode, API 29+) and re-used every frame;
     * only a rope that is moving (dragged / wobbling / fading) is drawn live. Draw order is unchanged.
     */
    private val nodes = arrayOfNulls<Any>(b.ropeCount)
    private val nodeSig = DoubleArray(b.ropeCount) { Double.NaN }
    private val lastSig = DoubleArray(b.ropeCount) { Double.NaN }
    private val nodeBounds = RectF()

    private fun drawRope(c: Canvas, r: Int) {
        val col = ropeColor(r)
        val a = fade[r]
        val gg = ropeGeometry(r)
        val pth = gg.path
        val dragged = dragPeg >= 0 && b.pegRope[dragPeg] == r
        val tooLong = dragged && b.maxLen[r] > 0 && currentLen(r) > b.maxLen[r] * sp
        ropeP.pathEffect = null
        ropeP.strokeCap = Paint.Cap.ROUND
        // pulsing glow is always live, under the rope
        if (winning || freeGlow[r] > 0.05f) {
            val g = if (winning) 1f else freeGlow[r]
            ropeP.color = Col.alpha(if (winning) 0xFFFFE066.toInt() else Col.light(col, 0.5f), (0.25f + 0.15f * sin(time * 4f + r)) * g * a)
            ropeP.strokeWidth = ropeW * 2.2f
            c.drawPath(pth, ropeP)
        }
        val moving = dragged || wobble[r] > 0f || !gg.valid
        val sig = gg.key.toDouble() + a * 7919.0 + (if (tooLong) 0.5 else 0.0)
        if (android.os.Build.VERSION.SDK_INT >= 29 && c.isHardwareAccelerated && !moving && sig == lastSig[r]) {
            drawRopeNode(c, r, gg, col, a, sig)
        } else {
            drawRopeBody(c, gg, col, a, tooLong)
        }
        lastSig[r] = sig
        if (!winning && !dragged && b.isCovered(r)) {
            // lies under another rope and can't be lifted yet: faded back so the rope on top stands out
            ropeP.color = Col.alpha(0xFF2A1A10.toInt(), 0.5f * a); ropeP.strokeWidth = ropeW * 1.25f
            c.drawPath(pth, ropeP)
        }
        if (snipMode) {
            ropeP.color = Col.alpha(Color.WHITE, 0.25f + 0.2f * sin(time * 8f)); ropeP.strokeWidth = ropeW * 0.4f
            ropeP.pathEffect = DashPathEffect(floatArrayOf(6 * dp, 6 * dp), time * 30f)
            c.drawPath(pth, ropeP); ropeP.pathEffect = null
        }
    }

    @androidx.annotation.RequiresApi(29)
    private fun drawRopeNode(c: Canvas, r: Int, gg: RopeGeo, col: Int, a: Float, sig: Double) {
        val node = (nodes[r] as android.graphics.RenderNode?) ?: android.graphics.RenderNode("rope$r").also {
            it.setUseCompositingLayer(true, null); nodes[r] = it
        }
        if (nodeSig[r] != sig || !node.hasDisplayList()) {
            @Suppress("DEPRECATION") gg.path.computeBounds(nodeBounds, false)
            val pad = ropeW * 1.4f + 8 * dp
            val l = (nodeBounds.left - pad).toInt(); val t = (nodeBounds.top - pad).toInt()
            val rr = (nodeBounds.right + pad).toInt() + 1; val bb = (nodeBounds.bottom + pad).toInt() + 1
            node.setPosition(l, t, rr, bb)
            val rc = node.beginRecording()
            rc.translate(-l.toFloat(), -t.toFloat())
            drawRopeBody(rc, gg, col, a, false)
            node.endRecording()
            nodeSig[r] = sig
        }
        c.drawRenderNode(node)
    }

    private fun drawRopeBody(c: Canvas, gg: RopeGeo, col: Int, a: Float, tooLong: Boolean) {
        val pth = gg.path
        ropeP.pathEffect = null
        ropeP.strokeCap = Paint.Cap.ROUND
        // shadow
        c.save(); c.translate(3 * dp, 6 * dp)
        ropeP.color = Col.alpha(Color.BLACK, 0.25f * a); ropeP.strokeWidth = ropeW * 1.1f
        c.drawPath(pth, ropeP)
        c.restore()
        if (ropeStyle == 2) {
            // neon tube
            ropeP.color = Col.alpha(col, 0.3f * a); ropeP.strokeWidth = ropeW * 2f; c.drawPath(pth, ropeP)
            ropeP.color = Col.alpha(Col.light(col, 0.25f), a); ropeP.strokeWidth = ropeW * 0.85f; c.drawPath(pth, ropeP)
            ropeP.color = Col.alpha(Color.WHITE, 0.85f * a); ropeP.strokeWidth = ropeW * 0.28f; c.drawPath(pth, ropeP)
        } else {
            val body = if (tooLong) Col.mix(col, Color.RED, 0.5f) else col
            ropeP.color = Col.alpha(Col.dark(col, 0.5f), a); ropeP.strokeWidth = ropeW * 1.18f; c.drawPath(pth, ropeP)
            ropeP.color = Col.alpha(body, a); ropeP.strokeWidth = ropeW; c.drawPath(pth, ropeP)
            fxP.color = Col.alpha(Col.dark(col, 0.38f), 0.62f * a)
            c.drawPath(gg.fx1, fxP)
            if (ropeStyle == 0) {
                fxP.color = Col.alpha(Col.light(col, 0.45f), 0.55f * a)
                c.drawPath(gg.fx2, fxP)
            }
            // soft top sheen
            c.save(); c.translate(0f, -ropeW * 0.22f)
            ropeP.color = Col.alpha(Color.WHITE, 0.16f * a); ropeP.strokeWidth = ropeW * 0.3f
            c.drawPath(pth, ropeP)
            c.restore()
        }
    }

    private fun currentLen(r: Int): Float {
        var l = 0f
        var prev: Pair<Float, Float>? = null
        for (peg in b.pegsOf(r)) { val q = pegPos(peg); prev?.let { l += dist(it.first, it.second, q.first, q.second) }; prev = q }
        return l
    }

    private fun drawPeg(c: Canvas, peg: Int) {
        val r = b.pegRope[peg]
        val (x, y) = pegPos(peg)
        val col = ropeColor(r)
        val lifted = peg == dragPeg || peg == selectedPeg
        val rad = sp * (if (lifted) 0.27f else 0.22f)
        // a rope lying underneath has its pins faded too
        val a = fade[r] * (if (!winning && !lifted && b.isCovered(r)) 0.55f else 1f)
        if (lifted) { p.color = Col.alpha(Color.BLACK, 0.3f * a); c.drawCircle(x + 3 * dp, y + 8 * dp, rad, p) }
        val spritePath = if (b.fixed[peg]) "rope/screw" else "rope/pin_${colorIndex(r)}"
        if (com.ngstudio.lumosort.engine.Sprites.get(spritePath) != null) {
            p.color = Col.alpha(Color.BLACK, 0.3f * a); c.drawCircle(x + rad * 0.12f, y + rad * (if (lifted) 0.55f else 0.28f), rad * 0.98f, p)
            com.ngstudio.lumosort.engine.Sprites.drawCentered(c, spritePath, x, y, rad * 2.25f, (a * 255).toInt())
            if (b.fixed[peg]) { line.color = Col.alpha(col, a); line.strokeWidth = rad * 0.22f; c.drawCircle(x, y, rad * 1.12f, line) }
            else if (colorBlind) Palette.drawSymbol(c, colorIndex(r), x, y + rad * 0.05f, rad * 0.42f, a)
            if (b.maxLen[r] > 0f) { line.color = Col.alpha(Color.WHITE, 0.85f * a); line.strokeWidth = 1.8f * dp; c.drawCircle(x, y, rad * 1.3f, line) }
            return
        }
        if (b.fixed[peg]) {
            p.color = Color.WHITE; p.shader = RadialGradient(x - rad * 0.3f, y - rad * 0.3f, rad * 1.3f, 0xFFFFE6A0.toInt(), 0xFF9A6A20.toInt(), Shader.TileMode.CLAMP)
            c.drawCircle(x, y, rad * 1.05f, p); p.shader = null
            line.color = Col.alpha(col, a); line.strokeWidth = rad * 0.3f; c.drawCircle(x, y, rad * 0.9f, line)
            line.color = 0xFF5A3A10.toInt(); line.strokeWidth = rad * 0.22f
            c.drawLine(x - rad * 0.5f, y - rad * 0.5f, x + rad * 0.5f, y + rad * 0.5f, line)
            c.drawLine(x + rad * 0.5f, y - rad * 0.5f, x - rad * 0.5f, y + rad * 0.5f, line)
            return
        }
        // push-pin: shadow, pearl rim, glossy coloured dome
        p.color = Col.alpha(Color.BLACK, 0.32f * a); c.drawCircle(x + rad * 0.12f, y + rad * 0.28f, rad * 1.02f, p)
        p.color = Color.WHITE; p.shader = RadialGradient(x - rad * 0.4f, y - rad * 0.45f, rad * 1.6f, intArrayOf(Color.WHITE, 0xFFE4E0EE.toInt(), 0xFF9A93AE.toInt()), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        p.alpha = (a * 255).toInt(); c.drawCircle(x, y, rad, p); p.shader = null; p.alpha = 255
        p.color = Color.WHITE; p.shader = RadialGradient(x - rad * 0.25f, y - rad * 0.3f, rad * 0.95f, intArrayOf(Col.light(col, 0.5f), col, Col.dark(col, 0.4f)), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        p.alpha = (a * 255).toInt(); c.drawCircle(x, y, rad * 0.7f, p); p.shader = null; p.alpha = 255
        p.color = Col.alpha(Color.WHITE, 0.8f * a)
        rect.set(x - rad * 0.48f, y - rad * 0.52f, x - rad * 0.08f, y - rad * 0.22f); c.drawOval(rect, p)
        if (colorBlind) Palette.drawSymbol(c, colorIndex(r), x, y + rad * 0.1f, rad * 0.42f, a)
        if (b.maxLen[r] > 0f) { // short-rope marker: small knot ring
            line.color = Col.alpha(Color.WHITE, 0.8f * a); line.strokeWidth = 1.6f * dp
            c.drawCircle(x, y, rad * 1.25f, line)
        }
    }

    private fun drawValidHoles(c: Canvas, peg: Int) {
        val pulse = 0.5f + 0.5f * sin(time * 6f)
        for (hIdx in 0 until b.holes) {
            if (!b.canMove(peg, hIdx)) continue
            val x = holeX(hIdx); val y = holeY(hIdx)
            p.color = Col.alpha(if (hIdx == hoverHole) 0xFFFFE066.toInt() else 0xFF7CFFB2.toInt(), (if (hIdx == hoverHole) 0.7f else 0.25f + 0.2f * pulse))
            c.drawCircle(x, y, sp * (if (hIdx == hoverHole) 0.3f else 0.22f), p)
        }
    }

    private fun drawHintHole(c: Canvas) {
        if (hintPeg < 0) return
        val pulse = 0.5f + 0.5f * sin(hintT * 6f)
        val (x0, y0) = pegPos(hintPeg)
        val x1 = holeX(hintHole); val y1 = holeY(hintHole)
        line.color = Col.alpha(0xFFFFE066.toInt(), 0.5f + 0.4f * pulse); line.strokeWidth = 4 * dp
        line.pathEffect = DashPathEffect(floatArrayOf(10 * dp, 8 * dp), -hintT * 50 * dp)
        c.drawLine(x0, y0, x1, y1, line)
        line.pathEffect = null
        line.strokeWidth = 5 * dp
        c.drawCircle(x0, y0, sp * (0.32f + 0.05f * pulse), line)
        c.drawCircle(x1, y1, sp * (0.28f + 0.05f * pulse), line)
    }

    private fun drawCrossings(c: Canvas) {
        val pulse = 0.6f + 0.4f * sin(time * 5f)
        for (r in 0 until b.ropeCount) {
            if (b.removed[r]) continue
            for (pA in b.pegStart[r] until b.pegStart[r + 1] - 1) {
                for (o in r + 1 until b.ropeCount) {
                    if (b.removed[o]) continue
                    for (pB in b.pegStart[o] until b.pegStart[o + 1] - 1) {
                        if (!b.conflict(b.pegHole[pA], b.pegHole[pA + 1], b.pegHole[pB], b.pegHole[pB + 1])) continue
                        val pt = intersect(pA, pA + 1, pB, pB + 1) ?: continue
                        p.color = Col.alpha(0xFFFF3B5C.toInt(), 0.9f * pulse)
                        c.drawCircle(pt.first, pt.second, ropeW * 0.32f, p)
                        line.color = Col.alpha(Color.WHITE, 0.9f); line.strokeWidth = 1.5f * dp
                        c.drawCircle(pt.first, pt.second, ropeW * 0.32f, line)
                    }
                }
            }
        }
    }

    private fun intersect(a1: Int, a2: Int, b1: Int, b2: Int): Pair<Float, Float>? {
        val (x1, y1) = pegPos(a1); val (x2, y2) = pegPos(a2); val (x3, y3) = pegPos(b1); val (x4, y4) = pegPos(b2)
        val d = (x1 - x2) * (y3 - y4) - (y1 - y2) * (x3 - x4)
        if (kotlin.math.abs(d) < 1e-3f) return (x3 + x4) / 2 to (y3 + y4) / 2
        val t = ((x1 - x3) * (y3 - y4) - (y1 - y3) * (x3 - x4)) / d
        val sx = x1 + t * (x2 - x1); val sy = y1 + t * (y2 - y1)
        val len = dist(x1, y1, x2, y2)
        return sx to sy + len * 0.07f * 4 * t * (1 - t)
    }

    // ---------------- input ----------------
    private fun pegAt(x: Float, y: Float): Int {
        var best = -1; var bd = sp * 0.42f
        for (peg in 0 until b.pegCount) {
            if (b.removed[b.pegRope[peg]]) continue
            val d = dist(px[peg], py[peg], x, y)
            if (d < bd) { bd = d; best = peg }
        }
        return best
    }

    private fun holeAt(x: Float, y: Float, radius: Float): Int {
        var best = -1; var bd = radius
        for (hIdx in 0 until b.holes) {
            val d = dist(holeX(hIdx), holeY(hIdx), x, y)
            if (d < bd) { bd = d; best = hIdx }
        }
        return best
    }

    private fun ropeAt(x: Float, y: Float): Int {
        var best = -1; var bd = 22 * dp
        for (r in 0 until b.ropeCount) {
            if (b.removed[r]) continue
            for (q in b.pegStart[r] until b.pegStart[r + 1] - 1) {
                val d = segDist(x, y, px[q], py[q], px[q + 1], py[q + 1])
                if (d < bd) { bd = d; best = r }
            }
        }
        return best
    }

    private fun segDist(x: Float, y: Float, x1: Float, y1: Float, x2: Float, y2: Float): Float {
        val dx = x2 - x1; val dy = y2 - y1
        val l2 = dx * dx + dy * dy
        val t = if (l2 == 0f) 0f else (((x - x1) * dx + (y - y1) * dy) / l2).coerceIn(0f, 1f)
        val cx = x1 + t * dx; val cy = y1 + t * dy
        return sqrt((x - cx) * (x - cx) + (y - cy) * (y - cy))
    }

    override fun touch(e: MotionEvent): Boolean {
        if (winning || !::px.isInitialized) return true
        val x = e.x; val y = e.y
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = x; downY = y
                if (snipMode) {
                    val r = ropeAt(x, y)
                    if (r >= 0) snip(r)
                    return true
                }
                val peg = pegAt(x, y)
                if (peg >= 0) {
                    if (b.fixed[peg]) { Audio.play(Sfx.INVALID); Haptics.bump(); listener.onInvalid(); wobble[b.pegRope[peg]] = 0.6f; return true }
                    if (b.isCovered(b.pegRope[peg])) {
                        // lies under another rope: it doesn't move
                        Audio.play(Sfx.INVALID); Haptics.bump(); listener.onInvalid()
                        wobble[b.pegRope[peg]] = 0.6f; selectedPeg = -1
                        return true
                    }
                    dragPeg = peg; dragX = px[peg]; dragY = py[peg]
                    hintPeg = -1
                    Audio.play(Sfx.ROPE_PICK); Haptics.tick()
                } else if (selectedPeg >= 0) {
                    val hIdx = holeAt(x, y, sp * 0.45f)
                    if (hIdx >= 0) tryMove(selectedPeg, hIdx) else selectedPeg = -1
                }
            }
            MotionEvent.ACTION_MOVE -> if (dragPeg >= 0) {
                dragX = x.coerceIn(ox - sp * 0.5f, ox + (b.cols - 1) * sp + sp * 0.5f)
                dragY = (y - 18 * dp).coerceIn(oy - sp * 0.5f, oy + (b.rows - 1) * sp + sp * 0.5f)
                val hIdx = holeAt(dragX, dragY, sp * 0.5f)
                hoverHole = if (hIdx >= 0 && b.canMove(dragPeg, hIdx)) hIdx else -1
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (dragPeg >= 0) {
                val peg = dragPeg
                val moved = dist(downX, downY, x, y) > 12 * dp
                dragPeg = -1; hoverHole = -1
                px[peg] = dragX; py[peg] = dragY
                if (!moved) {
                    selectedPeg = if (selectedPeg == peg) -1 else peg
                } else {
                    val hIdx = holeAt(dragX, dragY, sp * 0.6f)
                    if (hIdx >= 0 && hIdx != b.pegHole[peg] && b.canMove(peg, hIdx)) tryMove(peg, hIdx)
                    else if (hIdx != b.pegHole[peg]) { Audio.play(Sfx.INVALID, 0.7f); Haptics.bump(); listener.onInvalid() }
                    selectedPeg = -1
                }
            }
        }
        return true
    }

    /** QA autoplay entry point. */
    fun autoMove(peg: Int, hole: Int) = tryMove(peg, hole)

    private fun tryMove(peg: Int, hole: Int) {
        val r = b.pegRope[peg]
        if (!game.move(peg, hole)) { Audio.play(Sfx.INVALID); Haptics.bump(); listener.onInvalid(); return }
        selectedPeg = -1
        hintPeg = -1
        wobble[r] = 1f
        Audio.play(Sfx.ROPE_DROP)
        Haptics.tick()
        afterChange()
        listener.onMoved()
        settleTimer = 0.18f
    }

    private fun afterChange() {
        for (q in 0 until b.ropeCount) {
            val free = !b.removed[q] && b.ropeConflicts(q) == 0
            if (free && !wasFree[q]) {
                Audio.play(Sfx.ROPE_FREE, 0.7f, 0.9f + q * 0.03f)
                for (peg in b.pegsOf(q)) particles.burst(px[peg], py[peg], 6, 120 * dp, 4 * dp, intArrayOf(Col.light(ropeColor(q), 0.5f), Color.WHITE), Particles.STAR, 0.6f)
            }
            wasFree[q] = free
        }
    }

    private fun snip(r: Int) {
        snipMode = false
        game.snip(r)
        Audio.play(Sfx.SNIP); Haptics.click()
        for (peg in b.pegsOf(r)) particles.burst(px[peg], py[peg], 10, 200 * dp, 5 * dp, intArrayOf(ropeColor(r), Color.WHITE), Particles.CONFETTI, 0.9f, 500f * dp)
        afterChange()
        listener.onMoved()
        settleTimer = 0.3f
    }

    fun showHint(peg: Int, hole: Int) { hintPeg = peg; hintHole = hole; hintT = 0f; selectedPeg = -1 }
    fun clearHint() { hintPeg = -1 }

    fun syncState() {
        dragPeg = -1; selectedPeg = -1; hintPeg = -1
        for (r in 0 until b.ropeCount) wasFree[r] = !b.removed[r] && b.ropeConflicts(r) == 0
    }

    fun playWin() {
        if (winning) return
        winning = true; winT = 0f; dragPeg = -1; selectedPeg = -1
    }

    private fun celebrate() {
        val cols = intArrayOf(0xFFFFC23D.toInt(), 0xFFFF6EC7.toInt(), 0xFF2EC4B6.toInt(), 0xFF9B59FF.toInt(), Color.WHITE)
        for (k in 0 until 60) {
            particles.emit(Random.nextFloat() * w, -20 * dp, (Random.nextFloat() - 0.5f) * 200 * dp, (80 + Random.nextFloat() * 200) * dp,
                2.2f + Random.nextFloat(), (5 + Random.nextFloat() * 5) * dp, cols[Random.nextInt(cols.size)], Particles.CONFETTI, 260f * dp, 0.6f)
        }
        for (peg in 0 until b.pegCount) if (!b.removed[b.pegRope[peg]]) particles.burst(px[peg], py[peg], 5, 150 * dp, 4 * dp, cols, Particles.STAR, 0.8f)
        for (r in 0 until b.ropeCount) wobble[r] = 1f
    }

    override fun dispose() {
        layer?.recycle(); layer = null
        if (android.os.Build.VERSION.SDK_INT >= 29) for (n in nodes) (n as android.graphics.RenderNode?)?.discardDisplayList()
    }

    @Suppress("unused") private fun unused() = lerp(0f, 1f, Ease.outCubic(0.5f))
}
