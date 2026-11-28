package com.ngstudio.core.rope

import com.ngstudio.core.IntList
import com.ngstudio.core.LongHeap
import com.ngstudio.core.LongSet
import com.ngstudio.core.Rng
import com.ngstudio.core.mix64
import kotlin.math.sqrt

/**
 * Knot Harbor level: ropes pinned into holes of a cols x rows grid.
 * Each rope passes through 2 or 3 pegs. Goal: no ropes crossing.
 *
 * Ropes are stacked: where two ropes cross, one lies on top. A rope can only be picked up when no rope above it
 * crosses it, and a rope that is moved is laid on top of the others. The starting order is [RopeBoard.initialLayers].
 */
class RopeLevel(
    val cols: Int,
    val rows: Int,
    /** Hole index (row * cols + col) of each peg, per rope. */
    val ropes: List<IntArray>,
    /** Fixed (brass screw) flag per global peg index. */
    val fixed: BooleanArray,
    /** Max length per rope in grid units (0 = unlimited). */
    val maxLen: FloatArray,
    /** Blocked holes. */
    val rocks: IntArray,
    val par: Int,
    val score: Float,
) {
    val pegCount: Int get() = ropes.sumOf { it.size }
    val hasFixed get() = fixed.any { it }
    val hasThreePeg get() = ropes.any { it.size > 2 }
    val hasShort get() = maxLen.any { it > 0f }
    val hasRocks get() = rocks.isNotEmpty()

    fun withParScore(par: Int, score: Float) = RopeLevel(cols, rows, ropes, fixed, maxLen, rocks, par, score)
}

/** Mutable rope board with exact integer geometry. */
class RopeBoard(val cols: Int, val rows: Int, val ropeCount: Int) {
    val holes = cols * rows
    lateinit var pegStart: IntArray
    lateinit var pegHole: IntArray
    lateinit var pegRope: IntArray
    lateinit var fixed: BooleanArray
    lateinit var maxLen: FloatArray
    /** -1 empty, -2 rock, else peg index. */
    val occ = IntArray(holes) { -1 }
    /** Ropes cut by the "snip" booster no longer count. */
    var removed = BooleanArray(ropeCount)
    /** Stacking order per rope: higher lies on top. Values are unique; only their order matters. */
    var layer = IntArray(ropeCount) { it }
    private var topLayer = ropeCount - 1

    val pegCount get() = pegHole.size

    fun copy(): RopeBoard {
        val b = RopeBoard(cols, rows, ropeCount)
        b.pegStart = pegStart; b.pegRope = pegRope; b.fixed = fixed; b.maxLen = maxLen
        b.pegHole = pegHole.copyOf()
        b.removed = removed.copyOf()
        b.layer = layer.copyOf(); b.topLayer = topLayer
        System.arraycopy(occ, 0, b.occ, 0, holes)
        return b
    }

    /** Does any segment of rope [r] cross any segment of rope [o]? */
    fun ropesCross(r: Int, o: Int): Boolean {
        for (p in pegStart[r] until pegStart[r + 1] - 1) for (q in pegStart[o] until pegStart[o + 1] - 1)
            if (conflict(pegHole[p], pegHole[p + 1], pegHole[q], pegHole[q + 1])) return true
        return false
    }

    /** The highest rope lying across rope [r], or -1 when nothing is on top of it (only then can it be picked up). */
    fun coveredBy(r: Int): Int {
        if (removed[r]) return -1
        var best = -1
        for (o in 0 until ropeCount) {
            if (o == r || removed[o] || layer[o] < layer[r]) continue
            if ((best < 0 || layer[o] > layer[best]) && ropesCross(r, o)) best = o
        }
        return best
    }

    fun isCovered(r: Int) = coveredBy(r) >= 0

    /** Ropes from the top of the stack down (removed ropes left out). */
    fun stackTopDown(): IntArray = (0 until ropeCount).filter { !removed[it] }.sortedByDescending { layer[it] }.toIntArray()

    /** Lays rope [r] on top of all others. */
    fun raise(r: Int) { if (layer[r] != topLayer) layer[r] = ++topLayer }

    /** Restores a saved stacking value (undo). */
    fun setLayer(r: Int, v: Int) { layer[r] = v; topLayer = layer.max() }

