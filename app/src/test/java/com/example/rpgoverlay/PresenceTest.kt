package com.example.rpgoverlay

import com.example.rpgoverlay.domain.*
import org.junit.Assert.*
import org.junit.Test

class PresenceTest {
    private val name = Area("n","Nome",true,Box(0,0,50,20),400,300,false)
    private val icon = name.copy(id="i",name="Ícone",text=false)
    private val prices = name.copy(id="p",name="Preços",listMode=ListMode.ROWS)
    private val root = name.copy(id="r",children=listOf(name,icon,prices))

    @Test fun optionalListBlankDoesNotHideNameAndIcon() {
        val values = mapOf("n" to "Trigo","p" to "  ")
        val captured = setOf("n","i","p")
        assertEquals(listOf(prices),root.presence(values,captured,emptySet()).missing)
        assertEquals(Presence(setOf("n","i"),emptyList()),root.presence(values,captured,setOf("p")))
    }

    @Test fun onlyCheckedImageCanBlock() {
        val optional = setOf("p","n")
        assertEquals(listOf(icon),root.presence(emptyMap(),emptySet(),optional).missing)
        assertTrue(root.presence(emptyMap(),setOf("i"),optional).missing.isEmpty())
    }

    @Test fun allOptionalAndNoDataNeverShowsOldValues() {
        val gate = root.presence(mapOf("p" to "old"),emptySet(),setOf("n","p","i"))
        assertTrue(gate.missing.isEmpty())
        assertTrue(gate.visible.isEmpty())
    }
}
