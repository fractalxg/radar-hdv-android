package com.example.rpgoverlay.data.ocr

import android.graphics.Rect
import com.google.mlkit.vision.text.Text
import kotlin.math.abs

data class HdvPriceEntry(
    val quantidadeLote: Int,
    val precoKamas: Long
)

data class ParsedEffectStat(
    val nome: String,
    val min: Int,
    val max: Int,
    val isRange: Boolean,
    val rect: Rect
)

data class HdvItemCapture(
    val nomeItem: String?,
    val nivel: Int,
    val iconRect: Rect?,
    val precosLote: List<HdvPriceEntry>,
    val precoMedioJogo: Long?,
    val stats: List<ParsedEffectStat> = emptyList(),
    val statsRegionRect: Rect? = null,
    val pricesRegionRect: Rect? = null,
    val isListingSelected: Boolean = false,
    val selectedListingPrice: Long? = null,
    val selectedButtonRect: Rect? = null,
    val nomeRect: Rect? = null,
    val precosRects: List<Pair<Long, Rect>> = emptyList(),
    val unmatchedStatLines: List<Pair<String, Rect>> = emptyList()
)

class HdvPriceParser {

    companion object {
        private val REGEX_NIVEL = Regex("""n[ií]v\.?\s*(\d+)""", RegexOption.IGNORE_CASE)
        private val REGEX_PODS = Regex("""\b\d+\s*pods?\b""", RegexOption.IGNORE_CASE)

        private val REGEX_STAT_RANGE = Regex(
            """^\+?\s*(-?\d+)\s*%?\s*[aà]\s*(-?\d+)\s*(%?)\s+(?:de\s+|d['’]\s*)?([a-zA-ZÀ-ÿ\s]+?)[\s\.:]*$""",
            RegexOption.IGNORE_CASE
        )

        private val REGEX_STAT_SINGLE = Regex(
            """^\+?\s*(-?\d+)\s*(%?)\s+(?:de\s+|d['’]\s*)?([a-zA-ZÀ-ÿ\s]+?)[\s\.:]*$""",
            RegexOption.IGNORE_CASE
        )

        private val REGEX_STAT_FILTER = Regex(
            """^\+?\s*-?\d+\s*%?\s*(?:[aà]\s*-?\d+\s*%?\s+)?(?:de\s+)?(?:vitalidade|força|forca|inteligência|inteligencia|sorte|agilidade|sabedoria|dano|danos|cura|curas|alcance|crítico|critico|críticos|invocação|invocações|invocacoes|iniciativa|resistência|resistencia|prospecção|fuga|trava|bloqueio|esquiva|retirada|potência|empuxo|pods?)\b""",
            RegexOption.IGNORE_CASE
        )

        private val VALID_STAT_KEYWORDS = listOf(
            "vitalidade", "força", "forca", "inteligência", "inteligencia",
            "sorte", "agilidade", "sabedoria", "pa", "pm", "alcance", "po",
            "dano", "danos", "cura", "curas", "crítico", "critico", "críticos",
            "invocação", "invocações", "invocacoes", "iniciativa",
            "prospecção", "prospeccao", "fuga", "trava", "bloqueio",
            "esquiva", "retirada", "resistência", "resistencia",
            "potência", "potencia", "empuxo"
        )

        private val REGEX_PRECO_MEDIO_PAR = Regex(
            """pre[çc]o\s*m[eé]dio\s*:?\s*[\d.,]+\s*g\s*/\s*([\d.,\s]+)\s*k""",
            RegexOption.IGNORE_CASE
        )
        private val REGEX_NUMBER = Regex("""\d{1,3}(?:[.,\s]\d{3})+|\d+""")

        private val BLACKLIST_TITULOS = listOf(
            "itens à venda", "itens a venda", "à venda agora", "a venda agora",
            "efeitos", "condições", "condicoes", "inventário", "inventario",
            "comprar", "vender", "preço médio", "preco medio", "receita",
            "dofus touch", "forjamagia", "mercado", "categoria",
            "todas as categorias", "filtrar", "objetos filtrados", "ingredientes",
            "você não pode criar", "procure ou selecione"
        )
    }

    private data class CenterBounds(
        val minX: Float,
        val maxX: Float,
        val maxScreenX: Float,
        val maxScreenY: Float
    )

