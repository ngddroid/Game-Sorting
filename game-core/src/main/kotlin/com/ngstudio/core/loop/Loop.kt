package com.ngstudio.core.loop

import com.ngstudio.core.IntList
import com.ngstudio.core.LongHeap
import com.ngstudio.core.LongSet
import com.ngstudio.core.Rng
import com.ngstudio.core.mix64
import com.ngstudio.core.sort.Locks
import com.ngstudio.core.sort.Piece

/**
 * Candy Loop: jars dock around a conveyor belt.
 * Tapping a jar pours its top run of candy onto the belt (if the belt has room).
 * Candies on the belt are delivered automatically, oldest first, to the first jar
 * (in docking order) whose top candy matches and has room; an empty jar takes any candy.
 * Win: every jar holds a single colour, belt empty.
 */
class LoopLevel(
    val capacity: Int,
    val belt: Int,
    /** Piece codes per jar, bottom -> top (Piece encoding: colour + hidden bit). */
    val jars: List<IntArray>,
    /** Locks.COLOR per jar (sealed until that colour completes), Locks.BOOSTER for the spare, or 0. */
    val locks: IntArray,
    val par: Int,
    val score: Float,
) {
    val jarCount get() = jars.size
    val hasHidden get() = jars.any { j -> j.any { Piece.hidden(it) } }
    val hasLock get() = locks.any { Locks.type(it) == Locks.COLOR }
    val colors: IntArray by lazy { jars.flatMap { j -> j.map { Piece.color(it) } }.distinct().sorted().toIntArray() }

    fun toPos(): LoopPos {
        val p = LoopPos(capacity, jars.size, locks.copyOf(), belt)
        for (i in jars.indices) {
            for (k in jars[i].indices) p.cells[i * capacity + k] = Piece.color(jars[i][k])
            p.h[i] = jars[i].size
        }
        p.refreshCompleted()
        return p
    }

    fun withParScore(par: Int, score: Float) = LoopLevel(capacity, belt, jars, locks, par, score)
}

/** One delivery of candies from the belt into a jar (for animation). */
class Delivery(val jar: Int, val color: Int, val count: Int)

class LoopPos(val cap: Int, val n: Int, val lockSpec: IntArray, var beltCap: Int) {
    val cells = IntArray(n * cap)
    val h = IntArray(n)
    /** Belt queue, oldest first (colours). */
    var queue = IntArray(32)
    var qn = 0
    var completed = 0
    /** 1 when the booster spare has been opened. */
    var extra = 0

    fun copy(): LoopPos {
        val p = LoopPos(cap, n, lockSpec, beltCap)
        p.copyFrom(this)
        return p
    }

    fun copyFrom(o: LoopPos) {
        System.arraycopy(o.cells, 0, cells, 0, cells.size)
        System.arraycopy(o.h, 0, h, 0, n)
        if (queue.size < o.queue.size) queue = IntArray(o.queue.size)
        System.arraycopy(o.queue, 0, queue, 0, o.qn)
        qn = o.qn; completed = o.completed; beltCap = o.beltCap; extra = o.extra
    }

    fun top(i: Int) = cells[i * cap + h[i] - 1]

    fun isLocked(i: Int): Boolean {
        val l = lockSpec[i]
        if (l == 0) return false
        return when (Locks.type(l)) {
            Locks.COLOR -> (completed and (1 shl Locks.value(l))) == 0
            Locks.BOOSTER -> extra == 0
            else -> false
        }
    }

    fun uniformFull(i: Int): Boolean {
        if (h[i] != cap) return false
        val b = i * cap; val c = cells[b]
        for (k in 1 until cap) if (cells[b + k] != c) return false
        return true
    }

    fun runLength(i: Int): Int {
        if (h[i] == 0) return 0
        val b = i * cap; val c = cells[b + h[i] - 1]
        var k = h[i] - 1; var r = 0
        while (k >= 0 && cells[b + k] == c) { r++; k-- }
        return r
    }

    fun refreshCompleted() {
        for (i in 0 until n) if (uniformFull(i)) completed = completed or (1 shl cells[i * cap])
    }

