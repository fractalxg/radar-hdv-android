package com.example.rpgoverlay.service.overlay

import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.View
import com.example.rpgoverlay.domain.Box
import com.example.rpgoverlay.domain.ElementGrid
import com.example.rpgoverlay.domain.inside
import kotlin.math.abs

/** Only installed while drawing. Coordinates are stored in display pixels. */
internal class AreaEditor(context: Context, initial: Box?, private val limit: Box?,
                          private val grid: ElementGrid?, val changed: (Box) -> Unit) : View(context) {
    private val density = resources.displayMetrics.density
    private val brush = Paint(Paint.ANTI_ALIAS_FLAG)
    private val origin = IntArray(2)
    private var box = initial
    private var start: Box? = null
    private var ax = 0
    private var ay = 0
    private var mode = 0

    override fun onDraw(canvas: Canvas) {
        getLocationOnScreen(origin)
        canvas.translate(-origin[0].toFloat(), -origin[1].toFloat())
        limit?.let {
            brush.style = Paint.Style.STROKE
            brush.strokeWidth = 2*density
            brush.color = 0xFFFFB990.toInt()
            canvas.drawRect(it.x.toFloat(),it.y.toFloat(),(it.x+it.w).toFloat(),(it.y+it.h).toFloat(),brush)
        }
        val b = box ?: return
        val r = RectF(b.x.toFloat(), b.y.toFloat(), (b.x+b.w).toFloat(), (b.y+b.h).toFloat())
        brush.color = 0x255DEACE
        brush.style = Paint.Style.FILL
        canvas.drawRect(r, brush)
        brush.style = Paint.Style.STROKE
        brush.strokeWidth = 4*density
        brush.color = Color.BLACK
        canvas.drawRect(r, brush)
        brush.strokeWidth = 2*density
        brush.color = 0xFF62F3C6.toInt()
        canvas.drawRect(r, brush)
        grid?.let { layout ->
            brush.strokeWidth = density
            for (i in 1 until layout.count) {
                val cell = layout.cell(b,i)
                if (layout.horizontal) canvas.drawLine(cell.x.toFloat(),r.top,cell.x.toFloat(),r.bottom,brush)
                else canvas.drawLine(r.left,cell.y.toFloat(),r.right,cell.y.toFloat(),brush)
            }
        }
        brush.style = Paint.Style.FILL
        for (x in listOf(r.left, r.right)) for (y in listOf(r.top,r.bottom))
            canvas.drawCircle(x,y,6*density,brush)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val x = event.rawX.toInt().coerceIn(limit?.x ?: origin[0], limit?.let { it.x+it.w } ?: (origin[0]+width))
        val y = event.rawY.toInt().coerceIn(limit?.y ?: origin[1], limit?.let { it.y+it.h } ?: (origin[1]+height))
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                start = box
                ax = x
                ay = y
                mode = 0
                box?.let { b ->
                    val right = b.x+b.w
                    val bottom = b.y+b.h
                    val nearX = minOf(abs(x-b.x),abs(x-right)) < 18*density
                    val nearY = minOf(abs(y-b.y),abs(y-bottom)) < 18*density
                    if (nearX && nearY && !(abs(x-b.x-b.w/2) < b.w/4 && abs(y-b.y-b.h/2) < b.h/4)) {
                        ax = if (x < b.x+b.w/2) right else b.x
                        ay = if (y < b.y+b.h/2) bottom else b.y
                    } else if (x in b.x..right && y in b.y..bottom) mode = 1
                }
            }
            MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> {
                val b = start
                val next = if (mode == 1 && b != null) {
                    b.copy(x = (b.x+x-ax).coerceIn(origin[0], origin[0]+(width-b.w).coerceAtLeast(0)),
                        y = (b.y+y-ay).coerceIn(origin[1], origin[1]+(height-b.h).coerceAtLeast(0)))
                } else Box.between(ax,ay,x,y,false)
                if (next.w >= 8 && next.h >= 8) {
                    val confined = limit?.let { next.inside(it) } ?: next
                    box = confined
                    changed(confined)
                    invalidate()
                }
            }
        }
        return true
    }
}
