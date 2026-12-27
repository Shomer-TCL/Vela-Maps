package app.vela.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class KeypadLayoutTest {
    @Test fun freshOrExistingRegularInstallDefaultsToCompact() {
        for (saved in listOf(null, "", "AUTO", "unknown"))
            assertEquals(KeypadLayout.Mode.COMPACT, KeypadLayout.decode(saved))
    }

    @Test fun persistedUserChoiceWinsWithoutHardwareOrGeometry() {
        for (mode in KeypadLayout.Mode.entries)
            assertEquals(mode, KeypadLayout.decode(mode.name))
    }

    @Test fun previousTrialPreferenceCanBeReadWithoutMigration() {
        assertEquals(KeypadLayout.Mode.COMPACT, KeypadLayout.decode("KEYPAD"))
        assertEquals(KeypadLayout.Mode.CLASSIC, KeypadLayout.decode("TOUCH"))
    }
}