    /** Can jar [i] be tapped right now? */
    fun canRelease(i: Int): Boolean {
        if (h[i] == 0 || isLocked(i) || uniformFull(i)) return false
        return qn + runLength(i) <= beltCap
    }

    /** Pours jar i's top run onto the belt and settles deliveries. Returns the run length (0 = illegal). */
    fun release(i: Int, deliveries: MutableList<Delivery>? = null): Int {
        if (!canRelease(i)) return 0
        val run = runLength(i)
        val c = top(i)
        if (queue.size < qn + run + 1) queue = queue.copyOf(qn + run + 16)
        for (k in 0 until run) queue[qn++] = c
        h[i] -= run
        settle(deliveries)
        return run
    }

    /** Delivers belt candies to jars until nothing more can move. */
    fun settle(deliveries: MutableList<Delivery>? = null) {
        var moved = true
        while (moved) {
            moved = false
            var q = 0
            while (q < qn) {
                val c = queue[q]
                var target = -1
                for (j in 0 until n) {
                    if (isLocked(j) || h[j] == 0 || h[j] >= cap) continue
                    if (top(j) == c) { target = j; break }
                }
                if (target < 0) for (j in 0 until n) { if (!isLocked(j) && h[j] == 0) { target = j; break } }
                if (target < 0) { q++; continue }
                // move every queued unit of colour c that fits (keeps relative order of the rest)
                var count = 0
                var w = 0
                for (r in 0 until qn) {
                    val u = queue[r]
                    if (u == c && h[target] < cap) { cells[target * cap + h[target]] = c; h[target]++; count++ }
                    else queue[w++] = u
                }
                qn = w
                if (count > 0) {
                    deliveries?.add(Delivery(target, c, count))
                    if (uniformFull(target)) completed = completed or (1 shl c)
                    moved = true
                    break
                }
                q++
            }
        }
    }

    fun isWon(): Boolean {
        if (qn > 0) return false
        for (i in 0 until n) if (h[i] != 0 && !uniformFull(i)) return false
        return true
    }

    fun hash(): Long {
        var x = 17L
        for (i in 0 until n) {
            x = x * 1_000_003L + h[i]
            val b = i * cap
            for (k in 0 until h[i]) x = x * 31L + cells[b + k] + 1
            x = mix64(x)
        }
        for (q in 0 until qn) x = x * 131L + queue[q] + 7
        return mix64(x + completed * 92821L + beltCap * 7L + extra)
    }

    fun heuristic(): Int {
        var seg = 0; var mask = 0
        for (i in 0 until n) {
            var prev = -1
            val b = i * cap
            for (k in 0 until h[i]) { val c = cells[b + k]; if (c != prev) { seg++; prev = c }; mask = mask or (1 shl c) }
        }
        for (q in 0 until qn) mask = mask or (1 shl queue[q])
        return seg - Integer.bitCount(mask) + qn
    }
}

/** Player-facing Candy Loop game with ids for animation, mystery reveal and undo. */
class LoopGame(val level: LoopLevel) {
    val cap = level.capacity
    val n = level.jarCount
    val pos = level.toPos()
    private val hidden: Array<BooleanArray> = Array(n) { j -> BooleanArray(cap) { k -> k < level.jars[j].size && Piece.hidden(level.jars[j][k]) } }
    private val history = ArrayList<Pair<LoopPos, Array<BooleanArray>>>()
    val moveLog = ArrayList<Int>()
    var moves = 0; private set
    val undoAvailable get() = history.isNotEmpty()

    init { revealTops() }

    /** Is the piece at (jar, k) still a mystery? */
    fun isHidden(jar: Int, k: Int) = hidden[jar][k]

    private fun revealTops() {
        for (j in 0 until n) {
            val hh = pos.h[j]
            if (hh > 0 && !pos.isLocked(j)) hidden[j][hh - 1] = false
            for (k in hh until cap) hidden[j][k] = false
        }
    }

    class Result(val jar: Int, val color: Int, val count: Int, val deliveries: List<Delivery>, val unlocked: IntArray, val completed: IntArray)

