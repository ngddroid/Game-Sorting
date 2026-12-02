package com.ngstudio.lumosort.data

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import com.ngstudio.core.LEVELS_PER_WORLD
import com.ngstudio.core.World
import java.time.LocalDate

/** Player settings, observable from Compose. */
class Settings(private val p: SharedPreferences) {
    var music by mutableStateOf(p.getBoolean("music", true)); private set
    var musicVolume by mutableStateOf(p.getFloat("musicVol", 0.6f)); private set
    var sfx by mutableStateOf(p.getBoolean("sfx", true)); private set
    var haptics by mutableIntStateOf(p.getInt("haptics", 1)); private set   // 0 off, 1 light, 2 strong
    var colorBlind by mutableStateOf(p.getBoolean("colorBlind", false)); private set
    var reducedMotion by mutableStateOf(p.getBoolean("reducedMotion", false)); private set
    var showCrossings by mutableStateOf(p.getBoolean("showCrossings", false)); private set
    var leftHanded by mutableStateOf(p.getBoolean("leftHanded", false)); private set
    var onboarded by mutableStateOf(p.getBoolean("onboarded", false)); private set
    var reminder by mutableStateOf(p.getBoolean("reminder", false)); private set   // opt-in daily notification
    var shareData by mutableStateOf(p.getBoolean("shareData", true)); private set   // Firebase analytics + crash reports
    var reminderAsked by mutableStateOf(p.getBoolean("reminderAsked", false)); private set
    var pushNews by mutableStateOf(p.getBoolean("pushNews", true)); private set   // FCM topic "all"

    @JvmName("applyMusic") fun setMusic(v: Boolean) { music = v; p.edit { putBoolean("music", v) } }
    @JvmName("applyMusicVolume") fun setMusicVolume(v: Float) { musicVolume = v; p.edit { putFloat("musicVol", v) } }
    @JvmName("applySfx") fun setSfx(v: Boolean) { sfx = v; p.edit { putBoolean("sfx", v) } }
    @JvmName("applyHaptics") fun setHaptics(v: Int) { haptics = v; p.edit { putInt("haptics", v) } }
    @JvmName("applyColorBlind") fun setColorBlind(v: Boolean) { colorBlind = v; p.edit { putBoolean("colorBlind", v) } }
    @JvmName("applyReducedMotion") fun setReducedMotion(v: Boolean) { reducedMotion = v; p.edit { putBoolean("reducedMotion", v) } }
    @JvmName("applyShowCrossings") fun setShowCrossings(v: Boolean) { showCrossings = v; p.edit { putBoolean("showCrossings", v) } }
    @JvmName("applyLeftHanded") fun setLeftHanded(v: Boolean) { leftHanded = v; p.edit { putBoolean("leftHanded", v) } }
    @JvmName("applyReminder") fun setReminder(v: Boolean) { reminder = v; p.edit { putBoolean("reminder", v) } }
    @JvmName("applyShareData") fun setShareData(v: Boolean) { shareData = v; p.edit { putBoolean("shareData", v) } }
    @JvmName("applyPushNews") fun setPushNews(v: Boolean) { pushNews = v; p.edit { putBoolean("pushNews", v) } }
    fun markReminderAsked() { reminderAsked = true; p.edit { putBoolean("reminderAsked", true) } }
    fun setOnboarded() { onboarded = true; p.edit { putBoolean("onboarded", true) } }
}

/** Bit set persisted as Base64. */
private class Bits(val size: Int) {
    val bytes = ByteArray((size + 8) / 8)
    operator fun get(i: Int) = (bytes[i shr 3].toInt() shr (i and 7)) and 1 == 1
    operator fun set(i: Int, v: Boolean) {
        val b = bytes[i shr 3].toInt()
        bytes[i shr 3] = (if (v) b or (1 shl (i and 7)) else b and (1 shl (i and 7)).inv()).toByte()
    }
    fun encode(): String = Base64.encodeToString(bytes, Base64.NO_WRAP)
    fun decode(s: String?) {
        if (s.isNullOrEmpty()) return
        val d = Base64.decode(s, Base64.NO_WRAP)
        System.arraycopy(d, 0, bytes, 0, minOf(d.size, bytes.size))
    }
    fun count(): Int = bytes.sumOf { Integer.bitCount(it.toInt() and 0xFF) }
}

