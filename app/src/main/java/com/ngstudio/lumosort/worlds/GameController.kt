package com.ngstudio.lumosort.worlds

import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.ngstudio.core.World
import com.ngstudio.core.rope.RopeSolveResult
import com.ngstudio.core.rope.RopeSolver
import com.ngstudio.core.sort.Locks
import com.ngstudio.core.sort.SortGame
import com.ngstudio.core.sort.SortLevel
import com.ngstudio.core.sort.SortPos
import com.ngstudio.core.sort.SortSolver
import com.ngstudio.lumosort.audio.Audio
import com.ngstudio.lumosort.audio.Haptics
import com.ngstudio.lumosort.audio.Sfx
import com.ngstudio.lumosort.data.Economy
import com.ngstudio.lumosort.data.Levels
import com.ngstudio.lumosort.data.Store
import com.ngstudio.lumosort.data.StyleCatalog
import com.ngstudio.lumosort.engine.Scene
import java.util.concurrent.Executors
import kotlin.math.ceil
import kotlin.math.max

/** A mechanic that gets a one-time intro card. */
enum class Mechanic(val key: String) {
    MYSTERY("mystery"), ICE("ice"), PADLOCK("padlock"), SLEEPY("sleepy"), VINES("vines"), TALL("tall"),
    FIXED("fixed"), THREE("three"), SHORT("short"), ROCKS("rocks"),
    SEALED("sealed"), STOCK("stock"), CUBBY("cubby"), DEEP("deep"), TRAY("tray")
}

/** Runs one level: game state, scene, boosters, hints, dead-end detection, rewards. */
class GameController(val world: World, val level: Int, val daily: Boolean) : SceneListener {
    private val main = Handler(Looper.getMainLooper())
    val sortGame: SortGame?
    val ropeGame: RopeGame?
    val puzzle: NewPuzzle?
    val scene: Scene
    val par: Int
    val chapter = (level - 1) / 50
    val nova = !daily && level % 10 == 0
    val progress = Store.progress.getValue(world)

    var moves by mutableIntStateOf(0); private set
    var freeUndos by mutableIntStateOf(5); private set
    var won by mutableStateOf(false); private set
    var showWin by mutableStateOf(false); private set
    var stars by mutableIntStateOf(0); private set
    var coinsEarned by mutableIntStateOf(0); private set
    /** Day count of the streak milestone reached with this win (7, 14, …), or 0. */
    var streakBonusDays by mutableIntStateOf(0); private set
    var firstClear by mutableStateOf(false); private set
    var hintBusy by mutableStateOf(false); private set
    var deadEnd by mutableStateOf(false); private set
    var snipMode by mutableStateOf(false); private set
    var slotUsed by mutableStateOf(false); private set
    var mechanics: List<Mechanic> = emptyList(); private set
    private var usedHint = false
    private var usedUndo = false
    @Volatile private var checkToken = 0

    init {
        val variantFor = { slot: String -> Store.style.equipped(slot) }
        if (world == World.LOOP || world == World.GOODS || world == World.REEF) {
            val pz: NewPuzzle = when (world) {
                World.LOOP -> LoopPuzzle(Levels.loop(world, level, daily), this, variantFor(StyleCatalog.LOOP_SCENE), chapter)
                World.GOODS -> GoodsPuzzle(Levels.goods(world, level, daily), this, variantFor(StyleCatalog.GOODS_SCENE), chapter)
                else -> ReefPuzzle(Levels.reef(world, level, daily), this, variantFor(StyleCatalog.REEF_SCENE), chapter)
            }
            puzzle = pz; sortGame = null; ropeGame = null
            par = pz.par
            scene = pz.scene
            mechanics = pz.mechanics
        } else if (world == World.ROPE) {
            val lvl = Levels.rope(world, level, daily)
            ropeGame = RopeGame(lvl)
            puzzle = null
            sortGame = null
            par = lvl.par
            scene = RopeScene(ropeGame, this, variantFor(StyleCatalog.ROPE_SCENE), chapter, variantFor(StyleCatalog.ROPE_STYLE))
            mechanics = buildList {
                if (lvl.hasFixed) add(Mechanic.FIXED); if (lvl.hasThreePeg) add(Mechanic.THREE)
                if (lvl.hasShort) add(Mechanic.SHORT); if (lvl.hasRocks) add(Mechanic.ROCKS)
            }
        } else {
            val raw = Levels.sort(world, level, daily)
            // add the hidden "+1" spare container used by the booster
            val tubes = raw.tubes + listOf(IntArray(0))
            val locks = raw.locks + intArrayOf(Locks.make(Locks.BOOSTER, 0))
            val lvl = SortLevel(raw.kind, raw.capacity, tubes, locks, raw.par, raw.score)
            sortGame = SortGame(lvl)
            ropeGame = null
            puzzle = null
            par = raw.par
            scene = when (world) {
                World.WATER -> WaterScene(sortGame, this, variantFor(StyleCatalog.WATER_SCENE), chapter, variantFor(StyleCatalog.WATER_FLASK))
                World.BIRD -> BirdScene(sortGame, this, variantFor(StyleCatalog.BIRD_SCENE), chapter)
                else -> NutScene(sortGame, this, variantFor(StyleCatalog.NUT_SCENE), chapter, variantFor(StyleCatalog.NUT_FINISH))
            }
            mechanics = buildList {
                if (raw.hasHidden) add(Mechanic.MYSTERY)
                if (raw.hasColorLock) add(if (world == World.WATER) Mechanic.ICE else Mechanic.PADLOCK)
                if (raw.hasSleep) add(Mechanic.SLEEPY)
                if (raw.hasFlockLock) add(Mechanic.VINES)
                if (raw.capacity > 4) add(Mechanic.TALL)
            }
        }
        applySettings()
        if (!daily && progress.savedLevel() == level) restoreSave()
        com.ngstudio.lumosort.data.Telemetry.levelStart(world, level, daily)
    }

