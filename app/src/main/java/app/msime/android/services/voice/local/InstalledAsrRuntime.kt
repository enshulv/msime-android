package app.msime.android.services.voice.local

private const val BUNDLED_RUNTIME = "app.msime.android.services.voice.local.SherpaRuntime"

fun installedAsrRuntime(className: String = BUNDLED_RUNTIME): AsrRuntime? = runCatching {
    Class.forName(className).getDeclaredConstructor().newInstance() as AsrRuntime
}.getOrNull()
