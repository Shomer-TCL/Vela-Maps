package app.vela.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DpadFocusPaletteTest {
    private fun contrast(a: Color, b: Color): Float {
        val first = a.luminance()
        val second = b.luminance()
        return (maxOf(first, second) + 0.05f) / (minOf(first, second) + 0.05f)
    }

    @Test fun `light focus preserves the readability of normal light UI text and ring`() {
        // Current light scheme and other light backgrounds (e.g. a dynamic light theme).
        for (background in listOf(Color(0xFFF8F9FA), Color.White, Color(0xFFEFE8DE))) {
            val palette = dpadFocusPalette(background)
            assertEquals(Color(0xFFE7F0FF), palette.fill)
            assertEquals(Color(0xFF174C9C), palette.ring)
            for (text in listOf(Color(0xFF1F1F1F), Color(0xFF444746), Color(0xFF202124), Color(0xFF5F6368))) {
                assertTrue("Focused text $text", contrast(text, palette.fill) >= 4.5f)
            }
            for (surface in listOf(background, Color(0xFFE8EAED), Color(0xFFDADCE0), palette.fill)) {
                assertTrue("Focus ring against $surface", contrast(palette.ring, surface) >= 3f)
            }
        }
    }

    @Test fun `dark and true black backgrounds keep the existing palette`() {
        for (background in listOf(Color(0xFF0B0E13), Color.Black, Color(0xFF252026))) {
            val palette = dpadFocusPalette(background)
            assertEquals(Color(0xFF1E2A3C), palette.fill)
            assertEquals(Color(0xFF3D8BFF), palette.ring)
            assertTrue(contrast(Color(0xFFF2F4F7), palette.fill) >= 4.5f)
        }
    }

    @Test fun `white ink on explicit dark controls stays readable in a light app`() {
        for (surface in listOf(Color.Black, Color(0xFF3C4043), Color(0xFF00654F))) {
            val palette = dpadFocusPalette(Color.White, surface)
            assertEquals(Color(0xFF1E2A3C), palette.fill)
            assertTrue(contrast(Color.White, palette.fill) >= 4.5f)
            assertTrue(contrast(palette.ring, surface) >= 3f)
        }
        val light = dpadFocusPalette(Color.White, Color(0xFFE8EAED))
        assertEquals(dpadFocusPalette(Color.White), light)
        assertEquals(dpadFocusPalette(Color.Black), dpadFocusPalette(Color.Black, Color.White))
    }
}