    fun applySettings() {
        val s = Store.settings
        (scene as? SortScene)?.colorBlind = s.colorBlind
        puzzle?.scene?.colorBlind = s.colorBlind
        // crossing markers always help in the first 10 levels; afterwards they follow the setting
        (scene as? RopeScene)?.let { it.colorBlind = s.colorBlind; it.showCrossings = s.showCrossings || (level <= 10 && !daily) }
        scene.reducedMotion = s.reducedMotion
    }

    private fun restoreSave() {
        val log = progress.savedLog().split(',').mapNotNull { it.toIntOrNull() }
        if (log.isEmpty()) return
        puzzle?.let { it.restore(log, progress.savedMoves()); it.scene.syncState() }
        sortGame?.restore(log, progress.savedMoves())
        ropeGame?.restore(log, progress.savedMoves())
        moves = progress.savedMoves()
        freeUndos = progress.savedUndos()
        (scene as? SortScene)?.syncState()
        (scene as? RopeScene)?.syncState()
    }

    private fun save() {
        if (daily || won) return
        val log = puzzle?.moveLog ?: sortGame?.moveLog ?: ropeGame!!.moveLog
        progress.saveGame(level, log.joinToString(","), moves, freeUndos)
    }

    val threshold3 get() = par + max(1, ceil(par * 0.12).toInt())
    val threshold2 get() = par + max(3, ceil(par * 0.4).toInt())

    fun starsForMoves(m: Int): Int {
        var s = when { m <= threshold3 -> 3; m <= threshold2 -> 2; else -> 1 }
        if (usedHint && level > 10) s = minOf(s, 2)
        return s
    }

    // ---------------- SceneListener ----------------
    override fun onMoved() {
        moves++
        snipMode = (scene as? RopeScene)?.snipMode ?: false
        deadEnd = false
        checkToken++
        (scene as? SortScene)?.clearHint()
        puzzle?.scene?.clearHint()
        save()
    }

    override fun onInvalid() {}

    // ---------------- QA autoplay (debug builds only) ----------------
    var autoplay = false
    private var autoBusy = false

    fun autoStep() {
        if (!autoplay || won || autoBusy) return
        autoBusy = true
        if (puzzle != null) {
            val job = puzzle.solver(60_000)
            worker.execute {
                val (m, _) = job()
                main.post { autoBusy = false; if (m == null) qa("NOMOVE") else if (!won) puzzle.scene.perform(m) }
            }
        } else if (sortGame != null) {
            val snap = sortGame.pos.copy()
            worker.execute {
                var r = SortSolver.best(snap, 60_000, 3)
                if (!r.solved) r = SortSolver.dfs(snap, 200_000)
                val m = r.moves?.firstOrNull()
                main.post {
                    autoBusy = false
                    if (m == null) qa("NOMOVE") else if (!won) (scene as SortScene).let { it.tap(SortPos.from(m)); it.tap(SortPos.to(m)) }
                }
            }
        } else {
            val board = ropeGame!!.board.copy()
            worker.execute {
                val r = RopeSolver.best(board, 4_000)
                val m = r.moves?.firstOrNull() ?: RopeSolver.greedyMove(board)
                main.post { autoBusy = false; if (m == null) qa("NOMOVE") else if (!won) (scene as RopeScene).autoMove(RopeSolveResult.peg(m), RopeSolveResult.hole(m)) }
            }
        }
    }