/** Per-world level progress: unlocks, completions, stars, saved game. */
class WorldProgress(private val p: SharedPreferences, val world: World) {
    private val k = world.id
    private val unlocked = Bits(LEVELS_PER_WORLD + 2).apply { decode(p.getString("$k.unlocked", null)) }
    private val completed = Bits(LEVELS_PER_WORLD + 2).apply { decode(p.getString("$k.completed", null)) }
    private val stars = ByteArray(LEVELS_PER_WORLD + 2).also { arr ->
        p.getString("$k.stars", null)?.let { s ->
            val d = Base64.decode(s, Base64.NO_WRAP); System.arraycopy(d, 0, arr, 0, minOf(d.size, arr.size))
        }
    }

    /** Bumped on every change so Compose can observe. */
    var version by mutableIntStateOf(0); private set
    var completedCount by mutableIntStateOf(completed.count()); private set
    var starCount by mutableIntStateOf(stars.sumOf { it.toInt() }); private set

    /** The next level to play: first not-completed level that is unlocked, at or after 1. */
    val current: Int get() {
        var l = p.getInt("$k.current", 1)
        if (l < 1) l = 1
        return l.coerceAtMost(LEVELS_PER_WORLD)
    }

    fun isUnlocked(level: Int) = level == 1 || unlocked[level] || completed[level - 1] || completed[level]
    fun isCompleted(level: Int) = completed[level]
    fun starsOf(level: Int) = stars[level].toInt()

    fun unlock(level: Int) {
        unlocked[level] = true
        save()
    }

    /** Records a win; returns true if this was the first completion. */
    fun complete(level: Int, starsEarned: Int): Boolean {
        val first = !completed[level]
        completed[level] = true
        if (starsEarned > stars[level]) stars[level] = starsEarned.toByte()
        if (level < LEVELS_PER_WORLD) unlocked[level + 1] = true
        // advance "current" to the next uncompleted level
        var next = current
        if (level >= next) next = level + 1
        while (next <= LEVELS_PER_WORLD && completed[next]) next++
        p.edit { putInt("$k.current", next.coerceAtMost(LEVELS_PER_WORLD)) }
        save()
        return first
    }

    private fun save() {
        p.edit {
            putString("$k.unlocked", unlocked.encode())
            putString("$k.completed", completed.encode())
            putString("$k.stars", Base64.encodeToString(stars, Base64.NO_WRAP))
        }
        completedCount = completed.count()
        starCount = stars.sumOf { it.toInt() }
        version++
    }

    // ---- saved in-progress game ----
    fun saveGame(level: Int, log: String, moves: Int, undos: Int) =
        p.edit { putInt("$k.save.level", level); putString("$k.save.log", log); putInt("$k.save.moves", moves); putInt("$k.save.undos", undos) }

    fun clearSave() = p.edit { remove("$k.save.level"); remove("$k.save.log"); remove("$k.save.moves"); remove("$k.save.undos") }
    fun savedLevel() = p.getInt("$k.save.level", 0)
    fun savedLog() = p.getString("$k.save.log", "") ?: ""
    fun savedMoves() = p.getInt("$k.save.moves", 0)
    fun savedUndos() = p.getInt("$k.save.undos", 5)

    fun reset() {
        p.edit {
            remove("$k.unlocked"); remove("$k.completed"); remove("$k.stars"); remove("$k.current")
        }
        clearSave()
    }
}

