package app.vela.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeypadLayoutTest {
    @Test fun autoTreatsPhysicalDpadOrSmallScreenAsKeypad() {
        assertTrue(KeypadLayout.resolve(KeypadLayout.Mode.AUTO, false, 240, 320))
        assertTrue(KeypadLayout.resolve(KeypadLayout.Mode.AUTO, false, 320, 240))
        assertTrue(KeypadLayout.resolve(KeypadLayout.Mode.AUTO, true, 412, 892))
        assertFalse(KeypadLayout.resolve(KeypadLayout.Mode.AUTO, false, 412, 892))
        assertFalse(KeypadLayout.resolve(KeypadLayout.Mode.AUTO, false, 0, 0))
    }

    @Test fun explicitChoiceWinsOverDeviceAndGeometry() {
        assertTrue(KeypadLayout.resolve(KeypadLayout.Mode.KEYPAD, false, 720, 1024))
        assertFalse(KeypadLayout.resolve(KeypadLayout.Mode.TOUCH, true, 240, 320))
    }
}
