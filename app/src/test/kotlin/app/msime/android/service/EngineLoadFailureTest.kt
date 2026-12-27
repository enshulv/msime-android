/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.inputmethodservice.InputMethodService
import android.os.Looper
import android.text.InputType
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import app.msime.android.R
import app.msime.android.core.AssetInstaller
import app.msime.android.core.MsimeEngine
import app.msime.android.core.MsimeInputService
import app.msime.android.data.BundledDictionaries
import app.msime.android.ime.EngineLoad
import app.msime.android.ime.EngineStartup
import app.msime.android.ime.KeyDispatch
import app.msime.android.ime.LoadProblem
import app.msime.android.keyboard.CandidateView
import app.msime.android.keyboard.KeyAction
import app.msime.android.keyboard.KeyboardLayouts
import app.msime.android.settings.ChineseScheme
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import java.io.File
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-mdpi")
class EngineLoadFailureTest {
    private fun text(id: Int) = application.getString(id)

    private fun member(owner: Any, name: String): Any? =
        owner.javaClass.getDeclaredField(name).also { it.isAccessible = true }.get(owner)

    private fun bar(candidates: CandidateView) = member(candidates, "preedit") as String

    private fun userData(): File = AssetInstaller.userDataDir(application)

    private fun userFiles() = userData().walkTopDown().filter { it.isFile }.associate { it.name to it.readBytes() }

    private fun ServiceHarness.word() {
        type("nihao")
        press(KeyAction.Space)
    }

    private fun blockThePinyinDictionary(): File = block("pinyin")

    private fun block(dictionary: String): File {
        val blocker = File(AssetInstaller.dictDir(application), "$dictionary.msd.tmp")
        File(blocker, "occupied").apply { parentFile!!.mkdirs() }.writeText("x")
        return blocker
    }

