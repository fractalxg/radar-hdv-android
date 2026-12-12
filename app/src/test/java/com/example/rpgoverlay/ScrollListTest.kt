package com.example.rpgoverlay

import com.example.rpgoverlay.domain.*
import org.junit.Assert.*
import org.junit.Test

class ScrollListTest {
    private val field = Area("a","Item",true,Box(0,0,100,100),100,100,false,
        ruleId = "r", listMode = ListMode.ROWS)

    @Test fun automaticScroll() {
        val list = ScrollList()
        val first = listOf("A","B","B")
        val next = listOf("B","B","C")
        assertFalse(list.observe(first))
        assertTrue(list.observe(first))
        assertFalse(list.observe(listOf("ruído")))
        assertFalse(list.observe(next))
        assertTrue(list.observe(next))
        assertFalse(list.observe(next))
        assertEquals("A\nB\nB\nC",list.raw)
        list.undo()
        assertFalse(list.observe(next))
        assertEquals(3,list.size)
    }

    @Test fun guardAgainstGaps() {
        val list = ScrollList()
        list.append(listOf("A","B"))
        repeat(2) { list.observe(listOf("C","D")) }
        assertTrue(list.gap)
        assertEquals(2,list.size)
        repeat(2) { list.observe(listOf("B","C","D")) }
        assertFalse(list.gap)
        assertEquals(4,list.size)
    }

    @Test fun detectNestedList() {
        val root = field.copy(text=false,children=listOf(field.copy(id="child")))
        assertTrue(root.hasList())
        assertFalse(root.copy(children=null).hasList())
    }

    @Test fun scrollAndUndo() {
        val list = ScrollList()
        val first = listOf("vitalidade","agilidade","sabedoria","golpes críticos","AL","danos")
        val next = first.takeLast(3) + listOf("ar","críticos","resistência neutra")
        assertEquals(6,list.append(first))
        assertEquals(3,list.append(next))
        assertEquals(9,list.size)
        assertEquals(0,list.append(first))
        list.undo()
        assertEquals(first,list.raw.lines())
        list.clear()
        assertEquals(0,list.size)
    }

    @Test fun repeatedOffers() {
        val list = ScrollList()
        val offers = List(3) { "658 | 75,000" }
        list.append(offers)
        list.append(offers.take(2) + "701 | 79,949")
        assertEquals(offers + "701 | 79,949",list.raw.lines())
    }

    @Test fun columnsAndMissingPrice() {
        val scan = Recognition("649 658 701 74,000 79,949",listOf(
            Word(0,3,Box(10,5,20,10)), Word(4,7,Box(10,25,20,10)),
            Word(8,11,Box(10,45,20,10)), Word(12,18,Box(60,6,30,10)),
            Word(19,25,Box(60,44,30,10))))
        assertEquals(listOf("649 | 74,000","701 | 79,949"),scan.rows(ListMode.PRICES,100,100))
    }

    @Test fun perLine() {
        assertEquals("12\n13",Extraction(listOf(TextRule("r","Preço","^([0-9]+)")))
            .extract(field,"12 G\nignorar\n13 G"))
    }

    @Test fun removeFromTree() {
        val root = field.copy(children = listOf(field.copy(id="b"),field.copy(id="c",ruleId="other")))
        val updated = root.withoutRule("r")
        assertNull(updated.ruleId)
        assertEquals(listOf(null,"other"),updated.children!!.map { it.ruleId })
    }
}
