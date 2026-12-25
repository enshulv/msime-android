package app.msime.android.theme

object ThemeMode {
    private const val SYSTEM = "system"
    private const val DARK = "dark"
    private const val FOLLOW = "follow"

    fun isDark(mode: String, systemDark: Boolean): Boolean = if (mode == SYSTEM) systemDark else mode == DARK

    fun ofSettingsPages(settingsTheme: String, themeMode: String): String =
        if (settingsTheme == FOLLOW) themeMode else settingsTheme
}
