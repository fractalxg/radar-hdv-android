package com.example.rpgoverlay.data.ocr

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import com.google.mlkit.vision.text.Text

data class DetectedWindowFrame(
    val rect: Rect,
    val source: String
)

/**
 * Detector geométrico de bordas independente da posição na tela.
 * Detecta tanto o painel da Lista ("Itens à venda") quanto o painel do Item Central ("Efeitos/Preços").
 */
class WindowFrameDetector {

    companion object {
        private val REGEX_PODS = Regex("""\b\d+\s*pods?\b""", RegexOption.IGNORE_CASE)
    }

    fun detectListWindowFrame(
        bitmap: Bitmap,
        visionText: Text,
        ignoreRect: Rect?
    ): DetectedWindowFrame? {
        val validLines = extractValidLines(visionText, ignoreRect)
        if (validLines.isEmpty()) return null

        val headerItensVenda = validLines.firstOrNull {
            it.text.contains("itens à venda", ignoreCase = true)
        }
        val aVendaAgora = validLines.firstOrNull {
            it.text.equals("À venda agora", ignoreCase = true) ||
                    it.text.equals("A venda agora", ignoreCase = true)
        }

        val anchor = aVendaAgora ?: headerItensVenda ?: return null
        val anchorBox = anchor.boundingBox ?: return null

        // Na barra "À venda agora" não existem ícones/textos nas laterais -> leitura limpa até as bordas
        val barY = anchorBox.centerY().coerceIn(15, bitmap.height - 16)
        val leftStart = (anchorBox.left - 6).coerceIn(10, bitmap.width - 10)
        val rightStart = (anchorBox.right + 6).coerceIn(10, bitmap.width - 10)

        val left = scanHorizontalBorderFrom(
            bitmap = bitmap,
            startX = leftStart,
            centerY = barY,
            step = -1,
            halfSpanY = 10,
            maxDist = (bitmap.width * 0.25f).toInt()
        )
        val right = scanHorizontalBorderFrom(
            bitmap = bitmap,
            startX = rightStart,
            centerY = barY,
            step = 1,
            halfSpanY = 10,
            maxDist = (bitmap.width * 0.25f).toInt()
        )

        val top = (headerItensVenda?.boundingBox?.top?.minus(20)
            ?: (anchorBox.top - (bitmap.height * 0.16f).toInt()))
            .coerceAtLeast(0)

        // Varre para baixo na faixa direita vazia da lista (logo antes da barra de rolagem)
        val scanBottomX = (right - 36).coerceIn(left + 40, bitmap.width - 25)
        val scanBottomStartY = (anchorBox.bottom + 35).coerceIn(20, bitmap.height - 20)
        val bottom = scanVerticalBorderFrom(
            bitmap = bitmap,
            centerX = scanBottomX,
            startY = scanBottomStartY,
            step = 1,
            halfSpanX = 20,
            maxDist = (bitmap.height * 0.85f).toInt()
        )

        val w = right - left
        val h = bottom - top
        if (w in 160..(bitmap.width * 0.45).toInt() && h in 200..bitmap.height) {
            return DetectedWindowFrame(
                rect = Rect(left, top, right, bottom),
                source = "Bordas Lista"
            )
        }
        return null
    }

    fun detectMarketWindowFrame(
        bitmap: Bitmap,
        visionText: Text,
        ignoreRect: Rect?,
        calibration: CalibrationConfig = CalibrationConfig()
    ): DetectedWindowFrame? {
        val validLines = extractValidLines(visionText, ignoreRect)
        if (validLines.isEmpty()) return null

        val anchor = validLines.lastOrNull { REGEX_PODS.containsMatchIn(it.text) }
            ?: validLines.lastOrNull { it.text.equals("Efeitos", ignoreCase = true) }
            ?: validLines.firstOrNull { it.text.equals("Comprar", ignoreCase = true) }
            ?: return null

        val anchorBox = anchor.boundingBox ?: return null
        val cx = anchorBox.centerX().coerceIn(20, bitmap.width - 21)
        val cy = anchorBox.centerY().coerceIn(20, bitmap.height - 21)

        val rawLeft = scanHorizontalBorderFrom(
            bitmap = bitmap,
            startX = (cx - 40).coerceAtLeast(4),
            centerY = cy,
            step = -1,
            halfSpanY = 60,
            maxDist = (bitmap.width * 0.42f).toInt()
        )
        val rawRight = scanHorizontalBorderFrom(
            bitmap = bitmap,
            startX = (cx + 40).coerceAtMost(bitmap.width - 5),
            centerY = cy,
            step = 1,
            halfSpanY = 60,
            maxDist = (bitmap.width * 0.42f).toInt()
        )
        val rawTop = scanVerticalBorderFrom(
            bitmap = bitmap,
            centerX = cx,
            startY = (cy - 35).coerceAtLeast(4),
            step = -1,
            halfSpanX = 60,
            maxDist = (bitmap.height * 0.85f).toInt()
        )
        val rawBottom = scanVerticalBorderFrom(
            bitmap = bitmap,
            centerX = cx,
            startY = (cy + 35).coerceAtMost(bitmap.height - 5),
            step = 1,
            halfSpanX = 60,
            maxDist = (bitmap.height * 0.85f).toInt()
        )

        val left = (rawLeft + calibration.hdvLeftOffset).coerceIn(0, bitmap.width - 120)
        val top = (rawTop + calibration.hdvTopOffset).coerceIn(0, bitmap.height - 120)
        val right = (rawRight + calibration.hdvRightOffset).coerceIn(left + 120, bitmap.width)
        val bottom = (rawBottom + calibration.hdvBottomOffset).coerceIn(top + 120, bitmap.height)

        val w = right - left
        val h = bottom - top

        if (w in 200..(bitmap.width * 0.72).toInt() && h in 160..bitmap.height) {
            return DetectedWindowFrame(
                rect = Rect(left, top, right, bottom),
                source = "Bordas HDV"
            )
        }
        return null
    }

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

