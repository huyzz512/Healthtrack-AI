package com.healthtrackai.app.ui.product

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

class ProductContrastTest {
    private fun light(c: Color): Double {
        fun channel(v: Float)=if(v<=0.04045f)v/12.92 else ((v+0.055)/1.055).pow(2.4)
        return .2126*channel(c.red)+.7152*channel(c.green)+.0722*channel(c.blue)
    }
    private fun ratio(a: Color,b: Color): Double {
        val x=light(a);val y=light(b)
        return (maxOf(x,y)+.05)/(minOf(x,y)+.05)
    }
    @Test fun textAndSemanticTokensMeetNormalTextAAInBothThemes() {
        listOf(false,true).forEach {dark->
            val c=productColors(dark)
            val pairs=listOf(c.text to c.background,c.text to c.surface,c.muted to c.surface,
                c.primary to c.surface,c.onPrimary to c.primary,c.accent to c.surface)+c.semantic.map {it to c.surface}
            pairs.forEach {(foreground,background)->
                assertTrue("Insufficient text contrast, dark=$dark",ratio(foreground,background)>=4.5)
            }
        }
    }
}
