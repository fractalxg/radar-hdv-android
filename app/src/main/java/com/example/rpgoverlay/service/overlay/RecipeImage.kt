package com.example.rpgoverlay.service.overlay

import android.graphics.*
import java.io.ByteArrayOutputStream

// Stack enlarged labels vertically so adjacent fractions cannot merge into one word.
internal fun Bitmap.recipeLabels(): Pair<Bitmap,Set<Int>> {
    val labels = Bitmap.createBitmap(224,112*8,Bitmap.Config.ARGB_8888)
    val canvas = Canvas(labels)
    canvas.drawColor(Color.BLACK)
    val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    val occupied = mutableSetOf<Int>()
    for (slot in 0..7) {
        val left = width*slot/8
        val right = width*(slot+1)/8
        val top = slot*112
        canvas.drawBitmap(this,Rect(left,0,right,maxOf(1,height/2)),
            Rect(12,top+6,212,top+106),paint)
        var low = 255
        var high = 0
        for (x in 1..9) for (y in 3..8) {
            val c = getPixel(left+(right-left)*x/10,height*y/10)
            val v = maxOf(Color.red(c),Color.green(c),Color.blue(c))
            low = minOf(low,v)
            high = maxOf(high,v)
        }
        if (high-low > 52) occupied.add(slot)
    }
    return labels to occupied
}

internal fun Bitmap.thumbnail(maxWidth: Int): ByteArray {
    val w = minOf(width,maxWidth)
    val h = (height.toLong()*w/width).coerceIn(1,160).toInt()
    return ByteArrayOutputStream().use {
        Bitmap.createScaledBitmap(this,w,h,true).compress(Bitmap.CompressFormat.PNG,100,it)
        it.toByteArray()
    }
}
