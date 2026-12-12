package com.example.rpgoverlay

import com.example.rpgoverlay.domain.*
import com.google.gson.Gson
import org.junit.Assert.*
import org.junit.Test

class ExtractionTest {
    private val price = TextRule("p","Preço","""Preço:\s*([0-9.]+)""")
    private val number = TextRule("n","Número","""\d+""")
    private val field = Area("a","Preço",true,Box(0,0,80,80),120,100,false,ruleId=price.id)
    private val rules = listOf(price, number)
    private val engine = Extraction(rules)
    private val raw = "Preço: 12.500 kamas"

    @Test fun extractsOnlyFirstCapture() {
        assertEquals("12.500",engine.extract(field,raw))
        assertNull(engine.extract(field,"Sem preço"))
        assertEquals("12",engine.extract(field.copy(ruleId="n"),raw))
    }

    @Test fun optionalGroupAndEmptyInput() {
        val optional = TextRule("p","Opcional","(abc)?xyz")
        assertNull(Extraction(listOf(optional)).extract(field,"xyz"))
        assertNull(engine.extract(field,""))
        assertNull(engine.extract(field.copy(text=false),raw))
    }

    @Test fun invalidCodeIsRejected() {
        for (code in listOf("(", "", "a".repeat(513), "(?=x)")) {
            assertThrows(IllegalArgumentException::class.java) { price.copy(code=code).compile() }
        }
    }

    @Test fun selectionAndLibrarySurviveReload() {
        val gson = Gson()
        val loaded = gson.fromJson(gson.toJson(field),Area::class.java)
        val restoredRules = gson.fromJson(gson.toJson(rules),Array<TextRule>::class.java).toList()
        assertEquals("12.500",Extraction(restoredRules).extract(loaded,raw))
        assertEquals(raw,engine.extract(loaded.copy(ruleId=null),raw))
    }

    @Test fun correctionIsLocalToInputFieldAndRule() {
        val saved = mutableMapOf(engine.key(field,raw) to "12500")
        fun result(a: Area, s: String) = FieldValue(engine.extract(a,s), saved[engine.key(a,s)]).finalValue
        assertEquals("12500",result(field.copy(name="Valor"),raw))
        assertEquals("12.500",result(field.copy(id="b"),raw))
        assertEquals("12",result(field.copy(ruleId="n"),raw))
        assertEquals("12.900",result(field,"Preço: 12.900 kamas"))
        saved.clear()
        assertEquals("12.500",result(field,raw))
    }
}
