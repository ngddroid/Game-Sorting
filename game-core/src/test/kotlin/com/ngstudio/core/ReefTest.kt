package com.ngstudio.core

import com.ngstudio.core.reef.ReefCodec
import com.ngstudio.core.reef.ReefGame
import com.ngstudio.core.reef.ReefLevel
import com.ngstudio.core.reef.ReefSolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReefTest {
    private fun level(spots: List<List<IntArray>>, orders: IntArray, shells: Int = 2, tray: Int = 2) =
        ReefLevel(spots, orders, shells, tray, false, 0, 0f)

    @Test fun feedingFillsAndClosesShell() {
        // one bubble with three fish of species 0, one request for species 0
        val g = ReefGame(level(listOf(listOf(intArrayOf(0, 0, 0))), intArrayOf(0), shells = 1))
        assertNotNull(g.tap(0, 0)); assertNotNull(g.tap(0, 1))
        val e = g.tap(0, 2)!!
        assertTrue(e.popped)
        assertEquals(1, e.closed.size)
        assertTrue(g.isWon())
    }

    @Test fun trayFishJumpIntoNewRequest() {
        // requests: 0 then 1; fish: 1 1 1 0 0 0 in two bubbles
        val g = ReefGame(level(listOf(listOf(intArrayOf(1, 1, 1)), listOf(intArrayOf(0, 0, 0))), intArrayOf(0, 1), shells = 1, tray = 3))
        g.tap(0, 0); g.tap(0, 1); g.tap(0, 2)          // three 1s parked in the tray
        assertEquals(3, g.pos.trayN)
        g.tap(1, 0); g.tap(1, 1)
        val e = g.tap(1, 2)!!                            // shell 0 closes, request 1 opens, tray empties into it
        assertEquals(3, e.fromTray.size)
        assertEquals(0, g.pos.trayN)
        assertTrue(g.isWon())
    }

    @Test fun trayOverflowIsBlocked() {
        val g = ReefGame(level(listOf(listOf(intArrayOf(1, 2, 3))), intArrayOf(0), shells = 1, tray = 2))
        assertNotNull(g.tap(0, 0)); assertNotNull(g.tap(0, 1))
        assertNull(g.tap(0, 2))                            // tray (2) is full and nothing wants species 3
        assertTrue(g.isStuck())
        assertTrue(g.undo())
        assertFalse(g.isStuck())
    }

    @Test fun deepBubbleSurfacesAfterPop() {
        val g = ReefGame(level(listOf(listOf(intArrayOf(0), intArrayOf(0, 0))), intArrayOf(0), shells = 1))
        val e = g.tap(0, 0)!!
        assertTrue(e.popped)
        assertEquals(1, g.pos.layer[0])
        g.tap(0, 0); g.tap(0, 1)
        assertTrue(g.isWon())
    }

    @Test fun solverAndCodec() {
        val l = level(listOf(listOf(intArrayOf(1, 0)), listOf(intArrayOf(0, 1)), listOf(intArrayOf(1, 0), intArrayOf(2, 2, 2))), intArrayOf(0, 1, 2), shells = 2, tray = 3)
        val r = ReefSolver.solve(l.toPos(), 10_000)
        assertNotNull(r.moves)
        assertTrue(ReefSolver.replay(l, r.moves!!))
        val enc = ReefCodec.encode(l)
        assertEquals(enc, ReefCodec.encode(ReefCodec.decode(enc)))
    }
}
