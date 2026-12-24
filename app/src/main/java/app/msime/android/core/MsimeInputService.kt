/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 * Shell interaction model (popup menus, expanded candidates, picker,
 * clipboard window, key feedbacks) adapted from fcitx5-android; see NOTICE.md.
 */
package app.msime.android.core

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Region
import android.graphics.drawable.ColorDrawable
import android.inputmethodservice.InputMethodService
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.ContextThemeWrapper
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Toast
import app.msime.android.R
import app.msime.android.clipboard.ClipboardHistory
import app.msime.android.clipboard.ClipboardPanel
import app.msime.android.dictionary.DictionaryActivity
import app.msime.android.input.InputFeedbacks
import app.msime.android.keyboard.CandidateView
import app.msime.android.keyboard.ExpandedCandidateView
import app.msime.android.keyboard.KeyPopup
import app.msime.android.keyboard.KeyboardLayouts
import app.msime.android.keyboard.KeyboardView
import app.msime.android.keyboard.PreeditChip
import app.msime.android.settings.SettingsActivity
import app.msime.android.settings.SettingsStore
import app.msime.android.theme.ThemeManager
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

    private var rootView: FrameLayout? = null
    private var candidateView: CandidateView? = null
    private var keyboardView: KeyboardView? = null
    private var panelView: PanelView? = null
    private var clipboardPanel: ClipboardPanel? = null
    private var menuPanel: MenuPanel? = null
    private var expandedView: ExpandedCandidateView? = null
    private var panelContainer: FrameLayout? = null
    private var popupOverlay: FrameLayout? = null
    private var toolbar: LinearLayout? = null
    private var preeditChip: PreeditChip? = null
    private var keyPopup: KeyPopup? = null

    private var lastChinesePunctuation: String? = null
    private var lastEnglishPunctuation: String? = null
    private var lastWasPunctuation = false
    private var emojiCategory = 0
    private var inputViewShownAt = 0L
    private var uiContext: Context? = null

    private var inputMode = MsimeEngine.MODE_CHINESE
    private var keyboardType = SettingsStore.KEYBOARD_26
    private var shiftOnce = false
    private var passwordField = false
    private var panelKind = ""
    private var pickerTab = 0
    private var loadedWubiVersion = -1
    private var loadedHelpcode = -1
    private val handler = Handler(Looper.getMainLooper())
    private var clipboardManager: ClipboardManager? = null
    private var clipListener: ClipboardManager.OnPrimaryClipChangedListener? = null

    @Volatile
    private var engineReady = false

    override fun onCreate() {
        super.onCreate()
        settings = SettingsStore(this)
        clipboard = ClipboardHistory(this)
        clipboard.setLimit(settings.clipboardLimit())
        InputFeedbacks.init(this)
        val target = MsimeEngine()
        engine = target
        registerClipboardListener()
        Thread({
            AssetInstaller.installIfNeeded(this)
            val dictDir = AssetInstaller.dictDir(this)
            target.init(
                File(dictDir, "pinyin.dict").absolutePath,
                File(dictDir, "english.dict").absolutePath,
                AssetInstaller.userDictFile(this).absolutePath
            )
            target.loadZhuyin(File(dictDir, "zhuyin.dict").absolutePath)
            loadQuickPhrases()
            engineReady = true
            handler.post {
                applySettings()
                applyKeyboardLayout()
                updateView()
            }
        }, "msime-init").start()
    }

    override fun onDestroy() {
        unregisterClipboardListener()
        val current = engine
        if (current != null) {
            if (engineReady) current.saveUserDictionary()
            current.close()
            engine = null
        }
        super.onDestroy()
    }

    private fun loadQuickPhrases() {
        val raw = settings.getString(SettingsStore.K_QUICK_PHRASES, "")
        if (raw.isNullOrEmpty() || engine == null) return
        for (line in raw.split('\n')) {
            if (line.isEmpty()) continue
            val parts = line.split('\t', limit = 2)
            if (parts.size == 2) liveEngine.addQuickPhrase(parts[0], parts[1])
        }
    }

    private fun saveQuickPhrases() {
        settings.setString(SettingsStore.K_QUICK_PHRASES, liveEngine.quickPhrases().joinToString("\n"))
    }

    private fun registerClipboardListener() {
        if (!settings.clipboardEnabled()) return
        val manager = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager?
        clipboardManager = manager
        if (manager == null) return
        val listener = ClipboardManager.OnPrimaryClipChangedListener {
            try {
                val clip = manager.primaryClip
                if (clip != null && clip.itemCount != 0) {
                    val text: CharSequence? = clip.getItemAt(0).coerceToText(this)
                    if (text != null && text.isNotEmpty()) {
                        clipboard.add(text.toString())
                        val panel = clipboardPanel
                        if (panelKind == "clipboard" && panel != null) {
                            handler.post { panel.setEntries(clipboard.entryList()) }
                        }
                    }
                }
            } catch (ignored: Exception) {
            }
        }
        clipListener = listener
        manager.addPrimaryClipChangedListener(listener)
    }

    private fun unregisterClipboardListener() {
        val manager = clipboardManager
        val listener = clipListener
        if (manager != null && listener != null) {
            manager.removePrimaryClipChangedListener(listener)
        }
    }

    override fun onCreateInputView(): View {
        val context = ContextThemeWrapper(this, R.style.Theme_Msime)
        uiContext = context
        val root = LayoutInflater.from(context).inflate(R.layout.ime_input, null) as FrameLayout
        rootView = root
        makeWindowTransparent()
        root.post(::makeWindowTransparent)
        preeditChip = root.findViewById(R.id.preedit_chip)
        root.setOnApplyWindowInsetsListener { v, insets ->
            v.setPadding(0, 0, 0, dp(12))
            insets
        }
        toolbar = root.findViewById(R.id.toolbar)
        buildToolbar()
        val candidates: CandidateView = root.findViewById(R.id.candidate_view)
        val keyboard: KeyboardView = root.findViewById(R.id.keyboard_view)
        val container: FrameLayout = root.findViewById(R.id.panel_container)
        val expanded: ExpandedCandidateView = root.findViewById(R.id.expanded_container)
        val overlay: FrameLayout = root.findViewById(R.id.popup_overlay)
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

        candidates.setListener(this)
        keyboard.setListener(this)
        picker.setListener(this)
        clips.setListener(this)
        expanded.setListener(this)
        applyKeyboardLayout()
        updateView()
        return root
    }

    private fun matchParent() = FrameLayout.LayoutParams(
        FrameLayout.LayoutParams.MATCH_PARENT,
        FrameLayout.LayoutParams.MATCH_PARENT
    )

    private fun makeWindowTransparent() {
        try {
            val target = window?.window ?: return
            target.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            target.decorView?.setBackgroundColor(Color.TRANSPARENT)
        } catch (ignored: Exception) {
        }
    }

    override fun onEvaluateFullscreenMode(): Boolean = false

    override fun onComputeInsets(outInsets: InputMethodService.Insets) {
        super.onComputeInsets(outInsets)
        val chip = preeditChip
        val root = rootView
        if (chip == null || chip.visibility != View.VISIBLE || chip.height == 0 || root == null) {
            return
        }
        val chipHeight = chip.height
        outInsets.contentTopInsets += chipHeight
        outInsets.visibleTopInsets += chipHeight
        val region = Region()
        region.set(0, chipHeight, root.width, root.height)
        if (chip.width > 0) {
            region.op(0, 0, chip.width, chipHeight, Region.Op.UNION)
        }
        outInsets.touchableInsets = InputMethodService.Insets.TOUCHABLE_INSETS_REGION
        outInsets.touchableRegion.set(region)
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        inputViewShownAt = System.currentTimeMillis()
        InputFeedbacks.syncSystemPrefs(this)
        makeWindowTransparent()
        if (engineReady) applySettings()
        engine?.clear()
        hidePanel()
        closeExpanded()
        keyPopup?.dismissAll()
        applyKeyboardLayout()
        updateView()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        engine?.saveUserDictionary()
        if (inputViewShownAt > 0) {
            settings.recordTypingTime(System.currentTimeMillis() - inputViewShownAt)
            inputViewShownAt = 0
        }
        super.onFinishInputView(finishingInput)
    }

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        val inputType = attribute?.inputType ?: 0
        val password = (inputType and InputType.TYPE_TEXT_VARIATION_PASSWORD) != 0 ||
            (inputType and InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD) != 0 ||
            (inputType and InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD) != 0
        passwordField = password
        if (password) {
            liveEngine.setMode(MsimeEngine.MODE_ENGLISH)
        } else {
            applyMode()
        }
        updateView()
    }

    private fun applySettings() {
        val engine = engine ?: return
        keyboardType = settings.keyboardType()
        val scheme: Int
        var grid = MsimeEngine.GRID_NINE_KEY
        if (keyboardType == SettingsStore.KEYBOARD_26) {
            val chineseScheme = settings.chineseScheme()
            scheme = when (chineseScheme) {
                SettingsStore.SCHEME_SHUANGPIN -> MsimeEngine.SCHEME_SHUANGPIN
                SettingsStore.SCHEME_WUBI -> MsimeEngine.SCHEME_WUBI
                SettingsStore.SCHEME_ZHUYIN -> MsimeEngine.SCHEME_ZHUYIN
                else -> MsimeEngine.SCHEME_QUANPIN
            }
            engine.setShuangpin(settings.shuangpinScheme())
            if (scheme == MsimeEngine.SCHEME_WUBI) {
                val version = settings.getInt(SettingsStore.K_WUBI_VERSION, 0)
                if (version != loadedWubiVersion) {
                    val file = if (version == 1) {
                        "wubi98.dict"
                    } else if (version == 2) {
                        "wubixsj.dict"
                    } else {
                        "wubi.dict"
                    }
                    engine.loadWubi(File(AssetInstaller.dictDir(this), file).absolutePath)
                    loadedWubiVersion = version
                }
            }
        } else {
            scheme = MsimeEngine.SCHEME_NINE_KEY
            if (keyboardType == SettingsStore.KEYBOARD_14) {
                grid = MsimeEngine.GRID_FOURTEEN_KEY
            } else if (keyboardType == SettingsStore.KEYBOARD_18) {
                grid = MsimeEngine.GRID_EIGHTEEN_KEY
            }
        }
        engine.setScheme(scheme)
        engine.setGrid(grid)
        engine.setFuzzy(settings.fuzzyRules())
        engine.setOption(MsimeEngine.OPT_JIANPIN, settings.getBool("opt_jianpin", true))
        engine.setOption(MsimeEngine.OPT_SENTENCE, settings.getBool("opt_sentence", true))
        engine.setOption(MsimeEngine.OPT_PREFIX_COMPLETION, settings.getBool("opt_prefix_completion", true))
        engine.setOption(MsimeEngine.OPT_ENGLISH_MIX, settings.getBool("opt_english_mix", true))
        engine.setOption(MsimeEngine.OPT_MIXED_EMOJI, settings.getBool("opt_mixed_emoji", true))
        engine.setOption(MsimeEngine.OPT_MIXED_KAOMOJI, settings.getBool("opt_mixed_kaomoji", true))
        engine.setOption(MsimeEngine.OPT_MIXED_DATE_TIME, settings.getBool("opt_mixed_date_time", true))
        engine.setOption(MsimeEngine.OPT_MIXED_QUICK_PHRASE, settings.quickPhraseEnabled())
        engine.setOption(MsimeEngine.OPT_V_MODE, settings.getBool("opt_v_mode", true))
        engine.setOption(MsimeEngine.OPT_LEARNING, settings.getBool("opt_learning", true))
        engine.setOption(MsimeEngine.OPT_CHINESE_PUNCTUATION, settings.getBool("opt_chinese_punctuation", true))
        engine.setOption(MsimeEngine.OPT_FULL_WIDTH, settings.getBool("opt_full_width", false))
        engine.setOption(MsimeEngine.OPT_TRADITIONAL, settings.getBool("opt_traditional", false))
        engine.setOption(MsimeEngine.OPT_PAIRED_PUNCTUATION, settings.getBool("opt_paired_punctuation", true))
        engine.setOption(MsimeEngine.OPT_UPPERCASE_LITERAL, settings.getBool("opt_uppercase_literal", true))
        engine.setOption(MsimeEngine.OPT_NINE_KEY_ENGLISH, settings.getBool("opt_nine_key_english", true))
        val helpcode = settings.getInt(SettingsStore.K_HELPCODE_SCHEME, 0)
        engine.setOption(MsimeEngine.OPT_HELPCODE, helpcode != 0)
        if (helpcode != loadedHelpcode) {
            if (helpcode == 0) {
                engine.setHelpcode("")
            } else {
                val files = arrayOf(
                    "",
                    "ziranma.txt",
                    "xiaohe.txt",
                    "lantian.txt",
                    "shouyou2_0.txt",
                    "shouyouplus.txt",
                    "jiajia.txt"
                )
                val index = minOf(helpcode, files.size - 1)
                val path = File(File(filesDir, "helpcode"), files[index]).absolutePath
                engine.setHelpcode(path)
            }
            loadedHelpcode = helpcode
        }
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
            expanded.setColumns(settings.expandedGridColumns())
            expanded.refreshColors()
        }
        keyPopup?.refreshColors()
        buildToolbar()
    }

    private fun applyMode() {
        if (passwordField) {
            inputMode = MsimeEngine.MODE_ENGLISH
            engine?.setMode(inputMode)
            return
        }
        inputMode = if (settings.getBool("japanese_mode", false)) {
            MsimeEngine.MODE_JAPANESE
        } else {
            val english = settings.getBool(SettingsStore.K_ENGLISH_MODE, false)
            if (english) MsimeEngine.MODE_ENGLISH else MsimeEngine.MODE_CHINESE
        }
        engine?.setMode(inputMode)
        keyboardView?.setLanguageLabel(if (inputMode == MsimeEngine.MODE_CHINESE) "拼音" else "English")
    }

    private fun buildToolbar() {
        val bar = toolbar ?: return
        bar.removeAllViews()
        val ctx = uiContext ?: this
        val iconColor = ThemeManager.keyboardPalette(ctx).candidateText
        val padH = dp(11)
        bar.setPadding(padH, 0, padH, 0)
        addToolbarIcon(R.drawable.ic_grid_4, iconColor) { openMenuPanel() }
        addToolbarSpace()
        addToolbarIcon(R.drawable.ic_settings, iconColor) { openSettings() }
        addToolbarSpace()
        addToolbarIcon(R.drawable.ic_translate, iconColor) { onToolbarAction("trad") }
        addToolbarSpace()
        addToolbarIcon(R.drawable.ic_clipboard, iconColor) { openClipboardPanel() }
        addToolbarSpace()
        addToolbarIcon(R.drawable.ic_material_mood, iconColor) { openEmojiPanel() }
    }

    private fun addToolbarSpace() {
        val ctx = uiContext ?: this
        val space = View(ctx)
        toolbar!!.addView(space, LinearLayout.LayoutParams(0, 1, 1f))
    }

    private fun addToolbarIcon(drawableRes: Int, tint: Int, onClick: View.OnClickListener) {
        val ctx = uiContext ?: this
        val button = ImageButton(ctx)
        button.setImageResource(drawableRes)
        button.setColorFilter(tint)
        button.scaleType = ImageView.ScaleType.CENTER_INSIDE
        button.setBackgroundResource(android.R.drawable.list_selector_background)
        button.setPadding(0, 0, 0, 0)
        button.setOnClickListener(onClick)
        button.layoutParams = LinearLayout.LayoutParams(dp(24), dp(24))
        toolbar!!.addView(button)
    }

    private fun openMenuPanel() {
        if (!engineReady) return
        showPanelContainer("menu")
        rebuildMenu()
    }

    private fun rebuildMenu() {
        val menu = menuPanel ?: return
        val chinesePunct = settings.getBool("opt_chinese_punctuation", true)
        val fullWidth = settings.getBool("opt_full_width", false)
        val traditional = settings.getBool("opt_traditional", false)
        val items = ArrayList<MenuPanel.Item>()
        items.add(
            MenuPanel.Item(if (chinesePunct) "中文标点" else "英文标点", "点击切换中 / 英文标点") {
                onToolbarAction("punct")
                rebuildMenu()
            }
        )
        items.add(
            MenuPanel.Item(if (fullWidth) "全角字符" else "半角字符", "点击切换全角 / 半角") {
                onToolbarAction("width")
                rebuildMenu()
            }
        )
        items.add(
            MenuPanel.Item(if (traditional) "繁体输出" else "简体输出", "点击切换简 / 繁体") {
                onToolbarAction("trad")
                rebuildMenu()
            }
        )
        items.add(MenuPanel.Item("符号", "标点 / 数学 / 序号 / 箭头…", ::openSymbolPanel))
        items.add(MenuPanel.Item("表情", "Emoji / 最近使用", ::openEmojiPanel))
        items.add(MenuPanel.Item("剪贴板", "历史记录 · 置顶 · 清空", ::openClipboardPanel))
        items.add(MenuPanel.Item("用户词库与短语", "管理词条与快捷短语", ::openDictionary))
        items.add(MenuPanel.Item("设置", "布局 · 主题 · 键盘交互 · 模糊音", ::openSettings))
        menu.setItems(items)
    }

    private fun openDictionary() {
        val intent = Intent(this, DictionaryActivity::class.java)
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(intent)
    }

    private fun onToolbarAction(action: String) {
        when (action) {
            "lang" -> toggleLanguage()

            "trad" -> {
                val current = settings.getBool("opt_traditional", false)
                settings.setBool("opt_traditional", !current)
                liveEngine.setOption(MsimeEngine.OPT_TRADITIONAL, !current)
                toast(if (!current) "繁体输出" else "简体输出")
                updateView()
            }

            "punct" -> {
                val current = settings.getBool("opt_chinese_punctuation", true)
                settings.setBool("opt_chinese_punctuation", !current)
                liveEngine.setOption(MsimeEngine.OPT_CHINESE_PUNCTUATION, !current)
                toast(if (!current) "中文标点" else "英文标点")
            }

            "width" -> {
                val current = settings.getBool("opt_full_width", false)
                settings.setBool("opt_full_width", !current)
                liveEngine.setOption(MsimeEngine.OPT_FULL_WIDTH, !current)
                toast(if (!current) "全角" else "半角")
            }

            "settings" -> openSettings()
        }
    }

    private fun toast(text: String) {
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun applyKeyboardLayout() {
        val keyboard = keyboardView ?: return
        val info = currentInputEditorInfo
        var enterIcon = "enter"
        if (info != null) {
            val action = info.imeOptions and EditorInfo.IME_MASK_ACTION
            if (action == EditorInfo.IME_ACTION_SEARCH ||
                (info.inputType and InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT) != 0
            ) {
                enterIcon = "search"
            } else if (action == EditorInfo.IME_ACTION_SEND) {
                enterIcon = "send"
            } else if (action == EditorInfo.IME_ACTION_NEXT) {
                enterIcon = "next"
            } else if (action == EditorInfo.IME_ACTION_GO) {
                enterIcon = "go"
            }
        }
        keyboard.setEnterIcon(enterIcon)
        if (keyboardType == SettingsStore.KEYBOARD_26) {
            if (settings.chineseScheme() == SettingsStore.SCHEME_ZHUYIN) {
                keyboard.setLayout(KeyboardView.LAYOUT_ZHUYIN)
            } else {
                keyboard.setLayout(KeyboardView.LAYOUT_QWERTY)
            }
        } else {
            keyboard.setLayout(KeyboardView.LAYOUT_NINE_KEY)
        }
        keyboard.setShiftActive(shiftOnce)
    }

    override fun onKey(key: KeyboardLayouts.Key, action: Int) {
        if (engine == null) return
        val code = key.code
        if (!engineReady && code != "lang" && code != "settings") return
        if (action == KeyboardLayouts.ACTION_LONG_PRESS) {
            handleLongPress(key)
            return
        }
        if (code.startsWith("letter:")) {
            settings.recordKey()
            var ch = code[7]
            if (shiftOnce) {
                ch = ch.uppercaseChar()
                if (!settings.keepUppercase()) {
                    shiftOnce = false
                    keyboardView!!.setShiftActive(false)
                }
            }
            liveEngine.inputLetter(ch)
            updateView()
            return
        }
        if (code.startsWith("nine:")) {
            val digit = code[5]
            if (digit == '0') {
                if (action == KeyboardLayouts.ACTION_SWIPE_UP) commitText("0") else handleSpace()
                return
            }
            if (action == KeyboardLayouts.ACTION_SWIPE_UP) {
                commitText(digit.toString())
                return
            }
            if (digit == '1') {
                commitText(liveEngine.punctuation(','))
                return
            }
            liveEngine.inputDigit(digit)
            updateView()
            return
        }
        if (code.startsWith("punct:")) {
            handlePunctuation(code[6])
            return
        }
        if (code.startsWith("zhuyin:")) {
            liveEngine.inputLetter(code[7])
            updateView()
            return
        }
        if (code.startsWith("raw:")) {
            commitText(code.substring(4))
            return
        }
        when (code) {
            "space" ->
                if (action == KeyboardLayouts.ACTION_SWIPE_LEFT || action == KeyboardLayouts.ACTION_SWIPE_RIGHT) {
                    handleSpaceSwipe(action)
                } else {
                    handleSpace()
                }

            "delete" -> handleDelete(action)

            "enter" -> handleEnter()

            "shift" -> {
                shiftOnce = !shiftOnce
                keyboardView!!.setShiftActive(shiftOnce)
            }

            "lang" -> toggleLanguage()

            "symbols" -> openSymbolPanel()

            "emoji" -> openEmojiPanel()

            "clipboard" -> openClipboardPanel()

            "settings" -> openSettings()

            "letters" -> {
                hidePanel()
                updateView()
            }
        }
    }

    override fun onHeightChanged() {
        rootView?.post { updateInputViewShown() }
    }

    private fun handleLongPress(key: KeyboardLayouts.Key) {
        val code = key.code
        if (code == "space") {
            showSpaceMenu()
        } else if (code == "punct:,") {
            showPunctuationMenu()
        } else if (code == "punct:.") {
            showSymbolMenu()
        } else if (code == "enter") {
            openEmojiPanel()
        } else if (code == "lang") {
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager?
            imm?.showInputMethodPicker()
        } else if (code.startsWith("nine:1")) {
            openSymbolPanel()
        } else if (code.startsWith("letter:")) {
            commitText(code.substring(7).uppercase(Locale.getDefault()))
        }
    }

    private fun showSpaceMenu() {
        val popup = keyPopup
        val keyboard = keyboardView
        if (popup == null || keyboard == null) return
        val items = ArrayList<KeyPopup.MenuItem>()
        items.add(
            KeyPopup.MenuItem(
                if (inputMode == MsimeEngine.MODE_CHINESE) "切换为英文" else "切换为中文",
                ::toggleLanguage
            )
        )
        items.add(KeyPopup.MenuItem("剪贴板", ::openClipboardPanel))
        items.add(KeyPopup.MenuItem("表情", ::openEmojiPanel))
        items.add(KeyPopup.MenuItem("符号", ::openSymbolPanel))
        items.add(KeyPopup.MenuItem("收起键盘") { requestHideSelf(0) })
        items.add(KeyPopup.MenuItem("设置", ::openSettings))
        popup.showMenu(keyboard, items)
    }

    private fun showPunctuationMenu() {
        val popup = keyPopup
        val keyboard = keyboardView
        if (popup == null || keyboard == null) return
        val items = ArrayList<KeyPopup.MenuItem>()
        items.add(KeyPopup.MenuItem("表情", ::openEmojiPanel))
        items.add(KeyPopup.MenuItem("符号", ::openSymbolPanel))
        items.add(KeyPopup.MenuItem("剪贴板", ::openClipboardPanel))
        items.add(KeyPopup.MenuItem("快捷短语", ::openDictionary))
        popup.showMenu(keyboard, items)
    }

    private fun showSymbolMenu() {
        val popup = keyPopup
        val keyboard = keyboardView
        if (popup == null || keyboard == null) return
        val items = ArrayList<KeyPopup.MenuItem>()
        items.add(KeyPopup.MenuItem("符号", ::openSymbolPanel))
        items.add(KeyPopup.MenuItem("表情", ::openEmojiPanel))
        items.add(KeyPopup.MenuItem("剪贴板", ::openClipboardPanel))
        popup.showMenu(keyboard, items)
    }

    private fun handlePunctuation(ascii: Char) {
        val text = liveEngine.punctuation(ascii)
        val closing = liveEngine.closingPair(ascii)
        val ic = currentInputConnection ?: return
        if (closing.isNotEmpty()) {
            ic.commitText(text + closing, 1)
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_LEFT))
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_LEFT))
        } else {
            ic.commitText(text, 1)
            lastChinesePunctuation = null
            lastEnglishPunctuation = null
            if (text.length == 1 && ",.?!;:".indexOf(ascii) >= 0) {
                lastChinesePunctuation = text
                lastEnglishPunctuation = ascii.toString()
            }
            lastWasPunctuation = lastChinesePunctuation != null
        }
    }

    private fun handleSpaceSwipe(action: Int) {
        if (liveEngine.composing()) {
            val candidates = candidateView
            if (candidates != null) {
                if (action == KeyboardLayouts.ACTION_SWIPE_LEFT) candidates.nextPage() else candidates.prevPage()
            }
            return
        }
        val ic = currentInputConnection ?: return
        val keyCode = if (action == KeyboardLayouts.ACTION_SWIPE_LEFT) {
            KeyEvent.KEYCODE_DPAD_LEFT
        } else {
            KeyEvent.KEYCODE_DPAD_RIGHT
        }
        ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
    }

    private fun handleSpace() {
        if (liveEngine.composing()) {
            val text = liveEngine.space()
            if (text.isNotEmpty()) {
                val ic = currentInputConnection
                if (ic != null) {
                    ic.commitText(text, 1)
                    settings.recordCommittedText(text)
                }
            }
            updateView()
            return
        }
        if (lastWasPunctuation && lastChinesePunctuation != null && lastEnglishPunctuation != null) {
            val ic = currentInputConnection
            if (ic != null) {
                ic.deleteSurroundingText(1, 0)
                ic.commitText("$lastEnglishPunctuation ", 1)
            }
            lastWasPunctuation = false
            return
        }
        commitText(liveEngine.space())
    }

    private fun handleDelete(action: Int) {
        if (action == KeyboardLayouts.ACTION_SWIPE_LEFT) {
            if (liveEngine.composing()) {
                liveEngine.clear()
                updateView()
            } else {
                currentInputConnection?.deleteSurroundingText(1, 0)
            }
            return
        }
        if (liveEngine.composing()) {
            liveEngine.backspace()
            updateView()
        } else {
            currentInputConnection?.deleteSurroundingText(1, 0)
        }
    }

    private fun handleEnter() {
        if (liveEngine.composing()) {
            val text = liveEngine.space()
            val ic = currentInputConnection
            if (ic != null && text.isNotEmpty()) ic.commitText(text, 1)
            updateView()
        }
        val ic = currentInputConnection
        if (ic != null) {
            val info = currentInputEditorInfo
            val action = if (info == null) {
                EditorInfo.IME_ACTION_NONE
            } else {
                info.imeOptions and EditorInfo.IME_MASK_ACTION
            }
            if (action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED) {
                ic.performEditorAction(action)
            } else {
                ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
                ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER))
            }
        }
    }

    private fun toggleLanguage() {
        inputMode = if (inputMode == MsimeEngine.MODE_CHINESE) MsimeEngine.MODE_ENGLISH else MsimeEngine.MODE_CHINESE
        settings.setBool(SettingsStore.K_ENGLISH_MODE, inputMode == MsimeEngine.MODE_ENGLISH)
        liveEngine.clear()
        liveEngine.setMode(inputMode)
        updateView()
        toast(if (inputMode == MsimeEngine.MODE_CHINESE) "中文输入" else "英文输入")
    }

    private fun openSettings() {
        val intent = Intent(this, SettingsActivity::class.java)
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(intent)
    }

    override fun onCandidateSelected(indexInAll: Int) {
        if (!engineReady) return
        val text = liveEngine.select(indexInAll)
        val ic = currentInputConnection
        if (ic != null && text.isNotEmpty()) {
            ic.commitText(text, 1)
            settings.recordCommittedText(text)
        }
        updateView()
        val expanded = expandedView!!
        if (expanded.visibility == View.VISIBLE) {
            if (liveEngine.composing()) {
                expanded.setCandidates(liveEngine.candidates())
            } else {
                closeExpanded()
            }
        }
    }

    override fun onCandidateLongPress(indexInAll: Int, text: String, rawX: Float, rawY: Float) {
        showCandidateMenu(text, rawX, rawY)
    }

    private fun showCandidateMenu(text: String, rawX: Float, rawY: Float) {
        val popup = keyPopup ?: return
        val items = ArrayList<KeyPopup.MenuItem>()
        items.add(
            KeyPopup.MenuItem("置顶该候选") {
                val pinned = liveEngine.pinCandidate(text)
                toast(if (pinned) "已置顶：$text" else "当前候选无法置顶")
                updateView()
            }
        )
        items.add(
            KeyPopup.MenuItem("从用户词库删除") {
                val removed = liveEngine.deleteCandidate(text)
                toast(if (removed) "已删除：$text" else "仅能删除用户词库中的词")
                updateView()
            }
        )
        items.add(
            KeyPopup.MenuItem("复制") {
                copyToClipboard("candidate", text)
                toast("已复制")
            }
        )
        val anchor: View = if (expandedView!!.visibility == View.VISIBLE) expandedView!! else candidateView!!
        popup.showMenuAt(anchor, Math.round(rawX), Math.round(rawY), items)
    }

    private fun copyToClipboard(label: String, text: String) {
        val manager = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager?
        manager?.setPrimaryClip(ClipData.newPlainText(label, text))
    }

    override fun onExpand() {
        if (!engineReady || !liveEngine.composing()) return
        openExpanded()
    }

    private fun openExpanded() {
        val expanded = expandedView
        if (expanded == null || !liveEngine.composing()) return
        expanded.setColumns(settings.expandedGridColumns())
        expanded.setCandidates(liveEngine.candidates())
        expanded.resetPage()
        expanded.visibility = View.VISIBLE
        keyboardView!!.visibility = View.GONE
        candidateView!!.visibility = View.GONE
        toolbar!!.visibility = View.VISIBLE
        preeditChip?.visibility = View.GONE
    }

    private fun closeExpanded() {
        val expanded = expandedView ?: return
        expanded.visibility = View.GONE
        updateView()
    }

    override fun onBackspace() {
        handleDelete(KeyboardLayouts.ACTION_TAP)
        val expanded = expandedView!!
        if (expanded.visibility == View.VISIBLE) {
            if (liveEngine.composing()) expanded.setCandidates(liveEngine.candidates()) else closeExpanded()
        }
    }

    override fun onClose() {
        if (expandedView!!.visibility == View.VISIBLE) {
            closeExpanded()
        } else {
            hidePanel()
            updateView()
        }
    }

    private fun showPanelContainer(kind: String) {
        val container = panelContainer ?: return
        panelKind = kind
        container.visibility = View.VISIBLE
        panelView!!.visibility = if (kind == "emoji" || kind == "symbols") View.VISIBLE else View.GONE
        clipboardPanel!!.visibility = if (kind == "clipboard") View.VISIBLE else View.GONE
        menuPanel!!.visibility = if (kind == "menu") View.VISIBLE else View.GONE
        keyboardView!!.visibility = View.GONE
        expandedView!!.visibility = View.GONE
        candidateView!!.visibility = View.GONE
        toolbar!!.visibility = View.VISIBLE
        preeditChip?.visibility = View.GONE
    }

    private fun hidePanel() {
        val container = panelContainer ?: return
        panelKind = ""
        container.visibility = View.GONE
        keyboardView!!.visibility = View.VISIBLE
        expandedView!!.visibility = View.GONE
        keyPopup?.dismissAll()
    }

    private fun openSymbolPanel() {
        val engine = engine
        if (!engineReady || engine == null) return
        val groups = engine.symbolGroupCount()
        if (groups <= 0) return
        showPanelContainer("symbols")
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
        showPanelContainer("emoji")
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
        if (panelKind == "emoji") {
            if (pickerTab == 0) {
                items.addAll(getRecent("emoji"))
            } else {
                val cat = minOf(pickerTab - 1, maxOf(0, engine.emojiCategoryCount() - 1))
                emojiCategory = cat
                for (entry in engine.queryEmojiCategory(cat, 300)) {
                    items.add(entry.split('\u001f')[0])
                }
            }
            panel.setContent("表情", items, null)
        } else if (panelKind == "symbols") {
            if (pickerTab == 0) {
                items.addAll(getRecent("symbol"))
            } else {
                val group = minOf(pickerTab - 1, maxOf(0, engine.symbolGroupCount() - 1))
                for (item in engine.symbolGroupItems(group)) items.add(item)
            }
            panel.setContent("符号", items, null)
        }
    }

    private fun openClipboardPanel() {
        showPanelContainer("clipboard")
        clipboard.setLimit(settings.clipboardLimit())
        clipboardPanel!!.setEntries(clipboard.entryList())
    }

    private fun getRecent(kind: String): MutableList<String> {
        val prefs = getSharedPreferences(PREFS_RECENT, Context.MODE_PRIVATE)
        val raw = prefs.getString(kind, "")
        val list = ArrayList<String>()
        if (raw.isNullOrEmpty()) return list
        for (item in raw.split(SEP)) {
            if (item.isNotEmpty()) list.add(item)
        }
        return list
    }

    private fun recordRecent(kind: String, text: String) {
        if (text.isEmpty()) return
        val list = getRecent(kind)
        list.remove(text)
        list.add(0, text)
        while (list.size > RECENT_LIMIT) list.removeAt(list.size - 1)
        getSharedPreferences(PREFS_RECENT, Context.MODE_PRIVATE).edit()
            .putString(kind, list.joinToString(SEP))
            .apply()
    }

    override fun onItemTap(index: Int, text: String) {
        commitText(text)
        if (panelKind == "emoji") {
            recordRecent("emoji", text)
        } else if (panelKind == "symbols") {
            recordRecent("symbol", text)
        }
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
        handleSpace()
    }

    override fun onEnter() {
        handleEnter()
    }

    override fun onEntryTap(text: String) {
        commitText(text)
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

    private fun commitText(text: String?) {
        if (text.isNullOrEmpty()) return
        currentInputConnection?.commitText(text, 1)
        settings.recordCommittedText(text)
    }

    private fun updateView() {
        val engine = engine
        val candidates = candidateView
        if (engine == null || candidates == null) return
        if (!engineReady) {
            toolbar?.visibility = View.GONE
            candidates.visibility = View.VISIBLE
            candidates.setCandidates("词库加载中…", ArrayList())
            return
        }
        val ic = currentInputConnection
        val preedit = engine.preedit()
        val composing = engine.composing()
        if (composing) {
            ic?.setComposingText(preedit, 1)
        } else {
            ic?.finishComposingText()
        }

        val panelOpen = panelKind.isNotEmpty()
        val expandedOpen = expandedView?.visibility == View.VISIBLE
        if (panelOpen) {
            preeditChip?.visibility = View.GONE
            candidates.visibility = View.GONE
            toolbar!!.visibility = View.VISIBLE
            panelContainer!!.visibility = View.VISIBLE
            keyboardView!!.visibility = View.GONE
            expandedView!!.visibility = View.GONE
            return
        }
        if (expandedOpen) {
            if (composing) {
                expandedView!!.setCandidates(engine.candidates())
                preeditChip?.visibility = View.GONE
                expandedView!!.visibility = View.VISIBLE
                keyboardView!!.visibility = View.GONE
                candidates.visibility = View.GONE
                toolbar!!.visibility = View.VISIBLE
                return
            }
            expandedView!!.visibility = View.GONE
        }

        val chip = preeditChip
        if (chip != null) {
            val wanted = if (composing) View.VISIBLE else View.GONE
            if (chip.visibility != wanted) {
                chip.visibility = wanted
                rootView?.post { updateInputViewShown() }
            }
            if (wanted == View.VISIBLE) chip.setText(preedit)
        }
        keyboardView?.setComposingChinese(composing && inputMode == MsimeEngine.MODE_CHINESE)
        val showToolbar = !composing
        toolbar?.visibility = if (showToolbar) View.VISIBLE else View.GONE
        candidates.visibility = if (showToolbar) View.GONE else View.VISIBLE
        keyboardView!!.visibility = View.VISIBLE
        panelContainer!!.visibility = View.GONE
        expandedView!!.visibility = View.GONE
        if (!showToolbar) {
            candidates.setCandidates(preedit, engine.candidates())
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            if (expandedView?.visibility == View.VISIBLE) {
                closeExpanded()
                return true
            }
            if (panelContainer?.visibility == View.VISIBLE) {
                hidePanel()
                updateView()
                return true
            }
            if (engine?.composing() == true) {
                liveEngine.clear()
                updateView()
                return true
            }
        }
        if (keyCode == KeyEvent.KEYCODE_DEL && engine?.composing() == true) {
            liveEngine.backspace()
            updateView()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    private companion object {
        const val PREFS_RECENT = "msime_recent"
        const val SEP = "\u001f"
        const val RECENT_LIMIT = 48
    }
}