    /** Layer order as ranks 0..n-1 (n-1 = top). */
    fun layerRanks(): IntArray {
        val order = (0 until ropeCount).sortedBy { layer[it] }
        val rk = IntArray(ropeCount); order.forEachIndexed { i, r -> rk[r] = i }
        return rk
    }

    internal fun setLayers(ranks: IntArray) { System.arraycopy(ranks, 0, layer, 0, ropeCount); topLayer = ropeCount - 1 }

    fun hx(h: Int) = h % cols
    fun hy(h: Int) = h / cols

    fun pegsOf(r: Int) = pegStart[r] until pegStart[r + 1]

    private fun orient(ax: Int, ay: Int, bx: Int, by: Int, cx: Int, cy: Int): Int {
        val v = (bx - ax) * (cy - ay) - (by - ay) * (cx - ax)
        return if (v > 0) 1 else if (v < 0) -1 else 0
    }

    private fun onSeg(ax: Int, ay: Int, bx: Int, by: Int, cx: Int, cy: Int): Boolean =
        minOf(ax, bx) <= cx && cx <= maxOf(ax, bx) && minOf(ay, by) <= cy && cy <= maxOf(ay, by)

    /** Do segments (holes a1-a2) and (b1-b2) touch or cross? Shared endpoints never happen across ropes. */
    fun conflict(a1: Int, a2: Int, b1: Int, b2: Int): Boolean {
        val ax = hx(a1); val ay = hy(a1); val bx = hx(a2); val by = hy(a2)
        val cx = hx(b1); val cy = hy(b1); val dx = hx(b2); val dy = hy(b2)
        val o1 = orient(ax, ay, bx, by, cx, cy)
        val o2 = orient(ax, ay, bx, by, dx, dy)
        val o3 = orient(cx, cy, dx, dy, ax, ay)
        val o4 = orient(cx, cy, dx, dy, bx, by)
        if (o1 * o2 < 0 && o3 * o4 < 0) return true
        if (o1 == 0 && onSeg(ax, ay, bx, by, cx, cy)) return true
        if (o2 == 0 && onSeg(ax, ay, bx, by, dx, dy)) return true
        if (o3 == 0 && onSeg(cx, cy, dx, dy, ax, ay)) return true
        if (o4 == 0 && onSeg(cx, cy, dx, dy, bx, by)) return true
        return false
    }

    /** Number of segment pairs between rope r and all other ropes that conflict. */
    fun ropeConflicts(r: Int): Int {
        if (removed[r]) return 0
        var c = 0
        val s = pegStart[r]; val e = pegStart[r + 1]
        for (p in s until e - 1) {
            val a1 = pegHole[p]; val a2 = pegHole[p + 1]
            for (o in 0 until ropeCount) {
                if (o == r || removed[o]) continue
                val os = pegStart[o]; val oe = pegStart[o + 1]
                for (q in os until oe - 1) if (conflict(a1, a2, pegHole[q], pegHole[q + 1])) c++
            }
        }
        return c
    }

    fun crossings(): Int {
        var c = 0
        for (r in 0 until ropeCount) c += ropeConflicts(r)
        return c / 2
    }

    fun isSolved(): Boolean {
        for (r in 0 until ropeCount) if (ropeConflicts(r) > 0) return false
        return true
    }

    fun dist(h1: Int, h2: Int): Double {
        val dx = (hx(h1) - hx(h2)).toDouble(); val dy = (hy(h1) - hy(h2)).toDouble()
        return sqrt(dx * dx + dy * dy)
    }

    fun ropeLength(r: Int): Double {
        var l = 0.0
        for (p in pegStart[r] until pegStart[r + 1] - 1) l += dist(pegHole[p], pegHole[p + 1])
        return l
    }

    /** Cuts rope [r]: its pegs leave the board. */
    fun remove(r: Int) {
        removed[r] = true
        for (p in pegsOf(r)) if (occ[pegHole[p]] == p) occ[pegHole[p]] = -1
    }

    /** Full rule check: the hole is free and allowed, and the rope is not pinned under another rope. */
    fun canMove(peg: Int, hole: Int): Boolean = canPlace(peg, hole) && !isCovered(pegRope[peg])

