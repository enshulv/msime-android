/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 * Shell interaction model (popup menus, expanded candidates, picker,
 * clipboard window, key feedbacks) adapted from fcitx5-android; see NOTICE.md.
 */
package app.msime.android.core

import android.content.res.Configuration
import android.inputmethodservice.InputMethodService
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import app.msime.android.data.AppModeRepository
import app.msime.android.data.ClipboardCapture
import app.msime.android.engine.zhuyinActive
import app.msime.android.ime.CandidateLongPress
import app.msime.android.ime.ConsentHint
import app.msime.android.ime.EditorGateway
import app.msime.android.ime.EngineConfigurator
import app.msime.android.ime.EngineLoad
import app.msime.android.ime.EngineStartup
import app.msime.android.ime.HardwareInput
import app.msime.android.ime.InputController
import app.msime.android.ime.InputPanelActions
import app.msime.android.ime.JapaneseSupport
import app.msime.android.ime.KeyDispatch
import app.msime.android.ime.KeyboardChrome
import app.msime.android.ime.KeyboardFeatures
import app.msime.android.ime.KeyboardScreen
import app.msime.android.ime.LanguageState
import app.msime.android.ime.OnlineSuggestions
import app.msime.android.ime.PanelHost
import app.msime.android.ime.QuickModes
import app.msime.android.ime.ServiceHardwareSurface
import app.msime.android.ime.ServiceRecords
import app.msime.android.ime.SettingsApplication
import app.msime.android.ime.StateDump
import app.msime.android.ime.TranslationFeature
import app.msime.android.ime.UnifiedPanelController
import app.msime.android.ime.VoiceHost
import app.msime.android.ime.WindowInsetsRules
import app.msime.android.ime.clipboardHistory
import app.msime.android.ime.copyToClipboard
import app.msime.android.ime.handwritingFeature
import app.msime.android.ime.install
import app.msime.android.ime.rememberRecent
import app.msime.android.ime.toast
import app.msime.android.ime.unifiedPanel
import app.msime.android.input.InputFeedbacks
import app.msime.android.privacy.PrivacyGate
import app.msime.android.privacy.isPasswordField
import app.msime.android.settings.SettingsStore

open class MsimeInputService : app.msime.android.ime.FullScreenInputService() {

    private var engine: MsimeEngine? = null
    private val liveEngine: MsimeEngine
        get() = engine!!

    private lateinit var load: EngineLoad

    private lateinit var settings: SettingsStore
    private lateinit var configurator: EngineConfigurator
    private lateinit var languages: LanguageState
    private lateinit var records: ServiceRecords
    private lateinit var input: InputController
    private lateinit var hardware: HardwareInput
    private lateinit var chrome: KeyboardChrome
    private lateinit var japanese: JapaneseSupport
    private lateinit var capture: ClipboardCapture
    private lateinit var unified: UnifiedPanelController
    private lateinit var screen: KeyboardScreen
    private lateinit var preferences: SettingsApplication
    private lateinit var keys: KeyDispatch

    private val privacy = PrivacyGate()
    private val editor = EditorGateway({ currentInputConnection }, { currentInputEditorInfo }) { features.wrote(it) }
    private val panels = PanelHost(InputPanelActions({ input }, { screen.update() }, { screen.hidePanel() }))
    private val features = KeyboardFeatures()
    private val quickModes =
        QuickModes(
            { engine },
            { languages.mode },
            { screen.applyKeyboardLayout() },
            { hardware },
            { screen.close() },
            { screen.expand() },
            { rememberRecent(this, privacy, it) },
            ::getString
        )
    private val handler = Handler(Looper.getMainLooper())

    override fun onCreate() {
        super.onCreate()
        settings = SettingsStore(this)
        panels.register(handwritingFeature(this, editor, settings) { liveEngine })
        configurator = EngineConfigurator(this, settings, { input.leaveForSwitch() }) { screen.update() }
        languages = LanguageState(settings, AppModeRepository.of(this)).apply { adoptLegacyChoice() }
        records = ServiceRecords(this, settings, privacy).also { it.started() }
        features.add(records, ConsentHint(this))
        screen = KeyboardScreen(
            this,
            settings,
            { engine },
            { load },
            languages,
            editor,
            panels,
            features,
            quickModes,
            { input },
            { chrome },
            { japanese },
            { unified }
        )
        input = InputController({ liveEngine }, editor, languages, settings, records, privacy, screen)
        features.add(OnlineSuggestions(this, { liveEngine }, privacy, settings, screen::update) { languages.mode })
        features.add(input, input.gridKeyboard)
        features.add(quickModes, screen.fieldKeypad)
        hardware = HardwareInput({ engine }, editor, languages, settings, input, hardwareSurface)
        chrome = KeyboardChrome(settings, { liveEngine }, screen) { panels.softKeys }
        japanese = JapaneseSupport(this, settings, { engine }, { languages.mode }, ::toast, screen::update)
            .also(features::add)
        load = EngineLoad(EngineStartup(this, settings, japanese), this, records, privacy, ::loaded)
        val clipboard = clipboardHistory(this, settings)
        InputFeedbacks.init(this)
        features.add(VoiceHost(this, editor, { engine.takeIf { load.ready } }, screen::hidePanel))
        engine = MsimeEngine()
        val translation =
            TranslationFeature(this, settings, privacy, input, { languages.mode }, screen::update) { liveEngine }
        features.add(translation)
        val editing = CandidateLongPress.Editing(
            { languages.mode == MsimeEngine.MODE_CHINESE && !liveEngine.zhuyinActive() },
            { liveEngine },
            input::selectHan,
            ::copyToClipboard,
            screen::update
        )
        val longPress = CandidateLongPress(this, { screen.popup }, privacy, translation, settings, editing)
        features.add(longPress)
        capture = ClipboardCapture(this, clipboard, settings, privacy::permit)
        unified = unifiedPanel(
            this,
            { screen.themed ?: this },
            { screen.popup },
            settings,
            privacy,
            languages,
            clipboard
        ) { liveEngine }
        panels.register(unified)
        preferences = SettingsApplication(
            this,
            settings,
            configurator,
            privacy,
            clipboard,
            languages,
            { engine },
            screen
        )
        keys = KeyDispatch(
            this,
            { engine },
            { load },
            input,
            hardware,
            languages,
            features,
            panels,
            quickModes,
            chrome,
            longPress,
            preferences,
            screen
        )
        capture.start { handler.post { unified.clipboardChanged() } }
        engine?.let(load::start)
    }