/** Coins, boosters and lifetime stats. */
class Economy(private val p: SharedPreferences) {
    var coins by mutableIntStateOf(p.getInt("coins", 150)); private set
    var hints by mutableIntStateOf(p.getInt("hints", 3)); private set
    var slots by mutableIntStateOf(p.getInt("slots", 2)); private set
    var undos by mutableIntStateOf(p.getInt("undos", 10)); private set

    fun addCoins(n: Int) { coins += n; p.edit { putInt("coins", coins) } }
    fun spend(n: Int): Boolean {
        if (coins < n) return false
        coins -= n; p.edit { putInt("coins", coins) }; return true
    }
    fun addHints(n: Int) { hints += n; p.edit { putInt("hints", hints) } }
    fun addSlots(n: Int) { slots += n; p.edit { putInt("slots", slots) } }
    fun addUndos(n: Int) { undos += n; p.edit { putInt("undos", undos) } }

    fun reset() {
        coins = 150; hints = 3; slots = 2; undos = 10
        p.edit { putInt("coins", coins); putInt("hints", hints); putInt("slots", slots); putInt("undos", undos) }
    }

    companion object {
        const val PRICE_HINT = 60
        const val PRICE_SLOT = 90
        const val PRICE_UNDO_PACK = 40   // 5 undos
    }
}

class Stats(private val p: SharedPreferences) {
    var levels by mutableIntStateOf(p.getInt("st.levels", 0)); private set
    var perfect by mutableIntStateOf(p.getInt("st.perfect", 0)); private set
    var novas by mutableIntStateOf(p.getInt("st.novas", 0)); private set
    var moves by mutableIntStateOf(p.getInt("st.moves", 0)); private set
    var noUndo by mutableIntStateOf(p.getInt("st.noUndo", 0)); private set
    var hintsUsed by mutableIntStateOf(p.getInt("st.hints", 0)); private set
    var playSeconds by mutableIntStateOf(p.getInt("st.time", 0)); private set
    var dailies by mutableIntStateOf(p.getInt("st.dailies", 0)); private set

    fun recordWin(stars: Int, nova: Boolean, movesUsed: Int, usedUndo: Boolean) {
        levels++; moves += movesUsed
        if (stars == 3) perfect++
        if (nova) novas++
        if (!usedUndo) noUndo++
        p.edit {
            putInt("st.levels", levels); putInt("st.perfect", perfect); putInt("st.novas", novas)
            putInt("st.moves", moves); putInt("st.noUndo", noUndo)
        }
    }
    fun recordHint() { hintsUsed++; p.edit { putInt("st.hints", hintsUsed) } }
    fun addTime(sec: Int) { playSeconds += sec; p.edit { putInt("st.time", playSeconds) } }
    fun recordDaily() { dailies++; p.edit { putInt("st.dailies", dailies) } }
    fun reset() {
        levels = 0; perfect = 0; novas = 0; moves = 0; noUndo = 0; hintsUsed = 0; playSeconds = 0; dailies = 0
        p.edit { listOf("st.levels", "st.perfect", "st.novas", "st.moves", "st.noUndo", "st.hints", "st.time", "st.dailies").forEach { remove(it) } }
    }
}

/** Daily challenges, login gifts and streaks. */
class Daily(private val p: SharedPreferences) {
    var version by mutableIntStateOf(0); private set

    fun today(): LocalDate = LocalDate.now()
    private fun key(d: LocalDate) = d.toEpochDay()

    fun isDone(world: World, d: LocalDate = today()) = p.getBoolean("daily.${key(d)}.${world.id}", false)
    fun anyDone(d: LocalDate) = World.entries.any { isDone(it, d) }

    fun markDone(world: World) {
        val d = today()
        p.edit { putBoolean("daily.${key(d)}.${world.id}", true) }
        version++
    }

    /** Consecutive days (ending today or yesterday) with at least one daily challenge done. */
    fun streak(): Int {
        var d = today()
        if (!anyDone(d)) d = d.minusDays(1)
        var s = 0
        while (anyDone(d)) { s++; d = d.minusDays(1) }
        return s
    }

