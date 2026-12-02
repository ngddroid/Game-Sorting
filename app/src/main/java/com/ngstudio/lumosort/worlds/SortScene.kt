package com.ngstudio.lumosort.worlds

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.view.MotionEvent
import com.ngstudio.core.World
import com.ngstudio.core.sort.Locks
import com.ngstudio.core.sort.SortGame
import com.ngstudio.core.sort.SortMove
import com.ngstudio.lumosort.audio.Audio
import com.ngstudio.lumosort.audio.Haptics
import com.ngstudio.lumosort.audio.Sfx
import com.ngstudio.lumosort.engine.Backdrops
import com.ngstudio.lumosort.engine.Col
import com.ngstudio.lumosort.engine.Particles
import com.ngstudio.lumosort.engine.Scene
import com.ngstudio.lumosort.engine.fillPaint
import com.ngstudio.lumosort.engine.strokePaint
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/** Background rendering thread shared by the scenes. */
object Bg {
    val worker: java.util.concurrent.ExecutorService = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "lumo-bg").apply { isDaemon = true } }
    val main = android.os.Handler(android.os.Looper.getMainLooper())
}

/** Callbacks from a scene to the game controller. */
interface SceneListener {
    fun onMoved()
    fun onInvalid()
    fun onSettled()
    fun onWinShown()
}

