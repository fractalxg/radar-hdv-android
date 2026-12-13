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
                val width: Int, val height: Int, val square: Boolean, val children: List<Area>? = null, val ruleId: String? = null, val listMode: ListMode? = null,
                val grid: ElementGrid? = null, val fallback: String? = null, val linkedTo: String? = null, val icons: IconList? = null, val links: List<FieldLink>? = null) {
    fun matches(w: Int, h: Int) = (width > height) == (w > h)
    fun bounds(w: Int, h: Int): Box {
        val scaled = box.scale(width, height, w, h)
        return if (square) scaled.copy(h = scaled.w.coerceAtMost(h), w = scaled.w.coerceAtMost(h)).fit(w,h)
        else scaled
    }
}

fun Box.inside(parent: Box, square: Boolean = false): Box {
    val edge = minOf(w,h,parent.w,parent.h)
    val local = Box(x-parent.x,y-parent.y,if (square) edge else w,if (square) edge else h)
        .fit(parent.w,parent.h)
    return local.copy(x=local.x+parent.x,y=local.y+parent.y)
}

// Keep each child anchored to its parent, including when an ancestor moves.
fun Area.reframe(target: Box, screenW: Int = width, screenH: Int = height): Area {
    val nested = children?.map { child ->
        val local = child.box.copy(x=child.box.x-box.x,y=child.box.y-box.y)
            .scale(box.w,box.h,target.w,target.h)
        val projected = local.copy(x=local.x+target.x,y=local.y+target.y).inside(target,child.square)
        child.reframe(projected,screenW,screenH)
    }
    return copy(box=target,width=screenW,height=screenH,children=nested)
}

fun Area.withChild(child: Area): Area {
    val updated = children.orEmpty().toMutableList()
    val index = updated.indexOfFirst { it.id == child.id }
    if (index == -1) updated.add(child) else updated[index] = child
    return copy(children=updated)
}

fun Area.outputs(): List<Area> =
    if (grid != null || listMode == ListMode.PAIRED || children.isNullOrEmpty()) listOf(this) else outputChildren().flatMap { it.outputs() }

data class Word(val start: Int, val end: Int, val box: Box)

data class Recognition(val text: String, val words: List<Word>) {
    fun selection(first: Int, last: Int, parent: Box): Box? {
        val hits = words.filter { it.start <= maxOf(first,last) && it.end > minOf(first,last) }
        if (hits.isEmpty()) return null
        val left = hits.minOf { it.box.x }
        val top = hits.minOf { it.box.y }
        val right = hits.maxOf { it.box.x+it.box.w }
        val bottom = hits.maxOf { it.box.y+it.box.h }
        // Leave a small margin for the next recognition pass.
        return Box(parent.x+left-2,parent.y+top-2,maxOf(8,right-left+4),maxOf(8,bottom-top+4))
            .inside(parent)
    }
}

// Legacy definitions can contain unnamed children and locked squares.
fun Area.editable(): Area = copy(square=false, children=children?.map { it.editable() })

data class Guide(val area: Area, val label: String, val depth: Int)

fun Area.guides(depth: Int = 0, index: Int = 0): List<Guide> = buildList {
    add(Guide(this@guides, name.ifBlank { "Campo " + (index+1) },depth))
    children.orEmpty().forEachIndexed { i, child -> addAll(child.guides(depth+1,i)) }
}

fun Area.namedOutputs(prefix: String = ""): List<Pair<String, Area>> {
    if (grid != null || listMode == ListMode.PAIRED || children.isNullOrEmpty()) return listOf(prefix to this)
    return outputChildren().flatMapIndexed { index, child ->
        val related = associations(child)
        val label = child.name.ifBlank { "Campo " + (index+1) } +
            if (related.isEmpty()) "" else " ↔ $related"
        child.namedOutputs(if (prefix.isEmpty()) label else "$prefix › $label")
    }
}
