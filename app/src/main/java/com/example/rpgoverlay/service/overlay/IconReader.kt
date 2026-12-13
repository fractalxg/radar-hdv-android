package com.example.rpgoverlay.service.overlay

import android.graphics.*
import android.graphics.drawable.BitmapDrawable
import android.text.SpannableString
import android.text.style.ImageSpan
import android.widget.TextView
import com.example.rpgoverlay.domain.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Crop each label independently. A second, contrast-enhanced view keeps a
// missed separator from silently turning "0/1" into the quantity 011.
internal suspend fun Bitmap.readIcons(layout: IconList, read: suspend (Bitmap) -> Recognition): String =
    withContext(Dispatchers.Default) {
        val cells = layout.cells(width,height)
        val ids = cells.map { b ->
            val skip = b.h/3
            visualId(b.copy(y=b.y+skip,h=b.h-skip))
        }
        val sheet = Bitmap.createBitmap(320,112*cells.size,Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(sheet)
            val paint = Paint(Paint.FILTER_BITMAP_FLAG)
            fun prepare(enhanced: Boolean) {
                canvas.drawColor(Color.BLACK)
                paint.colorFilter = if (!enhanced) null else ColorMatrixColorFilter(floatArrayOf(
                    2f,0f,0f,0f,-135f, 0f,2f,0f,0f,-135f, 0f,0f,2f,0f,-135f, 0f,0f,0f,1f,0f))
                cells.forEachIndexed { i,b ->
                    val h = maxOf(1,b.h*(if (enhanced) 36 else 45)/100)
                    val scale = minOf(296f/b.w,86f/h)
                    val y = 112*i+12
                    canvas.drawBitmap(this@readIcons,Rect(b.x,b.y,b.x+b.w,b.y+h),
                        Rect(12,y,12+(scale*b.w).toInt(),y+(scale*h).toInt()),paint)
                }
            }
            prepare(false)
            val first = read(sheet).slotLabels(cells.size)
            val second = if (layout.fraction) {
                prepare(true)
                read(sheet).slotLabels(cells.size)
            } else List(cells.size) { "" }
            layout.rows(ids,first,second).joinToString("\n")
        } finally { sheet.recycle() }
    }

internal fun TextView.showIcons(layout: IconList, image: Bitmap, value: String) {
    val cells = layout.cells(image.width,image.height)
    val formatted = SpannableString(value)
    val size = (34*resources.displayMetrics.density).toInt()
    Regex("""(?m)^(\d+)\. (#[a-f0-9]+|\?) × """).findAll(value).forEach { hit ->
        val b = cells.getOrNull(hit.groupValues[1].toInt()-1) ?: return@forEach
        val icon = BitmapDrawable(resources,Bitmap.createBitmap(image,b.x,b.y,b.w,b.h))
        icon.setBounds(0,0,size,size)
        val range = hit.groups[2]!!.range
        formatted.setSpan(ImageSpan(icon),range.first,range.last+1,0)
    }
    text = formatted
}
