package app.msime.android.services.voice.local

import dalvik.system.BaseDexClassLoader

private const val BUNDLED_RUNTIME = "app.msime.android.services.voice.local.SherpaRuntime"
private const val NATIVE_LIBRARY = "sherpa-onnx-jni"

private fun shipsNativeLibrary(): Boolean {
    val loader = AsrRuntime::class.java.classLoader as? BaseDexClassLoader ?: return true
    return loader.findLibrary(NATIVE_LIBRARY) != null
}

fun installedAsrRuntime(
    className: String = BUNDLED_RUNTIME,
    shipped: () -> Boolean = ::shipsNativeLibrary
): AsrRuntime? = if (!shipped()) {
    null
} else {
    runCatching {
        Class.forName(className).getDeclaredConstructor().newInstance() as AsrRuntime
    }.getOrNull()
}
