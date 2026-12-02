package com.ngstudio.lumosort.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.SoundPool
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.ngstudio.core.World
import com.ngstudio.lumosort.R
import com.ngstudio.lumosort.data.Store
import kotlin.random.Random

enum class Sfx(val res: Int, val volume: Float = 1f) {
    TAP(R.raw.ui_tap, 0.9f), BACK(R.raw.ui_back, 0.9f), TOGGLE(R.raw.ui_toggle, 0.9f), POPUP(R.raw.ui_popup, 0.8f), ERROR(R.raw.ui_error, 0.8f),
    SELECT(R.raw.select, 0.6f), INVALID(R.raw.invalid, 0.7f), UNDO(R.raw.undo, 0.8f), BOOSTER(R.raw.booster, 0.8f),
    HINT(R.raw.hint, 0.8f), UNLOCK(R.raw.unlock, 0.9f), LEVEL_START(R.raw.level_start, 0.6f),
    POUR(R.raw.water_pour, 0.9f), SPLASH(R.raw.water_splash, 0.7f), CORK(R.raw.water_cork, 0.9f), FLASK_DONE(R.raw.water_complete, 0.7f),
    CHIRP1(R.raw.bird_chirp_1, 1f), CHIRP2(R.raw.bird_chirp_2, 1f), CHIRP3(R.raw.bird_chirp_3, 1f),
    CHIRP4(R.raw.bird_chirp_4, 1f), CHIRP5(R.raw.bird_chirp_5, 1f), CHIRP6(R.raw.bird_chirp_6, 1f),
    HOP(R.raw.bird_hop, 1f), FLAP(R.raw.bird_flap, 1f), FLYAWAY(R.raw.bird_flyaway, 0.9f),
    NUT_LIFT(R.raw.nut_lift, 0.8f), NUT_DROP(R.raw.nut_drop, 1f), CLINK(R.raw.nut_clink, 0.7f), BOLT_DONE(R.raw.bolt_complete, 0.7f),
    ROPE_PICK(R.raw.rope_pick, 1f), ROPE_DROP(R.raw.rope_drop, 1f), ROPE_FREE(R.raw.rope_free, 0.7f), SNIP(R.raw.rope_snip, 1f),
    STAR1(R.raw.star_1, 0.7f), STAR2(R.raw.star_2, 0.7f), STAR3(R.raw.star_3, 0.7f), COIN(R.raw.coin, 0.6f),
    WIN(R.raw.win_fanfare, 0.75f), NOVA(R.raw.nova_fanfare, 0.75f), GIFT(R.raw.gift_open, 0.8f), ACHIEVEMENT(R.raw.achievement, 0.8f),
    CANDY_POUR(R.raw.candy_pour, 0.8f), CANDY_LAND(R.raw.candy_land, 0.7f), BELT_FULL(R.raw.belt_full, 0.9f), JAR_DONE(R.raw.jar_done, 0.8f),
    GOODS_PICK(R.raw.goods_pick, 0.9f), GOODS_PLACE(R.raw.goods_place, 0.8f), GOODS_MATCH(R.raw.goods_match, 0.85f), STOCK_ADVANCE(R.raw.stock_advance, 0.9f);

    companion object {
        val chirps = arrayOf(CHIRP1, CHIRP2, CHIRP3, CHIRP4, CHIRP5, CHIRP6)
    }
}

enum class Track(val res: Int) {
    MENU(R.raw.music_menu), WATER(R.raw.music_water), BIRD(R.raw.music_bird), NUT(R.raw.music_nut), ROPE(R.raw.music_rope),
    LOOP(R.raw.music_loop), GOODS(R.raw.music_goods);

    companion object {
        fun of(w: World) = when (w) {
            World.WATER -> WATER; World.BIRD -> BIRD; World.NUT -> NUT; World.ROPE -> ROPE
            World.LOOP -> LOOP; World.GOODS -> GOODS; World.REEF -> WATER
        }
    }
}

object Audio {
    private lateinit var app: Context
    private var pool: SoundPool? = null
    private val ids = IntArray(Sfx.entries.size)
    private val loaded = BooleanArray(Sfx.entries.size)
    private val lastPlay = LongArray(Sfx.entries.size)
    private val main = Handler(Looper.getMainLooper())

    private var player: MediaPlayer? = null
    private var next: MediaPlayer? = null
    private var track: Track? = null
    private var paused = false
    private var duck = 1f
    private var fade = 1f

    fun init(ctx: Context) {
        app = ctx.applicationContext
        val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        val sp = SoundPool.Builder().setMaxStreams(10).setAudioAttributes(attrs).build()
        sp.setOnLoadCompleteListener { _, sampleId, status ->
            if (status == 0) { val i = ids.indexOf(sampleId); if (i >= 0) loaded[i] = true }
        }
        for (s in Sfx.entries) ids[s.ordinal] = sp.load(app, s.res, 1)
        pool = sp
    }

