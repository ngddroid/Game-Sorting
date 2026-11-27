package com.ngstudio.core.sort

/** Result of a successful move, used by the renderers to animate. */
class SortMove(
    val from: Int,
    val to: Int,
    val color: Int,
    val amount: Int,
    /** Piece ids that moved, bottom-most first (as they land on the target). */
    val ids: IntArray,
    /** Target container became complete. */
    val completed: Boolean,
    /** Birds: the flock flew away (ids of the whole flock, empty otherwise). */
    val flewIds: IntArray,
    /** Containers that were unlocked by this move. */
    val unlocked: IntArray,
    /** Piece ids that became visible (mystery revealed). */
    val revealed: IntArray,
    /** Sleeping birds that woke up. */
    val woke: IntArray,
)

/**
 * Player-facing game state: rules + piece identity (for smooth animation),
 * mystery reveal (never re-hidden by undo) and an undo history.
 */
class SortGame(val level: SortLevel) {
    val kind = level.kind
    val cap = level.capacity
    val n = level.tubeCount
    val pos: SortPos = level.toPos()

    /** Piece id per cell (same layout as pos.cells). */
    val ids = IntArray(n * cap) { -1 }
    val pieceCount: Int
    val colorOf: IntArray
    val hiddenOf: BooleanArray
    val sleepOf: IntArray
    val revealed: BooleanArray

    private class Snap(val pos: SortPos, val ids: IntArray)
    private val history = ArrayList<Snap>()

    var moves = 0
        private set
    val undoAvailable: Boolean get() = history.isNotEmpty()

    init {
        var id = 0
        val colors = ArrayList<Int>(); val hidden = ArrayList<Boolean>(); val sleeps = ArrayList<Int>()
        for (i in 0 until n) {
            val t = level.tubes[i]
            for (k in t.indices) {
                ids[i * cap + k] = id++
                colors.add(Piece.color(t[k])); hidden.add(Piece.hidden(t[k])); sleeps.add(Piece.sleep(t[k]))
            }
        }
        pieceCount = id
        colorOf = colors.toIntArray()
        hiddenOf = hidden.toBooleanArray()
        sleepOf = sleeps.toIntArray()
        revealed = BooleanArray(pieceCount)
        revealTops()
    }

    fun idAt(tube: Int, k: Int) = ids[tube * cap + k]
    fun height(tube: Int) = pos.h[tube]
    fun isHidden(id: Int) = hiddenOf[id] && !revealed[id]
    fun isAsleep(id: Int) = sleepOf[id] > pos.flocks
    fun isLocked(tube: Int) = pos.isLocked(tube)
    fun isComplete(tube: Int) = kind != SortKind.BIRD && pos.uniformFull(tube)
    fun isWon() = pos.isWon()

    private fun revealTops(): IntArray {
        val out = ArrayList<Int>()
        for (i in 0 until n) {
            if (pos.h[i] == 0 || pos.isLocked(i)) continue
            val id = ids[i * cap + pos.h[i] - 1]
            if (hiddenOf[id] && !revealed[id]) { revealed[id] = true; out.add(id) }
        }
        return out.toIntArray()
    }

    fun canMove(f: Int, t: Int): Boolean = pos.amount(f, t) > 0

    /** Top movable run that would be picked up from [tube] (count), 0 if none. */
    fun pickCount(tube: Int): Int {
        if (pos.isLocked(tube) || pos.h[tube] == 0) return 0
        if (kind != SortKind.BIRD && pos.uniformFull(tube)) return 0
        return pos.runLength(tube)
    }

    fun tryMove(f: Int, t: Int): SortMove? {
        val amt = pos.amount(f, t)
        if (amt == 0) return null
        history.add(Snap(pos.copy(), ids.copyOf()))
        val lockedBefore = BooleanArray(n) { pos.isLocked(it) }
        val asleepBefore = BooleanArray(pieceCount) { sleepOf[it] > pos.flocks }
        val color = pos.topColor(f)
        val moved = IntArray(amt)
        val fb = f * cap; val tb = t * cap
        for (k in 0 until amt) {
            val src = fb + pos.h[f] - 1 - k
            moved[k] = ids[src]
        }
        // pieces land in reverse order of pickup (top of source first -> lowest on target)
        val startH = pos.h[t]
        for (k in 0 until amt) {
            ids[tb + startH + k] = moved[k]
            ids[fb + pos.h[f] - 1 - k] = -1
        }
        val flags = pos.apply(f, t, amt)
        var flew = IntArray(0)
        if (flags and SortPos.FLAG_FLEW != 0) {
            flew = IntArray(cap) { ids[tb + it] }
            for (k in 0 until cap) ids[tb + k] = -1
        }
        moves++
        moveLog.add(f * 32 + t)
        for (id in moved) if (hiddenOf[id]) revealed[id] = true
        val unlocked = (0 until n).filter { lockedBefore[it] && !pos.isLocked(it) }.toIntArray()
        val woke = (0 until pieceCount).filter { asleepBefore[it] && sleepOf[it] <= pos.flocks }.toIntArray()
        val rev = revealTops()
        return SortMove(f, t, color, amt, moved, flags and SortPos.FLAG_COMPLETED != 0, flew, unlocked, rev, woke)
    }

    fun undo(): Boolean {
        if (history.isEmpty()) return false
        val s = history.removeAt(history.size - 1)
        pos.copyFrom(s.pos)
        System.arraycopy(s.ids, 0, ids, 0, ids.size)
        if (moveLog.isNotEmpty()) moveLog.removeAt(moveLog.size - 1)
        revealTops()
        return true
    }

    /** Positions in the undo history, oldest first (for dead-end rewind). */
    fun historyPositions(): List<SortPos> = history.map { it.pos }

    /** Rewind [steps] moves. */
    fun rewind(steps: Int) { repeat(steps) { undo() } }

    /** Moves from the start position to the current one (for save / resume). */
    val moveLog = ArrayList<Int>()

    /** Replays a saved move log; [movesUsed] restores the move counter. */
    fun restore(log: List<Int>, movesUsed: Int) {
        for (m in log) if (tryMove(SortPos.from(m), SortPos.to(m)) == null) break
        moves = movesUsed.coerceAtLeast(moves)
    }

    val historySize: Int get() = history.size
}
