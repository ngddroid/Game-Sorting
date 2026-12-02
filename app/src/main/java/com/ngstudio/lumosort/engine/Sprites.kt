package com.ngstudio.lumosort.engine

import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.LruCache

/**
 * 3D-rendered sprites (made with Godot, see tools/godot) loaded from assets/sprites/<group>/<name>.webp.
 * Every painter falls back to its procedural drawing when a sprite is missing.
 */
object Sprites {
    private lateinit var assets: AssetManager
    private val missing = HashSet<String>()
    private val cache = object : LruCache<String, Bitmap>(28 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    @Volatile var ready = false; private set

    fun init(am: AssetManager) { assets = am; ready = true }

    /** Full-resolution sprite, or null if it doesn't exist. */
    fun get(path: String): Bitmap? {
        if (!ready || path in missing) return null
        cache.get(path)?.let { return it }
        val b = runCatching {
            assets.open("sprites/$path.webp").use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 }) }
        }.getOrNull()
        if (b == null) { synchronized(missing) { missing.add(path) }; return null }
        cache.put(path, b)
        return b
    }

    /** Sprite pre-scaled to [w] px wide (cached), for frequently drawn small pieces. */
    fun scaled(path: String, w: Int): Bitmap? {
        if (w <= 0) return null
        val key = "$path@$w"
        cache.get(key)?.let { return it }
        val src = get(path) ?: return null
        val h = (src.height * w / src.width.toFloat()).toInt().coerceAtLeast(1)
        val b = Bitmap.createScaledBitmap(src, w, h, true)
        cache.put(key, b)
        return b
    }

    fun aspect(path: String): Float = get(path)?.let { it.height / it.width.toFloat() } ?: 1f

    /** Draws a sprite with its centre at (cx, cy) and the given width. Returns false if missing. */
    fun drawCentered(c: Canvas, path: String, cx: Float, cy: Float, width: Float, alpha: Int = 255, flip: Boolean = false): Boolean {
        val b = get(path) ?: return false
        val h = width * b.height / b.width
        paint.alpha = alpha
        if (flip) { c.save(); c.scale(-1f, 1f, cx, cy) }
        rect.set(cx - width / 2, cy - h / 2, cx + width / 2, cy + h / 2)
        c.drawBitmap(b, null, rect, paint)
        if (flip) c.restore()
        paint.alpha = 255
        return true
    }

    /** Draws a sprite inside a box of [box] px, bottom-aligned at [bottom], centred on [cx]. */
    fun drawFit(c: Canvas, path: String, cx: Float, bottom: Float, box: Float, alpha: Int = 255): Boolean {
        val b = get(path) ?: return false
        val s = box / maxOf(b.width, b.height)
        val w = b.width * s; val h = b.height * s
        paint.alpha = alpha
        rect.set(cx - w / 2, bottom - h, cx + w / 2, bottom)
        c.drawBitmap(b, null, rect, paint)
        paint.alpha = 255
        return true
    }

    /** Draws into an explicit rectangle. */
    fun drawRect(c: Canvas, path: String, l: Float, t: Float, r: Float, b: Float, alpha: Int = 255): Boolean {
        val bmp = get(path) ?: return false
        paint.alpha = alpha
        rect.set(l, t, r, b)
        c.drawBitmap(bmp, null, rect, paint)
        paint.alpha = 255
        return true
    }

    /** Warms the cache off the main thread. */
    fun preload(paths: List<String>) { for (p in paths) get(p) }
}
