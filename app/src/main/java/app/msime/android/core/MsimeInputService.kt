/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 * Shell interaction model (popup menus, expanded candidates, picker,
 * clipboard window, key feedbacks) adapted from fcitx5-android; see NOTICE.md.
 */
package app.msime.android.core

import android.content.Context
import android.content.res.Configuration
import android.inputmethodservice.InputMethodService
import android.os.Handler
import android.os.Looper
import android.view.ContextThemeWrapper
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.FrameLayout
import app.msime.android.R
import app.msime.android.clipboard.ClipboardHistory
import app.msime.android.data.AppModeRepository
import app.msime.android.data.BundledDictionaries
import app.msime.android.data.ClipboardCapture
import app.msime.android.data.GlyphFilter
import app.msime.android.data.QuickPhraseLoader
import app.msime.android.data.RecentItems
import app.msime.android.dictionary.DictionaryActivity
import app.msime.android.engine.zhuyinActive
import app.msime.android.ime.CandidateLongPress
import app.msime.android.ime.ConsentHint
import app.msime.android.ime.EditorGateway
import app.msime.android.ime.EditorTraits
import app.msime.android.ime.EngineConfigurator
import app.msime.android.ime.HardwareInput
import app.msime.android.ime.InputController
import app.msime.android.ime.InputPanelActions
import app.msime.android.ime.JapaneseSupport
import app.msime.android.ime.KeyMenus
import app.msime.android.ime.KeyboardChrome
import app.msime.android.ime.KeyboardFeatures
import app.msime.android.ime.LanguageState
import app.msime.android.ime.OnlineSuggestions
import app.msime.android.ime.PanelContents
import app.msime.android.ime.PanelHost
import app.msime.android.ime.PreeditStyle
import app.msime.android.ime.PrivacyGate
import app.msime.android.ime.QuickModes
import app.msime.android.ime.ServiceHardwareSurface
import app.msime.android.ime.ServiceRecords
import app.msime.android.ime.StateDump
import app.msime.android.ime.Surface
import app.msime.android.ime.TranslationFeature
import app.msime.android.ime.UnifiedPanelController
import app.msime.android.ime.VoiceHost
import app.msime.android.ime.WindowInsetsRules
import app.msime.android.ime.copyToClipboard
import app.msime.android.ime.handwritingFeature
import app.msime.android.ime.install
import app.msime.android.ime.japaneseTables
import app.msime.android.ime.languageMenu
import app.msime.android.ime.layoutFor
import app.msime.android.ime.matchParent
import app.msime.android.ime.modeName
import app.msime.android.ime.showLanguage
import app.msime.android.ime.startScreen
import app.msime.android.ime.toast
import app.msime.android.ime.writeMode
import app.msime.android.input.InputFeedbacks
import app.msime.android.keyboard.CandidateView
import app.msime.android.keyboard.ExpandedCandidateView
import app.msime.android.keyboard.KeyAction
import app.msime.android.keyboard.KeyPopup
import app.msime.android.keyboard.KeyboardLayouts
import app.msime.android.keyboard.KeyboardView
import app.msime.android.keyboard.PreeditChip
import app.msime.android.panels.KeyboardPanel
import app.msime.android.panels.PanelTab
import app.msime.android.panels.PopupLayer
import app.msime.android.panels.ToolbarView
import app.msime.android.settings.SettingsActivity
import app.msime.android.settings.SettingsStore
import java.util.Locale

