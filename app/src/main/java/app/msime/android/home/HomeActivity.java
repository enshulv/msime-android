package app.msime.android.home;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import app.msime.android.settings.SettingsActivity;

/** Launcher / onboarding screen: enable the IME and open settings. */
public class HomeActivity extends Activity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ScrollView scroll = new ScrollView(this);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(24), dp(32), dp(24), dp(32));
        content.setBackgroundColor(Color.rgb(246, 247, 249));
        scroll.addView(content);
        setContentView(scroll);

        EditText testInput = new EditText(this);
        testInput.setHint("点这里试试输入法（墨石输入法键盘）");
        testInput.setTextSize(16);
        testInput.setSingleLine(false);
        testInput.setMinLines(2);
        content.addView(testInput, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView title = new TextView(this);
        title.setText("墨石输入法 · Android");
        title.setTextSize(24);
        title.setTextColor(Color.rgb(17, 24, 39));
        content.addView(title);

        TextView desc = new TextView(this);
        desc.setText("\nC++ 原生引擎：全拼 / 双拼 / 九宫格 / 14键 / 18键 / 简拼 / 整句 / 模糊音 / 用户词库 / 剪贴板 / 符号 / Emoji。\n\n"
                + "1. 点击「启用输入法」，在系统设置中勾选「墨石输入法」\n"
                + "2. 点击「选择输入法」，切换到墨石输入法\n"
                + "3. 在任意输入框中即可使用键盘\n");
        desc.setTextSize(15);
        desc.setTextColor(Color.rgb(55, 65, 81));
        content.addView(desc);

        Button enable = new Button(this);
        enable.setText("启用输入法");
        enable.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)));
        content.addView(enable, params());

        Button pick = new Button(this);
        pick.setText("选择输入法");
        pick.setOnClickListener(v -> {
            InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.showInputMethodPicker();
        });
        content.addView(pick, params());

        Button settings = new Button(this);
        settings.setText("打开设置");
        settings.setOnClickListener(v -> startActivity(new Intent(this, SettingsActivity.class)));
        content.addView(settings, params());

        Button dict = new Button(this);
        dict.setText("用户词库与快捷短语");
        dict.setOnClickListener(v -> startActivity(new Intent(this, app.msime.android.dictionary.DictionaryActivity.class)));
        content.addView(dict, params());

        TextView tip = new TextView(this);
        tip.setText("\n提示：九宫格支持上滑输入数字；26 键长按字母输入大写；候选长按可删除用户词；符号面板最后一页「返回」回到键盘。");
        tip.setTextSize(13);
        tip.setTextColor(Color.rgb(107, 114, 128));
        tip.setGravity(Gravity.START);
        content.addView(tip);
    }

    private LinearLayout.LayoutParams params() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density);
    }
}
