package com.example.rpgoverlay

import com.example.rpgoverlay.domain.*
import org.junit.Assert.*
import org.junit.Test

class MovingPanelTest {
    private val pixels = IntArray(480*320)
    private val finder = Locator(pixels,480,320)
    private val original = Box(32,60,156,128)
    private val child = Area("cost","Preço",true,Box(45,76,128,90),480,320,false,listMode=ListMode.ROWS)
    private val root = child.copy(id="panel",box=original,children=listOf(child),listMode=null,text=false)
    private fun paint(b: Box, value: Int) {
        pixels.fill(0)
        for (y in 0 until b.h) for (x in 0 until b.w) {
            pixels[(y+b.y)*480+b.x+x] = if (x in 13..140 && y in 16..105) value
                else (x*31277 + y*317003) and 0xffffff
        }
    }

    @Test fun movePanelAndChangeAllPrices() {
        paint(original,0xff0000)
        val ref = requireNotNull(finder.learnArea(root))
        assertTrue(finder.stillAt(ref,original,null))
        val end = original.copy(x=324,y=192)
        paint(end,0x00ff00)
        assertFalse(finder.stillAt(ref,original,null))
        val moved = requireNotNull(finder.find(ref).box)
        assertEquals(end,moved)
        assertEquals(Box(337,208,128,90),root.reframe(moved).outputs().single().box)
        assertTrue(finder.stillAt(ref,end,null))
        assertFalse(finder.stillAt(ref,end,end))
        assertEquals(original,root.box)
    }
    @Test fun noStableFeatures() {
        assertNull(finder.learnArea(root))
        assertNull(finder.learnArea(root.copy(children=listOf(child.copy(box=original)))))
    }
}
