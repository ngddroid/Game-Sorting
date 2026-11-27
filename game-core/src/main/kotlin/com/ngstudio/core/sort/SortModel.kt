package com.ngstudio.core.sort

import com.ngstudio.core.World
import com.ngstudio.core.mix64
import kotlin.math.min

enum class SortKind { WATER, BIRD, NUT;
    val world: World get() = when (this) { WATER -> World.WATER; BIRD -> World.BIRD; NUT -> World.NUT }
    companion object {
        fun of(w: World): SortKind = when (w) {
            World.WATER -> WATER; World.BIRD -> BIRD; World.NUT -> NUT
            else -> error("$w is not a sort world")
        }
    }
}

/**
 * A piece (liquid layer / bird / nut) encoded in an Int:
 * bits 0-3 color (0..13), bit 4 hidden ("?"), bits 5-6 sleep threshold (birds; 0 = awake).
 */
object Piece {
    const val MAX_COLORS = 14
    fun color(code: Int) = code and 15
    fun hidden(code: Int) = (code shr 4) and 1 == 1
    fun sleep(code: Int) = (code shr 5) and 3
    fun make(color: Int, hidden: Boolean = false, sleep: Int = 0) =
        color or (if (hidden) 16 else 0) or (sleep shl 5)
    /** The part of the code that matters for the rules (color + sleep). */
    fun rules(code: Int) = code and 0x6F
}

/** Container locks. */
object Locks {
    const val NONE = 0
    /** Unlocks when a given color has been completed somewhere (ice cap / padlock). */
    const val COLOR = 1
    /** Unlocks after N flocks have flown away (vine-wrapped branch). */
    const val FLOCK = 2
    /** Spare container that only opens when the player uses the "+1" booster. */
    const val BOOSTER = 3
    fun make(type: Int, value: Int) = (type shl 8) or value
    fun type(l: Int) = l ushr 8
    fun value(l: Int) = l and 0xFF
}

class SortLevel(
    val kind: SortKind,
    val capacity: Int,
    /** Per container, piece codes bottom -> top. */
    val tubes: List<IntArray>,
    val locks: IntArray,
    val par: Int,
    val score: Float,
) {
    val tubeCount: Int get() = tubes.size

    val colors: IntArray by lazy {
        tubes.flatMap { t -> t.map { Piece.color(it) } }.distinct().sorted().toIntArray()
    }
    val pieceCount: Int get() = tubes.sumOf { it.size }
    val hasHidden: Boolean get() = tubes.any { t -> t.any { Piece.hidden(it) } }
    val hasSleep: Boolean get() = tubes.any { t -> t.any { Piece.sleep(it) > 0 } }
    val hasColorLock: Boolean get() = locks.any { Locks.type(it) == Locks.COLOR }
    val hasFlockLock: Boolean get() = locks.any { Locks.type(it) == Locks.FLOCK }

    fun toPos(): SortPos {
        val p = SortPos(kind, capacity, tubes.size, locks.copyOf())
        for (i in tubes.indices) {
            val t = tubes[i]
            for (k in t.indices) p.cells[i * capacity + k] = Piece.rules(t[k])
            p.h[i] = t.size
        }
        return p
    }

    fun withParScore(par: Int, score: Float) = SortLevel(kind, capacity, tubes, locks, par, score)
}

/**
 * Mutable rules state used by the game, the solvers and the simulated players.
 * Cells hold rule codes (color | sleep << 5).
 */
class SortPos(val kind: SortKind, val cap: Int, val n: Int, val lockSpec: IntArray) {
    val cells = IntArray(n * cap)
    val h = IntArray(n)
    var completed = 0
    var flocks = 0
    /** 1 when the booster spare container has been opened. */
    var extra = 0

    fun copy(): SortPos {
        val p = SortPos(kind, cap, n, lockSpec)
        p.copyFrom(this)
        return p
    }

    fun copyFrom(o: SortPos) {
        System.arraycopy(o.cells, 0, cells, 0, cells.size)
        System.arraycopy(o.h, 0, h, 0, n)
        completed = o.completed
        flocks = o.flocks
        extra = o.extra
    }

    fun code(i: Int, k: Int) = cells[i * cap + k]
    fun top(i: Int) = cells[i * cap + h[i] - 1]
    fun topColor(i: Int) = cells[i * cap + h[i] - 1] and 15

