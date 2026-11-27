package com.ngstudio.core.sort

import com.ngstudio.core.IntList
import com.ngstudio.core.LongHeap
import com.ngstudio.core.LongSet
import com.ngstudio.core.Rng

class SolveResult(
    /** Packed moves (f * 32 + t) or null when no solution was found. */
    val moves: IntArray?,
    val nodes: Int,
    /** True when the whole reachable space was explored (so null moves = proven unsolvable). */
    val exhausted: Boolean,
) {
    val solved: Boolean get() = moves != null
}

object SortSolver {

    /** Move ordering score: higher = try first. */
    private fun score(p: SortPos, m: Int): Int {
        val f = SortPos.from(m)
        val t = SortPos.to(m)
        val run = p.runLength(f)
        val space = p.cap - p.h[t]
        val amt = if (run < space) run else space
        var s = 0
        if (p.h[t] > 0) {
            s += 4
            if (p.h[t] + amt == p.cap) {
                // would complete if uniform
                val base = t * p.cap
                val c = p.cells[base] and 15
                var uni = true
                for (k in 0 until p.h[t]) if ((p.cells[base + k] and 15) != c) { uni = false; break }
                if (uni && c == p.topColor(f)) s += 10
            }
        } else s -= 2
        if (amt < run) s -= 3
        if (amt == p.h[f]) s += 3
        if (run == p.h[f] && p.h[t] > 0) s += 2
        return s
    }

    private fun orderMoves(p: SortPos, buf: IntArray, cnt: Int) {
        val sc = IntArray(cnt) { score(p, buf[it]) }
        for (i in 1 until cnt) {
            val mv = buf[i]; val s = sc[i]
            var j = i - 1
            while (j >= 0 && sc[j] < s) { buf[j + 1] = buf[j]; sc[j + 1] = sc[j]; j-- }
            buf[j + 1] = mv; sc[j + 1] = s
        }
    }

    /** Iterative depth-first search with transposition table. Fast at proving solvability. */
    fun dfs(start: SortPos, maxNodes: Int): SolveResult {
        if (start.isWon()) return SolveResult(IntArray(0), 0, true)
        val seen = LongSet()
        seen.add(start.hash())
        val posStack = ArrayList<SortPos>()
        val moveStack = ArrayList<IntArray>()
        val cntStack = IntList()
        val idxStack = IntList()
        val buf = IntArray(1024)

        fun push(p: SortPos) {
            val c = p.moves(buf, true)
            orderMoves(p, buf, c)
            posStack.add(p)
            moveStack.add(buf.copyOf(c))
            cntStack.add(c)
            idxStack.add(0)
        }
        push(start)
        var nodes = 0
        while (posStack.isNotEmpty()) {
            val d = posStack.size - 1
            val idx = idxStack.data[d]
            if (idx >= cntStack.data[d]) {
                posStack.removeAt(d); moveStack.removeAt(d)
                cntStack.size--; idxStack.size--
                continue
            }
            idxStack.data[d] = idx + 1
            val mv = moveStack[d][idx]
            val p = posStack[d]
            val child = p.copy()
            val amt = child.amount(SortPos.from(mv), SortPos.to(mv))
            if (amt == 0) continue
            child.apply(SortPos.from(mv), SortPos.to(mv), amt)
            if (child.isWon()) {
                val path = IntArray(posStack.size)
                for (i in 0 until posStack.size) path[i] = moveStack[i][idxStack.data[i] - 1]
                return SolveResult(path, nodes, false)
            }
            if (!seen.add(child.hash())) continue
            nodes++
            if (nodes >= maxNodes) return SolveResult(null, nodes, false)
            push(child)
        }
        return SolveResult(null, nodes, true)
    }

    /**
     * Weighted A* (f = 2g + weight2 * h). Finds short solutions; used for par and hints.
     * [weight2] = 2 means plain A* with the admissible heuristic.
     */
    fun best(start: SortPos, maxNodes: Int, weight2: Int = 4): SolveResult {
        if (start.isWon()) return SolveResult(IntArray(0), 0, true)
        val states = ArrayList<ByteArray>()
        val parent = IntList()
        val move = IntList()
        val g = IntList()
        val heap = LongHeap()
        val seen = LongSet()
        seen.add(start.hash())
        states.add(start.pack()); parent.add(-1); move.add(-1); g.add(0)
        heap.push((weight2.toLong() * start.heuristic() shl 32) or 0L)
        val work = start.copy()
        val buf = IntArray(1024)
        var expanded = 0
        while (!heap.isEmpty()) {
            val idx = (heap.pop() and 0xFFFFFFFFL).toInt()
            work.unpack(states[idx])
            expanded++
            if (expanded > maxNodes) return SolveResult(null, expanded, false)
            val gi = g[idx]
            val c = work.moves(buf, true)
            for (k in 0 until c) {
                val mv = buf[k]
                val f = SortPos.from(mv); val t = SortPos.to(mv)
                val amt = work.amount(f, t)
                if (amt == 0) continue
                val child = work.copy()
                child.apply(f, t, amt)
                if (child.isWon()) {
                    val path = IntList()
                    path.add(mv)
                    var cur = idx
                    while (parent[cur] >= 0) { path.add(move[cur]); cur = parent[cur] }
                    val arr = path.toArray(); arr.reverse()
                    return SolveResult(arr, expanded, false)
                }
                if (!seen.add(child.hash())) continue
                val ni = states.size
                states.add(child.pack()); parent.add(idx); move.add(mv); g.add(gi + 1)
                val fScore = 2L * (gi + 1) + weight2.toLong() * child.heuristic()
                heap.push((fScore shl 32) or ni.toLong())
            }
        }
        return SolveResult(null, expanded, true)
    }

