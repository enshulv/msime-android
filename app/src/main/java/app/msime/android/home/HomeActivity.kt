/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 * Setup checklist layout adapted from fcitx5-android ui/setup/SetupFragment.kt.
 */
package app.msime.android.home

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.inputmethod.InputMethodInfo
import android.view.inputmethod.InputMethodManager
import android.widget.LinearLayout
import androidx.appcompat.app.AppCompatActivity
import app.msime.android.R
import app.msime.android.dictionary.DictionaryActivity
import app.msime.android.settings.SettingsActivity
import app.msime.android.settings.ui.TraditionalDisplay
import app.msime.android.theme.ThemeManager
import app.msime.android.theme.Ui
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class HomeActivity : AppCompatActivity() {
    private lateinit var rows: LinearLayout
    private var style = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.applyToActivity(this)
        super.onCreate(savedInstanceState)
        style = currentStyle()
        setContentView(R.layout.activity_home)

        val toolbar: MaterialToolbar = findViewById(R.id.toolbar)
        toolbar.setTitle(R.string.app_name)
        rows = findViewById(R.id.home_rows)
    }

    override fun onRestart() {
        super.onRestart()
        if (currentStyle() != style) recreate()
    }

    private fun currentStyle(): String = "${ThemeManager.activityStyle(this)} ${TraditionalDisplay(this).enabled}"

    override fun onResume() {
        super.onResume()
        refreshRows()
    }

    private fun isImeEnabled(): Boolean {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager? ?: return false
        val serviceId = "$packageName/app.msime.android.core.MsimeInputService"
        val list: List<InputMethodInfo>? = imm.enabledInputMethodList
        if (list != null) {
            for (info in list) {
                if (serviceId == info.id) return true
            }
        }
        return false
    }

    private fun isImeSelected(): Boolean {
        val selected = Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
            ?: return false
        return selected.startsWith("$packageName/")
    }

    private fun refreshRows() {
        rows.removeAllViews()
        val enabled = isImeEnabled()
        val selected = isImeSelected()
        rows.addView(
            Ui.row(
                this,
                R.drawable.ic_settings,
                (if (enabled) "✓ " else "") + "启用输入法",
                if (enabled) "已启用「水杉输入法」" else "在系统设置中启用「水杉输入法」",
                Ui.chevron(this)
            ) { startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) }
        )
        rows.addView(
            Ui.row(
                this,
                R.drawable.ic_material_language,
                (if (selected) "✓ " else "") + "选择输入法",
                if (selected) "当前输入法：水杉输入法" else "切换到水杉输入法",
                Ui.chevron(this)
            ) {
                val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager?
                imm?.showInputMethodPicker()
            }
        )
        rows.addView(
            Ui.row(
                this,
                R.drawable.ic_settings,
                "设置",
                "布局、主题、键盘交互、模糊音、辅助码、混输",
                Ui.chevron(this)
            ) { startActivity(Intent(this, SettingsActivity::class.java)) }
        )
        rows.addView(
            Ui.row(
                this,
                R.drawable.ic_clipboard,
                "用户词库与快捷短语",
                "查看、导入导出、管理短语",
                Ui.chevron(this)
            ) { startActivity(Intent(this, DictionaryActivity::class.java)) }
        )
        rows.addView(
            Ui.row(
                this,
                R.drawable.ic_translate,
                "开源许可与致谢",
                "LGPL-2.1-or-later · fcitx5-android 壳层改编说明",
                Ui.chevron(this)
            ) {
                MaterialAlertDialogBuilder(this)
                    .setTitle("开源许可与致谢")
                    .setMessage(
                        "水杉输入法（msime-android）以 LGPL-2.1-or-later 发布。\n\n" +
                            "界面与交互参考/改编自 fcitx5-android" +
                            "（LGPL-2.1-or-later，Copyright 2021-2026 Fcitx5 for Android Contributors），" +
                            "仅使用其 Android 壳层设计；核心输入算法为本项目自有 C++ 引擎。\n\n" +
                            "详见仓库 LICENSE 与 NOTICE.md。"
                    )
                    .setPositiveButton("关闭", null)
                    .show()
            }
        )
        TraditionalDisplay(this).apply(findViewById(android.R.id.content))
    }
}
