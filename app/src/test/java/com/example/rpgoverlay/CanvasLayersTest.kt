package com.example.rpgoverlay

import com.example.rpgoverlay.domain.*
import org.junit.Assert.*
import org.junit.Test

class CanvasLayersTest {
    private val a = Area("a","Campo A",true,Box(10,10,80,40),400,300,false)
    private val b = a.copy(id="b",name="Campo B")
    private val root = a.copy(id="r",children=listOf(a,b)).toggleLink("a","b")

    @Test fun hiddenLayerDoesNotInterceptOrLoseLinks() {
        val layers = CanvasLayers()
        layers.hide(a.id)
        assertEquals(listOf(b),layers.visibleFields(root,a.id))
        assertTrue(layers.visibleLinks(root).isEmpty())
        assertEquals(2,root.outputs().size)
        layers.show(a.id)
        assertEquals(a,layers.visibleFields(root,a.id).last())
        assertEquals(root.connections(),layers.visibleLinks(root))
    }

    @Test fun hideAllThenDrawAndReopen() {
        val layers = CanvasLayers()
        layers.hide(a.id)
        layers.hide(b.id)
        val c = a.copy(id="c")
        val edited = root.withChild(c)
        assertEquals(listOf(c),layers.visibleFields(edited,c.id))
        assertEquals(2,layers.hiddenFields(edited).size)
        assertTrue(CanvasLayers().hiddenFields(edited).isEmpty())
        layers.showAll()
        assertEquals(3,layers.visibleFields(edited,root.id).size)
    }
}
