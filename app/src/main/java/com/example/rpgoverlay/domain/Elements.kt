package com.example.rpgoverlay.domain

data class ElementGrid(val horizontal: Boolean = false, val count: Int = 4, val key: String? = null) {
    fun cell(box: Box, index: Int): Box {
        val span = if (horizontal) box.w else box.h
        val start = span*index/count
        val length = maxOf(1,span*(index+1)/count-start)
        return if (horizontal) box.copy(x=box.x+start,w=length) else box.copy(y=box.y+start,h=length)
    }
}

fun Area.fieldBounds() = grid?.cell(box,0) ?: box

fun Area.configure(next: ElementGrid): Area {
    val first = fieldBounds()
    val target = next.cell(box,0)
    val resized = if (children.isNullOrEmpty()) children else
        copy(box=first).reframe(target).children
    return copy(grid=next,icons=null,children=resized,text=true,listMode=ListMode.ELEMENTS,ruleId=null)
}

fun Area.elementError(): String? {
    val layout = grid ?: return children.orEmpty().firstNotNullOfOrNull { it.elementError() }
    val fields = children.orEmpty()
    if (fields.isEmpty()) return "Adicione campos ao primeiro elemento."
    if (fields.any { it.name.isBlank() } || fields.map { it.name.rowKey() }.distinct().size != fields.size)
        return "Dê um nome diferente a cada campo."
    if (fields.none { it.id == layout.key }) return "Escolha o identificador da lista."
    if (fields.any { it.box.inside(fieldBounds()) != it.box }) return "Ajuste os campos dentro do primeiro elemento."
    return null
}

data class ElementCell(val index: Int, val field: Area, val crop: Box)

fun Area.elementCells(): List<ElementCell> {
    val layout = grid ?: return emptyList()
    return (0 until layout.count).flatMap { index ->
        val target = layout.cell(box,index)
        children.orEmpty().map { field ->
            val moved = field.box.copy(x=field.box.x+target.x-box.x,y=field.box.y+target.y-box.y).inside(target)
            ElementCell(index,field,moved.copy(x=moved.x-box.x,y=moved.y-box.y))
        }
    }
}

// Never create a row from defaults alone. Missing or duplicate keys require review.
fun Area.elementRows(rows: List<Map<String,String>>, extract: (Area,String) -> String?): List<String> {
    val fields = children.orEmpty().sortedBy { it.id != grid?.key }
    val seen = mutableSetOf<String>()
    return rows.mapNotNull { row ->
        if (fields.none { !row[it.id].isNullOrBlank() }) return@mapNotNull null
        fields.joinToString(" | ") { field ->
            val raw = row[field.id].orEmpty()
            val value = when {
                raw.isBlank() -> field.fallback?.takeIf { field.text }
                field.text -> extract(field,raw)
                else -> raw
            }?.trim().orEmpty()
            val invalid = value.isBlank() || (field.id == grid?.key && !seen.add(value.rowKey()))
            field.name + " = " + if (invalid) "?" else value
        }
    }
}
