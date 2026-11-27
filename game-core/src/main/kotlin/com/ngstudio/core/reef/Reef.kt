package com.ngstudio.core.reef

import com.ngstudio.core.IntList
import com.ngstudio.core.LongSet
import com.ngstudio.core.Rng
import com.ngstudio.core.mix64

/**
 * Bubble Reef: bubbles hold fish; behind each bubble spot more bubbles wait ("deep" layers).
 * Pearl shells at the top each request 3 fish of one species, following a fixed order list.
 * Tap any fish in a surface bubble: it swims into a shell that wants it, otherwise into the tray.
 * A full shell closes and the next request opens; matching fish in the tray jump in automatically.
 * A tap that would overflow the tray is not allowed. Win: every request fulfilled.
 */
class ReefLevel(
    /** Per spot: bubbles front -> back; each bubble is a list of species ids. */
    val spots: List<List<IntArray>>,
    /** Species requested, in order (each request = 3 fish). */
    val orders: IntArray,
    val shells: Int,
    val tray: Int,
    /** Deep bubbles show "?" until they surface. */
    val hiddenDeep: Boolean,
    val par: Int,
    val score: Float,
) {
    val fishCount get() = spots.sumOf { s -> s.sumOf { it.size } }
    val species: IntArray by lazy { orders.distinct().sorted().toIntArray() }
    val maxDepth get() = spots.maxOf { it.size }

    fun toPos(): ReefPos = ReefPos(this).also { it.init() }
    fun withParScore(par: Int, score: Float) = ReefLevel(spots, orders, shells, tray, hiddenDeep, par, score)

    companion object { const val PER_SHELL = 3 }
}

class ReefPos(val level: ReefLevel) {
    val nSpots = level.spots.size
    /** Index of the surfaced bubble per spot (== size when the spot is exhausted). */
    val layer = IntArray(nSpots)
    /** Remaining-fish bitmask per spot for the surfaced bubble (bit k = fish k still there). */
    val mask = IntArray(nSpots)
    /** Shell contents: order index (-1 = empty/closed) and count. */
    val shellOrder = IntArray(level.shells) { -1 }
    val shellCount = IntArray(level.shells)
    var nextOrder = 0
    var tray = IntArray(level.tray); var trayN = 0
    var extraTray = 0
    var done = 0

    fun init() {
        for (s in 0 until nSpots) { layer[s] = 0; mask[s] = fullMask(s, 0) }
        for (k in 0 until level.shells) openShell(k)
    }

    private fun fullMask(s: Int, l: Int): Int = if (l >= level.spots[s].size) 0 else (1 shl level.spots[s][l].size) - 1

    fun copy(): ReefPos {
        val p = ReefPos(level)
        System.arraycopy(layer, 0, p.layer, 0, nSpots); System.arraycopy(mask, 0, p.mask, 0, nSpots)
        System.arraycopy(shellOrder, 0, p.shellOrder, 0, shellOrder.size); System.arraycopy(shellCount, 0, p.shellCount, 0, shellCount.size)
        p.nextOrder = nextOrder; p.tray = tray.copyOf(); p.trayN = trayN; p.extraTray = extraTray; p.done = done
        return p
    }

    fun copyFrom(o: ReefPos) {
        System.arraycopy(o.layer, 0, layer, 0, nSpots); System.arraycopy(o.mask, 0, mask, 0, nSpots)
        System.arraycopy(o.shellOrder, 0, shellOrder, 0, shellOrder.size); System.arraycopy(o.shellCount, 0, shellCount, 0, shellCount.size)
        nextOrder = o.nextOrder; tray = o.tray.copyOf(); trayN = o.trayN; extraTray = o.extraTray; done = o.done
    }

    val trayCap get() = level.tray + extraTray
    fun species(s: Int, k: Int) = level.spots[s][layer[s]][k]
    fun shellSpecies(k: Int) = if (shellOrder[k] < 0) -1 else level.orders[shellOrder[k]]

    /** Shell that accepts [sp] now, or -1. */
    fun shellFor(sp: Int): Int {
        for (k in shellOrder.indices) if (shellOrder[k] >= 0 && level.orders[shellOrder[k]] == sp && shellCount[k] < ReefLevel.PER_SHELL) return k
        return -1
    }

    fun canTap(s: Int, k: Int): Boolean {
        if (layer[s] >= level.spots[s].size || (mask[s] shr k) and 1 == 0) return false
        return shellFor(species(s, k)) >= 0 || trayN < trayCap
    }

    class Effect(val toShell: Int, val toTray: Boolean, val popped: Boolean, val closed: IntArray, val fromTray: IntArray, val fromTraySpecies: IntArray)

