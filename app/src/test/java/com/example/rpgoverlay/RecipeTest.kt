package com.example.rpgoverlay

import com.example.rpgoverlay.domain.*
import org.junit.Assert.*
import org.junit.Test

class RecipeTest {
    private fun read(vararg labels: String): List<String> {
        val text = StringBuilder()
        val words = labels.mapIndexed { index,label ->
            val start = text.length
            text.append(label)
            Word(start,text.length,Box(10,index*112+20,80,38))
        }
        return Recognition(text.toString(),words.reversed()).recipeRows(labels.indices.toSet())
    }

    @Test fun ingredientCounts() {
        assertEquals(listOf("Recurso 1 × 10"),read("0/10"))
        assertEquals(listOf("Recurso 1 × 2","Recurso 2 × 3"),read("99+/2","99+/3"))
        assertEquals(listOf("22","25","1","14","25","23"),
            read("5/22","0/25","3/1","18/14","12/25","0/23").map { it.substringAfter("× ") })
    }

    @Test fun eightSlots() {
        val counts = listOf(9,32,54,62,60,12,12,25)
        val lines = read(*counts.map { "0/$it" }.toTypedArray())
        assertEquals(counts.mapIndexed { i,n -> "Recurso ${i+1} × $n" },lines)
        assertTrue(validRecipe(lines.joinToString("\n")))
    }

    @Test fun unreadableCounts() {
        val lines = read("1/2","0/","2/4")
        assertEquals("Recurso 2 × ?",lines[1])
        assertFalse(validRecipe(lines.joinToString("\n")))
        assertNull(requiredCount("1/0"))
        assertTrue(Recognition("",emptyList()).recipeRows(emptySet()).isEmpty())
    }

    @Test fun independentArea() {
        val root = Area("r","Receitas",false,Box(50,270,434,525),1280,900,false).recipeLayout()
        assertEquals("Nome",root.identityField()?.name)
        assertEquals(3,root.outputs().size)
        assertEquals(ListMode.RECIPE,root.outputs().last().listMode)
        assertTrue(root.outputs().all { it.box.inside(root.box) == it.box })
    }
}
