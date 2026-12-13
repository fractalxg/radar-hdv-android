package com.example.rpgoverlay

import com.example.rpgoverlay.domain.*
import com.google.gson.Gson
import org.junit.Assert.*
import org.junit.Test

class ElementsTest {
    private val root = Area("table","Ofertas",true,Box(60,30,480,320),1000,800,false)
    private val qty = root.copy(id="q",name="Qtd",box=Box(60,30,55,20),fallback="1")
    private val cost = root.copy(id="k",name="K",box=Box(390,40,125,50))
    private val offers = root.configure(ElementGrid(key="q")).copy(children=listOf(cost,qty))
    private fun read(rows: List<Map<String,String>>) = offers.elementRows(rows) { _,raw -> raw }

    @Test fun vertical() {
        assertNull(offers.elementError())
        assertEquals(Box(0,240,55,20),offers.elementCells().last().crop)
        assertEquals(listOf(offers),offers.outputs())
        assertEquals(1,offers.namedOutputs().size)
    }

    @Test fun reorderWithGapsAndDefault() {
        val data = listOf(mapOf("k" to "179,998","q" to "1000"),emptyMap(),
            mapOf("k" to "1,790","q" to "10"),mapOf("k" to "97"))
        val result = read(data)
        assertEquals(listOf("Qtd = 1000 | K = 179,998","Qtd = 10 | K = 1,790","Qtd = 1 | K = 97"),result)
        assertEquals(result.reversed(),read(data.reversed()))
    }

    @Test fun horizontalRegexWithImage() {
        val icon = qty.copy(id="icon",text=false,name="Ícone",fallback=null,box=Box(60,50,55,40))
        val amounts = qty.copy(ruleId="frac",fallback=null)
        val area = root.copy(box=Box(60,30,480,60)).configure(ElementGrid(true,8,"icon"))
            .copy(children=listOf(amounts,icon))
        assertEquals(Box(420,20,55,40),area.elementCells().last().crop)
        val engine = Extraction(listOf(TextRule("frac","Quantidade","/([0-9]+)")))
        val data = listOf(mapOf("icon" to "#ABC","q" to "5/22"),mapOf("icon" to "#DEF","q" to "3/1"))
        assertEquals(listOf("Ícone = #ABC | Qtd = 22","Ícone = #DEF | Qtd = 1"),
            area.elementRows(data,engine::extract))
    }

    @Test fun duplicateAndMissing() {
        assertNotNull(offers.configure(ElementGrid()).elementError())
        val duplicate = read(listOf(mapOf("k" to "97"),mapOf("k" to "99")))
        assertTrue(duplicate.last().contains("Qtd = ?"))
        assertTrue(read(listOf(mapOf("q" to "100"))).single().contains("K = ?"))
    }

    @Test fun storageAndResize() {
        val gson = Gson()
        assertEquals(offers,gson.fromJson(gson.toJson(offers),Area::class.java))
        val horizontal = offers.configure(ElementGrid(true,8,"q"))
        assertNull(horizontal.elementError())
        assertEquals(16,horizontal.elementCells().size)
    }
}