    /** Geometry-only check (free hole, not fixed, length limit); ignores the stacking rule. */
    fun canPlace(peg: Int, hole: Int): Boolean {
        if (fixed[peg] || occ[hole] != -1 || removed[pegRope[peg]]) return false
        val r = pegRope[peg]
        val ml = maxLen[r]
        if (ml > 0f) {
            val old = pegHole[peg]
            pegHole[peg] = hole
            val ok = ropeLength(r) <= ml + 1e-6
            pegHole[peg] = old
            if (!ok) return false
        }
        return true
    }

    /** Moves [peg] to [hole]; the rope is laid on top unless [raise] is false (undo). */
    fun move(peg: Int, hole: Int, raise: Boolean = true) {
        occ[pegHole[peg]] = -1
        pegHole[peg] = hole
        occ[hole] = peg
        if (raise) raise(pegRope[peg])
    }

    /** Crossings of rope(peg) if [peg] were in [hole]. */
    fun conflictsIfMoved(peg: Int, hole: Int): Int {
        val old = pegHole[peg]
        pegHole[peg] = hole
        val c = ropeConflicts(pegRope[peg])
        pegHole[peg] = old
        return c
    }

    fun hash(): Long {
        var x = 0L
        for (p in pegHole.indices) x = x * 1_000_003L + pegHole[p]
        return mix64(x)
    }

    companion object {
        fun from(l: RopeLevel): RopeBoard {
            val b = RopeBoard(l.cols, l.rows, l.ropes.size)
            val start = IntArray(l.ropes.size + 1)
            for (r in l.ropes.indices) start[r + 1] = start[r] + l.ropes[r].size
            b.pegStart = start
            b.pegHole = IntArray(start.last())
            b.pegRope = IntArray(start.last())
            for (r in l.ropes.indices) for (k in l.ropes[r].indices) {
                b.pegHole[start[r] + k] = l.ropes[r][k]
                b.pegRope[start[r] + k] = r
            }
            b.fixed = l.fixed.copyOf()
            b.maxLen = l.maxLen.copyOf()
            for (h in l.rocks) b.occ[h] = -2
            for (p in b.pegHole.indices) b.occ[b.pegHole[p]] = p
            b.setLayers(initialLayers(l, start))
            return b
        }

        /**
         * Starting stack: rope order (later ropes on top), except that ropes whose every peg is a brass screw go to the
         * bottom. They can never be lifted, so lying on top they would pin other ropes for good.
         */
        fun initialLayers(l: RopeLevel, start: IntArray): IntArray {
            val n = l.ropes.size
            val stuck = BooleanArray(n) { r -> (start[r] until start[r + 1]).all { l.fixed[it] } }
            val order = (0 until n).filter { stuck[it] } + (0 until n).filter { !stuck[it] }
            val rk = IntArray(n); order.forEachIndexed { i, r -> rk[r] = i }
            return rk
        }
    }
}

class RopeSolveResult(val moves: IntArray?, val nodes: Int, val exhausted: Boolean) {
    val solved get() = moves != null
    companion object {
        fun peg(m: Int) = m / 4096
        fun hole(m: Int) = m % 4096
        fun pack(peg: Int, hole: Int) = peg * 4096 + hole
    }
}

