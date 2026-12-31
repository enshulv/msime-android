/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.home

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import androidx.appcompat.widget.Toolbar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PageHeaderTest {
    private val withoutBack = mapOf(
        app.msime.android.settings.SettingsActivity::class.java.name to "桌面图标打开的首页，没有上一页可回"
    )
    private val withoutPage = mapOf(
        MicPermissionActivity::class.java.name to "透明页，只弹系统的麦克风授权框",
        "app.msime.android.asrcheck.AsrCheckActivity" to "只在调试包里的命令行验证工具，没有界面",
        "app.msime.android.e2e.E2eActivity" to "只在调试包里的端到端测试页",
        "app.msime.android.e2e.E2eActivityApart" to "只在调试包里的端到端测试页，单独成进程"
    )
    private val opening = mapOf(
        ShuangpinLayoutEditorActivity::class.java.name to
            Intent().putExtra(ShuangpinLayoutEditorActivity.EXTRA_NAME, "测试方案")
    )

    private fun declared(): List<String> {
        val context = RuntimeEnvironment.getApplication()
        return context.packageManager
            .getPackageInfo(context.packageName, PackageManager.GET_ACTIVITIES)
            .activities!!
            .filter { it.targetActivity == null }
            .map { it.name }
            .filter { it.startsWith("app.msime.android.") }
    }

    private fun open(name: String): Activity {
        val type = Class.forName(name).asSubclass(Activity::class.java)
        return Robolectric.buildActivity(type, opening[name]).setup().get()
    }

    private fun views(root: View): Sequence<View> = sequence {
        yield(root)
        if (root is ViewGroup) {
            for (index in 0 until root.childCount) yieldAll(views(root.getChildAt(index)))
        }
    }

    private fun faults(name: String): List<String> {
        val activity = open(name)
        val bar = views(activity.window.decorView).filterIsInstance<Toolbar>().firstOrNull()
            ?: return listOf("$name 没有标题栏")
        if (bar.title.isNullOrBlank()) return listOf("$name 标题栏没有标题")
        if (name in withoutBack) return emptyList()
        val back = views(bar).filterIsInstance<ImageButton>().firstOrNull { it.drawable == bar.navigationIcon }
            ?: return listOf("$name 没有返回按钮")
        back.performClick()
        return if (activity.isFinishing) emptyList() else listOf("$name 的返回按钮不关页面")
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-mdpi")
    fun secondarySettingsPagesStartWithTheLargeHeading() {
        val pages =
            listOf(StatisticsActivity::class.java, SkinsActivity::class.java, ToolbarSettingsActivity::class.java)
        for (page in pages) {
            val activity = open(page.name)
            val all = views(activity.window.decorView)
            val title = all.filterIsInstance<Toolbar>().first().title
            val headings = all.filterIsInstance<android.widget.TextView>().filter { it.text == title }
            assertTrue(page.name, headings.any { it.textSize >= 30f * activity.resources.displayMetrics.density })
        }
    }

    @Test
    fun everyDeclaredPageHasATitleBarWithAWayBack() {
        val pages = declared()
        assertTrue("manifest lists no activities", pages.size > withoutBack.size)
        assertEquals(emptyList<String>(), (pages - withoutPage.keys).flatMap(::faults))
    }

    @Test
    fun everyExceptionStillNamesADeclaredPage() {
        val named = withoutBack.keys + withoutPage.keys + opening.keys
        assertEquals(emptyList<String>(), (named - declared().toSet()).toList())
    }
}
