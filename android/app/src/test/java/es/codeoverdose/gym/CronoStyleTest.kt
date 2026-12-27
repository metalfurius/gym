package es.codeoverdose.gym

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import es.codeoverdose.gym.ui.CronoDark
import es.codeoverdose.gym.ui.CronoLight
import es.codeoverdose.gym.ui.cronoRestFraction
import org.junit.Assert.*
import org.junit.Test

class CronoStyleTest {
    private fun contrast(a:Color,b:Color):Float {
        val x=a.luminance();val y=b.luminance()
        return (maxOf(x,y)+.05f)/(minOf(x,y)+.05f)
    }
    @Test fun `primary actions and navigation remain readable in both Crono themes`() {
        listOf(CronoDark,CronoLight).forEach { c ->
            listOf(c.onPrimary to c.primary,c.onBackground to c.background,c.onSurface to c.surface,
                c.onSurfaceVariant to c.background,c.onSurfaceVariant to c.surface,c.onSurfaceVariant to c.surfaceVariant,
                c.primary to c.surface,c.primary to c.background,c.inverseOnSurface to c.inverseSurface,
                c.onSecondaryContainer to c.secondaryContainer).forEach {(fg,bg)->
                assertTrue("Insufficient text contrast: $fg on $bg",contrast(fg,bg)>=4.5f)
            }
            assertTrue(contrast(c.outline,c.surface)>=3f)
        }
        assertEquals(Color(0xFF0B100E),CronoDark.background)
        assertEquals(Color(0xFFC3F58A),CronoDark.primary)
    }
    @Test fun `dial uses actual remaining milliseconds and clamps completed or invalid durations`() {
        assertEquals(1f,cronoRestFraction(45000,45),.0001f)
        assertEquals(.5f,cronoRestFraction(15000,30),.0001f)
        assertEquals(.25f,cronoRestFraction(250,1),.0001f)
        assertEquals(0f,cronoRestFraction(0,30),.0001f)
        assertEquals(0f,cronoRestFraction(-1,30),.0001f)
        assertEquals(1f,cronoRestFraction(45001,45),.0001f)
        assertEquals(0f,cronoRestFraction(1,0),.0001f)
        assertEquals(1f,cronoRestFraction(86400000,86400),.0001f)
    }
}