    fun isLocked(i: Int): Boolean {
        val l = lockSpec[i]
        if (l == 0) return false
        return when (Locks.type(l)) {
            Locks.COLOR -> (completed and (1 shl Locks.value(l))) == 0
            Locks.FLOCK -> flocks < Locks.value(l)
            Locks.BOOSTER -> extra == 0
            else -> false
        }
    }

    fun isAwake(code: Int) = Piece.sleep(code) <= flocks

    /** Number of top pieces that would move together. */
    fun runLength(i: Int): Int {
        val hh = h[i]
        if (hh == 0) return 0
        val base = i * cap
        val top = cells[base + hh - 1]
        if (!isAwake(top)) return 0
        val c = top and 15
        var k = hh - 1
        var run = 0
        while (k >= 0) {
            val u = cells[base + k]
            if ((u and 15) != c || !isAwake(u)) break
            run++
            k--
        }
        return run
    }

    fun uniformFull(i: Int): Boolean {
        if (h[i] != cap) return false
        val base = i * cap
        val c = cells[base] and 15
        for (k in 1 until cap) if ((cells[base + k] and 15) != c) return false
        return true
    }

    /** How many pieces a move f -> t would carry (0 = illegal). */
    fun amount(f: Int, t: Int): Int {
        if (f == t || h[f] == 0) return 0
        if (isLocked(f) || isLocked(t)) return 0
        val space = cap - h[t]
        if (space <= 0) return 0
        if (kind != SortKind.BIRD && uniformFull(f)) return 0
        val run = runLength(f)
        if (run == 0) return 0
        if (h[t] > 0 && topColor(t) != topColor(f)) return 0
        return min(run, space)
    }

    /** Applies a legal move. Returns flags: [FLAG_COMPLETED], [FLAG_FLEW]. */
    fun apply(f: Int, t: Int, amt: Int): Int {
        val fb = f * cap
        val tb = t * cap
        for (k in 0 until amt) {
            cells[tb + h[t]] = cells[fb + h[f] - 1]
            h[t]++
            h[f]--
        }
        var flags = 0
        if (h[t] == cap && uniformFull(t)) {
            val c = cells[tb] and 15
            completed = completed or (1 shl c)
            flags = FLAG_COMPLETED
            if (kind == SortKind.BIRD) {
                h[t] = 0
                flocks++
                flags = flags or FLAG_FLEW
            }
        }
        return flags
    }

    fun isWon(): Boolean {
        for (i in 0 until n) {
            if (h[i] == 0) continue
            if (kind == SortKind.BIRD) return false
            if (!uniformFull(i)) return false
        }
        return true
    }

    /** Canonical hash: containers are interchangeable (unless locked). */
    fun hash(): Long {
        var sum = 0L
        for (i in 0 until n) {
            var x = if (isLocked(i)) lockSpec[i].toLong() * 7919L + 1L else 0L
            val base = i * cap
            for (k in 0 until h[i]) {
                var u = cells[base + k]
                if (isAwake(u)) u = u and 15
                x = x * 31L + (u + 1)
            }
            x = x * 37L + h[i]
            sum += mix64(x)
        }
        return mix64(sum + completed.toLong() * -7046029254386353131L + flocks.toLong() * 1000003L + extra * 77L)
    }

    /** Lower bound style estimate: color segments minus colors present. */
    fun heuristic(): Int {
        var seg = 0
        var mask = 0
        for (i in 0 until n) {
            val hh = h[i]
            if (hh == 0) continue
            val base = i * cap
            var prev = -1
            for (k in 0 until hh) {
                val c = cells[base + k] and 15
                if (c != prev) { seg++; prev = c }
                mask = mask or (1 shl c)
            }
        }
        return seg - Integer.bitCount(mask)
    }

    /**
     * Writes legal moves (packed f * 32 + t) into [out]; returns count.
     * With [prune] = true, symmetric / pointless moves are skipped (safe for solving).
     */
    fun moves(out: IntArray, prune: Boolean): Int {
        var cnt = 0
        for (f in 0 until n) {
            if (h[f] == 0 || isLocked(f)) continue
            if (kind != SortKind.BIRD && uniformFull(f)) continue
            val run = runLength(f)
            if (run == 0) continue
            val c = topColor(f)
            val wholeUniform = run == h[f]
            var emptyTried = false
            for (t in 0 until n) {
                if (t == f || isLocked(t)) continue
                if (h[t] == 0) {
                    if (prune) {
                        if (wholeUniform || emptyTried) continue
                        emptyTried = true
                    }
                } else {
                    if (h[t] >= cap || topColor(t) != c) continue
                }
                out[cnt++] = f * 32 + t
            }
        }
        return cnt
    }

