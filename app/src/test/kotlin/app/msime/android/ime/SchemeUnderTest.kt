package app.msime.android.ime

import android.view.KeyEvent
import app.msime.android.engine.EngineScheme
import app.msime.android.engine.JapaneseForm
import app.msime.android.engine.PagingGroup
import app.msime.android.engine.ZhuyinKeyKind
import app.msime.android.engine.ZhuyinOutcome
import app.msime.android.engine.fullPinyin
import app.msime.android.engine.shuangpinCodes
import app.msime.android.service.ServiceHarness
import app.msime.android.service.chrome
import app.msime.android.service.hardwareInput
import app.msime.android.settings.ChineseScheme
import app.msime.android.settings.SettingsStore

internal fun numbersUnderTest(): Map<String, List<String>> = mapOf(
    "ZhuyinKeyKind" to ZhuyinKeyKind.entries.map { "${it.name}=${it.code}" },
    "ZhuyinOutcome" to ZhuyinOutcome.entries.map { "${it.name}=${it.code}" },
    "JapaneseForm" to JapaneseForm.entries.map { "${it.name}=${it.code}" },
    "PagingGroup" to PagingGroup.entries.map { "${it.name}=${it.code}" }
)

internal fun engineSchemeNumbers(): List<Int> = EngineScheme.entries.map { it.id }

internal fun chosenSchemeNumbers(): List<Int> = ChineseScheme.entries.map { it.stored }

internal fun schemeNumbered(number: Int) = EngineScheme.entries.first { it.id == number }

internal fun ServiceHarness.useEngineScheme(number: Int) = engine.setScheme(schemeNumbered(number))

internal fun engineSchemeFor(settings: SettingsStore): Int = EngineConfigurator.fullKeyboardScheme(settings).id

private fun press(number: Int, stroke: Stroke, settings: SettingsStore): HardwareAction {
    val screen = HardwareScreen(
        shuangpinCodes = schemeNumbered(number).shuangpinCodes,
        fullPinyin = schemeNumbered(number).fullPinyin,
        composing = true,
        raw = "nihao",
        candidates = List(12) { "你好" },
        pageSize = 5
    )
    val bindings = HardwareBindings.read(settings).copy(semicolonQuoteSelect = true)
    return HardwareDecision.press(stroke, HardwareContext(screen, 0, null, false), bindings)
}

internal fun shiftEnter(number: Int, settings: SettingsStore): HardwareAction =
    press(number, Stroke(KeyEvent.KEYCODE_ENTER, shift = true), settings)

internal fun apostrophe(number: Int, settings: SettingsStore): HardwareAction =
    press(number, Stroke(KeyEvent.KEYCODE_APOSTROPHE, '\''), settings)

private fun Any.member(name: String): Any {
    val field = javaClass.getDeclaredField(name)
    field.isAccessible = true
    return field.get(this)!!
}

internal fun ServiceHarness.hardwareScheme(): Int = service.hardwareInput.scheme.id

internal fun ServiceHarness.swipesPinyinSymbols(): Boolean {
    val chrome = service.chrome
    chrome.swipe.applyFor(SettingsStore.KEYBOARD_26, app.msime.android.core.MsimeEngine.MODE_CHINESE)
    return chrome.swipe.member("swipeApplies") as Boolean
}