    /** Plays a sound effect with slight random pitch so repeats sound natural. */
    fun play(s: Sfx, volume: Float = 1f, pitch: Float = 1f, vary: Boolean = true) {
        if (!Store.settings.sfx) return
        val sp = pool ?: return
        if (!loaded[s.ordinal]) return
        val now = System.nanoTime()
        if (now - lastPlay[s.ordinal] < 30_000_000L) return // de-duplicate bursts
        lastPlay[s.ordinal] = now
        val rate = (pitch * if (vary) 0.96f + Random.nextFloat() * 0.08f else 1f).coerceIn(0.5f, 2f)
        val v = (s.volume * volume).coerceIn(0f, 1f)
        sp.play(ids[s.ordinal], v, v, 1, 0, rate)
    }

    // ---------------- music ----------------
    private fun targetVolume() = if (Store.settings.music) Store.settings.musicVolume * 0.55f * duck * fade else 0f

    private fun applyVolume() {
        val v = targetVolume()
        runCatching { player?.setVolume(v, v) }
    }

    fun playMusic(t: Track) {
        if (track == t && player != null) { applyVolume(); return }
        val old = player
        track = t
        // fade out old, start new (gapless loop via a chained second player)
        fadeOut(old)
        val mp = create(t) ?: return
        player = mp
        fade = 0f
        applyVolume()
        if (!paused && Store.settings.music) mp.start()
        chainNext(t)
        fadeIn()
    }

    private fun create(t: Track): MediaPlayer? = runCatching {
        MediaPlayer.create(app, t.res)?.apply {
            setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
        }
    }.getOrNull()

    private fun chainNext(t: Track) {
        val cur = player ?: return
        val n = create(t) ?: return
        next?.release()
        next = n
        runCatching { cur.setNextMediaPlayer(n) }
        cur.setOnCompletionListener { done ->
            if (track != t) return@setOnCompletionListener
            player = next
            next = null
            applyVolume()
            done.release()
            chainNext(t)
        }
    }

    private fun fadeIn() {
        val steps = 12
        for (i in 1..steps) main.postDelayed({ fade = i / steps.toFloat(); applyVolume() }, i * 50L)
    }

    private fun fadeOut(mp: MediaPlayer?) {
        mp ?: return
        next?.let { runCatching { it.release() } }
        next = null
        val start = targetVolume()
        val steps = 8
        for (i in 1..steps) main.postDelayed({
            val v = start * (1f - i / steps.toFloat())
            runCatching { mp.setVolume(v, v) }
            if (i == steps) runCatching { mp.stop(); mp.release() }
        }, i * 40L)
    }

    fun setDuck(d: Boolean) { duck = if (d) 0.35f else 1f; applyVolume() }

    fun refreshMusic() {
        val p = player ?: return
        applyVolume()
        if (Store.settings.music && !paused && !p.isPlaying) runCatching { p.start() }
        if (!Store.settings.music && p.isPlaying) runCatching { p.pause() }
    }

    fun onPause() { paused = true; runCatching { player?.pause() } }
    fun onResume() {
        paused = false
        if (Store.settings.music) runCatching { player?.start() }
        applyVolume()
    }
}

/** Haptic feedback respecting the user's setting. */
object Haptics {
    private var vib: Vibrator? = null

    fun init(ctx: Context) {
        vib = if (Build.VERSION.SDK_INT >= 31) (ctx.getSystemService(VibratorManager::class.java))?.defaultVibrator
        else @Suppress("DEPRECATION") ctx.getSystemService(Vibrator::class.java)
    }

    private fun fire(predef: Int, ms: Long, amp: Int) {
        val v = vib ?: return
        val level = Store.settings.haptics
        if (level == 0 || !v.hasVibrator()) return
        runCatching {
            if (level == 1 && Build.VERSION.SDK_INT >= 29) v.vibrate(VibrationEffect.createPredefined(predef))
            else v.vibrate(VibrationEffect.createOneShot(ms, if (level == 2) (amp * 1.6f).toInt().coerceAtMost(255) else amp))
        }
    }

    fun tick() = fire(VibrationEffect.EFFECT_TICK, 10, 60)
    fun click() = fire(VibrationEffect.EFFECT_CLICK, 18, 110)
    fun heavy() = fire(VibrationEffect.EFFECT_HEAVY_CLICK, 30, 170)
    fun bump() = fire(VibrationEffect.EFFECT_DOUBLE_CLICK, 25, 90)
}
