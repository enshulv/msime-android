package app.msime.android.home;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;
import android.view.inputmethod.InputMethodManager;
import android.widget.LinearLayout;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.appbar.MaterialToolbar;

import app.msime.android.R;
import app.msime.android.dictionary.DictionaryActivity;
import app.msime.android.settings.SettingsActivity;
import app.msime.android.theme.ThemeManager;
import app.msime.android.theme.Ui;

/** Compact Material You home screen: try the keyboard, enable the IME, open settings. */
public class HomeActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        ThemeManager.applyToActivity(this);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_home);

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setTitle(R.string.app_name);

        LinearLayout rows = findViewById(R.id.home_rows);
        rows.addView(Ui.row(this, R.drawable.ic_settings, "启用输入法", "在系统设置中启用「水杉输入法」",
                Ui.chevron(this), v -> startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))));
        rows.addView(Ui.row(this, R.drawable.ic_material_language, "选择输入法", "切换到水杉输入法",
                Ui.chevron(this), v -> {
                    InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
                    if (imm != null) imm.showInputMethodPicker();
                }));
        rows.addView(Ui.row(this, R.drawable.ic_settings, "设置", "布局、主题、模糊音、辅助码、混输",
                Ui.chevron(this), v -> startActivity(new Intent(this, SettingsActivity.class))));
        rows.addView(Ui.row(this, R.drawable.ic_clipboard, "用户词库与快捷短语", "查看、导入导出、管理短语",
                Ui.chevron(this), v -> startActivity(new Intent(this, DictionaryActivity.class))));
    }
}
