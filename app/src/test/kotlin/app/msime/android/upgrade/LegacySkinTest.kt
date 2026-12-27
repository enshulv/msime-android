package app.msime.android.upgrade

import app.msime.android.settings.SettingKeys
import app.msime.android.skin.KeyShape
import app.msime.android.skin.MAX_SKINS
import app.msime.android.skin.PressAnimation
import app.msime.android.skin.SkinDesign
import app.msime.android.skin.SkinEntry
import app.msime.android.skin.SkinLibrary
import app.msime.android.skin.SkinPhoto
import java.io.File
import java.util.Base64
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

private const val LIBRARY = "CustomSkins/library.json"
private const val BROKEN = "broken_file:CustomSkins/library.json"
private val PHOTO = byteArrayOf(-1, -40, -1, 7)
private val PHOTO_TEXT = Base64.getEncoder().encodeToString(PHOTO)

@RunWith(RobolectricTestRunner::class)
class LegacySkinTest {
    private val old = LegacyFixture()
    private val library = SkinLibrary(File(old.files, "keyboard_skins"))

    @After
    fun tearDown() = old.delete()

    private fun light(): Any? = old.settings.all[SettingKeys.AndroidKeyboardSkinLight.STORAGE]

    private fun dark(): Any? = old.settings.all[SettingKeys.AndroidKeyboardSkinDark.STORAGE]

    private fun slots() = light() to dark()

    private fun names() = library.list().map { it.name }

    private fun library(vararg entries: String) = old.write(LIBRARY, entries.joinToString(",", "[", "]"))

    private fun entry(id: String, name: String, design: String, updatedAt: Long = 7) =
        """{"id":"$id","name":"$name","design":$design,"updated_at":$updatedAt}"""

    private fun again() {
        old.state.edit().clear().commit()
        old.settings.edit().clear().commit()
        File(old.files, "keyboard_skins").deleteRecursively()
    }

    @Test
    fun aDesignAppliedBeforeSlotsExistedIsKeptAndChosenForBothModes() {
        old.preferences(
            """{"global_theme":"custom","custom_theme":{"keyboard":""" +
                """{"accent":5,"keyShape":"pebble","photo":"$PHOTO_TEXT"}}}"""
        )

        val upgrade = old.run()

        val saved = library.list().single()
        assertEquals("旧版当前皮肤", saved.name)
        assertEquals(
            SkinDesign(accent = 5, keyShape = KeyShape.PEBBLE, photo = SkinPhoto(PHOTO)),
            library.design(saved.id)
        )
        assertEquals("design:${saved.id}" to "design:${saved.id}", slots())
        assertEquals(emptySet<String>(), upgrade.unsupported())
    }

    @Test
    fun aFixedThemeIsChosenOnlyForTheModeItWasShownIn() {
        val expected = mapOf(
            "shuishan" to (null to "theme:shuishan"),
            "night" to (null to "theme:night"),
            "ink" to (null to "theme:ink"),
            "light" to ("theme:light" to null),
            "paper" to ("theme:paper" to null),
            "system" to (null to null),
            "native" to (null to null),
            "sakura" to (null to null)
        )
        for ((theme, slots) in expected) {
            again()
            old.preferences("""{"global_theme":"$theme"}""")

            old.run()

            assertEquals(theme, slots, slots())
            assertEquals(theme, emptyList<SkinEntry>(), library.list())
        }
    }

    @Test
    fun theSlotsDecideOverTheOlderChoice() {
        library(entry("s1", "一", """{"accent":1}"""), entry("s2", "二", """{"accent":2}"""))
        old.preferences(
            """{"global_theme":"ink","android_keyboard_skin_light":"theme:paper",""" +
                """"android_keyboard_skin_dark":"design:s2"}"""
        )

        old.run()

        assertEquals("theme:paper" to "design:s2", slots())
        assertEquals(listOf(SkinEntry("s1", "一", 7), SkinEntry("s2", "二", 7)), library.list())
    }

    @Test
    fun aSlotThatNamesNothingFallsBackToTheOlderChoice() {
        library(entry("s1", "一", "{}"))
        for (slot in listOf("design:gone", "theme:native", "theme:nowhere", "s1", "")) {
            again()
            old.preferences(
                """{"global_theme":"ink","android_keyboard_skin_light":"$slot",""" +
                    """"android_keyboard_skin_dark":"$slot"}"""
            )

            old.run()

            assertEquals(slot, null to "theme:ink", slots())
        }
    }

