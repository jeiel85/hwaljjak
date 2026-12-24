package com.jeiel85.hwaljjak.core

/** One garden being opened: the flowers pressed so far. [log] is an earlier [Blooming.log]. */
class Blooming(val garden: Garden, log: String = "") {
    private val open = garden.start.clone()
    private val pressed = ArrayList<Int>()

    init {
        // A log is used only when every press in it could have been made.
        val old = log.split(",").filter { it.isNotEmpty() }
        if (!old.all { p -> p.toIntOrNull()?.let { press(it) } == true }) reset()
    }

    fun reset() { garden.start.copyInto(open); pressed.clear() }

    /** Whether the flower on [cell] is open. */
    fun open(cell: Int) = open[cell]
    val log get() = pressed.joinToString(",")
    /** How many presses have been made. */
    val count get() = pressed.size
    /** How many flowers are still shut. */
    val shut get() = open.indices.count { garden.bed[it] && !open[it] }
    val done get() = shut == 0
    /** The fewest presses that open every flower from here. */
    val left get() = garden.presses(open)?.size ?: 0

    /** Presses the flower on [cell]: it and the flowers beside it turn. False on a stone, off the grid, or once the garden is done. */
    fun press(cell: Int): Boolean {
        if (done || cell !in open.indices || !garden.bed[cell]) return false
        for (f in garden.near[cell]) open[f] = !open[f]
        pressed += cell
        return true
    }

    /** Takes the last press back; false when there is none, or the garden is done. */
    fun undo(): Boolean {
        if (pressed.isEmpty() || done) return false
        val keep = pressed.dropLast(1); reset()
        for (cell in keep) press(cell)
        return true
    }

    /** A flower to press on the shortest way to a garden in full bloom; null when it is done. */
    fun hint(): Int? = if (done) null else garden.presses(open)?.firstOrNull()
}
