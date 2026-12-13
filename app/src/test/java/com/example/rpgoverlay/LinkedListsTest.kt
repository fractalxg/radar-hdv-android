package com.example.rpgoverlay

import com.example.rpgoverlay.domain.*
import com.google.gson.Gson
import org.junit.Assert.*
import org.junit.Test

class LinkedListsTest {
    private val left = Area("a","Gemas",true,Box(10,30,70,130),400,300,false,listMode=ListMode.ROWS)
    private val right = left.copy(id="b",name="Kamas",box=Box(120,22,110,145))
    private val parent = left.copy(id="p",name="Item",box=Box(0,0,300,200),listMode=null,
        children=listOf(right,left))

    @Test fun pairBothDirectionsAndRestore() {
        val saved = parent.linkColumns("b","a")
        val restored = Gson().fromJson(Gson().toJson(saved),Area::class.java)
        assertEquals(parent.linkColumns("a","b"),restored)
        assertEquals("Gemas | Kamas",restored.namedOutputs().single().first)
        assertEquals(Box(10,22,220,145),restored.outputs().single().box)
        assertEquals(2,restored.unlinked("b").outputs().size)
        assertEquals(Box(75,62,220,145),restored.reframe(Box(65,40,300,200)).outputs().single().box)
    }

    @Test fun missingMiddleCellDoesNotShift() {
        val target = parent.linkColumns("a","b").outputs().single()
        val scan = Recognition("10 20 30 100 300",listOf(
            Word(0,2,Box(10,12,20,12)),Word(3,5,Box(10,50,20,12)),
            Word(6,8,Box(10,88,20,12)),Word(9,12,Box(130,14,40,12)),
            Word(13,16,Box(130,87,40,12))))
        assertEquals(listOf("10 | 100","30 | 300"),scan.pairedRows(target) { _,v -> v })
        assertEquals(listOf("30 | 300"),scan.pairedRows(target) { _,v -> v.takeUnless { it == "100" } })
    }

    @Test fun rejectOverlapAndImages() {
        val overlap = parent.withChild(right.copy(box=left.box))
        assertEquals(overlap,overlap.linkColumns("a","b"))
        val image = parent.withChild(right.copy(text=false))
        assertEquals(image,image.linkColumns("a","b"))
    }
}
