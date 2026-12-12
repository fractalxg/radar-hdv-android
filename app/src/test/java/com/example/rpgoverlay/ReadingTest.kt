package com.example.rpgoverlay

import com.example.rpgoverlay.domain.*
import org.junit.Assert.*
import org.junit.Test

class ReadingTest {
    private val top = listOf("51 a 60 de vitalidade","31 a 40 de força","31 a 40 de sorte",
        "11 a 15 de sabedoria","3 a 4 danos","2 a 3 de bloqueio")
    private val bottom = listOf("31 a 40 de sorte","11 a 15 de sabedoria","3 a 4 danos",
        "2 a3 de bloqueio","4 a 5 de resistência às colisões","2 a 3% de resistência ao ar")

    @Test fun switchHelmet() {
        val session = ItemSession()
        val list = ScrollList()
        val prices = ScrollList()
        fun capture(name: String, page: List<String>, price: String) {
            when (session.accept(name,page.isNotEmpty())) {
                FrameState.NEW -> { list.clear(); prices.clear() }
                FrameState.SAME -> Unit
                else -> { list.observe(emptyList()); prices.observe(emptyList()); return }
            }
            list.observe(page)
            prices.observe(listOf(price,price))
        }
        repeat(2) { capture("Outro",listOf("1 invocações"),"649 | 74,000") }
        repeat(3) { capture("Capacete de Rachacouro",top,"614 | 70,000") }
        repeat(2) { capture("Capacete de Rachacouro",bottom,"614 | 70,000") }
        assertEquals(top + bottom.takeLast(2),list.raw.lines())
        assertEquals(List(2) { "614 | 70,000" },prices.raw.lines())
        assertTrue(list.contains(bottom))
    }

    @Test fun incompleteFrameBreaksConfirmation() {
        val s = ItemSession()
        s.accept("Capa",true)
        assertEquals(FrameState.CHECKING,s.accept("Capacete",true))
        assertEquals(FrameState.INACTIVE,s.accept("Capacete",false))
        assertEquals(FrameState.CHECKING,s.accept("Capacete",true))
        assertEquals(FrameState.INACTIVE,s.accept(" ",true))
        assertEquals(FrameState.SAME,s.accept("CAPA",true))
    }

    @Test fun reverseScrollAndUndo() {
        val list = ScrollList()
        list.append(bottom)
        repeat(2) { list.observe(top) }
        assertEquals(top.take(2)+bottom,list.raw.lines())
        list.undo()
        assertEquals(bottom,list.raw.lines())
    }

    @Test fun clippedEdgeAndSplitPrice() {
        val scan = Recognition("614 70 , 000 12",listOf(
            Word(0,3,Box(10,10,12,12)),Word(4,6,Box(65,10,9,12)),
            Word(7,8,Box(75,14,2,6)),Word(9,12,Box(78,10,14,12)),
            Word(13,15,Box(10,40,10,12))))
        assertEquals(listOf("614 | 70,000"),scan.rows(100,60))
        val partial = Recognition("um dois fim",listOf(Word(0,2,Box(1,5,10,12)),
            Word(3,7,Box(1,24,15,12)),Word(8,11,Box(1,46,10,4))))
        assertEquals(listOf("um","dois"),partial.rows(100,50))
    }
}
