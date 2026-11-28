package com.ngstudio.tools

import com.ngstudio.core.Rng
import com.ngstudio.core.World
import com.ngstudio.core.rope.RopeBoard
import com.ngstudio.core.rope.RopeLevel
import com.ngstudio.core.rope.RopePlayer
import com.ngstudio.core.rope.RopeSolveResult
import com.ngstudio.core.rope.RopeSolver
import com.ngstudio.core.sort.Locks
import com.ngstudio.core.sort.Piece
import com.ngstudio.core.sort.SortKind
import com.ngstudio.core.sort.SortLevel
import com.ngstudio.core.sort.SortPlayer
import com.ngstudio.core.sort.SortSolver
import kotlin.math.ceil
import kotlin.math.min

/** A generated, verified candidate with its measured hardness. */
class Candidate(
    val line: String,          // encoded level WITHOUT final par/score (filled later)
    val sort: SortLevel?,
    val rope: RopeLevel?,
    val raw: Double,           // raw hardness (simulated stuck rate + structure)
    val stuck: Double,
    val hash: Long,
    /** Rope: a verified solution (packed peg/hole moves). */
    val solution: IntArray? = null,
    val loop: com.ngstudio.core.loop.LoopLevel? = null,
    val goods: com.ngstudio.core.goods.GoodsLevel? = null,
    val reef: com.ngstudio.core.reef.ReefLevel? = null,
    val goodsSolution: List<IntArray>? = null,
)

object SortGen {

    fun kindOf(w: World) = SortKind.of(w)

    /** Builds a random, unverified level for [p]. */
    fun build(w: World, p: SortParams, rng: Rng): SortLevel? {
        val kind = kindOf(w)
        val k = p.k; val cap = p.cap; val n = p.containers
        val units = IntArray(k * cap) { it / cap }
        // random color identities: pick k distinct colors from the 14-color palette
        val palette = IntArray(14) { it }
        rng.shuffle(palette)
        for (i in units.indices) units[i] = palette[units[i]]
        rng.shuffle(units)

        val heights = IntArray(n)
        if (kind == SortKind.BIRD) {
            for (i in 0 until n) heights[i] = cap
            var remove = p.empty * cap
            var guard = 0
            while (remove > 0 && guard++ < 10_000) {
                val i = rng.nextInt(n)
                if (heights[i] > 0) { heights[i]--; remove-- }
            }
        } else {
            for (i in 0 until k) heights[i] = cap
        }
        val tubes = ArrayList<IntArray>()
        var u = 0
        for (i in 0 until n) {
            tubes.add(IntArray(heights[i]) { units[u++] })
        }
        // shuffle container order for water/nut so empties are not always last
        if (kind != SortKind.BIRD) {
            // keep empties at the end for a familiar layout (they are drawn last in a row)
        }
        // reject containers that are already complete
        for (t in tubes) if (t.size == cap && t.all { it == t[0] }) return null

        val locks = IntArray(n)
        // color locks (water ice caps / nut padlocks): a locked tube never holds its own key color
        if (p.locks > 0 && kind != SortKind.BIRD) {
            val usedColors = (0 until k).map { palette[it] }.toMutableList()
            rng.shuffle(usedColors)
            val order = (0 until k).toMutableList(); rng.shuffle(order)
            var placed = 0
            val lockedTubes = ArrayList<Int>()
            for (key in usedColors) {
                if (placed >= p.locks) break
                // the key color must not be trapped inside ANY locked tube
                if (lockedTubes.any { t -> tubes[t].any { it == key } }) continue
                val tube = order.firstOrNull { i -> locks[i] == 0 && tubes[i].none { it == key } } ?: continue
                if (locks.indices.any { j -> Locks.type(locks[j]) == Locks.COLOR && tubes[tube].any { it == Locks.value(locks[j]) } }) continue
                locks[tube] = Locks.make(Locks.COLOR, key)
                lockedTubes.add(tube)
                placed++
            }
            if (placed < p.locks) return null
        }
        // vines (birds)
        if (p.vines > 0 && kind == SortKind.BIRD) {
            val specs = when (p.vines) { 1 -> listOf(1); 2 -> listOf(2); else -> listOf(1, 2) }
            val cands = (0 until n).filter { tubes[it].isNotEmpty() }.toMutableList(); rng.shuffle(cands)
            if (cands.size < specs.size) return null
            for ((j, need) in specs.withIndex()) locks[cands[j]] = Locks.make(Locks.FLOCK, need)
        }
        // pieces with flags
        val coded = tubes.map { it.copyOf() }
        val hp = Tiers.hiddenProb[p.hidden]
        for ((i, t) in coded.withIndex()) {
            for (j in t.indices) {
                var code = t[j]
                val isTop = j == t.size - 1
                if (hp > 0 && !isTop && rng.chance(hp)) code = code or 16
                coded[i][j] = code
            }
        }
        if (p.sleepy > 0 && kind == SortKind.BIRD) {
            val count = intArrayOf(0, 2, 3, 4, 5)[p.sleepy]
            val slots = ArrayList<Pair<Int, Int>>()
            for ((i, t) in coded.withIndex()) for (j in t.indices) if (locks[i] == 0) slots.add(i to j)
            rng.shuffle(slots)
            for (s in slots.take(count)) {
                val thr = if (p.sleepy >= 3 && rng.chance(0.4)) 2 else 1
                coded[s.first][s.second] = coded[s.first][s.second] or (thr shl 5)
            }
        }
        return SortLevel(kind, cap, coded, locks, 0, 0f)
    }

