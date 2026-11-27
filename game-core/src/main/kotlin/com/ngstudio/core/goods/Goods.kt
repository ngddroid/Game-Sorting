package com.ngstudio.core.goods

import com.ngstudio.core.IntList
import com.ngstudio.core.LongHeap
import com.ngstudio.core.LongSet
import com.ngstudio.core.Rng
import com.ngstudio.core.mix64

/**
 * Lantern Market: cubbies with 3 front slots and layers of stock behind.
 * Move any front item into an empty front slot of another cubby.
 * Three identical items in one cubby's front pop; when a front is empty the next layer slides forward.
 * Padlocked cubbies open after a number of matches. Win: everything cleared.
 */
class GoodsLevel(
    /** Per cubby: layers front -> back, each 3 slots (item type or -1). */
    val shelves: List<List<IntArray>>,
    /** Matches needed to open each cubby (0 = open). A value of 255 marks the booster spare. */
    val locks: IntArray,
    /** Back layers are hidden ("?") until they slide forward. */
    val hiddenBack: Boolean,
    val par: Int,
    val score: Float,
) {
    val shelfCount get() = shelves.size
    val itemCount get() = shelves.sumOf { s -> s.sumOf { l -> l.count { it >= 0 } } }
    val types: IntArray by lazy { shelves.flatMap { s -> s.flatMap { l -> l.filter { it >= 0 } } }.distinct().sorted().toIntArray() }
    val maxLayers get() = shelves.maxOf { it.size }
    val hasLock get() = locks.any { it in 1..254 }

    fun toPos(): GoodsPos {
        val p = GoodsPos(this)
        for (s in shelves.indices) System.arraycopy(shelves[s][0], 0, p.front, s * 3, 3)
        return p
    }

    fun withParScore(par: Int, score: Float) = GoodsLevel(shelves, locks, hiddenBack, par, score)

    companion object { const val SPARE = 255 }
}

class GoodsPos(val level: GoodsLevel) {
    val n = level.shelfCount
    val front = IntArray(n * 3) { -1 }
    val layer = IntArray(n)
    var matches = 0
    var extra = 0

    fun copy(): GoodsPos { val p = GoodsPos(level); p.copyFrom(this); return p }
    fun copyFrom(o: GoodsPos) {
        System.arraycopy(o.front, 0, front, 0, front.size); System.arraycopy(o.layer, 0, layer, 0, n)
        matches = o.matches; extra = o.extra
    }

    fun isLocked(s: Int): Boolean {
        val l = level.locks[s]
        return if (l == GoodsLevel.SPARE) extra == 0 else l > matches
    }

    fun emptySlots(s: Int): Int { var e = 0; for (k in 0 until 3) if (front[s * 3 + k] < 0) e++; return e }
    fun frontCount(s: Int) = 3 - emptySlots(s)
    fun hasMoreLayers(s: Int) = layer[s] + 1 < level.shelves[s].size

    /** Remaining items (front + back layers). */
    fun remaining(): Int {
        var c = 0
        for (s in 0 until n) {
            c += frontCount(s)
            val ls = level.shelves[s]
            for (k in layer[s] + 1 until ls.size) c += ls[k].count { it >= 0 }
        }
        return c
    }

    fun isWon() = remaining() == 0

    /** Is moving one [type] from shelf a into shelf b legal? */
    fun canMove(a: Int, slotA: Int, b: Int): Boolean {
        if (a == b || isLocked(a) || isLocked(b)) return false
        if (front[a * 3 + slotA] < 0) return false
        return emptySlots(b) > 0
    }

    class Step(val matched: Boolean, val advancedA: Boolean, val advancedB: Boolean, val slotB: Int)

    /** Moves the item at (a, slotA) into the first empty slot of b (or [slotB] if given). */
    fun move(a: Int, slotA: Int, b: Int, slotB: Int = -1): Step {
        val t = front[a * 3 + slotA]
        front[a * 3 + slotA] = -1
        var sb = slotB
        if (sb < 0 || front[b * 3 + sb] >= 0) { sb = 0; while (front[b * 3 + sb] >= 0) sb++ }
        front[b * 3 + sb] = t
        var matched = false
        if (front[b * 3] == t && front[b * 3 + 1] == t && front[b * 3 + 2] == t) {
            front[b * 3] = -1; front[b * 3 + 1] = -1; front[b * 3 + 2] = -1
            matches++; matched = true
        }
        val advA = advance(a)
        val advB = advance(b)
        return Step(matched, advA, advB, sb)
    }

