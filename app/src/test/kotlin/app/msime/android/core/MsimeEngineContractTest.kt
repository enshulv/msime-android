package app.msime.android.core

import app.msime.android.testing.assertMatchesGolden
import java.io.File
import java.lang.invoke.MethodType
import java.lang.reflect.Modifier
import org.junit.Assert.assertEquals
import org.junit.Test

class MsimeEngineContractTest {
    @Test
    fun nativeDeclarationsMatchGolden() {
        val dump = MsimeEngine::class.java.declaredMethods
            .filter { Modifier.isNative(it.modifiers) }
            .map {
                val descriptor = MethodType.methodType(it.returnType, it.parameterTypes).toMethodDescriptorString()
                "${it.name} $descriptor static=${Modifier.isStatic(it.modifiers)}\n"
            }
            .sorted()
            .joinToString("")
        assertMatchesGolden("jni-methods", dump)
    }

    @Test
    fun candidateEntriesFromTheBridgeAreReadBackFieldByField() {
        val entries = checkNotNull(javaClass.classLoader?.getResource("golden/candidate-entry.txt"))
            .readText()
            .replace("\r\n", "\n")
            .trimEnd('\n')
            .split('\n')
        val read = parseCandidates(entries.toTypedArray())
            .map { listOf(it.text, it.annotation, it.source, it.consumed) }
        assertEquals(
            listOf(
                listOf("你好", "ni'hao", "quanpin", 5),
                listOf("\uD842\uDFB7野\uD83D\uDE00", "a\u001fb", "cloud", 0)
            ),
            read
        )
    }

    @Test
    fun stringsCrossTheBridgeAsUtf16SoSupplementaryCharactersSurvive() {
        val bridge = File("src/main/cpp/jni_bridge.cpp").readText()
        val modifiedUtf8 = listOf("GetStringUTFChars", "GetStringUTFRegion", "NewStringUTF").filter { it in bridge }
        assertEquals(emptyList<String>(), modifiedUtf8)
    }
}
