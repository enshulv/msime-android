/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 * Shell interaction model (popup menus, expanded candidates, picker,
 * clipboard window, key feedbacks) adapted from fcitx5-android; see NOTICE.md.
 */
package app.msime.android.core;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import app.msime.android.R;
import app.msime.android.clipboard.ClipboardHistory;
import app.msime.android.clipboard.ClipboardPanel;
import app.msime.android.input.InputFeedbacks;
import app.msime.android.keyboard.CandidateView;
import app.msime.android.keyboard.ExpandedCandidateView;
import app.msime.android.keyboard.KeyPopup;
import app.msime.android.keyboard.KeyboardLayouts;
import app.msime.android.keyboard.KeyboardView;
import app.msime.android.keyboard.PreeditChip;
import app.msime.android.settings.SettingsActivity;
import app.msime.android.settings.SettingsStore;

/**
 * Android input method shell. All composition / candidate / learning logic is
 * delegated to the native C++ engine (MsimeEngine); this class renders state,
 * forwards key events and commits text through InputConnection.
 */
public class MsimeInputService extends android.inputmethodservice.InputMethodService
        implements KeyboardView.Listener, CandidateView.Listener, PanelView.Listener,
        ClipboardPanel.Listener, ExpandedCandidateView.Listener {

    private static final String PREFS_RECENT = "msime_recent";
    private static final String SEP = "\u001f";
    private static final int RECENT_LIMIT = 48;

    private MsimeEngine engine;
    private SettingsStore settings;
    private ClipboardHistory clipboard;

    private FrameLayout rootView;
    private CandidateView candidateView;
    private KeyboardView keyboardView;
    private PanelView panelView;
    private ClipboardPanel clipboardPanel;
    private MenuPanel menuPanel;
    private ExpandedCandidateView expandedView;
    private FrameLayout panelContainer;
    private FrameLayout popupOverlay;
    private LinearLayout toolbar;
    private PreeditChip preeditChip;
    private KeyPopup keyPopup;

    private String lastChinesePunctuation;
    private String lastEnglishPunctuation;
    private boolean lastWasPunctuation = false;
    private int emojiCategory = 0;
    private long inputViewShownAt = 0L;
    private Context uiContext;

    private int inputMode = MsimeEngine.MODE_CHINESE;
    private int keyboardType = SettingsStore.KEYBOARD_26;
    private boolean shiftOnce = false;
    private boolean passwordField = false;
    private String panelKind = "";
    private int pickerTab = 0;
    private int loadedWubiVersion = -1;
    private int loadedHelpcode = -1;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private ClipboardManager clipboardManager;
    private ClipboardManager.OnPrimaryClipChangedListener clipListener;

    private volatile boolean engineReady = false;

    @Override
    public void onCreate() {
        super.onCreate();
        settings = new SettingsStore(this);
        clipboard = new ClipboardHistory(this);
        clipboard.setLimit(settings.clipboardLimit());
        InputFeedbacks.init(this);
        engine = new MsimeEngine();
        registerClipboardListener();
        // Asset copy + dictionary load happen on a background thread so the
        // keyboard can appear immediately; key input waits for readiness.
        final MsimeEngine target = engine;
        new Thread(() -> {
            AssetInstaller.installIfNeeded(this);
            File dictDir = AssetInstaller.dictDir(this);
            target.init(new File(dictDir, "pinyin.dict").getAbsolutePath(),
                    new File(dictDir, "english.dict").getAbsolutePath(),
                    AssetInstaller.userDictFile(this).getAbsolutePath());
            target.loadZhuyin(new File(dictDir, "zhuyin.dict").getAbsolutePath());
            loadQuickPhrases();
            engineReady = true;
            handler.post(() -> {
                applySettings();
                applyKeyboardLayout();
                updateView();
            });
        }, "msime-init").start();
    }

    @Override
    public void onDestroy() {
        unregisterClipboardListener();
        if (engine != null) {
            if (engineReady) engine.saveUserDictionary();
            engine.close();
            engine = null;
        }
        super.onDestroy();
    }

    private void loadQuickPhrases() {
        String raw = settings.getString(SettingsStore.K_QUICK_PHRASES, "");
        if (raw == null || raw.isEmpty() || engine == null) return;
        for (String line : raw.split("\n")) {
            if (line.isEmpty()) continue;
            String[] parts = line.split("\t", 2);
            if (parts.length == 2) engine.addQuickPhrase(parts[0], parts[1]);
        }
    }

    private void saveQuickPhrases() {
        String[] entries = engine.quickPhrases();
        StringBuilder sb = new StringBuilder();
        for (String entry : entries) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(entry);
        }
        settings.setString(SettingsStore.K_QUICK_PHRASES, sb.toString());
    }

    private void registerClipboardListener() {
        if (!settings.clipboardEnabled()) return;
        clipboardManager = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboardManager == null) return;
        clipListener = () -> {
            try {
                ClipData clip = clipboardManager.getPrimaryClip();
                if (clip == null || clip.getItemCount() == 0) return;
                CharSequence text = clip.getItemAt(0).coerceToText(this);
                if (text != null && text.length() > 0) {
                    clipboard.add(text.toString());
                    if ("clipboard".equals(panelKind) && clipboardPanel != null) {
                        handler.post(() -> clipboardPanel.setEntries(clipboard.entryList()));
                    }
                }
            } catch (Exception ignored) {
            }
        };
        clipboardManager.addPrimaryClipChangedListener(clipListener);
    }

    private void unregisterClipboardListener() {
        if (clipboardManager != null && clipListener != null) {
            clipboardManager.removePrimaryClipChangedListener(clipListener);
        }
    }

    @Override
    public View onCreateInputView() {
        // InputMethodService runs in Theme.DeviceDefault.InputMethod, which does
        // not know Material 3 attributes; wrap in our Material theme.
        uiContext = new android.view.ContextThemeWrapper(this, R.style.Theme_Msime);
        rootView = (FrameLayout) LayoutInflater.from(uiContext).inflate(R.layout.ime_input, null);
        // Transparent IME window: the panel paints its own background, and the
        // preedit tab row above it must let the app show through.
        makeWindowTransparent();
        rootView.post(this::makeWindowTransparent);
        preeditChip = rootView.findViewById(R.id.preedit_chip);
        // Gboard docks the panel edge-to-edge; pad the bottom by the navigation
        // bar inset (gesture pill area) like Gboard does.
        rootView.setOnApplyWindowInsetsListener((v, insets) -> {
            v.setPadding(0, 0, 0, dp(12));
            return insets;
        });
        toolbar = rootView.findViewById(R.id.toolbar);
        buildToolbar();
        candidateView = rootView.findViewById(R.id.candidate_view);
        keyboardView = rootView.findViewById(R.id.keyboard_view);
        panelContainer = rootView.findViewById(R.id.panel_container);
        expandedView = rootView.findViewById(R.id.expanded_container);
        popupOverlay = rootView.findViewById(R.id.popup_overlay);
        keyPopup = new KeyPopup(popupOverlay);
        keyboardView.setKeyPopup(keyPopup);

        panelView = new PanelView(uiContext);
        clipboardPanel = new ClipboardPanel(uiContext);
        menuPanel = new MenuPanel(uiContext);
        panelContainer.addView(panelView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        panelContainer.addView(clipboardPanel, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        panelContainer.addView(menuPanel, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        panelContainer.setVisibility(View.GONE);
        clipboardPanel.setVisibility(View.GONE);
        menuPanel.setVisibility(View.GONE);
        menuPanel.setOnClose(() -> {
            hidePanel();
            updateView();
        });
        expandedView.setVisibility(View.GONE);

        candidateView.setListener(this);
        keyboardView.setListener(this);
        panelView.setListener(this);
        clipboardPanel.setListener(this);
        expandedView.setListener(this);
        applyKeyboardLayout();
        updateView();
        return rootView;
    }

    private void makeWindowTransparent() {
        try {
            if (getWindow() == null || getWindow().getWindow() == null) return;
            android.view.Window window = getWindow().getWindow();
            window.setBackgroundDrawable(
                    new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
            if (window.getDecorView() != null) {
                window.getDecorView().setBackgroundColor(android.graphics.Color.TRANSPARENT);
            }
        } catch (Exception ignored) {
        }
    }

    @Override
    public boolean onEvaluateFullscreenMode() {
        return false;
    }

    @Override
    public void onComputeInsets(Insets outInsets) {
        super.onComputeInsets(outInsets);
        // The preedit tab row floats over the app content (like Gboard): report
        // the content top as the panel top so the app is resized to the panel
        // and keeps drawing behind the transparent tab row, and exclude that
        // transparent row from the touchable region (only the tab is tappable).
        if (preeditChip == null || preeditChip.getVisibility() != View.VISIBLE
                || preeditChip.getHeight() == 0 || rootView == null) {
            return;
        }
        int chipHeight = preeditChip.getHeight();
        outInsets.contentTopInsets += chipHeight;
        outInsets.visibleTopInsets += chipHeight;
        android.graphics.Region region = new android.graphics.Region();
        region.set(0, chipHeight, rootView.getWidth(), rootView.getHeight());
        if (preeditChip.getWidth() > 0) {
            region.op(0, 0, preeditChip.getWidth(), chipHeight, android.graphics.Region.Op.UNION);
        }
        outInsets.touchableInsets = Insets.TOUCHABLE_INSETS_REGION;
        outInsets.touchableRegion.set(region);
    }

    @Override
    public void onStartInputView(EditorInfo info, boolean restarting) {
        super.onStartInputView(info, restarting);
        inputViewShownAt = System.currentTimeMillis();
        InputFeedbacks.syncSystemPrefs(this);
        makeWindowTransparent();
        if (engineReady) applySettings();
        if (engine != null) engine.clear();
        hidePanel();
        closeExpanded();
        if (keyPopup != null) keyPopup.dismissAll();
        applyKeyboardLayout();
        updateView();
    }

    @Override
    public void onFinishInputView(boolean finishingInput) {
        if (engine != null) engine.saveUserDictionary();
        if (inputViewShownAt > 0) {
            settings.recordTypingTime(System.currentTimeMillis() - inputViewShownAt);
            inputViewShownAt = 0;
        }
        super.onFinishInputView(finishingInput);
    }

    @Override
    public void onStartInput(EditorInfo attribute, boolean restarting) {
        super.onStartInput(attribute, restarting);
        int inputType = attribute == null ? 0 : attribute.inputType;
        boolean password = (inputType & InputType.TYPE_TEXT_VARIATION_PASSWORD) != 0
                || (inputType & InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD) != 0
                || (inputType & InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD) != 0;
        passwordField = password;
        if (password) {
            engine.setMode(MsimeEngine.MODE_ENGLISH);
        } else {
            applyMode();
        }
        updateView();
    }

    private void applySettings() {
        if (engine == null) return;
        keyboardType = settings.keyboardType();
        int scheme;
        int grid = MsimeEngine.GRID_NINE_KEY;
        if (keyboardType == SettingsStore.KEYBOARD_26) {
            int chineseScheme = settings.chineseScheme();
            if (chineseScheme == SettingsStore.SCHEME_SHUANGPIN) scheme = MsimeEngine.SCHEME_SHUANGPIN;
            else if (chineseScheme == SettingsStore.SCHEME_WUBI) scheme = MsimeEngine.SCHEME_WUBI;
            else if (chineseScheme == SettingsStore.SCHEME_ZHUYIN) scheme = MsimeEngine.SCHEME_ZHUYIN;
            else scheme = MsimeEngine.SCHEME_QUANPIN;
            engine.setShuangpin(settings.shuangpinScheme());
            if (scheme == MsimeEngine.SCHEME_WUBI) {
                int version = settings.getInt(SettingsStore.K_WUBI_VERSION, 0);
                if (version != loadedWubiVersion) {
                    String file = version == 1 ? "wubi98.dict" : (version == 2 ? "wubixsj.dict" : "wubi.dict");
                    engine.loadWubi(new File(AssetInstaller.dictDir(this), file).getAbsolutePath());
                    loadedWubiVersion = version;
                }
            }
        } else {
            scheme = MsimeEngine.SCHEME_NINE_KEY;
            if (keyboardType == SettingsStore.KEYBOARD_14) grid = MsimeEngine.GRID_FOURTEEN_KEY;
            else if (keyboardType == SettingsStore.KEYBOARD_18) grid = MsimeEngine.GRID_EIGHTEEN_KEY;
        }
        engine.setScheme(scheme);
        engine.setGrid(grid);
        engine.setFuzzy(settings.fuzzyRules());
        engine.setOption(MsimeEngine.OPT_JIANPIN, settings.getBool("opt_jianpin", true));
        engine.setOption(MsimeEngine.OPT_SENTENCE, settings.getBool("opt_sentence", true));
        engine.setOption(MsimeEngine.OPT_PREFIX_COMPLETION, settings.getBool("opt_prefix_completion", true));
        engine.setOption(MsimeEngine.OPT_ENGLISH_MIX, settings.getBool("opt_english_mix", true));
        engine.setOption(MsimeEngine.OPT_MIXED_EMOJI, settings.getBool("opt_mixed_emoji", true));
        engine.setOption(MsimeEngine.OPT_MIXED_KAOMOJI, settings.getBool("opt_mixed_kaomoji", true));
        engine.setOption(MsimeEngine.OPT_MIXED_DATE_TIME, settings.getBool("opt_mixed_date_time", true));
        engine.setOption(MsimeEngine.OPT_MIXED_QUICK_PHRASE, settings.quickPhraseEnabled());
        engine.setOption(MsimeEngine.OPT_V_MODE, settings.getBool("opt_v_mode", true));
        engine.setOption(MsimeEngine.OPT_LEARNING, settings.getBool("opt_learning", true));
        engine.setOption(MsimeEngine.OPT_CHINESE_PUNCTUATION, settings.getBool("opt_chinese_punctuation", true));
        engine.setOption(MsimeEngine.OPT_FULL_WIDTH, settings.getBool("opt_full_width", false));
        engine.setOption(MsimeEngine.OPT_TRADITIONAL, settings.getBool("opt_traditional", false));
        engine.setOption(MsimeEngine.OPT_PAIRED_PUNCTUATION, settings.getBool("opt_paired_punctuation", true));
        engine.setOption(MsimeEngine.OPT_UPPERCASE_LITERAL, settings.getBool("opt_uppercase_literal", true));
        engine.setOption(MsimeEngine.OPT_NINE_KEY_ENGLISH, settings.getBool("opt_nine_key_english", true));
        int helpcode = settings.getInt(SettingsStore.K_HELPCODE_SCHEME, 0);
        engine.setOption(MsimeEngine.OPT_HELPCODE, helpcode != 0);
        if (helpcode != loadedHelpcode) {
            if (helpcode == 0) {
                engine.setHelpcode("");
            } else {
                String[] files = {"", "ziranma.txt", "xiaohe.txt", "lantian.txt",
                        "shouyou2_0.txt", "shouyouplus.txt", "jiajia.txt"};
                int index = Math.min(helpcode, files.length - 1);
                String path = new File(new File(getFilesDir(), "helpcode"), files[index]).getAbsolutePath();
                engine.setHelpcode(path);
            }
            loadedHelpcode = helpcode;
        }
        clipboard.setLimit(settings.clipboardLimit());
        applyMode();
        if (keyboardView != null) keyboardView.refreshColors();
        if (candidateView != null) candidateView.refreshColors();
        if (preeditChip != null) preeditChip.refreshColors();
        if (panelView != null) panelView.refreshColors();
        if (clipboardPanel != null) clipboardPanel.refreshColors();
        if (menuPanel != null) menuPanel.refreshColors();
        if (expandedView != null) {
            expandedView.setColumns(settings.expandedGridColumns());
            expandedView.refreshColors();
        }
        if (keyPopup != null) keyPopup.refreshColors();
        buildToolbar();
    }

    private void applyMode() {
        if (passwordField) {
            inputMode = MsimeEngine.MODE_ENGLISH;
            if (engine != null) engine.setMode(inputMode);
            return;
        }
        if (settings.getBool("japanese_mode", false)) {
            inputMode = MsimeEngine.MODE_JAPANESE;
        } else {
            boolean english = settings.getBool(SettingsStore.K_ENGLISH_MODE, false);
            inputMode = english ? MsimeEngine.MODE_ENGLISH : MsimeEngine.MODE_CHINESE;
        }
        if (engine != null) engine.setMode(inputMode);
        if (keyboardView != null) {
            keyboardView.setLanguageLabel(inputMode == MsimeEngine.MODE_CHINESE ? "拼音" : "English");
        }
    }

    private void buildToolbar() {
        if (toolbar == null) return;
        toolbar.removeAllViews();
        Context ctx = uiContext != null ? uiContext : this;
        int iconColor = app.msime.android.theme.ThemeManager.keyboardPalette(ctx).candidateText;
        int padH = dp(11);
        toolbar.setPadding(padH, 0, padH, 0);
        // Gboard toolbar: 5 icons evenly spaced (grid / settings / translate /
        // clipboard / emoji), 24dp icons, centres 22.7dp from each edge.
        addToolbarIcon(R.drawable.ic_grid_4, iconColor, v -> openMenuPanel());
        addToolbarSpace();
        addToolbarIcon(R.drawable.ic_settings, iconColor, v -> openSettings());
        addToolbarSpace();
        addToolbarIcon(R.drawable.ic_translate, iconColor, v -> onToolbarAction("trad"));
        addToolbarSpace();
        addToolbarIcon(R.drawable.ic_clipboard, iconColor, v -> openClipboardPanel());
        addToolbarSpace();
        addToolbarIcon(R.drawable.ic_material_mood, iconColor, v -> openEmojiPanel());
    }

    private void addToolbarSpace() {
        Context ctx = uiContext != null ? uiContext : this;
        View space = new View(ctx);
        toolbar.addView(space, new LinearLayout.LayoutParams(0, 1, 1f));
    }

    private void addToolbarIcon(int drawableRes, int tint, View.OnClickListener onClick) {
        Context ctx = uiContext != null ? uiContext : this;
        android.widget.ImageButton button = new android.widget.ImageButton(ctx);
        button.setImageResource(drawableRes);
        button.setColorFilter(tint);
        button.setScaleType(android.widget.ImageView.ScaleType.CENTER_INSIDE);
        button.setBackgroundResource(android.R.drawable.list_selector_background);
        button.setPadding(0, 0, 0, 0);
        button.setOnClickListener(onClick);
        button.setLayoutParams(new LinearLayout.LayoutParams(dp(24), dp(24)));
        toolbar.addView(button);
    }

    private void openMenuPanel() {
        if (!engineReady) return;
        showPanelContainer("menu");
        rebuildMenu();
    }

    private void rebuildMenu() {
        if (menuPanel == null) return;
        boolean chinesePunct = settings.getBool("opt_chinese_punctuation", true);
        boolean fullWidth = settings.getBool("opt_full_width", false);
        boolean traditional = settings.getBool("opt_traditional", false);
        List<MenuPanel.Item> items = new ArrayList<>();
        items.add(new MenuPanel.Item(
                chinesePunct ? "中文标点" : "英文标点", "点击切换中 / 英文标点", () -> {
                    onToolbarAction("punct");
                    rebuildMenu();
                }));
        items.add(new MenuPanel.Item(
                fullWidth ? "全角字符" : "半角字符", "点击切换全角 / 半角", () -> {
                    onToolbarAction("width");
                    rebuildMenu();
                }));
        items.add(new MenuPanel.Item(
                traditional ? "繁体输出" : "简体输出", "点击切换简 / 繁体", () -> {
                    onToolbarAction("trad");
                    rebuildMenu();
                }));
        items.add(new MenuPanel.Item("符号", "标点 / 数学 / 序号 / 箭头…", this::openSymbolPanel));
        items.add(new MenuPanel.Item("表情", "Emoji / 最近使用", this::openEmojiPanel));
        items.add(new MenuPanel.Item("剪贴板", "历史记录 · 置顶 · 清空", this::openClipboardPanel));
        items.add(new MenuPanel.Item("用户词库与短语", "管理词条与快捷短语", () -> {
            Intent intent = new Intent(this, app.msime.android.dictionary.DictionaryActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
        }));
        items.add(new MenuPanel.Item("设置", "布局 · 主题 · 键盘交互 · 模糊音", this::openSettings));
        menuPanel.setItems(items);
    }

    private void onToolbarAction(String action) {
        switch (action) {
            case "lang":
                toggleLanguage();
                break;
            case "trad": {
                boolean current = settings.getBool("opt_traditional", false);
                settings.setBool("opt_traditional", !current);
                engine.setOption(MsimeEngine.OPT_TRADITIONAL, !current);
                Toast.makeText(this, !current ? "繁体输出" : "简体输出", Toast.LENGTH_SHORT).show();
                updateView();
                break;
            }
            case "punct": {
                boolean current = settings.getBool("opt_chinese_punctuation", true);
                settings.setBool("opt_chinese_punctuation", !current);
                engine.setOption(MsimeEngine.OPT_CHINESE_PUNCTUATION, !current);
                Toast.makeText(this, !current ? "中文标点" : "英文标点", Toast.LENGTH_SHORT).show();
                break;
            }
            case "width": {
                boolean current = settings.getBool("opt_full_width", false);
                settings.setBool("opt_full_width", !current);
                engine.setOption(MsimeEngine.OPT_FULL_WIDTH, !current);
                Toast.makeText(this, !current ? "全角" : "半角", Toast.LENGTH_SHORT).show();
                break;
            }
            case "settings":
                openSettings();
                break;
            default:
                break;
        }
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density);
    }

    private void applyKeyboardLayout() {
        if (keyboardView == null) return;
        EditorInfo info = getCurrentInputEditorInfo();
        String enterIcon = "enter";
        if (info != null) {
            int action = info.imeOptions & EditorInfo.IME_MASK_ACTION;
            if (action == EditorInfo.IME_ACTION_SEARCH
                    || (info.inputType & InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT) != 0) {
                enterIcon = "search";
            } else if (action == EditorInfo.IME_ACTION_SEND) {
                enterIcon = "send";
            } else if (action == EditorInfo.IME_ACTION_NEXT) {
                enterIcon = "next";
            } else if (action == EditorInfo.IME_ACTION_GO) {
                enterIcon = "go";
            }
        }
        keyboardView.setEnterIcon(enterIcon);
        if (keyboardType == SettingsStore.KEYBOARD_26) {
            if (settings.chineseScheme() == SettingsStore.SCHEME_ZHUYIN) {
                keyboardView.setLayout(KeyboardView.LAYOUT_ZHUYIN);
            } else {
                keyboardView.setLayout(KeyboardView.LAYOUT_QWERTY);
            }
        } else {
            keyboardView.setLayout(KeyboardView.LAYOUT_NINE_KEY);
        }
        keyboardView.setShiftActive(shiftOnce);
    }

    // ------------------------------------------------------------------
    // KeyboardView.Listener
    // ------------------------------------------------------------------

    @Override
    public void onKey(KeyboardLayouts.Key key, int action) {
        if (engine == null || key == null) return;
        if (!engineReady) {
            if (key.code == null || !(key.code.equals("lang") || key.code.equals("settings"))) return;
        }
        String code = key.code;
        if (action == KeyboardLayouts.ACTION_LONG_PRESS) {
            handleLongPress(key);
            return;
        }
        if (code.startsWith("letter:")) {
            settings.recordKey();
            char ch = code.charAt(7);
            if (shiftOnce) {
                ch = Character.toUpperCase(ch);
                if (!settings.keepUppercase()) {
                    shiftOnce = false;
                    keyboardView.setShiftActive(false);
                }
            }
            engine.inputLetter(ch);
            updateView();
            return;
        }
        if (code.startsWith("nine:")) {
            char digit = code.charAt(5);
            if (digit == '0') {
                if (action == KeyboardLayouts.ACTION_SWIPE_UP) commitText("0");
                else handleSpace();
                return;
            }
            if (action == KeyboardLayouts.ACTION_SWIPE_UP) {
                commitText(String.valueOf(digit));
                return;
            }
            if (digit == '1') {
                commitText(engine.punctuation(','));
                return;
            }
            engine.inputDigit(digit);
            updateView();
            return;
        }
        if (code.startsWith("punct:")) {
            handlePunctuation(code.charAt(6));
            return;
        }
        if (code.startsWith("zhuyin:")) {
            engine.inputLetter(code.charAt(7));
            updateView();
            return;
        }
        if (code.startsWith("raw:")) {
            commitText(code.substring(4));
            return;
        }
        switch (code) {
            case "space":
                if (action == KeyboardLayouts.ACTION_SWIPE_LEFT
                        || action == KeyboardLayouts.ACTION_SWIPE_RIGHT) {
                    handleSpaceSwipe(action);
                } else {
                    handleSpace();
                }
                break;
            case "delete":
                handleDelete(action);
                break;
            case "enter":
                handleEnter();
                break;
            case "shift":
                shiftOnce = !shiftOnce;
                keyboardView.setShiftActive(shiftOnce);
                break;
            case "lang":
                toggleLanguage();
                break;
            case "symbols":
                openSymbolPanel();
                break;
            case "emoji":
                openEmojiPanel();
                break;
            case "clipboard":
                openClipboardPanel();
                break;
            case "settings":
                openSettings();
                break;
            case "letters":
                hidePanel();
                updateView();
                break;
            default:
                break;
        }
    }

    @Override
    public void onHeightChanged() {
        // KeyboardView measured itself; recompute insets if the preedit chip is visible.
        if (rootView != null) rootView.post(this::updateInputViewShown);
    }

    private void handleLongPress(KeyboardLayouts.Key key) {
        String code = key.code;
        if (code == null) return;
        if ("space".equals(code)) {
            showSpaceMenu();
        } else if ("punct:,".equals(code)) {
            showPunctuationMenu();
        } else if ("punct:.".equals(code)) {
            showSymbolMenu();
        } else if ("enter".equals(code)) {
            openEmojiPanel();
        } else if ("lang".equals(code)) {
            InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.showInputMethodPicker();
        } else if (code.startsWith("nine:1")) {
            openSymbolPanel();
        } else if (code.startsWith("letter:")) {
            commitText(code.substring(7).toUpperCase());
        }
    }

    private void showSpaceMenu() {
        if (keyPopup == null || keyboardView == null) return;
        List<KeyPopup.MenuItem> items = new ArrayList<>();
        items.add(new KeyPopup.MenuItem(
                inputMode == MsimeEngine.MODE_CHINESE ? "切换为英文" : "切换为中文", this::toggleLanguage));
        items.add(new KeyPopup.MenuItem("剪贴板", this::openClipboardPanel));
        items.add(new KeyPopup.MenuItem("表情", this::openEmojiPanel));
        items.add(new KeyPopup.MenuItem("符号", this::openSymbolPanel));
        items.add(new KeyPopup.MenuItem("收起键盘", () -> requestHideSelf(0)));
        items.add(new KeyPopup.MenuItem("设置", this::openSettings));
        keyPopup.showMenu(keyboardView, items);
    }

    private void showPunctuationMenu() {
        if (keyPopup == null || keyboardView == null) return;
        List<KeyPopup.MenuItem> items = new ArrayList<>();
        items.add(new KeyPopup.MenuItem("表情", this::openEmojiPanel));
        items.add(new KeyPopup.MenuItem("符号", this::openSymbolPanel));
        items.add(new KeyPopup.MenuItem("剪贴板", this::openClipboardPanel));
        items.add(new KeyPopup.MenuItem("快捷短语", () -> {
            Intent intent = new Intent(this, app.msime.android.dictionary.DictionaryActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
        }));
        keyPopup.showMenu(keyboardView, items);
    }

    private void showSymbolMenu() {
        if (keyPopup == null || keyboardView == null) return;
        List<KeyPopup.MenuItem> items = new ArrayList<>();
        items.add(new KeyPopup.MenuItem("符号", this::openSymbolPanel));
        items.add(new KeyPopup.MenuItem("表情", this::openEmojiPanel));
        items.add(new KeyPopup.MenuItem("剪贴板", this::openClipboardPanel));
        keyPopup.showMenu(keyboardView, items);
    }

    private void handlePunctuation(char ascii) {
        String text = engine.punctuation(ascii);
        String closing = engine.closingPair(ascii);
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        if (!closing.isEmpty()) {
            ic.commitText(text + closing, 1);
            ic.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_LEFT));
            ic.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_LEFT));
        } else {
            ic.commitText(text, 1);
            lastChinesePunctuation = null;
            lastEnglishPunctuation = null;
            if (text.length() == 1 && ",.?!;:".indexOf(ascii) >= 0) {
                lastChinesePunctuation = text;
                lastEnglishPunctuation = String.valueOf(ascii == '.' ? '.' : ascii);
            }
            lastWasPunctuation = lastChinesePunctuation != null;
        }
    }

    private void handleSpaceSwipe(int action) {
        if (engine.composing()) {
            if (candidateView != null) {
                if (action == KeyboardLayouts.ACTION_SWIPE_LEFT) candidateView.nextPage();
                else candidateView.prevPage();
            }
            return;
        }
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        int keyCode = action == KeyboardLayouts.ACTION_SWIPE_LEFT
                ? KeyEvent.KEYCODE_DPAD_LEFT : KeyEvent.KEYCODE_DPAD_RIGHT;
        ic.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, keyCode));
        ic.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, keyCode));
    }

    private void handleSpace() {
        if (engine.composing()) {
            String text = engine.space();
            if (text != null && !text.isEmpty()) {
                InputConnection ic = getCurrentInputConnection();
                if (ic != null) {
                    ic.commitText(text, 1);
                    settings.recordCommittedText(text);
                }
            }
            updateView();
            return;
        }
        if (lastWasPunctuation && lastChinesePunctuation != null && lastEnglishPunctuation != null) {
            InputConnection ic = getCurrentInputConnection();
            if (ic != null) {
                ic.deleteSurroundingText(1, 0);
                ic.commitText(lastEnglishPunctuation + " ", 1);
            }
            lastWasPunctuation = false;
            return;
        }
        commitText(engine.space());
    }

    private void handleDelete(int action) {
        if (action == KeyboardLayouts.ACTION_SWIPE_LEFT) {
            if (engine.composing()) {
                engine.clear();
                updateView();
            } else {
                InputConnection ic = getCurrentInputConnection();
                if (ic != null) ic.deleteSurroundingText(1, 0);
            }
            return;
        }
        if (engine.composing()) {
            engine.backspace();
            updateView();
        } else {
            InputConnection ic = getCurrentInputConnection();
            if (ic != null) ic.deleteSurroundingText(1, 0);
        }
    }

    private void handleEnter() {
        if (engine.composing()) {
            String text = engine.space();
            InputConnection ic = getCurrentInputConnection();
            if (ic != null && text != null && !text.isEmpty()) ic.commitText(text, 1);
            updateView();
        }
        InputConnection ic = getCurrentInputConnection();
        if (ic != null) {
            EditorInfo info = getCurrentInputEditorInfo();
            int action = info == null ? EditorInfo.IME_ACTION_NONE : info.imeOptions & EditorInfo.IME_MASK_ACTION;
            if (action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED) {
                ic.performEditorAction(action);
            } else {
                ic.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER));
                ic.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER));
            }
        }
    }

    private void toggleLanguage() {
        inputMode = inputMode == MsimeEngine.MODE_CHINESE ? MsimeEngine.MODE_ENGLISH : MsimeEngine.MODE_CHINESE;
        settings.setBool(SettingsStore.K_ENGLISH_MODE, inputMode == MsimeEngine.MODE_ENGLISH);
        engine.clear();
        engine.setMode(inputMode);
        updateView();
        Toast.makeText(this, inputMode == MsimeEngine.MODE_CHINESE ? "中文输入" : "英文输入",
                Toast.LENGTH_SHORT).show();
    }

    private void openSettings() {
        Intent intent = new Intent(this, SettingsActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(intent);
    }

    // ------------------------------------------------------------------
    // CandidateView.Listener
    // ------------------------------------------------------------------

    @Override
    public void onCandidateSelected(int index) {
        if (!engineReady) return;
        String text = engine.select(index);
        InputConnection ic = getCurrentInputConnection();
        if (ic != null && text != null && !text.isEmpty()) {
            ic.commitText(text, 1);
            settings.recordCommittedText(text);
        }
        updateView();
        if (expandedView.getVisibility() == View.VISIBLE) {
            if (engine.composing()) {
                expandedView.setCandidates(engine.candidates());
            } else {
                closeExpanded();
            }
        }
    }

    @Override
    public void onCandidateLongPress(int index, String text, float rawX, float rawY) {
        showCandidateMenu(text, rawX, rawY);
    }

    private void showCandidateMenu(String text, float rawX, float rawY) {
        if (keyPopup == null) return;
        List<KeyPopup.MenuItem> items = new ArrayList<>();
        items.add(new KeyPopup.MenuItem("置顶该候选", () -> {
            boolean pinned = engine.pinCandidate(text);
            Toast.makeText(this, pinned ? "已置顶：" + text : "当前候选无法置顶",
                    Toast.LENGTH_SHORT).show();
            updateView();
        }));
        items.add(new KeyPopup.MenuItem("从用户词库删除", () -> {
            boolean removed = engine.deleteCandidate(text);
            Toast.makeText(this, removed ? "已删除：" + text : "仅能删除用户词库中的词",
                    Toast.LENGTH_SHORT).show();
            updateView();
        }));
        items.add(new KeyPopup.MenuItem("复制", () -> {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("candidate", text));
            Toast.makeText(this, "已复制", Toast.LENGTH_SHORT).show();
        }));
        View anchor = expandedView.getVisibility() == View.VISIBLE ? expandedView : candidateView;
        keyPopup.showMenuAt(anchor, Math.round(rawX), Math.round(rawY), items);
    }

    @Override
    public void onExpand() {
        if (!engineReady || !engine.composing()) return;
        openExpanded();
    }

    // ------------------------------------------------------------------
    // ExpandedCandidateView
    // ------------------------------------------------------------------

    private void openExpanded() {
        if (expandedView == null || !engine.composing()) return;
        expandedView.setColumns(settings.expandedGridColumns());
        expandedView.setCandidates(engine.candidates());
        expandedView.resetPage();
        expandedView.setVisibility(View.VISIBLE);
        keyboardView.setVisibility(View.GONE);
        candidateView.setVisibility(View.GONE);
        toolbar.setVisibility(View.VISIBLE);
        if (preeditChip != null) preeditChip.setVisibility(View.GONE);
    }

    private void closeExpanded() {
        if (expandedView == null) return;
        expandedView.setVisibility(View.GONE);
        updateView();
    }

    @Override
    public void onBackspace() {
        handleDelete(KeyboardLayouts.ACTION_TAP);
        if (expandedView.getVisibility() == View.VISIBLE) {
            if (engine.composing()) expandedView.setCandidates(engine.candidates());
            else closeExpanded();
        }
    }

    @Override
    public void onClose() {
        if (expandedView.getVisibility() == View.VISIBLE) {
            closeExpanded();
        } else {
            hidePanel();
            updateView();
        }
    }

    // ------------------------------------------------------------------
    // Panels (PickerView / ClipboardPanel)
    // ------------------------------------------------------------------

    private void showPanelContainer(String kind) {
        if (panelContainer == null) return;
        panelKind = kind;
        panelContainer.setVisibility(View.VISIBLE);
        panelView.setVisibility("emoji".equals(kind) || "symbols".equals(kind)
                ? View.VISIBLE : View.GONE);
        clipboardPanel.setVisibility("clipboard".equals(kind) ? View.VISIBLE : View.GONE);
        menuPanel.setVisibility("menu".equals(kind) ? View.VISIBLE : View.GONE);
        keyboardView.setVisibility(View.GONE);
        expandedView.setVisibility(View.GONE);
        candidateView.setVisibility(View.GONE);
        toolbar.setVisibility(View.VISIBLE);
        if (preeditChip != null) preeditChip.setVisibility(View.GONE);
    }

    private void hidePanel() {
        if (panelContainer == null) return;
        panelKind = "";
        panelContainer.setVisibility(View.GONE);
        keyboardView.setVisibility(View.VISIBLE);
        expandedView.setVisibility(View.GONE);
        if (keyPopup != null) keyPopup.dismissAll();
    }

    private void openSymbolPanel() {
        if (!engineReady || engine == null) return;
        int groups = engine.symbolGroupCount();
        if (groups <= 0) return;
        showPanelContainer("symbols");
        List<String> tabs = new ArrayList<>();
        tabs.add("最近");
        for (int i = 0; i < groups; i++) tabs.add(engine.symbolGroupName(i));
        pickerTab = 1;
        panelView.setPageColumns(6);
        panelView.setTabs(tabs, pickerTab);
        updatePickerContent();
    }

    private void openEmojiPanel() {
        if (!engineReady || engine == null) return;
        int categories = engine.emojiCategoryCount();
        if (categories <= 0) {
            openSymbolPanel();
            return;
        }
        showPanelContainer("emoji");
        List<String> tabs = new ArrayList<>();
        tabs.add("最近");
        for (int i = 0; i < categories; i++) tabs.add(engine.emojiCategoryName(i));
        pickerTab = 1;
        emojiCategory = Math.min(Math.max(0, emojiCategory), categories - 1);
        panelView.setPageColumns(6);
        panelView.setTabs(tabs, pickerTab);
        updatePickerContent();
    }

    private void updatePickerContent() {
        if (panelView == null || engine == null) return;
        List<String> items = new ArrayList<>();
        if ("emoji".equals(panelKind)) {
            if (pickerTab == 0) {
                items.addAll(getRecent("emoji"));
            } else {
                int cat = Math.min(pickerTab - 1, Math.max(0, engine.emojiCategoryCount() - 1));
                emojiCategory = cat;
                for (String entry : engine.queryEmojiCategory(cat, 300)) {
                    String[] parts = entry.split("\u001f", -1);
                    items.add(parts[0]);
                }
            }
            panelView.setContent("表情", items, null);
        } else if ("symbols".equals(panelKind)) {
            if (pickerTab == 0) {
                items.addAll(getRecent("symbol"));
            } else {
                int group = Math.min(pickerTab - 1, Math.max(0, engine.symbolGroupCount() - 1));
                for (String item : engine.symbolGroupItems(group)) items.add(item);
            }
            panelView.setContent("符号", items, null);
        }
    }

    private void openClipboardPanel() {
        showPanelContainer("clipboard");
        clipboard.setLimit(settings.clipboardLimit());
        clipboardPanel.setEntries(clipboard.entryList());
    }

    private List<String> getRecent(String kind) {
        SharedPreferences prefs = getSharedPreferences(PREFS_RECENT, MODE_PRIVATE);
        String raw = prefs.getString(kind, "");
        List<String> list = new ArrayList<>();
        if (raw == null || raw.isEmpty()) return list;
        for (String item : raw.split(SEP)) {
            if (!item.isEmpty()) list.add(item);
        }
        return list;
    }

    private void recordRecent(String kind, String text) {
        if (text == null || text.isEmpty()) return;
        List<String> list = getRecent(kind);
        list.remove(text);
        list.add(0, text);
        while (list.size() > RECENT_LIMIT) list.remove(list.size() - 1);
        StringBuilder sb = new StringBuilder();
        for (String item : list) {
            if (sb.length() > 0) sb.append(SEP);
            sb.append(item);
        }
        getSharedPreferences(PREFS_RECENT, MODE_PRIVATE).edit().putString(kind, sb.toString()).apply();
    }

    @Override
    public void onItemTap(int index, String text) {
        commitText(text);
        if ("emoji".equals(panelKind)) recordRecent("emoji", text);
        else if ("symbols".equals(panelKind)) recordRecent("symbol", text);
    }

    @Override
    public void onItemLongPress(int index, String text) {
        // Picker entries: copy to clipboard.
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("item", text));
        Toast.makeText(this, "已复制：" + text, Toast.LENGTH_SHORT).show();
    }

    @Override
    public void onTabSelected(int index) {
        pickerTab = index;
        updatePickerContent();
    }

    @Override
    public void onBackToKeyboard() {
        hidePanel();
        updateView();
    }

    @Override
    public void onSpace() {
        handleSpace();
    }

    @Override
    public void onEnter() {
        handleEnter();
    }

    // ClipboardPanel.Listener
    @Override
    public void onEntryTap(String text) {
        commitText(text);
        hidePanel();
        updateView();
    }

    @Override
    public void onEntryLongPress(String text) {
        if (keyPopup == null) return;
        List<KeyPopup.MenuItem> items = new ArrayList<>();
        boolean pinned = clipboard.isPinned(text);
        items.add(new KeyPopup.MenuItem(pinned ? "取消置顶" : "置顶", () -> {
            clipboard.setPinned(text, !pinned);
            clipboardPanel.setEntries(clipboard.entryList());
        }));
        items.add(new KeyPopup.MenuItem("删除", () -> {
            clipboard.remove(text);
            clipboardPanel.setEntries(clipboard.entryList());
        }));
        keyPopup.showMenu(clipboardPanel, items);
    }

    @Override
    public void onDeleteAll() {
        clipboard.clear();
        clipboardPanel.setEntries(clipboard.entryList());
    }

    // ------------------------------------------------------------------
    // Commit / render
    // ------------------------------------------------------------------

    private void commitText(String text) {
        if (text == null || text.isEmpty()) return;
        InputConnection ic = getCurrentInputConnection();
        if (ic != null) ic.commitText(text, 1);
        settings.recordCommittedText(text);
    }

    private void updateView() {
        if (engine == null || candidateView == null) return;
        if (!engineReady) {
            if (toolbar != null) toolbar.setVisibility(View.GONE);
            candidateView.setVisibility(View.VISIBLE);
            candidateView.setCandidates("词库加载中…", new ArrayList<>());
            return;
        }
        InputConnection ic = getCurrentInputConnection();
        String preedit = engine.preedit();
        boolean composing = engine.composing();
        if (composing) {
            if (ic != null) ic.setComposingText(preedit, 1);
        } else {
            if (ic != null) ic.finishComposingText();
        }

        boolean panelOpen = !panelKind.isEmpty();
        boolean expandedOpen = expandedView != null
                && expandedView.getVisibility() == View.VISIBLE;
        if (panelOpen) {
            if (preeditChip != null) preeditChip.setVisibility(View.GONE);
            candidateView.setVisibility(View.GONE);
            toolbar.setVisibility(View.VISIBLE);
            panelContainer.setVisibility(View.VISIBLE);
            keyboardView.setVisibility(View.GONE);
            expandedView.setVisibility(View.GONE);
            return;
        }
        if (expandedOpen) {
            if (composing) {
                expandedView.setCandidates(engine.candidates());
                if (preeditChip != null) preeditChip.setVisibility(View.GONE);
                expandedView.setVisibility(View.VISIBLE);
                keyboardView.setVisibility(View.GONE);
                candidateView.setVisibility(View.GONE);
                toolbar.setVisibility(View.VISIBLE);
                return;
            }
            expandedView.setVisibility(View.GONE);
        }

        // Gboard-style single top row: candidates while composing, toolbar
        // icons when idle.
        if (preeditChip != null) {
            int wanted = composing ? View.VISIBLE : View.GONE;
            if (preeditChip.getVisibility() != wanted) {
                preeditChip.setVisibility(wanted);
                if (rootView != null) rootView.post(this::updateInputViewShown);
            }
            if (wanted == View.VISIBLE) preeditChip.setText(preedit);
        }
        if (keyboardView != null) {
            keyboardView.setComposingChinese(composing && inputMode == MsimeEngine.MODE_CHINESE);
        }
        boolean showToolbar = !composing;
        if (toolbar != null) toolbar.setVisibility(showToolbar ? View.VISIBLE : View.GONE);
        candidateView.setVisibility(showToolbar ? View.GONE : View.VISIBLE);
        keyboardView.setVisibility(View.VISIBLE);
        panelContainer.setVisibility(View.GONE);
        expandedView.setVisibility(View.GONE);
        if (!showToolbar) {
            candidateView.setCandidates(preedit, engine.candidates());
        }
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            if (expandedView != null && expandedView.getVisibility() == View.VISIBLE) {
                closeExpanded();
                return true;
            }
            if (panelContainer != null && panelContainer.getVisibility() == View.VISIBLE) {
                hidePanel();
                updateView();
                return true;
            }
            if (engine != null && engine.composing()) {
                engine.clear();
                updateView();
                return true;
            }
        }
        if (keyCode == KeyEvent.KEYCODE_DEL && engine != null && engine.composing()) {
            engine.backspace();
            updateView();
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }
}