    private fun scanHorizontalBorderFrom(
        bitmap: Bitmap,
        startX: Int,
        centerY: Int,
        step: Int,
        halfSpanY: Int,
        maxDist: Int
    ): Int {
        val yStart = (centerY - halfSpanY).coerceAtLeast(0)
        val yEnd = (centerY + halfSpanY).coerceAtMost(bitmap.height - 1)
        val stripH = (yEnd - yStart + 1).coerceAtLeast(1)

        val scanStartX = if (step < 0) (startX - maxDist).coerceAtLeast(4) else startX.coerceIn(4, bitmap.width - 5)
        val scanEndX = if (step < 0) startX.coerceIn(4, bitmap.width - 5) else (startX + maxDist).coerceAtMost(bitmap.width - 5)
        val scanW = (scanEndX - scanStartX + 1)
        if (scanW <= 6) {
            return if (step < 0) scanStartX else scanEndX
        }

        val buf = IntArray(scanW * stripH)
        bitmap.getPixels(buf, 0, scanW, scanStartX, yStart, scanW, stripH)

        val sampleStepY = if (stripH > 30) 6 else 3
        val sampleCount = (stripH / sampleStepY).coerceAtLeast(1)
        val threshold = (sampleCount * 0.65f).toInt().coerceAtLeast(2)

        var localX = if (step < 0) scanW - 4 else 3
        while (localX in 3..(scanW - 4)) {
            var hits = 0
            var ly = 0
            while (ly < stripH) {
                val bCur = brightness(buf[ly * scanW + localX])
                val bNext = brightness(buf[ly * scanW + localX + (step * 3)])
                if ((bCur in 65..170 && bNext < 38) || (bCur < 38 && bNext in 65..170)) {
                    hits++
                }
                ly += sampleStepY
            }
            if (hits >= threshold) return scanStartX + localX
            localX += step * 2
        }

        return if (step < 0) (startX - (bitmap.width * 0.14f).toInt()).coerceAtLeast(0)
        else (startX + (bitmap.width * 0.16f).toInt()).coerceAtMost(bitmap.width)
    }

    private fun scanVerticalBorderFrom(
        bitmap: Bitmap,
        centerX: Int,
        startY: Int,
        step: Int,
        halfSpanX: Int,
        maxDist: Int
    ): Int {
        val xStart = (centerX - halfSpanX).coerceAtLeast(0)
        val xEnd = (centerX + halfSpanX).coerceAtMost(bitmap.width - 1)
        val stripW = (xEnd - xStart + 1).coerceAtLeast(1)

        val scanStartY = if (step < 0) (startY - maxDist).coerceAtLeast(4) else startY.coerceIn(4, bitmap.height - 5)
        val scanEndY = if (step < 0) startY.coerceIn(4, bitmap.height - 5) else (startY + maxDist).coerceAtMost(bitmap.height - 5)
        val scanH = (scanEndY - scanStartY + 1)
        if (scanH <= 6) {
            return if (step < 0) 0 else bitmap.height
        }

        val buf = IntArray(stripW * scanH)
        bitmap.getPixels(buf, 0, stripW, xStart, scanStartY, stripW, scanH)

        val sampleStepX = if (stripW > 30) 6 else 4
        val sampleCount = (stripW / sampleStepX).coerceAtLeast(1)
        val threshold = (sampleCount * 0.65f).toInt().coerceAtLeast(2)

        var localY = if (step < 0) scanH - 4 else 3
        while (localY in 3..(scanH - 4)) {
            var hits = 0
            var lx = 0
            while (lx < stripW) {
                val bCur = brightness(buf[localY * stripW + lx])
                val bNext = brightness(buf[(localY + (step * 3)) * stripW + lx])
                if ((bCur in 65..170 && bNext < 38) || (bCur < 38 && bNext in 65..170)) {
                    hits++
                }
                lx += sampleStepX
            }
            if (hits >= threshold) return scanStartY + localY
            localY += step * 2
        }

        return if (step < 0) 0 else bitmap.height
    }

    private fun brightness(pixel: Int): Int {
        val r = Color.red(pixel)
        val g = Color.green(pixel)
        val b = Color.blue(pixel)
        return (r * 299 + g * 587 + b * 114) / 1000
    }
}