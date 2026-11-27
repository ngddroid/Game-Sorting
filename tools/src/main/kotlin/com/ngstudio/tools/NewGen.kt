package com.ngstudio.tools

import com.ngstudio.core.LongSet
import com.ngstudio.core.Rng
import com.ngstudio.core.goods.GoodsLevel
import com.ngstudio.core.goods.GoodsPlayer
import com.ngstudio.core.goods.GoodsPos
import com.ngstudio.core.goods.GoodsSolver
import com.ngstudio.core.loop.LoopLevel
import com.ngstudio.core.loop.LoopPlayer
import com.ngstudio.core.loop.LoopPos
import com.ngstudio.core.loop.LoopSolver
import com.ngstudio.core.sort.Locks
import com.ngstudio.core.sort.Piece
import kotlin.math.min

/** Candy Loop parameters. */
data class LoopParams(val k: Int, val cap: Int, val belt: Int, val hidden: Int, val locks: Int) {
    fun describe() = "K=$k C=$cap belt=$belt hid=$hidden locks=$locks"
}

/** Lantern Market parameters. */
data class GoodsParams(val shelves: Int, val depth: Int, val empties: Int, val hidden: Int, val locks: Int) {
    fun describe() = "shelves=$shelves depth=$depth empties=$empties hidden=$hidden locks=$locks"
    /** Number of triples: fills roughly 70% of the slots, fewer when [empties] is generous. */
    fun triplesFor() = maxOf(2, ((shelves * 3 * depth - empties) * 0.7 / 3).toInt())
    /** How many distinct goods appear. */
    fun variety() = minOf(GoodsGen.ITEM_TYPES, 3 + shelves + depth)
    /** Reverse "un-move" operations per triple (higher = more shuffled). */
    fun scramble() = 0.6 + (shelves - 4) * 0.12 + (depth - 2) * 0.25 + (4 - empties) * 0.2
}

object NewTiers {
    const val MAX_LOOP_K = 8
    const val MAX_SHELVES = 12

    val loop: List<LoopParams> by lazy {
        var p = LoopParams(3, 4, 10, 0, 0)
        val out = mutableListOf(p)
        for (s in "KBKHBKLBCHKBHLKH") {
            p = when (s) {
                'K' -> p.copy(k = p.k + 1); 'B' -> p.copy(belt = p.belt - 1); 'H' -> p.copy(hidden = p.hidden + 1)
                'L' -> p.copy(locks = p.locks + 1); 'C' -> p.copy(cap = p.cap + 1); else -> p
            }
            out.add(p)
        }
        out
    }

    val goods: List<GoodsParams> by lazy {
        var p = GoodsParams(4, 2, 5, 0, 0)
        val out = mutableListOf(p)
        for (s in "SESDSHSESDLSESDSLSDS") {
            p = when (s) {
                'S' -> p.copy(shelves = minOf(MAX_SHELVES, p.shelves + 1)); 'D' -> p.copy(depth = minOf(5, p.depth + 1)); 'E' -> p.copy(empties = maxOf(1, p.empties - 1))
                'H' -> p.copy(hidden = 1); 'L' -> p.copy(locks = p.locks + 1); else -> p
            }
            out.add(p)
        }
        out
    }
}

object LoopGen {
    private val hiddenProb = doubleArrayOf(0.0, 0.25, 0.4, 0.55, 0.7)

    fun build(p: LoopParams, rng: Rng): LoopLevel? {
        val palette = IntArray(14) { it }; rng.shuffle(palette)
        val units = IntArray(p.k * p.cap) { palette[it / p.cap] }
        rng.shuffle(units)
        val jars = (0 until p.k).map { j -> IntArray(p.cap) { units[j * p.cap + it] } }
        for (j in jars) if (j.all { it == j[0] }) return null
        val locks = IntArray(p.k)
        if (p.locks > 0) {
            val order = (0 until p.k).toMutableList(); rng.shuffle(order)
            val keys = (0 until p.k).map { palette[it] }.toMutableList(); rng.shuffle(keys)
            var placed = 0
            val lockedJars = ArrayList<Int>()
            for (key in keys) {
                if (placed >= p.locks) break
                if (lockedJars.any { jars[it].contains(key) }) continue
                val j = order.firstOrNull { locks[it] == 0 && !jars[it].contains(key) } ?: continue
                if (locks.indices.any { Locks.type(locks[it]) == Locks.COLOR && jars[j].contains(Locks.value(locks[it])) }) continue
                locks[j] = Locks.make(Locks.COLOR, key); lockedJars.add(j); placed++
            }
            if (placed < p.locks) return null
        }
        val hp = hiddenProb[p.hidden]
        val coded = jars.map { j -> IntArray(j.size) { k -> Piece.make(j[k], hp > 0 && k < j.size - 1 && rng.chance(hp)) } }
        return LoopLevel(p.cap, p.belt, coded, locks, 0, 0f)
    }

