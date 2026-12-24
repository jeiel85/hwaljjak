package com.jeiel85.hwaljjak

import com.jeiel85.hwaljjak.core.Blooming
import com.jeiel85.hwaljjak.core.Garden
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class CoreTest {
    /** The flowers a press on [cell] turns, worked out here from the grid: the cell and the cells above, below, left and right of it that are no stones. */
    private fun turned(g: Garden, cell: Int): List<Int> {
        val x = cell % g.wide; val y = cell / g.wide
        return listOf(0 to 0, 0 to -1, 0 to 1, -1 to 0, 1 to 0).map { (dx, dy) -> x + dx to y + dy }.filter { (a, b) -> a in 0 until g.wide && b in 0 until g.tall && g.bed[b * g.wide + a] }.map { (a, b) -> b * g.wide + a }.sorted()
    }

    /** The fewest presses that open everything, found here by trying every set of flowers, smallest sets first. Only for small gardens. */
    private fun fewest(g: Garden, open: List<Boolean>): Int {
        val beds = g.bed.indices.filter { g.bed[it] }; var shut = 0; for ((k, c) in beds.withIndex()) if (!open[c]) shut = shut or (1 shl k)
        val turn = beds.map { c -> var t = 0; for (f in turned(g, c)) t = t or (1 shl beds.indexOf(f)); t }
        var best = Int.MAX_VALUE
        for (set in 0 until (1 shl beds.size)) {
            if (Integer.bitCount(set) >= best) continue
            var state = shut; for (k in beds.indices) if (set shr k and 1 == 1) state = state xor turn[k]
            if (state == 0) best = Integer.bitCount(set)
        }
        return best
    }

    private fun state(b: Blooming) = b.garden.bed.indices.map { b.garden.bed[it] && b.open(it) }

    @Test fun gardensAreLaidOutByTheirNumber() {
        for (n in 1..80) {
            val g = Garden(n)
            assertEquals("garden $n", if (n <= 3) 3 to 3 else if (n <= 10) 4 to 4 else if (n <= 24) 4 to 5 else if (n <= 40) 5 to 5 else 5 to 6, g.wide to g.tall)
            assertEquals(g.wide * g.tall, g.bed.size); assertEquals(g.bed.size, g.start.size)
            val stones = g.bed.indices.filter { !g.bed[it] }
            assertEquals("garden $n", if (n < 8) 0 else if (n < 20) 1 else if (n % 3 == 2) 3 else 2, stones.size)
            // Stones never stand side by side, and nothing is open on a stone.
            for (a in stones) for (b in stones) assertTrue(a == b || kotlin.math.abs(a % g.wide - b % g.wide) + kotlin.math.abs(a / g.wide - b / g.wide) > 1)
            assertTrue(stones.none { g.start[it] })
            for (c in g.bed.indices) assertEquals(if (g.bed[c]) turned(g, c) else emptyList<Int>(), g.near[c])
            // Some flowers are shut, and the garden takes just as many presses as its number asks for: one, two, three, then one more every fourth garden up to ten.
            assertTrue(g.bed.indices.any { g.bed[it] && !g.start[it] })
            assertEquals("garden $n", if (n <= 3) n else minOf(3 + (n - 2) / 4, 10), g.fewest)
            assertEquals(g.start.toList(), Garden(n).start.toList()); assertEquals(g.bed.toList(), Garden(n).bed.toList())
        }
    }

    @Test fun aPressTurnsTheFlowerAndTheFlowersBesideIt() {
        for (n in listOf(2, 6, 12, 23, 33, 47)) {
            val g = Garden(n)
            for (cell in g.bed.indices) {
                val blooming = Blooming(g); val before = state(blooming)
                if (!g.bed[cell]) { assertFalse(blooming.press(cell)); assertEquals(before, state(blooming)); assertEquals(0, blooming.count); continue }
                assertTrue(blooming.press(cell)); val after = state(blooming)
                assertEquals("garden $n cell $cell", turned(g, cell), g.bed.indices.filter { before[it] != after[it] })
                // The same press again puts everything back.
                assertTrue(blooming.press(cell)); assertEquals(before, state(blooming)); assertEquals(2, blooming.count)
            }
            val blooming = Blooming(g); assertFalse(blooming.press(-1)); assertFalse(blooming.press(g.bed.size)); assertEquals("", blooming.log)
        }
    }

    @Test fun theFewestPressesAreFoundByWorkingThemOut() {
        // On gardens small enough to try every set of presses, the count the game works out is the count found by trying.
        for (n in 1..10) {
            val g = Garden(n); val blooming = Blooming(g); val random = Random(n)
            assertEquals("garden $n", fewest(g, state(blooming)), g.fewest); assertEquals(g.fewest, blooming.left)
            repeat(12) {
                blooming.press(g.bed.indices.filter { g.bed[it] }.random(random))
                if (!blooming.done) {
                    assertEquals("garden $n after ${blooming.log}", fewest(g, state(blooming)), blooming.left)
                    // What the game would press opens everything, each flower pressed once.
                    val presses = g.presses(BooleanArray(g.bed.size) { blooming.open(it) })!!
                    assertEquals(presses.size, presses.distinct().size); assertEquals(blooming.left, presses.size); assertTrue(presses.all { g.bed[it] })
                    val trial = Blooming(g, blooming.log); for (c in presses) assertTrue(trial.press(c)); assertTrue(trial.done)
                }
            }
        }
    }

    @Test fun helpOpensEveryGardenInTheFewestPresses() {
        for (n in 1..80) {
            val g = Garden(n); val blooming = Blooming(g); var presses = 0
            while (!blooming.done) {
                val left = blooming.left; val cell = blooming.hint(); assertNotNull("garden $n", cell)
                assertTrue(blooming.press(cell!!)); presses++
                assertEquals("garden $n: every press of help leaves one press less", left - 1, blooming.left)
            }
            assertEquals("garden $n", g.fewest, presses)
            // From anywhere a player may have got to, help still leads to full bloom, by the shortest way from there.
            val lost = Blooming(g); val random = Random(n * 3L)
            repeat(15) { lost.press(g.bed.indices.filter { g.bed[it] }.random(random)) }
            var more = 0; val from = lost.left
            while (!lost.done) { assertTrue(lost.press(lost.hint()!!)); more++; assertTrue(more <= g.bed.size) }
            assertEquals("garden $n", from, more)
        }
    }

    @Test fun theGardenIsDoneWhenEveryFlowerIsOpen() {
        val g = Garden(9); val blooming = Blooming(g)
        assertFalse(blooming.done); assertEquals(g.bed.indices.count { g.bed[it] && !g.start[it] }, blooming.shut); assertEquals(g.fewest, blooming.left)
        while (blooming.left > 1) blooming.press(blooming.hint()!!)
        assertFalse(blooming.done); assertTrue(blooming.shut > 0)
        val last = blooming.hint()!!; assertEquals(g.near[last].toSet(), g.bed.indices.filter { g.bed[it] && !blooming.open(it) }.toSet())
        assertTrue(blooming.press(last)); assertTrue(blooming.done); assertEquals(0, blooming.shut); assertEquals(0, blooming.left); assertEquals(g.fewest, blooming.count)
        assertTrue(g.bed.indices.all { !g.bed[it] || blooming.open(it) })
        // A garden in full bloom takes no more presses.
        assertNull(blooming.hint()); assertFalse(blooming.press(last)); assertEquals(g.fewest, blooming.count)
    }

    @Test fun theLastPressCanBeTakenBack() {
        val g = Garden(14); val blooming = Blooming(g); val beds = g.bed.indices.filter { g.bed[it] }
        assertFalse(blooming.undo())
        val start = state(blooming); blooming.press(beds[0]); val one = state(blooming); blooming.press(beds[5]); val two = state(blooming); blooming.press(beds[0])
        assertEquals(3, blooming.count)
        assertTrue(blooming.undo()); assertEquals(two, state(blooming)); assertEquals("${beds[0]},${beds[5]}", blooming.log)
        assertTrue(blooming.undo()); assertEquals(one, state(blooming)); assertTrue(blooming.undo()); assertEquals(start, state(blooming)); assertEquals("", blooming.log)
        assertFalse(blooming.undo())
        // A garden in full bloom stays so.
        while (!blooming.done) blooming.press(blooming.hint()!!)
        val log = blooming.log; assertFalse(blooming.undo()); assertEquals(log, blooming.log)
        blooming.reset(); assertEquals("", blooming.log); assertEquals(start, state(blooming)); assertFalse(blooming.done)
    }

    @Test fun whatWasPressedIsWrittenDownAndReadBack() {
        val g = Garden(21); val blooming = Blooming(g); val random = Random(8); val beds = g.bed.indices.filter { g.bed[it] }; val stone = g.bed.indices.first { !g.bed[it] }
        repeat(9) { blooming.press(beds.random(random)) }
        assertEquals(9, blooming.count); assertFalse(blooming.done)
        val again = Blooming(g, blooming.log)
        assertEquals(blooming.log, again.log); assertEquals(state(blooming), state(again)); assertEquals(blooming.shut, again.shut)
        // A log with a press that could not have been made, or that is not a log at all, is not used.
        for (bad in listOf("$stone", "${beds[0]},$stone", "${g.bed.size}", "-1", "0,x", "1.5", "0;1")) { val fresh = Blooming(g, bad); assertEquals(bad, "", fresh.log); assertEquals(g.start.toList(), g.bed.indices.map { fresh.open(it) }) }
        assertEquals("", Blooming(g, "").log); assertEquals("${beds[0]},${beds[0]}", Blooming(g, ",${beds[0]},,${beds[0]},").log)
        // The log of a garden in full bloom reads back as done, and a log that goes on after that is not used.
        while (!blooming.done) blooming.press(blooming.hint()!!)
        assertTrue(Blooming(g, blooming.log).done); assertEquals("", Blooming(g, blooming.log + ",${beds[0]}").log)
    }
}