    /** Builds and evaluates; returns null if unsolvable / rejected. */
    fun candidate(w: World, p: SortParams, seed: Long, playouts: Int = 40): Candidate? {
        val rng = Rng(seed)
        val lvl = build(w, p, rng) ?: return null
        val pos = lvl.toPos()
        if (pos.isWon()) return null
        val d = SortSolver.dfs(pos, 150_000)
        if (!d.solved) return null
        val stuck = SortPlayer.stuckRate(pos, playouts, rng, pos.n * pos.cap * 3)
        // search effort (log scale) keeps discriminating where the simulated player saturates
        val effort = min(1.0, Math.log(d.nodes + 1.0) / Math.log(2.0) / 17.0)
        val raw = 0.55 * stuck + 0.45 * effort + pos.heuristic() / 400.0 +
            0.06 * p.hidden + 0.05 * p.locks + 0.04 * p.sleepy + 0.05 * p.vines
        return Candidate("", lvl, null, raw, stuck, pos.hash())
    }

    /** Final par computation (short solution). */
    fun par(l: SortLevel): Int {
        val r = SortSolver.solveForPar(l.toPos(), 400_000, 250_000)
        check(r.solved) { "chosen level must be solvable" }
        val m = r.moves!!
        check(SortSolver.replay(l.toPos(), m))
        return m.size
    }
}

object RopeGen {
    private val grids = listOf(3 to 3, 3 to 4, 4 to 4, 4 to 5, 5 to 5, 4 to 6, 5 to 6, 5 to 7, 6 to 7, 6 to 8)
    private val freeRatio = doubleArrayOf(1.0, 0.75, 0.6, 0.5)
    private val rockCount = intArrayOf(0, 1, 2, 4)

    fun gridFor(pegs: Int, free: Int, rocks: Int): Pair<Int, Int> {
        val need = pegs + free + rocks
        return grids.firstOrNull { it.first * it.second >= need } ?: grids.last()
    }

