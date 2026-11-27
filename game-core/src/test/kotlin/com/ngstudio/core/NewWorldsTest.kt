package com.ngstudio.core

import com.ngstudio.core.goods.GoodsCodec
import com.ngstudio.core.goods.GoodsGame
import com.ngstudio.core.goods.GoodsLevel
import com.ngstudio.core.goods.GoodsSolver
import com.ngstudio.core.loop.LoopCodec
import com.ngstudio.core.loop.LoopGame
import com.ngstudio.core.loop.LoopLevel
import com.ngstudio.core.loop.LoopSolver
import com.ngstudio.core.sort.Locks
import com.ngstudio.core.sort.Piece
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NewWorldsTest {
    private fun jars(vararg s: String) = s.map { t -> if (t == "-") IntArray(0) else t.map { Piece.make(it - 'a') }.toIntArray() }

    @Test fun loopDeliversToMatchingJar() {
        // jar0: a b (top b)   jar1: b b b (top b, room 1)   jar2: a a a
        val l = LoopLevel(4, 6, jars("ab", "bbb", "aaa"), IntArray(3), 0, 0f)
        val g = LoopGame(l)
        val r = g.tap(0)!!
        assertEquals(1, r.count)
        assertEquals(1, r.deliveries.size)
        assertEquals(1, r.deliveries[0].jar)        // b went into jar1
        assertEquals(0, g.pos.qn)
        val r2 = g.tap(0)!!                          // jar0 'a' -> jar2
        assertEquals(2, r2.deliveries[0].jar)
        assertTrue(g.isWon())
    }

    @Test fun loopBeltCapacity() {
        val l = LoopLevel(4, 1, jars("aabb", "bbaa"), IntArray(2), 0, 0f)
        val p = l.toPos()
        assertFalse(p.canRelease(0)) // run of 2 doesn't fit a belt of 1
    }

    @Test fun loopSealedJar() {
        val locks = intArrayOf(0, 0, Locks.make(Locks.COLOR, 0))
        val l = LoopLevel(2, 4, jars("ab", "a", "bb"), locks, 0, 0f)
        val g = LoopGame(l)
        assertNull(g.tap(2))
        val r = g.tap(0)!! // b goes nowhere (jar2 sealed) -> stays on belt
        assertEquals(1, g.pos.qn)
        assertTrue(r.deliveries.isEmpty())
        // jar1 pours its only 'a': the oldest belt candy (b) drops into the now-empty jar1, then 'a' completes jar0
        val r2 = g.tap(1)!!
        assertTrue(r2.unlocked.contains(2))
        assertEquals(1, g.pos.h[1])
        assertEquals(1, g.pos.top(1))
        assertFalse(g.isWon())
    }

    @Test fun loopSolverAndCodec() {
        val rng = Rng(5)
        var solved = 0
        repeat(20) {
            val k = 4; val cap = 4
            val u = IntArray(k * cap) { it / cap }; rng.shuffle(u)
            val js = (0 until k).map { i -> IntArray(cap) { Piece.make(u[i * cap + it]) } }
            val l = LoopLevel(cap, 8, js, IntArray(k), 0, 0f)
            val r = LoopSolver.dfs(l.toPos(), 50_000)
            if (r.solved) { solved++; assertTrue(LoopSolver.replay(l.toPos(), r.moves!!)) }
            val enc = LoopCodec.encode(l)
            assertEquals(enc, LoopCodec.encode(LoopCodec.decode(enc)))
        }
        assertTrue(solved > 5)
    }

    private fun shelf(vararg layers: String) = layers.map { s -> IntArray(3) { k -> if (s[k] == '.') -1 else s[k] - 'a' } }

    @Test fun goodsTripleAndAdvance() {
        val l = GoodsLevel(listOf(shelf("aa.", "bbb"), shelf("a.."), shelf("...")), IntArray(3), false, 0, 0f)
        val g = GoodsGame(l)
        assertNotNull(g.move(1, 0, 0))   // a joins aa -> match -> next layer bbb slides in... then bbb is a full triple? no: it's a layer, not a move
        assertEquals(1, g.pos.matches)
        assertEquals(1, g.pos.layer[0])
        // bbb sits in front; a move into it is impossible (full); win needs it cleared by... it's already 3 identical but only moves trigger matches
        assertFalse(g.isWon())
    }

    @Test fun goodsSolverAndCodec() {
        val l = GoodsLevel(listOf(shelf("abc", "cab"), shelf("ba."), shelf("c.."), shelf("...")), IntArray(4), true, 0, 0f)
        val enc = GoodsCodec.encode(l)
        assertEquals(enc, GoodsCodec.encode(GoodsCodec.decode(enc)))
        val r = GoodsSolver.dfs(l.toPos(), 200_000)
        assertNotNull(r.moves)
        assertTrue(GoodsSolver.replay(l, r.moves!!))
    }

    @Test fun goodsLockedShelf() {
        val l = GoodsLevel(listOf(shelf("aa."), shelf("a.."), shelf("bbb")), intArrayOf(0, 0, 1), false, 0, 0f)
        val g = GoodsGame(l)
        assertNull(g.move(2, 0, 1))      // locked
        g.move(1, 0, 0)                  // match -> 1 match -> shelf 2 opens
        assertFalse(g.pos.isLocked(2))
    }
}
