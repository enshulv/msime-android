package app.msime.android.core;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

import app.msime.android.R;
import app.msime.android.clipboard.ClipboardHistory;
import app.msime.android.keyboard.CandidateView;
import app.msime.android.keyboard.KeyboardLayouts;
import app.msime.android.keyboard.KeyboardView;
import app.msime.android.settings.SettingsActivity;
import app.msime.android.settings.SettingsStore;

/**
 * Android input method shell. All composition / candidate / learning logic is
 * delegated to the native C++ engine (MsimeEngine); this class only renders
 * state, forwards key events and commits text through InputConnection.
 */
public class MsimeInputService extends android.inputmethodservice.InputMethodService
        implements KeyboardView.Listener, CandidateView.Listener, PanelView.Listener {

    private MsimeEngine engine;
    private SettingsStore settings;
    private ClipboardHistory clipboard;

    private LinearLayout rootView;
    private CandidateView candidateView;
    private KeyboardView keyboardView;
    private PanelView panelView;
    private android.widget.FrameLayout panelContainer;
    private LinearLayout toolbar;
    private String lastChinesePunctuation;
    private String lastEnglishPunctuation;
    private boolean lastWasPunctuation = false;
    private int emojiCategory = 0;
    private long inputViewShownAt = 0L;
    private android.content.Context uiContext;
    private boolean toolbarMode = false;
    private app.msime.android.keyboard.PreeditChip preeditChip;

    private int inputMode = MsimeEngine.MODE_CHINESE;
    private int keyboardType = SettingsStore.KEYBOARD_26;
    private boolean symbolPanelOpen = false;
    private boolean shiftOnce = false;
    private boolean passwordField = false;
    private String panelKind = "";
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
                if (text != null && text.length() > 0) clipboard.add(text.toString());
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
        rootView = (LinearLayout) LayoutInflater.from(uiContext).inflate(R.layout.ime_input, null);
        // Transparent IME window: the panel paints its own background, and the
        // preedit tab row above it must let the app show through (otherwise the
        // theme's windowBackground shows as a full-width strip). The decor may
        // not be attached yet while onCreateInputView runs, so apply it now and
        // again once the view is attached / the window is shown.
        makeWindowTransparent();
        rootView.post(this::makeWindowTransparent);
        preeditChip = rootView.findViewById(R.id.preedit_chip);
        // Gboard docks the panel edge-to-edge; pad the bottom by the navigation
        // bar inset (gesture pill area) like Gboard does.
        rootView.setOnApplyWindowInsetsListener((v, insets) -> {
            // Gboard adds ~12dp of bottom padding inside the IME window.
            v.setPadding(0, 0, 0, dp(12));
            return insets;
        });
        toolbar = rootView.findViewById(R.id.toolbar);
        buildToolbar();
        candidateView = rootView.findViewById(R.id.candidate_view);
        keyboardView = rootView.findViewById(R.id.keyboard_view);
        panelContainer = rootView.findViewById(R.id.panel_container);
        panelView = new PanelView(uiContext);
        panelContainer.addView(panelView, new android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT));
        panelContainer.setVisibility(View.GONE);
        candidateView.setListener(this);
        keyboardView.setListener(this);
        panelView.setListener(this);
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
        toolbarMode = false;
        makeWindowTransparent();
        if (engineReady) applySettings();
        if (engine != null) engine.clear();
        hidePanel();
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
        // Start in the configured mode; keep Chinese for password fields.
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
        applyMode();
        if (keyboardView != null) keyboardView.refreshColors();
        if (candidateView != null) candidateView.refreshColors();
        if (preeditChip != null) preeditChip.refreshColors();
        if (panelView != null) panelView.refreshColors();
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
        android.content.Context ctx = uiContext != null ? uiContext : this;
        int iconColor = androidx.core.content.ContextCompat.getColor(ctx, R.color.kb_icon);
        int padH = dp(11);
        toolbar.setPadding(padH, 0, padH, 0);
        // Gboard toolbar: 5 icons evenly spaced (grid / settings / translate /
        // clipboard / emoji), 24dp icons, centres 22.7dp from each edge.
        addToolbarIcon(R.drawable.ic_grid_4, iconColor, v -> showOverflowMenu(v));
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
        android.content.Context ctx = uiContext != null ? uiContext : this;
        View space = new View(ctx);
        toolbar.addView(space, new LinearLayout.LayoutParams(0, 1, 1f));
    }

    private void addToolbarIcon(int drawableRes, int tint, android.view.View.OnClickListener onClick) {
        android.content.Context ctx = uiContext != null ? uiContext : this;
        android.widget.ImageButton button = new android.widget.ImageButton(ctx);
        button.setImageResource(drawableRes);
        button.setColorFilter(tint);
        button.setScaleType(android.widget.ImageView.ScaleType.CENTER_INSIDE);
        button.setBackgroundResource(android.R.drawable.list_selector_background);
        button.setPadding(0, 0, 0, 0);
        button.setOnClickListener(onClick);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(24), dp(24));
        button.setLayoutParams(params);
        toolbar.addView(button);
    }

    private void showOverflowMenu(android.view.View anchor) {
        android.widget.PopupMenu popup = new android.widget.PopupMenu(this, anchor);
        boolean chinesePunct = settings.getBool("opt_chinese_punctuation", true);
        boolean fullWidth = settings.getBool("opt_full_width", false);
        boolean traditional = settings.getBool("opt_traditional", false);
        popup.getMenu().add(0, 1, 0, chinesePunct ? "切换为英文标点" : "切换为中文标点");
        popup.getMenu().add(0, 2, 1, fullWidth ? "切换为半角" : "切换为全角");
        popup.getMenu().add(0, 3, 2, traditional ? "切换为简体输出" : "切换为繁体输出");
        popup.getMenu().add(0, 4, 3, "符号面板");
        popup.getMenu().add(0, 5, 4, "快捷短语");
        popup.getMenu().add(0, 6, 5, "用户词库");
        popup.getMenu().add(0, 7, 6, "设置");
        popup.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case 1: onToolbarAction("punct"); return true;
                case 2: onToolbarAction("width"); return true;
                case 3: onToolbarAction("trad"); return true;
                case 4: openSymbolPanel(); return true;
                case 5: openSettings(); return true;
                case 6: startActivity(new Intent(this, app.msime.android.dictionary.DictionaryActivity.class)); return true;
                case 7: openSettings(); return true;
                default: return false;
            }
        });
        popup.show();
    }

    private void openHome() {
        Intent intent = new Intent(this, app.msime.android.home.HomeActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(intent);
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
        symbolPanelOpen = false;
        if (keyboardView != null) {
            EditorInfo info = getCurrentInputEditorInfo();
            int action = info == null ? 0 : info.imeOptions & EditorInfo.IME_MASK_ACTION;
            keyboardView.setEnterIsSearch(action == EditorInfo.IME_ACTION_SEARCH
                    || action == EditorInfo.IME_ACTION_GO
                    || (info != null && (info.inputType & android.text.InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT) != 0));
        }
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
            // Dictionary still loading: only allow non-composition keys.
            if (key.code == null || !(key.code.equals("lang") || key.code.equals("settings"))) return;
        }
        String code = key.code;
        if (action == KeyboardLayouts.ACTION_LONG_PRESS) {
            handleLongPress(key);
            return;
        }
        if (code.startsWith("letter:")) {
            settings.recordKey();
            toolbarMode = false;
            char ch = code.charAt(7);
            if (shiftOnce) {
                ch = Character.toUpperCase(ch);
                shiftOnce = false;
                keyboardView.setShiftActive(false);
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
                // Nine-key swipe up: input the digit literally.
                commitText(String.valueOf(digit));
                return;
            }
            if (digit == '1') {
                commitText(engine.punctuation(','));
                return;
            }
            toolbarMode = false;
            engine.inputDigit(digit);
            updateView();
            return;
        }
        if (code.startsWith("punct:")) {
            handlePunctuation(code.charAt(6));
            return;
        }
        if (code.startsWith("zhuyin:")) {
            toolbarMode = false;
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
                handleSpace();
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
                closeSymbolPanel();
                break;
            case "symbols_prev":
                // Swipe left on symbol grid: previous page is handled by group.
                break;
            default:
                break;
        }
    }

    private void handleLongPress(KeyboardLayouts.Key key) {
        String code = key.code;
        if ("delete".equals(code)) {
            if (engine.composing()) {
                engine.clear();
                updateView();
            } else {
                InputConnection ic = getCurrentInputConnection();
                if (ic != null) {
                    for (int i = 0; i < 8; i++) ic.deleteSurroundingText(1, 0);
                }
            }
        } else if (code.startsWith("nine:1")) {
            openSymbolPanel();
        } else if ("punct:,".equals(code)) {
            openEmojiPanel();
        } else if ("space".equals(code)) {
            // Long press space: commit top candidate literally (raw).
            if (engine.composing()) {
                commitText(engine.commitRaw());
                updateView();
            }
        } else if (code.startsWith("letter:")) {
            // Long press a letter key: commit its uppercase form.
            commitText(code.substring(7).toUpperCase());
        }
    }

    private void handlePunctuation(char ascii) {
        String text = engine.punctuation(ascii);
        String closing = engine.closingPair(ascii);
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        if (!closing.isEmpty()) {
            // Paired punctuation: insert both and move the caret between them.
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
        // Smart punctuation: space after a Chinese punctuation converts it to
        // the English form (e.g. "，" -> ", ") and consumes the space.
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
            }
            return;
        }
        if (engine.composing()) {
            engine.backspace();
            updateView();
        } else {
            InputConnection ic = getCurrentInputConnection();
            if (ic != null) {
                ic.deleteSurroundingText(1, 0);
            }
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
    }

    @Override
    public void onCandidateLongPress(int index, String text) {
        new AlertDialog.Builder(this)
                .setTitle(text)
                .setItems(new String[]{"置顶该候选", "从用户词库删除", "取消"}, (dialog, which) -> {
                    if (which == 0) {
                        boolean pinned = engine.pinCandidate(text);
                        if (!pinned) {
                            Toast.makeText(this, "当前候选无法置顶", Toast.LENGTH_SHORT).show();
                        } else {
                            Toast.makeText(this, "已置顶：" + text, Toast.LENGTH_SHORT).show();
                        }
                        updateView();
                    } else if (which == 1) {
                        boolean removed = engine.deleteCandidate(text);
                        if (!removed) {
                            Toast.makeText(this, "仅能删除用户词库中的词", Toast.LENGTH_SHORT).show();
                        }
                        updateView();
                    }
                })
                .show();
    }

    @Override
    public void onExpand() {
        // Gboard-style chevron: swap the single top row to the toolbar icons.
        toolbarMode = true;
        updateView();
    }

    // ------------------------------------------------------------------
    // Panels
    // ------------------------------------------------------------------

    private void showPanel(String title, List<String> entries, List<String> notes) {
        if (panelContainer == null) return;
        panelKind = title;
        panelView.setContent(title, entries, notes);
        panelContainer.setVisibility(View.VISIBLE);
        keyboardView.setVisibility(View.GONE);
        candidateView.setVisibility(View.GONE);
    }

    private void hidePanel() {
        if (panelContainer == null) return;
        panelKind = "";
        panelContainer.setVisibility(View.GONE);
        keyboardView.setVisibility(View.VISIBLE);
        candidateView.setVisibility(View.VISIBLE);
        symbolPanelOpen = false;
    }

    private void openSymbolPanel() {
        if (keyboardView == null) return;
        symbolPanelOpen = true;
        List<String> names = new ArrayList<>();
        for (int i = 0; i < engine.symbolGroupCount(); i++) names.add(engine.symbolGroupName(i));
        names.add("返回");
        List<String> symbols = new ArrayList<>();
        for (int i = 0; i < engine.symbolGroupCount(); i++) {
            for (String item : engine.symbolGroupItems(i)) symbols.add(item);
        }
        panelContainer.setVisibility(View.GONE);
        keyboardView.setVisibility(View.VISIBLE);
        candidateView.setVisibility(View.VISIBLE);
        List<String> first = new ArrayList<>();
        for (String item : engine.symbolGroupItems(0)) first.add(item);
        keyboardView.setSymbolGroups(names, first);
    }

    private void closeSymbolPanel() {
        symbolPanelOpen = false;
        applyKeyboardLayout();
    }

    private void openEmojiPanel() {
        int categories = engine.emojiCategoryCount();
        if (categories <= 0) {
            openSymbolPanel();
            return;
        }
        List<String> tabs = new ArrayList<>();
        for (int i = 0; i < categories; i++) tabs.add(engine.emojiCategoryName(i));
        emojiCategory = Math.min(emojiCategory, categories - 1);
        showPanel("表情", emojiCategoryItems(emojiCategory), null);
        panelView.setTabs(tabs, emojiCategory);
    }

    private List<String> emojiCategoryItems(int category) {
        List<String> items = new ArrayList<>();
        for (String entry : engine.queryEmojiCategory(category, 300)) {
            String[] parts = entry.split("\u001f", -1);
            items.add(parts[0]);
        }
        return items;
    }

    private void openClipboardPanel() {
        List<String> entries = clipboard.entries();
        if (entries.isEmpty()) {
            Toast.makeText(this, "剪贴板历史为空", Toast.LENGTH_SHORT).show();
            return;
        }
        showPanel("剪贴板", entries, null);
    }

    @Override
    public void onItemTap(int index, String text) {
        commitText(text);
        if (panelContainer != null && panelContainer.getVisibility() == View.VISIBLE) {
            // Keep clipboard/emoji panel open for repeated picks.
        }
    }

    @Override
    public void onItemLongPress(int index, String text) {
        if (!"剪贴板".equals(panelKind)) return;
        new AlertDialog.Builder(this)
                .setTitle(text.length() > 20 ? text.substring(0, 20) + "…" : text)
                .setItems(new String[]{"删除", "取消"}, (dialog, which) -> {
                    if (which == 0) {
                        clipboard.remove(text);
                        if (panelContainer.getVisibility() == View.VISIBLE) openClipboardPanel();
                    }
                })
                .show();
    }

    @Override
    public void onClose() {
        hidePanel();
        updateView();
    }

    @Override
    public void onTabSelected(int index) {
        if ("表情".equals(panelKind)) {
            emojiCategory = index;
            List<String> tabs = new ArrayList<>();
            for (int i = 0; i < engine.emojiCategoryCount(); i++) tabs.add(engine.emojiCategoryName(i));
            panelView.setContent("表情", emojiCategoryItems(index), null);
            panelView.setTabs(tabs, index);
        }
    }

    // ------------------------------------------------------------------
    // Symbol layout callbacks
    // ------------------------------------------------------------------

    @Override
    public void onSymbolTap(String symbol) {
        commitText(symbol);
    }

    @Override
    public void onSymbolGroupSelected(int group) {
        int realGroups = engine.symbolGroupCount();
        if (group >= realGroups) {
            closeSymbolPanel();
            return;
        }
        List<String> names = new ArrayList<>();
        for (int i = 0; i < realGroups; i++) names.add(engine.symbolGroupName(i));
        names.add("返回");
        List<String> symbols = new ArrayList<>();
        for (String item : engine.symbolGroupItems(group)) symbols.add(item);
        keyboardView.setSymbolGroups(names, symbols);
        keyboardView.setSymbolGroup(group);
    }

    @Override
    public void onHeightChanged() {
        // KeyboardView measured itself; nothing extra needed.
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
        if (engine.composing()) {
            if (ic != null) ic.setComposingText(preedit, 1);
        } else {
            if (ic != null) ic.finishComposingText();
        }
        // Gboard-style single top row: candidates while composing, toolbar
        // icons when idle (or when the chevron switched to the toolbar).
        boolean composing = engine.composing();
        if (preeditChip != null) {
            int wanted = (composing && !toolbarMode) ? View.VISIBLE : View.GONE;
            if (preeditChip.getVisibility() != wanted) {
                preeditChip.setVisibility(wanted);
                // Recompute IME insets so the app resizes to the panel top and
                // draws behind the floating preedit tab row.
                if (rootView != null) rootView.post(this::updateInputViewShown);
            }
            if (wanted == View.VISIBLE) preeditChip.setText(preedit);
        }
        if (keyboardView != null) {
            keyboardView.setComposingChinese(composing && inputMode == MsimeEngine.MODE_CHINESE);
        }
        boolean showToolbar = !composing || toolbarMode;
        if (toolbar != null) toolbar.setVisibility(showToolbar ? View.VISIBLE : View.GONE);
        candidateView.setVisibility(showToolbar ? View.GONE : View.VISIBLE);
        if (!showToolbar) {
            candidateView.setCandidates(preedit, engine.candidates());
        }
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            if (panelContainer != null && panelContainer.getVisibility() == View.VISIBLE) {
                hidePanel();
                updateView();
                return true;
            }
            if (symbolPanelOpen) {
                closeSymbolPanel();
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

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        return super.onKeyUp(keyCode, event);
    }
}