    private fun qa(event: String) = android.util.Log.i("LumoQA", "$event ${world.id} $level moves=$moves par=$par")

    override fun onSettled() {
        if (autoplay && !won) main.postDelayed({ autoStep() }, 260)
        if (won) return
        val isWon = puzzle?.isWon() ?: sortGame?.isWon() ?: ropeGame!!.isWon()
        if (isWon) { win(); return }
        if (sortGame != null) scheduleDeadEndCheck()
        if (puzzle != null) schedulePuzzleDeadEnd(puzzle)
    }

    override fun onWinShown() { showWin = true }

    private fun win() {
        won = true
        stars = starsForMoves(moves)
        val sortScene = scene as? SortScene
        sortScene?.playWin()
        (scene as? RopeScene)?.playWin()
        puzzle?.scene?.playWin()
        Audio.play(if (nova) Sfx.NOVA else Sfx.WIN)
        Audio.setDuck(true)
        Haptics.heavy()
        var coins = 10 + 5 * (stars - 1) + if (nova) 50 else 0
        if (daily) {
            if (!Store.daily.isDone(world)) {
                val firstToday = !Store.daily.anyDone(Store.daily.today())
                coins += 30; Store.daily.markDone(world); Store.stats.recordDaily()
                // every 7th day in a row earns a streak bonus (once, on that day's first daily)
                val streak = Store.daily.streak()
                if (firstToday && streak > 0 && streak % com.ngstudio.lumosort.data.Daily.STREAK_LENGTH == 0) {
                    coins += com.ngstudio.lumosort.data.Daily.STREAK_BONUS; streakBonusDays = streak
                }
            }
        } else {
            firstClear = progress.complete(level, stars)
            if (!firstClear) coins = 3 * stars
            progress.clearSave()
        }
        coinsEarned = coins
        Store.economy.addCoins(coins)
        com.ngstudio.lumosort.data.Telemetry.levelEnd(world, level, daily, stars, moves, par, usedUndo, usedHint, firstClear)
        com.ngstudio.lumosort.data.Telemetry.earnCoins(coins, if (daily) "daily" else "level")
        Store.stats.recordWin(stars, nova, moves, usedUndo)
        qa("WIN stars=$stars")
    }

    // ---------------- dead ends ----------------
    private fun scheduleDeadEndCheck() {
        val g = sortGame ?: return
        val token = ++checkToken
        val snapshot = g.pos.copy()
        // immediate: no legal move at all
        if (snapshot.legalMoveCount() == 0) { markDeadEnd(); Audio.play(Sfx.ERROR, 0.6f); return }
        worker.execute {
            val r = SortSolver.dfs(snapshot, 12_000)
            val dead = !r.solved && r.exhausted
            main.post { if (token == checkToken && dead && !won) { markDeadEnd(); Audio.play(Sfx.ERROR, 0.6f) } }
        }
    }

    private fun schedulePuzzleDeadEnd(pz: NewPuzzle) {
        val token = ++checkToken
        if (!pz.hasLegalMove()) { markDeadEnd(); Audio.play(Sfx.ERROR, 0.6f); return }
        val job = pz.solver(15_000)
        worker.execute {
            if (token != checkToken) return@execute  // the player has moved on; skip the stale check
            val (_, dead) = job()
            main.post { if (token == checkToken && dead && !won) { markDeadEnd(); qa("DEADEND"); Audio.play(Sfx.ERROR, 0.6f) } }
        }
    }

    /** Rewinds to the most recent position that can still be won. */
    private var deadEndLogged = false
    private fun markDeadEnd() {
        deadEnd = true
        if (!deadEndLogged) { deadEndLogged = true; com.ngstudio.lumosort.data.Telemetry.deadEnd(world, level, moves) }
    }