    fun candidate(p: LoopParams, seed: Long, playouts: Int = 40): Candidate? {
        val rng = Rng(seed)
        val lvl = build(p, rng) ?: return null
        val pos = lvl.toPos()
        if (pos.isWon()) return null
        val d = LoopSolver.dfs(pos, 120_000)
        if (!d.solved) return null
        val stuck = LoopPlayer.stuckRate(pos, playouts, rng, p.k * p.cap * 3)
        val effort = min(1.0, Math.log(d.nodes + 1.0) / Math.log(2.0) / 17.0)
        val raw = 0.55 * stuck + 0.45 * effort + pos.heuristic() / 300.0 + 0.06 * p.hidden + 0.06 * p.locks + (10 - p.belt) * 0.03
        return Candidate("", null, null, raw, stuck, pos.hash(), loop = lvl)
    }

    fun par(l: LoopLevel): Int {
        val pos = l.toPos()
        var r = LoopSolver.best(pos, 200_000, 3)
        if (!r.solved) r = LoopSolver.dfs(pos, 400_000)
        val m = checkNotNull(r.moves) { "loop level must be solvable" }
        check(LoopSolver.replay(pos, m))
        return m.size
    }

    /** Every reachable position can still be won. */
    fun deadEndFree(start: LoopPos, limit: Int = 200_000): Boolean {
        val index = HashMap<Long, Int>(); val states = ArrayList<LoopPos>(); val succ = ArrayList<IntArray>()
        index[start.hash()] = 0; states.add(start)
        var qi = 0
        while (qi < states.size) {
            val p = states[qi]; val list = ArrayList<Int>()
            if (!p.isWon()) for (j in 0 until p.n) {
                if (!p.canRelease(j)) continue
                val c = p.copy(); c.release(j)
                val h = c.hash()
                var id = index[h]
                if (id == null) { id = states.size; if (id > limit) return false; index[h] = id; states.add(c) }
                if (id != qi) list.add(id)
            }
            succ.add(list.toIntArray()); qi++
        }
        val good = BooleanArray(states.size) { states[it].isWon() }
        var changed = true
        while (changed) { changed = false; for (i in states.indices) if (!good[i] && succ[i].any { good[it] }) { good[i] = true; changed = true } }
        return good.all { it }
    }
}

object GoodsGen {
    const val ITEM_TYPES = 24

    /** A generated market level plus a known winning move list (a, slotA, b, slotB). */
    class Built(val level: GoodsLevel, val solution: List<IntArray>)

