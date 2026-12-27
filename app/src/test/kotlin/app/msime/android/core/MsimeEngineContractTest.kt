package app.msime.android.core

import app.msime.android.engine.EngineScheme
import app.msime.android.testing.assertMatchesGolden
import java.io.File
import java.lang.invoke.MethodType
import java.lang.reflect.Modifier
import org.junit.Assert.assertEquals
import org.junit.Test

class MsimeEngineContractTest {
    @Test
    fun nativeDeclarationsMatchGolden() {
        assertMatchesGolden("jni-methods", nativeMethods(MsimeEngine::class.java))
    }

    @Test
    fun everyOtherNativeClassHasItsOwnGolden() {
        val declaring = File("src/main/java").walk()
            .filter { it.extension == "kt" && it.name != "MsimeEngine.kt" && "external fun" in it.readText() }
            .map { it.relativeTo(File("src/main/java")).invariantSeparatorsPath.removeSuffix(".kt").replace('/', '.') }
            .toSet()
        val listed = File("src/test/resources/golden/jni").listFiles().orEmpty()
            .map { it.name.removeSuffix(".txt") }
            .toSet()
        assertEquals(declaring, listed)
        listed.forEach { name ->
            val type = Class.forName(name, false, javaClass.classLoader)
            assertMatchesGolden("jni/$name", nativeMethods(type))
        }
    }

    private fun nativeMethods(type: Class<*>): String = type.declaredMethods
        .filter { Modifier.isNative(it.modifiers) }
        .map {
            val descriptor = MethodType.methodType(it.returnType, it.parameterTypes).toMethodDescriptorString()
            "${it.name} $descriptor static=${Modifier.isStatic(it.modifiers)}\n"
        }
        .sorted()
        .joinToString("")

    @Test
    fun candidateEntriesFromTheBridgeAreReadBackFieldByField() {
        val entries = checkNotNull(javaClass.classLoader?.getResource("golden/candidate-entry.txt"))
            .readText()
            .replace("\r\n", "\n")
            .trimEnd('\n')
            .split('\n')
        val read = parseCandidates(entries.toTypedArray())
            .map { listOf(it.text, it.annotation, it.source, it.consumed, it.label) }
        assertEquals(
            listOf(
                listOf("你好", "ni'hao", "quanpin", 5, "你好"),
                listOf("\uD842\uDFB7野\uD83D\uDE00", "a\u001fb", "cloud", 0, "\uD842\uDFB7野\uD83D\uDE00*")
            ),
            read
        )
    }

    @Test
    fun stringsCrossTheBridgeAsUtf16SoSupplementaryCharactersSurvive() {
        val bridge = File("src/main/cpp").walk()
            .filter { it.extension == "cpp" || it.extension == "h" }
            .joinToString("") { it.readText() }
        val modifiedUtf8 = listOf("GetStringUTFChars", "GetStringUTFRegion", "NewStringUTF").filter { it in bridge }
        assertEquals(emptyList<String>(), modifiedUtf8)
    }

    @Test
    fun constantsKeepTheirPublishedNumbers() {
        assertEquals(
            (1..17).toList(),
            listOf(
                MsimeEngine.OPT_JIANPIN, MsimeEngine.OPT_SENTENCE, MsimeEngine.OPT_PREFIX_COMPLETION,
                MsimeEngine.OPT_ENGLISH_MIX, MsimeEngine.OPT_MIXED_EMOJI, MsimeEngine.OPT_MIXED_KAOMOJI,
                MsimeEngine.OPT_MIXED_DATE_TIME, MsimeEngine.OPT_MIXED_QUICK_PHRASE, MsimeEngine.OPT_V_MODE,
                MsimeEngine.OPT_LEARNING, MsimeEngine.OPT_CHINESE_PUNCTUATION, MsimeEngine.OPT_FULL_WIDTH,
                MsimeEngine.OPT_TRADITIONAL, MsimeEngine.OPT_PAIRED_PUNCTUATION,
                MsimeEngine.OPT_UPPERCASE_LITERAL, MsimeEngine.OPT_NINE_KEY_ENGLISH, MsimeEngine.OPT_HELPCODE
            )
        )
        assertEquals(
            listOf(0, 1, 2, 3, 4, 0, 1, 2, 0, 1, 2),
            listOf(
                EngineScheme.QUANPIN.id, EngineScheme.SHUANGPIN.id, EngineScheme.NINE_KEY.id,
                EngineScheme.WUBI.id, EngineScheme.ZHUYIN.id, MsimeEngine.MODE_CHINESE,
                MsimeEngine.MODE_ENGLISH, MsimeEngine.MODE_JAPANESE, MsimeEngine.GRID_NINE_KEY,
                MsimeEngine.GRID_FOURTEEN_KEY, MsimeEngine.GRID_EIGHTEEN_KEY
            )
        )
    }
}