    fun rewindToSafety() {
        puzzle?.let { pz ->
            val checks = pz.historyChecks(15_000)
            hintBusy = true
            worker.execute {
                var steps = checks.size
                for (k in checks.indices.reversed()) if (checks[k]()) { steps = checks.size - k; break }
                main.post {
                    hintBusy = false
                    pz.rewind(steps)
                    pz.scene.syncState()
                    deadEnd = false
                    Audio.play(Sfx.UNDO)
                    save()
                }
            }
            return
        }
        val g = sortGame ?: return
        val history = g.historyPositions()
        hintBusy = true
        worker.execute {
            var steps = -1
            for (k in history.indices.reversed()) {
                val r = SortSolver.dfs(history[k].copy(), 15_000)
                if (r.solved) { steps = history.size - k; break }
            }
            main.post {
                hintBusy = false
                (scene as? SortScene)?.finishAll()
                if (steps < 0) steps = history.size
                g.rewind(steps)
                (scene as? SortScene)?.syncState()
                deadEnd = false
                Audio.play(Sfx.UNDO)
                save()
            }
        }
    }

    // ---------------- boosters ----------------
    /** Returns false when the player needs to buy more undos. */
    fun undo(): Boolean {
        if (won) return true
        val can = puzzle?.undoAvailable ?: sortGame?.undoAvailable ?: ropeGame!!.undoAvailable
        if (!can) { Audio.play(Sfx.ERROR, 0.5f); return true }
        if (freeUndos > 0) freeUndos-- else if (Store.economy.undos > 0) Store.economy.addUndos(-1) else return false
        usedUndo = true
        com.ngstudio.lumosort.data.Telemetry.booster(world, level, "undo")
        (scene as? SortScene)?.let { it.finishAll(); sortGame!!.undo(); it.syncState() }
        (scene as? RopeScene)?.let { ropeGame!!.undo(); it.syncState() }
        puzzle?.let { it.undo(); it.scene.syncState() }
        deadEnd = false
        checkToken++
        Audio.play(Sfx.UNDO)
        Haptics.tick()
        save()
        return true
    }

    val hintFree get() = level <= 10 && !daily

    /** A legal move onto a matching colour if possible, else any legal move. */
    private fun sortFallback(p: SortPos): Int? {
        var any: Int? = null
        for (f in 0 until p.n) for (t in 0 until p.n) {
            if (p.amount(f, t) == 0) continue
            if (p.h[t] > 0) return f * 32 + t
            if (any == null) any = f * 32 + t
        }
        return any
    }

    /** Returns false when the player needs more hints. */
    fun hint(): Boolean {
        if (won || hintBusy) return true
        if (!hintFree && Store.economy.hints <= 0) return false
        hintBusy = true
        com.ngstudio.lumosort.data.Telemetry.booster(world, level, if (hintFree) "hint_free" else "hint")
        if (puzzle != null) {
            val job = puzzle.solver(30_000)
            worker.execute {
                val (move, dead) = job()
                main.post {
                    hintBusy = false
                    if (move != null) {
                        if (!hintFree) Store.economy.addHints(-1)
                        usedHint = true; Store.stats.recordHint()
                        puzzle.scene.showHint(move)
                        Audio.play(Sfx.HINT)
                    } else if (dead) { markDeadEnd(); Audio.play(Sfx.ERROR, 0.6f) }
                    else {
                        // search ran out of budget: still help with the most sensible move (never a false "dead end")
                        val fb = puzzle.fallbackMove()
                        if (fb != null) {
                            if (!hintFree) Store.economy.addHints(-1)
                            usedHint = true; Store.stats.recordHint()
                            puzzle.scene.showHint(fb)
                            Audio.play(Sfx.HINT)
                        } else { markDeadEnd(); Audio.play(Sfx.ERROR, 0.6f) }
                    }
                }
            }
        } else if (sortGame != null) {
            val snap = sortGame.pos.copy()
            worker.execute {
                var r = SortSolver.best(snap, 25_000, 3)
                if (!r.solved) r = SortSolver.dfs(snap, 200_000)
                // out of budget (not a proven dead end): fall back to the most natural legal pour
                val move = r.moves?.firstOrNull() ?: if (r.exhausted) null else sortFallback(snap)
                main.post {
                    hintBusy = false
                    if (move != null) {
                        if (!hintFree) Store.economy.addHints(-1)
                        usedHint = true; Store.stats.recordHint()
                        (scene as SortScene).showHint(SortPos.from(move), SortPos.to(move))
                        Audio.play(Sfx.HINT)
                    } else { markDeadEnd(); Audio.play(Sfx.ERROR, 0.6f) }
                }
            }
        } else {
            val board = ropeGame!!.board.copy()
            worker.execute {
                val r = RopeSolver.best(board, 1_500)
                val move = r.moves?.firstOrNull() ?: RopeSolver.greedyMove(board)
                main.post {
                    hintBusy = false
                    if (move != null) {
                        if (!hintFree) Store.economy.addHints(-1)
                        usedHint = true; Store.stats.recordHint()
                        (scene as RopeScene).showHint(RopeSolveResult.peg(move), RopeSolveResult.hole(move))
                        Audio.play(Sfx.HINT)
                    }
                }
            }
        }
        return true
    }

