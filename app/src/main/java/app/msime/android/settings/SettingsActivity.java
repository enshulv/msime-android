package app.msime.android.settings;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

import app.msime.android.core.MsimeEngine;

/** Settings screen for the Android IME shell. */
public class SettingsActivity extends Activity {

    private SettingsStore settings;
    private LinearLayout content;

    private static final String[] KEYBOARD_NAMES = {"26键全拼", "九宫格 (9键)", "14键", "18键"};
    private static final int[] KEYBOARD_VALUES = {
            SettingsStore.KEYBOARD_26, SettingsStore.KEYBOARD_9,
            SettingsStore.KEYBOARD_14, SettingsStore.KEYBOARD_18};
    private static final String[] SHUANGPIN_NAMES = {
            "小鹤双拼", "自然码双拼", "首道双拼", "微软双拼", "搜狗双拼",
            "紫光双拼", "智能ABC双拼", "国标双拼", "拼音加加双拼"};
    private static final String[] FUZZY_NAMES = {
            "z / zh", "c / ch", "s / sh", "n / l", "f / h", "r / l",
            "an / ang", "en / eng", "in / ing", "ian / iang", "uan / uang"};

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        settings = new SettingsStore(this);
        ScrollView scroll = new ScrollView(this);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(16), dp(16), dp(32));
        content.setBackgroundColor(Color.rgb(246, 247, 249));
        scroll.addView(content);
        setContentView(scroll);
        setTitle("墨石输入法 设置");
        buildUi();
    }

    private void buildUi() {
        section("键盘布局");
        Spinner keyboardSpinner = spinner(KEYBOARD_NAMES, indexOf(KEYBOARD_VALUES, settings.keyboardType()));
        keyboardSpinner.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(android.widget.AdapterView<?> parent, android.view.View view,
                                       int position, long id) {
                settings.setKeyboardType(KEYBOARD_VALUES[position]);
                rebuildShuangpinVisibility();
            }
            @Override public void onNothingSelected(android.widget.AdapterView<?> parent) {}
        });

        section("26键中文方案");
        LinearLayout schemeRow = new LinearLayout(this);
        schemeRow.setOrientation(LinearLayout.HORIZONTAL);
        schemeRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView schemeLabel = new TextView(this);
        schemeLabel.setText("方案  ");
        schemeLabel.setTextColor(Color.rgb(31, 41, 55));
        schemeRow.addView(schemeLabel);
        Spinner schemeSpinner = new Spinner(this);
        List<String> schemes = new ArrayList<>();
        schemes.add("全拼");
        schemes.add("双拼");
        schemes.add("五笔86");
        schemes.add("注音 (大千)");
        ArrayAdapter<String> schemeAdapter = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item, schemes);
        schemeAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        schemeSpinner.setAdapter(schemeAdapter);
        schemeSpinner.setSelection(settings.chineseScheme());
        schemeSpinner.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(android.widget.AdapterView<?> parent, android.view.View view,
                                       int position, long id) {
                settings.setChineseScheme(position);
                rebuildShuangpinVisibility();
            }
            @Override public void onNothingSelected(android.widget.AdapterView<?> parent) {}
        });
        schemeRow.addView(schemeSpinner, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        content.addView(schemeRow);

        section("双拼方案");
        Spinner shuangpinSpinner = spinner(SHUANGPIN_NAMES, settings.shuangpinScheme());
        shuangpinSpinner.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(android.widget.AdapterView<?> parent, android.view.View view,
                                       int position, long id) {
                settings.setShuangpinScheme(position);
            }
            @Override public void onNothingSelected(android.widget.AdapterView<?> parent) {}
        });

        section("五笔版本");
        Spinner wubiSpinner = spinner(new String[]{"五笔86", "五笔98", "新世纪五笔"}, settings.getInt(SettingsStore.K_WUBI_VERSION, 0));
        wubiSpinner.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(android.widget.AdapterView<?> parent, android.view.View view,
                                       int position, long id) {
                settings.setInt(SettingsStore.K_WUBI_VERSION, position);
            }
            @Override public void onNothingSelected(android.widget.AdapterView<?> parent) {}
        });

        section("辅助码（全拼末尾大写字母，如 aE / aEK）");
        Spinner helpcodeSpinner = spinner(
                new String[]{"关闭", "自然码", "小鹤", "蓝天小雨点", "首右 2.0", "首右 Plus", "拼音加加"},
                settings.getInt(SettingsStore.K_HELPCODE_SCHEME, 0));
        helpcodeSpinner.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(android.widget.AdapterView<?> parent, android.view.View view,
                                       int position, long id) {
                settings.setInt(SettingsStore.K_HELPCODE_SCHEME, position);
            }
            @Override public void onNothingSelected(android.widget.AdapterView<?> parent) {}
        });

        section("模糊音");
        int rules = settings.fuzzyRules();
        for (int i = 0; i < FUZZY_NAMES.length; i++) {
            final int bit = 1 << i;
            CheckBox box = check(FUZZY_NAMES[i], (rules & bit) != 0);
            box.setOnCheckedChangeListener((buttonView, isChecked) -> {
                int current = settings.fuzzyRules();
                if (isChecked) current |= bit; else current &= ~bit;
                settings.setFuzzyRules(current);
            });
        }

        section("输入选项");
        addOption("简拼 / 混拼 (nh → 你好)", "opt_jianpin", true);
        addOption("整句输入", "opt_sentence", true);
        addOption("长词前缀补全", "opt_prefix_completion", true);
        addOption("英文候选混输", "opt_english_mix", true);
        addOption("九键英文", "opt_nine_key_english", true);
        addOption("V 模式计算 (v1+2*3)", "opt_v_mode", true);
        addOption("选词调频与用户词库", "opt_learning", true);
        addOption("大写开头原样输入", "opt_uppercase_literal", true);
        addOption("日语罗马音输入 (r 模式)", "japanese_mode", false);

        section("标点与转换");
        addOption("中文标点", "opt_chinese_punctuation", true);
        addOption("全角字符", "opt_full_width", false);
        addOption("繁体输出", "opt_traditional", false);
        addOption("成对标点补全", "opt_paired_punctuation", true);

        section("候选混输");
        addOption("Emoji", "opt_mixed_emoji", true);
        addOption("颜文字", "opt_mixed_kaomoji", true);
        addOption("日期时间 (rq / sj / xq)", "opt_mixed_date_time", true);
        addOption("快捷短语", SettingsStore.K_QUICK_PHRASE_ENABLED, true);

        section("剪贴板");
        CheckBox clipboardBox = check("记录剪贴板历史", settings.clipboardEnabled());
        clipboardBox.setOnCheckedChangeListener((buttonView, isChecked) ->
                settings.setBool(SettingsStore.K_CLIPBOARD_ENABLED, isChecked));

        section("词库与快捷短语");
        button("管理用户词库 / 快捷短语", v -> {
            Intent intent = new Intent(this, app.msime.android.dictionary.DictionaryActivity.class);
            startActivity(intent);
        });
        button("输入法启用说明", v -> {
            Intent intent = new Intent(this, app.msime.android.home.HomeActivity.class);
            startActivity(intent);
        });
        section("输入统计（仅本机）");
        TextView statsView = new TextView(this);
        statsView.setTextSize(14);
        statsView.setTextColor(Color.rgb(55, 65, 81));
        statsView.setPadding(dp(4), dp(6), dp(4), dp(6));
        statsView.setText(statsSummary());
        content.addView(statsView);
        button("清空统计", v -> {
            settings.clearStats();
            statsView.setText(statsSummary());
        });

        section("关于");
        TextView about = new TextView(this);
        about.setText("墨石输入法 Android (C++ 引擎版)\n全拼 / 双拼 / 九宫格 / 14键 / 18键 / 简拼 / 整句 / 模糊音 / 用户词库 / 剪贴板 / 符号 / Emoji");
        about.setTextColor(Color.rgb(107, 114, 128));
        about.setTextSize(13);
        content.addView(about);
    }

    private String statsSummary() {
        long ms = settings.statMillis();
        long minutes = ms / 60000;
        return "输入字符：" + settings.statChars() + "\n按键次数：" + settings.statKeys()
                + "\n输入时长：" + minutes + " 分钟";
    }

    private void rebuildShuangpinVisibility() {
        // Spinners always stay visible; no dynamic rebuild needed. Kept as a hook
        // so changes take effect on the next input view start.
    }

    private void section(String title) {
        TextView header = new TextView(this);
        header.setText(title);
        header.setTextSize(13);
        header.setTextColor(Color.rgb(37, 99, 235));
        header.setPadding(dp(4), dp(18), dp(4), dp(6));
        content.addView(header);
    }

    private Spinner spinner(String[] values, int selection) {
        Spinner spinner = new Spinner(this);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item, values);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
        spinner.setSelection(Math.max(0, Math.min(selection, values.length - 1)));
        content.addView(spinner, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return spinner;
    }

    private CheckBox check(String label, boolean checked) {
        CheckBox box = new CheckBox(this);
        box.setText(label);
        box.setTextColor(Color.rgb(31, 41, 55));
        box.setTextSize(15);
        box.setChecked(checked);
        box.setPadding(dp(4), dp(6), dp(4), dp(6));
        content.addView(box);
        return box;
    }

    private void addOption(String label, String key, boolean def) {
        boolean value = settings.getBool(key, def);
        CheckBox box = check(label, value);
        box.setOnCheckedChangeListener((buttonView, isChecked) -> settings.setBool(key, isChecked));
    }

    private void button(String label, android.view.View.OnClickListener listener) {
        TextView button = new TextView(this);
        button.setText(label);
        button.setTextColor(Color.rgb(37, 99, 235));
        button.setTextSize(15);
        button.setPadding(dp(4), dp(14), dp(4), dp(14));
        button.setOnClickListener(listener);
        content.addView(button);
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
