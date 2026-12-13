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
    private val layers = CanvasLayers()
    val hiddenFields get() = layers.hiddenFields(root)
    private val visibleFields get() = layers.visibleFields(root,selectedId)

    fun hideSelected() {
        if (selectedId == root.id) return
        layers.hide(selectedId)
        selectedId = root.id
        invalidate()
        refresh()
    }

    fun restore(id: String? = null) {
        if (id == null) layers.showAll() else layers.show(id)
        selectedId = id ?: root.id
        invalidate()
        refresh()
    }

    private var connecting = false
    private var startPort = PointF()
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
        invalidate()
    }

    fun duplicate() {
        val id = UUID.randomUUID().toString()
        root = root.duplicateField(selected,id)
        selectedId = id
        invalidate()
        refresh()
    }

    private fun Area.ports(): List<PointF> {
        val y = box.y+box.h/2f
        return listOf(PointF(box.x-7*scale,y),PointF(box.x+box.w+7*scale,y))
    }

    private fun portAt(x: Int,y: Int) = visibleFields.asReversed().flatMap { field ->
        field.ports().map { field to it }
    }.minByOrNull { PointF.length(it.second.x-x,it.second.y-y) }
        ?.takeIf { PointF.length(it.second.x-x,it.second.y-y) <= 13*scale }

    fun deleteSelected() {
        root = root.unlinked(selectedId)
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
        val fields = visibleFields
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
        }
        brush.strokeWidth = 2*scale
        brush.color = mint
        val byId = fields.associateBy { it.id }
        for (edge in layers.visibleLinks(root)) {
            val a = byId.getValue(edge.a)
            val b = byId.getValue(edge.b)
            val (from,to) = a.ports().flatMap { p -> b.ports().map { p to it } }
                .minBy { (p,q) -> PointF.length(p.x-q.x,p.y-q.y) }
            canvas.drawLine(from.x,from.y,to.x,to.y,brush)
        }
        if (connecting) canvas.drawLine(startPort.x,startPort.y,x1.toFloat(),y1.toFloat(),brush)
        for (field in fields) for (point in field.ports()) {
            brush.color = 0xff101d24.toInt()
            canvas.drawCircle(point.x,point.y,7*scale,brush)
            brush.color = mint
            canvas.drawCircle(point.x,point.y,5*scale,brush)
            brush.color = 0xff101d24.toInt()
            canvas.drawCircle(point.x,point.y,2*scale,brush)
        }
        pending?.let { drawBox(canvas,it,mint,"",true) }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val x = event.rawX.toInt()
        val y = event.rawY.toInt()
        val child = visibleFields.lastOrNull { it.box.containsPoint(x,y) }
        when(event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                x0=x; y0=y; x1=x; y1=y
                val port = portAt(x,y)
                connecting = port != null
                if (port != null) startPort = port.second
                val b = selected.box
                val main = selectedId == root.id
                left = main && abs(b.x-x) < 14*scale && x < b.x+b.w/2
                top = main && abs(b.y-y) < 14*scale && y < b.y+b.h/2
                resizing = !connecting && b.w > 0 && (left || abs(b.x+b.w-x)<14*scale) &&
                    (top || abs(b.y+b.h-y)<14*scale)
                shifting = !connecting && !resizing && b.w > 0 && main &&
                    x in b.x..b.x+b.w && abs(y-b.y) <= 10*scale
                hit = port?.first ?: if (resizing || shifting) selected else child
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
                            val target = portAt(x,y)?.first ?: child
                            if (source != null) {
                                selectedId = source.id
                                when {
                                    !moved -> message("Arraste o círculo até outro campo. Repita para desligar.")
                                    target == null -> Unit
                                    target.id != source.id -> root = root.toggleLink(source.id,target.id)
                                    (source.canLink || source.icons != null) &&
                                        abs(startPort.x-x) >= source.box.w -> {
                                        val next = if (source.icons == null)
                                            source.copy(listMode=ListMode.ICONS,ruleId=null,
                                                icons=IconList(horizontal=source.box.w >= source.box.h))
                                        else source.copy(listMode=ListMode.ROWS,icons=null)
                                        update(next)
                                    }
                                }
                            }
                            connecting = false
                        }
                        !moved -> selectedId = child?.id ?: root.id
                        next != null && root.box.w == 0 -> root = root.copy(box=next)
                        next != null && source != null -> {
                            val adjusted = if (resizing && source.id == root.id) {
                                // Adjusting the frame should not displace already aligned fields.
                                source.copy(box=next,children=source.children?.map { it.reframe(it.box.inside(next)) })
                            } else source.reframe(next)
                            update(adjusted)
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
            MotionEvent.ACTION_CANCEL -> { connecting=false; pending=null; hit=null; invalidate() }
        }
        return true
    }
}
