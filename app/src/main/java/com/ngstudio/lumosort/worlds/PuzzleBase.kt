package com.ngstudio.lumosort.worlds

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.ngstudio.core.World
import com.ngstudio.lumosort.engine.Backdrops
import com.ngstudio.lumosort.engine.Particles
import com.ngstudio.lumosort.engine.Scene
import kotlin.random.Random

/** Shared plumbing for the newer worlds: async scenery, particles, win celebration, hints. */
abstract class PuzzleBase(val world: World, val listener: SceneListener, val variant: Int, val chapter: Int) : Scene() {
    val particles = Particles(700)
    private var bg: Bitmap? = null
    private var bgAlpha = 0f
    private val bgPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private var renderToken = 0
    var colorBlind = false
    var winning = false; protected set
    protected var winT = 0f
    protected var hintT = 0f
    var hint = -1; protected set
    private var wasAnimating = false

    protected val accent get() = Backdrops.accent(world, variant, chapter)
    protected val glowColor get() = Backdrops.glow(world, variant, chapter)

    /** True while pieces are still moving (the controller waits for this before checking win / dead ends). */
    abstract val animating: Boolean
    protected abstract fun layout()
    protected abstract fun drawBoard(c: Canvas)
    protected open fun step(dt: Float) {}
    protected open fun ambient(dt: Float) {}
    abstract fun syncState()
    abstract fun finishAll()
    /** Performs a solver move as if the player made it (QA autoplay). */
    abstract fun perform(move: Int)

    override fun resize(width: Float, height: Float) {
        super.resize(width, height)
        if (width <= 0 || height <= 0) return
        val token = ++renderToken
        val d = dp
        Bg.worker.execute {
            val b = Backdrops.render(world, variant, chapter, width.toInt(), height.toInt(), d)
            Bg.main.post { if (token == renderToken) { bg?.recycle(); bg = b; bgAlpha = 0f } else b.recycle() }
        }
        layout()
    }

    override fun update(dt: Float) {
        super.update(dt)
        step(dt)
        particles.update(dt)
        if (!reducedMotion) ambient(dt)
        if (hint >= 0) hintT += dt
        val anim = animating
        if (wasAnimating && !anim) listener.onSettled()
        wasAnimating = anim
        if (winning) {
            winT += dt
            if (winT > 0.15f && winT - dt <= 0.15f) celebrate()
            if (winT > 1.6f && winT - dt <= 1.6f) listener.onWinShown()
        }
    }

    /** Call after an instant (non-animated) move so the controller still gets a settle callback. */
    protected fun settleNow() { wasAnimating = true }

    override fun draw(c: Canvas) {
        c.drawColor(Backdrops.fallback(world, variant, chapter))
        bg?.let { bgAlpha = (bgAlpha + 0.08f).coerceAtMost(1f); bgPaint.alpha = (bgAlpha * 255).toInt(); c.drawBitmap(it, 0f, 0f, bgPaint) }
        drawBoard(c)
        particles.draw(c)
    }

    /** Re-runs layout (e.g. after the "+1" helper adds a container) and resyncs visuals. */
    fun layout2() { if (w > 0f) layout(); syncState() }

    fun showHint(move: Int) { hint = move; hintT = 0f }
    fun clearHint() { hint = -1 }

    fun playWin() { if (!winning) { winning = true; winT = 0f; clearHint() } }

    protected open fun celebrate() {
        val cols = intArrayOf(0xFFFFC23D.toInt(), 0xFFFF6EC7.toInt(), 0xFF2EC4B6.toInt(), 0xFF9B59FF.toInt(), 0xFF4CC9F0.toInt(), Color.WHITE)
        for (k in 0 until 70) {
            particles.emit(Random.nextFloat() * w, -20f * dp, (Random.nextFloat() - 0.5f) * 220f * dp, (80 + Random.nextFloat() * 200) * dp,
                2.2f + Random.nextFloat(), (5 + Random.nextFloat() * 5) * dp, cols[Random.nextInt(cols.size)], Particles.CONFETTI, 260f * dp, 0.6f)
        }
    }

    override fun dispose() { bg?.recycle(); bg = null }
}
