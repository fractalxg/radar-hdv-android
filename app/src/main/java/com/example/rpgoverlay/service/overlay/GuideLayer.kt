package com.example.rpgoverlay.service.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Color
import android.graphics.RectF
import android.text.TextPaint
import android.text.TextUtils
import android.view.View
import com.example.rpgoverlay.domain.Guide

/** Screen-space outlines, drawn outside the crop so its edge stays readable. */
internal class GuideLayer(context: Context) : View(context) {
    private val density = resources.displayMetrics.density
    private val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 12 * density
        isFakeBoldText = true
    }
    private val origin = IntArray(2)
    var guides = emptyList<Guide>()
        set(value) {
            field = value
            invalidate()
        }

    override fun onDraw(canvas: Canvas) {
        getLocationOnScreen(origin)
        val used = mutableListOf<RectF>()
        val crops = guides.map { it.area.box }.map {
            val left = (it.x-origin[0]).toFloat()
            val top = (it.y-origin[1]).toFloat()
            RectF(left,top,left+it.w,top+it.h)
        }
        val pad = 4*density
        for ((area,label,depth) in guides) {
            val b = area.box
            val x = (b.x-origin[0]).toFloat()
            val y = (b.y-origin[1]).toFloat()
            val color = when (depth % 3) {
                0 -> 0xFF70FFD7.toInt()
                1 -> 0xFFFFBD79.toInt()
                else -> 0xFFCBB1FF.toInt()
            }
            paint.color = color
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 2*density
            canvas.drawRect(x-density,y-density,x+b.w+density,y+b.h+density,paint)
            val text = TextUtils.ellipsize(label,paint,width*0.55f,TextUtils.TruncateAt.END).toString()
            val w = paint.measureText(text)+2*pad
            val h = paint.descent()-paint.ascent()+2*pad
            val left = x.coerceIn(0f,(width-w).coerceAtLeast(0f))
            val candidates = listOf(y-h-2*density,y+b.h+2*density,y+2*density,y+b.h-h)
            val badge = candidates.map { top ->
                val t = top.coerceIn(0f,(height-h).coerceAtLeast(0f))
                RectF(left,t,left+w,t+h)
            }.minByOrNull { box -> used.count { RectF.intersects(it,box) } + crops.count { RectF.intersects(it,box) } } ?: continue
            used.add(badge)
            paint.style = Paint.Style.FILL
            paint.color = Color.BLACK
            canvas.drawRoundRect(badge,pad,pad,paint)
            paint.color = color
            canvas.drawText(text,badge.left+pad,badge.top+pad-paint.ascent(),paint)
        }
    }
}
