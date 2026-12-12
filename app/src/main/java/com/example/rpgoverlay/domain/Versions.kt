package com.example.rpgoverlay.domain

internal fun isNewer(tag: String, installed: String): Boolean {
    fun parts(s: String) = Regex("""v(\d+)\.(\d+)\.(\d+)""")
        .matchEntire(s)?.groupValues?.drop(1)?.map { it.toIntOrNull() ?: return@map -1 }
    val a = parts(tag) ?: return false
    val b = parts("v$installed") ?: return false
    if (-1 in a || -1 in b) return false
    val index = a.indices.firstOrNull { a[it] != b[it] } ?: return false
    return a[index] > b[index]
}
