package app.msime.android.service

import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.TextView
import app.msime.android.core.MenuPanel
import app.msime.android.core.MsimeInputService
import app.msime.android.engine.enterMode
import app.msime.android.ime.QuickModes
import app.msime.android.keyboard.KeyAction
import app.msime.android.keyboard.KeyboardLayouts
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LeavingContrastTest {
    private fun ServiceHarness.key(code: Int, meta: Int = 0) {
        service.onKeyDown(code, KeyEvent(0, 0, KeyEvent.ACTION_DOWN, code, 0, meta))
        service.onKeyUp(code, KeyEvent(0, 0, KeyEvent.ACTION_UP, code, 0, meta))
    }

    private fun ServiceHarness.toJapanese() = key(KeyEvent.KEYCODE_R, KeyEvent.META_CTRL_ON or KeyEvent.META_SHIFT_ON)

    private fun ServiceHarness.restart() {
        val info = EditorInfo().also { it.inputType = InputType.TYPE_CLASS_TEXT }
        service.onStartInput(info, false)
        service.onStartInputView(info, false)
    }

    private fun ServiceHarness.cursorElsewhere() =
        service.onUpdateSelection(screen.length, screen.length, 0, 0, 0, screen.length)

    private fun otherScheme() = if (settingsPreferences().getInt("chinese_scheme", SettingsStore.SCHEME_QUANPIN) ==
        SettingsStore.SCHEME_QUANPIN
    ) {
        SettingsStore.SCHEME_SHUANGPIN
    } else {
        SettingsStore.SCHEME_QUANPIN
    }

    private fun View.card(title: String): View? {
        if (this !is ViewGroup) return null
        val children = (0 until childCount).map { getChildAt(it) }
        if (isClickable && children.any { it is TextView && it.text.toString() == title }) return this
        return children.firstNotNullOfOrNull { it.card(title) }
    }

    private fun ServiceHarness.openNumberMode() {
        val field = MsimeInputService::class.java.getDeclaredField("quickModes").apply { isAccessible = true }
        val menu = MenuPanel(application)
        (field.get(service) as QuickModes).menuItem(menu)?.action?.invoke()
        menu.card("数字与算式 V")?.performClick()
    }

    private val departures: List<Pair<String, ServiceHarness.() -> Unit>> = listOf(
        "mark" to { press(KeyAction.Punctuation(',')) },
        "hardware mark" to { key(KeyEvent.KEYCODE_COMMA) },
        "enter" to { press(KeyAction.Enter) },
        "hardware enter" to { key(KeyEvent.KEYCODE_ENTER) },
        "hardware shift enter" to { key(KeyEvent.KEYCODE_ENTER, KeyEvent.META_SHIFT_ON) },
        "space" to { press(KeyAction.Space) },
        "hardware space" to { key(KeyEvent.KEYCODE_SPACE) },
        "symbol" to { input.commit("★") },
        "paste" to { input.paste("P") },
        "language key" to { press(KeyAction.Language) },
        "japanese shortcut" to { toJapanese() },
        "shift tap" to { key(KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.META_SHIFT_ON) },
        "keyboard hidden" to { service.onFinishInputView(false) },
        "cursor moved" to { cursorElsewhere() },
        "preedit gone" to {
            editorLetsGoOfComposing()
            service.onUpdateSelection(screen.length, screen.length, screen.length, screen.length, -1, -1)
        },
        "new input" to { restart() },
        "back key" to { key(KeyEvent.KEYCODE_BACK) },
        "escape" to { key(KeyEvent.KEYCODE_ESCAPE) },
        "swipe delete" to { press(KeyAction.Delete, KeyboardLayouts.ACTION_SWIPE_LEFT) },
        "scheme switch" to {
            settingsPreferences().edit().putInt("chinese_scheme", otherScheme()).commit()
            restart()
        },
        "quick mode menu" to { openNumberMode() }
    )

    private fun prepare(numbers: Map<String, Int>) {
        settingsPreferences().edit().clear()
            .putBoolean("keybindings.toggle_japanese_ctrl_shift_r", true)
            .putBoolean("utility.r_mode", true)
            .apply { numbers.forEach { (key, value) -> putInt(key, value) } }
            .commit()
    }

    private fun left(
        state: String,
        numbers: Map<String, Int> = emptyMap(),
        compose: ServiceHarness.() -> Unit
    ): List<String> = departures.map { (name, depart) ->
        prepare(numbers)
        val harness = ServiceHarness()
        harness.compose()
        val before = harness.screen
        check(harness.engine.composing()) { "nothing composed before $name" }
        harness.depart()
        val after = harness.screen.replace("\n", "\\n")
        val composing = if (harness.engine.composing()) " +" + harness.engine.raw() else ""
        val line = "$name: $before -> $after$composing"
        println("LEFT $state | $line")
        harness.service.onDestroy()
        line
    }

    private fun ServiceHarness.zhuyin(keys: String) = keys.forEach { press(KeyAction.Zhuyin(it)) }

    private fun ServiceHarness.quick(mode: Char, text: String) {
        check(engine.enterMode(mode)) { "mode $mode refused" }
        text.forEach { if (it.isDigit()) press(KeyAction.Digit(it)) else press(KeyAction.Letter(it)) }
    }

    @Test
    fun fullPinyin() = assertEquals(
        FULL_PINYIN,
        left("FULL_PINYIN") {
            type("nihao")
        }
    )

    @Test
    fun fullPinyinAfterChoosingTheFirstWord() = assertEquals(
        CHOSEN_PREFIX,
        left("CHOSEN_PREFIX") {
            type("nihao")
            input.select(engine.candidates().indexOfFirst { it.text == "你" })
        }
    )

    @Test
    fun mixedCaseLetters() = assertEquals(
        MIXED_CASE,
        left("MIXED_CASE") {
            type("iPhone")
        }
    )

    @Test
    fun pinyinWithATrailingCapital() = assertEquals(
        TRAILING_CAPITAL,
        left("TRAILING_CAPITAL") {
            type("nihaoV")
        }
    )

    @Test
    fun wordOpenedByACapital() = assertEquals(
        LEADING_CAPITAL,
        left("LEADING_CAPITAL") {
            type("Yes")
        }
    )

    @Test
    fun shuangpin() = assertEquals(
        SHUANGPIN,
        left("SHUANGPIN", mapOf("chinese_scheme" to SettingsStore.SCHEME_SHUANGPIN)) {
            type("nihc")
        }
    )

    @Test
    fun shuangpinMixedCaseLetters() = assertEquals(
        SHUANGPIN_MIXED_CASE,
        left("SHUANGPIN_MIXED_CASE", mapOf("chinese_scheme" to SettingsStore.SCHEME_SHUANGPIN)) {
            type("iPhone")
        }
    )

    @Test
    fun wubi() = assertEquals(
        WUBI,
        left("WUBI", mapOf("chinese_scheme" to SettingsStore.SCHEME_WUBI)) {
            type("gg")
        }
    )

    @Test
    fun wubiMixedCaseLetters() = assertEquals(
        WUBI_MIXED_CASE,
        left("WUBI_MIXED_CASE", mapOf("chinese_scheme" to SettingsStore.SCHEME_WUBI)) {
            type("iPhone")
        }
    )

    @Test
    fun nineKeys() = assertEquals(
        NINE_KEYS,
        left("NINE_KEYS", mapOf("keyboard_type" to SettingsStore.KEYBOARD_9)) {
            press(KeyAction.Digit('6'))
            press(KeyAction.Digit('4'))
        }
    )

    @Test
    fun zhuyinConverted() = assertEquals(
        ZHUYIN_CONVERTED,
        left("ZHUYIN_CONVERTED", mapOf("chinese_scheme" to SettingsStore.SCHEME_ZHUYIN)) {
            zhuyin("su3cl3")
        }
    )

    @Test
    fun zhuyinUnfinished() = assertEquals(
        ZHUYIN_UNFINISHED,
        left("ZHUYIN_UNFINISHED", mapOf("chinese_scheme" to SettingsStore.SCHEME_ZHUYIN)) {
            zhuyin("su3c")
        }
    )

    @Test
    fun zhuyinInitialOnly() = assertEquals(
        ZHUYIN_INITIAL_ONLY,
        left("ZHUYIN_INITIAL_ONLY", mapOf("chinese_scheme" to SettingsStore.SCHEME_ZHUYIN)) {
            zhuyin("s")
        }
    )

    @Test
    fun japanese() = assertEquals(
        JAPANESE,
        left("JAPANESE") {
            toJapanese()
            type("kanak")
        }
    )

    @Test
    fun japaneseWithTheCaretInTheMiddle() = assertEquals(
        JAPANESE_CARET,
        left("JAPANESE_CARET") {
            toJapanese()
            type("kana")
            input.swipeSpace(false)
        }
    )

    @Test
    fun english() = assertEquals(
        ENGLISH,
        left("ENGLISH") {
            press(KeyAction.Language)
            type("ok")
        }
    )

    @Test
    fun englishMixedCaseLetters() = assertEquals(
        ENGLISH_MIXED_CASE,
        left("ENGLISH_MIXED_CASE") {
            press(KeyAction.Language)
            type("iPhone")
        }
    )

    @Test
    fun temporaryEnglishMode() = assertEquals(
        TEMPORARY_ENGLISH,
        left("TEMPORARY_ENGLISH") {
            quick('Y', "ok")
        }
    )

    @Test
    fun temporaryJapaneseMode() = assertEquals(
        TEMPORARY_JAPANESE,
        left("TEMPORARY_JAPANESE") {
            quick('R', "ka")
        }
    )

    private companion object {
        val FULL_PINYIN = listOf(
            "mark: ni hao -> 你好，",
            "hardware mark: ni hao -> ni hao +nihao",
            "enter: ni hao -> 你好",
            "hardware enter: ni hao -> nihao",
            "hardware shift enter: ni hao -> nihao",
            "space: ni hao -> 你好",
            "hardware space: ni hao -> 你好",
            "symbol: ni hao -> 你好★",
            "paste: ni hao -> 你好P",
            "language key: ni hao -> nihao",
            "japanese shortcut: ni hao -> nihao",
            "shift tap: ni hao -> nihao",
            "keyboard hidden: ni hao -> ni hao +nihao",
            "cursor moved: ni hao -> ni hao +nihao",
            "preedit gone: ni hao -> ni hao +nihao",
            "new input: ni hao -> ni hao",
            "back key: ni hao -> ni hao",
            "escape: ni hao -> ",
            "swipe delete: ni hao -> ",
            "scheme switch: ni hao -> ni hao",
            "quick mode menu: ni hao -> ni hao +nihao"
        )
        val CHOSEN_PREFIX = listOf(
            "mark: 你hao -> 你好，",
            "hardware mark: 你hao -> 你hao +hao",
            "enter: 你hao -> 你好",
            "hardware enter: 你hao -> 你hao",
            "hardware shift enter: 你hao -> 你hao",
            "space: 你hao -> 你好",
            "hardware space: 你hao -> 你好",
            "symbol: 你hao -> 你好★",
            "paste: 你hao -> 你好P",
            "language key: 你hao -> 你hao",
            "japanese shortcut: 你hao -> 你hao",
            "shift tap: 你hao -> 你hao",
            "keyboard hidden: 你hao -> 你hao +hao",
            "cursor moved: 你hao -> 你hao +hao",
            "preedit gone: 你hao -> 你hao +hao",
            "new input: 你hao -> 你hao",
            "back key: 你hao -> 你hao",
            "escape: 你hao -> 你",
            "swipe delete: 你hao -> 你",
            "scheme switch: 你hao -> 你hao",
            "quick mode menu: 你hao -> 你hao +hao"
        )
        val MIXED_CASE = listOf(
            "mark: iphone -> iPhone，",
            "hardware mark: iphone -> iphone +iphone",
            "enter: iphone -> iPhone",
            "hardware enter: iphone -> iPhone",
            "hardware shift enter: iphone -> iPhone",
            "space: iphone -> iPhone",
            "hardware space: iphone -> iPhone",
            "symbol: iphone -> iPhone★",
            "paste: iphone -> iPhoneP",
            "language key: iphone -> iPhone",
            "japanese shortcut: iphone -> iPhone",
            "shift tap: iphone -> iPhone",
            "keyboard hidden: iphone -> iphone +iphone",
            "cursor moved: iphone -> iphone +iphone",
            "preedit gone: iphone -> iphone +iphone",
            "new input: iphone -> iphone",
            "back key: iphone -> iphone",
            "escape: iphone -> ",
            "swipe delete: iphone -> ",
            "scheme switch: iphone -> iphone",
            "quick mode menu: iphone -> iphone +iphone"
        )
        val TRAILING_CAPITAL = listOf(
            "mark: nihaov -> nihaoV，",
            "hardware mark: nihaov -> nihaov +nihaov",
            "enter: nihaov -> nihaoV",
            "hardware enter: nihaov -> nihaoV",
            "hardware shift enter: nihaov -> nihaoV",
            "space: nihaov -> nihaoV",
            "hardware space: nihaov -> nihaoV",
            "symbol: nihaov -> nihaoV★",
            "paste: nihaov -> nihaoVP",
            "language key: nihaov -> nihaoV",
            "japanese shortcut: nihaov -> nihaoV",
            "shift tap: nihaov -> nihaoV",
            "keyboard hidden: nihaov -> nihaov +nihaov",
            "cursor moved: nihaov -> nihaov +nihaov",
            "preedit gone: nihaov -> nihaov +nihaov",
            "new input: nihaov -> nihaov",
            "back key: nihaov -> nihaov",
            "escape: nihaov -> ",
            "swipe delete: nihaov -> ",
            "scheme switch: nihaov -> nihaov",
            "quick mode menu: nihaov -> nihaov +nihaov"
        )
        val LEADING_CAPITAL = listOf(
            "mark: yes -> Yes，",
            "hardware mark: yes -> yes +yes",
            "enter: yes -> Yes",
            "hardware enter: yes -> Yes",
            "hardware shift enter: yes -> Yes",
            "space: yes -> Yes",
            "hardware space: yes -> Yes",
            "symbol: yes -> Yes★",
            "paste: yes -> YesP",
            "language key: yes -> Yes",
            "japanese shortcut: yes -> Yes",
            "shift tap: yes -> Yes",
            "keyboard hidden: yes -> yes +yes",
            "cursor moved: yes -> yes +yes",
            "preedit gone: yes -> yes +yes",
            "new input: yes -> yes",
            "back key: yes -> yes",
            "escape: yes -> ",
            "swipe delete: yes -> ",
            "scheme switch: yes -> yes",
            "quick mode menu: yes -> yes +yes"
        )
        val SHUANGPIN = listOf(
            "mark: nihc -> 你好，",
            "hardware mark: nihc -> nihc +nihc",
            "enter: nihc -> 你好",
            "hardware enter: nihc -> nihc",
            "hardware shift enter: nihc -> nihao",
            "space: nihc -> 你好",
            "hardware space: nihc -> 你好",
            "symbol: nihc -> 你好★",
            "paste: nihc -> 你好P",
            "language key: nihc -> nihc",
            "japanese shortcut: nihc -> nihc",
            "shift tap: nihc -> nihc",
            "keyboard hidden: nihc -> nihc +nihc",
            "cursor moved: nihc -> nihc +nihc",
            "preedit gone: nihc -> nihc +nihc",
            "new input: nihc -> nihc",
            "back key: nihc -> nihc",
            "escape: nihc -> ",
            "swipe delete: nihc -> ",
            "scheme switch: nihc -> nihc",
            "quick mode menu: nihc -> nihc +nihc"
        )
        val SHUANGPIN_MIXED_CASE = listOf(
            "mark: iphone -> iPhone，",
            "hardware mark: iphone -> iphone +iphone",
            "enter: iphone -> iPhone",
            "hardware enter: iphone -> iPhone",
            "hardware shift enter: iphone -> iPhone",
            "space: iphone -> iPhone",
            "hardware space: iphone -> iPhone",
            "symbol: iphone -> iPhone★",
            "paste: iphone -> iPhoneP",
            "language key: iphone -> iPhone",
            "japanese shortcut: iphone -> iPhone",
            "shift tap: iphone -> iPhone",
            "keyboard hidden: iphone -> iphone +iphone",
            "cursor moved: iphone -> iphone +iphone",
            "preedit gone: iphone -> iphone +iphone",
            "new input: iphone -> iphone",
            "back key: iphone -> iphone",
            "escape: iphone -> ",
            "swipe delete: iphone -> ",
            "scheme switch: iphone -> iphone",
            "quick mode menu: iphone -> iphone +iphone"
        )
        val WUBI = listOf(
            "mark: gg -> 五，",
            "hardware mark: gg -> gg +gg",
            "enter: gg -> 五",
            "hardware enter: gg -> gg",
            "hardware shift enter: gg -> gg",
            "space: gg -> 五",
            "hardware space: gg -> 五",
            "symbol: gg -> 五★",
            "paste: gg -> 五P",
            "language key: gg -> gg",
            "japanese shortcut: gg -> gg",
            "shift tap: gg -> gg",
            "keyboard hidden: gg -> gg +gg",
            "cursor moved: gg -> gg +gg",
            "preedit gone: gg -> gg +gg",
            "new input: gg -> gg",
            "back key: gg -> gg",
            "escape: gg -> ",
            "swipe delete: gg -> ",
            "scheme switch: gg -> gg",
            "quick mode menu: gg -> gg +gg"
        )
        val WUBI_MIXED_CASE = listOf(
            "mark: iPhonene -> iPhone懚，",
            "hardware mark: iPhonene -> iPhonene +ne",
            "enter: iPhonene -> iPhone懚",
            "hardware enter: iPhonene -> iPhonene",
            "hardware shift enter: iPhonene -> iPhonene",
            "space: iPhonene -> iPhone懚",
            "hardware space: iPhonene -> iPhone懚",
            "symbol: iPhonene -> iPhone懚★",
            "paste: iPhonene -> iPhone懚P",
            "language key: iPhonene -> iPhonene",
            "japanese shortcut: iPhonene -> iPhonene",
            "shift tap: iPhonene -> iPhonene",
            "keyboard hidden: iPhonene -> iPhonene +ne",
            "cursor moved: iPhonene -> iPhonene +ne",
            "preedit gone: iPhonene -> iPhonene +ne",
            "new input: iPhonene -> iPhonene",
            "back key: iPhonene -> iPhonene",
            "escape: iPhonene -> iPhone",
            "swipe delete: iPhonene -> iPhone",
            "scheme switch: iPhonene -> iPhonene",
            "quick mode menu: iPhonene -> iPhonene +ne"
        )
        val NINE_KEYS = listOf(
            "mark: 64 -> 你，",
            "hardware mark: 64 -> 64 +64",
            "enter: 64 -> 你",
            "hardware enter: 64 -> 64",
            "hardware shift enter: 64 -> 64",
            "space: 64 -> 你",
            "hardware space: 64 -> 你",
            "symbol: 64 -> 你★",
            "paste: 64 -> 你P",
            "language key: 64 -> 64",
            "japanese shortcut: 64 -> 64",
            "shift tap: 64 -> 64",
            "keyboard hidden: 64 -> 64 +64",
            "cursor moved: 64 -> 64 +64",
            "preedit gone: 64 -> 64 +64",
            "new input: 64 -> 64",
            "back key: 64 -> 64",
            "escape: 64 -> ",
            "swipe delete: 64 -> ",
            "scheme switch: 64 -> 64",
            "quick mode menu: 64 -> 64 +64"
        )
        val ZHUYIN_CONVERTED = listOf(
            "mark: 你好 -> 你好，",
            "hardware mark: 你好 -> 你好ㄝ +su3cl3,",
            "enter: 你好 -> 你好",
            "hardware enter: 你好 -> 你好",
            "hardware shift enter: 你好 -> 你好",
            "space: 你好 -> 你好",
            "hardware space: 你好 -> 你好 +su3cl3",
            "symbol: 你好 -> 你好★",
            "paste: 你好 -> 你好P",
            "language key: 你好 -> 你好",
            "japanese shortcut: 你好 -> 你好",
            "shift tap: 你好 -> 你好",
            "keyboard hidden: 你好 -> 你好 +su3cl3",
            "cursor moved: 你好 -> 你好 +su3cl3",
            "preedit gone: 你好 -> 你好 +su3cl3",
            "new input: 你好 -> 你好",
            "back key: 你好 -> 你好",
            "escape: 你好 -> ",
            "swipe delete: 你好 -> ",
            "scheme switch: 你好 -> 你好",
            "quick mode menu: 你好 -> 你好 +su3cl3"
        )
        val ZHUYIN_UNFINISHED = listOf(
            "mark: 你ㄏ -> 你，",
            "hardware mark: 你ㄏ -> 你ㄏㄝ +su3c,",
            "enter: 你ㄏ -> 你",
            "hardware enter: 你ㄏ -> 你",
            "hardware shift enter: 你ㄏ -> 你",
            "space: 你ㄏ -> 你ㄏ +su3c",
            "hardware space: 你ㄏ -> 你ㄏ +su3c",
            "symbol: 你ㄏ -> 你★",
            "paste: 你ㄏ -> 你P",
            "language key: 你ㄏ -> 你ㄏ",
            "japanese shortcut: 你ㄏ -> 你ㄏ",
            "shift tap: 你ㄏ -> 你ㄏ",
            "keyboard hidden: 你ㄏ -> 你ㄏ +su3c",
            "cursor moved: 你ㄏ -> 你ㄏ +su3c",
            "preedit gone: 你ㄏ -> 你ㄏ +su3c",
            "new input: 你ㄏ -> 你ㄏ",
            "back key: 你ㄏ -> 你ㄏ",
            "escape: 你ㄏ -> ",
            "swipe delete: 你ㄏ -> ",
            "scheme switch: 你ㄏ -> 你ㄏ",
            "quick mode menu: 你ㄏ -> 你ㄏ +su3c"
        )
        val ZHUYIN_INITIAL_ONLY = listOf(
            "mark: ㄋ -> ，",
            "hardware mark: ㄋ -> ㄋㄝ +s,",
            "enter: ㄋ -> ",
            "hardware enter: ㄋ -> ",
            "hardware shift enter: ㄋ -> ",
            "space: ㄋ -> ㄋ +s",
            "hardware space: ㄋ -> ㄋ +s",
            "symbol: ㄋ -> ★",
            "paste: ㄋ -> P",
            "language key: ㄋ -> ㄋ",
            "japanese shortcut: ㄋ -> ㄋ",
            "shift tap: ㄋ -> ㄋ",
            "keyboard hidden: ㄋ -> ㄋ +s",
            "cursor moved: ㄋ -> ㄋ +s",
            "preedit gone: ㄋ -> ㄋ +s",
            "new input: ㄋ -> ㄋ",
            "back key: ㄋ -> ㄋ",
            "escape: ㄋ -> ",
            "swipe delete: ㄋ -> ",
            "scheme switch: ㄋ -> ㄋ",
            "quick mode menu: ㄋ -> ㄋ +s"
        )
        val JAPANESE = listOf(
            "mark: かなk -> かなk，",
            "hardware mark: かなk -> かなk，",
            "enter: かなk -> kanak",
            "hardware enter: かなk -> kanak",
            "hardware shift enter: かなk -> kanak",
            "space: かなk -> かなk +k",
            "hardware space: かなk -> かなk +k",
            "symbol: かなk -> かなk★",
            "paste: かなk -> かなkP",
            "language key: かなk -> かなk",
            "japanese shortcut: かなk -> かなk",
            "shift tap: かなk -> かなk",
            "keyboard hidden: かなk -> かなk +kanak",
            "cursor moved: かなk -> かなk +kanak",
            "preedit gone: かなk -> かなk +kanak",
            "new input: かなk -> かなk",
            "back key: かなk -> かなk",
            "escape: かなk -> ",
            "swipe delete: かなk -> ",
            "scheme switch: かなk -> かなk",
            "quick mode menu: かなk -> かなk +kanak"
        )
        val JAPANESE_CARET = listOf(
            "mark: かな -> かな，",
            "hardware mark: かな -> かな，",
            "enter: かな -> kana",
            "hardware enter: かな -> kana",
            "hardware shift enter: かな -> kana",
            "space: かな -> かな",
            "hardware space: かな -> かな",
            "symbol: かな -> かな★",
            "paste: かな -> かなP",
            "language key: かな -> かな",
            "japanese shortcut: かな -> かな",
            "shift tap: かな -> かな",
            "keyboard hidden: かな -> かな +kana",
            "cursor moved: かな -> かな +kana",
            "preedit gone: かな -> かな +kana",
            "new input: かな -> かな",
            "back key: かな -> かな",
            "escape: かな -> ",
            "swipe delete: かな -> ",
            "scheme switch: かな -> かな",
            "quick mode menu: かな -> かな +kana"
        )
        val ENGLISH = listOf(
            "mark: ok -> ok，",
            "hardware mark: ok -> ok +ok",
            "enter: ok -> ok",
            "hardware enter: ok -> ok",
            "hardware shift enter: ok -> ok",
            "space: ok -> ok ",
            "hardware space: ok -> ok ",
            "symbol: ok -> ok★",
            "paste: ok -> okP",
            "language key: ok -> ok",
            "japanese shortcut: ok -> ok",
            "shift tap: ok -> ok",
            "keyboard hidden: ok -> ok +ok",
            "cursor moved: ok -> ok +ok",
            "preedit gone: ok -> ok +ok",
            "new input: ok -> ok",
            "back key: ok -> ok",
            "escape: ok -> ",
            "swipe delete: ok -> ",
            "scheme switch: ok -> ok",
            "quick mode menu: ok -> ok +ok"
        )
        val ENGLISH_MIXED_CASE = listOf(
            "mark: iPhone -> iPhone，",
            "hardware mark: iPhone -> iPhone +iphone",
            "enter: iPhone -> iPhone",
            "hardware enter: iPhone -> iPhone",
            "hardware shift enter: iPhone -> iPhone",
            "space: iPhone -> iPhone ",
            "hardware space: iPhone -> iPhone ",
            "symbol: iPhone -> iPhone★",
            "paste: iPhone -> iPhoneP",
            "language key: iPhone -> iPhone",
            "japanese shortcut: iPhone -> iPhone",
            "shift tap: iPhone -> iPhone",
            "keyboard hidden: iPhone -> iPhone +iphone",
            "cursor moved: iPhone -> iPhone +iphone",
            "preedit gone: iPhone -> iPhone +iphone",
            "new input: iPhone -> iPhone",
            "back key: iPhone -> iPhone",
            "escape: iPhone -> ",
            "swipe delete: iPhone -> ",
            "scheme switch: iPhone -> iPhone",
            "quick mode menu: iPhone -> iPhone +iphone"
        )
        val TEMPORARY_ENGLISH = listOf(
            "mark: Yok -> ok，",
            "hardware mark: Yok -> Yok +yok",
            "enter: Yok -> Yok",
            "hardware enter: Yok -> Yok",
            "hardware shift enter: Yok -> Yok",
            "space: Yok -> ok",
            "hardware space: Yok -> ok",
            "symbol: Yok -> ok★",
            "paste: Yok -> okP",
            "language key: Yok -> Yok",
            "japanese shortcut: Yok -> Yok",
            "shift tap: Yok -> Yok",
            "keyboard hidden: Yok -> Yok +yok",
            "cursor moved: Yok -> Yok +yok",
            "preedit gone: Yok -> Yok +yok",
            "new input: Yok -> Yok",
            "back key: Yok -> Yok",
            "escape: Yok -> ",
            "swipe delete: Yok -> ",
            "scheme switch: Yok -> Yok",
            "quick mode menu: Yok -> Yok +yok"
        )
        val TEMPORARY_JAPANESE = listOf(
            "mark: R'か -> か，",
            "hardware mark: R'か -> R'か +rka",
            "enter: R'か -> Rka",
            "hardware enter: R'か -> Rka",
            "hardware shift enter: R'か -> Rka",
            "space: R'か -> か",
            "hardware space: R'か -> か",
            "symbol: R'か -> か★",
            "paste: R'か -> かP",
            "language key: R'か -> R'か",
            "japanese shortcut: R'か -> R'か",
            "shift tap: R'か -> R'か",
            "keyboard hidden: R'か -> R'か +rka",
            "cursor moved: R'か -> R'か +rka",
            "preedit gone: R'か -> R'か +rka",
            "new input: R'か -> R'か",
            "back key: R'か -> R'か",
            "escape: R'か -> ",
            "swipe delete: R'か -> ",
            "scheme switch: R'か -> R'か",
            "quick mode menu: R'か -> R'か +rka"
        )
    }
}