    private fun extractValidLines(visionText: Text, ignoreRect: Rect?): List<Text.Line> {
        return visionText.textBlocks
            .flatMap { it.lines }
            .filter { line ->
                val box = line.boundingBox
                box != null &&
                        line.text.isNotBlank() &&
                        (ignoreRect == null || !ignoreRect.contains(box.centerX(), box.centerY()))
            }
    }

    private fun resolveBounds(allLines: List<Text.Line>, forcedBounds: Rect?): CenterBounds {
        val maxScreenX = allLines.maxOf { it.boundingBox!!.right }.toFloat().coerceAtLeast(1000f)
        val maxScreenY = allLines.maxOf { it.boundingBox!!.bottom }.toFloat().coerceAtLeast(600f)

        if (forcedBounds != null && forcedBounds.width() >= 200) {
            return CenterBounds(
                minX = (forcedBounds.left - 14).coerceAtLeast(0).toFloat(),
                maxX = (forcedBounds.right + 12).coerceAtMost(maxScreenX.toInt()).toFloat(),
                maxScreenX = maxScreenX,
                maxScreenY = maxScreenY
            )
        }

        // Fallback ancorado nas abas do próprio painel (funciona em qualquer posição da tela)
        val condicoesLine = allLines.lastOrNull {
            it.text.equals("Condições", ignoreCase = true) ||
                    it.text.equals("Condicoes", ignoreCase = true)
        }
        val efeitosLine = allLines.lastOrNull { it.text.equals("Efeitos", ignoreCase = true) }
        val podsLine = allLines.lastOrNull { REGEX_PODS.containsMatchIn(it.text) }

        val centerMaxX = (condicoesLine?.boundingBox?.right?.toFloat()?.plus(35f)
            ?: efeitosLine?.boundingBox?.right?.toFloat()?.plus(160f)
            ?: (maxScreenX * 0.65f))
            .coerceAtMost(maxScreenX)

        val estimatedPanelW = maxScreenX * 0.32f
        val centerMinX = (podsLine?.boundingBox?.left?.toFloat()?.minus(90f)
            ?: (centerMaxX - estimatedPanelW))
            .coerceAtLeast(0f)

        return CenterBounds(centerMinX, centerMaxX, maxScreenX, maxScreenY)
    }

