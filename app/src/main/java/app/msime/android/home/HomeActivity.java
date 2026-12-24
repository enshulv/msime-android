/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 * Setup checklist layout adapted from fcitx5-android ui/setup/SetupFragment.kt.
 */
package app.msime.android.home;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;
import android.view.inputmethod.InputMethodManager;
import android.widget.LinearLayout;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.List;

import app.msime.android.R;
import app.msime.android.dictionary.DictionaryActivity;
import app.msime.android.settings.SettingsActivity;
import app.msime.android.theme.ThemeManager;
import app.msime.android.theme.Ui;

/** Setup checklist: enable IME, select IME, test input, open settings/dictionary. */
public class HomeActivity extends AppCompatActivity {

    private LinearLayout rows;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        ThemeManager.applyToActivity(this);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_home);

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setTitle(R.string.app_name);
        rows = findViewById(R.id.home_rows);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshRows();
    }

    private boolean isImeEnabled() {
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm == null) return false;
        String serviceId = getPackageName() + "/app.msime.android.core.MsimeInputService";
        List<android.view.inputmethod.InputMethodInfo> list = imm.getEnabledInputMethodList();
        if (list != null) {
            for (android.view.inputmethod.InputMethodInfo info : list) {
                if (serviceId.equals(info.getId())) return true;
            }
        }
        return false;
    }

    private boolean isImeSelected() {
        String selected = Settings.Secure.getString(getContentResolver(),
                Settings.Secure.DEFAULT_INPUT_METHOD);
        if (selected == null) return false;
        return selected.startsWith(getPackageName() + "/");
    }

    private void refreshRows() {
        rows.removeAllViews();
        boolean enabled = isImeEnabled();
        boolean selected = isImeSelected();
        rows.addView(Ui.row(this, R.drawable.ic_settings,
                (enabled ? "✓ " : "") + "启用输入法",
                enabled ? "已启用「水杉输入法」" : "在系统设置中启用「水杉输入法」",
                Ui.chevron(this), v -> startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))));
        rows.addView(Ui.row(this, R.drawable.ic_material_language,
                (selected ? "✓ " : "") + "选择输入法",
                selected ? "当前输入法：水杉输入法" : "切换到水杉输入法",
                Ui.chevron(this), v -> {
                    InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
                    if (imm != null) imm.showInputMethodPicker();
                }));
        rows.addView(Ui.row(this, R.drawable.ic_settings, "设置",
                "布局、主题、键盘交互、模糊音、辅助码、混输",
                Ui.chevron(this), v -> startActivity(new Intent(this, SettingsActivity.class))));
        rows.addView(Ui.row(this, R.drawable.ic_clipboard, "用户词库与快捷短语", "查看、导入导出、管理短语",
                Ui.chevron(this), v -> startActivity(new Intent(this, DictionaryActivity.class))));
        rows.addView(Ui.row(this, R.drawable.ic_translate, "开源许可与致谢",
                "LGPL-2.1-or-later · fcitx5-android 壳层改编说明",
                Ui.chevron(this), v -> new MaterialAlertDialogBuilder(this)
                        .setTitle("开源许可与致谢")
                        .setMessage("水杉输入法（msime-android）以 LGPL-2.1-or-later 发布。\n\n"
                                + "界面与交互参考/改编自 fcitx5-android"
                                + "（LGPL-2.1-or-later，Copyright 2021-2026 Fcitx5 for Android Contributors），"
                                + "仅使用其 Android 壳层设计；核心输入算法为本项目自有 C++ 引擎。\n\n"
                                + "详见仓库 LICENSE 与 NOTICE.md。")
                        .setPositiveButton("关闭", null)
                        .show()));
    }
}