    /** Slides the next layer forward while the front is empty. */
    fun advance(s: Int): Boolean {
        var any = false
        while (emptySlots(s) == 3 && hasMoreLayers(s)) {
            layer[s]++
            System.arraycopy(level.shelves[s][layer[s]], 0, front, s * 3, 3)
            any = true
        }
        return any
    }

    fun hash(): Long {
        var x = 23L + matches * 7919L + extra
        var free = 0L
        for (s in 0 until n) {
            val a = front[s * 3]; val b = front[s * 3 + 1]; val c = front[s * 3 + 2]
            // order-free key of the three slots
            val lo = minOf(a, b, c); val hi = maxOf(a, b, c); val mid = a + b + c - lo - hi
            val key = (lo + 2) * 4096L + (mid + 2) * 64L + (hi + 2)
            // cubbies with no stock left are interchangeable (unless they are locked)
            if (!hasMoreLayers(s) && level.locks[s] == 0) free += mix64(key + 99_991L)
            else x = mix64(x * 1_000_003L + key + layer[s] * 1_048_576L + s * 7L)
        }
        return mix64(x + free)
    }

    /** Remaining matches needed (lower bound-ish). */
    fun heuristic(): Int = (remaining() + 2) / 3

    /** Canonical moves (shelf a, slot a, shelf b) packed a*256 + slot*64 + b; skips duplicates of the same type. */
    fun moves(out: IntList) {
        out.clear()
        for (a in 0 until n) {
            if (isLocked(a)) continue
            var seenTypes = 0L
            for (k in 0 until 3) {
                val t = front[a * 3 + k]
                if (t < 0) continue
                val bit = 1L shl (t and 63)
                if (seenTypes and bit != 0L) continue
                seenTypes = seenTypes or bit
                var emptyTried = false
                for (b in 0 until n) {
                    if (b == a || isLocked(b) || emptySlots(b) == 0) continue
                    // all completely empty shelves with no stock behind are interchangeable
                    if (frontCount(b) == 0 && !hasMoreLayers(b)) { if (emptyTried) continue; emptyTried = true }
                    out.add(a * 256 + k * 64 + b)
                }
            }
        }
    }

    companion object {
        fun from(m: Int) = m / 256
        fun slot(m: Int) = (m / 64) % 4
        fun to(m: Int) = m % 64
    }
}

class GoodsResult(val moves: IntArray?, val nodes: Int, val exhausted: Boolean) { val solved get() = moves != null }

object GoodsSolver {
    private fun score(p: GoodsPos, m: Int): Int {
        val a = GoodsPos.from(m); val k = GoodsPos.slot(m); val b = GoodsPos.to(m)
        val t = p.front[a * 3 + k]
        var same = 0
        for (q in 0 until 3) if (p.front[b * 3 + q] == t) same++
        var s = same * 6
        if (same == 2) s += 20
        if (p.frontCount(a) == 1) s += 4  // emptying a front reveals stock
        if (p.frontCount(b) == 0) s -= 2
        return s
    }

    fun dfs(start: GoodsPos, maxNodes: Int): GoodsResult {
        if (start.isWon()) return GoodsResult(IntArray(0), 0, true)
        val seen = LongSet(); seen.add(start.hash())
        val stack = ArrayList<GoodsPos>(); val lists = ArrayList<IntArray>(); val idx = IntList(); val path = IntList()
        val buf = IntList()
        fun push(p: GoodsPos) {
            p.moves(buf)
            val arr = buf.toArray()
            val sc = IntArray(arr.size) { score(p, arr[it]) }
            val order = arr.indices.sortedByDescending { sc[it] }.map { arr[it] }.toIntArray()
            stack.add(p); lists.add(order); idx.add(0)
        }
        push(start)
        var nodes = 0
        while (stack.isNotEmpty()) {
            val d = stack.size - 1
            val i = idx.data[d]
            if (i >= lists[d].size) { stack.removeAt(d); lists.removeAt(d); idx.size--; if (path.size > 0) path.size--; continue }
            idx.data[d] = i + 1
            val m = lists[d][i]
            val c = stack[d].copy()
            c.move(GoodsPos.from(m), GoodsPos.slot(m), GoodsPos.to(m))
            if (c.isWon()) { path.add(m); return GoodsResult(path.toArray(), nodes, false) }
            if (!seen.add(c.hash())) continue
            nodes++
            if (nodes >= maxNodes) return GoodsResult(null, nodes, false)
            path.add(m); push(c)
        }
        return GoodsResult(null, nodes, true)
    }