    @Test
    fun aCustomSlotUsesTheCurrentDesign() {
        old.preferences(
            """{"android_keyboard_skin_light":"theme:custom","android_keyboard_skin_dark":"theme:night",""" +
                """"custom_theme":{"keyboard":{"accent":3}}}"""
        )

        old.run()

        val saved = library.list().single()
        assertEquals("design:${saved.id}" to "theme:night", slots())
    }

    @Test
    fun aCustomThemeWithoutADesignShowsItsBase() {
        val expected = mapOf(
            """{"base":"ink"}""" to ("theme:ink" to "theme:ink"),
            """{"base":"paper"}""" to ("theme:paper" to "theme:paper"),
            """{"base":"system"}""" to (null to null),
            """{}""" to (null to null)
        )
        for ((custom, slots) in expected) {
            again()
            old.preferences("""{"global_theme":"custom","custom_theme":$custom}""")

            old.run()

            assertEquals(custom, slots, slots())
        }
    }

    @Test
    fun aCurrentDesignAlreadyInTheLibraryIsNotKeptTwice() {
        library(entry("s1", "一", """{"accent":3,"soundPack":"wood","pressAnimation":"lift"}"""))
        old.preferences("""{"global_theme":"custom","custom_theme":{"keyboard":{"accent":3}}}""")

        old.run()

        assertEquals(listOf("一"), names())
        assertEquals("design:s1" to "design:s1", slots())
        assertEquals(PressAnimation.LIFT, library.design("s1")?.pressAnimation)
    }

    @Test
    fun aCurrentDesignNobodySavedIsKeptEvenWhenNotChosen() {
        library(entry("s1", "一", """{"accent":1}"""))
        old.preferences("""{"global_theme":"system","custom_theme":{"keyboard":{"accent":3}}}""")

        old.run()

        assertEquals(listOf("一", "旧版当前皮肤"), names())
        assertEquals(null to null, slots())
    }

    @Test
    fun aKeyboardForcedToOneModeKeepsThatLookInBoth() {
        old.preferences(
            """{"screen_keyboard_theme":"dark","android_keyboard_skin_light":"theme:paper",""" +
                """"android_keyboard_skin_dark":"theme:night"}"""
        )

        old.run()

        assertEquals("theme:night" to "theme:night", slots())
    }

    @Test
    fun theLibraryKeepsItsPhotosAndUnusableEntriesAreCounted() {
        library(
            entry("s1", "一", """{"photo":"$PHOTO_TEXT"}"""),
            """{"name":"无号","design":{}}""",
            entry("s2", "  ", "{}"),
            entry("s3", "三", "{}")
        )

        val upgrade = old.run()

        assertEquals(listOf("一", "三"), names())
        assertArrayEquals(PHOTO, library.design("s1")?.photo?.bytes)
        assertEquals(setOf("skins_skipped:2"), upgrade.unsupported())
    }

    @Test
    fun anUnreadableLibraryIsReportedLeftAloneAndTheRestStillComes() {
        val oversized = "[" + " ".repeat(9_000_000) + "]"
        for (text in listOf("[{", "{}", oversized)) {
            again()
            old.write(LIBRARY, text)
            old.preferences("""{"global_theme":"custom","custom_theme":{"keyboard":{"accent":3}}}""")

            val upgrade = old.run()

            assertEquals(setOf(BROKEN), upgrade.unsupported())
            assertEquals(listOf("旧版当前皮肤"), names())
            assertEquals(text, File(old.files, "bootstrap/state/$LIBRARY").readText())
            assertTrue(old.state.getBoolean("done_${Category.SKINS.name}", false))
        }
    }

    @Test
    fun aSecondRunDoesNotBringBackWhatWasDeleted() {
        library(entry("s1", "一", "{}"))
        old.preferences("""{"android_keyboard_skin_light":"design:s1"}""")
        old.run()
        library.delete("s1")
        old.settings.edit().remove(SettingKeys.AndroidKeyboardSkinLight.STORAGE).commit()

        old.run(build = 2)

        assertEquals(emptyList<String>(), names())
        assertEquals(null, light())
    }

