/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.os.Looper
import android.text.InputType
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.TextView
import app.msime.android.R
import app.msime.android.core.AssetInstaller
import app.msime.android.engine.Departure
import app.msime.android.engine.leave
import app.msime.android.ime.ShippedGlosses
import app.msime.android.keyboard.KeyAction
import app.msime.android.panels.PopupLayer
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

private const val CHINESE = "general.candidate_translations"
private const val CHINESE_SINGLE = "general.candidate_translation_single_sense"
private const val CHINESE_POS = "general.candidate_translation_show_pos"
private const val CHINESE_SOUND = "general.candidate_translation_phonetics"
private const val ENGLISH = "general.english_candidate_translations"
private const val ENGLISH_SINGLE = "general.english_candidate_translation_single_sense"
private const val ENGLISH_POS = "general.english_candidate_translation_show_pos"
private const val ENGLISH_SOUND = "general.english_candidate_phonetics"

internal fun idle() {
    Thread.sleep(20)
    shadowOf(Looper.getMainLooper()).idle()
}

internal fun <T> settling(expected: T, actual: () -> T): T {
    var found = actual()
    var waited = 0
    while (found != expected && waited++ < 150) {
        idle()
        found = actual()
    }
    return found
}

internal fun ServiceHarness.noteOf(text: String): String? =
    candidateStrip.visibleCandidates().firstOrNull { it.text == text }?.let(candidateStrip.comment)

private fun ServiceHarness.lastingNoteOf(text: String): String? {
    noteOf(text)
    repeat(10) { idle() }
    return noteOf(text)
}