    /**
     * Weighted A*. Children are kept as (parent, move) pairs and only turned into positions when they are
     * expanded, so memory stays small even with ~400 moves per position on the biggest boards.
     * [maxGen] caps the number of queued children (≈ 24 bytes each).
     */
    fun best(start: GoodsPos, maxNodes: Int, w2: Int = 4, maxGen: Int = 600_000): GoodsResult {
        if (start.isWon()) return GoodsResult(IntArray(0), 0, true)
        // expanded nodes
        val states = ArrayList<GoodsPos>(); val parent = IntList(); val mv = IntList(); val g = IntList()
        // queued children
        val qParent = IntList(); val qMove = IntList()
        val heap = LongHeap(); val seen = LongSet(); val buf = IntList()
        val scratch = start.copy()
        seen.add(start.hash())
        var expanded = 0
        fun expand(idx: Int): IntArray? {
            val p = states[idx]
            p.moves(buf)
            for (q in 0 until buf.size) {
                val m = buf[q]
                scratch.copyFrom(p); scratch.move(from(m), slot(m), to(m))
                if (scratch.isWon()) {
                    val out = IntList(); out.add(m); var cur = idx
                    while (parent[cur] >= 0) { out.add(mv[cur]); cur = parent[cur] }
                    val arr = out.toArray(); arr.reverse(); return arr
                }
                if (!seen.add(scratch.hash())) continue
                val qi = qParent.size
                qParent.add(idx); qMove.add(m)
                heap.push(((2L * (g[idx] + 1) + w2.toLong() * scratch.heuristic()) shl 32) or qi.toLong())
            }
            return null
        }
        states.add(start); parent.add(-1); mv.add(-1); g.add(0)
        expand(0)?.let { return GoodsResult(it, 1, false) }
        while (!heap.isEmpty()) {
            if (++expanded > maxNodes || qParent.size > maxGen) return GoodsResult(null, expanded, false)
            val qi = (heap.pop() and 0xFFFFFFFFL).toInt()
            val pi = qParent[qi]; val m = qMove[qi]
            val c = states[pi].copy(); c.move(from(m), slot(m), to(m))
            val ni = states.size
            states.add(c); parent.add(pi); mv.add(m); g.add(g[pi] + 1)
            expand(ni)?.let { return GoodsResult(it, expanded, false) }
        }
        return GoodsResult(null, expanded, true)
    }

    private fun countIn(p: GoodsPos, s: Int, t: Int): Int { var c = 0; for (z in 0 until 3) if (p.front[s * 3 + z] == t) c++; return c }

    /** Moves a sensible player would consider: pair up, finish a triple, empty a cubby, park on an empty cubby, or clear the odd item next to a pair. */
    fun purposefulMoves(p: GoodsPos, out: IntList) {
        p.moves(out)
        var w = 0
        for (q in 0 until out.size) {
            val m = out[q]
            val a = GoodsPos.from(m); val k = GoodsPos.slot(m); val b = GoodsPos.to(m)
            val t = p.front[a * 3 + k]
            val inB = countIn(p, b, t); val inA = countIn(p, a, t)
            val fa = p.frontCount(a)
            val keep = when {
                inB >= 1 -> !(inA >= 2 && inB < 2)        // pair or triple (but don't split a pair for another pair)
                fa == 1 -> true                            // empties a cubby: reveals stock or frees space
                p.frontCount(b) == 0 -> true               // park on an empty cubby
                else -> {                                  // clear the odd one out next to a pair
                    var pair = false
                    for (z in 0 until 3) { val u = p.front[a * 3 + z]; if (u >= 0 && u != t && countIn(p, a, u) == 2) pair = true }
                    pair
                }
            }
            if (keep) out.data[w++] = m
        }
        out.size = w
    }