    fun parseMarketItem(
        visionText: Text,
        ignoreRect: Rect? = null,
        forcedBounds: Rect? = null,
        calibration: CalibrationConfig = CalibrationConfig()
    ): HdvItemCapture {
        val allLines = extractValidLines(visionText, ignoreRect)
        if (allLines.isEmpty()) {
            return HdvItemCapture(null, 1, null, emptyList(), null)
        }

        val bounds = resolveBounds(allLines, forcedBounds)
        val centerLines = allLines.filter { line ->
            line.boundingBox!!.centerX().toFloat() in bounds.minX..bounds.maxX
        }.sortedBy { it.boundingBox!!.top }

        val podsLine = centerLines.lastOrNull { REGEX_PODS.containsMatchIn(it.text) }
        val efeitosLine = centerLines.lastOrNull { it.text.equals("Efeitos", ignoreCase = true) }
        val nivelLine = centerLines.lastOrNull { REGEX_NIVEL.containsMatchIn(it.text) }

        var nivelDetectado: Int? = null
        var precoMedioHdv: Long? = null

        for (line in centerLines) {
            val txt = line.text.trim()
            if (nivelDetectado == null) {
                REGEX_NIVEL.find(txt)?.let {
                    nivelDetectado = it.groupValues[1].toIntOrNull()
                }
            }
            REGEX_PRECO_MEDIO_PAR.find(txt)?.let {
                precoMedioHdv = parseKamasNumber(it.groupValues[1])
            }
        }

        if (nivelDetectado == null || (podsLine == null && efeitosLine == null)) {
            return HdvItemCapture(null, 1, null, emptyList(), null)
        }

        val nomeEncontrado = detectarNomeItem(centerLines, nivelLine, podsLine)
            ?: return HdvItemCapture(null, nivelDetectado, null, emptyList(), null)

        val iconRect = calcularAreaIcone(
            bounds = bounds,
            forcedBounds = forcedBounds,
            centerLines = centerLines,
            nomeRect = nomeEncontrado.second,
            podsLine = podsLine,
            efeitosLine = efeitosLine,
            calibration = calibration
        )

        val (statsExtraidos, unmatchedStats, statsBoxRect) = extrairCaracteristicas(
            centerLines = centerLines,
            efeitosLine = efeitosLine,
            iconRect = iconRect,
            bounds = bounds,
            calibration = calibration
        )

        val isModalSemTabela = centerLines.any {
            it.text.contains("receita para criar", ignoreCase = true) ||
                    it.text.contains("você não pode criar", ignoreCase = true) ||
                    it.text.startsWith("Categoria:", ignoreCase = true)
        }

        if (isModalSemTabela) {
            return HdvItemCapture(
                nomeItem = nomeEncontrado.first,
                nivel = nivelDetectado,
                iconRect = iconRect,
                precosLote = emptyList(),
                precoMedioJogo = precoMedioHdv,
                stats = statsExtraidos,
                statsRegionRect = statsBoxRect,
                nomeRect = nomeEncontrado.second,
                unmatchedStatLines = unmatchedStats
            )
        }

        val precoMedioLine = centerLines.lastOrNull {
            it.text.contains("preço médio", ignoreCase = true) ||
                    it.text.contains("preco medio", ignoreCase = true)
        }

        val bottomAreaTop = precoMedioLine?.boundingBox?.bottom?.toFloat() ?: (bounds.maxScreenY * 0.85f)
        val bottomLines = centerLines.filter { it.boundingBox!!.top > bottomAreaTop }
        val hasComprarButton = bottomLines.any { it.text.contains("comprar", ignoreCase = true) }

        var selectedPrice: Long? = null
        var selectedBtnRect: Rect? = null
        val hasAnyRangeStat = statsExtraidos.any { it.isRange }

        if (!hasComprarButton && !hasAnyRangeStat && precoMedioLine != null) {
            val rightKamasLine = bottomLines
                .filter { line ->
                    val txt = line.text.trim()
                    line.boundingBox!!.centerX() > (bounds.minX + (bounds.maxX - bounds.minX) * 0.48f) &&
                            txt.none { it.isLetter() } &&
                            !txt.contains("/")
                }
                .mapNotNull { line ->
                    val num = REGEX_NUMBER.findAll(line.text).mapNotNull { parseKamasNumber(it.value) }.lastOrNull()
                    if (num != null && num >= 10L) Pair(num, line.boundingBox!!) else null
                }
                .maxByOrNull { it.second.right }

            if (rightKamasLine != null) {
                selectedPrice = rightKamasLine.first
                selectedBtnRect = rightKamasLine.second
            }
        }

        val isListingSelected = (!hasComprarButton && !hasAnyRangeStat && selectedPrice != null)

        val baseTableTopY = maxOf(
            iconRect?.bottom?.plus(45) ?: 0,
            efeitosLine?.boundingBox?.bottom ?: 0,
            podsLine?.boundingBox?.bottom ?: 0
        ).toFloat().coerceAtLeast(bounds.maxScreenY * 0.25f)

        val baseTableBottomY = (precoMedioLine?.boundingBox?.top ?: (bounds.maxScreenY * 0.80f).toInt()).toFloat()

        val tableTopY = (baseTableTopY + calibration.pricesTopOffset).coerceAtLeast(40f)
        val tableBottomY = (baseTableBottomY + calibration.pricesBottomOffset).coerceAtLeast(tableTopY + 60f)

        val panelWidth = (bounds.maxX - bounds.minX).coerceAtLeast(200f)
        val kamasMinX = (bounds.minX + panelWidth * 0.56f + calibration.pricesKamasMinXOffset)
            .coerceIn(bounds.minX + 60f, bounds.maxX - 40f)

        val pricesRegionRect = Rect(
            kamasMinX.toInt(),
            tableTopY.toInt(),
            bounds.maxX.toInt(),
            tableBottomY.toInt()
        )

        val candidatePriceLines = centerLines.filter { line ->
            val box = line.boundingBox!!
            box.top > tableTopY &&
                    box.bottom < tableBottomY &&
                    !isStatOrUiText(line.text)
        }

        val (precos, precosRects) = extrairPrecosPorLinha(
            lines = candidatePriceLines,
            panelLeftX = bounds.minX,
            panelWidth = panelWidth,
            kamasMinX = kamasMinX
        )

        return HdvItemCapture(
            nomeItem = nomeEncontrado.first,
            nivel = nivelDetectado,
            iconRect = iconRect,
            precosLote = precos,
            precoMedioJogo = precoMedioHdv,
            stats = statsExtraidos,
            statsRegionRect = statsBoxRect,
            pricesRegionRect = pricesRegionRect,
            isListingSelected = isListingSelected,
            selectedListingPrice = selectedPrice,
            selectedButtonRect = selectedBtnRect,
            nomeRect = nomeEncontrado.second,
            precosRects = precosRects,
            unmatchedStatLines = unmatchedStats
        )
    }