    /** Days of play (counting today if not yet played) until the next 7-day streak bonus: 1..7. */
    fun daysToStreakBonus(): Int = STREAK_LENGTH - streak() % STREAK_LENGTH

    /** 7-day login gift track. Returns index 0..6 of today's gift, and whether it is already claimed. */
    fun giftState(): Pair<Int, Boolean> {
        val last = p.getLong("gift.lastDay", -10)
        val idx = p.getInt("gift.index", 0)
        val t = key(today())
        return when {
            last == t -> Pair((idx + 6) % 7, true)
            last == t - 1 -> Pair(idx % 7, false)
            else -> Pair(0, false)
        }
    }

    fun claimGift(): Int {
        val (idx, claimed) = giftState()
        if (claimed) return -1
        p.edit { putLong("gift.lastDay", key(today())); putInt("gift.index", (idx + 1) % 7) }
        version++
        return idx
    }

    fun reset() {
        p.edit { p.all.keys.filter { it.startsWith("daily.") || it.startsWith("gift.") }.forEach { remove(it) } }
        version++
    }

    companion object {
        val GIFT_COINS = intArrayOf(40, 60, 80, 100, 120, 150, 250)
        const val STREAK_LENGTH = 7
        const val STREAK_BONUS = 100
    }
}

/** Style studio: owned and equipped cosmetic items. */
class Style(private val p: SharedPreferences) {
    var version by mutableIntStateOf(0); private set
    fun owns(id: String) = id.endsWith(".0") || p.getBoolean("own.$id", false)
    fun buy(id: String) { p.edit { putBoolean("own.$id", true) }; version++ }
    fun equipped(slot: String): Int = p.getInt("eq.$slot", 0)
    fun equip(slot: String, idx: Int) { p.edit { putInt("eq.$slot", idx) }; version++ }
    fun reset() { p.edit { p.all.keys.filter { it.startsWith("own.") || it.startsWith("eq.") }.forEach { remove(it) } }; version++ }
}

/** Achievement claims + seen mechanic intros. */
class Flags(private val p: SharedPreferences) {
    var version by mutableIntStateOf(0); private set
    fun claimed(id: String) = p.getBoolean("ach.$id", false)
    fun claim(id: String) { p.edit { putBoolean("ach.$id", true) }; version++ }
    fun seen(key: String) = p.getBoolean("seen.$key", false)
    fun markSeen(key: String) = p.edit { putBoolean("seen.$key", true) }
    fun lastWorld(): World = runCatching { World.fromId(p.getString("lastWorld", "water")!!) }.getOrDefault(World.WATER)
    fun setLastWorld(w: World) = p.edit { putString("lastWorld", w.id) }
    fun reset() { p.edit { p.all.keys.filter { it.startsWith("ach.") || it.startsWith("seen.") }.forEach { remove(it) } }; version++ }
}

object Store {
    lateinit var prefs: SharedPreferences
    lateinit var settings: Settings
    lateinit var economy: Economy
    lateinit var stats: Stats
    lateinit var daily: Daily
    lateinit var style: Style
    lateinit var flags: Flags
    lateinit var progress: Map<World, WorldProgress>

    fun init(ctx: Context) {
        prefs = ctx.getSharedPreferences("lumo", Context.MODE_PRIVATE)
        settings = Settings(prefs)
        economy = Economy(prefs)
        stats = Stats(prefs)
        daily = Daily(prefs)
        style = Style(prefs)
        flags = Flags(prefs)
        progress = World.entries.associateWith { WorldProgress(prefs, it) }
    }

    fun resetAll() {
        progress.values.forEach { it.reset() }
        economy.reset(); stats.reset(); daily.reset(); style.reset(); flags.reset()
        progress = World.entries.associateWith { WorldProgress(prefs, it) }
    }

    fun totalStars() = progress.values.sumOf { it.starCount }
    fun totalCompleted() = progress.values.sumOf { it.completedCount }
}