object RopeSolver {
    /**
     * Weighted best-first search on crossings. A state is the peg holes plus the stacking order;
     * only ropes with nothing on top of them may move, and a moved rope goes to the top.
     */
    fun best(start: RopeBoard, maxExpand: Int, w: Int = 3): RopeSolveResult {
        if (start.isSolved()) return RopeSolveResult(IntArray(0), 0, true)
        val n = start.ropeCount
        val states = ArrayList<IntArray>()
        val ranks = ArrayList<IntArray>()
        val parent = IntList(); val mv = IntList(); val g = IntList()
        val heap = LongHeap()
        val seen = LongSet()
        val rank0 = start.layerRanks()
        seen.add(stateHash(start.pegHole, rank0, -1))
        states.add(start.pegHole.copyOf()); ranks.add(rank0); parent.add(-1); mv.add(-1); g.add(0)
        heap.push((w.toLong() * start.crossings() shl 32))
        val work = start.copy()
        var expanded = 0
        val ropeConf = IntArray(n)
        val covered = BooleanArray(n)
        while (!heap.isEmpty()) {
            val idx = (heap.pop() and 0xFFFFFFFFL).toInt()
            setState(work, states[idx], ranks[idx])
            expanded++
            if (expanded > maxExpand) return RopeSolveResult(null, expanded, false)
            var total = 0
            for (r in 0 until n) { ropeConf[r] = work.ropeConflicts(r); total += ropeConf[r]; covered[r] = work.isCovered(r) }
            total /= 2
            val gi = g[idx]
            val rk = ranks[idx]
            for (peg in 0 until work.pegCount) {
                if (work.fixed[peg]) continue
                val r = work.pegRope[peg]
                if (covered[r]) continue
                val oldH = work.pegHole[peg]
                for (hole in 0 until work.holes) {
                    if (!work.canPlace(peg, hole)) continue
                    val nc = work.conflictsIfMoved(peg, hole)
                    val newTotal = total - ropeConf[r] + nc
                    work.pegHole[peg] = hole
                    val hsh = stateHash(work.pegHole, rk, r)
                    work.pegHole[peg] = oldH
                    if (!seen.add(hsh)) continue
                    val packed = RopeSolveResult.pack(peg, hole)
                    if (newTotal == 0) {
                        val path = IntList(); path.add(packed)
                        var cur = idx
                        while (parent[cur] >= 0) { path.add(mv[cur]); cur = parent[cur] }
                        val arr = path.toArray(); arr.reverse()
                        return RopeSolveResult(arr, expanded, false)
                    }
                    val child = work.pegHole.copyOf(); child[peg] = hole
                    val ni = states.size
                    states.add(child); ranks.add(raised(rk, r)); parent.add(idx); mv.add(packed); g.add(gi + 1)
                    heap.push(((2L * (gi + 1) + w.toLong() * newTotal) shl 32) or ni.toLong())
                }
            }
        }
        return RopeSolveResult(null, expanded, true)
    }

    /** Ranks after rope [r] is laid on top. */
    private fun raised(rk: IntArray, r: Int): IntArray {
        val n = rk.size
        val out = IntArray(n)
        for (o in 0 until n) out[o] = when { o == r -> n - 1; rk[o] > rk[r] -> rk[o] - 1; else -> rk[o] }
        return out
    }

    /** Hash of peg holes + stacking ranks, with rope [raisedRope] (if >= 0) treated as laid on top. */
    private fun stateHash(pegs: IntArray, rk: IntArray, raisedRope: Int): Long {
        var x = 0L
        for (p in pegs.indices) x = x * 1_000_003L + pegs[p]
        val n = rk.size
        for (o in 0 until n) {
            val v = if (raisedRope < 0) rk[o] else when { o == raisedRope -> n - 1; rk[o] > rk[raisedRope] -> rk[o] - 1; else -> rk[o] }
            x = x * 31L + v
        }
        return mix64(x)
    }

    private fun setState(b: RopeBoard, pegs: IntArray, rk: IntArray) {
        for (p in b.pegHole.indices) if (b.occ[b.pegHole[p]] == p) b.occ[b.pegHole[p]] = -1
        for (p in pegs.indices) { b.pegHole[p] = pegs[p]; b.occ[pegs[p]] = p }
        b.setLayers(rk)
    }

    /** Greedy single best move (most crossings removed) among ropes that can be lifted; null when none improves. */
    fun greedyMove(b: RopeBoard): Int? {
        var bestDelta = 0
        var best: Int? = null
        for (peg in 0 until b.pegCount) {
            if (b.fixed[peg]) continue
            val r = b.pegRope[peg]
            val cur = b.ropeConflicts(r)
            if (cur == 0 || b.isCovered(r)) continue
            for (hole in 0 until b.holes) {
                if (!b.canPlace(peg, hole)) continue
                val d = cur - b.conflictsIfMoved(peg, hole)
                if (d > bestDelta) { bestDelta = d; best = RopeSolveResult.pack(peg, hole) }
            }
        }
        return best
    }