    private fun extrairCaracteristicas(
        centerLines: List<Text.Line>,
        efeitosLine: Text.Line?,
        iconRect: Rect?,
        bounds: CenterBounds,
        calibration: CalibrationConfig
    ): Triple<List<ParsedEffectStat>, List<Pair<String, Rect>>, Rect?> {
        if (efeitosLine == null) return Triple(emptyList(), emptyList(), null)
        val efeitosBox = efeitosLine.boundingBox!!

        val baseMinX = (iconRect?.right?.minus(16)) ?: (bounds.minX.toInt() + 100)
        val minX = (baseMinX + calibration.statsLeftOffset).coerceAtLeast(0)
        val minY = (efeitosBox.bottom - 4 + calibration.statsTopOffset).coerceAtLeast(0)
        val baseMaxY = maxOf(iconRect?.bottom?.plus(65) ?: 0, efeitosBox.bottom + 380)
        val maxY = (baseMaxY + calibration.statsBottomOffset).coerceAtLeast(minY + 40)
        val maxX = (bounds.maxX.toInt() + calibration.statsRightOffset).coerceAtLeast(minX + 60)

        val regionRect = Rect(minX, minY, maxX, maxY)
        val result = mutableListOf<ParsedEffectStat>()
        val unmatched = mutableListOf<Pair<String, Rect>>()

        for (line in centerLines) {
            val box = line.boundingBox ?: continue
            if (box.top < minY || box.bottom > maxY) continue
            if (box.left < minX || box.right > maxX + 30) continue

            val text = line.text.trim()
            if (text.isEmpty() || text.contains("pods", ignoreCase = true)) continue
            if (text.equals("Efeitos", ignoreCase = true) || text.equals("Condições", ignoreCase = true)) continue

            val rangeMatch = REGEX_STAT_RANGE.find(text)
            if (rangeMatch != null) {
                val minVal = rangeMatch.groupValues[1].toIntOrNull()
                val maxVal = rangeMatch.groupValues[2].toIntOrNull()
                val pct = rangeMatch.groupValues[3].trim()
                val rawName = rangeMatch.groupValues[4].trim()
                if (minVal != null && maxVal != null && isKnownStatName(rawName)) {
                    val nomeNormalizado = normalizarNomeAtributo(rawName, isPercent = (pct == "%"))
                    result.add(ParsedEffectStat(nomeNormalizado, minVal, maxVal, true, box))
                    continue
                }
            }

            val singleMatch = REGEX_STAT_SINGLE.find(text)
            if (singleMatch != null) {
                val valor = singleMatch.groupValues[1].toIntOrNull()
                val pct = singleMatch.groupValues[2].trim()
                val rawName = singleMatch.groupValues[3].trim()
                if (valor != null && isKnownStatName(rawName)) {
                    val nomeNormalizado = normalizarNomeAtributo(rawName, isPercent = (pct == "%"))
                    result.add(ParsedEffectStat(nomeNormalizado, valor, valor, false, box))
                    continue
                }
            }

            unmatched.add(Pair(text, box))
        }
        return Triple(result, unmatched, regionRect)
    }

