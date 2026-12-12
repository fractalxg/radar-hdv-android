package com.example.rpgoverlay

import com.example.rpgoverlay.domain.*
import org.junit.Assert.*
import org.junit.Test

class GuideTest {
    private val root = Area("1","Mercado",true,Box(0,0,80,80),120,100,true)
    private val child = root.copy(id="2", name="Lotes",box=Box(1,1,40,40))
    private val price = root.copy(id="3",name="Preço",box=Box(2,2,10,10))
    private val tree = root.withChild(child.withChild(price))

    @Test fun guidesIncludeContainersAndLeaves() {
        assertEquals(listOf("Mercado","Lotes","Preço"),tree.guides().map { it.label })
        assertEquals(listOf(0,1,2),tree.guides().map { it.depth })
        assertEquals(listOf("Lotes › Preço"),tree.namedOutputs().map { it.first })
    }

    @Test fun legacySquaresUnlockWithoutMoving() {
        val unlocked = tree.editable()
        assertTrue(unlocked.guides().none { it.area.square })
        assertEquals(tree.guides().map { it.area.box },unlocked.guides().map { it.area.box })
    }

    @Test fun unnamedSiblingsKeepDistinctLabels() {
        val old = root.withChild(child.copy(name="")).withChild(price.copy(name=""))
        assertEquals(listOf("Campo 1","Campo 2"),old.namedOutputs().map { it.first })
    }
}
