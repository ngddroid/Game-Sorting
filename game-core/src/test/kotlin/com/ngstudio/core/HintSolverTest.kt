package com.ngstudio.core

import com.ngstudio.core.goods.GoodsCodec
import com.ngstudio.core.goods.GoodsLevel
import com.ngstudio.core.goods.GoodsPos
import com.ngstudio.core.goods.GoodsSolver
import com.ngstudio.core.loop.LoopCodec
import com.ngstudio.core.loop.LoopLevel
import com.ngstudio.core.loop.LoopSolver
import com.ngstudio.core.sort.Locks
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The in-game hint solvers on the shipped levels, set up exactly like the app (spare shelf / spare jar locked),
 * from the start and from positions reached by a plausible player.
 */
class HintSolverTest {
    private fun lines(world: String): List<String> {
        val f = listOf(File("../app/src/main/assets/levels/$world.txt"), File("app/src/main/assets/levels/$world.txt")).first { it.exists() }
        return f.readLines().filter { it.isNotBlank() }
    }

    private val sample = listOf(11, 50, 137, 500, 999, 1630, 2008, 2457, 3000, 3399, 4021, 4996, 5000)

    private fun goodsApp(line: String): GoodsLevel {
        val raw = GoodsCodec.decode(line)
        return GoodsLevel(raw.shelves + listOf(listOf(IntArray(3) { -1 })), raw.locks + intArrayOf(GoodsLevel.SPARE), raw.hiddenBack, raw.par, raw.score)
    }

    @Test fun goodsHintSolvesHardLevelsFromStart() {
        val all = lines("goods")
        for (lv in sample) {
            val l = goodsApp(all[lv - 1])
            val r = GoodsSolver.hint(l.toPos(), 30_000)
            assertNotNull("goods L$lv", r.moves)
            assertTrue("goods L$lv replay", GoodsSolver.replay(l, r.moves!!))
        }
    }

    @Test fun goodsHintWorksMidGame() {
        val all = lines("goods")
        val rng = Rng(42)
        for (lv in sample) {
            val l = goodsApp(all[lv - 1])
            val p = l.toPos()
            // a plausible player: follows a solution but takes a few random detours (that keep the level winnable)
            val buf = IntList()
            repeat(12) {
                p.moves(buf); if (buf.size == 0) return@repeat
                val m = buf[rng.nextInt(buf.size)]
                val c = p.copy(); c.move(GoodsPos.from(m), GoodsPos.slot(m), GoodsPos.to(m))
                if (GoodsSolver.hint(c, 30_000).solved) p.copyFrom(c)
            }
            if (p.isWon()) continue
            val r = GoodsSolver.hint(p, 30_000)
            assertNotNull("goods L$lv mid-game", r.moves)
        }
    }

    @Test fun goodsGreedyMoveIsLegal() {
        val l = goodsApp(lines("goods")[4999])
        val p = l.toPos()
        val m = GoodsSolver.greedyMove(p)!!
        assertTrue(p.canMove(GoodsPos.from(m), GoodsPos.slot(m), GoodsPos.to(m)))
    }

    @Test fun loopHintSolvesHardLevels() {
        val all = lines("loop")
        for (lv in sample) {
            val raw = LoopCodec.decode(all[lv - 1])
            val l = LoopLevel(raw.capacity, raw.belt, raw.jars + listOf(IntArray(0)), raw.locks + intArrayOf(Locks.make(Locks.BOOSTER, 0)), raw.par, raw.score)
            val r = LoopSolver.hint(l.toPos(), 30_000)
            assertNotNull("loop L$lv", r.moves)
            assertTrue("loop L$lv replay", LoopSolver.replay(l.toPos(), r.moves!!))
        }
    }
}
