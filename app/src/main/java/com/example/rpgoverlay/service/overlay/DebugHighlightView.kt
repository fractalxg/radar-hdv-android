package com.example.rpgoverlay.service.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import com.example.rpgoverlay.data.ocr.CalibrationTarget
import kotlin.math.hypot

data class DebugBox(
    val rect: Rect,
    val label: String,
    val color: Int
)

/**
 * Camada visual do Modo Desenvolvedor:
 * - Sempre visível e sem rótulos dentro da área de leitura (HUD no rodapé).
 * - Suporta modo de edição por arraste direto com o dedo (alças nas bordas do alvo selecionado).
 */
class DebugHighlightView(context: Context) : View(context) {

    private var boxes: List<DebugBox> = emptyList()
    private var hudSummary: String = ""
    private var activeEditTarget: CalibrationTarget = CalibrationTarget.ICON
    private var activeTargetRect: Rect? = null
    var isTouchEditMode: Boolean = false
        set(value) {
            field = value
            invalidate()
        }

    var onCalibrationDrag: ((target: CalibrationTarget, dx: Int, dy: Int, isResize: Boolean) -> Unit)? = null
    var onCalibrationDragEnd: (() -> Unit)? = null

    private var dragModeResize = false
    private var isDragging = false
    private var lastTouchX = 0f
    private var lastTouchY = 0f

    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f
    }

    private val editStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 5f
    }

    private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#70E6C2")
    }

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 21f
        isFakeBoldText = true
    }

    private val hudBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(205, 15, 18, 28)
        style = Paint.Style.FILL
    }

    fun updateDebugState(
        newBoxes: List<DebugBox>,
        summary: String,
        editTarget: CalibrationTarget,
        targetRect: Rect?
    ) {
        boxes = newBoxes
        hudSummary = summary
        activeEditTarget = editTarget
        activeTargetRect = targetRect
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        for (box in boxes) {
            val r = RectF(box.rect)
            strokePaint.color = box.color
            canvas.drawRect(r, strokePaint)

            fillPaint.color = Color.argb(
                18,
                Color.red(box.color),
                Color.green(box.color),
                Color.blue(box.color)
            )
            canvas.drawRect(r, fillPaint)
        }

        // Alças de edição direta quando "Arrastar" está ativo
        if (isTouchEditMode) {
            activeTargetRect?.let { rect ->
                val r = RectF(rect)
                editStrokePaint.color = Color.parseColor("#70E6C2")
                canvas.drawRect(r, editStrokePaint)

                // Alça central (mover) e canto inferior direito (redimensionar)
                canvas.drawCircle(r.centerX(), r.centerY(), 16f, handlePaint)
                canvas.drawCircle(r.right, r.bottom, 18f, handlePaint)
            }
        }

        // HUD discreto na parte inferior esquerda (longe da área de leitura do HDV)
        if (hudSummary.isNotBlank()) {
            val pad = 14f
            val textW = textPaint.measureText(hudSummary)
            val hudBottom = (height - 16f).coerceAtLeast(80f)
            val hudTop = hudBottom - 40f
            val hudRect = RectF(16f, hudTop, 16f + textW + pad * 2, hudBottom)
            canvas.drawRoundRect(hudRect, 10f, 10f, hudBgPaint)
            canvas.drawText(hudSummary, 16f + pad, hudBottom - 13f, textPaint)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isTouchEditMode) return false
        val rect = activeTargetRect ?: return false

        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                val distCorner = hypot((event.x - rect.right).toDouble(), (event.y - rect.bottom).toDouble())
                val insideOrNear = Rect(rect.left - 50, rect.top - 50, rect.right + 50, rect.bottom + 50)
                    .contains(event.x.toInt(), event.y.toInt())

                if (distCorner <= 65.0) {
                    dragModeResize = true
                    isDragging = true
                    lastTouchX = event.x
                    lastTouchY = event.y
                    return true
                } else if (insideOrNear) {
                    dragModeResize = false
                    isDragging = true
                    lastTouchX = event.x
                    lastTouchY = event.y
                    return true
                }
                return false
            }
            MotionEvent.ACTION_MOVE -> {
                if (!isDragging) return false
                val dx = (event.x - lastTouchX).toInt()
                val dy = (event.y - lastTouchY).toInt()
                if (dx != 0 || dy != 0) {
                    lastTouchX = event.x
                    lastTouchY = event.y
                    // Atualiza o retângulo local imediatamente para feedback fluido de 60fps
                    if (dragModeResize) {
                        rect.right = (rect.right + dx).coerceAtLeast(rect.left + 40)
                        rect.bottom = (rect.bottom + dy).coerceAtLeast(rect.top + 40)
                    } else {
                        rect.offset(dx, dy)
                    }
                    invalidate()
                    onCalibrationDrag?.invoke(activeEditTarget, dx, dy, dragModeResize)
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (isDragging) {
                    isDragging = false
                    onCalibrationDragEnd?.invoke()
                    return true
                }
                return false
            }
        }
        return false
    }
}