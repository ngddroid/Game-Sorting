package com.ngstudio.lumosort.worlds

import com.ngstudio.core.IntList
import com.ngstudio.core.goods.GoodsGame
import com.ngstudio.core.goods.GoodsLevel
import com.ngstudio.core.goods.GoodsPos
import com.ngstudio.core.goods.GoodsSolver
import com.ngstudio.core.loop.LoopGame
import com.ngstudio.core.loop.LoopLevel
import com.ngstudio.core.loop.LoopPos
import com.ngstudio.core.loop.LoopSolver
import com.ngstudio.core.reef.ReefGame
import com.ngstudio.core.reef.ReefLevel
import com.ngstudio.core.reef.ReefSolver
import com.ngstudio.core.sort.Locks

/** Uniform access to Candy Loop, Lantern Market and Bubble Reef for the game controller. */
interface NewPuzzle {
    val scene: PuzzleBase
    val par: Int
    val mechanics: List<Mechanic>
    val moveLog: List<Int>
    val undoAvailable: Boolean
    fun isWon(): Boolean
    fun undo(): Boolean
    fun restore(log: List<Int>, moves: Int)
    fun hasLegalMove(): Boolean
    /** Built on the main thread, run on the solver thread: returns (first move or null, proven unsolvable). */
    fun solver(budget: Int): () -> Pair<Int?, Boolean>
    /** A sensible legal move without search, used if the solver runs out of budget (never null while a move exists). */
    fun fallbackMove(): Int?
    /** One check per history entry (oldest first): can that position still be won? */
    fun historyChecks(budget: Int): List<() -> Boolean>
    fun rewind(steps: Int)
    /** Opens the "+1" helper. Returns false if it was already used this level. */
    fun useBooster(): Boolean
}

/**
 * Remembers the last solution found, with the exact position before each of its moves. While the player
 * (or a hint / QA autoplay) stays on that path the next move is known instantly, so hints and the per-move
 * dead-end check only search again after the player deviates.
 */
class PlanCache<P>(private val copy: (P) -> P, private val same: (P, P) -> Boolean, private val apply: (P, Int) -> Unit) {
    private class Plan<P>(val moves: IntArray, val states: List<P>)
    @Volatile private var plan: Plan<P>? = null

    fun next(p: P): Int? {
        val pl = plan ?: return null
        for (i in pl.states.indices) if (same(pl.states[i], p)) return pl.moves[i]
        return null
    }

    fun store(start: P, moves: IntArray) {
        if (moves.isEmpty()) return
        val states = ArrayList<P>(moves.size)
        val c = copy(start)
        for (m in moves) { states.add(copy(c)); apply(c, m) }
        plan = Plan(moves, states)
    }
}

class LoopPuzzle(raw: LoopLevel, listener: SceneListener, variant: Int, chapter: Int) : NewPuzzle {
    val game = LoopGame(LoopLevel(raw.capacity, raw.belt, raw.jars + listOf(IntArray(0)), raw.locks + intArrayOf(Locks.make(Locks.BOOSTER, 0)), raw.par, raw.score))
    override val scene = LoopScene(game, listener, variant, chapter)
    override val par = raw.par
    override val mechanics = buildList {
        if (raw.hasHidden) add(Mechanic.MYSTERY); if (raw.hasLock) add(Mechanic.SEALED); if (raw.capacity > 4) add(Mechanic.TALL)
    }
    override val moveLog get() = game.moveLog
    override val undoAvailable get() = game.undoAvailable
    override fun isWon() = game.isWon()
    override fun undo() = game.undo()
    override fun restore(log: List<Int>, moves: Int) = game.restore(log, moves)
    override fun hasLegalMove() = (0 until game.n).any { game.pos.canRelease(it) }
    override fun solver(budget: Int): () -> Pair<Int?, Boolean> {
        val snap = game.pos.copy()
        return {
            plan.next(snap)?.let { it to false } ?: run {
                val r = LoopSolver.hint(snap, budget)
                r.moves?.let { plan.store(snap, it) }
                r.moves?.firstOrNull() to (!r.solved && r.exhausted)
            }
        }
    }
    private val plan = PlanCache<LoopPos>({ it.copy() }, { a, b ->
        a.qn == b.qn && a.completed == b.completed && a.extra == b.extra && a.beltCap == b.beltCap &&
            a.cells.contentEquals(b.cells) && a.h.contentEquals(b.h) && (0 until a.qn).all { a.queue[it] == b.queue[it] }
    }, { p, m -> p.release(m) })
    override fun fallbackMove(): Int? = (0 until game.n).firstOrNull { game.pos.canRelease(it) }
    override fun historyChecks(budget: Int) = game.historyPositions().map { p -> val c = p.copy(); { LoopSolver.hint(c, budget).solved } }
    override fun rewind(steps: Int) = game.rewind(steps)
    override fun useBooster(): Boolean {
        if (game.pos.extra == 1) return false
        game.pos.extra = 1
        game.pos.settle()
        scene.layout2()
        return true
    }
}

