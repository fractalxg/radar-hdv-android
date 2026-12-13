package com.example.rpgoverlay.domain

import kotlin.math.abs

enum class ListMode {
    @com.google.gson.annotations.SerializedName(value = "ROWS", alternate = ["PRICES"])
    ROWS, LOTS, RECIPE, ELEMENTS, PAIRED, ICONS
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
    // A thousands separator can be recognized as an independent word.
    fun Word.centerX() = box.x + box.w / 2
    val pairs = groups.any { group ->
        group.any { it.centerX() < width * 0.4 } && group.any { it.centerX() > width * 0.6 } &&
            group.all { word -> text.substring(word.start,word.end).all { it.isDigit() || it in ",." } }
    }
    val typical = words.map { it.box.h }.sorted().let { it.getOrNull(it.size/2) ?: 0 }
    return groups.mapNotNull { group ->
        if (group.any { it.box.y < 0 || it.box.y + it.box.h > height }) return@mapNotNull null
        if (group.all { it.box.h < typical * 0.65 } &&
            group.any { it.box.y <= 1 || it.box.y + it.box.h >= height - 1 }) return@mapNotNull null
        val sorted = group.sortedBy { it.box.x }
        fun List<Word>.content(separator: String) =
            joinToString(separator) { text.substring(it.start,it.end) }.trim()
        if (!pairs) return@mapNotNull sorted.content(" ").ifBlank { null }
        val (left,right) = sorted.partition { it.centerX() < width/2 }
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
    private val history = mutableListOf<Pair<Int,Int>>()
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

    fun contains(page: List<String>): Boolean {
        val keys = page.map { it.rowKey() }
        return keys.isNotEmpty() && lines.asSequence().map { it.rowKey() }.windowed(keys.size).any { it == keys }
    }

    fun append(page: List<String>, automatic: Boolean = false): Int {
        gap = false
        val keys = page.map { it.rowKey() }
        val saved = lines.map { it.rowKey() }
        if (page.isEmpty() || saved.asSequence().windowed(page.size).any { it == keys }) return 0
        val overlap = (minOf(lines.size,page.size) downTo 0).first {
            saved.takeLast(it) == keys.take(it)
        }
        val reverse = (minOf(lines.size,page.size) downTo 0).first {
            saved.take(it) == keys.takeLast(it)
        }
        if (reverse > overlap) {
            val count = page.size - reverse
            history.add(0 to count)
            lines.addAll(0,page.take(count))
            return count
        }
        if (automatic && lines.isNotEmpty() && overlap == 0) {
            gap = true
            processed = emptyList()
            return 0
        }
        history.add(lines.size to (page.size - overlap))
        lines.addAll(page.drop(overlap))
        return page.size - overlap
    }

    fun undo() {
        val (start,count) = history.removeLastOrNull() ?: return
        lines.subList(start,start+count).clear()
    }

    fun clear() {
        lines.clear()
        history.clear()
        processed = emptyList()
        candidate = emptyList()
        gap = false
    }
}


// A default fills absent cells in a snapshot. Carrying those rows forward
// would mix offers across resources when the definition has no name field.
fun Area.accumulatesRows() = listMode == ListMode.ROWS ||
    (listMode == ListMode.PAIRED && children.orEmpty().none { !it.fallback.isNullOrBlank() })

fun Area.hasList() = outputs().any { it.text && it.accumulatesRows() }

fun Area.identityField(): Area? {
    val simple = outputs().filter { it.text && it.listMode == null }
    return simple.firstOrNull { it.name.rowKey() in setOf("nome","nome do item","item","name") }
        ?: simple.firstOrNull { it.name.rowKey().startsWith("nome ") }
}

enum class FrameState { INACTIVE, CHECKING, SAME, NEW }

class ItemSession {
    var item: String? = null
        private set
    private var pending: String? = null

    fun accept(name: String, complete: Boolean): FrameState {
        val key = name.rowKey()
        if (!complete || key.isBlank()) {
            pending = null
            return FrameState.INACTIVE
        }
        if (key == item) {
            pending = null
            return FrameState.SAME
        }
        if (item != null && pending != key) {
            pending = key
            return FrameState.CHECKING
        }
        pending = null
        item = key
        return FrameState.NEW
    }
}
