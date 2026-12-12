package com.example.rpgoverlay

import com.example.rpgoverlay.domain.*
import com.google.gson.Gson
import org.junit.Assert.*
import org.junit.Test

class DefinitionTest {
    private val parent = Area("root","Mercado",true,Box(30,40,100,80),300,200,false)
    private val first = parent.copy(id="a",name="",box=Box(40,50,20,20))
    private val second = first.copy(id="b",box=Box(70,60,20,20),text=false)
    private val recognition = Recognition("100 100",listOf(
        Word(0,3,Box(10,10,20,10)),Word(4,7,Box(50,10,20,10))))

    @Test fun selectsSecondOccurrenceInDisplayCoordinates() {
        assertEquals(Box(78,48,24,14),recognition.selection(5,5,parent.box))
        assertNull(recognition.selection(3,3,parent.box))
    }
    @Test fun reverseSelectionIncludesBothWords() {
        assertEquals(Box(38,48,64,14),recognition.selection(6,0,parent.box))
    }
    @Test fun selectionCannotEscapeParent() {
        val small = Box(10,20,15,11)
        assertEquals(small,recognition.selection(0,6,small))
    }
    @Test fun movesNestedFieldsAndReadsOnlyLeaves() {
        val inner = first.copy(id="inside",box=Box(42,53,10,10))
        val root = parent.withChild(first.withChild(inner)).withChild(second)
        val resized = root.reframe(Box(0,0,200,160))
        assertEquals(listOf("inside","b"),resized.outputs().map { it.id })
        assertEquals(Box(24,26,20,20),resized.outputs().first().box)
        assertEquals(Box(80,40,40,40),resized.outputs().last().box)
        assertEquals(root,Gson().fromJson(Gson().toJson(root),Area::class.java))
    }
    @Test fun replacesExistingFieldWithoutDuplicating() {
        val changed = parent.withChild(first).withChild(second).withChild(first.copy(text=false))
        assertEquals(2,changed.outputs().size)
        assertTrue(changed.outputs().none { it.text })
    }
    @Test fun loadsOldAreaWithoutChildren() {
        val old = """{"id":"root","name":"Mercado","text":true,"box":{"x":30,"y":40,"w":100,"h":80},"width":300,"height":200,"square":false}"""
        assertEquals(listOf(parent),Gson().fromJson(old,Area::class.java).outputs())
    }
}