    /** Moves for a human: no pruning, but excludes illegal ones. */
    fun legalMoveCount(): Int {
        var c = 0
        for (f in 0 until n) for (t in 0 until n) if (amount(f, t) > 0) c++
        return c
    }

    fun pack(): ByteArray {
        val b = ByteArray(n + n * cap + 4)
        for (i in 0 until n) b[i] = h[i].toByte()
        for (i in 0 until n * cap) b[n + i] = cells[i].toByte()
        b[n + n * cap] = (completed and 0xFF).toByte()
        b[n + n * cap + 1] = ((completed ushr 8) and 0xFF).toByte()
        b[n + n * cap + 2] = flocks.toByte()
        b[n + n * cap + 3] = extra.toByte()
        return b
    }

    fun unpack(b: ByteArray) {
        for (i in 0 until n) h[i] = b[i].toInt()
        for (i in 0 until n * cap) cells[i] = b[n + i].toInt()
        completed = (b[n + n * cap].toInt() and 0xFF) or ((b[n + n * cap + 1].toInt() and 0xFF) shl 8)
        flocks = b[n + n * cap + 2].toInt()
        extra = b[n + n * cap + 3].toInt()
    }

    companion object {
        const val FLAG_COMPLETED = 1
        const val FLAG_FLEW = 2
        fun from(m: Int) = m / 32
        fun to(m: Int) = m % 32
    }
}

/** Text codec, one level per line: `W|4|abca,bAcb,-,-|0,0,c1,0|23|41.20` */
object SortCodec {
    fun encode(l: SortLevel): String {
        val k = when (l.kind) { SortKind.WATER -> 'W'; SortKind.BIRD -> 'B'; SortKind.NUT -> 'N' }
        val tubes = l.tubes.joinToString(",") { t ->
            if (t.isEmpty()) "-" else buildString {
                for (u in t) {
                    val ch = 'a' + Piece.color(u)
                    append(if (Piece.hidden(u)) ch.uppercaseChar() else ch)
                    val s = Piece.sleep(u)
                    if (s > 0) append(('0' + s))
                }
            }
        }
        val locks = if (l.locks.all { it == 0 }) "" else l.locks.joinToString(",") { lk ->
            when (Locks.type(lk)) {
                Locks.COLOR -> "c" + Locks.value(lk)
                Locks.FLOCK -> "f" + Locks.value(lk)
                else -> "0"
            }
        }
        return "$k|${l.capacity}|$tubes|$locks|${l.par}|${"%.3f".format(java.util.Locale.US, l.score)}"
    }

    fun decode(line: String): SortLevel {
        val p = line.trim().split('|')
        val kind = when (p[0][0]) { 'W' -> SortKind.WATER; 'B' -> SortKind.BIRD; 'N' -> SortKind.NUT; else -> error("bad kind") }
        val cap = p[1].toInt()
        val tubes = p[2].split(',').map { s ->
            if (s == "-") IntArray(0) else {
                val list = ArrayList<Int>()
                var i = 0
                while (i < s.length) {
                    val ch = s[i]
                    val hidden = ch.isUpperCase()
                    val color = ch.lowercaseChar() - 'a'
                    var sleep = 0
                    if (i + 1 < s.length && s[i + 1].isDigit()) { sleep = s[i + 1] - '0'; i++ }
                    list.add(Piece.make(color, hidden, sleep))
                    i++
                }
                list.toIntArray()
            }
        }
        val locks = IntArray(tubes.size)
        if (p[3].isNotEmpty()) {
            val ls = p[3].split(',')
            for (i in ls.indices) {
                val s = ls[i]
                locks[i] = when (s[0]) {
                    'c' -> Locks.make(Locks.COLOR, s.substring(1).toInt())
                    'f' -> Locks.make(Locks.FLOCK, s.substring(1).toInt())
                    else -> 0
                }
            }
        }
        val par = p.getOrNull(4)?.toIntOrNull() ?: 0
        val score = p.getOrNull(5)?.toFloatOrNull() ?: 0f
        return SortLevel(kind, cap, tubes, locks, par, score)
    }
}