    fun tap(s: Int, k: Int): Effect? {
        if (!canTap(s, k)) return null
        val sp = species(s, k)
        mask[s] = mask[s] and (1 shl k).inv()
        var popped = false
        if (mask[s] == 0) { layer[s]++; mask[s] = fullMask(s, layer[s]); popped = true }
        val sh = shellFor(sp)
        val closed = IntList(); val fromTray = IntList(); val fromTraySp = IntList()
        if (sh >= 0) { shellCount[sh]++; settle(closed, fromTray, fromTraySp) }
        else { if (trayN >= tray.size) tray = tray.copyOf(trayN + 2); tray[trayN++] = sp }
        return Effect(sh, sh < 0, popped, closed.toArray(), fromTray.toArray(), fromTraySp.toArray())
    }

    /** Closes full shells, opens new orders and pulls matching fish out of the tray. */
    private fun settle(closed: IntList?, fromTray: IntList?, fromTraySp: IntList?) {
        var changed = true
        while (changed) {
            changed = false
            for (k in shellOrder.indices) {
                if (shellOrder[k] >= 0 && shellCount[k] >= ReefLevel.PER_SHELL) {
                    closed?.add(k); done++
                    openShell(k); changed = true
                }
            }
            // tray fish into shells
            var i = 0
            while (i < trayN) {
                val sh = shellFor(tray[i])
                if (sh >= 0) {
                    shellCount[sh]++
                    fromTray?.add(sh); fromTraySp?.add(tray[i])
                    for (j in i until trayN - 1) tray[j] = tray[j + 1]
                    trayN--; changed = true
                } else i++
            }
        }
    }

    /** Opens the next request in shell [k]; matching tray fish are pulled in by [settle] (so the move reports them). */
    private fun openShell(k: Int) {
        if (nextOrder < level.orders.size) { shellOrder[k] = nextOrder++; shellCount[k] = 0 }
        else { shellOrder[k] = -1; shellCount[k] = 0 }
    }

    fun isWon() = done == level.orders.size

    fun remainingFish(): Int {
        var c = 0
        for (s in 0 until nSpots) {
            if (layer[s] >= level.spots[s].size) continue
            c += Integer.bitCount(mask[s])
            for (l in layer[s] + 1 until level.spots[s].size) c += level.spots[s][l].size
        }
        return c
    }

    fun hash(): Long {
        var x = 1469598103934665603L + nextOrder * 31L + extraTray
        for (s in 0 until nSpots) x = mix64(x * 1_000_003L + layer[s] * 4096L + mask[s])
        for (k in shellOrder.indices) x = mix64(x + (shellOrder[k] + 2) * 97L + shellCount[k])
        // tray as a multiset
        var t = 0L
        for (i in 0 until trayN) t += mix64(tray[i] + 77L)
        return mix64(x + t)
    }

    /** Distinct taps: one per (spot, species) present on the surface. Packed spot*64 + fishIndex. */
    fun moves(out: IntList) {
        out.clear()
        for (s in 0 until nSpots) {
            if (layer[s] >= level.spots[s].size) continue
            var seen = 0L
            val b = level.spots[s][layer[s]]
            for (k in b.indices) {
                if ((mask[s] shr k) and 1 == 0) continue
                val bit = 1L shl b[k]
                if (seen and bit != 0L) continue
                seen = seen or bit
                if (canTap(s, k)) out.add(s * 64 + k)
            }
        }
    }

    companion object { fun spot(m: Int) = m / 64; fun fish(m: Int) = m % 64 }
}

class ReefResult(val moves: IntArray?, val nodes: Int, val exhausted: Boolean) { val solved get() = moves != null }

object ReefSolver {
    /** Moves that feed a shell are always safe to make first; the search only branches on tray moves. */
    fun solve(start: ReefPos, maxNodes: Int): ReefResult {
        if (start.isWon()) return ReefResult(IntArray(0), 0, true)
        val seen = LongSet()
        val path = IntList()
        var nodes = 0
        val buf = IntList()
        fun rec(p: ReefPos): Int { // 1 solved, 0 fail, -1 budget
            // forced feeding
            val cur = p.copy()
            val forced = IntList()
            var progress = true
            while (progress) {
                progress = false
                cur.moves(buf)
                for (q in 0 until buf.size) {
                    val m = buf[q]
                    if (cur.shellFor(cur.species(ReefPos.spot(m), ReefPos.fish(m))) >= 0) {
                        cur.tap(ReefPos.spot(m), ReefPos.fish(m)); forced.add(m); progress = true; break
                    }
                }
            }
            val base = path.size
            for (i in 0 until forced.size) path.add(forced[i])
            if (cur.isWon()) return 1
            if (!seen.add(cur.hash())) { path.size = base; return 0 }
            if (++nodes > maxNodes) return -1
            cur.moves(buf)
            val opts = buf.toArray()
            // prefer species that are requested soonest, then bubbles closest to popping
            val ord = opts.sortedBy { m ->
                val sp = cur.species(ReefPos.spot(m), ReefPos.fish(m))
                var dist = 99
                for (o in cur.nextOrder until cur.level.orders.size) if (cur.level.orders[o] == sp) { dist = o - cur.nextOrder; break }
                dist * 8 + Integer.bitCount(cur.mask[ReefPos.spot(m)])
            }
            for (m in ord) {
                val c = cur.copy()
                if (c.tap(ReefPos.spot(m), ReefPos.fish(m)) == null) continue
                path.add(m)
                val r = rec(c)
                if (r == 1) return 1
                path.size--
                if (r == -1) return -1
            }
            path.size = base
            return 0
        }
        val r = rec(start)
        return when (r) { 1 -> ReefResult(path.toArray(), nodes, false); 0 -> ReefResult(null, nodes, true); else -> ReefResult(null, nodes, false) }
    }

