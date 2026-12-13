package com.example.rpgoverlay.domain

import kotlin.math.abs

val Area.canLink get() = text && listMode == ListMode.ROWS && children.isNullOrEmpty()

fun Area.unlinked(id: String) = copy(links=links?.filterNot { it.touches(id) },children = children?.map {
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
    val pairs = mutableMapOf<String,Area>()
    val used = mutableSetOf<String>()
    val byId = fields.associateBy { it.id }
    for (link in connections()) {
        val a = byId.getValue(link.a)
        val b = byId.getValue(link.b)
        if (!a.canLink || !b.canLink || a.id in used || b.id in used) continue
        val (left,right) = if (a.box.x < b.box.x) a to b else b to a
        if (left.box.x+left.box.w > right.box.x ||
            maxOf(a.box.y,b.box.y) >= minOf(a.box.y+a.box.h,b.box.y+b.box.h)) continue
        pairs[left.id] = right
        used.addAll(listOf(a.id,b.id))
    }
    return fields.filterNot { it in pairs.values }.map { left ->
        val right = pairs[left.id] ?: return@map left
        val a = left.box
        val b = right.box
        val x = minOf(a.x,b.x)
        val y = minOf(a.y,b.y)
        val union = Box(x,y,maxOf(a.x+a.w,b.x+b.w)-x,maxOf(a.y+a.h,b.y+b.h)-y)
        left.copy(id=left.id+"+"+right.id,name=left.name+" | "+right.name,box=union,
            children=listOf(left,right),listMode=ListMode.PAIRED,ruleId=null,fallback=null)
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
    val left = column(a)
    val right = column(b)
    // Badge text can sit above the centre of its row. Never cross half a row.
    val pitch = (left.zipWithNext { x,y -> y.center-x.center } +
        right.zipWithNext { x,y -> y.center-x.center }).minOrNull()
    fun near(x: Line,y: Line): Boolean {
        val distance = abs(x.center-y.center)
        return distance <= maxOf(x.height,y.height)*3/2 && (pitch == null || distance*2 < pitch)
    }
    val rows = mutableListOf<Pair<Int,String>>()
    for (x in left) {
        val candidates = right.filter { near(x,it) }
        val y = candidates.singleOrNull()
        if (y != null && left.count { near(it,y) } == 1)
            rows.add(y.center to (x.value+" | "+y.value))
        else if (candidates.isEmpty() && !b.fallback.isNullOrBlank())
            rows.add(x.center to (x.value+" | "+b.fallback))
    }
    if (!a.fallback.isNullOrBlank()) for (y in right) {
        if (left.none { near(it,y) }) rows.add(y.center to (a.fallback+" | "+y.value))
    }
    return rows.sortedBy { it.first }.map { it.second }
}

fun Area.supportsCanvas() = (listOf(this)+children.orEmpty()).all {
    it.grid == null && (it.listMode == null || it.listMode == ListMode.ROWS || it.listMode == ListMode.ICONS) &&
        (it.id == id || it.children.isNullOrEmpty())
}

// Map independent OCR passes back into the common coordinate space.
fun Area.combineColumns(columns: List<Recognition>): Recognition {
    val text = StringBuilder()
    val words = mutableListOf<Word>()
    requireNotNull(children).zip(columns).forEach { (field,scan) ->
        val offset = text.length
        text.append(scan.text).append('\n')
        for (word in scan.words) {
            val b = word.box
            words.add(Word(offset+word.start,offset+word.end,
                b.copy(x=b.x+field.box.x-box.x,y=b.y+field.box.y-box.y)))
        }
    }
    return Recognition(text.toString(),words)
}