    /** Solved layout + scramble; returns level whose reverse scramble is a guaranteed solution. */
    fun build(p: RopeParams, rng: Rng, scrambleMoves: Int, maxSegLen: Double = 3.2): Pair<RopeLevel, IntArray>? {
        val m = p.ropes
        val pegs = m * 2 + p.three
        var free = maxOf(3, (pegs * freeRatio[p.tight]).toInt())
        val rocks = rockCount[p.rocks]
        var (cols, rows) = gridFor(pegs, free, rocks)
        if (cols * rows < pegs + free + rocks) free = cols * rows - pegs - rocks
        if (free < 3) return null
        val holes = cols * rows
        // rocks
        val all = (0 until holes).toMutableList(); rng.shuffle(all)
        val rockSet = all.take(rocks).toIntArray()
        val ropeSizes = IntArray(m) { if (it < p.three) 3 else 2 }
        rng.shuffle(ropeSizes)
        // place solved (crossing-free) ropes
        val board = RopeBoard(cols, rows, m)
        val start = IntArray(m + 1)
        for (r in 0 until m) start[r + 1] = start[r] + ropeSizes[r]
        board.pegStart = start
        board.pegHole = IntArray(start[m]) { -1 }
        board.pegRope = IntArray(start[m])
        for (r in 0 until m) for (k in 0 until ropeSizes[r]) board.pegRope[start[r] + k] = r
        board.fixed = BooleanArray(start[m])
        board.maxLen = FloatArray(m)
        for (h in rockSet) board.occ[h] = -2
        val placedRopes = ArrayList<Int>()
        for (r in 0 until m) {
            var ok = false
            for (attempt in 0 until 300) {
                val chosen = IntArray(ropeSizes[r])
                var good = true
                for (k in chosen.indices) {
                    val opts = (0 until holes).filter { h ->
                        board.occ[h] == -1 && chosen.take(k).none { it == h } &&
                            (k == 0 || board.dist(chosen[k - 1], h).let { it >= 1.0 && it <= maxSegLen })
                    }
                    if (opts.isEmpty()) { good = false; break }
                    chosen[k] = opts[rng.nextInt(opts.size)]
                }
                if (!good) continue
                if (chosen.size == 3) {
                    // avoid folding back onto itself
                    val ax = board.hx(chosen[0]); val ay = board.hy(chosen[0])
                    val bx = board.hx(chosen[1]); val by = board.hy(chosen[1])
                    val cx = board.hx(chosen[2]); val cy = board.hy(chosen[2])
                    val cross = (bx - ax) * (cy - ay) - (by - ay) * (cx - ax)
                    if (cross == 0) continue
                }
                // check no conflicts with placed ropes
                for (k in chosen.indices) board.pegHole[start[r] + k] = chosen[k]
                var conflict = false
                for (o in placedRopes) {
                    for (a in start[r] until start[r + 1] - 1) for (b in start[o] until start[o + 1] - 1)
                        if (board.conflict(board.pegHole[a], board.pegHole[a + 1], board.pegHole[b], board.pegHole[b + 1])) conflict = true
                }
                if (conflict) { for (k in chosen.indices) board.pegHole[start[r] + k] = -1; continue }
                for (k in chosen.indices) board.occ[chosen[k]] = start[r] + k
                placedRopes.add(r)
                ok = true
                break
            }
            if (!ok) return null
        }
        // fixed screws
        val pegIdx = (0 until start[m]).toMutableList(); rng.shuffle(pegIdx)
        val fixedCount = intArrayOf(0, 1, 2, 3, 4)[p.fixed]
        for (i in pegIdx.take(fixedCount)) board.fixed[i] = true
        // short ropes
        if (p.short > 0) {
            val frac = if (p.short == 1) 0.4 else 0.8
            for (r in 0 until m) if (rng.chance(frac)) {
                val len = board.ropeLength(r)
                board.maxLen[r] = (ceil(maxOf(len * 1.35, len + 1.0) * 2) / 2).toFloat()
            }
        }
        if (!board.isSolved()) return null
        // scramble with reversible moves, preferring moves that tangle
        val movable = (0 until start[m]).filter { !board.fixed[it] }
        if (movable.isEmpty()) return null
        var moves = 0
        val undoLog = ArrayList<Int>()
        var lastPeg = -1
        var guard = 0
        val target = scrambleMoves
        while ((moves < target || board.crossings() < maxOf(1, target / 2)) && guard++ < target * 30) {
            var bestPeg = -1; var bestHole = -1; var bestScore = -1e9
            for (s in 0 until 10) {
                val peg = movable[rng.nextInt(movable.size)]
                if (peg == lastPeg) continue
                val opts = (0 until holes).filter { board.canMove(peg, it) }
                if (opts.isEmpty()) continue
                val h = opts[rng.nextInt(opts.size)]
                val score = board.conflictsIfMoved(peg, h) - board.ropeConflicts(board.pegRope[peg]) + rng.nextDouble()
                if (score > bestScore) { bestScore = score; bestPeg = peg; bestHole = h }
            }
            if (bestPeg < 0) continue
            undoLog.add(RopeSolveResult.pack(bestPeg, board.pegHole[bestPeg]))
            board.move(bestPeg, bestHole)
            lastPeg = bestPeg
            moves++
            if (moves > target * 3) break
        }
        if (board.isSolved()) return null
        val ropes = (0 until m).map { r -> IntArray(ropeSizes[r]) { board.pegHole[start[r] + it] } }
        val lvl = RopeLevel(cols, rows, ropes, board.fixed.copyOf(), board.maxLen.copyOf(), rockSet.sortedArray(), moves, 0f)
        // with the stacking rule the scramble played backwards is not always legal; callers fall back to the solver
        val reverse = undoLog.reversed().toIntArray()
        return lvl to reverse
    }