    /**
     * Reverse construction: start from an empty market and apply the inverse of
     * "move" and "match", so the reversed op list is a guaranteed solution.
     */
    fun build(p: GoodsParams, rng: Rng, triples: Int = p.triplesFor(), variety: Int = p.variety(), scramble: Double = p.scramble()): Built? {
        val s = p.shelves; val maxBack = p.depth - 1
        val front = Array(s) { IntArray(3) { -1 } }
        val backs = Array(s) { ArrayList<IntArray>() }   // pushed layers; last pushed = first behind the front
        val frozen = BooleanArray(s)
        val ops = ArrayList<IntArray>()                   // forward moves, in reverse order
        val types = IntArray(ITEM_TYPES) { it }; rng.shuffle(types)
        val v = variety.coerceIn(2, ITEM_TYPES)
        fun empties(c: Int) = front[c].count { it < 0 }
        fun count(c: Int) = 3 - empties(c)
        var made = 0
        var lockShelf = -1; var lockAt = 0
        if (p.locks > 0 && s >= 5) lockAt = 2 + rng.nextInt(1 + p.locks)
        var guard = 0
        while (made < triples && guard++ < triples * 60) {
            // freeze a shelf for the first [lockAt] forward matches
            if (lockAt > 0 && lockShelf < 0 && made == triples - lockAt) {
                val cands = (0 until s).filter { count(it) > 0 }
                if (cands.isNotEmpty()) { lockShelf = cands[rng.nextInt(cands.size)]; frozen[lockShelf] = true }
            }
            val doMove = made > 0 && rng.nextDouble() < scramble / (1.0 + scramble)
            if (doMove) {
                // un-move: item x at (b, sb) goes back to an empty slot (a, sa); forward = a,sa -> b,sb
                val srcs = ArrayList<Int>()
                for (b in 0 until s) if (!frozen[b]) for (k in 0 until 3) if (front[b][k] >= 0 && !(count(b) == 1 && backs[b].isNotEmpty())) srcs.add(b * 3 + k)
                if (srcs.isEmpty()) continue
                val src = srcs[rng.nextInt(srcs.size)]
                val b = src / 3; val sb = src % 3
                val dsts = ArrayList<Int>()
                for (a in 0 until s) if (a != b && !frozen[a] && !(count(a) == 0 && backs[a].isNotEmpty())) for (k in 0 until 3) if (front[a][k] < 0) dsts.add(a * 3 + k)
                if (dsts.isEmpty()) continue
                val dst = dsts[rng.nextInt(dsts.size)]
                val a = dst / 3; val sa = dst % 3
                val x = front[b][sb]
                // forward state of b after the move must not be a ready triple
                if (count(b) == 3 && front[b][0] == front[b][1] && front[b][1] == front[b][2]) continue
                front[a][sa] = x; front[b][sb] = -1
                // the source front in the forward state (a) must not be a triple either
                if (count(a) == 3 && front[a][0] == front[a][1] && front[a][1] == front[a][2]) { front[b][sb] = x; front[a][sa] = -1; continue }
                ops.add(intArrayOf(a, sa, b, sb))
            } else {
                // un-match: needs a shelf b with an empty front (push its front back if possible) and a slot elsewhere
                var bs = (0 until s).filter { !frozen[it] && count(it) == 0 && backs[it].isEmpty() }
                var pushed = -1
                if (bs.isEmpty()) {
                    val canPush = (0 until s).filter { !frozen[it] && count(it) > 0 && backs[it].size < maxBack }
                    if (canPush.isEmpty()) break
                    pushed = canPush[rng.nextInt(canPush.size)]
                    bs = listOf(pushed)
                }
                val b = bs[rng.nextInt(bs.size)]
                val as_ = ArrayList<Int>()
                for (a in 0 until s) if (a != b && !frozen[a] && !(count(a) == 0 && backs[a].isNotEmpty())) for (k in 0 until 3) if (front[a][k] < 0) as_.add(a * 3 + k)
                if (as_.isEmpty()) continue
                if (pushed >= 0) { backs[pushed].add(front[pushed].copyOf()); for (k in 0 until 3) front[pushed][k] = -1 }
                val t = types[rng.nextInt(v)]
                val dst = as_[rng.nextInt(as_.size)]
                val a = dst / 3; val sa = dst % 3
                val slots = mutableListOf(0, 1, 2); rng.shuffle(slots)
                front[b][slots[0]] = t; front[b][slots[1]] = t
                front[a][sa] = t
                if (count(a) == 3 && front[a][0] == front[a][1] && front[a][1] == front[a][2]) {
                    // undo: would leave a ready triple in a
                    front[b][slots[0]] = -1; front[b][slots[1]] = -1; front[a][sa] = -1
                    if (pushed >= 0) { val l = backs[pushed].removeAt(backs[pushed].size - 1); for (k in 0 until 3) front[pushed][k] = l[k] }
                    continue
                }
                ops.add(intArrayOf(a, sa, b, slots[2]))
                made++
            }
        }
        if (made < triples) return null
        for (c in 0 until s) {
            if (count(c) == 0 && backs[c].isNotEmpty()) return null
            if (count(c) == 3 && front[c][0] == front[c][1] && front[c][1] == front[c][2]) return null
        }
        if ((0 until s).sumOf { empties(it) } < 1) return null
        val shelves = (0 until s).map { c -> listOf(front[c].copyOf()) + backs[c].reversed().map { it.copyOf() } }
        val locks = IntArray(s)
        if (lockShelf >= 0) locks[lockShelf] = lockAt
        val level = GoodsLevel(shelves, locks, p.hidden > 0, 0, 0f)
        val sol = ops.reversed()
        if (!replay(level, sol)) return null
        return Built(level, sol)
    }

    fun replay(level: GoodsLevel, sol: List<IntArray>): Boolean {
        val pos = level.toPos()
        for (m in sol) {
            if (!pos.canMove(m[0], m[1], m[2])) return false
            pos.move(m[0], m[1], m[2], m[3])
        }
        return pos.isWon()
    }

