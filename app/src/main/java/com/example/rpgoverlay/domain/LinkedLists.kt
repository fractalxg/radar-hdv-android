package com.example.rpgoverlay.domain

import kotlin.math.abs

val Area.canLink get() = text && listMode == ListMode.ROWS && children.isNullOrEmpty()

fun Area.unlinked(id: String) = copy(children = children?.map {
    if (it.id == id || it.linkedTo == id) it.copy(linkedTo=null) else it
})

fun Area.linkColumns(from: String, to: String): Area {
    val clean = unlinked(from).unlinked(to)
    val fields = clean.children.orEmpty().filter { it.canLink && (it.id == from || it.id == to) }
    if (fields.size != 2) return this
    val left = fields.minBy { it.box.x }
    val right = fields.first { it != left }
    if (left.box.x+left.box.w > right.box.x ||
        maxOf(left.box.y,right.box.y) >= minOf(left.box.y+left.box.h,right.box.y+right.box.h)) return this
    return clean.withChild(right.copy(linkedTo=left.id))
}

// Keep both editable boxes; only the projection used by reading and storage is combined.
fun Area.outputChildren(): List<Area> {
    val fields = children.orEmpty()
    val pairs = fields.filter { it.canLink && it.linkedTo != null &&
        fields.any { left -> left.id == it.linkedTo && left.canLink } }.associateBy { it.linkedTo }
    return fields.filterNot { it in pairs.values }.map { left ->
        val right = pairs[left.id] ?: return@map left
        val a = left.box
        val b = right.box
        val x = minOf(a.x,b.x)
        val y = minOf(a.y,b.y)
        val union = Box(x,y,maxOf(a.x+a.w,b.x+b.w)-x,maxOf(a.y+a.h,b.y+b.h)-y)
        left.copy(id=left.id+"+"+right.id,name=left.name+" | "+right.name,box=union,
            children=listOf(left,right),listMode=ListMode.PAIRED,ruleId=null)
    }
}

private data class Line(val center: Int,val height: Int,val value: String)

fun Recognition.pairedRows(pair: Area, extract: (Area,String) -> String?): List<String> {
    fun Word.y() = box.y+box.h/2
    fun column(field: Area): List<Line> {
        val b = field.box
        val crop = pair.box
        val groups = mutableListOf<MutableList<Word>>()
        for (word in words.sortedBy { it.y() }) {
            val x = crop.x + word.box.x + word.box.w/2
            if (x !in b.x until b.x+b.w || crop.y+word.y() !in b.y until b.y+b.h) continue
            val first = groups.lastOrNull()?.first()
            if (first == null || word.y()-first.y() > maxOf(first.box.h,word.box.h)/2)
                groups.add(mutableListOf(word))
            else groups.last().add(word)
        }
        return groups.mapNotNull { group ->
            val raw = group.sortedBy { it.box.x }.joinToString(" ") { text.substring(it.start,it.end) }
            val value = extract(field,raw)?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            Line(group.sumOf { it.y() } / group.size,group.maxOf { it.box.h },value)
        }
    }
    val (a,b) = requireNotNull(pair.children)
    val right = column(b).toMutableList()
    return column(a).mapNotNull { left ->
        val match = right.singleOrNull { abs(it.center-left.center) <= maxOf(it.height,left.height)*2/3 }
            ?: return@mapNotNull null
        right.remove(match)
        left.value+" | "+match.value
    }
}

fun Area.supportsCanvas() = (listOf(this)+children.orEmpty()).all {
    it.grid == null && (it.listMode == null || it.listMode == ListMode.ROWS) &&
        (it.id == id || it.children.isNullOrEmpty())
}
