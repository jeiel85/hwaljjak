package com.jeiel85.hwaljjak.core

import kotlin.random.Random

/**
 * Garden [number]: a grid of beds, some of them stepping stones where nothing grows, with a flower on every other bed that is open or shut.
 * Pressing a flower turns it and the flowers right beside it: open ones shut, shut ones open. The garden is done when every flower is open.
 * The number seeds everything, so a garden is the same for everyone. It is made backwards, from a garden in full bloom, by pressing some flowers:
 * pressing the same flowers again opens it, so every garden can be done.
 */
class Garden(val number: Int) {
    val wide = if (number <= 3) 3 else if (number <= 24) 4 else 5
    val tall = if (number <= 3) 3 else if (number <= 10) 4 else if (number <= 40) 5 else 6
    /** Whether a flower grows on the cell. */
    val bed: BooleanArray
    /** Which flowers are open at the start. */
    val start: BooleanArray
    /** The fewest presses that open every flower from the start. */
    val fewest: Int
    /** For every cell the flowers a press on it turns: itself and the flowers beside it. Empty for a stone. */
    val near: List<List<Int>>

    init {
        // The first three gardens take one, two and three presses; after that one more every fourth garden, up to ten.
        val want = if (number <= 3) number else minOf(3 + (number - 2) / 4, 10)
        val stones = if (number < 8) 0 else if (number < 20) 1 else 2 + (number % 3) / 2
        var kept: Triple<BooleanArray, BooleanArray, Int>? = null; var turn = 0
        // On some grids the same garden can be opened with fewer presses than it was shut with. It is made again until it takes just as many as wanted, twenty times at most.
        while ((kept == null || kept.third != want) && turn < 20) {
            val random = Random(number * 7919L + 131 + turn * 37L); turn++
            val beds = BooleanArray(wide * tall) { true }
            // Stones never stand side by side.
            var tries = 0
            while (beds.count { !it } < stones && tries++ < 200) {
                val c = random.nextInt(beds.size)
                if (beds[c] && beside(c).all { beds[it] }) beds[c] = false
            }
            val around = beds.indices.map { c -> if (beds[c]) (listOf(c) + beside(c)).filter { beds[it] }.sorted() else emptyList() }
            val open = BooleanArray(beds.size) { beds[it] }
            for (c in beds.indices.filter { beds[it] }.shuffled(random).take(want)) for (f in around[c]) open[f] = !open[f]
            val least = solve(beds, around, open)?.size ?: continue
            if (kept == null || kotlin.math.abs(least - want) < kotlin.math.abs(kept.third - want)) kept = Triple(beds, open, least)
        }
        bed = kept!!.first; start = kept.second; fewest = kept.third
        near = bed.indices.map { c -> if (bed[c]) (listOf(c) + beside(c)).filter { bed[it] }.sorted() else emptyList() }
    }

    private fun beside(c: Int) = listOfNotNull((c - wide).takeIf { it >= 0 }, (c + wide).takeIf { it < wide * tall }, (c - 1).takeIf { c % wide > 0 }, (c + 1).takeIf { c % wide < wide - 1 })

    /** The fewest flowers to press so that every flower is open, given which are [open] now; null if no pressing can do it. */
    fun presses(open: BooleanArray) = solve(bed, near, open)

    companion object {
        /**
         * Works out which flowers to press, each once, so that all are open: every shut flower must be turned an odd number of times, every open one an even number.
         * That is a set of sums over "pressed or not", solved by elimination. Where several sets of presses do, the smallest is given (its lowest cells first).
         */
        private fun solve(bed: BooleanArray, near: List<List<Int>>, open: BooleanArray): List<Int>? {
            val flowers = bed.indices.filter { bed[it] }; val n = flowers.size; val at = IntArray(bed.size) { -1 }; for ((k, c) in flowers.withIndex()) at[c] = k
            // Row i: which presses turn flower i, and (bit n) whether it has to be turned.
            val rows = LongArray(n) { i -> var r = 0L; for (c in near[flowers[i]]) r = r or (1L shl at[c]); if (!open[flowers[i]]) r = r or (1L shl n); r }
            val lead = IntArray(n) { -1 }; var row = 0
            for (col in 0 until n) {
                val pick = (row until n).firstOrNull { rows[it] shr col and 1L == 1L } ?: continue
                val swap = rows[pick]; rows[pick] = rows[row]; rows[row] = swap
                for (i in 0 until n) if (i != row && rows[i] shr col and 1L == 1L) rows[i] = rows[i] xor rows[row]
                lead[row] = col; row++
            }
            if ((row until n).any { rows[it] shr n and 1L == 1L }) return null
            // One set of presses: the free presses left out. Every free press gives another set, by turning it and the led presses that depend on it.
            var one = 0L; for (i in 0 until row) if (rows[i] shr n and 1L == 1L) one = one or (1L shl lead[i])
            val free = (0 until n).filter { it !in lead.take(row) }
            val turns = free.map { f -> var t = 1L shl f; for (i in 0 until row) if (rows[i] shr f and 1L == 1L) t = t or (1L shl lead[i]); t }
            var best = one
            if (turns.size <= 12) for (mask in 1 until (1 shl turns.size)) {
                var set = one; for ((k, t) in turns.withIndex()) if (mask shr k and 1 == 1) set = set xor t
                if (java.lang.Long.bitCount(set) < java.lang.Long.bitCount(best)) best = set
            }
            return (0 until n).filter { best shr it and 1L == 1L }.map { flowers[it] }
        }
    }
}