    private fun normalizarNomeAtributo(rawName: String, isPercent: Boolean): String {
        val lower = rawName.lowercase().trim()
        val base = when {
            lower.contains("vitalidade") -> "vitalidade"
            lower.contains("força") || lower.contains("forca") -> "força"
            lower.contains("inteligência") || lower.contains("inteligencia") -> "inteligência"
            lower.contains("sabedoria") -> "sabedoria"
            lower.contains("sorte") -> "sorte"
            lower.contains("agilidade") -> "agilidade"
            lower.contains("prospec") -> "prospecção"
            lower.contains("cura") -> "curas"
            lower.contains("bloqueio") -> "bloqueio"
            lower.contains("fuga") -> "fuga"
            lower.contains("trava") -> "trava"
            lower.contains("invoca") -> "invocações"
            lower.contains("iniciativa") -> "iniciativa"
            lower.contains("crítico") || lower.contains("critico") -> "críticos"
            lower.contains("alcance") -> "alcance"
            lower.contains("potência") || lower.contains("potencia") -> "potência"
            lower.contains("empuxo") -> "empuxo"
            else -> lower
        }
        return if (isPercent) "% $base" else base
    }

    private fun isKnownStatName(nome: String): Boolean {
        val lower = nome.lowercase().trim()
        if (lower.length < 2) return false
        return VALID_STAT_KEYWORDS.any { lower.contains(it) }
    }

    private fun calcularAreaIcone(
        bounds: CenterBounds,
        forcedBounds: Rect?,
        centerLines: List<Text.Line>,
        nomeRect: Rect?,
        podsLine: Text.Line?,
        efeitosLine: Text.Line?,
        calibration: CalibrationConfig
    ): Rect? {
        val refTop = maxOf(podsLine?.boundingBox?.bottom ?: 0, efeitosLine?.boundingBox?.bottom ?: 0)
        if (refTop <= 0 || efeitosLine == null) return null

        val efeitosBox = efeitosLine.boundingBox!!
        val minPanelLeft = if (forcedBounds != null) forcedBounds.left + 6 else bounds.minX.toInt() + 6
        val baseLeft = ((nomeRect?.left ?: (minPanelLeft + 14)) - 18).coerceAtLeast(minPanelLeft)

        val firstStatLeft = centerLines
            .firstOrNull { line ->
                val box = line.boundingBox!!
                box.top > efeitosBox.bottom &&
                        box.top < efeitosBox.bottom + 150 &&
                        box.left >= efeitosBox.left - 110 &&
                        REGEX_STAT_FILTER.containsMatchIn(line.text.trim())
            }?.boundingBox?.left

        val rightByTab = efeitosBox.left - (efeitosBox.width() * 0.90f).toInt().coerceIn(44, 102)
        val rightByStat = firstStatLeft?.minus(32)
        val baseRight = (if (rightByStat != null) minOf(rightByTab, rightByStat) else rightByTab)
            .coerceAtLeast(baseLeft + 55)

        val baseWidth = baseRight - baseLeft
        if (baseWidth < 50) return null

        val baseTop = refTop + 20
        val baseHeight = (baseWidth * 1.12f).toInt()

        val left = (baseLeft + calibration.iconOffsetX).coerceAtLeast(0)
        val top = (baseTop + calibration.iconOffsetY).coerceAtLeast(0)
        val finalW = (baseWidth + calibration.iconWidthOffset).coerceAtLeast(36)
        val finalH = (baseHeight + calibration.iconHeightOffset).coerceAtLeast(36)

        return Rect(left, top, left + finalW, top + finalH)
    }

    private fun detectarNomeItem(
        centerLines: List<Text.Line>,
        nivelLine: Text.Line?,
        podsLine: Text.Line?
    ): Pair<String, Rect>? {
        if (nivelLine != null) {
            val nivBox = nivelLine.boundingBox!!
            val textoSemNivel = nivelLine.text.replace(REGEX_NIVEL, "").trim()
            if (isValidItemName(textoSemNivel)) {
                return Pair(textoSemNivel, nivBox)
            }

            val mesmaAltura = centerLines.firstOrNull { line ->
                val box = line.boundingBox!!
                line != nivelLine &&
                        abs(box.centerY() - nivBox.centerY()) < 65 &&
                        box.left < nivBox.left &&
                        isValidItemName(line.text)
            }
            if (mesmaAltura != null) {
                return Pair(mesmaAltura.text.trim(), mesmaAltura.boundingBox!!)
            }
        }

        if (podsLine != null) {
            val podsTop = podsLine.boundingBox!!.top
            val acimaPods = centerLines
                .filter { line ->
                    val box = line.boundingBox!!
                    box.bottom <= podsTop + 15 &&
                            box.top >= podsTop - 180 &&
                            isValidItemName(line.text)
                }
                .maxByOrNull { it.boundingBox!!.bottom }
            if (acimaPods != null) {
                val nome = acimaPods.text.replace(REGEX_NIVEL, "").trim()
                if (isValidItemName(nome)) {
                    return Pair(nome, acimaPods.boundingBox!!)
                }
            }
        }

        return null
    }