class GoodsPuzzle(raw: GoodsLevel, listener: SceneListener, variant: Int, chapter: Int) : NewPuzzle {
    val game = GoodsGame(GoodsLevel(raw.shelves + listOf(listOf(IntArray(3) { -1 })), raw.locks + intArrayOf(GoodsLevel.SPARE), raw.hiddenBack, raw.par, raw.score))
    override val scene = GoodsScene(game, listener, variant, chapter)
    override val par = raw.par
    override val mechanics = buildList { if (raw.hiddenBack) add(Mechanic.STOCK); if (raw.hasLock) add(Mechanic.CUBBY) }
    override val moveLog get() = game.moveLog
    override val undoAvailable get() = game.undoAvailable
    override fun isWon() = game.isWon()
    override fun undo() = game.undo()
    override fun restore(log: List<Int>, moves: Int) = game.restore(log, moves)
    override fun hasLegalMove(): Boolean { val b = IntList(); game.pos.moves(b); return b.size > 0 }
    override fun solver(budget: Int): () -> Pair<Int?, Boolean> {
        val snap = game.pos.copy()
        return {
            plan.next(snap)?.let { it to false } ?: run {
                val r = GoodsSolver.hint(snap, budget)
                r.moves?.let { plan.store(snap, it) }
                r.moves?.firstOrNull() to (!r.solved && r.exhausted)
            }
        }
    }
    private val plan = PlanCache<GoodsPos>({ it.copy() }, { a, b ->
        a.matches == b.matches && a.extra == b.extra && a.front.contentEquals(b.front) && a.layer.contentEquals(b.layer)
    }, { p, m -> p.move(GoodsPos.from(m), GoodsPos.slot(m), GoodsPos.to(m)) })
    override fun fallbackMove(): Int? = GoodsSolver.greedyMove(game.pos)
    override fun historyChecks(budget: Int) = game.historyPositions().map { p -> val c = p.copy(); { GoodsSolver.hint(c, budget).solved } }
    override fun rewind(steps: Int) = game.rewind(steps)
    override fun useBooster(): Boolean {
        if (game.pos.extra == 1) return false
        game.pos.extra = 1
        scene.layout2()
        return true
    }
}

class ReefPuzzle(raw: ReefLevel, listener: SceneListener, variant: Int, chapter: Int) : NewPuzzle {
    val game = ReefGame(raw)
    override val scene = ReefScene(game, listener, variant, chapter)
    override val par = raw.par
    override val mechanics = buildList { if (raw.maxDepth > 1) add(Mechanic.DEEP); if (raw.tray < 6) add(Mechanic.TRAY) }
    override val moveLog get() = game.moveLog
    override val undoAvailable get() = game.undoAvailable
    override fun isWon() = game.isWon()
    override fun undo() = game.undo()
    override fun restore(log: List<Int>, moves: Int) = game.restore(log, moves)
    override fun hasLegalMove() = !game.isStuck()
    override fun solver(budget: Int): () -> Pair<Int?, Boolean> {
        val snap = game.pos.copy()
        return {
            // reef nodes are cheap: search 4x deeper than the other worlds
            val r = ReefSolver.solve(snap, budget * 4)
            r.moves?.firstOrNull() to (!r.solved && r.exhausted)
        }
    }
    override fun fallbackMove(): Int? { val b = IntList(); game.pos.moves(b); return if (b.size > 0) b[0] else null }
    override fun historyChecks(budget: Int) = game.historyPositions().map { p -> val c = p.copy(); { ReefSolver.solve(c, budget * 4).solved } }
    override fun rewind(steps: Int) = game.rewind(steps)
    override fun useBooster(): Boolean {
        if (game.pos.extraTray == 1) return false
        game.pos.extraTray = 1
        scene.syncState()
        return true
    }
}
