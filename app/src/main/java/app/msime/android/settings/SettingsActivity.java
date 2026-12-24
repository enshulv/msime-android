/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 * Settings sections adapted from fcitx5-android ui/main/settings/behavior/*.
 */
package app.msime.android.settings;

import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import app.msime.android.R;
import app.msime.android.dictionary.DictionaryActivity;
import app.msime.android.theme.ThemeManager;
import app.msime.android.theme.Ui;

/** Gboard-style compact Material You settings screen. */
public class SettingsActivity extends AppCompatActivity {

    private SettingsStore settings;
    private LinearLayout content;

    private static final String[] KEYBOARD_NAMES = {"26键", "九宫格", "14键", "18键"};
    private static final int[] KEYBOARD_VALUES = {
            SettingsStore.KEYBOARD_26, SettingsStore.KEYBOARD_9,
            SettingsStore.KEYBOARD_14, SettingsStore.KEYBOARD_18};
    private static final String[] SCHEME_NAMES = {"全拼", "双拼", "五笔", "注音"};
    private static final String[] SHUANGPIN_NAMES = {
            "小鹤双拼", "自然码双拼", "首道双拼", "微软双拼", "搜狗双拼",
            "紫光双拼", "智能ABC双拼", "国标双拼", "拼音加加双拼"};
    private static final String[] WUBI_NAMES = {"五笔 86", "五笔 98", "新世纪五笔"};
    private static final String[] HELPCODE_NAMES = {
            "关闭", "自然码", "小鹤", "蓝天小雨点", "首右 2.0", "首右 Plus", "拼音加加"};
    private static final String[] FUZZY_NAMES = {
            "z / zh", "c / ch", "s / sh", "n / l", "f / h", "r / l",
            "an / ang", "en / eng", "in / ing", "ian / iang", "uan / uang"};