    fun encodeSolution(sol: List<IntArray>) = sol.joinToString(",") { "${it[0]}.${it[1]}.${it[2]}.${it[3]}" }
    fun decodeSolution(s: String): List<IntArray> = if (s.isEmpty()) emptyList() else s.split(',').map { m -> m.split('.').map { it.toInt() }.toIntArray() }

    fun candidate(p: GoodsParams, seed: Long, playouts: Int = 32): Candidate? {
        val rng = Rng(seed)
        val built = build(p, rng) ?: return null
        val lvl = built.level
        val stuck = GoodsPlayer.stuckRate(lvl, playouts, rng, lvl.itemCount * 3)
        val free = lvl.shelves.sumOf { s -> s[0].count { it < 0 } }
        val raw = 0.6 * stuck + lvl.itemCount / 300.0 + built.solution.size / 400.0 + 0.06 * p.hidden + 0.05 * p.locks + (6 - minOf(6, free)) * 0.03
        return Candidate("", null, null, raw, stuck, lvl.toPos().hash() xor (lvl.itemCount * 7919L), goods = lvl, goodsSolution = built.solution)
    }

    /** Tutorial safety for the market: 80 simulated casual players must all win. */
    fun tutorialSafe(level: GoodsLevel): Boolean = GoodsPlayer.stuckRate(level, 80, Rng(level.itemCount * 31L + level.shelfCount), level.itemCount * 4) == 0.0
}

/** Levels 1-10 for the two new worlds (dead-end-free, gently rising). */
object NewTutorials {
    fun loop(log: (String) -> Unit): List<LoopLevel> {
        val out = ArrayList<LoopLevel>()
        val rng = Rng(55)
        // L1: one tap wins.
        out.add(LoopLevel(4, 10, listOf(intArrayOf(0, 0, 0, 1), intArrayOf(1, 1, 1, 0)).map { j -> j.map { Piece.make(it) }.toIntArray() }, IntArray(2), 2, 0.1f))
        val specs = listOf(2 to 2, 2 to 3, 3 to 3, 3 to 4, 3 to 5, 3 to 5, 4 to 6, 4 to 7, 4 to 8) // (k, targetPar)
        for ((i, sp) in specs.withIndex()) {
            val (k, target) = sp
            var best: LoopLevel? = null; var bestErr = Int.MAX_VALUE
            var tries = 0
            while (tries++ < 4000 && bestErr > 0) {
                val units = IntArray(k * 4) { it / 4 }
                // near-sorted: a few swaps
                val swaps = 1 + i / 2
                repeat(swaps) { val a = rng.nextInt(units.size); val b = rng.nextInt(units.size); val t = units[a]; units[a] = units[b]; units[b] = t }
                val palette = intArrayOf(0, 1, 2, 3, 4)
                val jars = (0 until k).map { j -> IntArray(4) { Piece.make(palette[units[j * 4 + it]]) } }
                if (jars.any { j -> j.all { it == j[0] } }) continue
                val lvl = LoopLevel(4, 10, jars, IntArray(k), 0, 0f)
                val pos = lvl.toPos()
                val r = LoopSolver.best(pos, 50_000, 2)
                if (!r.solved) continue
                val par = r.moves!!.size
                val err = kotlin.math.abs(par - target)
                if (err >= bestErr || !LoopGen.deadEndFree(pos)) continue
                best = LoopLevel(4, 10, jars, IntArray(k), par, 0.1f * (i + 2)); bestErr = err
            }
            out.add(checkNotNull(best) { "no loop tutorial ${i + 2}" })
            log("  loop L${i + 2}: K=$k par=${best.par} (target $target)")
        }
        return out
    }

    /** Known solutions for the market tutorials (index = level - 1). */
    val bestSol = HashMap<Int, List<IntArray>>()

