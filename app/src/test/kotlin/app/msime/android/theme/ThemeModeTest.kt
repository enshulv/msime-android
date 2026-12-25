package app.msime.android.theme

import org.junit.Assert.assertEquals
import org.junit.Test

class ThemeModeTest {
    @Test
    fun theThemeModeOverridesTheSystem() {
        assertEquals(true, ThemeMode.isDark("system", true))
        assertEquals(false, ThemeMode.isDark("system", false))
        assertEquals(false, ThemeMode.isDark("light", true))
        assertEquals(true, ThemeMode.isDark("dark", false))
    }

    @Test
    fun theSettingsThemeFollowsTheThemeModeUnlessFixed() {
        assertEquals("system", ThemeMode.ofSettingsPages("follow", "system"))
        assertEquals("dark", ThemeMode.ofSettingsPages("follow", "dark"))
        assertEquals("light", ThemeMode.ofSettingsPages("light", "dark"))
        assertEquals("dark", ThemeMode.ofSettingsPages("dark", "light"))
    }
}
