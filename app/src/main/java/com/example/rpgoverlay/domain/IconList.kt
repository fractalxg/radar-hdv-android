package com.example.rpgoverlay.domain

data class IconList(val count: Int = 8, val horizontal: Boolean = true, val fraction: Boolean = true) {
    fun cells(width: Int, height: Int): List<Box> {
        val layout = ElementGrid(horizontal,count)
        return List(count) { layout.cell(Box(0,0,width,height),it) }
    }

    fun value(first: String, second: String): String {
        fun decode(raw: String): String? {
            if (!fraction) return raw.trim().ifBlank { null }
            val fixed = raw.replace('O','0').replace('o','0').replace('I','1').replace('l','1')
            return requiredCount(fixed)?.toString()
        }
        val candidates = listOfNotNull(decode(first),decode(second)).distinct()
        return candidates.singleOrNull() ?: "?"
    }

    fun rows(ids: List<String>, labels: List<String>, retry: List<String>): List<String> =
        ids.mapIndexedNotNull { i,id ->
            val value = value(labels[i],retry[i])
            if (id.isBlank() && value == "?") null
            else "${i+1}. ${id.ifBlank { "?" }} × $value"
        }
}

fun Recognition.slotLabels(count: Int): List<String> {
    val slots = words.groupBy { (it.box.y+it.box.h/2)/112 }
    return List(count) { i ->
        slots[i].orEmpty().sortedBy { it.box.x }.joinToString(" ") { text.substring(it.start,it.end) }
    }
}

// A linked pair moves as one output. Neither geometry nor linkage changes.
fun Area.moveOutput(index: Int, delta: Int): Area {
    val groups = outputChildren().map {
        if (it.listMode == ListMode.PAIRED) it.children.orEmpty() else listOf(it)
    }.toMutableList()
    if (index !in groups.indices || index+delta !in groups.indices) return this
    groups.add(index+delta,groups.removeAt(index))
    return copy(children=groups.flatten())
}
