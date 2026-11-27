package com.ngstudio.tools

import com.ngstudio.core.World
import kotlin.math.pow
import kotlin.math.roundToInt

/** Parameters of a sort puzzle (water / bird / nut). */
data class SortParams(
    val k: Int,          // colors
    val cap: Int,        // pieces per container
    val empty: Int,      // spare containers
    val hidden: Int,     // mystery level 0..5
    val locks: Int,      // ice caps / padlocks (color locks) 0..3
    val sleepy: Int,     // birds: sleepy level 0..4
    val vines: Int,      // birds: vine-locked branches level 0..3
) {
    /** Two-lock levels get one extra spare container so they are not hopeless deadlocks. */
    val containers get() = k + empty + (if (locks >= 2) 1 else 0)
    fun describe() = "K=$k C=$cap E=$empty hid=$hidden locks=$locks sleepy=$sleepy vines=$vines"
}

/** Parameters of a rope board. */
data class RopeParams(
    val ropes: Int,
    val fixed: Int,   // fixed screws 0..4
    val three: Int,   // three-peg ropes 0..4
    val short: Int,   // short ropes level 0..2
    val rocks: Int,   // rocks level 0..3
    val tight: Int,   // fewer free holes 0..3
) {
    fun describe() = "ropes=$ropes fixed=$fixed three=$three short=$short rocks=$rocks tight=$tight"
}

object Tiers {
    val hiddenProb = doubleArrayOf(0.0, 0.25, 0.4, 0.55, 0.7, 0.85)
    val maxK = mapOf(World.WATER to 14, World.NUT to 12, World.BIRD to 14)
    const val MAX_ROPES = 14

    private fun buildSort(steps: String): List<SortParams> {
        var p = SortParams(4, 4, 2, 0, 0, 0, 0)
        val out = mutableListOf(p)
        for (s in steps) {
            p = when (s) {
                'K' -> p.copy(k = p.k + 1)
                'H' -> p.copy(hidden = p.hidden + 1)
                'C' -> p.copy(cap = p.cap + 1)
                'L' -> p.copy(locks = p.locks + 1)
                'S' -> p.copy(sleepy = p.sleepy + 1)
                'V' -> p.copy(vines = p.vines + 1)
                'E' -> p.copy(empty = p.empty - 1)
                else -> error("step $s")
            }
            out.add(p)
        }
        return out
    }

    /** Each step makes the puzzle strictly harder in one dimension (parameter dominance). */
    val water = buildSort("KKHKHCKLKHKLKHCKKHK")
    val nut = buildSort("KKHCKHLKHKCLKHKHK")
    val bird = buildSort("KKHKSKHVKSKHCVKSKHKVSHK")

    val rope: List<RopeParams> by lazy {
        var p = RopeParams(4, 0, 0, 0, 0, 0)
        val out = mutableListOf(p)
        for (s in listOf("M", "M", "F", "M", "T", "M", "I", "F", "M", "T", "S", "M", "R", "I", "M", "F", "T", "M", "R", "S", "M", "I", "F", "T", "R", "M")) {
            p = when (s) {
                "M" -> p.copy(ropes = p.ropes + 1)
                "F" -> p.copy(fixed = p.fixed + 1)
                "T" -> p.copy(three = p.three + 1)
                "S" -> p.copy(short = p.short + 1)
                "R" -> p.copy(rocks = p.rocks + 1)
                "I" -> p.copy(tight = p.tight + 1)
                else -> error(s)
            }
            out.add(p)
        }
        out
    }

    fun tierCount(w: World) = when (w) {
        World.WATER -> water.size; World.NUT -> nut.size; World.BIRD -> bird.size; World.ROPE -> rope.size
        World.LOOP -> NewTiers.loop.size; World.GOODS -> NewTiers.goods.size; World.REEF -> ReefTiers.list.size
    }

    /**
     * Row (1-based, 10 levels per row) where each tier starts. Row 1 is the hand-made tutorial row.
     * Lengths grow as (t+2)^1.25 so the early game ramps quickly and the late game has long, deep tiers.
     */
    fun tierStarts(w: World): IntArray {
        val n = tierCount(w)
        val total = 499
        val weights = DoubleArray(n) { (it + 2.0).pow(1.25) }
        val sum = weights.sum()
        val lens = IntArray(n) { maxOf(2, (weights[it] / sum * total).roundToInt()) }
        var diff = total - lens.sum()
        var i = n - 1
        while (diff != 0) {
            if (diff > 0) { lens[i]++; diff-- } else if (lens[i] > 2) { lens[i]--; diff++ }
            i = if (i == 0) n - 1 else i - 1
        }
        val starts = IntArray(n + 1)
        starts[0] = 2
        for (t in 0 until n) starts[t + 1] = starts[t] + lens[t]
        check(starts[n] == 501) { "tier rows must cover 2..500" }
        return starts
    }

    fun tierOfRow(starts: IntArray, row: Int): Int {
        for (t in 0 until starts.size - 1) if (row < starts[t + 1]) return t
        return starts.size - 2
    }

    /** Position-in-row offsets for levels 1..9 of a row (level 10 is the Nova). */
    val wave = doubleArrayOf(-0.12, -0.08, -0.04, 0.0, 0.02, 0.05, 0.02, 0.07, 0.10)
}
