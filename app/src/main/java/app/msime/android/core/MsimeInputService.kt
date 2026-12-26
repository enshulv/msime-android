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
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.Toast
import app.msime.android.R
import app.msime.android.clipboard.ClipboardHistory
import app.msime.android.clipboard.ClipboardPanel
import app.msime.android.data.AppModeRepository
import app.msime.android.data.ClipboardCapture
import app.msime.android.data.QuickPhraseLoader
import app.msime.android.dictionary.DictionaryActivity
import app.msime.android.engine.zhuyinActive
import app.msime.android.home.ToolbarSettingsActivity
import app.msime.android.ime.CandidateMenu
import app.msime.android.ime.EditorEntry
import app.msime.android.ime.EditorGateway
import app.msime.android.ime.EditorTraits
import app.msime.android.ime.EngineConfigurator
import app.msime.android.ime.HardwareInput
import app.msime.android.ime.InputController
import app.msime.android.ime.KeyMenus
import app.msime.android.ime.KeyboardChrome
import app.msime.android.ime.KeyboardFeatures
import app.msime.android.ime.LanguageState
import app.msime.android.ime.PanelHost
import app.msime.android.ime.PreeditStyle
import app.msime.android.ime.PrivacyGate
import app.msime.android.ime.QuickModes
import app.msime.android.ime.ServiceHardwareSurface
import app.msime.android.ime.ServiceRecords
import app.msime.android.ime.Surface
import app.msime.android.ime.WindowInsetsRules
import app.msime.android.ime.copyToClipboard
import app.msime.android.ime.languageLabel
import app.msime.android.ime.modeName
import app.msime.android.ime.startScreen
import app.msime.android.ime.usualLayout
import app.msime.android.input.InputFeedbacks
import app.msime.android.keyboard.CandidateView
import app.msime.android.keyboard.ExpandedCandidateView
import app.msime.android.keyboard.KeyAction
import app.msime.android.keyboard.KeyPopup
import app.msime.android.keyboard.KeyboardLayouts
import app.msime.android.keyboard.KeyboardView
import app.msime.android.keyboard.PreeditChip
import app.msime.android.panels.KeyboardPanel
import app.msime.android.panels.PopupLayer
import app.msime.android.panels.ToolbarView
import app.msime.android.settings.RecentItems
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsActivity
import app.msime.android.settings.SettingsStore
import java.io.File
import java.util.Locale