class MsimeInputService :
    InputMethodService(),
    KeyboardView.Listener,
    CandidateView.Listener,
    ExpandedCandidateView.Listener {

    private var engine: MsimeEngine? = null
    private val liveEngine: MsimeEngine
        get() = engine!!
    private lateinit var settings: SettingsStore
    private lateinit var clipboard: ClipboardHistory
    private lateinit var configurator: EngineConfigurator

    private var rootView: FrameLayout? = null
    private var candidateView: CandidateView? = null
    private var keyboardView: KeyboardView? = null
    private var menuPanel: MenuPanel? = null
    private var expandedView: ExpandedCandidateView? = null
    private var panelContainer: FrameLayout? = null
    private var popupOverlay: PopupLayer? = null
    private var toolbar: ToolbarView? = null
    private var preeditChip: PreeditChip? = null
    private var keyPopup: KeyPopup? = null

    private val privacy = PrivacyGate()
    private var uiContext: Context? = null

    private lateinit var languages: LanguageState
    private val editor = EditorGateway({ currentInputConnection }, { currentInputEditorInfo }) { features.wrote(it) }
    private lateinit var records: ServiceRecords
    private lateinit var input: InputController
    private lateinit var hardware: HardwareInput
    private lateinit var preeditStyle: PreeditStyle
    private lateinit var unified: UnifiedPanelController
    private lateinit var chrome: KeyboardChrome
    private val inputMode: Int get() = languages.mode
    private var keyboardType = SettingsStore.KEYBOARD_26
    private val panels = PanelHost(panelActions())
    private val features = KeyboardFeatures()
    private lateinit var japanese: JapaneseSupport
    private val quickModes =
        QuickModes({
            engine
        }, { inputMode }, ::applyKeyboardLayout, { hardware }, ::onClose, ::onExpand, ::remember, ::getString)
    private val menus = KeyMenus({ keyPopup }, { keyboardView }, menuActions(), ::getString)
    private lateinit var longPress: CandidateLongPress
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var capture: ClipboardCapture

    @Volatile
    private var engineReady = false

    override fun onCreate() {
        super.onCreate()
        settings = SettingsStore(this)
        panels.register(handwritingFeature(this, editor, settings) { liveEngine })
        configurator = EngineConfigurator(this, settings, { input.leaveForSwitch() }) { updateView() }
        languages = LanguageState(settings, AppModeRepository.of(this)).apply { adoptLegacyChoice() }
        records = ServiceRecords(this, settings, privacy).also { it.started() }
        features.add(records, ConsentHint(this))
        input = InputController({ liveEngine }, editor, languages, settings, records, privacy, inputHost())
        features.add(OnlineSuggestions(this, { liveEngine }, privacy, settings, ::updateView) { inputMode })
        features.add(input, input.gridKeyboard)
        features.add(quickModes)
        hardware = HardwareInput({ engine }, editor, languages, settings, input, hardwareSurface)
        preeditStyle = PreeditStyle.read(settings)
        chrome = KeyboardChrome(settings, { liveEngine }, chromeHost()) { panels.softKeys }
        japanese = JapaneseSupport(this, settings, { engine }, { inputMode }, ::toast, ::updateView).also(features::add)
        clipboard = ClipboardHistory(this).also { it.setLimit(settings.clipboardLimit()) }
        InputFeedbacks.init(this)
        features.add(VoiceHost(this, editor, { engine.takeIf { engineReady } }, ::hidePanel))
        val target = MsimeEngine()
        engine = target
        val translation = TranslationFeature(this, settings, privacy, input, { inputMode }, ::updateView) { liveEngine }
        features.add(translation)
        val editing = CandidateLongPress.Editing(
            { inputMode == MsimeEngine.MODE_CHINESE },
            { liveEngine },
            input::selectHan,
            ::copyToClipboard,
            ::updateView
        )
        longPress = CandidateLongPress(this, { keyPopup }, privacy, translation, settings, editing)
        features.add(longPress)
        capture = ClipboardCapture(this, clipboard, settings) { !privacy.sensitive }
        unified = unifiedPanel()
        panels.register(unified)
        capture.start { handler.post { unified.clipboardChanged() } }
        records.loadDictionaries {
            BundledDictionaries.open(target, this)
            target.importUserDictionary(AssetInstaller.userDictFile(this).absolutePath)
            BundledDictionaries.loadZhuyin(target, this)
            japanese.load(target)
            QuickPhraseLoader(
                { settings.getString(SettingsStore.K_QUICK_PHRASES, "") },
                target::importQuickPhrases,
                { settings.setString(SettingsStore.K_QUICK_PHRASES, null) }
            ).load()
            engineReady = engine != null
            handler.post {
                engine?.let { features.install(this, it, editor, privacy, panels, hardware, ::updateView) }
                applySettings()
                applyKeyboardLayout()
                updateView()
            }
        }
    }

    override fun onDestroy() {
        capture.stop()
        records.stopped()
        engine?.apply {
            if (engineReady) saveUserDictionary()
            close()
        }
        engine = null
        engineReady = false
        features.destroyed()
        super.onDestroy()
    }

    private fun unifiedPanel(): UnifiedPanelController {
        val recents = RecentItems(this) { !privacy.sensitive }
        val contents = PanelContents(japaneseTables(this, languages) { liveEngine }, recents, GlyphFilter::displayable)
        return UnifiedPanelController(panelEnvironment(), contents, clipboard, recents)
    }

    private fun panelEnvironment() = object : UnifiedPanelController.Environment {
        override val context: Context get() = uiContext ?: this@MsimeInputService

        override fun popup() = keyPopup

        override fun copy(text: String) = copyToClipboard("item", text)

        override fun notify(text: String) = toast(text)

        override fun clipboardLimit() = settings.clipboardLimit()
    }

    override fun onCreateInputView(): View {
        val context = ContextThemeWrapper(this, R.style.Theme_Msime)
        uiContext = context
        val root = LayoutInflater.from(context).inflate(R.layout.ime_input, null) as FrameLayout
        rootView = root
        WindowInsetsRules.clearBackground(window?.window)
        root.post { WindowInsetsRules.clearBackground(window?.window) }
        preeditChip = root.findViewById(R.id.preedit_chip)
        WindowInsetsRules.keepClearOfNavigationBar(root, dp(12))
        toolbar = root.findViewById(R.id.toolbar)
        chrome.attach(root)
        features.toolbarBuilt(toolbar!!)
        val candidates: CandidateView = root.findViewById(R.id.candidate_view)
        val keyboard: KeyboardView = root.findViewById(R.id.keyboard_view)
        val container: FrameLayout = root.findViewById(R.id.panel_container)
        val expanded: ExpandedCandidateView = root.findViewById(R.id.expanded_container)
        val overlay: PopupLayer = root.findViewById(R.id.popup_overlay)
        candidateView = candidates
        keyboardView = keyboard
        panelContainer = container
        expandedView = expanded
        popupOverlay = overlay
        val popup = KeyPopup(overlay)
        keyPopup = popup
        keyboard.setKeyPopup(popup)

        val menu = MenuPanel(context)
        menuPanel = menu
        container.addView(menu, matchParent())
        container.visibility = View.GONE
        menu.visibility = View.GONE
        menu.setOnClose {
            hidePanel()
            updateView()
        }
        expanded.visibility = View.GONE
        panels.attach(PanelHost.Views(toolbar!!, candidates, preeditChip, keyboard, expanded, container, menu))

        candidates.setListener(this)
        keyboard.setListener(this)
        expanded.setListener(this)
        features.attached(root)
        applyKeyboardLayout()
        updateView()
        return root
    }

    override fun onEvaluateFullscreenMode(): Boolean = false

    public override fun dump(fd: java.io.FileDescriptor, fout: java.io.PrintWriter, args: Array<out String>?) =
        super.dump(fd, fout, args).also { StateDump(applicationInfo, privacy, rootView).write(fout) }

    override fun onComputeInsets(outInsets: InputMethodService.Insets) {
        super.onComputeInsets(outInsets)
        val menuOpen = keyPopup?.isMenuShowing == true
        WindowInsetsRules.leaveChipRowToApp(outInsets, preeditChip, rootView, menuOpen)
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        InputFeedbacks.syncSystemPrefs(this)
        WindowInsetsRules.clearBackground(window?.window)
        if (!hardwareSurface.keepingComposition) {
            if (engineReady) applySettings()
            engine?.let { input.startOver() }
        }
        hidePanel()
        closeExpanded()
        keyPopup?.dismissAll()
        applyKeyboardLayout()
        updateView()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        engine?.saveUserDictionary()
        hidePanel()
        features.inputViewFinished()
        super.onFinishInputView(finishingInput)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        features.trimMemory()
        if (panels.surface.custom != null) hidePanel()
    }

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        features.inputStarted(attribute, restarting)
        val inputType = attribute?.inputType ?: 0
        privacy.onEditor(inputType, attribute?.imeOptions ?: 0)
        configurator.applyEditor(engine, privacy, inputType)
        records.inputStarted(settings.chineseScheme())
        input.disarm()
        val password = EditorTraits.isPassword(inputType)
        languages.enter(password, restarting, attribute?.packageName, privacy.sensitive)
        if (!hardwareSurface.keepingComposition) {
            hardware.start(attribute?.packageName)
            engine?.let { input.startOver() }
        }
        applyMode()
        updateView()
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

    private fun applySettings() {
        val engine = engine ?: return
        keyboardType = settings.keyboardType()
        preeditStyle = PreeditStyle.read(settings)
        configurator.apply(engine, keyboardType)
        configurator.applyEditor(engine, privacy, currentInputEditorInfo?.inputType ?: 0)
        clipboard.setLimit(settings.clipboardLimit())
        applyMode()
        keyboardView?.refreshColors()
        candidateView?.refreshColors()
        preeditChip?.refreshColors()
        unified.refreshColors()
        menuPanel?.refreshColors()
        val expanded = expandedView
        if (expanded != null) {
            expanded.setColumns(settings.expandedGridColumns())
            expanded.refreshColors(settings.showCandidateComment())
        }
        keyPopup?.refreshColors()
        chrome.apply()
        toolbar?.let(features::toolbarBuilt)
    }

    private fun applyMode() {
        engine?.writeMode(languages.refresh())
        keyboardView?.showLanguage(inputMode)
    }

    private fun openMenuPanel() {
        if (!engineReady) return
        openSurface(Surface.Menu)
        rebuildMenu()
    }

    private fun rebuildMenu() {
        menuPanel?.setItems(chrome.menuItems(::rebuildMenu, panelItems()))
    }

    private fun panelItems() = panels.available.map { panel ->
        MenuPanel.Item(panel.title, panel.description) { openSurface(Surface.Custom(panel)) }
    } + listOfNotNull(menuPanel?.let(quickModes::menuItem))

    private fun chromeHost() = object : KeyboardChrome.Host {
        override fun ready() = engineReady

        override fun refresh() = updateView()

        override fun openMenu() = openMenuPanel()

        override fun openSettings() = startScreen(SettingsActivity::class.java)

        override fun openDictionary() = startScreen(DictionaryActivity::class.java)

        override fun openClipboard() = openPanel(PanelTab.CLIPBOARD)

        override fun openEmoji() = openPanel(PanelTab.EMOJI)

        override fun openSymbols() = openPanel(PanelTab.SYMBOL)

        override fun closePanels() {
            hidePanel()
            updateView()
        }

        override fun hideKeyboard() = requestHideSelf(0)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun applyKeyboardLayout() {
        val keyboard = keyboardView ?: return
        keyboard.setEnterIcon(EditorTraits.enterIcon(currentInputEditorInfo))
        val zhuyin = engineReady && liveEngine.zhuyinActive()
        keyboard.setLayout(
            quickModes.layout() ?: layoutFor(languages.direct, inputMode, keyboardType, zhuyin, settings, engine)
        )
        keyboard.setShiftActive(input.shiftOnce)
        chrome.applySwipeSymbolsFor(keyboardType, inputMode)
    }

    override fun onKey(key: KeyboardLayouts.Key, action: Int) {
        if (engine == null) return
        val pressed = key.action
        if (!engineReady && pressed != KeyAction.Language) return
        hardware.softKey()
        input.keyDown(pressed, action)
        features.softKey()
        if (action == KeyboardLayouts.ACTION_LONG_PRESS && pressed !is KeyAction.Kana) {
            handleLongPress(key)
            return
        }
        when (pressed) {
            is KeyAction.Letter -> quickModes.swipedCode(key, action)?.let(input::code) ?: input.letter(pressed.char)

            is KeyAction.Digit -> input.digit(pressed.digit, action)

            is KeyAction.Punctuation -> input.punctuation(pressed.ascii)

            is KeyAction.Grid -> input.grid(pressed, action)

            is KeyAction.Zhuyin -> input.zhuyin(pressed.code)

            is KeyAction.Kana -> input.kana(pressed, action)

            is KeyAction.Literal -> input.literal(pressed.text)

            is KeyAction.Swiped -> input.swiped(pressed, quickModes.swipedCode(pressed.key, pressed.gesture))

            is KeyAction.Code -> input.code(pressed.char)

            KeyAction.ModeLetters -> quickModes.showLetters()

            KeyAction.Space ->
                if (action == KeyboardLayouts.ACTION_SWIPE_LEFT || action == KeyboardLayouts.ACTION_SWIPE_RIGHT) {
                    input.swipeSpace(action == KeyboardLayouts.ACTION_SWIPE_RIGHT)
                } else {
                    input.space()
                }

            KeyAction.Delete -> input.delete(action)

            KeyAction.Enter -> input.enter()

            KeyAction.Shift -> input.toggleShift()

            KeyAction.Language -> toggleLanguage()

            KeyAction.Symbols -> openPanel(PanelTab.SYMBOL)
        }
    }

    private fun inputHost() = object : InputController.Host {
        override fun refresh() = updateView()

        override fun showShift(active: Boolean) {
            keyboardView!!.setShiftActive(active)
        }

        override fun turnCandidatePage(right: Boolean) {
            val candidates = candidateView ?: return
            if (right) candidates.prevPage() else candidates.nextPage()
        }

        override fun committed(text: String) = quickModes.committed(text)
    }

    private val hardwareSurface by lazy {
        ServiceHardwareSurface(
            this,
            panels,
            { engineReady },
            { candidateView },
            { expandedView },
            ::updateView,
            ::onClose,
            { if (it == "lang") toggleLanguage() else chrome.shortcut(it) },
            ::hardwareLanguageChanged,
            ::toast
        )
    }

    private fun hardwareLanguageChanged() {
        input.leaveForSwitch()
        applyMode()
        applyKeyboardLayout()
        updateView()
    }

    override fun onEvaluateInputViewShown(): Boolean {
        panels.softKeys = super.onEvaluateInputViewShown()
        return true
    }

    override fun onHeightChanged() {
        rootView?.post { updateInputViewShown() }
    }

    private fun handleLongPress(key: KeyboardLayouts.Key) {
        when (val pressed = key.action) {
            KeyAction.Space -> menus.space()
            KeyAction.Punctuation(',') -> menus.punctuation()
            KeyAction.Punctuation('.') -> menus.symbols()
            KeyAction.Enter -> openPanel(PanelTab.EMOJI)
            KeyAction.Language -> menus.languages(languageMenu(this) { toggleLanguage { languages.choose(it) } })
            KeyAction.Digit('1') -> openPanel(PanelTab.SYMBOL)
            is KeyAction.Letter -> input.literal(pressed.char.toString().uppercase(Locale.getDefault()))
            else -> Unit
        }
    }

    private fun menuActions() = KeyMenus.Actions(
        { inputMode == MsimeEngine.MODE_CHINESE },
        ::toggleLanguage,
        { openPanel(PanelTab.CLIPBOARD) },
        { openPanel(PanelTab.EMOJI) },
        { openPanel(PanelTab.SYMBOL) },
        { requestHideSelf(0) },
        { startScreen(SettingsActivity::class.java) },
        { startScreen(DictionaryActivity::class.java) },
        { input.punctuation(it) },
        { inputMode == MsimeEngine.MODE_JAPANESE }
    )

    private fun toggleLanguage(change: () -> Int = languages::toggle) {
        input.disarm()
        input.leaveForSwitch()
        change()
        applyMode()
        applyKeyboardLayout()
        updateView()
        toast(getString(modeName(inputMode)))
    }

    override fun onCandidateSelected(indexInAll: Int) {
        if (!engineReady) return
        panels.surface.custom?.let {
            it.picked(indexInAll)
            updateView()
            return
        }
        if (features.picked(indexInAll)) return
        input.select(indexInAll)
        val expanded = expandedView!!
        if (panels.surface is Surface.Expanded) {
            if (liveEngine.composing()) {
                expanded.setCandidates(listedCandidates())
            } else {
                closeExpanded()
            }
        }
    }

    override fun onCandidateLongPress(indexInAll: Int, text: String, rawX: Float, rawY: Float) {
        if (panels.surface.custom != null || !engineReady) return
        val anchor: View = if (panels.surface is Surface.Expanded) expandedView!! else candidateView!!
        longPress.show(indexInAll, text, anchor, Math.round(rawX), Math.round(rawY))
    }

    override fun onExpand() {
        val custom = panels.surface.custom
        if (custom != null) {
            openExpanded(panelCandidates(custom), custom)
        } else if (engineReady && liveEngine.composing()) {
            openExpanded(listedCandidates(), null)
        }
    }

    private fun listedCandidates() = features.listed(liveEngine.candidates())

    private fun openExpanded(listed: List<MsimeEngine.Candidate>, over: KeyboardPanel?) {
        val expanded = expandedView ?: return
        expanded.setColumns(settings.expandedGridColumns())
        expanded.setCandidates(listed)
        expanded.resetPage()
        openSurface(Surface.Expanded(over))
    }

    private fun closeExpanded() {
        val surface = panels.surface as? Surface.Expanded ?: return
        panels.show(surface.over?.let { Surface.Custom(it) } ?: Surface.Keyboard)
        updateView()
    }

    private fun panelCandidates(panel: KeyboardPanel) =
        panel.candidates().mapIndexed { index, text -> MsimeEngine.Candidate(text, "", "panel", index) }

    override fun onBackspace() {
        features.softKey()
        if (panels.backspace()) return
        input.delete(KeyboardLayouts.ACTION_TAP)
        val expanded = expandedView!!
        if (panels.surface is Surface.Expanded) {
            if (liveEngine.composing()) expanded.setCandidates(listedCandidates()) else closeExpanded()
        }
    }

    override fun onClose() {
        if (panels.surface is Surface.Expanded) {
            closeExpanded()
        } else {
            hidePanel()
            updateView()
        }
    }

    private fun openSurface(surface: Surface) {
        panels.show(surface)
        render()
    }

    private fun render() {
        val composing = engine?.composing() == true
        if (panels.render(composing, engineReady)) rootView?.post { updateInputViewShown() }
        features.viewUpdated()
    }

    private fun hidePanel() {
        chrome.closeEditor()
        panels.show(Surface.Keyboard)
        render()
        keyPopup?.dismissAll()
    }

    private fun panelActions() = InputPanelActions({ input }, ::updateView, ::hidePanel)

    private fun remember(text: String) = RecentItems(this) { !privacy.sensitive }.record(text)

    private fun openPanel(tab: PanelTab) {
        if (!engineReady) return
        unified.show(tab)
        openSurface(Surface.Custom(unified))
    }

    private fun updateView() {
        val engine = engine
        val candidates = candidateView
        if (engine == null) return
        if (!engineReady) {
            if (candidates == null) return
            candidates.setCandidates(getString(R.string.dictionary_loading), ArrayList())
            render()
            return
        }
        val preedit = app.msime.android.ime.shownPreedit(engine, settings)
        val composing = engine.composing()
        if (composing) {
            editor.compose(preeditStyle.inline(inputMode, engine.raw(), preedit.inline))
        } else {
            editor.settleComposing()
        }
        if (candidates == null) return

        val label = preeditStyle.label(inputMode, preedit.bar)
        panels.spelled(engine.raw())
        panels.labelled = label != null
        panels.show(panels.surface.settle(composing))
        val surface = panels.surface
        val custom = surface.custom
        if (custom != null) {
            if (surface is Surface.Expanded) expandedView!!.setCandidates(panelCandidates(custom))
            candidates.setCandidates("", panelCandidates(custom))
        } else if (surface is Surface.Expanded) {
            expandedView!!.setCandidates(listedCandidates())
        } else if (surface == Surface.Keyboard) {
            if (composing) {
                japanese.showReading(label)
                candidates.setCandidates(preedit.bar, listedCandidates())
            }
            keyboardView?.setComposingChinese(composing && inputMode == MsimeEngine.MODE_CHINESE)
        }
        render()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        event?.let(input::hardwareKey)
        if (event != null && (panels.key(event) || features.key(event))) return hardware.claimedElsewhere()
        val back = keyCode == KeyEvent.KEYCODE_BACK
        if (back && (keyPopup?.dismissMenu() == true || chrome.closeEditor() || hardware.dismissLayer())) return true
        return (event != null && hardware.keyDown(event)) || super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean =
        (event != null && (features.keyUp(event) || hardware.keyUp(event))) || super.onKeyUp(keyCode, event)
}
