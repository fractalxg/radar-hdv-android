package com.example.rpgoverlay.data.ocr

import android.graphics.Rect
import com.google.mlkit.vision.text.Text

data class HdvListRowItem(
    val nome: String,
    val nomeRect: Rect,
    val iconRect: Rect
)

data class HdvCategoryListResult(
    val categoria: String?,
    val categoriaRect: Rect?,
    val itens: List<HdvListRowItem>,
    val listRegionRect: Rect? = null
)

class HdvCategoryListParser {

    companion object {
        private val BLACKLIST_LISTA = listOf(
            "itens à venda", "itens a venda", "à venda agora", "a venda agora",
            "procure ou selecione", "objetos filtrados"
        )
    }

    fun parseLeftItemList(
        visionText: Text,
        ignoreRect: Rect? = null,
        forcedListBounds: Rect? = null,
        calibration: CalibrationConfig = CalibrationConfig()
    ): HdvCategoryListResult {
        val allLines = visionText.textBlocks
            .flatMap { it.lines }
            .filter { line ->
                val box = line.boundingBox
                box != null &&
                        line.text.isNotBlank() &&
                        (ignoreRect == null || !ignoreRect.contains(box.centerX(), box.centerY()))
            }

        if (allLines.isEmpty()) {
            return HdvCategoryListResult(null, null, emptyList())
        }

        val maxScreenX = allLines.maxOf { it.boundingBox!!.right }.coerceAtLeast(1000)
        val maxScreenY = allLines.maxOf { it.boundingBox!!.bottom }.coerceAtLeast(600)

        val headerItensVenda = allLines.firstOrNull {
            it.text.contains("itens à venda", ignoreCase = true)
        }
        val aVendaAgora = allLines.firstOrNull {
            it.text.equals("À venda agora", ignoreCase = true) ||
                    it.text.equals("A venda agora", ignoreCase = true)
        }

        if (headerItensVenda == null && aVendaAgora == null) {
            return HdvCategoryListResult(null, null, emptyList())
        }

        // Usa a moldura real detectada da janela "Itens à venda" (independe de onde ela foi arrastada)
        val panelMinX: Int
        val panelMaxX: Int
        val defaultBottomY: Int

        if (forcedListBounds != null && forcedListBounds.width() >= 140) {
            panelMinX = (forcedListBounds.left - 4).coerceAtLeast(0)
            panelMaxX = (forcedListBounds.right + 4).coerceAtMost(maxScreenX)
            defaultBottomY = forcedListBounds.bottom - 6
        } else {
            val anchorCx = aVendaAgora?.boundingBox?.centerX() ?: headerItensVenda!!.boundingBox!!.centerX()
            val halfW = (maxScreenX * 0.125f).toInt().coerceAtLeast(160)
            panelMinX = (anchorCx - halfW).coerceAtLeast(0)
            panelMaxX = (anchorCx + halfW).coerceAtMost(maxScreenX)
            defaultBottomY = (maxScreenY * 0.905f).toInt()
        }

        val panelLines = allLines.filter {
            val cx = it.boundingBox!!.centerX()
            cx in panelMinX..panelMaxX
        }.sortedBy { it.boundingBox!!.top }

        val breadcrumbMaxY = aVendaAgora?.boundingBox?.top ?: (maxScreenY * 0.35f).toInt()
        val breadcrumbMinY = headerItensVenda?.boundingBox?.bottom ?: (forcedListBounds?.top ?: 0)

        var categoriaDetectada: String? = null
        var categoriaRect: Rect? = null

        for (line in panelLines) {
            val box = line.boundingBox!!
            if (box.top < breadcrumbMinY || box.bottom > breadcrumbMaxY) continue
            if (line.text.contains(">")) {
                val limpa = limparBreadcrumb(line.text)
                if (limpa != null) {
                    categoriaDetectada = limpa
                    categoriaRect = box
                    break
                }
            }
        }

        if (categoriaDetectada == null || aVendaAgora == null) {
            return HdvCategoryListResult(categoriaDetectada, categoriaRect, emptyList())
        }

        val listTopY = aVendaAgora.boundingBox!!.bottom + 6
        val listBottomY = (defaultBottomY + calibration.listBottomOffset)
            .coerceIn(listTopY + 60, maxScreenY)
        val listRegion = Rect(panelMinX + 4, listTopY, panelMaxX - 4, listBottomY)

        val rowCandidates = panelLines.filter { line ->
            val box = line.boundingBox!!
            box.top >= listTopY + 4 &&
                    box.bottom <= listBottomY - 4 &&
                    isValidListRowName(line.text)
        }

        if (rowCandidates.isEmpty()) {
            return HdvCategoryListResult(categoriaDetectada, categoriaRect, emptyList(), listRegion)
        }

        val diffs = mutableListOf<Int>()
        for (i in 0 until rowCandidates.size - 1) {
            val d = rowCandidates[i + 1].boundingBox!!.centerY() - rowCandidates[i].boundingBox!!.centerY()
            if (d in 34..95) diffs.add(d)
        }
        val rowStep = if (diffs.isNotEmpty()) {
            diffs.sorted()[diffs.size / 4]
        } else {
            (rowCandidates.first().boundingBox!!.height() * 2.2f).toInt().coerceIn(42, 90)
        }

        val baseIconSize = (rowStep * 0.88f).toInt().coerceIn(32, 90)
        val iconSize = (baseIconSize + calibration.listIconSizeOffset).coerceIn(22, 130)

        val rows = mutableListOf<HdvListRowItem>()
        for (line in rowCandidates) {
            val box = line.boundingBox!!
            val nome = line.text.trim()

            val baseRight = (box.left - 12).coerceAtLeast(panelMinX + iconSize + 4)
            val iconRight = (baseRight + calibration.listIconOffsetX).coerceIn(panelMinX + iconSize + 2, panelMaxX)
            val iconLeft = (iconRight - iconSize).coerceAtLeast(panelMinX + 2)

            val baseTop = box.centerY() - iconSize / 2
            val iconTop = (baseTop + calibration.listIconOffsetY).coerceAtLeast(listTopY)
            val iconBottom = (iconTop + iconSize).coerceAtMost(listBottomY)

            if ((iconBottom - iconTop) < (iconSize * 0.72f)) continue

            rows.add(
                HdvListRowItem(
                    nome = nome,
                    nomeRect = box,
                    iconRect = Rect(iconLeft, iconTop, iconRight, iconBottom)
                )
            )
        }

        return HdvCategoryListResult(
            categoria = categoriaDetectada,
            categoriaRect = categoriaRect,
            itens = rows,
            listRegionRect = listRegion
        )
    }

    private fun limparBreadcrumb(raw: String): String? {
        val partes = raw.split(">")
            .map { it.replace(Regex("""^[^a-zA-ZÀ-ÿ]+|^[a-zA-Z]\s+"""), "").trim() }
            .filter { it.length >= 3 && it.any { ch -> ch.isLetter() } }

        if (partes.size < 2) return null
        val grupo = partes[partes.size - 2]
        val sub = partes[partes.size - 1]
        return "$grupo > $sub"
    }

    private fun isValidListRowName(raw: String): Boolean {
        val t = raw.trim()
        if (t.length < 3) return false
        if (t.endsWith("..")) return false
        if (!t.first().isUpperCase()) return false
        if (t.contains('(') || t.contains(')') || t.contains('/') || t.contains('|')) return false
        if (t.all { it.isDigit() || it == ',' || it == '.' }) return false
        val lower = t.lowercase()
        return BLACKLIST_LISTA.none { lower.contains(it) }
    }
}