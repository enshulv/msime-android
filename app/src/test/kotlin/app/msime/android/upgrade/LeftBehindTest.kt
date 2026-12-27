package app.msime.android.upgrade

import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LeftBehindTest {
    private val old = LegacyFixture()

    @After
    fun tearDown() = old.delete()

    @Test
    fun onlyWhatThisDeviceReallyHasIsListed() {
        old.preferences("""{}""")

        assertEquals(emptySet<String>(), old.run().unsupported())
    }

    @Test
    fun whatStaysBehindIsCounted() {
        old.preferences("""{"custom_theme":{"candidate_skin":"x"}}""")
        old.write(
            "CommonPhrases.json",
            """{"phrases":[{"text":"a","note":"n","category":"c"},{"text":"b","note":""}],
            "categories":[{"id":"c"},{"id":"d"}]}"""
        )
        old.write(
            "DictionaryCollections/index.json",
            """{"collections":[{"id":"1","enabled":false},{"id":"2","enabled":true}]}"""
        )
        old.journal {
            operation("cantonese", "nei", "你")
            operation("martian", "a", "啊")
            operation("english", "the", "the")
            operation("english", "msime", "Msime", userInserted = 1)
        }
        File(old.files, "voice-models/m/model.bin").apply { parentFile?.mkdirs() }.writeText("x")

        val listed = old.run().unsupported()

        assertEquals(
            setOf(
                "looks",
                "notes:1",
                "categories:2",
                "collections:1",
                "skipped:1",
                "cantonese:1",
                "english:1",
                "voice_models:1"
            ),
            listed
        )
    }
}
