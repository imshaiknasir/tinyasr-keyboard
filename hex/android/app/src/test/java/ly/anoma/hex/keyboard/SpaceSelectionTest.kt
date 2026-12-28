package ly.anoma.hex.keyboard

import org.junit.Assert.*
import org.junit.Test
import java.lang.reflect.Proxy

class SpaceSelectionTest {
    @Test fun driftFlickReversalAndSelection() {
        val g = SpaceGesture(17f, 12f, 8f)
        g.down(0f, 0f, 0)
        assertNull(g.move(19f, 0f, 55))
        assertNull(g.move(20f, -42f, 155))
        assertTrue(g.up())
        g.down(0f, 0f, 200)
        assertEquals(2, g.move(35f, 0f, 250))
        assertFalse(g.up())
        assertEquals(2, g.move(34f, -30f, 310))
        assertTrue(g.selecting)
        assertEquals(0, g.move(0f, 0f, 330))
        assertTrue(g.selecting)
        g.down(0f, 0f, 500)
        assertFalse(g.selecting)
        g.hold()
        assertEquals(-1, g.move(-12f, 0f, 1010))
        assertEquals(-1, g.move(-11f, 0f, 1020))
        assertFalse(g.up())
    }

    @Test fun selectionKeepsGraphemesAndSecureEditorsPrivate() {
        var selection = 0 to 0
        var reads = 0
        var arrows = 0
        val type = KeyboardTextTarget::class.java
        val editor = Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, method, args ->
            when (method.name) {
                "before" -> { reads++; "a👍🏽" }
                "after" -> { reads++; "e\u0301b" }
                "setSelection" -> { selection = args[0] as Int to args[1] as Int; true }
                "sendKey" -> { arrows++; null }
                else -> error(method.name)
            }
        } as KeyboardTextTarget
        val slide = CursorSlide(editor, 5, 5, true)
        slide.moveTo(-1)
        assertEquals(1 to 1, selection)
        slide.moveTo(-1, true)
        assertEquals(5 to 1, selection)
        slide.moveTo(1, true)
        assertEquals(5 to 7, selection)
        slide.moveTo(0, true)
        assertEquals(5 to 5, selection)
        CursorSlide(editor, 5, 5, false).moveTo(-2, true)
        assertEquals(2, reads)
        assertEquals(2, arrows)
    }
}