    private fun extrairPrecosPorLinha(
        lines: List<Text.Line>,
        panelLeftX: Float,
        panelWidth: Float,
        kamasMinX: Float
    ): Pair<List<HdvPriceEntry>, List<Pair<Long, Rect>>> {
        if (lines.isEmpty()) return Pair(emptyList(), emptyList())

        val lotMaxX = panelLeftX + panelWidth * 0.28f

        val rows = mutableListOf<MutableList<Text.Line>>()
        for (line in lines.sortedBy { it.boundingBox!!.centerY() }) {
            val cy = line.boundingBox!!.centerY()
            val existingRow = rows.firstOrNull { row ->
                abs(row.first().boundingBox!!.centerY() - cy) <= 30
            }
            if (existingRow != null) {
                existingRow.add(line)
            } else {
                rows.add(mutableListOf(line))
            }
        }

        val entries = mutableListOf<HdvPriceEntry>()
        val debugPriceRects = mutableListOf<Pair<Long, Rect>>()

        for (row in rows) {
            val sortedRow = row.sortedBy { it.boundingBox!!.left }

            var lotSize: Int? = null
            var kamasPrice: Long? = null
            var kamasRect: Rect? = null

            for (cell in sortedRow) {
                val cellX = cell.boundingBox!!.centerX().toFloat()
                val numbers = REGEX_NUMBER.findAll(cell.text)
                    .mapNotNull { parseKamasNumber(it.value) }
                    .toList()
                if (numbers.isEmpty()) continue

                if (cellX <= lotMaxX && numbers.first() in listOf(1L, 10L, 100L, 1000L)) {
                    lotSize = numbers.first().toInt()
                } else if (cellX >= kamasMinX) {
                    kamasPrice = numbers.last()
                    kamasRect = cell.boundingBox
                }
            }

            if (kamasPrice != null && kamasPrice >= 10L) {
                val lote = lotSize ?: 1
                entries.add(HdvPriceEntry(quantidadeLote = lote, precoKamas = kamasPrice))
                if (kamasRect != null) {
                    debugPriceRects.add(Pair(kamasPrice, kamasRect))
                }
            }
        }

        val distinctSorted = entries
            .distinctBy { Pair(it.quantidadeLote, it.precoKamas) }
            .sortedWith(compareBy({ it.quantidadeLote }, { it.precoKamas }))

        return Pair(distinctSorted, debugPriceRects)
    }

    private fun parseKamasNumber(raw: String): Long? {
        val cleaned = raw.replace(" ", "").replace(".", "").replace(",", "")
        return cleaned.toLongOrNull()
    }

    private fun isValidItemName(raw: String): Boolean {
        val t = raw.trim()
        if (t.length < 3) return false
        if (!t.first().isUpperCase()) return false
        if (t.contains('(') || t.contains(')') || t.contains('/') || t.contains('|')) return false
        if (t.all { it.isDigit() || it == ',' || it == '.' }) return false
        val lower = t.lowercase()
        if (REGEX_PODS.containsMatchIn(lower) || REGEX_NIVEL.containsMatchIn(lower)) return false
        if (REGEX_STAT_FILTER.containsMatchIn(lower)) return false
        return BLACKLIST_TITULOS.none { lower.contains(it) }
    }

    private fun isStatOrUiText(raw: String): Boolean {
        val lower = raw.lowercase()
        val keywords = listOf(
            "força", "forca", "vitalidade", "inteligência", "inteligencia",
            "sorte", "agilidade", "sabedoria", "danos", "dano", "cura", "curas",
            "alcance", "crítico", "critico", "invocação", "invocações", "iniciativa",
            "resistência", "resistencia", "bloqueio", "fuga", "trava", "esquiva",
            "retirada", "potência", "empuxo", "pods", "categoria", "fabricado",
            "receita", "nív", "efeitos", "condições", "condicoes", "preço médio",
            "ingredientes"
        )
        return keywords.any { lower.contains(it) }
    }
}