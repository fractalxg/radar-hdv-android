package com.example.rpgoverlay

import com.example.rpgoverlay.domain.*
import org.junit.Assert.*
import org.junit.Test

class RecordTest {
    private val name = RecordedField("name","Nome","Capa de Rato Preto",false)
    private val effects = RecordedField("effects","Características","4 a 5 danos\n1 de AL",true)
    private val prices = RecordedField("prices","Preços","649 | 74,000\n658 | 75,000",true)
    private val fields = listOf(name,effects,prices)

    @Test fun duplicateIgnoresOrderCaseAndRangeSpacing() {
        assertEquals(fingerprint(fields),fingerprint(listOf(prices,
            effects.copy(value="1 de AL\n4a 5 danos"),name.copy(value=" CAPA DE RATO PRETO "))))
    }

    @Test fun sameNameDifferentValues() {
        val original = fingerprint(fields)
        for (changed in listOf(
            listOf(name,effects.copy(value="5 danos\n1 de AL"),prices),
            listOf(name,effects,prices.copy(value="649 | 74,001\n658 | 75,000")),
            listOf(name,effects,prices.copy(value=prices.value+"\n658 | 75,000"))
        )) assertNotEquals(original,fingerprint(changed))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectMissingPrice() {
        fingerprint(listOf(name,prices.copy(value=" ")))
    }

    @Test fun legacyMode() {
        assertEquals(ListMode.ROWS,com.google.gson.Gson().fromJson("\"PRICES\"",ListMode::class.java))
    }

    @Test fun capeScreenshots() {
        val list = ScrollList()
        val top = listOf("71 a 100 de vitalidade","31 a 40 de agilidade","11 a 20 de sabedoria",
            "1a 2% de golpes críticos","1 de AL","4 a 5 danos")
        val bottom = listOf("1 a 2% de golpes críticos","1 de AL","4a 5 danos","4 a 6 danos de ar",
            "3 a 4 danos críticos","4 a 6% de resistência neutra")
        repeat(2) { list.observe(top) }
        repeat(2) { list.observe(bottom) }
        assertFalse(list.gap)
        assertEquals(top + bottom.drop(3),list.raw.lines())
    }

    @Test fun edgeAligned() {
        assertEquals(listOf("resistência"),Recognition("resistência",
            listOf(Word(0,11,Box(0,80,90,20)))).rows(100,100))
    }
}
