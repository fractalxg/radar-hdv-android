package com.example.rpgoverlay.service.overlay

import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.View
import com.example.rpgoverlay.domain.*
import java.util.UUID
import kotlin.math.abs

/** Transparent editing surface. Use absolute display coordinates, like MediaProjection. */
internal class VisualEditor(context: Context, initial: Area, val refresh: () -> Unit,
                            val message: (String) -> Unit) : View(context) {
    var root = initial
        private set
    private var selectedId = root.id
    val selected get() = root.children.orEmpty().find { it.id == selectedId } ?: root
    var connecting = false
    val linked get() = selected.linkedTo != null || root.children.orEmpty().any { it.linkedTo == selectedId }
    private val scale = resources.displayMetrics.density
    private val origin = IntArray(2)
    private val brush = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize=12*scale }
    private var x0 = 0
    private var y0 = 0
    private var x1 = 0
    private var y1 = 0
    private var shifting = false
    private var resizing = false
    private var left = false
    private var top = false
    private var hit: Area? = null
    private var pending: Box? = null
    val dragCrop: Area? get() = pending?.let {
        val base = hit ?: root.copy(text=true,listMode=null,children=null,ruleId=null)
        base.copy(box=it)
    }
    private val mint = 0xff70ffd7.toInt()
    private val gold = 0xffffcf95.toInt()

    fun update(field: Area) {
        root = if (field.id == root.id) field else root.withChild(field)
        if (!field.canLink) root = root.unlinked(field.id)
        invalidate()
    }

    fun unlink() {
        root = root.unlinked(selectedId)
        invalidate()
    }

    fun deleteSelected() {
        unlink()
        root = root.copy(children=root.children.orEmpty().filterNot { it.id == selectedId })
        selectedId = root.id
        connecting = false
        invalidate()
        refresh()
    }

    private fun Box.containsPoint(x: Int,y: Int) = x in this.x..this.x+w && y in this.y..this.y+h
    private fun drawBox(c: Canvas,b: Box,color: Int,label: String,active: Boolean) {
        if (b.w <= 0 || b.h <= 0) return
        brush.style = Paint.Style.STROKE
        brush.strokeWidth = if (active) 2*scale else scale
        brush.color = color
        c.drawRect(b.x-scale,b.y-scale,b.x+b.w+scale,b.y+b.h+scale,brush)
        brush.style = Paint.Style.FILL
        if (active) c.drawCircle((b.x+b.w).toFloat(),(b.y+b.h).toFloat(),5*scale,brush)
        if (label.isBlank()) return
        val x = b.x.toFloat()
        val y = if (b.y > 24*scale) b.y-5*scale else b.y+b.h+15*scale
        brush.color = 0xe6101d24.toInt()
        c.drawRoundRect(x,y-14*scale,x+brush.measureText(label)+8*scale,y+3*scale,4*scale,4*scale,brush)
        brush.color = color
        c.drawText(label,x+4*scale,y,brush)
    }
    override fun onDraw(canvas: Canvas) {
        getLocationOnScreen(origin)
        canvas.translate(-origin[0].toFloat(),-origin[1].toFloat())
        val fields = root.children.orEmpty()
        drawBox(canvas,root.box,mint,root.name,selectedId == root.id)
        if (selectedId == root.id && root.box.w > 0) {
            brush.color = mint
            val b = root.box
            for (x in listOf(b.x,b.x+b.w)) for (y in listOf(b.y,b.y+b.h))
                canvas.drawCircle(x.toFloat(),y.toFloat(),6*scale,brush)
        }
        for (field in fields) {
            val active = field.id == selectedId
            drawBox(canvas,field.box,if (active) mint else gold,field.name,active)
            val partner = fields.find { it.id == field.linkedTo } ?: continue
            val a = partner.box
            val b = field.box
            brush.strokeWidth = 2*scale
            brush.color = mint
            val y = (maxOf(a.y,b.y)+minOf(a.y+a.h,b.y+b.h))/2f
            canvas.drawLine((a.x+a.w).toFloat(),y,b.x.toFloat(),y,brush)
            canvas.drawCircle((a.x+a.w).toFloat(),y,4*scale,brush)
            canvas.drawCircle(b.x.toFloat(),y,4*scale,brush)
        }
        if (connecting && hit != null) canvas.drawLine(x0.toFloat(),y0.toFloat(),x1.toFloat(),y1.toFloat(),brush)
        pending?.let { drawBox(canvas,it,mint,"",true) }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val x = event.rawX.toInt()
        val y = event.rawY.toInt()
        val child = root.children.orEmpty().lastOrNull { it.box.containsPoint(x,y) }
        when(event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                x0=x; y0=y; x1=x; y1=y
                val b = selected.box
                val main = selectedId == root.id
                left = main && abs(b.x-x) < 14*scale && x < b.x+b.w/2
                top = main && abs(b.y-y) < 14*scale && y < b.y+b.h/2
                resizing = !connecting && b.w > 0 && (left || abs(b.x+b.w-x)<14*scale) &&
                    (top || abs(b.y+b.h-y)<14*scale)
                shifting = !connecting && !resizing && b.w > 0 && main &&
                    x in b.x..b.x+b.w && abs(y-b.y) <= 10*scale
                hit = if (resizing || shifting) selected else child
            }
            MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> {
                x1=x; y1=y
                val done = event.actionMasked == MotionEvent.ACTION_UP
                val source = hit
                val moved = abs(x-x0)+abs(y-y0) > 6*scale
                val full = Box(origin[0],origin[1],width,height)
                val inside = root.box.containsPoint(x0,y0)
                val next = when {
                    connecting || !moved -> null
                    resizing && source != null -> {
                        val b = source.box
                        val bounds = if (source.id == root.id) Box(0,0,root.width,root.height) else root.box
                        val l = if (left) x.coerceIn(bounds.x,b.x+b.w-8) else b.x
                        val t = if (top) y.coerceIn(bounds.y,b.y+b.h-8) else b.y
                        val r = if (left) b.x+b.w else x.coerceIn(minOf(l+8,bounds.x+bounds.w),bounds.x+bounds.w)
                        val bottom = if (top) b.y+b.h else y.coerceIn(minOf(t+8,bounds.y+bounds.h),bounds.y+bounds.h)
                        Box(l,t,r-l,bottom-t)
                    }
                    source != null -> source.box.copy(x=source.box.x+x-x0,y=source.box.y+y-y0).inside(if (shifting) full else root.box)
                    root.box.w == 0 -> Box.between(x0,y0,x,y,false).inside(full)
                    inside -> Box.between(x0,y0,x,y,false).inside(root.box)
                    else -> null
                }?.takeIf { it.w >= 8 && it.h >= 8 }
                pending = next
                if (done) {
                    when {
                        connecting -> {
                            val other = if (child?.id != selectedId) child else source
                            val updated = other?.let { root.linkColumns(selectedId,it.id) }
                            if (updated == null || updated == root) message("Selecione outra lista lado a lado.")
                            else root = updated
                            connecting = false
                        }
                        !moved -> selectedId = child?.id ?: root.id
                        next != null && root.box.w == 0 -> root = root.copy(box=next)
                        next != null && source != null -> {
                            val adjusted = if (resizing && source.id == root.id) {
                                // Adjusting the frame should not displace already aligned fields.
                                source.copy(box=next,children=source.children?.map { it.reframe(it.box.inside(next)) })
                            } else source.reframe(next)
                            val peer = root.children.orEmpty().find { it.id == source.linkedTo || it.linkedTo == source.id }
                            if (peer == null) update(adjusted)
                            else {
                                val detached = root.withChild(adjusted).unlinked(source.id)
                                val joined = detached.linkColumns(peer.id,source.id)
                                if (joined == detached) message("Mantenha as listas lado a lado ou desligue a ligação.")
                                else root = joined
                            }
                            selectedId = source.id
                        }
                        next != null && inside -> {
                            val field = Area(UUID.randomUUID().toString(),"",true,next,root.width,root.height,false)
                            root = root.withChild(field)
                            selectedId = field.id
                        }
                        else -> message("Desenhe dentro da área.")
                    }
                    pending=null
                    hit=null
                    refresh()
                }
                invalidate()
            }
            MotionEvent.ACTION_CANCEL -> { pending=null; hit=null; invalidate() }
        }
        return true
    }
}