    /** Lower is better: items left, minus pairs already formed, plus a penalty when space runs out. */
    fun evaluate(p: GoodsPos): Int {
        var h = 0; var free = 0
        val seenT = IntArray(64)
        for (s in 0 until p.n) {
            if (p.isLocked(s)) continue
            for (z in 0 until 3) { val t = p.front[s * 3 + z]; if (t < 0) free++ else seenT[t]++ }
        }
        for (s in 0 until p.n) {
            if (p.isLocked(s)) continue
            for (z in 0 until 3) {
                val t = p.front[s * 3 + z]
                if (t < 0) continue
                val c = countIn(p, s, t)
                if (c == 2) { h -= 3; if (seenT[t] >= 3) h -= 2 }   // a pair (counted once per item)
            }
        }
        h += p.remaining() * 6
        if (free == 0) h += 400 else if (free == 1) h += 24 else if (free == 2) h += 8
        return h
    }

    /** Greedy best-first search over purposeful moves; very fast on the big late-game boards. */
    fun smart(start: GoodsPos, maxNodes: Int, maxGen: Int = 400_000, pruned: Boolean = true, seed: Long = 0, noise: Int = 0): GoodsResult {
        val rng = Rng(seed)
        if (start.isWon()) return GoodsResult(IntArray(0), 0, true)
        val states = ArrayList<GoodsPos>(); val parent = IntList(); val mv = IntList(); val g = IntList()
        val qParent = IntList(); val qMove = IntList()
        val heap = LongHeap(); val seen = LongSet(); val buf = IntList()
        val scratch = start.copy()
        seen.add(start.hash())
        fun expand(idx: Int): IntArray? {
            val p = states[idx]
            if (pruned) purposefulMoves(p, buf) else p.moves(buf)
            for (q in 0 until buf.size) {
                val m = buf[q]
                scratch.copyFrom(p); scratch.move(from(m), slot(m), to(m))
                if (scratch.isWon()) {
                    val out = IntList(); out.add(m); var cur = idx
                    while (parent[cur] >= 0) { out.add(mv[cur]); cur = parent[cur] }
                    val arr = out.toArray(); arr.reverse(); return arr
                }
                if (!seen.add(scratch.hash())) continue
                val qi = qParent.size
                qParent.add(idx); qMove.add(m)
                val f = (evaluate(scratch) + (if (noise > 0) rng.nextInt(noise) else 0) + 2000_000L) * 4 + (g[idx] + 1)
                heap.push((f shl 32) or qi.toLong())
            }
            return null
        }
        states.add(start); parent.add(-1); mv.add(-1); g.add(0)
        expand(0)?.let { return GoodsResult(it, 1, false) }
        var expanded = 0
        while (!heap.isEmpty()) {
            if (++expanded > maxNodes || qParent.size > maxGen) return GoodsResult(null, expanded, false)
            val qi = (heap.pop() and 0xFFFFFFFFL).toInt()
            val pi = qParent[qi]; val m = qMove[qi]
            val c = states[pi].copy(); c.move(from(m), slot(m), to(m))
            val ni = states.size
            states.add(c); parent.add(pi); mv.add(m); g.add(g[pi] + 1)
            expand(ni)?.let { return GoodsResult(it, expanded, false) }
        }
        return GoodsResult(null, expanded, false)  // pruned search: never a proof
    }

    /**
     * What the game uses for hints, autoplay and dead-end checks: a greedy search over sensible moves,
     * then a few randomised restarts, then a full search (which can also prove a dead end on small boards).
     */
    fun hint(start: GoodsPos, budget: Int): GoodsResult {
        val s = smart(start, budget)
        if (s.solved) return s
        val tries = 6
        for (k in 1..tries) {
            val r = smart(start, budget / tries, maxGen = 300_000, seed = k * 7919L, noise = 20)
            if (r.solved) return r
        }
        val r = best(start, budget, 12, maxGen = 300_000)
        if (r.solved || r.exhausted) return r
        return dfs(start, budget * 4)
    }

    /** Best-looking single move without search (fallback when the budget runs out). */
    fun greedyMove(p: GoodsPos): Int? {
        val buf = IntList(); p.moves(buf)
        var best = -1; var bestS = Int.MIN_VALUE
        for (q in 0 until buf.size) { val s = score(p, buf[q]); if (s > bestS) { bestS = s; best = buf[q] } }
        return if (best < 0) null else best
    }

    private fun from(m: Int) = GoodsPos.from(m)
    private fun slot(m: Int) = GoodsPos.slot(m)
    private fun to(m: Int) = GoodsPos.to(m)

    fun replay(level: GoodsLevel, moves: IntArray): Boolean {
        val p = level.toPos()
        for (m in moves) {
            if (!p.canMove(GoodsPos.from(m), GoodsPos.slot(m), GoodsPos.to(m))) return false
            p.move(GoodsPos.from(m), GoodsPos.slot(m), GoodsPos.to(m))
        }
        return p.isWon()
    }
}

