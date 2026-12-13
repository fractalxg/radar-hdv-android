package com.example.rpgoverlay.domain

import kotlin.math.abs

data class VisualReference(val width: Int, val height: Int, val offsets: IntArray, val colors: IntArray)
data class Location(val box: Box?, val ambiguous: Boolean = false)

class Locator(private val pixels: IntArray, private val width: Int, private val height: Int) {
    private fun distance(a: Int,b: Int): Int =
        abs((a shr 16 and 255)-(b shr 16 and 255)) +
        abs((a shr 8 and 255)-(b shr 8 and 255)) + abs((a and 255)-(b and 255))

    // The values inside child fields can change while the surrounding UI stays put.
    fun learnArea(area: Area): VisualReference? {
        val region = area.box
        val dynamic = if (area.grid == null) area.children.orEmpty().map { it.box } else emptyList()
        val stable = linkedSetOf<Int>()
        fun sample(x: Int, y: Int) {
            if (dynamic.none { region.x+x in it.x until it.x+it.w &&
                    region.y+y in it.y until it.y+it.h }) stable.add(y*region.w+x)
        }
        for (i in 0 until 32) {
            val x = (2*i+1)*region.w/64
            val y = (2*i+1)*region.h/64
            val dx = minOf(2,region.w/4)
            val dy = minOf(2,region.h/4)
            sample(x,dy)
            sample(x,region.h-1-dy)
            sample(dx,y)
            sample(region.w-1-dx,y)
        }
        for (i in 0 until 320) sample((2*(i%20)+1)*region.w/40,(2*(i/20)+1)*region.h/32)
        return if (stable.size >= 24) reference(region,stable.toIntArray()) else null
    }

    // Sample only the selected area. Prefer distinctive pixels for early rejection.
    fun learn(rect: Box): VisualReference? {
        val cols = minOf(20,rect.w)
        val rows = minOf(16,rect.h)
        val offsets = IntArray(cols*rows) { i ->
            val x = (2*(i%cols)+1)*rect.w/(2*cols)
            val y = (2*(i/cols)+1)*rect.h/(2*rows)
            y*rect.w+x
        }
        return reference(rect,offsets)
    }

    private fun reference(rect: Box, offsets: IntArray): VisualReference? {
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

    // Earlier versions ranked individual colours. Several of the strongest
    // points can all belong to the same changing icon. Spread the vote.
    private fun landmarks(ref: VisualReference): IntArray {
        val cells = mutableSetOf<Int>()
        val groups = Array(4) { mutableListOf<Int>() }
        for (i in ref.offsets.indices step 2) {
            val p = ref.offsets[i]
            val cell = (p%ref.width)*4/ref.width + (p/ref.width)*4/ref.height*4
            val quadrant = (cell%4)/2 + (cell/8)*2
            if (cells.add(cell)) groups[quadrant].add(i)
        }
        return groups.flatMap { it.take(2) }.toIntArray()
    }

    private fun aligned(base: Int, steps: IntArray, colors: IntArray, points: IntArray): Boolean {
        var needed = minOf(4,points.size)
        for (i in points.indices) {
            val k = points[i]
            if (distance(pixels[base+steps[k]],colors[k]) <= 60 && --needed == 0) return true
            if (points.size-i-1 < needed) return false
        }
        return false
    }

    // A panel covering an optional field can hide a small part of a known
    // frame. Verify only unobscured samples, never guess a new location.
    fun visiblePartMatches(ref: VisualReference, box: Box, cover: Box): Boolean {
        if (box.w != ref.width || box.h != ref.height) return false
        val keep = ref.offsets.indices.filter { i ->
            val offset = ref.offsets[i]
            box.x+offset%box.w !in cover.x until cover.x+cover.w ||
                box.y+offset/box.w !in cover.y until cover.y+cover.h
        }
        if (keep.size == ref.offsets.size || keep.size < maxOf(24,ref.offsets.size*2/3)) return false
        val partial = ref.copy(offsets=keep.map { ref.offsets[it] }.toIntArray(),
            colors=keep.map { ref.colors[it] }.toIntArray())
        return stillAt(partial,box,null)
    }

    fun stillAt(ref: VisualReference, box: Box, excluded: Box?): Boolean {
        if (box.w != ref.width || box.h != ref.height || box.x < 0 || box.y < 0 ||
            box.x+box.w > width || box.y+box.h > height) return false
        if (excluded != null && box.x < excluded.x+excluded.w && box.x+box.w > excluded.x &&
            box.y < excluded.y+excluded.h && box.y+box.h > excluded.y) return false
        val steps = IntArray(ref.offsets.size) { ref.offsets[it]/box.w*width + ref.offsets[it]%box.w }
        if (!aligned(box.y*width+box.x,steps,ref.colors,landmarks(ref))) return false
        val limit = 25*ref.colors.size
        var error = 0
        for (i in ref.offsets.indices) {
            val offset = ref.offsets[i]
            error += minOf(120,distance(pixels[(box.y+offset/box.w)*width + box.x+offset%box.w],ref.colors[i]))
            if (error > limit) return false
        }
        return true
    }

    fun find(ref: VisualReference, excluded: Box? = null): Location {
        val w = ref.width
        val h = ref.height
        val steps = IntArray(ref.offsets.size) { ref.offsets[it]/w*width + ref.offsets[it]%w }
        val colors = ref.colors
        val points = landmarks(ref)
        val limit = 30 * colors.size
        var best = limit+1
        var second = Int.MAX_VALUE
        var match: Box? = null
        for (y in 0..height-h) {
            candidate@ for (x in 0..width-w) {
                val base = y*width+x
                if (!aligned(base,steps,colors,points)) continue
                if (excluded != null && x < excluded.x+excluded.w && x+w > excluded.x &&
                    y < excluded.y+excluded.h && y+h > excluded.y) continue
                var error = 0
                for (i in steps.indices) {
                    error += minOf(120,distance(pixels[base+steps[i]],colors[i]))
                    if (error >= minOf(limit+1,best+5*colors.size+1))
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
