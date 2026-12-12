package com.example.rpgoverlay

import com.example.rpgoverlay.domain.*
import org.junit.Assert.*
import org.junit.Test
import com.google.gson.Gson

class LocatorTest {
    private val pixels = IntArray(240*160) { 0x181818 }
    private val locator = Locator(pixels,240,160)
    private val start = Box(30,50,48,32)

    private fun draw(rect: Box) {
        for (y in 0 until rect.h) for (x in 0 until rect.w) {
            pixels[(rect.y+y)*240+rect.x+x] = (x*413831+y*719719) and 0xffffff
        }
    }
    private fun learn(): VisualReference {
        draw(start)
        return requireNotNull(locator.learn(start)).also { pixels.fill(0x181818) }
    }
    @Test fun findAfterReloadAtEveryCorner() {
        val gson = Gson()
        val ref = gson.fromJson(gson.toJson(learn()),VisualReference::class.java)
        for (x in listOf(0,192)) for (y in listOf(0,128)) {
            val moved = start.copy(x=x,y=y)
            draw(moved)
            assertEquals(moved,locator.find(ref).box)
            pixels.fill(0x181818)
        }
    }
    @Test fun blankRegionDoesNotTrain() {
        assertNull(locator.learn(start))
    }
    @Test fun absentAndCoveredDoNotReturnOriginalCoordinates() {
        val ref = learn()
        assertNull(locator.find(ref).box)
        draw(start)
        assertNull(locator.find(ref,start).box)
    }
    @Test fun ambiguousMatchRejected() {
        val ref = learn()
        draw(start)
        draw(start.copy(x=146))
        assertEquals(Location(null,true),locator.find(ref))
    }
    @Test fun movedWithSmallContentChange() {
        val ref = learn()
        val moved = start.copy(x=99,y=23)
        draw(moved)
        for (x in 118..126) for (y in 36..42) pixels[y*240+x] = 0
        assertEquals(moved,locator.find(ref).box)
    }
}
