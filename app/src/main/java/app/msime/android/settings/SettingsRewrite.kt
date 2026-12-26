package app.msime.android.settings

fun interface SettingsRewrite {
    fun rewrite(change: () -> Unit)
}
