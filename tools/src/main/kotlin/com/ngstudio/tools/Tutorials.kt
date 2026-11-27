package com.ngstudio.tools

import com.ngstudio.core.Rng
import com.ngstudio.core.World
import com.ngstudio.core.rope.RopeLevel
import com.ngstudio.core.sort.Piece
import com.ngstudio.core.sort.SortKind
import com.ngstudio.core.sort.SortLevel
import com.ngstudio.core.sort.SortSolver

/**
 * Levels 1-10 of every world: tiny, friendly, one idea per level.
 * Sort levels are verified dead-end-free (every reachable position can still be won).
 */
object Tutorials {

    /** k colors, swaps away from sorted, target par (closest wins). */
    private class Spec(val k: Int, val targetPar: Int, val swaps: Int)

    private val sortSpecs = listOf(
        Spec(2, 3, 1),   // L2
        Spec(3, 4, 2),   // L3
        Spec(3, 5, 3),   // L4
        Spec(3, 6, 3),   // L5
        Spec(4, 6, 3),   // L6
        Spec(4, 7, 4),   // L7
        Spec(4, 8, 5),   // L8
        Spec(4, 9, 5),   // L9
        Spec(5, 10, 5),  // L10 - first gentle Nova
    )

    // Pleasant, high-contrast first colors (palette indices).
    private val friendly = intArrayOf(0, 1, 2, 3, 4)

    private fun pieces(s: String, map: IntArray) = s.map { Piece.make(map[it - 'a']) }.toIntArray()

    fun sort(w: World, log: (String) -> Unit): List<SortLevel> {
        val kind = SortKind.of(w)
        val out = ArrayList<SortLevel>()
        val map = when (w) { World.WATER -> intArrayOf(4, 7); World.BIRD -> intArrayOf(1, 0); else -> intArrayOf(2, 3) }
        // L1: one move wins.
        val l1 = if (kind == SortKind.BIRD) listOf("aaa", "a", "-") else listOf("aaa", "bbbb", "a")
        out.add(SortLevel(kind, 4, l1.map { if (it == "-") IntArray(0) else pieces(it, map) }, IntArray(l1.size), 1, 0.1f))
        val seed = when (w) { World.WATER -> 11L; World.BIRD -> 22L; else -> 33L }
        val rng = Rng(seed)
        for ((i, spec) in sortSpecs.withIndex()) {
            val level = i + 2
            var chosen: SortLevel? = null
            var bestErr = Int.MAX_VALUE
            var swaps = spec.swaps
            var empties = 2
            var round = 0
            while (chosen == null || (bestErr > 0 && round < 1)) {
                var valid = 0
                for (attempt in 0 until 600) {
                    if (valid >= 25) break
                    val lvl = buildNearSorted(kind, spec.k, empties, swaps, rng) ?: continue
                    val pos = lvl.toPos()
                    if (pos.isWon()) continue
                    val r = SortSolver.best(pos, 100_000, 2)
                    if (!r.solved) continue
                    val par = r.moves!!.size
                    if (par < 2) continue
                    if (!SortSolver.isDeadEndFree(pos, 60_000)) continue
                    valid++
                    val err = kotlin.math.abs(par - spec.targetPar)
                    if (err < bestErr) { bestErr = err; chosen = SortLevel(kind, 4, lvl.tubes, lvl.locks, par, 0.1f * level) }
                    if (err == 0) break
                }
                round++
                if (chosen == null) {
                    // relax: more spare containers, then fewer swaps
                    if (empties < 3) empties++ else if (swaps > 1) swaps-- else error("no tutorial for ${w.id} L$level")
                    round = 0
                }
            }
            val c = chosen!!
            out.add(c)
            log("  ${w.id} L$level: K=${spec.k} E=${c.tubeCount - spec.k} par=${c.par} (target ${spec.targetPar})")
        }
        return out
    }

    private fun buildNearSorted(kind: SortKind, k: Int, empties: Int, swaps: Int, rng: Rng): SortLevel? {
        val cap = 4
        val colors = friendly.copyOf(k)
        rng.shuffle(colors)
        val tubes = Array(k) { IntArray(cap) { _ -> 0 } }
        for (i in 0 until k) for (j in 0 until cap) tubes[i][j] = colors[i]
        repeat(swaps) {
            val a = rng.nextInt(k); var b = rng.nextInt(k)
            if (a == b) b = (b + 1) % k
            val x = rng.nextInt(cap); val y = rng.nextInt(cap)
            val t = tubes[a][x]; tubes[a][x] = tubes[b][y]; tubes[b][y] = t
        }
        for (t in tubes) if (t.all { it == t[0] }) return null
        val list = ArrayList<IntArray>()
        for (t in tubes) list.add(t.map { Piece.make(it) }.toIntArray())
        if (kind == SortKind.BIRD) {
            // birds: spread a few birds onto the spare branches so it looks alive
            val spare = ArrayList<IntArray>()
            repeat(empties) { spare.add(IntArray(0)) }
            list.addAll(spare)
        } else {
            repeat(empties) { list.add(IntArray(0)) }
        }
        return SortLevel(kind, cap, list, IntArray(list.size), 0, 0f)
    }

    private class RSpec(val ropes: Int, val minPar: Int, val maxPar: Int)

    private val ropeSpecs = listOf(
        RSpec(2, 1, 1), RSpec(2, 1, 1), RSpec(3, 2, 2), RSpec(3, 2, 2), RSpec(3, 2, 3),
        RSpec(4, 3, 3), RSpec(4, 3, 3), RSpec(4, 3, 4), RSpec(5, 4, 4), RSpec(5, 4, 5),
    )

    fun rope(log: (String) -> Unit): Pair<List<RopeLevel>, List<IntArray>> {
        val rng = Rng(44)
        val out = ArrayList<RopeLevel>()
        val sols = ArrayList<IntArray>()
        for ((i, spec) in ropeSpecs.withIndex()) {
            var attempts = 0
            while (true) {
                attempts++
                val p = RopeParams(spec.ropes, 0, 0, 0, 0, 0)
                val built = RopeGen.build(p, rng, spec.minPar + rng.nextInt(2), maxSegLen = 2.3) ?: continue
                val sol = RopeGen.finalSolution(built.first, built.second)
                if (sol.size < spec.minPar || sol.size > spec.maxPar) continue
                out.add(built.first.withParScore(sol.size, 0.1f * (i + 1)))
                sols.add(sol)
                log("  rope L${i + 1}: ropes=${spec.ropes} grid=${built.first.cols}x${built.first.rows} par=${sol.size} after $attempts tries")
                break
            }
        }
        return out to sols
    }
}
