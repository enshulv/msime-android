package app.msime.android.settings;

import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;

import app.msime.android.R;
import app.msime.android.dictionary.DictionaryActivity;

/** Material 3 settings screen for the Android IME shell. */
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

    private TextView shuangpinValue;
    private TextView wubiValue;
    private TextView helpcodeValue;
    private TextView statsView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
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
        // ----- keyboard layout -----
        MaterialCardView layoutCard = card("键盘布局");
        MaterialButtonToggleGroup layoutGroup = toggleGroup();
        for (int i = 0; i < KEYBOARD_NAMES.length; i++) {
            addToggle(layoutGroup, KEYBOARD_NAMES[i], i);
        }
        layoutGroup.check(indexOf(KEYBOARD_VALUES, settings.keyboardType()));
        layoutGroup.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (!isChecked) return;
            int index = group.indexOfChild(group.findViewById(checkedId));
            if (index >= 0) settings.setKeyboardType(KEYBOARD_VALUES[index]);
        });
        cardContent(layoutCard).addView(layoutGroup);
        content.addView(layoutCard);

        // ----- chinese scheme -----
        MaterialCardView schemeCard = card("中文输入方案（26 键）");
        MaterialButtonToggleGroup schemeGroup = toggleGroup();
        for (int i = 0; i < SCHEME_NAMES.length; i++) {
            addToggle(schemeGroup, SCHEME_NAMES[i], i);
        }
        schemeGroup.check(Math.min(settings.chineseScheme(), SCHEME_NAMES.length - 1));
        schemeGroup.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (!isChecked) return;
            int index = group.indexOfChild(group.findViewById(checkedId));
            if (index >= 0) settings.setChineseScheme(index);
        });
        cardContent(schemeCard).addView(schemeGroup);

        shuangpinValue = addValueRow(schemeCard, "双拼方案", () -> {
            int current = settings.shuangpinScheme();
            new MaterialAlertDialogBuilder(this)
                    .setTitle("双拼方案")
                    .setSingleChoiceItems(SHUANGPIN_NAMES, current, (d, which) -> {
                        settings.setShuangpinScheme(which);
                        shuangpinValue.setText(SHUANGPIN_NAMES[which]);
                        d.dismiss();
                    })
                    .show();
        });
        shuangpinValue.setText(SHUANGPIN_NAMES[Math.min(settings.shuangpinScheme(), SHUANGPIN_NAMES.length - 1)]);

        wubiValue = addValueRow(schemeCard, "五笔版本", () -> {
            int current = settings.getInt(SettingsStore.K_WUBI_VERSION, 0);
            new MaterialAlertDialogBuilder(this)
                    .setTitle("五笔版本")
                    .setSingleChoiceItems(WUBI_NAMES, current, (d, which) -> {
                        settings.setInt(SettingsStore.K_WUBI_VERSION, which);
                        wubiValue.setText(WUBI_NAMES[which]);
                        d.dismiss();
                    })
                    .show();
        });
        wubiValue.setText(WUBI_NAMES[Math.min(settings.getInt(SettingsStore.K_WUBI_VERSION, 0),
                WUBI_NAMES.length - 1)]);

        helpcodeValue = addValueRow(schemeCard, "辅助码（全拼末尾大写字母）", () -> {
            int current = settings.getInt(SettingsStore.K_HELPCODE_SCHEME, 0);
            new MaterialAlertDialogBuilder(this)
                    .setTitle("辅助码方案")
                    .setSingleChoiceItems(HELPCODE_NAMES, current, (d, which) -> {
                        settings.setInt(SettingsStore.K_HELPCODE_SCHEME, which);
                        helpcodeValue.setText(HELPCODE_NAMES[which]);
                        d.dismiss();
                    })
                    .show();
        });
        helpcodeValue.setText(HELPCODE_NAMES[Math.min(settings.getInt(SettingsStore.K_HELPCODE_SCHEME, 0),
                HELPCODE_NAMES.length - 1)]);
        content.addView(schemeCard);

        // ----- fuzzy pinyin -----
        MaterialCardView fuzzyCard = card("模糊音");
        ChipGroup chipGroup = new ChipGroup(this);
        chipGroup.setChipSpacingHorizontal(dp(6));
        chipGroup.setChipSpacingVertical(dp(4));
        int rules = settings.fuzzyRules();
        for (int i = 0; i < FUZZY_NAMES.length; i++) {
            final int bit = 1 << i;
            Chip chip = new Chip(this);
            chip.setText(FUZZY_NAMES[i]);
            chip.setCheckable(true);
            chip.setChecked((rules & bit) != 0);
            chip.setOnCheckedChangeListener((buttonView, isChecked) -> {
                int current = settings.fuzzyRules();
                if (isChecked) current |= bit;
                else current &= ~bit;
                settings.setFuzzyRules(current);
            });
            chipGroup.addView(chip);
        }
        cardContent(fuzzyCard).addView(chipGroup);
        content.addView(fuzzyCard);

        // ----- input options -----
        MaterialCardView inputCard = card("输入选项");
        addSwitch(inputCard, "简拼 / 混拼（nh → 你好）", "opt_jianpin", true);
        addSwitch(inputCard, "整句输入", "opt_sentence", true);
        addSwitch(inputCard, "长词前缀补全", "opt_prefix_completion", true);
        addSwitch(inputCard, "英文候选混输", "opt_english_mix", true);
        addSwitch(inputCard, "九键英文", "opt_nine_key_english", true);
        addSwitch(inputCard, "V 模式计算（v1+2*3）", "opt_v_mode", true);
        addSwitch(inputCard, "选词调频与用户词库", "opt_learning", true);
        addSwitch(inputCard, "大写开头原样输入", "opt_uppercase_literal", true);
        addSwitch(inputCard, "日语罗马音输入", "japanese_mode", false);
        content.addView(inputCard);

        // ----- punctuation & conversion -----
        MaterialCardView punctCard = card("标点与转换");
        addSwitch(punctCard, "中文标点", "opt_chinese_punctuation", true);
        addSwitch(punctCard, "全角字符", "opt_full_width", false);
        addSwitch(punctCard, "繁体输出", "opt_traditional", false);
        addSwitch(punctCard, "成对标点补全", "opt_paired_punctuation", true);
        content.addView(punctCard);

        // ----- mixed candidates -----
        MaterialCardView mixCard = card("候选混输");
        addSwitch(mixCard, "Emoji", "opt_mixed_emoji", true);
        addSwitch(mixCard, "颜文字", "opt_mixed_kaomoji", true);
        addSwitch(mixCard, "日期时间（rq / sj / xq）", "opt_mixed_date_time", true);
        addSwitch(mixCard, "快捷短语", SettingsStore.K_QUICK_PHRASE_ENABLED, true);
        content.addView(mixCard);

        // ----- clipboard -----
        MaterialCardView clipCard = card("剪贴板");
        MaterialSwitch clipSwitch = switchRow("记录剪贴板历史");
        clipSwitch.setChecked(settings.clipboardEnabled());
        clipSwitch.setOnCheckedChangeListener((buttonView, isChecked) ->
                settings.setBool(SettingsStore.K_CLIPBOARD_ENABLED, isChecked));
        clipCard.addView(clipSwitch);
        content.addView(clipCard);

        // ----- dictionary -----
        MaterialCardView dictCard = card("词库与快捷短语");
        MaterialButton dictButton = new MaterialButton(this, null,
                com.google.android.material.R.attr.materialButtonOutlinedStyle);
        dictButton.setText("管理用户词库与快捷短语");
        dictButton.setOnClickListener(v -> startActivity(new Intent(this, DictionaryActivity.class)));
        cardContent(dictCard).addView(dictButton);
        content.addView(dictCard);

        // ----- statistics -----
        MaterialCardView statsCard = card("输入统计（仅本机）");
        statsView = new TextView(this);
        statsView.setTextSize(14);
        statsView.setTextColor(themeColor(com.google.android.material.R.attr.colorOnSurfaceVariant));
        statsView.setPadding(0, dp(4), 0, dp(8));
        cardContent(statsCard).addView(statsView);
        MaterialButton clearButton = new MaterialButton(this, null,
                com.google.android.material.R.attr.materialButtonOutlinedStyle);
        clearButton.setText("清空统计");
        clearButton.setOnClickListener(v -> {
            settings.clearStats();
            updateStats();
        });
        cardContent(statsCard).addView(clearButton);
        updateStats();
        content.addView(statsCard);

        // ----- about -----
        MaterialCardView aboutCard = card("关于");
        TextView about = new TextView(this);
        about.setText("水杉输入法（msime-android）\nC++ 原生输入引擎 · Android 壳\n"
                + "全拼 / 双拼 / 九宫格 / 14键 / 18键 / 五笔 / 注音 / 辅助码 / 模糊音 / 整句 / 用户词库 / 剪贴板 / Emoji");
        about.setTextSize(13);
        about.setLineSpacing(0, 1.25f);
        about.setTextColor(themeColor(com.google.android.material.R.attr.colorOnSurfaceVariant));
        cardContent(aboutCard).addView(about);
        content.addView(aboutCard);
    }

    private void updateStats() {
        long minutes = settings.statMillis() / 60000;
        statsView.setText("输入字符：" + settings.statChars()
                + "\n按键次数：" + settings.statKeys()
                + "\n输入时长：" + minutes + " 分钟");
    }

    // ----- Material helpers -----

    private MaterialCardView card(String title) {
        MaterialCardView card = new MaterialCardView(this, null,
                com.google.android.material.R.attr.cardViewStyle);
        // Use the filled card style with our theme's rounded shape.
        card.setCardBackgroundColor(themeColor(com.google.android.material.R.attr.colorSurfaceContainerLow));
        card.setRadius(dp(20));
        card.setCardElevation(0);
        card.setContentPadding(dp(16), dp(14), dp(16), dp(14));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = dp(12);
        card.setLayoutParams(params);

        LinearLayout inner = new LinearLayout(this);
        inner.setOrientation(LinearLayout.VERTICAL);
        TextView titleView = new TextView(this);
        titleView.setText(title);
        titleView.setTextSize(13);
        titleView.setTextColor(themeColor(com.google.android.material.R.attr.colorPrimary));
        titleView.setTypeface(null, android.graphics.Typeface.BOLD);
        titleView.setPadding(0, 0, 0, dp(8));
        inner.addView(titleView);
        card.addView(inner);
        card.setTag(inner);
        return card;
    }

    private LinearLayout cardContent(MaterialCardView card) {
        return (LinearLayout) card.getTag();
    }

    private MaterialButtonToggleGroup toggleGroup() {
        MaterialButtonToggleGroup group = new MaterialButtonToggleGroup(this);
        group.setSingleSelection(true);
        group.setSelectionRequired(true);
        group.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return group;
    }

    private void addToggle(MaterialButtonToggleGroup group, String label, int id) {
        MaterialButton button = new MaterialButton(this, null,
                com.google.android.material.R.attr.materialButtonOutlinedStyle);
        button.setId(id);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextSize(13);
        button.setMinWidth(0);
        button.setPadding(0, 0, 0, 0);
        MaterialButtonToggleGroup.LayoutParams params = new MaterialButtonToggleGroup.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        params.setMargins(0, 0, 0, 0);
        group.addView(button, params);
    }

    private TextView addValueRow(MaterialCardView card, String label, Runnable onClick) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(12), 0, dp(4));
        row.setClickable(true);
        row.setFocusable(true);

        TextView title = new TextView(this);
        title.setText(label);
        title.setTextSize(15);
        title.setTextColor(themeColor(com.google.android.material.R.attr.colorOnSurface));
        row.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView value = new TextView(this);
        value.setTextSize(14);
        value.setTextColor(themeColor(com.google.android.material.R.attr.colorPrimary));
        row.addView(value);

        row.setOnClickListener(v -> onClick.run());
        cardContent(card).addView(row);
        return value;
    }

    private MaterialSwitch switchRow(String label) {
        MaterialSwitch sw = new MaterialSwitch(this);
        sw.setText(label);
        sw.setTextSize(15);
        sw.setTextColor(themeColor(com.google.android.material.R.attr.colorOnSurface));
        sw.setPadding(0, dp(4), 0, dp(4));
        sw.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return sw;
    }

    private void addSwitch(MaterialCardView card, String label, String key, boolean def) {
        MaterialSwitch sw = switchRow(label);
        sw.setChecked(settings.getBool(key, def));
        sw.setOnCheckedChangeListener((buttonView, isChecked) -> settings.setBool(key, isChecked));
        cardContent(card).addView(sw);
    }

    private int themeColor(int attr) {
        android.util.TypedValue value = new android.util.TypedValue();
        getTheme().resolveAttribute(attr, value, true);
        return value.data;
    }

    private int indexOf(int[] values, int target) {
        for (int i = 0; i < values.length; i++) {
            if (values[i] == target) return i;
        }
        return 0;
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density);
    }
}