    fun replay(level: ReefLevel, moves: IntArray): Boolean {
        val p = level.toPos()
        for (m in moves) if (p.tap(ReefPos.spot(m), ReefPos.fish(m)) == null) return false
        return p.isWon()
    }
}

object ReefPlayer {
    fun stuckRate(level: ReefLevel, playouts: Int, rng: Rng): Double {
        var fails = 0
        val buf = IntList()
        val w = DoubleArray(512)
        repeat(playouts) {
            val p = level.toPos()
            var ok = false
            var guard = 0
            while (guard++ < 2000) {
                if (p.isWon()) { ok = true; break }
                p.moves(buf)
                if (buf.size == 0) break
                var total = 0.0
                for (q in 0 until buf.size) {
                    val m = buf[q]
                    val sp = p.species(ReefPos.spot(m), ReefPos.fish(m))
                    // casual players mostly feed shells, but also grab fish that "look" useful
                    val weight = if (p.shellFor(sp) >= 0) 25.0 else 1.0
                    w[q] = weight; total += weight
                }
                var r = rng.nextDouble() * total; var pick = buf.size - 1
                for (q in 0 until buf.size) { r -= w[q]; if (r <= 0) { pick = q; break } }
                p.tap(ReefPos.spot(buf[pick]), ReefPos.fish(buf[pick]))
            }
            if (!ok) fails++
        }
        return fails.toDouble() / playouts
    }
}

/** `F|shells|tray|h|ab.cd/ee;fg|orders|par|score` – spots ';', bubbles '/', fish a..t, orders as letters. */
object ReefCodec {
    fun encode(l: ReefLevel): String {
        val spots = l.spots.joinToString(";") { s -> s.joinToString("/") { b -> b.joinToString("") { ('a' + it).toString() } } }
        val orders = l.orders.joinToString("") { ('a' + it).toString() }
        return "F|${l.shells}|${l.tray}|${if (l.hiddenDeep) 1 else 0}|$spots|$orders|${l.par}|${"%.3f".format(java.util.Locale.US, l.score)}"
    }

    fun decode(line: String): ReefLevel {
        val p = line.trim().split('|')
        val spots = p[4].split(';').map { s -> s.split('/').map { b -> b.map { it - 'a' }.toIntArray() } }
        val orders = p[5].map { it - 'a' }.toIntArray()
        return ReefLevel(spots, orders, p[1].toInt(), p[2].toInt(), p[3] == "1", p.getOrNull(6)?.toIntOrNull() ?: 0, p.getOrNull(7)?.toFloatOrNull() ?: 0f)
    }
}

/** Player-facing game with undo. */
class ReefGame(val level: ReefLevel) {
    val pos = level.toPos()
    private val history = ArrayList<ReefPos>()
    val moveLog = ArrayList<Int>()
    var moves = 0; private set
    val undoAvailable get() = history.isNotEmpty()

    fun tap(s: Int, k: Int): ReefPos.Effect? {
        if (!pos.canTap(s, k)) return null
        history.add(pos.copy())
        val e = pos.tap(s, k) ?: return null
        moves++; moveLog.add(s * 64 + k)
        return e
    }

    fun undo(): Boolean {
        if (history.isEmpty()) return false
        pos.copyFrom(history.removeAt(history.size - 1))
        if (moveLog.isNotEmpty()) moveLog.removeAt(moveLog.size - 1)
        return true
    }

    fun historyPositions(): List<ReefPos> = history
    fun rewind(steps: Int) { repeat(steps) { undo() } }
    fun restore(log: List<Int>, movesUsed: Int) {
        for (m in log) if (tap(ReefPos.spot(m), ReefPos.fish(m)) == null) break
        moves = movesUsed.coerceAtLeast(moves)
    }
    fun isWon() = pos.isWon()
    /** No legal tap left (tray full and nothing feeds a shell). */
    fun isStuck(): Boolean { val b = IntList(); pos.moves(b); return b.size == 0 && !pos.isWon() }
}
