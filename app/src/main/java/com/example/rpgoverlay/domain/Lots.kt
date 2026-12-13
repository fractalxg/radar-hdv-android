package com.example.rpgoverlay.domain

import kotlin.math.abs

private val price = Regex("""(?:[0-9]+|[0-9]{1,3}(?:[.,][0-9]{3})+)""")

// The icon spans the first fifth of the table. Its label sits above the price baseline.
fun Recognition.lots(width: Int): List<String> {
    fun Word.x() = box.x + box.w / 2
    fun Word.y() = box.y + box.h / 2
    fun List<Word>.digits() = sortedBy { it.x() }.joinToString("") {
        text.substring(it.start,it.end).filterNot(Char::isWhitespace)
    }
    val (badges, amounts) = words.partition { it.x() < width * .21 }
    val rows = mutableListOf<MutableList<Word>>()
    for (word in amounts.sortedBy { it.y() }) {
        val anchor = rows.lastOrNull()?.first()
        if (anchor == null || abs(anchor.y()-word.y()) > width * .045)
            rows.add(mutableListOf(word))
        else rows.last().add(word)
    }
    if (rows.size !in 1..4) return emptyList()
    val labels = List(rows.size) { mutableListOf<Word>() }
    for (badge in badges) {
        val index = rows.indices.minBy { abs(rows[it].first().y() - badge.y()) }
        if (abs(rows[index].first().y()-badge.y()) > width * .062) return emptyList()
        labels[index].add(badge)
    }
    val offers = sortedMapOf<Int,String>()
    for ((index,row) in rows.withIndex()) {
        val (gems,coins) = row.partition { it.x() < width * .60 }
        val g = gems.digits()
        val k = coins.digits()
        if (!price.matches(g) || !price.matches(k)) return emptyList()
        val count = when (labels[index].digits()) {
            "", "1" -> 1
            "10" -> 10
            "100" -> 100
            "1000", "1.000", "1,000" -> 1000
            else -> return emptyList()
        }
        if (count in offers) return emptyList()
        offers[count] = "×$count | $g G | $k K"
    }
    return offers.values.toList()
}
