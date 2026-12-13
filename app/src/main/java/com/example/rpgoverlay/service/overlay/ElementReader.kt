package com.example.rpgoverlay.service.overlay

import android.graphics.*
import com.example.rpgoverlay.domain.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Coarse visual signature for the selected crop, not a resource name.
internal fun Bitmap.visualId(box: Box): String {
    var low = 255
    var high = 0
    val colors = mutableListOf<Int>()
    for (y in 0..7) for (x in 0..7) {
        val c = getPixel(box.x + (2*x+1)*box.w/16,box.y + (2*y+1)*box.h/16)
        val v = (Color.red(c)*3 + Color.green(c)*6 + Color.blue(c))/10
        low = minOf(low,v)
        high = maxOf(high,v)
        colors.add(c)
    }
    if (high-low < 35) return ""
    val avg = colors.map { (Color.red(it)+Color.green(it)+Color.blue(it))/3 }.average()
    var bits = 0L
    colors.forEachIndexed { i,c ->
        if ((Color.red(c)+Color.green(c)+Color.blue(c))/3 > avg) bits = bits or (1L shl i)
    }
    return "#" + bits.toULong().toString(16)
}

internal suspend fun readElements(area: Area, image: Bitmap, store: TrainingStore,
                                  read: suspend (Bitmap) -> Recognition): String = withContext(Dispatchers.Default) {
    val grid = requireNotNull(area.grid)
    val rows = List(grid.count) { mutableMapOf<String,String>() }
    val cells = area.elementCells()
    for (cell in cells.filterNot { it.field.text })
        rows[cell.index][cell.field.id] = image.visualId(cell.crop)

    // Isolate the fields with padding, batching OCR instead of running once per cell.
    for (batch in cells.filter { it.field.text }.chunked(16)) {
        val sheet = Bitmap.createBitmap(480,96*batch.size,Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sheet)
        canvas.drawColor(Color.BLACK)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        batch.forEachIndexed { i,cell ->
            val b = cell.crop
            val scale = minOf(456f/b.w,68f/b.h)
            val w = (b.w*scale).toInt().coerceAtLeast(1)
            val h = (b.h*scale).toInt().coerceAtLeast(1)
            val y = 96*i+(96-h)/2
            canvas.drawBitmap(image,Rect(b.x,b.y,b.x+b.w,b.y+b.h),Rect(12,y,12+w,y+h),paint)
        }
        val scan = read(sheet)
        val groups = scan.words.groupBy { (it.box.y+it.box.h/2)/96 }
        batch.forEachIndexed { i,cell ->
            rows[cell.index][cell.field.id] = groups[i].orEmpty().sortedBy { it.box.x }
                .joinToString(" ") { scan.text.substring(it.start,it.end) }
        }
    }
    area.elementRows(rows) { field,raw -> store.evaluate(field,raw).finalValue }.joinToString("\n")
}
