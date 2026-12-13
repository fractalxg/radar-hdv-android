package com.example.rpgoverlay

import com.example.rpgoverlay.domain.*
import com.google.gson.Gson
import org.junit.Assert.*
import org.junit.Test

class FieldLinksTest {
    private val a = Area("a","Nome",true,Box(10,10,80,40),400,300,false,ruleId="digits")
    private val b = a.copy(id="b",name="Ícone",text=false,box=Box(10,70,80,80))
    private val c = a.copy(id="c",name="Lotes",listMode=ListMode.ROWS,box=Box(110,70,80,150))
    private val d = c.copy(id="d",name="Preços",box=Box(210,70,80,150))
    private val root = a.copy(id="r",box=Box(0,0,380,280),children=listOf(a,b,c,d))

    @Test fun severalLinksSurviveReopeningAndOnlyOneIsRemoved() {
        val saved = root.toggleLink("a","b").toggleLink("c","b").toggleLink("a","c")
        val restored = Gson().fromJson(Gson().toJson(saved),Area::class.java)
        assertEquals(3,restored.connections().size)
        assertEquals("Nome, Lotes",restored.associations(b))
        assertEquals(listOf(b),restored.linkedImages())
        val next = restored.toggleLink("b","a")
        assertEquals("Lotes",next.associations(b))
        assertEquals(1,next.unlinked("b").connections().size)
        assertEquals(next,next.toggleLink("b","b"))
        assertEquals(next,next.toggleLink("missing","a"))
    }

    @Test fun oldColumnsKeepTheirAlignmentAlongsideOtherLinks() {
        val legacy = root.linkColumns("c","d")
        val mixed = legacy.toggleLink("d","b")
        val pair = mixed.outputs().single { it.listMode == ListMode.PAIRED }
        assertEquals("Ícone",mixed.associations(pair))
        assertEquals(legacy.outputs().last(),pair)
        assertEquals(4,mixed.toggleLink("d","c").outputs().size)
    }

    @Test fun duplicateIsInsideAndIndependent() {
        val saved = root.linkColumns("c","d").toggleLink("d","a")
        val next = saved.duplicateField(saved.children!!.last(),"copy")
        val copy = next.children!!.last()
        assertEquals(d.ruleId,copy.ruleId)
        assertEquals(d.listMode,copy.listMode)
        assertEquals("Preços 2",copy.name)
        assertEquals(copy.box,copy.box.inside(root.box))
        assertNotEquals(d.box,copy.box)
        assertEquals("",next.associations(copy))
        assertEquals(saved.connections(),next.connections())
        assertEquals("Preços 3",next.duplicateField(d,"copy2").children!!.last().name)
    }

    @Test fun twoImagesOrStackedListsLinkWithoutLosingFields() {
        val image = b.copy(id="e",name="Outra")
        val stacked = d.copy(box=Box(110,230,80,40))
        val changed = root.withChild(image).withChild(stacked).toggleLink("b","e").toggleLink("c","d")
        assertEquals(5,changed.outputs().size)
        assertEquals(2,changed.linkedImages().size)
        assertEquals("Preços",changed.associations(c))
    }
}
