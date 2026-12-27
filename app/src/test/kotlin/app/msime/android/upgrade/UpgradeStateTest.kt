package app.msime.android.upgrade

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class UpgradeStateTest {
    private val old = LegacyFixture()

    @After
    fun tearDown() = old.delete()

    private fun progress() = old.state.all
        .filterKeys { key -> listOf("done_", "failed_", "fails_", "forsaken_").any(key::startsWith) }

    private fun done(vararg categories: String) = categories.associate { "done_$it" to true }

    private val preparedKinds = arrayOf(
        "SETTINGS",
        "SECRETS",
        "WORDS",
        "PHRASES",
        "COMMON_PHRASES",
        "PENDING",
        "HELPCODES",
        "CLIPBOARD",
        "TRANSLATIONS",
        "SKINS",
        "SKIN_CHOICES",
        "STATISTICS",
        "PACKS",
        "DICTIONARIES"
    )

    @Test
    fun aFinishedUpgradeWritesTheSameKeysAsBefore() {
        old.preferences("{}")

        old.run()

        assertEquals(done(*preparedKinds), progress())
        assertEquals(true, old.state.all["phrase_tables_left_to_packs"])
        assertEquals("{}", old.state.all["renamed_skins"])
        assertEquals(0, old.state.all["skins_refused_by_library"])
        assertEquals(1L, old.state.all["attempts_build"])
        assertEquals(emptySet<String>(), old.state.all["unsupported"])
    }

    @Test
    fun aKindThatFailsIsCountedGivenUpOrRetriedUnderTheSameKeys() {
        old.preferences("{}")
        old.write("user/msime_user.db", "not a database")

        val upgrade = old.run()

        val failed = progress()
        assertEquals(1, failed["fails_WORDS"])
        assertEquals(1, failed["fails_PHRASES"])
        assertFalse("done_WORDS" in failed)
        val reason = failed["failed_WORDS"]

        upgrade.forsake(Category.PHRASES)
        upgrade.retry()

        val retried = progress()
        assertEquals(true, retried["forsaken_PHRASES"])
        assertEquals(reason, retried["failed_PHRASES"])
        assertFalse("failed_WORDS" in retried)
        assertEquals(1, retried["fails_WORDS"])
    }

    @Test
    fun aDeviceHalfWayThroughCarriesOnFromWhatItRecorded() {
        old.preferences("{}")
        old.state.edit()
            .putBoolean("done_SETTINGS", true)
            .putBoolean("done_SECRETS", true)
            .putString("failed_WORDS", "IOException")
            .putInt("fails_WORDS", 2)
            .putString("failed_CLIPBOARD", "IOException")
            .putInt("fails_CLIPBOARD", 4)
            .putBoolean("forsaken_CLIPBOARD", true)
            .commit()

        val upgrade = old.run()

        val kept = mapOf("failed_CLIPBOARD" to "IOException", "fails_CLIPBOARD" to 4, "forsaken_CLIPBOARD" to true)
        assertEquals(done(*preparedKinds.filter { it != "CLIPBOARD" }.toTypedArray()) + kept, progress())
        assertEquals(mapOf(Category.CLIPBOARD to "IOException"), upgrade.failures())
    }

    @Test
    fun keysThatCannotBeStoredPauseAfterThreeStarts() {
        old.preferences("""{"tencent_tmt":{"secret_id":"a"}}""")
        old.failure = IllegalStateException("no key store")

        repeat(3) { old.run() }

        val failed = progress()
        assertEquals("IllegalStateException", failed["failed_SECRETS"])
        assertEquals(3, failed["fails_SECRETS"])

        old.failure = null
        old.run()

        assertEquals("IllegalStateException", progress()["failed_SECRETS"])

        old.run(build = 2)

        assertEquals(true, progress()["done_SECRETS"])
        assertFalse("fails_SECRETS" in progress())
    }
}