/** Casual player: prefers making pairs/triples, otherwise random tidy-ups. */
object GoodsPlayer {
    fun stuckRate(level: GoodsLevel, playouts: Int, rng: Rng, stepLimit: Int): Double {
        var fails = 0
        val buf = IntList()
        val start = level.toPos()
        val p = start.copy()
        val w = DoubleArray(4096)
        repeat(playouts) {
            p.copyFrom(start)
            var ok = false; var steps = 0
            while (true) {
                if (p.isWon()) { ok = true; break }
                if (steps++ > stepLimit) break
                p.moves(buf)
                if (buf.size == 0) break
                var total = 0.0
                for (q in 0 until buf.size) {
                    val m = buf[q]
                    val a = GoodsPos.from(m); val k = GoodsPos.slot(m); val b = GoodsPos.to(m)
                    val t = p.front[a * 3 + k]
                    var same = 0
                    for (z in 0 until 3) if (p.front[b * 3 + z] == t) same++
                    val weight = when (same) { 2 -> 30.0; 1 -> 5.0; else -> 1.0 }
                    w[q] = weight; total += weight
                }
                var r = rng.nextDouble() * total; var pick = buf.size - 1
                for (q in 0 until buf.size) { r -= w[q]; if (r <= 0) { pick = q; break } }
                val m = buf[pick]
                p.move(GoodsPos.from(m), GoodsPos.slot(m), GoodsPos.to(m))
            }
            if (!ok) fails++
        }
        return fails.toDouble() / playouts
    }
}

/** `G|h|abc/d.e;fgh|0,3|par|score` – shelves ';', layers '/', items a..x, '.' empty, h = hidden back flag. */
object GoodsCodec {
    fun encode(l: GoodsLevel): String {
        val sh = l.shelves.joinToString(";") { s -> s.joinToString("/") { layer -> layer.joinToString("") { if (it < 0) "." else ('a' + it).toString() } } }
        val locks = if (l.locks.all { it == 0 }) "" else l.locks.joinToString(",")
        return "G|${if (l.hiddenBack) 1 else 0}|$sh|$locks|${l.par}|${"%.3f".format(java.util.Locale.US, l.score)}"
    }

    fun decode(line: String): GoodsLevel {
        val p = line.trim().split('|')
        val hidden = p[1] == "1"
        val shelves = p[2].split(';').map { s -> s.split('/').map { layer -> IntArray(3) { k -> layer[k].let { if (it == '.') -1 else it - 'a' } } } }
        val locks = IntArray(shelves.size)
        if (p[3].isNotEmpty()) p[3].split(',').forEachIndexed { i, s -> locks[i] = s.toInt() }
        return GoodsLevel(shelves, locks, hidden, p.getOrNull(4)?.toIntOrNull() ?: 0, p.getOrNull(5)?.toFloatOrNull() ?: 0f)
    }
}

/** Player-facing game with undo. */
class GoodsGame(val level: GoodsLevel) {
    val pos = level.toPos()
    private val history = ArrayList<GoodsPos>()
    val moveLog = ArrayList<Int>()
    var moves = 0; private set
    val undoAvailable get() = history.isNotEmpty()

    fun canMove(a: Int, slot: Int, b: Int) = pos.canMove(a, slot, b)

    fun move(a: Int, slot: Int, b: Int, slotB: Int = -1): GoodsPos.Step? {
        if (!pos.canMove(a, slot, b)) return null
        history.add(pos.copy())
        moves++
        val step = pos.move(a, slot, b, slotB)
        moveLog.add(a * 256 + slot * 64 + b)
        return step
    }

    fun undo(): Boolean {
        if (history.isEmpty()) return false
        pos.copyFrom(history.removeAt(history.size - 1))
        if (moveLog.isNotEmpty()) moveLog.removeAt(moveLog.size - 1)
        return true
    }

    fun historyPositions(): List<GoodsPos> = history
    fun rewind(steps: Int) { repeat(steps) { undo() } }

    fun restore(log: List<Int>, movesUsed: Int) {
        for (m in log) if (move(GoodsPos.from(m), GoodsPos.slot(m), GoodsPos.to(m)) == null) break
        moves = movesUsed.coerceAtLeast(moves)
    }

    fun isWon() = pos.isWon()
}
