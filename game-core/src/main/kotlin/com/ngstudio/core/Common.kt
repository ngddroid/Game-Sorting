package com.ngstudio.core

/** The four puzzle worlds. */
enum class World(val id: String, val code: Char) {
    WATER("water", 'W'),
    BIRD("bird", 'B'),
    NUT("nut", 'N'),
    ROPE("rope", 'R'),
    LOOP("loop", 'L'),
    GOODS("goods", 'G'),
    REEF("reef", 'F');

    companion object {
        fun fromCode(c: Char): World = entries.first { it.code == c }
        fun fromId(id: String): World = entries.first { it.id == id }
    }
}

const val LEVELS_PER_WORLD = 5000

/** Deterministic SplitMix64 random generator (same sequence on JVM and Android). */
class Rng(seed: Long) {
    private var state = seed

    fun nextLong(): Long {
        state += -7046029254386353131L
        var z = state
        z = (z xor (z ushr 30)) * -4658895280553007687L
        z = (z xor (z ushr 27)) * -7723592293110705685L
        return z xor (z ushr 31)
    }

    fun nextInt(bound: Int): Int {
        require(bound > 0)
        return ((nextLong() ushr 1) % bound).toInt()
    }

    fun nextInt(from: Int, until: Int): Int = from + nextInt(until - from)

    fun nextDouble(): Double = (nextLong() ushr 11).toDouble() * (1.0 / (1L shl 53))

    fun chance(p: Double): Boolean = nextDouble() < p

    fun shuffle(a: IntArray) {
        for (i in a.size - 1 downTo 1) {
            val j = nextInt(i + 1)
            val t = a[i]; a[i] = a[j]; a[j] = t
        }
    }

    fun <T> shuffle(a: MutableList<T>) {
        for (i in a.size - 1 downTo 1) {
            val j = nextInt(i + 1)
            val t = a[i]; a[i] = a[j]; a[j] = t
        }
    }
}

/** Murmur3 finalizer. */
fun mix64(x0: Long): Long {
    var x = x0
    x = (x xor (x ushr 33)) * -49064778989728563L
    x = (x xor (x ushr 33)) * -4265267296055464877L
    return x xor (x ushr 33)
}

/** Open-addressing hash set of longs (no boxing). */
class LongSet(initial: Int = 1 shl 12) {
    private var keys = LongArray(tableSize(initial))
    private var used = BooleanArray(keys.size)
    var size = 0
        private set

    private fun tableSize(n: Int): Int {
        var s = 16
        while (s < n * 2) s = s shl 1
        return s
    }

    fun add(k: Long): Boolean {
        if ((size + 1) * 2 > keys.size) grow()
        val mask = keys.size - 1
        var i = (mix64(k).toInt()) and mask
        while (used[i]) {
            if (keys[i] == k) return false
            i = (i + 1) and mask
        }
        used[i] = true
        keys[i] = k
        size++
        return true
    }

    fun contains(k: Long): Boolean {
        val mask = keys.size - 1
        var i = (mix64(k).toInt()) and mask
        while (used[i]) {
            if (keys[i] == k) return true
            i = (i + 1) and mask
        }
        return false
    }

    fun clear() {
        java.util.Arrays.fill(used, false)
        size = 0
    }

    private fun grow() {
        val oldK = keys
        val oldU = used
        keys = LongArray(oldK.size * 2)
        used = BooleanArray(keys.size)
        size = 0
        for (i in oldK.indices) if (oldU[i]) add(oldK[i])
    }
}

/** Binary min-heap of longs. */
class LongHeap {
    private var data = LongArray(256)
    var size = 0
        private set

    fun isEmpty() = size == 0

    fun push(v: Long) {
        if (size == data.size) data = data.copyOf(size * 2)
        var i = size++
        data[i] = v
        while (i > 0) {
            val p = (i - 1) shr 1
            if (data[p] <= data[i]) break
            val t = data[p]; data[p] = data[i]; data[i] = t
            i = p
        }
    }

    fun pop(): Long {
        val top = data[0]
        size--
        if (size > 0) {
            data[0] = data[size]
            var i = 0
            while (true) {
                val l = i * 2 + 1
                if (l >= size) break
                val r = l + 1
                val m = if (r < size && data[r] < data[l]) r else l
                if (data[i] <= data[m]) break
                val t = data[i]; data[i] = data[m]; data[m] = t
                i = m
            }
        }
        return top
    }
}

/** Growable int list. */
class IntList(cap: Int = 64) {
    var data = IntArray(cap)
    var size = 0

    fun add(v: Int) {
        if (size == data.size) data = data.copyOf(size * 2)
        data[size++] = v
    }

    operator fun get(i: Int) = data[i]
    fun clear() { size = 0 }
    fun toArray(): IntArray = data.copyOf(size)
}