/** Shared behavior of the three sorting worlds (water, birds, nuts). */
abstract class SortScene(
    val world: World,
    val game: SortGame,
    val listener: SceneListener,
    val variant: Int,
    val chapter: Int,
) : Scene() {
    val n = game.n
    val cap = game.cap
    val particles = Particles(700)
    protected var bg: Bitmap? = null
    var selected = -1; protected set
    protected val busy = BooleanArray(n)
    protected val shake = FloatArray(n)
    protected val glow = FloatArray(n)
    protected val lift = FloatArray(n)
    var colorBlind = false

    var hintFrom = -1; private set
    var hintTo = -1; private set
    private var hintT = 0f

    var winning = false; protected set
    protected var winT = 0f

    /** Animated layout: current and target anchor per container. */
    protected val curX = FloatArray(n); protected val curY = FloatArray(n)
    protected val tgtX = FloatArray(n); protected val tgtY = FloatArray(n)
    private var laidOut = false

    protected val accent get() = Backdrops.accent(world, variant, chapter)
    protected val glowColor get() = Backdrops.glow(world, variant, chapter)

    abstract inner class Anim {
        var t = 0f
        var done = false
        abstract fun step(dt: Float)
        open fun draw(c: Canvas) {}
        /** Jump to the end state (used before undo / restart). */
        open fun finish() { done = true }
    }

    protected val anims = ArrayList<Anim>()
    val animating get() = anims.isNotEmpty()

    /** Containers visible on the board (booster spare hidden until opened). */
    fun isVisible(i: Int) = !(Locks.type(game.pos.lockSpec[i]) == Locks.BOOSTER && game.pos.extra == 0)
    val visible: List<Int> get() = (0 until n).filter { isVisible(it) }

    private var bgAlpha = 0f
    private val bgPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private var renderToken = 0

    override fun resize(width: Float, height: Float) {
        super.resize(width, height)
        if (width <= 0 || height <= 0) return
        val token = ++renderToken
        val d = dp
        // scenery is rendered off the main thread so the level opens instantly
        Bg.worker.execute {
            val b = Backdrops.render(world, variant, chapter, width.toInt(), height.toInt(), d)
            Bg.main.post { if (token == renderToken) { bg?.recycle(); bg = b; bgAlpha = 0f } else b.recycle() }
        }
        relayout(snap = true)
    }

    /** Computes target anchors (tgtX/tgtY) and sizes for the visible containers. */
    protected abstract fun layout(order: List<Int>)
    abstract fun hit(x: Float, y: Float): Int
    protected abstract fun startMove(m: SortMove)
    protected abstract fun drawBoard(c: Canvas)
    protected open fun drawAmbientBack(c: Canvas) {}
    protected open fun ambient(dt: Float) {}

    fun relayout(snap: Boolean) {
        layout(visible)
        if (snap || !laidOut) { for (i in 0 until n) { curX[i] = tgtX[i]; curY[i] = tgtY[i] } }
        laidOut = true
    }

    override fun update(dt: Float) {
        super.update(dt)
        val k = 1f - exp(-dt * 12f)
        for (i in 0 until n) {
            curX[i] += (tgtX[i] - curX[i]) * k
            curY[i] += (tgtY[i] - curY[i]) * k
            val target = if (i == selected) 1f else 0f
            lift[i] += (target - lift[i]) * (1f - exp(-dt * 18f))
            if (shake[i] > 0) shake[i] = (shake[i] - dt).coerceAtLeast(0f)
            if (glow[i] > 0) glow[i] = (glow[i] - dt * 0.8f).coerceAtLeast(0f)
        }
        if (hintFrom >= 0) hintT += dt
        if (anims.isNotEmpty()) {
            val copy = ArrayList(anims)
            for (a in copy) { a.t += dt; a.step(dt) }
            val before = anims.size
            anims.removeAll { it.done }
            if (anims.size < before && anims.isEmpty()) listener.onSettled()
        }
        particles.update(dt)
        if (!reducedMotion) ambient(dt)
        if (winning) {
            winT += dt
            if (winT > 0.15f && winT - dt <= 0.15f) celebrate()
            if (winT > 1.6f && winT - dt <= 1.6f) listener.onWinShown()
        }
    }

    override fun draw(c: Canvas) {
        c.drawColor(Backdrops.fallback(world, variant, chapter))
        bg?.let { bgAlpha = (bgAlpha + 0.08f).coerceAtMost(1f); bgPaint.alpha = (bgAlpha * 255).toInt(); c.drawBitmap(it, 0f, 0f, bgPaint) }
        drawAmbientBack(c)
        drawBoard(c)
        for (a in anims) a.draw(c)
        drawHint(c)
        particles.draw(c)
    }

    protected fun shakeOffset(i: Int): Float = if (shake[i] > 0) sin(shake[i] * 60f) * 7f * dp * (shake[i] / 0.35f) else 0f

    override fun touch(e: MotionEvent): Boolean {
        if (e.actionMasked != MotionEvent.ACTION_DOWN) return true
        if (winning) return true
        tap(hit(e.x, e.y))
        return true
    }

    fun tap(i: Int) {
        if (i < 0 || !isVisible(i)) { if (selected >= 0) deselect(); return }
        val sel = selected
        if (sel < 0) {
            if (busy[i]) return
            if (game.pickCount(i) > 0) select(i)
            else { invalid(i) }
            return
        }
        if (i == sel) { deselect(); return }
        if (busy[i] || busy[sel]) return
        val m = game.tryMove(sel, i)
        if (m != null) {
            selected = -1
            clearHint()
            busy[m.from] = true; busy[m.to] = true
            startMove(m)
            listener.onMoved()
        } else if (game.pickCount(i) > 0) {
            Audio.play(Sfx.SELECT, 0.6f)
            selected = i
            onSelect(i)
        } else {
            invalid(i)
        }
    }

    protected open fun onSelect(i: Int) {}

    private fun select(i: Int) {
        selected = i
        Audio.play(Sfx.SELECT)
        Haptics.tick()
        onSelect(i)
    }

    fun deselect() { selected = -1 }

    private fun invalid(i: Int) {
        shake[i] = 0.35f
        Audio.play(Sfx.INVALID)
        Haptics.bump()
        listener.onInvalid()
    }

    fun showHint(from: Int, to: Int) { hintFrom = from; hintTo = to; hintT = 0f; selected = -1 }
    fun clearHint() { hintFrom = -1; hintTo = -1 }

    /** Ends all animations instantly (before undo / booster changes). */
    fun finishAll() {
        for (a in ArrayList(anims)) a.finish()
        anims.clear()
        for (i in 0 until n) busy[i] = false
        resetVisuals()
    }

    protected open fun resetVisuals() {}

    /** Called after the game state changed without an animation (undo, booster). */
    open fun syncState() {
        selected = -1
        relayout(snap = false)
    }

    fun playWin() {
        if (winning) return
        winning = true; winT = 0f
        selected = -1; clearHint()
    }

    protected open fun celebrate() {
        val cols = intArrayOf(0xFFFFC23D.toInt(), 0xFFFF6EC7.toInt(), 0xFF2EC4B6.toInt(), 0xFF9B59FF.toInt(), 0xFF4CC9F0.toInt(), Color.WHITE)
        for (k in 0 until 70) {
            particles.emit(Random.nextFloat() * w, -20f * dp, (Random.nextFloat() - 0.5f) * 220f * dp, (80 + Random.nextFloat() * 200) * dp,
                2.2f + Random.nextFloat(), (5 + Random.nextFloat() * 5) * dp, cols[Random.nextInt(cols.size)], Particles.CONFETTI, 260f * dp, 0.6f)
        }
        for (i in visible) { glow[i] = 1.2f; particles.burst(curX[i], curY[i], 10, 160f * dp, 5f * dp, cols, Particles.STAR, 0.9f) }
    }

    // ----- hint drawing -----
    private val hintPaint = strokePaint(Color.WHITE, 3f)
    private val hintFill = fillPaint(Color.WHITE)
    private val hintPath = Path()

    /** Anchor point (top centre) used for hint arrows. */
    protected abstract fun topOf(i: Int): FloatArray

    private fun drawHint(c: Canvas) {
        if (hintFrom < 0 || hintTo < 0) return
        val a = topOf(hintFrom); val b = topOf(hintTo)
        val pulse = 0.55f + 0.45f * sin(hintT * 6f)
        hintPaint.strokeWidth = 4f * dp
        hintPaint.color = Col.alpha(0xFFFFE066.toInt(), pulse)
        hintPaint.pathEffect = DashPathEffect(floatArrayOf(12f * dp, 9f * dp), -hintT * 60f * dp)
        val midX = (a[0] + b[0]) / 2; val midY = minOf(a[1], b[1]) - 60f * dp - abs(a[0] - b[0]) * 0.15f
        hintPath.rewind(); hintPath.moveTo(a[0], a[1] - 8 * dp); hintPath.quadTo(midX, midY, b[0], b[1] - 8 * dp)
        c.drawPath(hintPath, hintPaint)
        hintPaint.pathEffect = null
        // arrow head
        hintFill.color = Col.alpha(0xFFFFE066.toInt(), pulse)
        val dx = b[0] - midX; val dy = (b[1] - 8 * dp) - midY
        val len = kotlin.math.sqrt(dx * dx + dy * dy).coerceAtLeast(1f)
        val ux = dx / len; val uy = dy / len
        val tipX = b[0]; val tipY = b[1] - 8 * dp
        hintPath.rewind()
        hintPath.moveTo(tipX, tipY)
        hintPath.lineTo(tipX - ux * 16 * dp - uy * 9 * dp, tipY - uy * 16 * dp + ux * 9 * dp)
        hintPath.lineTo(tipX - ux * 16 * dp + uy * 9 * dp, tipY - uy * 16 * dp - ux * 9 * dp)
        hintPath.close()
        c.drawPath(hintPath, hintFill)
        // rings
        hintPaint.color = Col.alpha(0xFFFFE066.toInt(), 0.35f * pulse)
        hintPaint.strokeWidth = 10f * dp
        c.drawCircle(a[0], a[1] + 20 * dp, 26f * dp * (1f + 0.1f * pulse), hintPaint)
    }

    override fun dispose() { bg?.recycle(); bg = null }

    protected fun pieceHidden(id: Int) = game.isHidden(id)

    @Suppress("unused")
    protected val debugPaint = Paint()
}
