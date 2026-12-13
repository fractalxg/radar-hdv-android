package com.example.rpgoverlay.domain

import java.util.UUID

// Reference frame starts at the item's name bar and ends below the average price.
fun Area.recipeLayout(): Area {
    fun field(label: String, rect: Box, text: Boolean, mode: ListMode? = null): Area {
        val local = rect.scale(1000,1000,box.w,box.h)
        return Area(UUID.randomUUID().toString(),label,text,
            local.copy(x=box.x+local.x,y=box.y+local.y).inside(box),width,height,false,listMode=mode)
    }
    return copy(text=false,children=listOf(
        field("Nome",Box(5,0,790,58),true),
        field("Ícone do item",Box(12,128,370,245),false),
        field("Ingredientes",Box(0,760,995,116),true,ListMode.RECIPE)
    ))
}

private val ratio = Regex("""[0-9]+\+?[/／]([0-9]{1,5})""")
fun requiredCount(label: String): Int? = ratio.matchEntire(label.filterNot { it.isWhitespace() })
    ?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it > 0 }

fun Recognition.recipeRows(occupied: Set<Int>): List<String> {
    val slots = words.groupBy { (it.box.y + it.box.h/2) / 112 }
    val counts = (0..7).map { i ->
        requiredCount(slots[i].orEmpty().sortedBy { it.box.x }.joinToString("") { text.substring(it.start,it.end) })
    }
    val last = counts.indices.lastOrNull { it in occupied || counts[it] != null } ?: return emptyList()
    return (0..last).map { "Recurso ${it+1} × ${counts[it] ?: "?"}" }
}

fun validRecipe(value: String): Boolean {
    val lines = value.trim().lines()
    return lines.size in 1..8 && lines.withIndex().all { (i,line) ->
        Regex("Recurso ${i+1} × [1-9][0-9]{0,4}").matches(line.trim())
    }
}
