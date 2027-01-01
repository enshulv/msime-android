package app.msime.android.upgrade

import app.msime.android.settings.SettingCatalog
import app.msime.android.settings.SettingKeys
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LegacySettingsTest {
    private val old = LegacyFixture()

    @After
    fun tearDown() = old.delete()

    private fun imported(): Map<String, Any?> {
        old.upgrade().importSettings()
        return old.settings.all
    }

    @Test
    fun aFreshInstallWritesNothingAndRemembersIt() {
        assertEquals(emptyMap<String, Any?>(), imported())

        old.preferences("""{"learning":false}""")

        assertEquals(emptyMap<String, Any?>(), imported())
    }

    private fun keptOff(storage: String) = "kept_off:$storage"

    @Test
    fun commandModeComesOverWhenTheOldAppHadItOn() {
        old.preferences("""{"local_modes":{"command":true}}""")

        assertEquals(true, imported()["utility.command"])
    }

    @Test
    fun commandModeThatWasNeverTurnedOnStaysUnset() {
        old.preferences("""{"local_modes":{"command":false}}""")

        assertEquals(null, imported()["utility.command"])
    }

    @Test
    fun theCandidateBarKeepsSpellingDoublePinyinAsTheOldAppDid() {
        old.preferences("""{"scheme":"shuangpin"}""")

        assertEquals(false, imported()["appearance.candidate_window_preedit_full_pinyin"])
    }

    @Test
    fun theCandidateBarSpellsFullPinyinWhereTheOldAppDid() {
        old.preferences("""{"shuangpin_preedit_uses_raw":false}""")

        assertEquals(true, imported()["appearance.candidate_window_preedit_full_pinyin"])
    }

    @Test
    fun noInlinePreeditStyleComesFromTheOldApp() {
        old.preferences("""{"tsf_preedit_style":"pinyin"}""")

        assertEquals(emptyList<String>(), imported().keys.filter { it.endsWith("preedit_style") })
    }

    @Test
    fun spellingKeptToTheCandidateBarStaysOutOfTheTextField() {
        for (body in listOf(
            """{"touch_spelling_position":"candidate_bar"}""",
            """{"touch_spelling_editor_above_keyboard":true}"""
        )) {
            old.preferences(body)

            val settings = imported()

            assertEquals(body, "empty", settings[SettingKeys.AppearanceTsfPreeditStyle.STORAGE])
            assertEquals(body, "pinyin", settings[SettingKeys.AppearanceCandidateWindowPreeditStyle.STORAGE])
            old.settings.edit().clear().commit()
            old.state.edit().clear().commit()
        }
    }

    @Test
    fun spellingInTheTextFieldLeavesThePreeditStyleToTheApp() {
        old.preferences("""{"touch_spelling_position":"editor","touch_spelling_editor_above_keyboard":false}""")

        assertEquals(emptyList<String>(), imported().keys.filter { it.endsWith("preedit_style") })
    }

    @Test
    fun expandedShuangpinSpellingStaysExpanded() {
        old.preferences("""{"shuangpin_preedit_uses_raw":false}""")

        assertEquals(true, imported()[SettingKeys.AppearanceTsfPreeditShuangpinQuanpin.STORAGE])
    }

    @Test
    fun aDamagedSideFileIsNamedAndTheOtherSettingsStillComeOver() {
        old.preferences("""{"traditional_chinese_output":true}""")
        old.write("android-settings.json", "{")
        old.write("keyboard-feedback.json", "[1]")

        val settings = imported()

        assertEquals(true, settings["opt_traditional"])
        assertTrue(old.state.getBoolean("done_SETTINGS", false))
        assertEquals(
            setOf("broken_file:android-settings.json", "broken_file:keyboard-feedback.json"),
            old.upgrade().unsupported().filterTo(HashSet()) { it.startsWith("broken_file:") }
        )
    }

    @Test
    fun learningAndClipboardStayOffWhenTheOldIncognitoChoiceCannotBeRead() {
        old.preferences("""{"clipboard_history":true,"learning":true}""")
        old.write("android-settings.json", "{")

        val settings = imported()

        assertEquals(false, settings[SettingKeys.UtilityClipboardHistory.STORAGE])
        assertEquals(false, settings["opt_learning"])
    }

    @Test
    fun switchesTheUserTurnedOnHereSurviveAnUnreadableIncognitoChoice() {
        old.settings.edit().putBoolean(
            SettingKeys.UtilityClipboardHistory.STORAGE,
            true
        ).putBoolean("opt_learning", true).commit()
        old.write("android-settings.json", "{")

        val settings = imported()

        assertEquals(true, settings[SettingKeys.UtilityClipboardHistory.STORAGE])
        assertEquals(true, settings["opt_learning"])
    }

    @Test
    fun aFailedImportLeavesTheSwitchesTheUserTurnedOnHere() {
        old.settings.edit().putBoolean(
            SettingKeys.UtilityClipboardHistory.STORAGE,
            true
        ).putBoolean("opt_learning", true).commit()
        old.write("preferences.json", "{")

        val settings = imported()

        assertEquals(true, settings[SettingKeys.UtilityClipboardHistory.STORAGE])
        assertEquals(true, settings["opt_learning"])
    }

    @Test
    fun aStripThatIsOnWithTheSpellingEditorOffChangesNoPreeditStyle() {
        old.preferences("""{"touch_spelling_editor":false,"touch_spelling_editor_above_keyboard":true}""")

        assertEquals(emptyList<String>(), imported().keys.filter { it.endsWith("preedit_style") })
    }

    @Test
    fun aSwitchThatWouldStartSendingIsNotTurnedOnByTheUpgrade() {
        old.preferences("""{"voice_input":{"enabled":true,"polish_enabled":true,"asr_provider":"openai"}}""")
        val settings = imported()

        assertFalse(settings.containsKey(SettingKeys.VoiceInputVoiceInput.STORAGE))
        assertEquals("openai", settings[SettingKeys.VoiceInputAsrProvider.STORAGE])
        assertEquals(true, settings[SettingKeys.VoiceInputPolishText.STORAGE])
        assertEquals(
            setOf(keptOff(SettingKeys.VoiceInputVoiceInput.STORAGE) + "@openai"),
            old.upgrade().unsupported().filterTo(HashSet()) { it.startsWith("kept_off:") }
        )
    }

    @Test
    fun aCloudServiceIsNotPutBehindVoiceInputTheUserAlreadyTurnedOnHere() {
        old.preferences("""{"voice_input":{"enabled":true,"polish_enabled":true,"asr_provider":"openai"}}""")
        old.settings.edit().putBoolean(SettingKeys.VoiceInputVoiceInput.STORAGE, true).commit()

        val settings = imported()

        assertFalse(settings.containsKey(SettingKeys.VoiceInputAsrProvider.STORAGE))
        assertFalse(settings.containsKey(SettingKeys.VoiceInputPolishText.STORAGE))
        assertEquals(
            setOf(
                keptOff(SettingKeys.VoiceInputAsrProvider.STORAGE),
                keptOff(SettingKeys.VoiceInputPolishText.STORAGE)
            ),
            old.upgrade().unsupported().filterTo(HashSet()) { it.startsWith("kept_off:") }
        )
    }

    @Test
    fun aSwitchTheUserAlreadyTurnedOnHereIsNotReportedAsKeptOff() {
        old.preferences("""{"voice_input":{"enabled":true,"asr_provider":"local"}}""")
        old.settings.edit().putBoolean(SettingKeys.VoiceInputVoiceInput.STORAGE, true).commit()

        val settings = imported()

        assertEquals(true, settings[SettingKeys.VoiceInputVoiceInput.STORAGE])
        assertEquals(emptyList<String>(), old.upgrade().unsupported().filter { it.startsWith("kept_off:") })
    }

    private class Row(
        val storage: String,
        val released: Any,
        val other: Any,
        val write: LegacyFixture.(Boolean) -> Unit
    )

    private val rows = listOf(
        Row(SettingKeys.GeneralEmojiMixedInput.STORAGE, false, true) { changed ->
            preferences("""{"mixed_input":{"emoji":$changed}}""")
        },
        Row(SettingKeys.GeneralKaomojiMixedInput.STORAGE, false, true) { changed ->
            preferences("""{"mixed_input":{"kaomoji":$changed}}""")
        },
        Row(SettingKeys.UtilityClipboardHistory.STORAGE, false, true) { changed ->
            preferences("""{"clipboard_history":$changed}""")
        },
        Row(SettingKeys.InputImeModeScope.STORAGE, "app", "global") { changed ->
            preferences("""{"ime_mode_scope":"${if (changed) "global" else "app"}"}""")
        },
        Row(SettingKeys.InputSmartPunctuationSpaceConvert.STORAGE, false, true) { changed ->
            preferences("""{"smart_punctuation_space_convert":$changed}""")
        },
        Row(SettingKeys.AndroidSwipeSymbolDirection.STORAGE, 2, 1) { changed ->
            preferences("{}")
            android("""{"platform.android.swipe_symbols_direction":"${if (changed) "down" else "up"}"}""")
        },
        Row(SettingKeys.AndroidHapticMode.STORAGE, 2, 1) { changed ->
            preferences("{}")
            write("keyboard-feedback.json", """{"hapticsEnabled":$changed}""")
        },
        Row(SettingKeys.AndroidSoundMode.STORAGE, 1, 2) { changed ->
            preferences("{}")
            write("keyboard-feedback.json", """{"soundEnabled":${!changed}}""")
        },
        Row(SettingKeys.HelpcodeQuanpinHelpcode.STORAGE, true, false) { changed ->
            preferences("""{"quanpin_helpcode":{"enabled":${!changed}}}""")
        },
        Row(SettingKeys.HelpcodeQuanpinHelpcodeSchema.STORAGE, "ziranma", "xiaohe") { changed ->
            preferences("""{"quanpin_helpcode":{"schema":"${if (changed) "xiaohe" else "ziranma"}"}}""")
        },
        Row(SettingKeys.HelpcodeShowQpHelpcodeInCandidateWindow.STORAGE, false, true) { changed ->
            preferences("""{"quanpin_helpcode":{"show_in_candidate_window":$changed}}""")
        }
    )

    @Test
    fun aTableNoLongerShippedIsCarriedOverByName() {
        val settings = imported {
            preferences("""{"quanpin_helpcode":{"schema":"jiajia"},"shuangpin_helpcode":{"schema":"shouyouplus"}}""")
        }

        assertEquals("jiajia", settings[SettingKeys.HelpcodeQuanpinHelpcodeSchema.STORAGE])
        assertEquals("shouyouplus", settings[SettingKeys.HelpcodeShuangpinHelpcodeSchema.STORAGE])
    }

    private fun imported(fill: LegacyFixture.() -> Unit): Map<String, Any?> {
        val fixture = LegacyFixture()
        try {
            fixture.fill()
            fixture.upgrade().importSettings()
            return HashMap(fixture.settings.all)
        } finally {
            fixture.delete()
        }
    }

    @Test
    fun aSettingNeverSavedInTheOldAppKeepsItsFactoryValue() {
        for (row in rows) {
            assertEquals(row.storage, row.released, imported { preferences("{}") }[row.storage])
        }
    }

    @Test
    fun aSettingSavedAtTheFactoryValueIsStoredAsSaved() {
        for (row in rows) {
            assertEquals(row.storage, row.released, imported { row.write(this, false) }[row.storage])
        }
    }

    @Test
    fun aSettingSavedAtAnotherValueKeepsTheUsersChoice() {
        for (row in rows) {
            assertEquals(row.storage, row.other, imported { row.write(this, true) }[row.storage])
        }
    }

    @Test
    fun aSwitchTheUserTurnedOnAfterAFailedImportSurvivesTheRetry() {
        val clipboard = SettingKeys.UtilityClipboardHistory.STORAGE
        old.write("preferences.json", "{")
        old.upgrade().importSettings()
        assertEquals(false, old.settings.all[clipboard])
        old.settings.edit().putBoolean(clipboard, true).commit()
        old.preferences("{}")

        old.upgrade().importSettings()

        assertEquals(true, old.settings.all[clipboard])
    }

    @Test
    fun emojiAndKaomojiMixingStayOffWhenTheOldFileDoesNotSayOtherwise() {
        old.preferences("""{"mixed_input":{"english":true}}""")

        val settings = imported()

        assertEquals(false, settings[SettingKeys.GeneralEmojiMixedInput.STORAGE])
        assertEquals(false, settings[SettingKeys.GeneralKaomojiMixedInput.STORAGE])
    }

    @Test
    fun aSwitchSavedAsOnIsStoredEvenWhenItMatchesTheDefaultHere() {
        old.preferences("""{"mixed_input":{"emoji":true,"kaomoji":true}}""")

        val settings = imported()

        assertEquals(true, settings[SettingKeys.GeneralEmojiMixedInput.STORAGE])
        assertEquals(true, settings[SettingKeys.GeneralKaomojiMixedInput.STORAGE])
    }

    @Test
    fun missingKeysAreWrittenWithTheOldDefaults() {
        old.preferences("""{"scheme":"shuangpin","shuangpin_profile":"ziranma"}""")

        val settings = imported()

        assertEquals(1, settings["chinese_scheme"])
        assertEquals(1, settings["shuangpin_scheme"])
        assertEquals(false, settings[SettingKeys.UtilityClipboardHistory.STORAGE])
        assertEquals(true, settings["opt_learning"])
        assertEquals(4, settings["frequency_mode"])
        assertEquals(4, settings["frequency_japanese_mode"])
        assertEquals(2, settings["swipe_symbol_direction"])
        assertEquals(1, settings["sound_mode"])
        assertEquals(2, settings["haptic_mode"])
    }

    @Test
    fun changedValuesAreTranslated() {
        old.preferences(
            """{"scheme":"wubi","wubi_profile":"wubi98","wubi_z_wildcard":true,"touch_keyboard_layout":"nine_key",
            "fuzzy_pinyin":{"enabled":true,"rules":["z-zh","an-ang"]},"character_width":"fullwidth",
            "frequency":{"mode":"pin","trigger_count":99,"linear_step":0},"learning":false,"clipboard_history":true,
            "quanpin_helpcode":{"enabled":false,"schema":"xiaohe"},"mixed_input":{"english":false}}"""
        )
        old.android("""{"platform.android.swipe_down_symbols":false,"platform.android.key_popup":false}""")
        old.write("keyboard-feedback.json", """{"soundEnabled":false,"hapticsEnabled":true}""")

        val settings = imported()

        assertEquals(2, settings["chinese_scheme"])
        assertEquals(1, settings["wubi_version"])
        assertEquals("wildcard", settings["input.wubi_z_mode"])
        assertEquals(1, settings["keyboard_type"])
        assertEquals(65, settings["fuzzy_rules"])
        assertEquals(true, settings["opt_full_width"])
        assertEquals(1, settings["frequency_mode"])
        assertEquals(10, settings["frequency_trigger_count"])
        assertEquals(1, settings["frequency_linear_step"])
        assertEquals(false, settings["opt_learning"])
        assertEquals(true, settings[SettingKeys.UtilityClipboardHistory.STORAGE])
        assertEquals(false, settings["helpcode.quanpin_helpcode"])
        assertEquals("xiaohe", settings["helpcode.quanpin_helpcode_schema"])
        assertEquals(false, settings["opt_english_mix"])
        assertEquals(0, settings["swipe_symbol_direction"])
        assertEquals(false, settings["popup_on_key_press"])
        assertEquals(2, settings["sound_mode"])
        assertEquals(1, settings["haptic_mode"])
    }

    @Test
    fun aMissingClipboardKeyMeansOffAsItDidBefore() {
        old.preferences("""{"learning":true}""")

        assertEquals(false, imported()[SettingKeys.UtilityClipboardHistory.STORAGE])
    }

    @Test
    fun aClipboardHistoryTurnedOffStaysOff() {
        old.preferences("""{"clipboard_history":false}""")

        assertEquals(false, imported()[SettingKeys.UtilityClipboardHistory.STORAGE])
    }

    @Test
    fun aMissingLearningKeyMeansOnAsItDidBefore() {
        old.preferences("""{"clipboard_history":true}""")

        assertEquals(true, imported()["opt_learning"])
    }

    @Test
    fun learningTurnedOffStaysOff() {
        old.preferences("""{"learning":false}""")

        assertEquals(false, imported()["opt_learning"])
    }

    @Test
    fun anUnsetCorrectionFollowsTranspositionOrNeighbor() {
        old.preferences("""{}""")

        val settings = imported()

        assertEquals(true, settings["quanpin.autocorrect_deletion"])
        assertEquals(true, settings["extra_letter_correction"])
    }

    @Test
    fun unsetCorrectionsStayOffWhenBothOthersAreOff() {
        old.preferences("""{"quanpin":{"autocorrect_transposition":false,"autocorrect_neighbor":false}}""")

        val settings = imported()

        assertEquals(false, settings["quanpin.autocorrect_deletion"])
        assertEquals(false, settings["extra_letter_correction"])
    }

    @Test
    fun emojiMixingIsOffOnlyWhenTheWholeMixedSectionIsMissing() {
        old.preferences("""{}""")

        assertEquals(false, imported()[SettingKeys.GeneralEmojiMixedInput.STORAGE])
    }

    @Test
    fun disabledFuzzyRulesStayOff() {
        old.preferences("""{"fuzzy_pinyin":{"enabled":false,"rules":["z-zh"]}}""")

        assertEquals(0, imported()["fuzzy_rules"])
    }

    @Test
    fun incognitoTurnsBothPrivacySwitchesOff() {
        old.preferences("""{"clipboard_history":true,"learning":true}""")
        old.android("""{"platform.android.incognito":true}""")

        val settings = imported()

        assertEquals(false, settings[SettingKeys.UtilityClipboardHistory.STORAGE])
        assertEquals(false, settings["opt_learning"])
    }

    @Test
    fun whatTheUserChangedAfterTheUpgradeIsKeptExceptThatPrivacyMayTighten() {
        old.preferences("""{"scheme":"wubi","clipboard_history":false,"learning":true}""")
        old.settings.edit().putInt("chinese_scheme", 0).putBoolean(SettingKeys.UtilityClipboardHistory.STORAGE, true)
            .putBoolean("opt_learning", false).commit()

        val settings = imported()

        assertEquals(0, settings["chinese_scheme"])
        assertEquals(false, settings[SettingKeys.UtilityClipboardHistory.STORAGE])
        assertEquals(false, settings["opt_learning"])
    }

    @Test
    fun aFinishedImportNeverRunsAgain() {
        old.preferences("""{"clipboard_history":false}""")
        imported()
        old.settings.edit().clear().putBoolean(SettingKeys.UtilityClipboardHistory.STORAGE, true).commit()

        assertEquals(mapOf<String, Any?>(SettingKeys.UtilityClipboardHistory.STORAGE to true), imported())
    }

    @Test
    fun aDamagedFileClosesThePrivacySwitchesOnceAndRecordsTheFailure() {
        old.write("preferences.json", """{"format_version":1,"prefer""")

        val settings = imported()

        assertEquals(
            mapOf<String, Any?>(SettingKeys.UtilityClipboardHistory.STORAGE to false, "opt_learning" to false),
            settings
        )
        assertTrue(old.upgrade().failures().containsKey(Category.SETTINGS))

        old.settings.edit().putBoolean("opt_learning", true).commit()

        assertEquals(true, imported()["opt_learning"])
    }

    @Test
    fun whatCannotBeBroughtOverIsListed() {
        old.preferences(
            """{"scheme":"korean","last_chinese_scheme":"shuangpin","touch_keyboard_layout":"handwriting",
            "fuzzy_pinyin":{"enabled":true,"rules":["un-ong"]},"shuangpin_profile":"custom",
            "quanpin_helpcode":{"schema":"wubi86"}}"""
        )

        val settings = imported()

        assertEquals(1, settings["chinese_scheme"])
        assertFalse(settings.containsKey("shuangpin_scheme"))
        assertFalse(settings.containsKey("helpcode.quanpin_helpcode_schema"))
        assertEquals(
            setOf(
                "scheme:korean",
                "keyboard:handwriting",
                "fuzzy:un-ong",
                "shuangpin:custom",
                "helpcode:wubi86"
            ),
            old.upgrade().unsupported()
        )
    }

    @Test
    fun japaneseBecomesTheJapaneseMode() {
        old.preferences("""{"scheme":"japanese"}""")

        assertEquals(true, imported()["japanese_mode"])
    }

    @Test
    fun everyWrittenKeyIsASettingOfTheSameType() {
        old.preferences("""{}""")

        val written = imported()
        val known = SettingCatalog.entries.associateBy { it.storage }

        assertEquals(emptyList<String>(), written.keys.filter { it !in known })
    }
}