private fun ServiceHarness.indexOf(text: String): Int =
    candidateStrip.visibleCandidates().indexOfFirst { it.text == text }

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BuiltinGlossServiceTest {
    private fun switches(vararg values: Pair<String, Boolean>) {
        val editor = settingsPreferences().edit()
        values.forEach { editor.putBoolean(it.first, it.second) }
        editor.commit()
    }

    private fun chinese() = ServiceHarness().also { it.type("shujia") }

    private fun english(word: String = "applauds") = ServiceHarness().also {
        it.press(KeyAction.Language)
        it.type(word)
    }

    private fun ServiceHarness.settled(text: String, expected: String) =
        assertEquals(expected, settling(expected) { noteOf(text) })

    @Test
    fun theChineseSwitchShowsTheShippedEnglishGloss() {
        switches(CHINESE to true)
        chinese().settled("书架", "shujia bookshelf; bookcase")
    }

    @Test
    fun nothingIsAddedWhileEverySwitchIsOff() {
        assertEquals("shujia", chinese().lastingNoteOf("书架"))
        assertEquals("", english().lastingNoteOf("applauds"))
    }

    @Test
    fun chineseSingleSenseKeepsTheFirstSense() {
        switches(CHINESE to true, CHINESE_SINGLE to true)
        chinese().settled("书架", "shujia bookshelf")
    }

    @Test
    fun chinesePhoneticsBelongToTheShownTranslation() {
        switches(CHINESE_SOUND to true)
        assertEquals("shujia", chinese().lastingNoteOf("书架"))
        switches(CHINESE to true)
        chinese().settled("书架", "shujia bookshelf; bookcase /ˈbʊkˌʃɛlf/")
    }

    @Test
    fun chinesePartOfSpeechIsShownWhileItsSwitchIsOn() {
        File(application.filesDir, "custom_translations.txt").writeText("书架\tn. shelf\n")
        switches(CHINESE to true)
        chinese().settled("书架", "shujia n. shelf")
    }

    @Test
    fun chinesePartOfSpeechIsDroppedWhileItsSwitchIsOff() {
        File(application.filesDir, "custom_translations.txt").writeText("书架\tn. shelf\n")
        switches(CHINESE to true, CHINESE_POS to false)
        chinese().settled("书架", "shujia shelf")
    }

    @Test
    fun theEnglishSwitchShowsTheShippedChineseGloss() {
        switches(ENGLISH to true)
        english().settled("applauds", "鼓掌；称赞")
    }

    @Test
    fun englishSingleSenseKeepsTheFirstSense() {
        switches(ENGLISH to true, ENGLISH_SINGLE to true)
        english().settled("applauds", "鼓掌")
    }

    @Test
    fun englishPhoneticsNeedNoTranslationSwitch() {
        switches(ENGLISH_SOUND to true)
        english().settled("applauds", "/əˈplɔdz/")
    }

    @Test
    fun soundComesBeforeTheGloss() {
        switches(ENGLISH to true, ENGLISH_SOUND to true)
        english().settled("applauds", "/əˈplɔdz/ 鼓掌；称赞")
    }

    @Test
    fun englishCandidatesMixedIntoChineseInputAreAnnotatedToo() {
        switches(ENGLISH to true)
        ServiceHarness().also { it.type("applauds") }.settled("applauds", "鼓掌；称赞")
    }

    @Test
    fun englishPartOfSpeechIsShownWhileItsSwitchIsOn() {
        File(application.filesDir, "custom_translations.txt").writeText("applauds\tv. 喝彩\n")
        switches(ENGLISH to true)
        english().settled("applauds", "v. 喝彩")
    }

    @Test
    fun englishPartOfSpeechIsDroppedWhileItsSwitchIsOff() {
        File(application.filesDir, "custom_translations.txt").writeText("applauds\tv. 喝彩\n")
        switches(ENGLISH to true, ENGLISH_POS to false)
        english().settled("applauds", "喝彩")
    }

    @Test
    fun lookingAWordUpNeedsNoSwitch() {
        val harness = chinese()
        val menu = harness.longPress
        val label = application.getString(R.string.candidate_look_up)
        assertTrue(settling(true) { menu.items(harness.indexOf("书架"), "书架").any { it.label == label } })
    }

    private fun part(owner: Any, name: String): Any =
        owner.javaClass.getDeclaredField(name).also { it.isAccessible = true }.get(owner)!!

    private fun ServiceHarness.glosses(): ShippedGlosses =
        part(part(longPress, "translation"), "glosses") as ShippedGlosses

    private fun ServiceHarness.openedTables(): List<String> =
        (part(glosses(), "opened") as Map<*, *>).keys.map { File(it as String).name }.sorted()

    private fun ServiceHarness.rememberedChineseWords(): Int = (part(glosses().chinese, "known") as Map<*, *>).size

    private fun ServiceHarness.settleAll() = repeat(10) { idle() }

    private fun ServiceHarness.shownMenu(): List<String> {
        val popup = keyPopup
        val overlay = part(popup, "overlay") as ViewGroup
        fun labels(view: View): List<String> = when (view) {
            is TextView -> listOf(view.text.toString())
            is ViewGroup -> (0 until view.childCount).flatMap { labels(view.getChildAt(it)) }
            else -> emptyList()
        }
        return if (overlay is PopupLayer && overlay.isMenuOpen) labels(overlay) else emptyList()
    }

    @Test
    fun noTableIsReadWhileEverySwitchIsOff() {
        val harness = chinese()
        harness.settleAll()
        harness.engine.leave(Departure.CANCELLED)
        harness.press(KeyAction.Language)
        harness.type("appl")
        harness.settleAll()
        assertEquals(emptyList<String>(), harness.openedTables())
    }

    @Test
    fun theLongPressMenuOpensAtOnceAndGainsTheLookUpWhenItIsFound() {
        val harness = chinese()
        harness.settleAll()
        val lookUp = application.getString(R.string.candidate_look_up)
        val copy = application.getString(R.string.candidate_copy)
        harness.longPress.show(harness.indexOf("书架"), "书架", harness.candidateStrip, 0, 0)
        assertTrue(copy in harness.shownMenu())
        assertFalse(lookUp in harness.shownMenu())
        assertTrue(settling(true) { lookUp in harness.shownMenu() })
    }

    @Test
    fun answersStillOnTheWayAreDroppedOnceTheServiceIsGone() {
        switches(CHINESE to true)
        settingsPreferences().edit().putBoolean("opt_traditional", true).commit()
        val harness = chinese()
        Thread.sleep(500)
        harness.service.onFinishInputView(true)
        harness.service.onFinishInput()
        harness.service.onDestroy()
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun leavingAFieldForgetsTheWordsLookedUpInIt() {
        switches(CHINESE to true)
        val harness = ServiceHarness()
        harness.enterField(InputType.TYPE_CLASS_TEXT, EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)
        harness.type("shujia")
        harness.settleAll()
        assertTrue(harness.rememberedChineseWords() > 0)
        harness.engine.leave(Departure.CANCELLED)
        harness.service.onFinishInputView(true)
        harness.service.onFinishInput()
        harness.enterField(InputType.TYPE_CLASS_TEXT)
        harness.settleAll()
        assertEquals(0, harness.rememberedChineseWords())
    }

    @Test
    fun theReaderThreadExistsWhileInUseAndStopsWithTheService() {
        switches(CHINESE to true)
        fun readers() = Thread.getAllStackTraces().keys.filter { it.name == "msime-gloss" }.toSet()
        val before = readers()
        val harness = chinese()
        harness.settled("书架", "shujia bookshelf; bookcase")
        val mine = readers() - before
        assertEquals(1, mine.size)
        harness.service.onDestroy()
        mine.single().join(5_000)
        assertFalse(mine.single().isAlive)
    }

    @Test
    fun aMissingTableLeavesTheCandidatesBare() {
        switches(CHINESE to true, CHINESE_SOUND to true, ENGLISH to true, ENGLISH_SOUND to true)
        val harness = ServiceHarness()
        listOf("chinese_gloss.msd", "english_gloss.msd", "english_phonetics.msd")
            .forEach { File(AssetInstaller.dictDir(application), it).delete() }
        harness.type("shujia")
        assertEquals("shujia", harness.lastingNoteOf("书架"))
    }

    @Test
    fun theOtherTablesStillWorkWhenOneIsMissing() {
        switches(ENGLISH to true, ENGLISH_SOUND to true)
        val harness = ServiceHarness()
        File(AssetInstaller.dictDir(application), "english_phonetics.msd").delete()
        harness.press(KeyAction.Language)
        harness.type("applauds")
        harness.settled("applauds", "鼓掌；称赞")
    }
}
