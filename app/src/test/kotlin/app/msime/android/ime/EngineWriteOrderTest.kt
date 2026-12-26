package app.msime.android.ime

import android.content.Context
import android.text.InputType
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import app.msime.android.core.AssetInstaller
import app.msime.android.core.MsimeEngine
import app.msime.android.core.MsimeInputService
import app.msime.android.engine.EngineWrites
import app.msime.android.keyboard.KeyAction
import app.msime.android.service.ServiceHarness
import app.msime.android.service.settingsPreferences
import app.msime.android.settings.EngineSetting
import app.msime.android.settings.EngineSettings
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import app.msime.android.testing.assertMatchesGolden
import java.io.File
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en-rUS")
class EngineWriteOrderTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val writes = mutableListOf<String>()
    private val report = StringBuilder()

    @After
    fun stopListening() {
        EngineWrites.observer = null
    }

    private fun recorded(action: () -> Unit): List<String> {
        writes.clear()
        EngineWrites.observer = { line -> writes.add(line.replace(context.filesDir.absolutePath, "<files>")) }
        action()
        EngineWrites.observer = null
        return writes.toList()
    }

    private fun section(title: String, lines: List<String>) {
        report.append("## ").append(title).append('\n')
        lines.forEach { report.append(it).append('\n') }
    }

    private fun difference(before: List<String>, after: List<String>): List<String> {
        val length = Array(before.size + 1) { IntArray(after.size + 1) }
        for (i in before.indices.reversed()) {
            for (j in after.indices.reversed()) {
                length[i][j] = if (before[i] == after[j]) {
                    length[i + 1][j + 1] + 1
                } else {
                    maxOf(length[i + 1][j], length[i][j + 1])
                }
            }
        }
        val out = mutableListOf<String>()
        var i = 0
        var j = 0
        while (i < before.size || j < after.size) {
            if (i < before.size && j < after.size && before[i] == after[j]) {
                i++
                j++
            } else if (j == after.size || (i < before.size && length[i + 1][j] >= length[i][j + 1])) {
                out.add("-$i ${before[i++]}")
            } else {
                out.add("+$j ${after[j++]}")
            }
        }
        return out
    }

    private fun variants(setting: EngineSetting): List<Any> {
        val fallback = setting.read(null)
        return when {
            setting.read(true) != setting.read(false) -> listOf(true, false)
            setting.choices.isNotEmpty() -> setting.choices
            fallback is Int -> listOf(0, fallback - 1, fallback + 1).distinct()
            else -> listOf("custom/changed")
        }
    }

    private fun put(key: String, value: Any) {
        val editor = settingsPreferences().edit()
        when (value) {
            is Boolean -> editor.putBoolean(key, value)
            is Int -> editor.putInt(key, value)
            else -> editor.putString(key, value as String)
        }
        editor.commit()
    }

    private fun applied(keyboard: Int, prepare: () -> Unit): List<String> {
        settingsPreferences().edit().clear().commit()
        prepare()
        AssetInstaller.installIfNeeded(context)
        val configurator = EngineConfigurator(context, SettingsStore(context)) {}
        return MsimeEngine().use { engine -> recorded { configurator.apply(engine, keyboard) } }
    }

    private val keyboards = listOf(
        SettingsStore.KEYBOARD_26,
        SettingsStore.KEYBOARD_9,
        SettingsStore.KEYBOARD_14,
        SettingsStore.KEYBOARD_18
    )

    private fun applyingStoredSettings() {
        val baselines = keyboards.associateWith { keyboard -> applied(keyboard) {} }
        baselines.forEach { (keyboard, lines) -> section("apply keyboard=$keyboard", lines) }
        val full = SettingsStore.KEYBOARD_26
        val baseline = baselines.getValue(full)
        for (setting in EngineSettings.all) {
            for (value in variants(setting)) {
                val lines = applied(full) { put(setting.storage, value) }
                section("apply ${setting.storage}=$value", difference(baseline, lines))
            }
        }
        for (keyboard in keyboards) {
            for (scheme in 0..3) {
                val lines = applied(keyboard) { SettingsStore(context).setChineseScheme(scheme) }
                section("apply keyboard=$keyboard scheme=$scheme", difference(baselines.getValue(keyboard), lines))
            }
        }
    }

    private fun applyingSchemeSettings() {
        val full = SettingsStore.KEYBOARD_26
        val baseline = applied(full) {}
        val toggles = listOf(
            SettingKeys.HelpcodeQuanpinHelpcode.STORAGE,
            SettingKeys.HelpcodeShuangpinHelpcode.STORAGE,
            SettingKeys.HelpcodeShuangpinMidSentenceHelpcode.STORAGE,
            SettingKeys.HelpcodeShuangpinDirectHelpcode.STORAGE
        )
        for (key in toggles) {
            for (value in listOf(true, false)) {
                section("tables $key=$value", difference(baseline, applied(full) { put(key, value) }))
            }
        }
        val layout = File(context.filesDir, "shuangpin/custom/mine.toml")
        layout.parentFile!!.mkdirs()
        layout.writeText("not a layout")
        for (id in listOf("custom/mine", "custom/absent", "")) {
            val lines = applied(full) { put(SettingKeys.AndroidShuangpinCustom.STORAGE, id) }
            section("layout $id", difference(baseline, lines))
        }
        settingsPreferences().edit().clear().commit()
        put(SettingKeys.AndroidShuangpinCustom.STORAGE, "custom/mine")
        put(SettingKeys.HelpcodeQuanpinHelpcode.STORAGE, true)
        val configurator = EngineConfigurator(context, SettingsStore(context)) {}
        MsimeEngine().use { engine ->
            val first = recorded { configurator.apply(engine, full) }
            val again = recorded { configurator.apply(engine, full) }
            section("apply twice", difference(first, again))
        }
    }

    private fun MsimeInputService.chrome(): KeyboardChrome {
        val field = MsimeInputService::class.java.getDeclaredField("chrome")
        field.isAccessible = true
        return field.get(this) as KeyboardChrome
    }

    private fun ServiceHarness.hardwareKey(code: Int) {
        service.onKeyDown(code, KeyEvent(KeyEvent.ACTION_DOWN, code))
        service.onKeyUp(code, KeyEvent(KeyEvent.ACTION_UP, code))
    }

    private val editors = listOf(
        "text" to InputType.TYPE_CLASS_TEXT,
        "password" to (InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD),
        "uri" to (InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI),
        "number" to InputType.TYPE_CLASS_NUMBER
    )

    private fun runningKeyboard() {
        for ((name, type) in editors) {
            settingsPreferences().edit().clear().commit()
            var harness: ServiceHarness? = null
            section("start $name", recorded { harness = ServiceHarness(type) })
            val running = harness!!
            for (smart in listOf(true, false)) {
                for (paired in listOf(true, false)) {
                    put(SettingKeys.InputSmartPunctuation.STORAGE, smart)
                    put(SettingKeys.InputPairedPunctuation.STORAGE, paired)
                    section(
                        "punctuation $name smart=$smart paired=$paired",
                        recorded { running.press(KeyAction.Punctuation(',')) }
                    )
                }
            }
            section(
                "composing punctuation $name",
                recorded {
                    running.type("ni")
                    running.press(KeyAction.Punctuation(','))
                }
            )
            val incognito = EditorInfo().also {
                it.inputType = type
                it.imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
            }
            section("incognito $name", recorded { running.service.onStartInput(incognito, false) })
            put(SettingKeys.AndroidLearning.STORAGE, false)
            val plain = EditorInfo().also { it.inputType = type }
            section("learning off $name", recorded { running.service.onStartInput(plain, false) })
            section("view restarted $name", recorded { running.service.onStartInputView(plain, false) })
        }
    }

    private fun toolbarAndKeys() {
        settingsPreferences().edit().clear().commit()
        val harness = ServiceHarness()
        for (lock in SettingKeys.InputPunctuationLock.VALUES) {
            put(SettingKeys.InputPunctuationLock.STORAGE, lock)
            for (tool in listOf("trad", "width", "punct")) {
                repeat(2) {
                    section("toolbar $tool lock=$lock", recorded { harness.service.chrome().tools.shortcut(tool) })
                }
            }
        }
        repeat(4) { section("language key", recorded { harness.press(KeyAction.Language) }) }
        val plain = EditorInfo().also { it.inputType = InputType.TYPE_CLASS_TEXT }
        for (scheme in 0..3) {
            settingsPreferences().edit().clear().commit()
            put(SettingKeys.AndroidKeyboardType.STORAGE, SettingsStore.KEYBOARD_9)
            SettingsStore(context).setChineseScheme(scheme)
            section("nine-key restart scheme=$scheme", recorded { harness.service.onStartInputView(plain, false) })
            section("hardware letter scheme=$scheme", recorded { harness.hardwareKey(KeyEvent.KEYCODE_N) })
            section("soft key after hardware scheme=$scheme", recorded { harness.press(KeyAction.Delete) })
        }
    }

    @Test
    fun theEngineReceivesTheSameWritesInTheSameOrder() {
        applyingStoredSettings()
        applyingSchemeSettings()
        runningKeyboard()
        toolbarAndKeys()
        assertMatchesGolden("engine-writes", report.toString())
    }
}