    fun scrambleFor(p: RopeParams) = (2.0 + p.ropes * 0.75 + p.three * 0.6 + p.tight * 1.2 + p.fixed * 0.4).toInt()

    fun candidate(p: RopeParams, seed: Long, playouts: Int = 24): Candidate? {
        val rng = Rng(seed)
        val (lvl, reverse) = build(p, rng, scrambleFor(p) + rng.nextInt(3)) ?: return null
        val board = RopeBoard.from(lvl)
        val best = RopeSolver.best(board, 2500)
        val bm = best.moves
        val revOk = RopeSolver.replay(lvl, reverse)
        val sol: IntArray = when {
            bm != null && (!revOk || bm.size <= reverse.size) -> bm
            revOk -> reverse
            else -> return null
        }
        val par = sol.size
        if (par < 1) return null
        val stuck = RopePlayer.stuckRate(lvl, playouts, rng, par * 2 + 4)
        val raw = 0.6 * stuck + par / 30.0 + board.crossings() / 150.0 +
            0.05 * p.fixed + 0.04 * p.three + 0.05 * p.short + 0.03 * p.rocks + 0.05 * p.tight
        return Candidate("", null, lvl.withParScore(par, 0f), raw, stuck, board.hash() xor (lvl.cols * 31L + lvl.rows), sol)
    }

    /** Final solution: deeper search, falling back to the known one. */
    fun finalSolution(l: RopeLevel, known: IntArray): IntArray {
        val r = RopeSolver.best(RopeBoard.from(l), 12_000)
        val rm = r.moves
        val knownOk = RopeSolver.replay(l, known)
        val s: IntArray = if (rm != null && (!knownOk || rm.size < known.size)) rm else known
        check(RopeSolver.replay(l, s)) { "rope solution must replay" }
        return s
    }

    fun encodeSolution(s: IntArray) = s.joinToString(";") { "${RopeSolveResult.peg(it)}:${RopeSolveResult.hole(it)}" }
    fun decodeSolution(s: String): IntArray =
        if (s.isEmpty()) IntArray(0) else s.split(';').map { val (a, b) = it.split(':'); RopeSolveResult.pack(a.toInt(), b.toInt()) }.toIntArray()
}
