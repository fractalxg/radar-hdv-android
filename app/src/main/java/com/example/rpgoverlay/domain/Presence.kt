package com.example.rpgoverlay.domain

data class Presence(val visible: Set<String>, val missing: List<Area>)

fun Area.presence(values: Map<String,String>, captured: Set<String>, optional: Set<String>): Presence {
    val fields = outputs()
    val visible = fields.filter { it.id in captured && (!it.text || !values[it.id].isNullOrBlank()) }
        .map { it.id }.toSet()
    return Presence(visible,fields.filterNot { it.id in optional || it.id in visible })
}