    private fun loaded(first: Boolean) = handler.post {
        val target = engine ?: return@post
        load.show(first, target.composing(), preferences, screen, keys, { toast(getString(it.notice)) }) {
            features.install(this, target, editor, privacy, panels, hardware, screen::update)
        }
    }

    override fun onDestroy() {
        capture.stop()
        super.onDestroy()
        records.stopped()
        engine?.apply {
            if (load.ready) saveUserDictionary()
            close()
        }
        engine = null
        load.stopped()
        features.destroyed()
    }

    override fun onCreateInputView(): View = screen.build(keys)

    override fun onEvaluateFullscreenMode(): Boolean = false

    public override fun dump(fd: java.io.FileDescriptor, fout: java.io.PrintWriter, args: Array<out String>?) =
        super.dump(fd, fout, args).also { StateDump(applicationInfo, privacy, screen.root).write(fout) }

    override fun onComputeInsets(outInsets: InputMethodService.Insets) {
        super.onComputeInsets(outInsets)
        screen.computeInsets(outInsets)
        probeInsets(outInsets)
    }

    private var probed = ""

    private fun probeInsets(out: InputMethodService.Insets) {
        val root = screen.root
        val at = IntArray(2)
        root?.getLocationInWindow(at)
        val now = "top=${out.contentTopInsets} rootTop=${at[1]} rootH=${root?.height} " +
            "attached=${root?.isAttachedToWindow} laidOut=${root?.isLaidOut} " +
            "decorH=${window?.window?.decorView?.height} orientation=${resources.configuration.orientation} " +
            "shown=$isInputViewShown"
        if (now != probed) android.util.Log.i("MsimeInsets", now)
        probed = now
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        InputFeedbacks.syncSystemPrefs(this)
        WindowInsetsRules.prepareForTyping(window?.window, screen.root)
        if (!hardwareSurface.keepingComposition) {
            engine?.let { input.startOver() }
            if (load.ready) preferences.apply()
        }
        screen.hidePanel()
        screen.closeExpanded()
        screen.popup?.dismissAll()
        screen.applyKeyboardLayout()
        screen.update()
        engine?.let(load::retry)
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        if (load.ready) engine?.saveUserDictionary()
        screen.hidePanel()
        features.inputViewFinished()
        super.onFinishInputView(finishingInput)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        features.trimMemory()
        if (panels.surface.custom != null) screen.hidePanel()
    }

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        features.inputStarted(attribute, restarting)
        val inputType = attribute?.inputType ?: 0
        privacy.onEditor(inputType, attribute?.imeOptions ?: 0)
        preferences.applyEditor(inputType)
        records.editorOpened(settings)
        input.disarm()
        languages.enter(isPasswordField(inputType), restarting, privacy.permit(), attribute?.packageName)
        if (!hardwareSurface.keepingComposition) {
            hardware.start(attribute?.packageName)
            engine?.let { input.startOver() }
        }
        preferences.applyMode()
        screen.update()
    }

    override fun onConfigurationChanged(newConfig: Configuration) =
        hardwareSurface.configurationChanged(newConfig) { super.onConfigurationChanged(newConfig) }

    override fun onShowInputRequested(flags: Int, configChange: Boolean): Boolean =
        super.onShowInputRequested(flags, configChange) || hardwareSurface.keyboardAttached

    override fun onFinishInput() {
        privacy.onEditorFinished()
        super.onFinishInput()
    }

    override fun onUpdateSelection(
        oldSelStart: Int,
        oldSelEnd: Int,
        newSelStart: Int,
        newSelEnd: Int,
        candidatesStart: Int,
        candidatesEnd: Int
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        features.selectionChanged(newSelStart, newSelEnd, candidatesStart, candidatesEnd)
    }

    override fun onEvaluateInputViewShown(): Boolean {
        panels.softKeys = super.onEvaluateInputViewShown()
        return true
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean =
        keys.keyDown(keyCode, event) ?: super.onKeyDown(keyCode, event)

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean = keys.keyUp(event) || super.onKeyUp(keyCode, event)

    private val hardwareSurface by lazy {
        ServiceHardwareSurface(
            this,
            panels,
            { load.ready },
            { screen.candidates },
            { screen.expanded },
            { screen.update() },
            { screen.close() },
            { keys },
            ::toast
        )
    }
}
