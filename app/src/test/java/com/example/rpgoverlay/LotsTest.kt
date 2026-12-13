package com.example.rpgoverlay

import com.example.rpgoverlay.domain.*
import org.junit.Assert.*
import org.junit.Test

class LotsTest {
    private fun scan(vararg rows: String): List<String> {
        val words = mutableListOf<Word>()
        val text = StringBuilder()
        rows.forEachIndexed { i, row ->
            row.split(" ").forEachIndexed { column,value ->
                if (value != "-") {
                    val start = text.length
                    text.append(value)
                    val x = listOf(35,220,450)[column]
                    words.add(Word(start,text.length,Box(x,10 + 80*i + (if (column == 0) 0 else 21),45,18)))
                }
            }
        }
        return Recognition(text.toString(),words.reversed()).lots(580)
    }

    @Test fun tofu() {
        assertEquals(listOf("×1 | 1 G | 60 K","×10 | 9 G | 899 K","×100 | 183 G | 19,979 K",
            "×1000 | 2,010 G | 219,998 K"),
            scan("1000 2,010 219,998","100 183 19,979","10 9 899","- 1 60"))
    }

    @Test fun blueMissingHundred() {
        assertEquals(listOf("×1 | 1 G | 97 K","×10 | 17 G | 1,790 K","×1000 | 1,645 G | 179,998 K"),
            scan("1000 1,645 179,998","10 17 1,790","- 1 97"))
    }

    @Test fun whiteReordered() {
        val rows = arrayOf("100 453 49,495","10 44 4,797","1000 3,654 400,000","- 2 199")
        val expected = listOf("×1 | 2 G | 199 K","×10 | 44 G | 4,797 K","×100 | 453 G | 49,495 K",
            "×1000 | 3,654 G | 400,000 K")
        assertEquals(expected,scan(*rows))
        assertEquals(expected,scan(*rows.reversedArray()))
    }

    @Test fun noUnit() {
        assertEquals(listOf("×100 | 453 G | 49,495 K"),scan("100 453 49,495"))
    }

    @Test fun ambiguousOrIncomplete() {
        assertTrue(scan("- 1 97","- 17 1,790").isEmpty())
        assertTrue(scan("10 17 -").isEmpty())
        assertTrue(scan("1O 17 1,790").isEmpty())
    }
}
