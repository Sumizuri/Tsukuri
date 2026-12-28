package com.notakari.tsukuri.core.auto

import kotlin.math.abs

// How bright every dot of a picture is, from 0 to 255, row after row.
class Shade(val width: Int, val height: Int, val light: ByteArray) {
    fun at(x: Int, y: Int): Int = light[y * width + x].toInt() and 0xff
}

// Notices pictures that were cut into tiles and put together in another order. It only says so and does not undo it.
object CutUp {
    // How many tiles go across and down, or nothing for a whole picture.
    fun tiles(shade: Shade): Pair<Int, Int>? {
        if (shade.width < 200 || shade.height < 200) return null
        // How much changes from one line of dots to the next. Cuts are lines where nearly everything changes at once.
        val across = IntArray(shade.width - 1) { x -> (0 until shade.height step 2).sumOf { y -> abs(shade.at(x, y) - shade.at(x + 1, y)) } / (shade.height / 2) }
        val down = IntArray(shade.height - 1) { y -> (0 until shade.width step 2).sumOf { x -> abs(shade.at(x, y) - shade.at(x, y + 1)) } / (shade.width / 2) }
        val cols = parts(across, shade.width)
        val rows = parts(down, shade.height)
        return if (cols + rows >= 5) cols to rows else null
    }

    // The number of equal parts whose edges all are such lines.
    private fun parts(change: IntArray, size: Int): Int = (16 downTo 2).firstOrNull { n ->
        // The size of a tile is often rounded down, so what is left over stays at the end.
        listOf(size / n, size / n / 8 * 8).distinct().any { tile -> tile >= 24 && (1 until n).count { sharp(change, it * tile - 1) } >= maxOf(1.0, (n - 1) * 0.85) }
    } ?: 1

    private fun sharp(change: IntArray, at: Int): Boolean {
        if (at < 8 || at > change.size - 9) return false
        val here = (at - 1..at + 1).maxOf { change[it] }
        val around = ((at - 8)..(at - 3)).map { change[it] } + ((at + 3)..(at + 8)).map { change[it] }
        return here >= 8 && here > around.max() * 1.6 && here > around.average() * 2.5
    }
}