    private TextView statsView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        ThemeManager.applyToActivity(this);
        super.onCreate(savedInstanceState);
        settings = new SettingsStore(this);
        setContentView(R.layout.activity_settings);
        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setNavigationIcon(androidx.appcompat.R.drawable.abc_ic_ab_back_material);
        toolbar.setNavigationOnClickListener(v -> finish());
        content = findViewById(R.id.settings_content);
        buildUi();
    }

    private void buildUi() {
        // ----- 键盘布局 -----
        content.addView(Ui.sectionHeader(this, "键盘布局"));
        MaterialCardView layoutCard = Ui.card(this);
        MaterialButtonToggleGroup layoutGroup = toggleGroup();
        for (int i = 0; i < KEYBOARD_NAMES.length; i++) addToggle(layoutGroup, KEYBOARD_NAMES[i], i);
        layoutGroup.check(indexOf(KEYBOARD_VALUES, settings.keyboardType()));
        layoutGroup.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (!isChecked) return;
            int index = group.indexOfChild(group.findViewById(checkedId));
            if (index >= 0) settings.setKeyboardType(KEYBOARD_VALUES[index]);
        });
        ((LinearLayout) layoutCard.getChildAt(0)).addView(layoutGroup);
        content.addView(layoutCard);

        // ----- 输入方案 -----
        content.addView(Ui.sectionHeader(this, "输入方案（26 键）"));
        MaterialCardView schemeCard = Ui.card(this);
        LinearLayout schemeInner = (LinearLayout) schemeCard.getChildAt(0);
        MaterialButtonToggleGroup schemeGroup = toggleGroup();
        for (int i = 0; i < SCHEME_NAMES.length; i++) addToggle(schemeGroup, SCHEME_NAMES[i], i);
        schemeGroup.check(Math.min(settings.chineseScheme(), SCHEME_NAMES.length - 1));
        schemeGroup.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (!isChecked) return;
            int index = group.indexOfChild(group.findViewById(checkedId));
            if (index >= 0) settings.setChineseScheme(index);
        });
        schemeInner.addView(schemeGroup);
        LinearLayout.LayoutParams groupLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        groupLp.topMargin = Ui.dp(this, 2);
        groupLp.bottomMargin = Ui.dp(this, 6);
        schemeGroup.setLayoutParams(groupLp);

        final TextView[] spValue = new TextView[1];
        spValue[0] = Ui.valueRow(schemeInner, this, "双拼方案",
                SHUANGPIN_NAMES[Math.min(settings.shuangpinScheme(), SHUANGPIN_NAMES.length - 1)],
                () -> pick("双拼方案", SHUANGPIN_NAMES, settings.shuangpinScheme(), which -> {
                    settings.setShuangpinScheme(which);
                    spValue[0].setText(SHUANGPIN_NAMES[which]);
                }));

        int wubiIndex = Math.min(settings.getInt(SettingsStore.K_WUBI_VERSION, 0), WUBI_NAMES.length - 1);
        final TextView[] wubiValue = new TextView[1];
        wubiValue[0] = Ui.valueRow(schemeInner, this, "五笔版本", WUBI_NAMES[wubiIndex],
                () -> pick("五笔版本", WUBI_NAMES, settings.getInt(SettingsStore.K_WUBI_VERSION, 0), which -> {
                    settings.setInt(SettingsStore.K_WUBI_VERSION, which);
                    wubiValue[0].setText(WUBI_NAMES[which]);
                }));

        int helpIndex = Math.min(settings.getInt(SettingsStore.K_HELPCODE_SCHEME, 0), HELPCODE_NAMES.length - 1);
        final TextView[] helpcodeValue = new TextView[1];
        helpcodeValue[0] = Ui.valueRow(schemeInner, this, "辅助码", HELPCODE_NAMES[helpIndex],
                () -> pick("辅助码方案", HELPCODE_NAMES, settings.getInt(SettingsStore.K_HELPCODE_SCHEME, 0), which -> {
                    settings.setInt(SettingsStore.K_HELPCODE_SCHEME, which);
                    helpcodeValue[0].setText(HELPCODE_NAMES[which]);
                }));
        content.addView(schemeCard);

        // ----- 主题 -----
        content.addView(Ui.sectionHeader(this, "主题"));
        MaterialCardView themeCard = Ui.card(this);
        LinearLayout themeInner = (LinearLayout) themeCard.getChildAt(0);
        themeInner.addView(Ui.switchRow(this, "跟随系统取色", "根据系统壁纸动态取色（Material You）",
                ThemeManager.isAuto(this), checked -> {
                    ThemeManager.setAuto(this, checked);
                    recreate();
                }));
        LinearLayout swatches = new LinearLayout(this);
        swatches.setOrientation(LinearLayout.HORIZONTAL);
        swatches.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 4));
        int currentSeed = ThemeManager.manualSeed(this);
        boolean auto = ThemeManager.isAuto(this);
        for (int i = 0; i < ThemeManager.PRESET_COLORS.length; i++) {
            final int color = ThemeManager.PRESET_COLORS[i];
            FrameLayout holder = new FrameLayout(this);
            View dot = new View(this);
            GradientDrawable shape = new GradientDrawable();
            shape.setShape(GradientDrawable.OVAL);
            shape.setColor(color);
            if (!auto && color == currentSeed) {
                shape.setStroke(Ui.dp(this, 2), Ui.attrColor(this,
                        com.google.android.material.R.attr.colorOnSurface, 0xFF191D18));
            }
            dot.setBackground(shape);
            int size = Ui.dp(this, 26);
            FrameLayout.LayoutParams dlp = new FrameLayout.LayoutParams(size, size);
            dlp.gravity = Gravity.CENTER;
            holder.addView(dot, dlp);
            int touch = Ui.dp(this, 40);
            LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(touch, touch);
            holder.setLayoutParams(hlp);
            holder.setContentDescription(ThemeManager.PRESET_NAMES[i]);
            holder.setOnClickListener(v -> {
                ThemeManager.setManualSeed(this, color);
                ThemeManager.setAuto(this, false);
                recreate();
            });
            swatches.addView(holder);
        }
        themeInner.addView(swatches);

        final TextView[] kbThemeValue = new TextView[1];
        kbThemeValue[0] = Ui.valueRow(themeInner, this, "键盘主题",
                ThemeManager.KEYBOARD_THEME_NAMES[ThemeManager.keyboardThemeIndex(this)],
                () -> pick("键盘主题", ThemeManager.KEYBOARD_THEME_NAMES,
                        ThemeManager.keyboardThemeIndex(this), which -> {
                            ThemeManager.setKeyboardTheme(this, ThemeManager.KEYBOARD_THEME_IDS[which]);
                            kbThemeValue[0].setText(ThemeManager.KEYBOARD_THEME_NAMES[which]);
                        }));
        themeInner.addView(Ui.switchRow(this, "按键边框", "为按键绘制边框 / 阴影（fcitx5 风格）",
                ThemeManager.keyBorder(this), checked -> ThemeManager.setKeyBorder(this, checked)));
        themeInner.addView(Ui.switchRow(this, "描边样式", "使用描边而非阴影",
                ThemeManager.keyBorderStroke(this), checked -> ThemeManager.setKeyBorderStroke(this, checked)));

        final String[] radiusLabels = {"0 dp", "2 dp", "4 dp", "6 dp", "8 dp", "12 dp", "16 dp"};
        final int[] radiusValues = {0, 2, 4, 6, 8, 12, 16};
        final TextView[] radiusValue = new TextView[1];
        radiusValue[0] = Ui.valueRow(themeInner, this, "按键圆角",
                radiusLabels[indexOf(radiusValues, ThemeManager.keyRadiusDp(this))],
                () -> pick("按键圆角", radiusLabels, indexOf(radiusValues, ThemeManager.keyRadiusDp(this)), which -> {
                    ThemeManager.setKeyRadiusDp(this, radiusValues[which]);
                    radiusValue[0].setText(radiusLabels[which]);
                }));

        final String[] marginLabels = {"0 dp", "2 dp", "4 dp", "6 dp"};
        final int[] marginValues = {0, 2, 4, 6};
        final TextView[] hMarginValue = new TextView[1];
        hMarginValue[0] = Ui.valueRow(themeInner, this, "按键横向间距",
                marginLabels[indexOf(marginValues, ThemeManager.keyHMarginDp(this))],
                () -> pick("按键横向间距", marginLabels, indexOf(marginValues, ThemeManager.keyHMarginDp(this)), which -> {
                    ThemeManager.setKeyHMarginDp(this, marginValues[which]);
                    hMarginValue[0].setText(marginLabels[which]);
                }));
        final TextView[] vMarginValue = new TextView[1];
        vMarginValue[0] = Ui.valueRow(themeInner, this, "按键纵向间距",
                marginLabels[indexOf(marginValues, ThemeManager.keyVMarginDp(this))],
                () -> pick("按键纵向间距", marginLabels, indexOf(marginValues, ThemeManager.keyVMarginDp(this)), which -> {
                    ThemeManager.setKeyVMarginDp(this, marginValues[which]);
                    vMarginValue[0].setText(marginLabels[which]);
                }));
        content.addView(themeCard);

        // ----- 键盘与交互 -----
        content.addView(Ui.sectionHeader(this, "键盘与交互"));
        MaterialCardView interactionCard = Ui.card(this);
        LinearLayout interactionInner = (LinearLayout) interactionCard.getChildAt(0);
        addSwitch(interactionInner, "按键气泡", "按下时在按键上方显示预览（fcitx5 风格）",
                SettingsStore.K_POPUP_ON_KEY_PRESS, true);
        final String[] feedbackNames = {"跟随系统", "开启", "关闭"};
        final TextView[] hapticValue = new TextView[1];
        hapticValue[0] = Ui.valueRow(interactionInner, this, "按键震动",
                feedbackNames[Math.min(settings.hapticMode(), 2)],
                () -> pick("按键震动", feedbackNames, settings.hapticMode(), which -> {
                    settings.setInt(SettingsStore.K_HAPTIC_MODE, which);
                    hapticValue[0].setText(feedbackNames[which]);
                }));
        final TextView[] soundValue = new TextView[1];
        soundValue[0] = Ui.valueRow(interactionInner, this, "按键音效",
                feedbackNames[Math.min(settings.soundMode(), 2)],
                () -> pick("按键音效", feedbackNames, settings.soundMode(), which -> {
                    settings.setInt(SettingsStore.K_SOUND_MODE, which);
                    soundValue[0].setText(feedbackNames[which]);
                }));
        final String[] delayLabels = {"150 ms", "250 ms", "300 ms", "450 ms", "600 ms"};
        final int[] delayValues = {150, 250, 300, 450, 600};
        final TextView[] delayValue = new TextView[1];
        delayValue[0] = Ui.valueRow(interactionInner, this, "长按延迟",
                delayLabels[indexOf(delayValues, settings.longPressDelay())],
                () -> pick("长按延迟", delayLabels, indexOf(delayValues, settings.longPressDelay()), which -> {
                    settings.setInt(SettingsStore.K_LONG_PRESS_DELAY, delayValues[which]);
                    delayValue[0].setText(delayLabels[which]);
                }));
        final String[] swipeNames = {"关闭", "向下滑动", "向上滑动"};
        final TextView[] swipeValue = new TextView[1];
        swipeValue[0] = Ui.valueRow(interactionInner, this, "字母键滑动符号",
                swipeNames[Math.min(settings.swipeSymbolDirection(), 2)],
                () -> pick("字母键滑动符号", swipeNames, settings.swipeSymbolDirection(), which -> {
                    settings.setInt(SettingsStore.K_SWIPE_SYMBOL_DIRECTION, which);
                    swipeValue[0].setText(swipeNames[which]);
                }));
        addSwitch(interactionInner, "空格滑动移动光标", "组字时左右翻页，空闲时移动光标",
                SettingsStore.K_SPACE_SWIPE_CURSOR, true);
        addSwitch(interactionInner, "大写锁定保持", "Shift 切换大写后保持，不自动复位",
                SettingsStore.K_KEEP_UPPERCASE, false);
        final String[] heightLabels = {"自动", "30%", "35%", "40%", "45%", "50%"};
        final int[] heightValues = {0, 30, 35, 40, 45, 50};
        final TextView[] heightValue = new TextView[1];
        heightValue[0] = Ui.valueRow(interactionInner, this, "键盘高度",
                heightLabels[indexOf(heightValues, ThemeManager.keyboardHeightPercent(this))],
                () -> pick("键盘高度", heightLabels,
                        indexOf(heightValues, ThemeManager.keyboardHeightPercent(this)), which -> {
                            ThemeManager.setKeyboardHeightPercent(this, heightValues[which]);
                            heightValue[0].setText(heightLabels[which]);
                        }));
        final String[] columnLabels = {"3 列", "4 列", "5 列", "6 列"};
        final int[] columnValues = {3, 4, 5, 6};
        final TextView[] columnValue = new TextView[1];
        columnValue[0] = Ui.valueRow(interactionInner, this, "展开候选列数",
                columnLabels[indexOf(columnValues, settings.expandedGridColumns())],
                () -> pick("展开候选列数", columnLabels,
                        indexOf(columnValues, settings.expandedGridColumns()), which -> {
                            settings.setInt(SettingsStore.K_EXPANDED_GRID_COLUMNS, columnValues[which]);
                            columnValue[0].setText(columnLabels[which]);
                        }));
        content.addView(interactionCard);

        // ----- 模糊音 -----
        content.addView(Ui.sectionHeader(this, "模糊音"));
        MaterialCardView fuzzyCard = Ui.card(this);
        ChipGroup chipGroup = new ChipGroup(this);
        chipGroup.setChipSpacingHorizontal(Ui.dp(this, 6));
        chipGroup.setChipSpacingVertical(Ui.dp(this, 2));
        int rules = settings.fuzzyRules();
        for (int i = 0; i < FUZZY_NAMES.length; i++) {
            final int bit = 1 << i;
            Chip chip = new Chip(this);
            chip.setText(FUZZY_NAMES[i]);
            chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            chip.setTypeface(Ui.regular(this));
            chip.setCheckable(true);
            chip.setChecked((rules & bit) != 0);
            chip.setOnCheckedChangeListener((buttonView, isChecked) -> {
                int current = settings.fuzzyRules();
                if (isChecked) current |= bit; else current &= ~bit;
                settings.setFuzzyRules(current);
            });
            chipGroup.addView(chip);
        }
        ((LinearLayout) fuzzyCard.getChildAt(0)).addView(chipGroup);
        content.addView(fuzzyCard);

        // ----- 输入选项 -----
        content.addView(Ui.sectionHeader(this, "输入选项"));
        MaterialCardView inputCard = Ui.card(this);
        LinearLayout inputInner = (LinearLayout) inputCard.getChildAt(0);
        addSwitch(inputInner, "简拼 / 混拼", "nh → 你好", "opt_jianpin", true);
        addSwitch(inputInner, "整句输入", null, "opt_sentence", true);
        addSwitch(inputInner, "长词前缀补全", null, "opt_prefix_completion", true);
        addSwitch(inputInner, "英文候选混输", null, "opt_english_mix", true);
        addSwitch(inputInner, "九键英文", null, "opt_nine_key_english", true);
        addSwitch(inputInner, "V 模式计算", "v1+2*3 → 7", "opt_v_mode", true);
        addSwitch(inputInner, "选词调频与用户词库", null, "opt_learning", true);
        addSwitch(inputInner, "大写开头原样输入", null, "opt_uppercase_literal", true);
        addSwitch(inputInner, "日语罗马音输入", null, "japanese_mode", false);
        addSwitch(inputInner, "显示候选注释", "在候选下方显示来源 / 辅助码等注释",
                SettingsStore.K_SHOW_CANDIDATE_COMMENT, true);
        content.addView(inputCard);

        // ----- 标点与转换 -----
        content.addView(Ui.sectionHeader(this, "标点与转换"));
        MaterialCardView punctCard = Ui.card(this);
        LinearLayout punctInner = (LinearLayout) punctCard.getChildAt(0);
        addSwitch(punctInner, "中文标点", null, "opt_chinese_punctuation", true);
        addSwitch(punctInner, "全角字符", null, "opt_full_width", false);
        addSwitch(punctInner, "繁体输出", null, "opt_traditional", false);
        addSwitch(punctInner, "成对标点补全", null, "opt_paired_punctuation", true);
        content.addView(punctCard);

        // ----- 候选混输 -----
        content.addView(Ui.sectionHeader(this, "候选混输"));
        MaterialCardView mixCard = Ui.card(this);
        LinearLayout mixInner = (LinearLayout) mixCard.getChildAt(0);
        addSwitch(mixInner, "Emoji", null, "opt_mixed_emoji", true);
        addSwitch(mixInner, "颜文字", null, "opt_mixed_kaomoji", true);
        addSwitch(mixInner, "日期时间", "rq / sj / xq", "opt_mixed_date_time", true);
        addSwitch(mixInner, "快捷短语", null, SettingsStore.K_QUICK_PHRASE_ENABLED, true);
        content.addView(mixCard);

        // ----- 剪贴板 -----
        content.addView(Ui.sectionHeader(this, "剪贴板"));
        MaterialCardView clipCard = Ui.card(this);
        LinearLayout clipInner = (LinearLayout) clipCard.getChildAt(0);
        clipInner.addView(Ui.switchRow(this, "记录剪贴板历史", null,
                settings.clipboardEnabled(), checked -> settings.setBool(SettingsStore.K_CLIPBOARD_ENABLED, checked)));
        final String[] clipLabels = {"50 条", "100 条", "200 条", "500 条", "1000 条"};
        final int[] clipValues = SettingsStore.CLIPBOARD_LIMITS;
        final TextView[] clipValue = new TextView[1];
        clipValue[0] = Ui.valueRow(clipInner, this, "历史容量",
                clipLabels[indexOf(clipValues, settings.clipboardLimit())],
                () -> pick("历史容量", clipLabels, indexOf(clipValues, settings.clipboardLimit()), which -> {
                    settings.setInt(SettingsStore.K_CLIPBOARD_LIMIT, clipValues[which]);
                    clipValue[0].setText(clipLabels[which]);
                }));
        content.addView(clipCard);

        // ----- 词库 -----
        content.addView(Ui.sectionHeader(this, "词库与快捷短语"));
        MaterialCardView dictCard = Ui.card(this);
        ((LinearLayout) dictCard.getChildAt(0)).addView(Ui.row(this, R.drawable.ic_clipboard,
                "管理用户词库与快捷短语", null, Ui.chevron(this),
                v -> startActivity(new Intent(this, DictionaryActivity.class))));
        content.addView(dictCard);

        // ----- 统计 -----
        content.addView(Ui.sectionHeader(this, "输入统计（仅本机）"));
        MaterialCardView statsCard = Ui.card(this);
        LinearLayout statsInner = (LinearLayout) statsCard.getChildAt(0);
        statsView = new TextView(this);
        statsView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        statsView.setTypeface(Ui.regular(this));
        statsView.setTextColor(Ui.attrColor(this, com.google.android.material.R.attr.colorOnSurfaceVariant, 0xFF414942));
        statsView.setLineSpacing(0, 1.25f);
        statsInner.addView(statsView);
        MaterialButton clearButton = Ui.button(this, "清空统计", true);
        clearButton.setOnClickListener(v -> {
            settings.clearStats();
            updateStats();
        });
        statsInner.addView(clearButton);
        updateStats();
        content.addView(statsCard);

        // ----- 关于 -----
        content.addView(Ui.sectionHeader(this, "关于"));
        MaterialCardView aboutCard = Ui.card(this);
        TextView about = new TextView(this);
        about.setText("水杉输入法（msime-android）\nC++ 原生输入引擎 · Android 壳\n"
                + "全拼 / 双拼 / 九宫格 / 14键 / 18键 / 五笔 / 注音 / 辅助码 / 模糊音 / 整句 / 用户词库 / 剪贴板 / Emoji");
        about.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        about.setTypeface(Ui.regular(this));
        about.setLineSpacing(0, 1.25f);
        about.setTextColor(Ui.attrColor(this, com.google.android.material.R.attr.colorOnSurfaceVariant, 0xFF414942));
        LinearLayout aboutInner = (LinearLayout) aboutCard.getChildAt(0);
        aboutInner.addView(about);
        MaterialButton licenseButton = Ui.button(this, "开源许可与致谢", true);
        licenseButton.setOnClickListener(v -> new MaterialAlertDialogBuilder(this)
                .setTitle("开源许可与致谢")
                .setMessage("水杉输入法（msime-android）\n"
                        + "本软件以 LGPL-2.1-or-later 发布。\n\n"
                        + "界面与交互参考/改编自 fcitx5-android（LGPL-2.1-or-later，"
                        + "Copyright 2021-2026 Fcitx5 for Android Contributors），"
                        + "仅使用其 Android 壳层设计，核心输入算法为本项目自有 C++ 引擎。\n\n"
                        + "核心算法移植自自有项目 msime 与 MSIME-Windows；"
                        + "剪贴板历史策略移植自 msime。\n\n"
                        + "字体：Noto Sans SC（SIL OFL 1.1）；图标：Material Icons（Apache-2.0）。"
                        + "\n完整许可见仓库 LICENSE / NOTICE.md。")
                .setPositiveButton("关闭", null)
                .show());
        aboutInner.addView(licenseButton);
        content.addView(aboutCard);
    }

    private interface PickCallback {
        void onPick(int which);
    }

    private void pick(String title, String[] items, int current, PickCallback callback) {
        new MaterialAlertDialogBuilder(this)
                .setTitle(title)
                .setSingleChoiceItems(items, current, (d, which) -> {
                    callback.onPick(which);
                    d.dismiss();
                })
                .show();
    }

    private void updateStats() {
        long minutes = settings.statMillis() / 60000;
        statsView.setText("输入字符：" + settings.statChars()
                + "  ·  按键次数：" + settings.statKeys()
                + "  ·  输入时长：" + minutes + " 分钟");
    }

    private MaterialButtonToggleGroup toggleGroup() {
        MaterialButtonToggleGroup group = new MaterialButtonToggleGroup(this);
        group.setSingleSelection(true);
        group.setSelectionRequired(true);
        return group;
    }

    private void addToggle(MaterialButtonToggleGroup group, String label, int id) {
        MaterialButton button = new MaterialButton(this, null,
                com.google.android.material.R.attr.materialButtonOutlinedStyle);
        button.setId(id);
        button.setText(label);
        button.setAllCaps(false);
        button.setTypeface(Ui.regular(this));
        button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        button.setMinWidth(0);
        button.setMinHeight(Ui.dp(this, 40));
        button.setInsetTop(Ui.dp(this, 2));
        button.setInsetBottom(Ui.dp(this, 2));
        button.setPadding(0, 0, 0, 0);
        MaterialButtonToggleGroup.LayoutParams params = new MaterialButtonToggleGroup.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        group.addView(button, params);
    }

    private void addSwitch(LinearLayout parent, String title, String subtitle, String key, boolean def) {
        parent.addView(Ui.switchRow(this, title, subtitle, settings.getBool(key, def),
                checked -> settings.setBool(key, checked)));
    }

    private int indexOf(int[] values, int target) {
        for (int i = 0; i < values.length; i++) {
            if (values[i] == target) return i;
        }
        return 0;
    }
}