    fun tap(j: Int): Result? {
        if (!pos.canRelease(j)) return null
        history.add(pos.copy() to Array(n) { hidden[it].copyOf() })
        val lockedBefore = BooleanArray(n) { pos.isLocked(it) }
        val doneBefore = BooleanArray(n) { pos.uniformFull(it) }
        val color = pos.top(j)
        val dl = ArrayList<Delivery>()
        val run = pos.release(j, dl)
        moves++
        moveLog.add(j)
        // delivered candies show their colour
        for (d in dl) for (k in 0 until pos.h[d.jar]) if (k >= pos.h[d.jar] - d.count) hidden[d.jar][k] = false
        revealTops()
        val unlocked = (0 until n).filter { lockedBefore[it] && !pos.isLocked(it) }.toIntArray()
        val completed = (0 until n).filter { !doneBefore[it] && pos.uniformFull(it) }.toIntArray()
        return Result(j, color, run, dl, unlocked, completed)
    }

    fun undo(): Boolean {
        if (history.isEmpty()) return false
        val (p, hid) = history.removeAt(history.size - 1)
        pos.copyFrom(p)
        for (j in 0 until n) System.arraycopy(hid[j], 0, hidden[j], 0, cap)
        if (moveLog.isNotEmpty()) moveLog.removeAt(moveLog.size - 1)
        revealTops()
        return true
    }

    fun historyPositions(): List<LoopPos> = history.map { it.first }
    fun rewind(steps: Int) { repeat(steps) { undo() } }

    fun restore(log: List<Int>, movesUsed: Int) {
        for (m in log) if (tap(m) == null) break
        moves = movesUsed.coerceAtLeast(moves)
    }

    fun isWon() = pos.isWon()
}

class LoopResult(val moves: IntArray?, val nodes: Int, val exhausted: Boolean) { val solved get() = moves != null }

object LoopSolver {
    fun dfs(start: LoopPos, maxNodes: Int): LoopResult {
        if (start.isWon()) return LoopResult(IntArray(0), 0, true)
        val seen = LongSet(); seen.add(start.hash())
        val stack = ArrayList<LoopPos>(); val idx = IntList(); val path = IntList()
        stack.add(start); idx.add(0)
        var nodes = 0
        while (stack.isNotEmpty()) {
            val d = stack.size - 1
            val p = stack[d]
            val j = idx.data[d]
            if (j >= p.n) { stack.removeAt(d); idx.size--; if (path.size > 0) path.size--; continue }
            idx.data[d] = j + 1
            if (!p.canRelease(j)) continue
            val c = p.copy(); c.release(j)
            if (c.isWon()) { path.add(j); return LoopResult(path.toArray(), nodes, false) }
            if (!seen.add(c.hash())) continue
            nodes++
            if (nodes >= maxNodes) return LoopResult(null, nodes, false)
            stack.add(c); idx.add(0); path.add(j)
        }
        return LoopResult(null, nodes, true)
    }

    /** Weighted A*; children are queued as (parent, jar) and only built when expanded, so memory stays small. */
    fun best(start: LoopPos, maxNodes: Int, w2: Int = 3): LoopResult {
        if (start.isWon()) return LoopResult(IntArray(0), 0, true)
        val states = ArrayList<LoopPos>(); val parent = IntList(); val mv = IntList(); val g = IntList()
        val qParent = IntList(); val qMove = IntList()
        val heap = LongHeap(); val seen = LongSet()
        val scratch = start.copy()
        seen.add(start.hash())
        fun expand(idx: Int): IntArray? {
            val p = states[idx]
            for (j in 0 until p.n) {
                if (!p.canRelease(j)) continue
                scratch.copyFrom(p); scratch.release(j)
                if (scratch.isWon()) {
                    val out = IntList(); out.add(j); var cur = idx
                    while (parent[cur] >= 0) { out.add(mv[cur]); cur = parent[cur] }
                    val arr = out.toArray(); arr.reverse(); return arr
                }
                if (!seen.add(scratch.hash())) continue
                val qi = qParent.size
                qParent.add(idx); qMove.add(j)
                heap.push(((2L * (g[idx] + 1) + w2.toLong() * scratch.heuristic()) shl 32) or qi.toLong())
            }
            return null
        }
        states.add(start); parent.add(-1); mv.add(-1); g.add(0)
        expand(0)?.let { return LoopResult(it, 1, false) }
        var expanded = 0
        while (!heap.isEmpty()) {
            if (++expanded > maxNodes) return LoopResult(null, expanded, false)
            val qi = (heap.pop() and 0xFFFFFFFFL).toInt()
            val pi = qParent[qi]; val j = qMove[qi]
            val c = states[pi].copy(); c.release(j)
            val ni = states.size
            states.add(c); parent.add(pi); mv.add(j); g.add(g[pi] + 1)
            expand(ni)?.let { return LoopResult(it, expanded, false) }
        }
        return LoopResult(null, expanded, true)
    }