    fun goods(log: (String) -> Unit): List<GoodsLevel> {
        val out = ArrayList<GoodsLevel>()
        bestSol[0] = listOf(intArrayOf(1, 0, 0, 2))
        val usedKeys = HashSet<Long>()
        // L1: one move.
        out.add(GoodsLevel(listOf(listOf(intArrayOf(0, 0, -1)), listOf(intArrayOf(0, -1, -1))), IntArray(2), false, 1, 0.1f))
        val rng = Rng(66)
        // (shelves, depth, empties, targetPar)
        val specs = listOf(Quad(3, 1, 3, 3), Quad(3, 1, 3, 4), Quad(3, 2, 3, 5), Quad(4, 2, 5, 6), Quad(4, 2, 5, 7), Quad(4, 2, 5, 8), Quad(4, 2, 4, 9), Quad(4, 2, 4, 10), Quad(5, 2, 5, 11))
        for ((i, sp) in specs.withIndex()) {
            var best: GoodsLevel? = null; var bestErr = Int.MAX_VALUE
            var tries = 0
            while (tries++ < 3000 && bestErr > 0) {
                val built = GoodsGen.build(GoodsParams(sp.a, sp.b, sp.c, 0, 0), rng, triples = 2 + i / 2, variety = 2 + i / 2, scramble = 0.3 + i * 0.12) ?: continue
                val lvl = built.level
                val par = built.solution.size
                val err = kotlin.math.abs(par - sp.d)
                val key = lvl.toPos().hash()
                if (err >= bestErr || key in usedKeys || out.any { it.toPos().hash() == key } || !GoodsGen.tutorialSafe(lvl)) continue
                best = lvl.withParScore(par, 0.1f * (i + 2)); bestErr = err; bestSol[i + 1] = built.solution
            }
            out.add(checkNotNull(best) { "no goods tutorial ${i + 2}" })
            usedKeys.add(best.toPos().hash())
            log("  goods L${i + 2}: shelves=${sp.a} par=${best.par} (target ${sp.d})")
        }
        return out
    }

    data class Quad(val a: Int, val b: Int, val c: Int, val d: Int)
}

@Suppress("unused") private fun keep(s: LongSet) = s

/** Bubble Reef parameters. */
data class ReefParams(val species: Int, val triples: Int, val shells: Int, val tray: Int, val depth: Int, val chaos: Double, val hidden: Int) {
    fun describe() = "S=$species T=$triples shells=$shells tray=$tray depth=$depth chaos=${"%.2f".format(chaos)} hid=$hidden"
}

object ReefTiers {
    const val MAX_TRIPLES = 30
    val list: List<ReefParams> by lazy {
        var p = ReefParams(3, 6, 2, 6, 1, 0.2, 0)
        val out = mutableListOf(p)
        for (c in "TCTDSTCHTSDTRCTSTDCTRSTDCT") {
            p = when (c) {
                'T' -> p.copy(triples = minOf(MAX_TRIPLES, p.triples + 2)); 'C' -> p.copy(chaos = minOf(1.0, p.chaos + 0.15))
                'D' -> p.copy(depth = minOf(4, p.depth + 1)); 'S' -> p.copy(species = minOf(14, p.species + 1))
                'R' -> p.copy(tray = maxOf(4, p.tray - 1)); 'H' -> p.copy(hidden = 1); else -> p
            }
            out.add(p)
        }
        out
    }
}

object ReefGen {
    fun build(p: ReefParams, rng: Rng): com.ngstudio.core.reef.ReefLevel? {
        val pal = IntArray(16) { it }; rng.shuffle(pal)
        val sp = IntArray(p.species) { pal[it] }
        // order list: every species at least once, the rest random, light shuffle
        val orders = IntArray(p.triples) { if (it < p.species) sp[it] else sp[rng.nextInt(p.species)] }
        rng.shuffle(orders)
        // fish sorted by the order that needs them, then perturbed by chaos
        val fish = ArrayList<Pair<Int, Double>>()
        for ((i, s) in orders.withIndex()) repeat(3) { fish.add(s to (i + rng.nextDouble() * p.chaos * p.triples)) }
        fish.sortBy { it.second }
        val total = fish.size
        val spots = ((total / 3.0) / p.depth).let { kotlin.math.ceil(it).toInt() }.coerceIn(3, 12)
        // bubble sizes per (depth, spot): 2..4 fish, summing to total
        val cells = spots * p.depth
        val sizes = IntArray(cells) { 1 }
        var left = total - cells
        if (left < 0) return null
        var guard = 0
        while (left > 0 && guard++ < 10_000) { val i = rng.nextInt(cells); if (sizes[i] < 4) { sizes[i]++; left-- } }
        if (left > 0) return null
        // fill surface layer first (depth 0), then deeper layers
        val bubbles = Array(spots) { Array(p.depth) { IntArray(0) } }
        var f = 0
        for (d in 0 until p.depth) {
            val order = (0 until spots).toMutableList(); rng.shuffle(order)
            for (s in order) {
                val n = sizes[d * spots + s]
                bubbles[s][d] = IntArray(n) { fish[f++].first }
            }
        }
        // shuffle fish inside each bubble
        for (s in 0 until spots) for (d in 0 until p.depth) { val b = bubbles[s][d]; val l = b.toMutableList(); rng.shuffle(l); for (k in b.indices) b[k] = l[k] }
        val spotList = (0 until spots).map { s -> bubbles[s].toList() }
        return com.ngstudio.core.reef.ReefLevel(spotList, orders, p.shells, p.tray, p.hidden > 0, 0, 0f)
    }

