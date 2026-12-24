package com.jeiel85.hwaljjak.ui

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.jeiel85.hwaljjak.core.Garden
import kotlin.math.floor
import kotlin.math.sin

/** The time of year of a garden: its ground, its beds, its words, and its flower ([petals] of them, each [slim] times as wide as long). */
class Season(val name: String, val flower: String, ground: Long, bed: Long, ink: Long, petal: Long, heart: Long, leaf: Long, val petals: Int, val slim: Float) {
    val ground = Color(ground); val bed = Color(bed); val ink = Color(ink); val petal = Color(petal); val heart = Color(heart); val leaf = Color(leaf)
}
val SEASONS = listOf(
    Season("봄", "벚꽃", 0xFFFDF3F5, 0xFFE4EFD9, 0xFF4A3540, 0xFFF7A1BD, 0xFFFFE08A, 0xFF86BF85, 5, .78f),
    Season("여름", "해바라기", 0xFFFFF8E3, 0xFFDCEBC6, 0xFF4B3B14, 0xFFFFC533, 0xFF8A5A2B, 0xFF69AE66, 11, .36f),
    Season("가을", "코스모스", 0xFFFDF1E7, 0xFFEADFC6, 0xFF4E3424, 0xFFEE7FA9, 0xFFFFD45E, 0xFF97B268, 8, .5f),
    Season("겨울", "동백", 0xFFF1F6FA, 0xFFDCE8EE, 0xFF2F3E4E, 0xFFE4504F, 0xFFFFD75E, 0xFF4E8A64, 6, .82f))
val Garden.season get() = SEASONS[(number - 1) % SEASONS.size]

/** Where the beds of [garden] lie: on a grid of cells [cell] wide whose top left corner is [origin]. */
class Plot private constructor(val garden: Garden, val cell: Float, private val origin: Offset) {
    /** The grid in the middle of [area], no cell of it wider than [most]. A split screen can leave no room at all; the cells are then small, never of no size. */
    constructor(garden: Garden, area: Rect, most: Float) : this(garden, minOf(area.width / garden.wide, area.height / garden.tall, most).coerceAtLeast(4f), area)
    private constructor(garden: Garden, cell: Float, area: Rect) : this(garden, cell, Offset(area.center.x - cell * garden.wide / 2, area.center.y - cell * garden.tall / 2))
    /** This plot on its way to [other], [t] of the way there. */
    fun towards(other: Plot, t: Float) = Plot(garden, cell + (other.cell - cell) * t, origin + (other.origin - origin) * t)

    fun corner(c: Int) = origin + Offset((c % garden.wide) * cell, (c / garden.wide) * cell)
    fun middle(c: Int) = corner(c) + Offset(cell / 2, cell / 2)
    /** The cell under [at], if any. */
    fun cellAt(at: Offset): Int? {
        val x = floor((at.x - origin.x) / cell).toInt(); val y = floor((at.y - origin.y) / cell).toInt()
        return if (x in 0 until garden.wide && y in 0 until garden.tall) y * garden.wide + x else null
    }
}

/** The bed of cell [c], or the stepping stones that lie there instead. [warm] is how far its flower is open, [held] how much the bed is marked as one a press would turn. */
fun DrawScope.bed(plot: Plot, c: Int, season: Season, warm: Float = 0f, held: Float = 0f) {
    val at = plot.corner(c); val cell = plot.cell
    if (!plot.garden.bed[c]) {
        val stone = lerp(season.ground, season.ink, .2f); val m = plot.middle(c)
        drawOval(stone, m + Offset(-cell * .3f, -cell * .26f), Size(cell * .36f, cell * .28f)); drawOval(stone, m + Offset(-cell * .02f, -cell * .08f), Size(cell * .32f, cell * .25f))
        drawOval(stone, m + Offset(-cell * .26f, cell * .08f), Size(cell * .3f, cell * .22f))
        return
    }
    val inset = cell * .05f; val round = CornerRadius(cell * .22f)
    drawRoundRect(lerp(season.bed, season.petal, .16f * warm), at + Offset(inset, inset), Size(cell - 2 * inset, cell - 2 * inset), round)
    if (held > 0f) drawRoundRect(season.ink.copy(alpha = .4f * held), at + Offset(inset, inset), Size(cell - 2 * inset, cell - 2 * inset), round, style = Stroke(cell * .035f))
}

/**
 * The flower of cell [c], [bloom] of the way open: a bud between two leaves when shut, its petals unfolding around a heart as it opens.
 * [sway] turns an open flower a little, as wind would.
 */
fun DrawScope.flower(plot: Plot, c: Int, season: Season, bloom: Float, sway: Float = 0f) {
    val m = plot.middle(c); val r = plot.cell * .37f; val open = bloom * bloom * (3 - 2 * bloom)
    // Two leaves at the foot, seen best while the flower is shut.
    for (side in listOf(-1f, 1f)) rotate(side * 52f, m + Offset(0f, r * .5f)) { drawOval(season.leaf, m + Offset(-r * .16f, r * .5f - r * .62f), Size(r * .32f, r * .62f)) }
    if (open < 1f) {
        val bud = r * (.36f - .12f * open)
        drawCircle(lerp(season.leaf, season.petal, .3f + .5f * open), bud, m)
        drawCircle(season.petal.copy(alpha = .9f), bud * .55f, m - Offset(0f, bud * .2f))
        drawCircle(Color.White.copy(alpha = .35f), bud * .2f, m - Offset(bud * .25f, bud * .4f))
    }
    if (open <= 0f) return
    val long = r * .86f * open; val broad = long * season.slim; val step = 360f / season.petals
    // A ring of darker petals behind, half a step round, then the petals themselves.
    for (k in 0 until season.petals) rotate(step * (k + .5f) + sway * 3f + (1f - open) * 40f, m) { drawOval(lerp(season.petal, season.ink, .16f), m + Offset(-broad * .45f, -long * .92f), Size(broad * .9f, long * .9f)) }
    for (k in 0 until season.petals) rotate(step * k + sway * 4f + (1f - open) * 40f, m) { drawOval(season.petal, m + Offset(-broad / 2, -long), Size(broad, long)) }
    drawCircle(season.heart, r * .27f * open, m); drawCircle(Color.White.copy(alpha = .3f), r * .09f * open, m - Offset(r * .08f, r * .09f) * open)
}

/** A garden in full bloom, for the album. */
fun portrait(garden: Garden, side: Int = 420) = ImageBitmap(side, side).also {
    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(it), Size(side.toFloat(), side.toFloat())) {
        val plot = Plot(garden, Rect(0f, 0f, side.toFloat(), side.toFloat()).deflate(side * .06f), side.toFloat())
        drawRect(garden.season.ground)
        for (c in garden.bed.indices) { bed(plot, c, garden.season, 1f); if (garden.bed[c]) flower(plot, c, garden.season, 1f, sin(c * 1.7f)) }
    }
}
