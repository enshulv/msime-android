package app.msime.android.upgrade

import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

private const val DEEPSEEK = "https://api.deepseek.com/chat/completions"
private const val DEEPSEEK_ORIGIN = "https://api.deepseek.com:443"
private const val TOKEN = "sk-示例-ai"
private const val SWITCH = "ai_assistant.enabled"

@RunWith(RobolectricTestRunner::class)
class LegacyAiTest {
    private val old = LegacyFixture()

    private fun upgraded(assistant: String): LegacyUpgrade {
        old.preferences("""{"ai_assistant":$assistant}""")
        return old.run()
    }

    private fun aiSettings() = old.settings.all.filterKeys { it.startsWith("ai_assistant.") }

    private fun aiSecrets() = old.saved.filter { it.first.startsWith("ai_assistant.") }.toSet()

    @Test
    fun theKeyIsCarriedAndTheSwitchStaysOff() {
        val upgrade = upgraded(
            """{"enabled":true,"provider":"deepseek","endpoint":"$DEEPSEEK",""" +
                """"tokens":{"$DEEPSEEK_ORIGIN":"$TOKEN"}}"""
        )

        assertEquals(setOf(Triple("ai_assistant.token_deepseek", DEEPSEEK, TOKEN)), aiSecrets())
        assertFalse(old.settings.contains(SWITCH))
        assertTrue("kept_off:$SWITCH" in upgrade.unsupported())
        assertTrue("ai_key_carried" in upgrade.notices())
        assertFalse("feature:ai" in upgrade.unsupported())
        assertFalse(upgrade.unsupported().any { it.startsWith("service_key:") })
        assertFalse((upgrade.unsupported() + upgrade.notices()).any { TOKEN in it })
    }

    @Test
    fun theSingleKeyOfEarlierReleasesBelongsToDeepSeek() {
        upgraded("""{"token":"$TOKEN","endpoint":"$DEEPSEEK"}""")

        assertEquals(setOf(Triple("ai_assistant.token_deepseek", DEEPSEEK, TOKEN)), aiSecrets())
    }

    @Test
    fun aRenamedProviderKeepsItsAddressModelAndPrompts() {
        val address = "https://proxy.example/v1/chat/completions"

        upgraded(
            """{"provider":"qwen","endpoint":"$address","model":"示例模型","thinking":"high",""" +
                """"candidate_limit":5,"prompt_id":"custom_2","prompt_custom_2":"示例提示",""" +
                """"tokens":{"https://proxy.example:443":"$TOKEN"}}"""
        )

        assertEquals(
            mapOf(
                "ai_assistant.provider" to "dashscope",
                "ai_assistant.generate_provider" to "dashscope",
                "ai_assistant.endpoint_dashscope" to address,
                "ai_assistant.model_dashscope" to "示例模型",
                "ai_assistant.thinking" to "high",
                "ai_assistant.candidate_limit" to 5,
                "ai_assistant.prompt_id" to "custom_2",
                "ai_assistant.prompt_custom_2" to "示例提示"
            ),
            aiSettings()
        )
        assertEquals(setOf(Triple("ai_assistant.token_dashscope", address, TOKEN)), aiSecrets())
    }

    @Test
    fun keysAndValuesOfTheOtherProvidersComeToo() {
        upgraded(
            """{"tokens":{"$DEEPSEEK_ORIGIN":"$TOKEN","https://api.moonshot.cn:443":"sk-示例-kimi"},""" +
                """"models":{"kimi":"示例模型"}}"""
        )

        assertEquals(
            setOf(
                Triple("ai_assistant.token_deepseek", DEEPSEEK, TOKEN),
                Triple("ai_assistant.token_moonshot", "https://api.moonshot.cn/v1/chat/completions", "sk-示例-kimi")
            ),
            aiSecrets()
        )
        assertEquals(mapOf("ai_assistant.model_moonshot" to "示例模型"), aiSettings())
    }