    fun candidate(p: ReefParams, seed: Long, playouts: Int = 40): Candidate? {
        val rng = Rng(seed)
        val lvl = build(p, rng) ?: return null
        val pos = lvl.toPos()
        if (pos.isWon()) return null
        val r = com.ngstudio.core.reef.ReefSolver.solve(pos, 40_000)
        if (!r.solved) return null
        val stuck = com.ngstudio.core.reef.ReefPlayer.stuckRate(lvl, 60, rng)
        val effort = min(1.0, Math.log(r.nodes + 1.0) / Math.log(2.0) / 14.0)
        // how many fish the solution has to park in the tray, and how high the tray gets (continuous tie-breakers)
        val sim = lvl.toPos(); var trayMoves = 0; var peak = 0; var area = 0
        for (m in r.moves!!) { val e = sim.tap(com.ngstudio.core.reef.ReefPos.spot(m), com.ngstudio.core.reef.ReefPos.fish(m)); if (e != null && e.toTray) trayMoves++; peak = maxOf(peak, sim.trayN); area += sim.trayN }
        // share of surface fish that the first requests can use right away (fewer = harder to read)
        val first = lvl.orders.take(lvl.shells).toSet()
        var surface = 0; var useful = 0
        for (spot in lvl.spots) for (f in spot[0]) { surface++; if (f in first) useful++ }
        val usefulFrac = if (surface == 0) 1.0 else useful.toDouble() / surface
        val tie = ((pos.hash() ushr 1) % 1000) / 1_000_000.0
        val raw = 0.6 * stuck + 0.4 * effort + lvl.fishCount / 400.0 + 0.05 * p.hidden + (6 - p.tray) * 0.06 + p.chaos * 0.1 +
            trayMoves * 0.012 + peak * 0.02 + area * 0.002 + (1 - usefulFrac) * 0.15 + tie
        return Candidate("", null, null, raw, stuck, pos.hash() xor (lvl.fishCount * 1_000_003L), reef = lvl)
    }

    fun par(l: com.ngstudio.core.reef.ReefLevel): Int {
        val r = com.ngstudio.core.reef.ReefSolver.solve(l.toPos(), 200_000)
        val m = checkNotNull(r.moves) { "reef level must be solvable" }
        check(com.ngstudio.core.reef.ReefSolver.replay(l, m))
        return m.size
    }

    fun tutorialSafe(l: com.ngstudio.core.reef.ReefLevel) = com.ngstudio.core.reef.ReefPlayer.stuckRate(l, 80, Rng(l.fishCount * 17L)) == 0.0

    fun tutorials(log: (String) -> Unit): List<com.ngstudio.core.reef.ReefLevel> {
        val rng = Rng(77)
        // (species, triples, depth)
        val specs = listOf(Triple(1, 1, 1), Triple(2, 2, 1), Triple(2, 3, 1), Triple(3, 3, 1), Triple(3, 4, 1), Triple(3, 5, 1), Triple(4, 5, 1), Triple(4, 6, 1), Triple(4, 7, 1), Triple(5, 8, 1))
        val out = ArrayList<com.ngstudio.core.reef.ReefLevel>()
        for ((i, s) in specs.withIndex()) {
            var found: com.ngstudio.core.reef.ReefLevel? = null
            var tries = 0
            while (found == null && tries++ < 3000) {
                val l = build(ReefParams(s.first, s.second, 2, 6, s.third, 0.1, 0), rng) ?: continue
                if (!com.ngstudio.core.reef.ReefSolver.solve(l.toPos(), 20_000).solved || !tutorialSafe(l)) continue
                found = l.withParScore(par(l), 0.1f * (i + 1))
            }
            out.add(checkNotNull(found) { "no reef tutorial ${i + 1}" })
            log("  reef L${i + 1}: fish=${found.fishCount} par=${found.par}")
        }
        return out
    }
}