class MsimeInputService :
    InputMethodService(),
    KeyboardView.Listener,
    CandidateView.Listener,
    PanelView.Listener,
    ClipboardPanel.Listener,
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
    private var panelView: PanelView? = null
    private var clipboardPanel: ClipboardPanel? = null
    private var menuPanel: MenuPanel? = null
    private var expandedView: ExpandedCandidateView? = null
    private var panelContainer: FrameLayout? = null
    private var popupOverlay: PopupLayer? = null
    private var toolbar: ToolbarView? = null
    private var preeditChip: PreeditChip? = null
    private var keyPopup: KeyPopup? = null

    private val privacy = PrivacyGate()
    private val editorEntry by lazy { EditorEntry(languages) { engine?.clear() } }
    private var emojiCategory = 0

    private lateinit var languages: LanguageState
    private val editor = EditorGateway({ currentInputConnection }, { currentInputEditorInfo }) { records.committed(it) }
    private lateinit var records: ServiceRecords
    private lateinit var input: InputController
    private lateinit var hardware: HardwareInput
    private lateinit var preeditStyle: PreeditStyle
    private val recents by lazy { RecentItems(this) }
    private lateinit var chrome: KeyboardChrome
    private val inputMode: Int
        get() = languages.mode
    private var keyboardType = SettingsStore.KEYBOARD_26
    private val panels = PanelHost(panelActions())
    private val features = KeyboardFeatures()
    private val quickModes = QuickModes({ engine }, { inputMode }, ::applyKeyboardLayout, { hardware.softKey() }) {
        onClose()
        updateView()
    }
    private val menus = KeyMenus({ keyPopup }, { keyboardView }, menuActions())
    private lateinit var candidateMenu: CandidateMenu
    private var pickerTab = 0
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var capture: ClipboardCapture

    @Volatile
    private var engineReady = false

    override fun onCreate() {
        super.onCreate()
        settings = SettingsStore(this)
        configurator = EngineConfigurator(this, settings) { updateView() }
        languages = LanguageState(settings, AppModeRepository.of(this)).apply { adoptLegacyChoice() }
        records = ServiceRecords(this, settings, privacy)
        records.started()
        input = InputController({ liveEngine }, editor, languages, settings, records, inputHost())
        candidateMenu = CandidateMenu(candidateMenuActions(), settings)
        hardware = HardwareInput({ engine }, editor, languages, settings, records, hardwareSurface)
        preeditStyle = PreeditStyle.read(settings)
        chrome = KeyboardChrome(settings, { liveEngine }, chromeHost())
        clipboard = ClipboardHistory(this)
        clipboard.setLimit(settings.clipboardLimit())
        InputFeedbacks.init(this)
        val target = MsimeEngine()
        engine = target
        capture = ClipboardCapture(this, clipboard, settings) { !privacy.sensitive }
        capture.start(::refreshClipboardPanel)
        records.loadDictionaries {
            AssetInstaller.installIfNeeded(this)
            val dictDir = AssetInstaller.dictDir(this)
            target.init(
                File(dictDir, "pinyin.dict").absolutePath,
                File(dictDir, "english.dict").absolutePath,
                AssetInstaller.userDataDir(this).absolutePath
            )
            target.importUserDictionary(AssetInstaller.userDictFile(this).absolutePath)
            target.loadZhuyin(File(dictDir, "zhuyin.dict").absolutePath)
            QuickPhraseLoader(
                { settings.getString(SettingsStore.K_QUICK_PHRASES, "") },
                target::importQuickPhrases,
                { settings.setString(SettingsStore.K_QUICK_PHRASES, null) }
            ).load()
            engineReady = true
            handler.post {
                applySettings()
                applyKeyboardLayout()
                updateView()
            }
        }
    }

    override fun onDestroy() {
        capture.stop()
        records.stopped()
        val current = engine
        if (current != null) {
            if (engineReady) current.saveUserDictionary()
            current.close()
            engine = null
        }
        features.destroyed()
        super.onDestroy()
    }

    private fun refreshClipboardPanel() {
        val panel = clipboardPanel
        if (panels.surface == Surface.Clipboard && panel != null) {
            handler.post { panel.setEntries(clipboard.entryList()) }
        }
    }

    override fun onCreateInputView(): View {
        val context = ContextThemeWrapper(this, R.style.Theme_Msime)
        val root = LayoutInflater.from(context).inflate(R.layout.ime_input, null) as FrameLayout
        rootView = root
        WindowInsetsRules.makeTransparent(window?.window)
        root.post { WindowInsetsRules.makeTransparent(window?.window) }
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

        val picker = PanelView(context)
        val clips = ClipboardPanel(context)
        val menu = MenuPanel(context)
        panelView = picker
        clipboardPanel = clips
        menuPanel = menu
        container.addView(picker, matchParent())
        container.addView(clips, matchParent())
        container.addView(menu, matchParent())
        container.visibility = View.GONE
        clips.visibility = View.GONE
        menu.visibility = View.GONE
        menu.setOnClose {
            hidePanel()
            updateView()
        }
        expanded.visibility = View.GONE
        panels.attach(
            PanelHost.Views(toolbar!!, candidates, preeditChip, keyboard, expanded, container, picker, clips, menu)
        )

        candidates.setListener(this)
        keyboard.setListener(this)
        picker.setListener(this)
        clips.setListener(this)
        expanded.setListener(this)
        features.add(quickModes)
        features.attached(root)
        applyKeyboardLayout()
        updateView()
        return root
    }

    private fun matchParent() = FrameLayout.LayoutParams(
        FrameLayout.LayoutParams.MATCH_PARENT,
        FrameLayout.LayoutParams.MATCH_PARENT
    )

    override fun onEvaluateFullscreenMode(): Boolean = false

    override fun onComputeInsets(outInsets: InputMethodService.Insets) {
        super.onComputeInsets(outInsets)
        val menuOpen = keyPopup?.isMenuShowing == true
        WindowInsetsRules.leaveChipRowToApp(outInsets, preeditChip, rootView, menuOpen)
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        InputFeedbacks.syncSystemPrefs(this)
        WindowInsetsRules.makeTransparent(window?.window)
        if (!hardwareSurface.keepingComposition) {
            if (engineReady) applySettings()
            engine?.clear()
        }
        hidePanel()
        closeExpanded()
        keyPopup?.dismissAll()
        applyKeyboardLayout()
        updateView()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        engine?.saveUserDictionary()
        if (panels.surface.custom != null) hidePanel()
        features.inputViewFinished()
        keyPopup?.dismissAll()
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
        editorEntry.enter(
            inputType,
            restarting,
            attribute?.packageName,
            privacy.sensitive,
            hardwareSurface.keepingComposition
        )
        if (!hardwareSurface.keepingComposition) hardware.start(attribute?.packageName)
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
        features.selectionChanged(newSelStart, newSelEnd)
        input.selectionChanged(newSelStart, newSelEnd)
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
        panelView?.refreshColors()
        clipboardPanel?.refreshColors()
        menuPanel?.refreshColors()
        val expanded = expandedView
        if (expanded != null) {
            expanded.configure(settings.expandedGridColumns(), settings.showCandidateComment())
            expanded.refreshColors()
        }
        keyPopup?.refreshColors()
        chrome.apply()
        toolbar?.let(features::toolbarBuilt)
    }

    private fun applyMode() {
        engine?.setMode(languages.refresh())
        keyboardView?.setLanguageLabel(languageLabel(inputMode))
    }

    private fun openMenuPanel() {
        if (!engineReady) return
        openSurface(Surface.Menu)
        rebuildMenu()
    }

    private fun rebuildMenu() {
        val menu = menuPanel ?: return
        menu.setItems(chrome.menuItems(::rebuildMenu, panelItems() + listOfNotNull(quickModes.menuItem(menu))))
    }

    private fun panelItems() = panels.available.map { panel ->
        MenuPanel.Item(panel.title, panel.description) { openSurface(Surface.Custom(panel)) }
    }

    private fun chromeHost() = object : KeyboardChrome.Host {
        override fun ready() = engineReady

        override fun refresh() = updateView()

        override fun openMenu() = openMenuPanel()

        override fun softKeysShown() = panels.softKeys

        override fun openToolbarSettings() = startScreen(ToolbarSettingsActivity::class.java)

        override fun openSettings() = startScreen(SettingsActivity::class.java)

        override fun openDictionary() = startScreen(DictionaryActivity::class.java)

        override fun openClipboard() = openClipboardPanel()

        override fun openEmoji() = openEmojiPanel()

        override fun openSymbols() = openSymbolPanel()

        override fun closePanels() {
            hidePanel()
            updateView()
        }

        override fun hideKeyboard() = requestHideSelf(0)
    }

    private fun onToolbarAction(action: String) {
        if (action == "lang") toggleLanguage() else chrome.shortcut(action)
    }

    private fun toast(text: String) {
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun applyKeyboardLayout() {
        val keyboard = keyboardView ?: return
        val info = currentInputEditorInfo
        keyboard.setEnterIcon(info?.let { EditorTraits.enterIcon(it.inputType, it.imeOptions) } ?: "enter")
        keyboard.setLayout(quickModes.layout() ?: usualLayout(languages.direct, keyboardType, settings.chineseScheme()))
        keyboard.setShiftActive(input.shiftOnce)
        val pinyinScheme = settings.chineseScheme() == SettingsStore.SCHEME_QUANPIN ||
            settings.chineseScheme() == SettingsStore.SCHEME_SHUANGPIN
        chrome.applySwipeSymbols(
            keyboardType == SettingsStore.KEYBOARD_26 && inputMode == MsimeEngine.MODE_CHINESE && pinyinScheme
        )
    }

    override fun onKey(key: KeyboardLayouts.Key, action: Int) {
        if (engine == null) return
        val pressed = key.action
        if (!engineReady && pressed != KeyAction.Language) return
        hardware.softKey()
        if (!KeyboardLayouts.isSpaceTap(pressed, action)) input.disarm()
        if (action == KeyboardLayouts.ACTION_LONG_PRESS) {
            handleLongPress(key)
            return
        }
        when (pressed) {
            is KeyAction.Letter -> quickModes.swipedCode(key, action)?.let(input::code) ?: input.letter(pressed.char)

            is KeyAction.Digit -> input.digit(pressed.digit, action)

            is KeyAction.Punctuation -> input.punctuation(pressed.ascii, pressed.pair)

            is KeyAction.Zhuyin -> input.zhuyin(pressed.code)

            is KeyAction.Literal -> input.literal(pressed.text)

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

            KeyAction.Symbols -> openSymbolPanel()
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
            ::onToolbarAction,
            { input.leaveForLanguageSwitch(hardware.switchedScheme) },
            ::hardwareLanguageChanged,
            ::toast
        )
    }

    private fun hardwareLanguageChanged() {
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

            KeyAction.Enter -> openEmojiPanel()

            KeyAction.Language -> {
                val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager?
                imm?.showInputMethodPicker()
            }

            KeyAction.Digit('1') -> openSymbolPanel()

            is KeyAction.Letter -> input.commit(pressed.char.toString().uppercase(Locale.getDefault()))

            else -> Unit
        }
    }

    private fun menuActions() = KeyMenus.Actions(
        { inputMode == MsimeEngine.MODE_CHINESE },
        ::toggleLanguage,
        ::openClipboardPanel,
        ::openEmojiPanel,
        ::openSymbolPanel,
        { requestHideSelf(0) },
        { startScreen(SettingsActivity::class.java) },
        { startScreen(DictionaryActivity::class.java) }
    )

    private fun toggleLanguage() {
        input.disarm()
        input.leaveForLanguageSwitch(hardware.switchedScheme)
        liveEngine.setMode(languages.toggle())
        applyKeyboardLayout()
        updateView()
        toast(modeName(inputMode))
    }

    override fun onCandidateSelected(indexInAll: Int) {
        if (!engineReady) return
        panels.surface.custom?.let {
            it.picked(indexInAll)
            updateView()
            return
        }
        input.select(indexInAll)
        val expanded = expandedView!!
        if (panels.surface is Surface.Expanded) {
            if (liveEngine.composing()) {
                expanded.setCandidates(liveEngine.candidates())
            } else {
                closeExpanded()
            }
        }
    }

    override fun onCandidateLongPress(indexInAll: Int, text: String, rawX: Float, rawY: Float) {
        val popup = keyPopup ?: return
        if (panels.surface.custom != null) return
        popup.showMenuAt(Math.round(rawX), Math.round(rawY), candidateMenu.items(indexInAll, text, privacy.sensitive))
    }

    private fun candidateMenuActions() = CandidateMenu.Actions(
        chinese = { inputMode == MsimeEngine.MODE_CHINESE && !liveEngine.zhuyinActive() },
        pin = {
            toast(if (liveEngine.pinCandidate(it)) "已置顶：$it" else "当前候选无法置顶")
            updateView()
        },
        delete = {
            toast(if (liveEngine.deleteCandidate(it)) "已删除：$it" else "仅能删除用户词库中的词")
            updateView()
        },
        copy = {
            copyToClipboard("candidate", it)
            toast("已复制")
        },
        selectHan = { index, last -> input.selectHan(index, last) }
    )

    override fun onExpand() {
        val custom = panels.surface.custom
        if (custom != null) {
            openExpanded(panelCandidates(custom), custom)
        } else if (engineReady && liveEngine.composing()) {
            openExpanded(liveEngine.candidates(), null)
        }
    }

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
        input.delete(KeyboardLayouts.ACTION_TAP)
        val expanded = expandedView!!
        if (panels.surface is Surface.Expanded) {
            if (liveEngine.composing()) expanded.setCandidates(liveEngine.candidates()) else closeExpanded()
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

    private fun panelActions() = object : KeyboardPanel.Actions {
        override fun refresh() = updateView()

        override fun commit(text: String) = input.commit(text)

        override fun close() {
            hidePanel()
            updateView()
        }
    }

    private fun openSymbolPanel() {
        val engine = engine
        if (!engineReady || engine == null) return
        val groups = engine.symbolGroupCount()
        if (groups <= 0) return
        openSurface(Surface.Symbols)
        val tabs = ArrayList<String>()
        tabs.add("最近")
        for (i in 0 until groups) tabs.add(engine.symbolGroupName(i))
        pickerTab = 1
        panelView!!.setPageColumns(6)
        panelView!!.setTabs(tabs, pickerTab)
        updatePickerContent()
    }

    private fun openEmojiPanel() {
        val engine = engine
        if (!engineReady || engine == null) return
        val categories = engine.emojiCategoryCount()
        if (categories <= 0) {
            openSymbolPanel()
            return
        }
        openSurface(Surface.Emoji)
        val tabs = ArrayList<String>()
        tabs.add("最近")
        for (i in 0 until categories) tabs.add(engine.emojiCategoryName(i))
        pickerTab = 1
        emojiCategory = minOf(maxOf(0, emojiCategory), categories - 1)
        panelView!!.setPageColumns(6)
        panelView!!.setTabs(tabs, pickerTab)
        updatePickerContent()
    }

    private fun updatePickerContent() {
        val panel = panelView
        val engine = engine
        if (panel == null || engine == null) return
        val items = ArrayList<String>()
        if (panels.surface == Surface.Emoji) {
            if (pickerTab == 0) {
                items.addAll(recents.list("emoji"))
            } else {
                val cat = minOf(pickerTab - 1, maxOf(0, engine.emojiCategoryCount() - 1))
                emojiCategory = cat
                for (entry in engine.queryEmojiCategory(cat, 300)) {
                    items.add(entry.split('\u001f')[0])
                }
            }
            panel.setContent("表情", items, null)
        } else if (panels.surface == Surface.Symbols) {
            if (pickerTab == 0) {
                items.addAll(recents.list("symbol"))
            } else {
                val group = minOf(pickerTab - 1, maxOf(0, engine.symbolGroupCount() - 1))
                for (item in engine.symbolGroupItems(group)) items.add(item)
            }
            panel.setContent("符号", items, null)
        }
    }

    private fun openClipboardPanel() {
        openSurface(Surface.Clipboard)
        clipboard.setLimit(settings.clipboardLimit())
        clipboardPanel!!.setEntries(clipboard.entryList())
    }

    override fun onItemTap(index: Int, text: String) {
        input.commit(text)
        if (privacy.sensitive) return
        if (panels.surface == Surface.Emoji) recents.add("emoji", text)
        if (panels.surface == Surface.Symbols) recents.add("symbol", text)
    }

    override fun onItemLongPress(index: Int, text: String) {
        copyToClipboard("item", text)
        toast("已复制：$text")
    }

    override fun onTabSelected(index: Int) {
        pickerTab = index
        updatePickerContent()
    }

    override fun onBackToKeyboard() {
        hidePanel()
        updateView()
    }

    override fun onSpace() {
        input.space()
    }

    override fun onEnter() {
        input.enter()
    }

    override fun onEntryTap(text: String) {
        input.paste(text)
        hidePanel()
        updateView()
    }

    override fun onEntryLongPress(text: String) {
        val popup = keyPopup ?: return
        val items = ArrayList<KeyPopup.MenuItem>()
        val pinned = clipboard.isPinned(text)
        items.add(
            KeyPopup.MenuItem(if (pinned) "取消置顶" else "置顶") {
                clipboard.setPinned(text, !pinned)
                clipboardPanel!!.setEntries(clipboard.entryList())
            }
        )
        items.add(
            KeyPopup.MenuItem("删除") {
                clipboard.remove(text)
                clipboardPanel!!.setEntries(clipboard.entryList())
            }
        )
        popup.showMenu(clipboardPanel!!, items)
    }

    override fun onDeleteAll() {
        clipboard.clear()
        clipboardPanel!!.setEntries(clipboard.entryList())
    }

    private fun updateView() {
        val engine = engine
        val candidates = candidateView
        if (engine == null) return
        if (!engineReady) {
            if (candidates == null) return
            candidates.setCandidates("词库加载中…", ArrayList())
            render()
            return
        }
        val preedit = engine.preedit()
        val composing = engine.composing()
        if (composing) {
            editor.compose(preeditStyle.inline(inputMode, engine.raw(), preedit))
        } else {
            editor.finishComposing()
        }
        if (candidates == null) return
        if (!composing) candidates.resetPage()

        val label = preeditStyle.label(inputMode, preedit)
        panels.labelled = label != null
        panels.show(panels.surface.settle(composing))
        val surface = panels.surface
        val custom = surface.custom
        if (custom != null) {
            if (surface is Surface.Expanded) expandedView!!.setCandidates(panelCandidates(custom))
            candidates.setCandidates("", panelCandidates(custom))
        } else if (surface is Surface.Expanded) {
            expandedView!!.setCandidates(engine.candidates())
        } else if (surface == Surface.Keyboard) {
            if (composing) {
                label?.let { preeditChip?.setText(it) }
                candidates.setCandidates(preedit, engine.candidates(), engine.zhuyinActive())
            }
            keyboardView?.setComposingChinese(composing && inputMode == MsimeEngine.MODE_CHINESE)
        }
        render()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        input.disarm()
        if (event != null && (panels.key(event) || features.key(event))) return hardware.claimedElsewhere()
        val back = keyCode == KeyEvent.KEYCODE_BACK
        if (keyPopup?.dismissMenu() == true && back) return true
        if (back && (chrome.closeEditor() || hardware.dismissLayer())) return true
        return (event != null && hardware.keyDown(event)) || super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean =
        (event != null && hardware.keyUp(event)) || super.onKeyUp(keyCode, event)
}