    @Test
    fun whatTheUserChoseInThisAppIsNotReplaced() {
        old.preferences("""{"global_theme":"ink"}""")
        old.settings.edit().putString(SettingKeys.AndroidKeyboardTheme.STORAGE, "nord_dark").commit()

        old.run()

        assertEquals(null to null, slots())

        again()
        old.preferences(
            """{"android_keyboard_skin_light":"theme:paper","android_keyboard_skin_dark":"theme:ink"}"""
        )
        old.settings.edit().putString(SettingKeys.AndroidKeyboardSkinDark.STORAGE, "theme:auto").commit()

        old.run()

        assertEquals("theme:paper" to "theme:auto", slots())
    }

    @Test
    fun aLibraryThatCouldNotBeWrittenIsTriedAgain() {
        library(entry("s1", "一", "{}"))
        val blocked = File(old.files, "keyboard_skins").apply { writeText("x") }

        val failed = old.run()

        assertTrue(Category.SKINS in failed.failures())

        blocked.delete()
        val done = old.run(build = 2)

        assertFalse(Category.SKINS in done.failures())
        assertEquals(listOf("一"), names())
    }

    @Test
    fun appColoursAndCandidateColoursAreStillListed() {
        for (body in listOf(
            """{"custom_theme":{"candidate_skin":"x"}}""",
            """{"custom_theme":{"candidate_colors":{"text":1}}}"""
        )) {
            again()
            old.preferences(body)

            assertEquals(body, setOf("looks"), old.run().unsupported())
        }
        again()
        old.preferences("{}")
        old.android("""{"general.app_theme":"chunya"}""")

        assertEquals(setOf("looks"), old.run().unsupported())
    }

    @Test
    fun whatAnEarlierBuildListedAsLeftBehindIsTakenOff() {
        library(entry("s1", "一", "{}"))
        old.preferences("""{"global_theme":"ink"}""")
        old.state.edit().putStringSet("unsupported", setOf("theme", "skins:1", "habits:2")).commit()

        assertEquals(setOf("habits:2"), old.run().unsupported())
    }

    @Test
    fun someoneWhoAlreadyClearedTheOldDataIsNotLeftWaitingForSkins() {
        old.preferences("{}")
        old.run()
        old.state.edit().remove("done_${Category.SKINS.name}").commit()
        File(old.files, "bootstrap").deleteRecursively()
        val upgrade = old.upgrade()

        upgrade.importSettings()

        assertTrue(old.state.getBoolean("done_${Category.SKINS.name}", false))
    }

    @Test
    fun theLibraryComesOverWhileTheOldSettingsCannotBeReadAndTheChoiceFollowsLater() {
        library(entry("s1", "一", """{"accent":3}"""))
        old.write("preferences.json", "{")

        val first = old.run()

        assertEquals(listOf("一"), names())
        assertFalse(Category.SKINS in first.failures())
        assertTrue(Category.SKIN_CHOICES in first.failures())
        library.delete("s1")
        library(entry("s2", "二", "{}"))
        old.preferences("""{"global_theme":"ink"}""")

        val later = old.run(build = 2)

        assertEquals(emptyList<String>(), names())
        assertEquals(null to "theme:ink", slots())
        assertFalse(Category.SKIN_CHOICES in later.failures())
    }

    @Test
    fun theCurrentDesignDoesNotReplaceASkinThatHasItsId() {
        library.save("别处的", SkinDesign(accent = 9), "legacy-current")
        old.preferences("""{"global_theme":"custom","custom_theme":{"keyboard":{"accent":3}}}""")

        old.run()

        assertEquals(listOf(9, 3), library.list().map { library.design(it.id)?.accent })
        assertEquals("design:${library.list().last().id}", light())
    }

    @Test
    fun anOldChoiceFollowsItsSkinToTheIdItWasKeptUnder() {
        library.save("别处的", SkinDesign(accent = 9), "s1")
        library(entry("s1", "一", """{"accent":3}"""))
        old.preferences("""{"android_keyboard_skin_light":"design:s1"}""")

        old.run()

        val kept = library.list().single { it.id != "s1" }.id
        assertEquals("design:$kept", light())
    }

    @Test
    fun designsRefusedByTheLibraryAndTheAppliedOneAreCountedTogether() {
        repeat(MAX_SKINS) { library.keep("已有$it", SkinDesign(accent = it + 10), "own$it", "副本") }
        library(entry("s1", "一", "{}"))
        old.preferences("""{"custom_theme":{"keyboard":{"accent":3}}}""")

        val upgrade = old.run()

        assertEquals(setOf("skins_skipped:2"), upgrade.unsupported())
    }
}
