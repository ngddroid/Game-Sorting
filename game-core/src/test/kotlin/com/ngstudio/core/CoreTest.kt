package com.ngstudio.core

import com.ngstudio.core.rope.RopeBoard
import com.ngstudio.core.rope.RopeCodec
import com.ngstudio.core.rope.RopeLevel
import com.ngstudio.core.rope.RopeSolver
import com.ngstudio.core.sort.Locks
import com.ngstudio.core.sort.Piece
import com.ngstudio.core.sort.SortCodec
import com.ngstudio.core.sort.SortGame
import com.ngstudio.core.sort.SortKind
import com.ngstudio.core.sort.SortLevel
import com.ngstudio.core.sort.SortSolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreTest {
    private fun lvl(kind: SortKind, cap: Int, vararg tubes: String, locks: IntArray? = null): SortLevel {
        val t = tubes.map { s -> if (s == "-") IntArray(0) else s.map { Piece.make(it - 'a') }.toIntArray() }
        return SortLevel(kind, cap, t, locks ?: IntArray(t.size), 0, 0f)
    }

    @Test fun waterPourAndWin() {
        val g = SortGame(lvl(SortKind.WATER, 4, "aaa", "bbbb", "a"))
        assertFalse(g.isWon())
        assertNull(g.tryMove(1, 0)) // complete tube can't be poured
        val m = g.tryMove(2, 0)
        assertNotNull(m)
        assertTrue(m!!.completed)
        assertTrue(g.isWon())
        assertTrue(g.undo())
        assertFalse(g.isWon())
    }

    @Test fun partialPour() {
        val g = SortGame(lvl(SortKind.WATER, 4, "abbb", "aaa", "-"))
        val m = g.tryMove(0, 1)
        assertNull(m) // b onto a illegal
        val m2 = g.tryMove(0, 2)!!
        assertEquals(3, m2.amount)
        assertEquals(1, g.height(0))
    }

    @Test fun birdsFlyAway() {
        val g = SortGame(lvl(SortKind.BIRD, 4, "aab", "aa", "bbb"))
        val m = g.tryMove(0, 2)!!
        assertTrue(m.flewIds.size == 4)
        assertEquals(0, g.height(2))
        val m2 = g.tryMove(1, 0)!!
        assertEquals(4, m2.flewIds.size)
        assertTrue(g.isWon())
    }

    @Test fun colorLock() {
        val locks = intArrayOf(0, 0, Locks.make(Locks.COLOR, 0), 0)
        val g = SortGame(lvl(SortKind.WATER, 2, "ab", "a", "bb", "-", locks = locks))
        // tube 2 is locked until color a done
        assertNull(g.tryMove(0, 2))
        val m = g.tryMove(0, 3)!!
        assertEquals(1, m.amount)
        val m2 = g.tryMove(1, 0)!!
        assertTrue(m2.completed)
        assertTrue(m2.unlocked.contains(2))
    }

    @Test fun codecRoundTrip() {
        val l = SortLevel(SortKind.BIRD, 4, listOf(intArrayOf(Piece.make(0), Piece.make(1, true), Piece.make(2, false, 2)), IntArray(0)),
            intArrayOf(Locks.make(Locks.FLOCK, 2), 0), 12, 33.5f)
        val s = SortCodec.encode(l)
        val d = SortCodec.decode(s)
        assertEquals(s, SortCodec.encode(d))
    }

    @Test fun solverFindsSolution() {
        val rng = Rng(7)
        var solved = 0
        repeat(30) {
            val k = 6; val cap = 4
            val units = IntArray(k * cap) { it / cap }
            rng.shuffle(units)
            val tubes = (0 until k).map { i -> IntArray(cap) { units[i * cap + it] } } + listOf(IntArray(0), IntArray(0))
            val l = SortLevel(SortKind.WATER, cap, tubes, IntArray(tubes.size), 0, 0f)
            val r = SortSolver.solveForPar(l.toPos(), 100_000, 50_000)
            if (r.solved) {
                solved++
                assertTrue(SortSolver.replay(l.toPos(), r.moves!!))
            }
        }
        assertTrue(solved > 20)
    }

    @Test fun deadEndFreeTiny() {
        assertTrue(SortSolver.isDeadEndFree(lvl(SortKind.WATER, 4, "aaa", "bbbb", "a").toPos()))
    }

    @Test fun ropeCrossing() {
        // 3x3 grid; rope0: (0,0)-(2,2) ; rope1: (2,0)-(0,2) -> crossing
        val l = RopeLevel(3, 3, listOf(intArrayOf(0, 8), intArrayOf(2, 6)), BooleanArray(4), FloatArray(2), IntArray(0), 1, 0f)
        val b = RopeBoard.from(l)
        assertEquals(1, b.crossings())
        val r = RopeSolver.best(b, 1000)
        assertNotNull(r.moves)
        assertEquals(1, r.moves!!.size)
        assertTrue(RopeSolver.replay(l, r.moves!!))
        val enc = RopeCodec.encode(l)
        assertEquals(enc, RopeCodec.encode(RopeCodec.decode(enc)))
    }

    @Test fun ropeStackingRule() {
        // rope0 (0,0)-(2,2) lies under rope1 (2,0)-(0,2): only rope1 can be lifted
        val l = RopeLevel(3, 3, listOf(intArrayOf(0, 8), intArrayOf(2, 6)), BooleanArray(4), FloatArray(2), IntArray(0), 1, 0f)
        val b = RopeBoard.from(l)
        assertEquals(1, b.coveredBy(0))
        assertEquals(-1, b.coveredBy(1))
        assertTrue(!b.canMove(0, 1))           // rope0's peg is pinned
        assertTrue(b.canMove(2, 1))            // rope1's peg is free
        // lifting rope1 lays it on top; moving it so it still crosses keeps rope0 pinned
        b.move(3, 7)                           // rope1 now (2,0)-(1,2): still crosses rope0
        assertEquals(1, b.coveredBy(0))
        // a fully screwed-down rope starts at the bottom of the stack
        val fixed = BooleanArray(4).also { it[2] = true; it[3] = true }
        val l2 = RopeLevel(3, 3, listOf(intArrayOf(0, 8), intArrayOf(2, 6)), fixed, FloatArray(2), IntArray(0), 1, 0f)
        val b2 = RopeBoard.from(l2)
        assertEquals(-1, b2.coveredBy(0))
        assertEquals(0, b2.coveredBy(1))
        val r = RopeSolver.best(b2, 1000)
        assertNotNull(r.moves)
        assertTrue(RopeSolver.replay(l2, r.moves!!))
    }

    @Test fun ropeTouchingPegCounts() {
        // rope0 horizontal (0,1)-(2,1) passes through peg at (1,1) of rope1 (1,1)-(1,2)
        val l = RopeLevel(3, 3, listOf(intArrayOf(3, 5), intArrayOf(4, 7)), BooleanArray(4), FloatArray(2), IntArray(0), 1, 0f)
        assertEquals(1, RopeBoard.from(l).crossings())
    }
}