    private fun await(condition: () -> Boolean) {
        var waited = 0
        while (!condition()) {
            check(waited++ < 600) { "nothing happened" }
            Thread.sleep(50)
            shadowOf(Looper.getMainLooper()).idle()
        }
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun aDictionaryThatWasSpoiledIsInstalledAgain() {
        AssetInstaller.installIfNeeded(application)
        BundledDictionaries.pinyin(application).writeText("not a dictionary")
        val harness = ServiceHarness()
        harness.word()
        assertEquals("你好", harness.screen)
    }

    @Test
    fun lettersStillTypeAndTheBarSaysWhyWhenTheDictionaryCannotBeInstalled() {
        val blocker = blockThePinyinDictionary()
        val harness = ServiceHarness(loadMayFail = true)
        assertEquals(LoadProblem.DICTIONARY, harness.load.problem)
        assertEquals(text(R.string.load_dictionary_failed), bar(harness.candidateStrip))
        assertTrue(harness.candidateBarShown())
        harness.word()
        assertEquals("nihao ", harness.screen)

        blocker.deleteRecursively()
        harness.service.onStartInputView(EditorInfo().also { it.inputType = InputType.TYPE_CLASS_TEXT }, false)
        await { harness.load.problem == null }
        harness.word()
        assertEquals("nihao 你好", harness.screen)
    }

    @Test
    fun aFullDiskIsNamedAsSuch() {
        blockThePinyinDictionary()
        val harness = ServiceHarness(loadMayFail = true)
        val settings = member(harness.service, "settings") as SettingsStore
        val japanese = member(harness.service, "japanese") as app.msime.android.ime.JapaneseSupport
        val outcome = EngineStartup(application, settings, japanese) { 0 }.load(harness.engine)
        assertEquals(LoadProblem.NO_SPACE, outcome.problem)
    }

    @Test
    fun unreadableUserRecordsAreLeftAsTheyAreAndSaidSo() {
        ServiceHarness().apply {
            word()
            service.onDestroy()
        }
        File(userData(), "journal.prev.tsv").apply { delete() }.mkdirs()
        val before = userFiles()
        assertTrue(before.isNotEmpty())

        val harness = ServiceHarness(loadMayFail = true)
        assertEquals(LoadProblem.USER_DATA, harness.load.problem)
        assertEquals(text(R.string.load_user_data_unreadable), ShadowToast.getTextOfLatestToast())
        repeat(3) { harness.word() }
        harness.service.onFinishInputView(true)
        harness.service.onDestroy()

        assertEquals(before.keys, userFiles().keys)
        before.forEach { (name, bytes) -> assertArrayEquals(name, bytes, userFiles().getValue(name)) }
    }

    private fun field(type: Int, options: Int = 0) = EditorInfo().also {
        it.inputType = type
        it.imeOptions = options
    }

    private fun MsimeInputService.open(info: EditorInfo) {
        InputMethodService::class.java.getDeclaredField("mInputEditorInfo")
            .also { it.isAccessible = true }
            .set(this, info)
        onStartInput(info, false)
        onStartInputView(info, false)
    }

    private fun MsimeInputService.shown(): String = bar(member(member(this, "screen")!!, "candidates") as CandidateView)

    private fun MsimeInputService.tap(vararg actions: KeyAction) {
        val keys = member(this, "keys") as KeyDispatch
        actions.forEach { keys.onKey(KeyboardLayouts.Key("", it), KeyboardLayouts.ACTION_TAP) }
    }

    private fun letters(text: String) = text.map { KeyAction.Letter(it) }.toTypedArray<KeyAction>()

    private fun arrivedAfterPreparing(info: EditorInfo, whilePreparing: MsimeInputService.() -> Unit): String {
        lateinit var service: MsimeInputService
        synchronized(AssetInstaller) {
            service = Robolectric.buildService(MsimeInputService::class.java).create().get()
            service.onCreateInputView()
            service.open(info)
            service.whilePreparing()
        }
        val load = member(service, "load") as EngineLoad
        await { load.ready }
        assertNull(load.problem)
        val raw = (member(service, "engine") as MsimeEngine).raw()
        service.onDestroy()
        return raw
    }

    @Test
    fun lettersTypedWhileThePreparationRunsArriveOnceItIsDone() {
        val raw = arrivedAfterPreparing(field(InputType.TYPE_CLASS_TEXT)) {
            tap(*letters("nix"), KeyAction.Delete)
            assertEquals(text(R.string.dictionary_loading) + "ni", shown())
        }
        assertEquals("ni", raw)
    }

    private fun keypadDuringPreparation(type: Int) {
        val connection = BaseInputConnection(View(application), true)
        val written = { connection.editable.toString() }
        arrivedAfterPreparing(field(type)) {
            InputMethodService::class.java.getDeclaredField("mStartedInputConnection")
                .also { it.isAccessible = true }
                .set(this, connection)
            tap(KeyAction.Direct('1'), KeyAction.Direct('3'))
            assertEquals("13", written())
            tap(KeyAction.Delete, KeyAction.Direct('2'), KeyAction.Space, KeyAction.Direct('5'))
            assertEquals("12 5", written())
            assertEquals(text(R.string.dictionary_loading), shown())
        }
        assertEquals("12 5", written())
    }

    @Test
    fun keypadKeysGoStraightToTheEditorWhileThePreparationRuns() = keypadDuringPreparation(InputType.TYPE_CLASS_NUMBER)

    @Test
    fun aNumberPasswordIsTypedWhileThePreparationRuns() = keypadDuringPreparation(
        InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
    )

    private fun nothingIsHeld(info: EditorInfo) {
        val raw = arrivedAfterPreparing(info) {
            tap(*letters("abc"))
            assertEquals(text(R.string.dictionary_loading), shown())
        }
        assertEquals("", raw)
    }

    @Test
    fun aPasswordFieldHoldsAndShowsNothingWhileThePreparationRuns() =
        nothingIsHeld(field(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD))

    @Test
    fun anIncognitoFieldHoldsAndShowsNothingWhileThePreparationRuns() =
        nothingIsHeld(field(InputType.TYPE_CLASS_TEXT, EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING))

    @Test
    fun lettersHeldForOneFieldDoNotReachTheNext() {
        val raw = arrivedAfterPreparing(field(InputType.TYPE_CLASS_TEXT)) {
            tap(*letters("ni"))
            open(field(InputType.TYPE_CLASS_TEXT))
        }
        assertEquals("", raw)
    }

    private fun recovered(
        dictionary: String = "pinyin",
        prepare: ServiceHarness.() -> Unit = {}
    ): Pair<ServiceHarness, File> {
        if (dictionary != "pinyin") {
            AssetInstaller.installIfNeeded(application)
            assertTrue(File(AssetInstaller.dictDir(application), "$dictionary.msd").delete())
        }
        val blocker = block(dictionary)
        val harness = ServiceHarness(loadMayFail = true)
        assertEquals(LoadProblem.DICTIONARY, harness.load.problem)
        harness.prepare()
        blocker.deleteRecursively()
        return harness to blocker
    }

    private fun ServiceHarness.showAgain() = service.onStartInputView(field(InputType.TYPE_CLASS_TEXT), false)

    private fun aRetryKeepsTheComposition(
        switch: ServiceHarness.() -> Unit = {},
        dictionary: String = "pinyin",
        compose: ServiceHarness.() -> Unit
    ) {
        val (harness, _) = recovered(dictionary, switch)
        lateinit var raw: String
        synchronized(AssetInstaller) {
            harness.showAgain()
            harness.compose()
            raw = harness.engine.raw()
            assertTrue(raw.isNotEmpty())
        }
        await { harness.load.problem == null }
        assertEquals(raw, harness.engine.raw())
    }

    @Test
    fun aRetryThatEndsWhileEnglishIsBeingComposedKeepsIt() =
        aRetryKeepsTheComposition({ press(KeyAction.Language) }) { type("he") }

    @Test
    fun aRetryThatEndsWhileJapaneseIsBeingComposedKeepsIt() = aRetryKeepsTheComposition({
        press(KeyAction.Language, KeyboardLayouts.ACTION_LONG_PRESS)
        choose("日文")
    }) { type("ka") }

    @Test
    fun aRetryThatEndsWhileTheNineKeyPadIsBeingComposedKeepsIt() {
        settingsPreferences().edit().putInt(SettingKeys.AndroidKeyboardType.STORAGE, SettingsStore.KEYBOARD_9).commit()
        aRetryKeepsTheComposition(dictionary = "zhuyin") { press(KeyAction.Digit('2')) }
    }

    private fun eventuallyTypes(harness: ServiceHarness, keys: String, word: String) = await {
        harness.type(keys)
        harness.press(KeyAction.Space)
        shadowOf(Looper.getMainLooper()).idle()
        harness.screen.endsWith(word)
    }

    @Test
    fun wubiWorksAfterARetry() {
        settingsPreferences().edit().putInt(SettingKeys.InputSchema.STORAGE, ChineseScheme.WUBI.stored).commit()
        val (harness, _) = recovered()
        harness.showAgain()
        await { harness.load.problem == null }
        eventuallyTypes(harness, "g", "一")
    }

    @Test
    fun traditionalOutputWorksAfterARetry() {
        settingsPreferences().edit().putBoolean(SettingKeys.InputCharacterSet.STORAGE, true).commit()
        val (harness, _) = recovered()
        harness.showAgain()
        await { harness.load.problem == null }
        eventuallyTypes(harness, "zhongguo", "中國")
    }
}