    /** What the game uses for hints, autoplay and dead-end checks. */
    fun hint(start: LoopPos, budget: Int): LoopResult {
        val r = best(start, budget, 3)
        if (r.solved || r.exhausted) return r
        return dfs(start, budget * 4)
    }

    fun replay(start: LoopPos, moves: IntArray): Boolean {
        val p = start.copy()
        for (m in moves) if (p.release(m) == 0) return false
        return p.isWon()
    }
}

object LoopPlayer {
    fun stuckRate(start: LoopPos, playouts: Int, rng: Rng, stepLimit: Int): Double {
        var fails = 0
        val p = start.copy()
        val seen = LongSet(256)
        val w = DoubleArray(64); val opts = IntArray(64)
        repeat(playouts) {
            p.copyFrom(start); seen.clear()
            var ok = false; var steps = 0; var rep = 0
            while (true) {
                if (p.isWon()) { ok = true; break }
                if (steps++ > stepLimit) break
                var cnt = 0; var total = 0.0
                for (j in 0 until p.n) {
                    if (!p.canRelease(j)) continue
                    val c = p.top(j)
                    var weight = 1.0
                    // casual players like pours that have a matching jar waiting
                    for (k in 0 until p.n) if (k != j && p.h[k] in 1 until p.cap && !p.isLocked(k) && p.top(k) == c) { weight += 4.0; break }
                    weight /= (1 + p.qn * 0.15)
                    opts[cnt] = j; w[cnt] = weight; total += weight; cnt++
                }
                if (cnt == 0) break
                var r = rng.nextDouble() * total; var pick = cnt - 1
                for (k in 0 until cnt) { r -= w[k]; if (r <= 0) { pick = k; break } }
                p.release(opts[pick])
                if (!seen.add(p.hash())) { rep++; if (rep > 10) break }
            }
            if (!ok) fails++
        }
        return fails.toDouble() / playouts
    }
}

/** `L|cap|belt|abca,bAcb|0,c1|par|score` */
object LoopCodec {
    fun encode(l: LoopLevel): String {
        val jars = l.jars.joinToString(",") { t -> if (t.isEmpty()) "-" else t.joinToString("") { u -> ('a' + Piece.color(u)).let { if (Piece.hidden(u)) it.uppercaseChar() else it }.toString() } }
        val locks = if (l.locks.all { it == 0 }) "" else l.locks.joinToString(",") { if (Locks.type(it) == Locks.COLOR) "c" + Locks.value(it) else "0" }
        return "L|${l.capacity}|${l.belt}|$jars|$locks|${l.par}|${"%.3f".format(java.util.Locale.US, l.score)}"
    }

    fun decode(line: String): LoopLevel {
        val p = line.trim().split('|')
        val cap = p[1].toInt(); val belt = p[2].toInt()
        val jars = p[3].split(',').map { s -> if (s == "-") IntArray(0) else s.map { ch -> Piece.make(ch.lowercaseChar() - 'a', ch.isUpperCase()) }.toIntArray() }
        val locks = IntArray(jars.size)
        if (p[4].isNotEmpty()) p[4].split(',').forEachIndexed { i, s -> if (s.startsWith("c")) locks[i] = Locks.make(Locks.COLOR, s.substring(1).toInt()) }
        return LoopLevel(cap, belt, jars, locks, p.getOrNull(5)?.toIntOrNull() ?: 0, p.getOrNull(6)?.toFloatOrNull() ?: 0f)
    }
}