    /** "+1" booster: extra container (sort) or rope snip mode. Returns false when the player needs more. */
    fun useSlot(): Boolean {
        if (won) return true
        if (puzzle != null) {
            if (Store.economy.slots <= 0) return false
            if (!puzzle.useBooster()) { Audio.play(Sfx.ERROR, 0.5f); return true }
            Store.economy.addSlots(-1); com.ngstudio.lumosort.data.Telemetry.booster(world, level, if (world == World.ROPE) "snip" else "slot")
            slotUsed = true; deadEnd = false
            Audio.play(Sfx.BOOSTER); Haptics.click()
            save()
            return true
        }
        if (sortGame != null) {
            if (sortGame.pos.extra == 1) { Audio.play(Sfx.ERROR, 0.5f); return true }
            if (Store.economy.slots <= 0) return false
            Store.economy.addSlots(-1); com.ngstudio.lumosort.data.Telemetry.booster(world, level, if (world == World.ROPE) "snip" else "slot")
            val sc = scene as SortScene
            sc.finishAll()
            sortGame.pos.extra = 1
            sc.syncState()
            slotUsed = true
            deadEnd = false
            Audio.play(Sfx.BOOSTER); Haptics.click()
            return true
        }
        val rs = scene as RopeScene
        if (rs.snipMode) { rs.snipMode = false; snipMode = false; return true }
        if (Store.economy.slots <= 0) return false
        Store.economy.addSlots(-1); com.ngstudio.lumosort.data.Telemetry.booster(world, level, if (world == World.ROPE) "snip" else "slot")
        rs.snipMode = true
        snipMode = true
        Audio.play(Sfx.BOOSTER)
        return true
    }

    fun onSnipDone() { snipMode = false }

    fun buyUndos(): Boolean { if (!Store.economy.spend(Economy.PRICE_UNDO_PACK)) return false; Store.economy.addUndos(5); Audio.play(Sfx.COIN); com.ngstudio.lumosort.data.Telemetry.spendCoins(Economy.PRICE_UNDO_PACK, "undo_pack"); return true }
    fun buyHint(): Boolean { if (!Store.economy.spend(Economy.PRICE_HINT)) return false; Store.economy.addHints(1); Audio.play(Sfx.COIN); com.ngstudio.lumosort.data.Telemetry.spendCoins(Economy.PRICE_HINT, "hint"); return true }
    fun buySlot(): Boolean { if (!Store.economy.spend(Economy.PRICE_SLOT)) return false; Store.economy.addSlots(1); Audio.play(Sfx.COIN); com.ngstudio.lumosort.data.Telemetry.spendCoins(Economy.PRICE_SLOT, if (world == World.ROPE) "snip" else "slot"); return true }

    /** Tutorial nudge for the first levels: show the next move when the player hesitates. */
    fun tutorialNudge() {
        if (level > 3 || daily || moves > 0 || won) return
        if (puzzle != null) {
            val job = puzzle.solver(3_000)
            worker.execute { val m = job().first; main.post { if (m != null && moves == 0 && !won) puzzle.scene.showHint(m) } }
        } else if (sortGame != null) {
            val r = SortSolver.best(sortGame.pos.copy(), 5_000, 2)
            r.moves?.firstOrNull()?.let { (scene as SortScene).showHint(SortPos.from(it), SortPos.to(it)) }
        } else {
            val r = RopeSolver.best(ropeGame!!.board.copy(), 500)
            r.moves?.firstOrNull()?.let { (scene as RopeScene).showHint(RopeSolveResult.peg(it), RopeSolveResult.hole(it)) }
        }
    }

    fun dispose() {
        checkToken++
        scene.dispose()
        Audio.setDuck(false)
    }

    companion object {
        /** Solver thread with a large stack. */
        val worker = Executors.newSingleThreadExecutor { r -> Thread(null, r, "lumo-solver", 32L shl 20).apply { isDaemon = true; priority = Thread.NORM_PRIORITY - 1 } }
    }
}