    fun replay(level: RopeLevel, moves: IntArray): Boolean {
        val b = RopeBoard.from(level)
        for (m in moves) {
            val peg = RopeSolveResult.peg(m); val hole = RopeSolveResult.hole(m)
            if (!b.canMove(peg, hole)) return false
            b.move(peg, hole)
        }
        return b.isSolved()
    }
}

/** Simulated casual player for rope boards. */
object RopePlayer {
    fun stuckRate(level: RopeLevel, playouts: Int, rng: Rng, stepLimit: Int): Double {
        var fails = 0
        repeat(playouts) {
            val b = RopeBoard.from(level)
            var steps = 0
            var ok = false
            while (steps++ <= stepLimit) {
                if (b.isSolved()) { ok = true; break }
                // pick a random tangled rope, evaluate its pegs
                // a player can only lift ropes with nothing on top of them
                val tangled = (0 until b.ropeCount).filter { b.ropeConflicts(it) > 0 && !b.isCovered(it) }
                if (tangled.isEmpty()) break
                val r = tangled[rng.nextInt(tangled.size)]
                val pegs = b.pegsOf(r).filter { !b.fixed[it] }
                if (pegs.isEmpty()) { // must move something else: random peg
                    val any = (0 until b.pegCount).filter { !b.fixed[it] && !b.isCovered(b.pegRope[it]) }
                    if (any.isEmpty()) break
                    val peg = any[rng.nextInt(any.size)]
                    val holes = (0 until b.holes).filter { b.canMove(peg, it) }
                    if (holes.isEmpty()) continue
                    b.move(peg, holes[rng.nextInt(holes.size)])
                    continue
                }
                val cur = b.ropeConflicts(r)
                val cands = ArrayList<Pair<Int, Int>>()
                // a person only considers a handful of nearby spots, not every hole
                for (peg in pegs) {
                    val holes = (0 until b.holes).filter { b.canMove(peg, it) }.toMutableList()
                    rng.shuffle(holes)
                    for (h in holes.take(6)) cands.add(Pair(RopeSolveResult.pack(peg, h), cur - b.conflictsIfMoved(peg, h)))
                }
                if (cands.isEmpty()) continue
                cands.sortByDescending { it.second }
                val pick = if (rng.chance(0.6)) cands[0] else cands[rng.nextInt(minOf(4, cands.size))]
                b.move(RopeSolveResult.peg(pick.first), RopeSolveResult.hole(pick.first))
            }
            if (!ok) fails++
        }
        return fails.toDouble() / playouts
    }
}

/** `R|cols|rows|0-14,3-22-7|fixedPegs|maxLens|rocks|par|score` */
object RopeCodec {
    fun encode(l: RopeLevel): String {
        val ropes = l.ropes.joinToString(",") { it.joinToString("-") }
        val fixed = l.fixed.indices.filter { l.fixed[it] }.joinToString(".")
        val lens = if (l.maxLen.all { it == 0f }) "" else l.maxLen.joinToString(",") { if (it == 0f) "0" else "%.2f".format(java.util.Locale.US, it) }
        val rocks = l.rocks.joinToString(".")
        return "R|${l.cols}|${l.rows}|$ropes|$fixed|$lens|$rocks|${l.par}|${"%.3f".format(java.util.Locale.US, l.score)}"
    }

    fun decode(line: String): RopeLevel {
        val p = line.trim().split('|')
        val cols = p[1].toInt(); val rows = p[2].toInt()
        val ropes = p[3].split(',').map { r -> r.split('-').map { it.toInt() }.toIntArray() }
        val pegCount = ropes.sumOf { it.size }
        val fixed = BooleanArray(pegCount)
        if (p[4].isNotEmpty()) p[4].split('.').forEach { fixed[it.toInt()] = true }
        val lens = FloatArray(ropes.size)
        if (p[5].isNotEmpty()) p[5].split(',').forEachIndexed { i, s -> lens[i] = s.toFloat() }
        val rocks = if (p[6].isEmpty()) IntArray(0) else p[6].split('.').map { it.toInt() }.toIntArray()
        return RopeLevel(cols, rows, ropes, fixed, lens, rocks, p[7].toInt(), p[8].toFloat())
    }
}