    @Test
    fun aProviderThisAppLacksStaysInTheOldFileAndIsListed() {
        val upgrade = upgraded(
            """{"enabled":true,"provider":"everyapi","endpoint":"https://api.everyapi.ai/v1/chat/completions",""" +
                """"model":"示例模型","tokens":{"https://api.everyapi.ai:443":"$TOKEN"}}"""
        )

        assertEquals(emptyMap<String, Any>(), aiSettings())
        assertEquals(emptySet<Any>(), aiSecrets())
        assertTrue("feature:ai" in upgrade.unsupported())
        assertTrue(upgrade.unsupported().any { it.startsWith("service_key:") })
        assertFalse("ai_key_carried" in upgrade.notices())
    }

    @Test
    fun aClearedKeyIsNotBroughtBack() {
        upgraded("""{"token":"$TOKEN","tokens":{"$DEEPSEEK_ORIGIN":"","deepseek":"$TOKEN"}}""")

        assertEquals(emptySet<Any>(), aiSecrets())
    }

    @Test
    fun theUntouchedSectionWritesAndSaysNothing() {
        val upgrade = upgraded(
            """{"enabled":false,"provider":"deepseek","model":"","endpoint":"","token":"","tokens":{},""" +
                """"candidate_limit":3,"prompt_id":"custom_1","thinking":"disabled"}"""
        )

        assertEquals(emptyMap<String, Any>(), aiSettings())
        assertFalse(upgrade.unsupported().any { "ai" == it.substringAfter(':') || it.endsWith(SWITCH) })
        assertFalse("ai_key_carried" in upgrade.notices())
    }

    @Test
    fun anImportedBackupCannotTurnTheAssistantOn() {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            listOf(
                "manifest.json" to """{"format":"msime-android-backup","version":1,"app_version":"0.11.0"}""",
                "preferences.json" to
                    """{"format":"p","version":1,"preferences":{"ai_assistant":{"enabled":true}}}"""
            ).forEach { (name, content) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray())
                zip.closeEntry()
            }
        }

        val upgrade = old.upgrade()
        assertEquals(ImportResult.IMPORTED, upgrade.importExport(output.toByteArray(), RecordingTarget()))

        assertFalse(old.settings.contains(SWITCH))
        assertTrue("kept_off:$SWITCH" in upgrade.unsupported())
    }

    @Test
    fun translatingCandidatesWithTheAssistantIsListedOnlyForThoseWhoUsedIt() {
        old.preferences("""{"translation_ai":true}""")

        val upgrade = old.run()

        assertTrue("translation_ai" in upgrade.unsupported())
        assertFalse(old.settings.contains("translation.provider"))
    }

    @Test
    fun theUnusedAssistantTranslationIsNotMentioned() {
        old.preferences("""{"translation_ai":false}""")

        assertFalse("translation_ai" in old.run().unsupported())
    }

    @Test
    fun theSingleOldKeyIsNeverBoundToARelayAddress() {
        val upgrade = upgraded("""{"token":"$TOKEN","endpoint":"https://proxy.example/v1/chat/completions"}""")

        assertEquals(emptySet<Any>(), aiSecrets())
        assertTrue("ai_key_unplaced" in upgrade.unsupported())
        assertFalse(upgrade.unsupported().any { it.startsWith("service_key:") })
        assertFalse("ai_key_carried" in upgrade.notices())
    }

    @Test
    fun aKeyStoredByNameIsNotMovedToARelayAddress() {
        val upgrade = upgraded(
            """{"provider":"openai","endpoint":"https://proxy.example/v1/chat/completions",""" +
                """"tokens":{"openai":"$TOKEN"}}"""
        )

        assertEquals(emptySet<Any>(), aiSecrets())
        assertTrue(upgrade.unsupported().any { it.startsWith("service_key:") })
    }

    @Test
    fun thePromptsAreCarriedEvenWhenTheProviderIsNot() {
        upgraded("""{"provider":"everyapi","model":"示例模型","prompt_id":"custom_3","prompt_custom_3":"示例提示"}""")

        assertEquals(
            mapOf<String, Any>(
                "ai_assistant.prompt_id" to "custom_3",
                "ai_assistant.prompt_custom_3" to "示例提示"
            ),
            aiSettings()
        )
    }
}
