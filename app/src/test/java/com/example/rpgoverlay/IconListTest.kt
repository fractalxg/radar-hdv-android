package com.example.rpgoverlay

import com.example.rpgoverlay.domain.*
import com.google.gson.Gson
import org.junit.Assert.*
import org.junit.Test

class IconListTest {
    @Test fun keyRecipeKeepsEightAssociations() {
        val labels = List(8) { if (it == 6) "19/1" else "0/1" }
        val first = labels.toMutableList().apply { set(2,"011"); set(7,"07") }
        val rows = IconList().rows(List(8) { "#$it" },first,labels)
        assertEquals(List(8) { "${it+1}. #$it × 1" },rows)
    }

    @Test fun disagreementAndMissingSlashRequireReview() {
        val icons = IconList()
        assertEquals("?",icons.value("0/7","0/1"))
        assertEquals("?",icons.value("011","07"))
        assertEquals("22",icons.value("O / 22",""))
        assertEquals("1",icons.value("99+/1","O/I"))
        assertEquals("19/1",icons.copy(fraction=false).value("19/1",""))
    }

    @Test fun emptyPositionNeverShiftsNextIcon() {
        val list = IconList(3)
        val scan = Recognition("0/2 0/4",listOf(
            Word(4,7,Box(2,248,40,20)),Word(0,3,Box(2,24,40,20))))
        val labels = scan.slotLabels(3)
        assertEquals(listOf("1. #a × 2","3. #c × 4"),
            list.rows(listOf("#a","","#c"),labels,labels))
        assertEquals(684,IconList().cells(684,106).sumOf { it.w })
        assertEquals(106,list.copy(horizontal=false).cells(684,106).sumOf { it.h })
    }

    @Test fun reorderAndRestoreWithLinkedColumns() {
        val a = Area("a","A",true,Box(0,0,10,10),100,100,false,listMode=ListMode.ROWS)
        val b = a.copy(id="b",name="B",box=Box(20,0,10,10))
        val c = a.copy(id="c",name="C",listMode=ListMode.ICONS,icons=IconList(5))
        val root = a.copy(id="r",children=listOf(a,c,b),listMode=null).linkColumns("a","b")
        val moved = root.moveOutput(1,-1)
        val restored = Gson().fromJson(Gson().toJson(moved),Area::class.java)
        assertTrue(restored.supportsCanvas())
        assertEquals(listOf("C","A | B"),restored.namedOutputs().map { it.first })
        assertEquals(c,restored.outputs().first())
        assertEquals(root.outputs(),restored.moveOutput(0,1).outputs())
    }
}
