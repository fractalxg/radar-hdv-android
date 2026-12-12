package com.example.rpgoverlay.domain

import kotlin.math.abs

enum class ListMode {
    @com.google.gson.annotations.SerializedName(value = "ROWS", alternate = ["PRICES"])
    ROWS
}

fun Area.withoutRule(id: String): Area = copy(
    ruleId = ruleId?.takeUnless { it == id },
    children = children?.map { it.withoutRule(id) }
)

private val amount = Regex("""[0-9]+(?:[.,][0-9]+)*""")

// ML Kit may return an entire column before the next one.
fun Recognition.rows(width: Int, height: Int): List<String> {
    fun Word.center() = box.y + box.h / 2
    val groups = mutableListOf<MutableList<Word>>()
    for (word in words.sortedBy { it.center() }) {
        val anchor = groups.lastOrNull()?.first()
        if (anchor == null || abs(word.center() - anchor.center()) > maxOf(word.box.h,anchor.box.h)/2)
            groups.add(mutableListOf(word))
        else groups.last().add(word)
    }
    val pairs = groups.count { it.size == 2 && it.all { word -> amount.matches(text.substring(word.start,word.end)) } && it.maxOf { w -> w.box.x } - it.minOf { w -> w.box.x } > width/4 }
    return groups.mapNotNull { group ->
        if (group.any { it.box.y < 0 || it.box.y + it.box.h > height }) return@mapNotNull null
        val sorted = group.sortedBy { it.box.x }
        fun List<Word>.content(separator: String) =
            joinToString(separator) { text.substring(it.start,it.end) }.trim()
        if (pairs == 0) return@mapNotNull sorted.content(" ").ifBlank { null }
        val (left,right) = sorted.partition { it.box.x + it.box.w/2 < width/2 }
        val a = left.content("")
        val b = right.content("")
        if (amount.matches(a) && amount.matches(b)) "$a | $b" else null
    }
}

// OCR sometimes joins a range separator to a digit ("4a 5" vs "4 a 5").
private val rangeSpace = Regex("""(?<=\d)\s*a\s*(?=\d)""")
private val spaces = Regex("""\s+""")
fun String.rowKey() = trim().lowercase().replace(rangeSpace," a ").replace(spaces," ")

class ScrollList {
    private val lines = mutableListOf<String>()
    private val history = mutableListOf<Int>()
    val size get() = lines.size
    val raw get() = lines.joinToString("\n")

    private var candidate = emptyList<String>()
    private var processed = emptyList<String>()
    var gap = false
        private set

    // Require two consecutive matching OCR passes before accepting a changed viewport.
    fun observe(page: List<String>): Boolean {
        val keys = page.map { it.rowKey() }
        if (candidate != keys || page.isEmpty()) {
            candidate = keys
            gap = false
            return false
        }
        if (processed == keys && !gap) return false
        if (gap) return false
        processed = keys
        return append(page, automatic = true) > 0
    }

    fun append(page: List<String>, automatic: Boolean = false): Int {
        gap = false
        val keys = page.map { it.rowKey() }
        val saved = lines.map { it.rowKey() }
        if (page.isEmpty() || saved.asSequence().windowed(page.size).any { it == keys }) return 0
        val overlap = (minOf(lines.size,page.size) downTo 0).first {
            saved.takeLast(it) == keys.take(it)
        }
        if (automatic && lines.isNotEmpty() && overlap == 0) {
            gap = true
            processed = emptyList()
            return 0
        }
        history.add(lines.size)
        lines.addAll(page.drop(overlap))
        return page.size - overlap
    }

    fun undo() {
        val start = history.removeLastOrNull() ?: return
        lines.subList(start,lines.size).clear()
    }

    fun clear() {
        lines.clear()
        history.clear()
        processed = emptyList()
        candidate = emptyList()
        gap = false
    }
}


fun Area.hasList() = outputs().any { it.text && it.listMode != null }