    /** Solve for generation / validation: quick DFS proof, then a shorter path via weighted A*. */
    fun solveForPar(start: SortPos, dfsNodes: Int, bestNodes: Int): SolveResult {
        val d = dfs(start, dfsNodes)
        if (!d.solved) return d
        val b = best(start, bestNodes, 3)
        val bb = if (b.solved) b else best(start, bestNodes, 6)
        return if (bb.solved && bb.moves!!.size <= d.moves!!.size) SolveResult(bb.moves, d.nodes, false) else d
    }

    /** Verifies a move list on a fresh copy. */
    fun replay(start: SortPos, moves: IntArray): Boolean {
        val p = start.copy()
        for (m in moves) {
            val amt = p.amount(SortPos.from(m), SortPos.to(m))
            if (amt == 0) return false
            p.apply(SortPos.from(m), SortPos.to(m), amt)
        }
        return p.isWon()
    }

    /**
     * Exhaustive check that every reachable position can still be won (no dead ends).
     * Returns false if a dead end exists or the space is larger than [limit].
     */
    fun isDeadEndFree(start: SortPos, limit: Int = 400_000): Boolean {
        val index = HashMap<Long, Int>()
        val states = ArrayList<SortPos>()
        val succ = ArrayList<IntArray>()
        index[start.hash()] = 0
        states.add(start)
        val buf = IntArray(1024)
        var qi = 0
        while (qi < states.size) {
            val p = states[qi]
            val list = IntList()
            if (!p.isWon()) {
                // All human-legal moves (no pruning).
                for (f in 0 until p.n) for (t in 0 until p.n) {
                    val amt = p.amount(f, t)
                    if (amt == 0) continue
                    val c = p.copy(); c.apply(f, t, amt)
                    val hsh = c.hash()
                    var id = index[hsh]
                    if (id == null) {
                        id = states.size
                        if (id > limit) return false
                        index[hsh] = id
                        states.add(c)
                    }
                    list.add(id)
                }
            }
            succ.add(list.toArray())
            qi++
        }
        // Backward fix-point: good = can reach a win.
        val good = BooleanArray(states.size) { states[it].isWon() }
        var changed = true
        while (changed) {
            changed = false
            for (i in states.indices) {
                if (good[i]) continue
                for (s in succ[i]) if (good[s]) { good[i] = true; changed = true; break }
            }
        }
        @Suppress("UNUSED_VARIABLE") val unused = buf
        return good.all { it }
    }
}

/** Simulated "casual player" used to measure how often people get stuck. */
object SortPlayer {
    fun stuckRate(start: SortPos, playouts: Int, rng: Rng, stepLimit: Int): Double {
        var fails = 0
        val buf = IntArray(1024)
        val weights = DoubleArray(1024)
        val seen = LongSet(256)
        val p = start.copy()
        repeat(playouts) {
            p.copyFrom(start)
            seen.clear()
            var lastF = -1; var lastT = -1
            var steps = 0
            var repeats = 0
            var ok = false
            while (true) {
                if (p.isWon()) { ok = true; break }
                if (steps++ > stepLimit) break
                val c = p.moves(buf, true)
                var total = 0.0
                var cnt = 0
                for (k in 0 until c) {
                    val m = buf[k]
                    val f = SortPos.from(m); val t = SortPos.to(m)
                    if (f == lastT && t == lastF) continue
                    val run = p.runLength(f)
                    val space = p.cap - p.h[t]
                    val amt = if (run < space) run else space
                    var w = 1.0
                    if (p.h[t] > 0) w += 4.0 else w += 0.2
                    if (amt == p.h[f]) w += 2.0
                    if (amt < run) w *= 0.4
                    if (p.h[t] > 0 && p.h[t] + amt == p.cap) w += 6.0
                    buf[cnt] = m
                    weights[cnt] = w
                    total += w
                    cnt++
                }
                if (cnt == 0) break
                var r = rng.nextDouble() * total
                var pick = cnt - 1
                for (k in 0 until cnt) { r -= weights[k]; if (r <= 0) { pick = k; break } }
                val m = buf[pick]
                val f = SortPos.from(m); val t = SortPos.to(m)
                p.apply(f, t, p.amount(f, t))
                lastF = f; lastT = t
                if (!seen.add(p.hash())) { repeats++; if (repeats > 12) break }
            }
            if (!ok) fails++
        }
        return fails.toDouble() / playouts
    }
}
