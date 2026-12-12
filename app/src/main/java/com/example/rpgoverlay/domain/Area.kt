package com.example.rpgoverlay.domain

import kotlin.math.*

data class Box(val x: Int, val y: Int, val w: Int, val h: Int) {
    fun fit(width: Int, height: Int): Box {
        val wide = w.coerceIn(1, width)
        val high = h.coerceIn(1, height)
        return Box(x.coerceIn(0, width - wide), y.coerceIn(0, height - high), wide, high)
    }

    fun scale(fromW: Int, fromH: Int, width: Int, height: Int): Box {
        val sx = width.toDouble() / fromW
        val sy = height.toDouble() / fromH
        return Box((x*sx).roundToInt(), (y*sy).roundToInt(),
            (w*sx).roundToInt(), (h*sy).roundToInt()).fit(width, height)
    }

    companion object {
        fun between(ax: Int, ay: Int, bx: Int, by: Int, square: Boolean): Box {
            val edge = min(abs(ax-bx), abs(ay-by))
            val dx = if (square) edge * (bx-ax).sign else bx-ax
            val dy = if (square) edge * (by-ay).sign else by-ay
            return Box(ax + min(dx,0), ay + min(dy,0), abs(dx), abs(dy))
        }
    }
}

data class Area(val id: String, val name: String, val text: Boolean, val box: Box,
                val width: Int, val height: Int, val square: Boolean) {
    fun matches(w: Int, h: Int) = (width > height) == (w > h)
    fun bounds(w: Int, h: Int): Box {
        val scaled = box.scale(width, height, w, h)
        return if (square) scaled.copy(h = scaled.w.coerceAtMost(h), w = scaled.w.coerceAtMost(h)).fit(w,h)
        else scaled
    }
}
