package com.example.rpgoverlay.domain

data class FieldLink(val a: String, val b: String) {
    fun touches(id: String) = a == id || b == id
    fun matches(x: String,y: String) = x != y && touches(x) && touches(y)
}

// Read old column links in place. New links are undirected and scoped to the frame.
fun Area.connections(): List<FieldLink> {
    val fields = children.orEmpty()
    val ids = fields.map { it.id }.toSet()
    val legacy = fields.mapNotNull { field -> field.linkedTo?.let { FieldLink(it,field.id) } }
    return (legacy + links.orEmpty()).filter { it.a != it.b && it.a in ids && it.b in ids }
        .distinctBy { setOf(it.a,it.b) }
}

fun Area.toggleLink(from: String,to: String): Area {
    val ids = children.orEmpty().map { it.id }
    if (from == to || from !in ids || to !in ids) return this
    if (connections().none { it.matches(from,to) })
        return copy(links=links.orEmpty()+FieldLink(from,to))
    return copy(children=children?.map { field ->
        if (field.linkedTo != null && FieldLink(field.id,field.linkedTo).matches(from,to))
            field.copy(linkedTo=null) else field
    },links=links?.filterNot { it.matches(from,to) }?.ifEmpty { null })
}

fun Area.linkedImages() = children.orEmpty().filter { field ->
    !field.text && connections().any { it.touches(field.id) }
}

// Keep connections to other fields visible even when two columns share an output.
fun Area.associations(field: Area): String {
    val ids = if (field.listMode == ListMode.PAIRED) field.children.orEmpty().map { it.id }
        else listOf(field.id)
    val neighbors = connections().flatMap { edge ->
        if (ids.any(edge::touches)) listOf(edge.a,edge.b) else emptyList()
    }.toSet() - ids.toSet()
    return children.orEmpty().filter { it.id in neighbors }.joinToString(", ") { it.name }
}

fun Area.duplicateField(selected: Area, newId: String): Area {
    val fields = children.orEmpty()
    val source = fields.single { it.id == selected.id }
    require(source.children.isNullOrEmpty())
    val names = fields.map { it.name.trim().lowercase() }.toSet()
    val name = generateSequence(2) { it+1 }.map { source.name.trim().ifBlank { "Campo" }+" "+it }
        .first { it.lowercase() !in names }
    val b = source.box
    val candidates = listOf(b.copy(x=b.x+b.w+8),b.copy(y=b.y+b.h+8),
        b.copy(x=b.x-b.w-8),b.copy(y=b.y-b.h-8),
        b.copy(x=b.x+24,y=b.y+24),b.copy(x=b.x-24,y=b.y-24)).map { it.inside(box) }
    fun overlap(c: Box) = fields.sumOf { field ->
        val a = field.box
        maxOf(0,minOf(a.x+a.w,c.x+c.w)-maxOf(a.x,c.x)) *
            maxOf(0,minOf(a.y+a.h,c.y+c.h)-maxOf(a.y,c.y))
    }
    val target = candidates.filter { it != b }.minByOrNull(::overlap) ?: b
    return withChild(source.copy(id=newId,name=name,box=target,linkedTo=null,links=null))
}
