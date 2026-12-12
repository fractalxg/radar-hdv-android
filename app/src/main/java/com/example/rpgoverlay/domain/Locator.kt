package com.example.rpgoverlay.domain

import kotlin.math.abs

data class VisualReference(val width: Int, val height: Int, val offsets: IntArray, val colors: IntArray)
data class Location(val box: Box?, val ambiguous: Boolean = false)

class Locator(private val pixels: IntArray, private val width: Int, private val height: Int) {
    private fun distance(a: Int,b: Int): Int =
        abs((a shr 16 and 255)-(b shr 16 and 255)) +
        abs((a shr 8 and 255)-(b shr 8 and 255)) + abs((a and 255)-(b and 255))

    // Sample only the selected area. Prefer distinctive pixels for early rejection.
    fun learn(rect: Box): VisualReference? {
        val cols = minOf(20,rect.w)
        val rows = minOf(16,rect.h)
        val offsets = IntArray(cols*rows) { i ->
            val x = (2*(i%cols)+1)*rect.w/(2*cols)
            val y = (2*(i/cols)+1)*rect.h/(2*rows)
            y*rect.w+x
        }
        val colors = offsets.map { pixels[(rect.y+it/rect.w)*width+rect.x+it%rect.w] }
        val mean = listOf(16,8,0).sumOf { shift ->
            (colors.sumOf { it shr shift and 255 } / colors.size) shl shift
        }
        val ranked = colors.indices.sortedByDescending { distance(colors[it],mean) }
        if (ranked.count { distance(colors[it],mean) >= 65 } < 6) return null
        // Interleave contrasting and typical colors to reject homogeneous backgrounds.
        val order = ranked.indices.map { ranked[if (it%2 == 0) it/2 else ranked.lastIndex-it/2] }
        return VisualReference(rect.w,rect.h,order.map { offsets[it] }.toIntArray(),
            order.map { colors[it] }.toIntArray())
    }

    fun find(ref: VisualReference, excluded: Box? = null): Location {
        val w = ref.width
        val h = ref.height
        val steps = IntArray(ref.offsets.size) { ref.offsets[it]/w*width + ref.offsets[it]%w }
        val colors = ref.colors
        val limit = 36 * colors.size
        var best = limit+1
        var second = Int.MAX_VALUE
        var match: Box? = null
        for (y in 0..height-h) {
            candidate@ for (x in 0..width-w) {
                val base = y*width+x
                // Two independent landmarks keep one changed pixel from vetoing a match.
                if (distance(pixels[base+steps[0]],colors[0]) > 96 &&
                    distance(pixels[base+steps[4]],colors[4]) > 96) continue
                if (excluded != null && x < excluded.x+excluded.w && x+w > excluded.x &&
                    y < excluded.y+excluded.h && y+h > excluded.y) continue
                var error = 0
                for (i in steps.indices) {
                    error += minOf(180,distance(pixels[base+steps[i]],colors[i]))
                    if (error > limit || (i == 7 && error > 480) || (i == 31 && error > 1500))
                        continue@candidate
                }
                val previous = match
                val separate = previous != null &&
                    (abs(previous.x-x) >= maxOf(3,w/4) || abs(previous.y-y) >= maxOf(3,h/4))
                if (error < best) {
                    if (separate) second = best
                    best = error
                    match = Box(x,y,w,h)
                } else if (separate) second = minOf(second,error)
            }
        }
        return if (match != null && second <= best + 5*colors.size) Location(null,true)
            else Location(match)
    }
}
