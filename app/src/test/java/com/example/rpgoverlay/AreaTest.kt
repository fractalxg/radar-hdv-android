package com.example.rpgoverlay

import com.example.rpgoverlay.domain.*
import org.junit.Assert.*
import org.junit.Test

class AreaTest {
    @Test fun drawBackward() {
        assertEquals(Box(10,30,90,70),Box.between(100,100,10,30,false))
        assertEquals(Box(30,30,70,70),Box.between(100,100,10,30,true))
    }

    @Test fun repositionAndScale() {
        assertEquals(Box(0,90,10,10),Box(-1,120,10,10).fit(100,100))
        assertEquals(Box(20,20,40,20),Box(10,10,20,10).scale(100,50,200,100))
    }

    @Test fun preserveSquareAndOrientation() {
        val a = Area("1","Ícone",false,Box(70,20,30,30),100,50,true)
        assertFalse(a.matches(50,100))
        assertEquals(Box(140,20,60,60),a.bounds(200,80))
    }
}
