package app.msime.android.core

import java.io.File
import java.lang.reflect.Modifier
import org.junit.Assert.assertEquals
import org.junit.Test

class MsimeEngineContractTest {
    @Test
    fun everyNativeMethodHasABridgeFunction() {
        val bridge = File("src/main/cpp/jni_bridge.cpp").readText()
        val missing = MsimeEngine::class.java.declaredMethods
            .filter { Modifier.isNative(it.modifiers) }
            .map { "Java_app_msime_android_core_MsimeEngine_${it.name}(" }
            .filterNot { bridge.contains(it) }
        assertEquals(emptyList<String>(), missing)
    }

    @Test
    fun stringsCrossTheBridgeAsUtf16SoSupplementaryCharactersSurvive() {
        val bridge = File("src/main/cpp/jni_bridge.cpp").readText()
        val modifiedUtf8 = listOf("GetStringUTFChars", "GetStringUTFRegion", "NewStringUTF").filter { it in bridge }
        assertEquals(emptyList<String>(), modifiedUtf8)
    }
}
