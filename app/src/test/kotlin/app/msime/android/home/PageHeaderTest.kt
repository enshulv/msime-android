/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.home

import android.app.Activity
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
        HomeActivity::class.java.name to "桌面图标打开的首页，没有上一页可回"
    )

    private fun declared(): List<String> {
        val context = RuntimeEnvironment.getApplication()
        return context.packageManager
            .getPackageInfo(context.packageName, PackageManager.GET_ACTIVITIES)
            .activities!!
            .map { it.name }
            .filter { it.startsWith("app.msime.android.") && !it.startsWith("app.msime.android.e2e.") }
    }

    private fun open(name: String): Activity {
        val type = Class.forName(name).asSubclass(Activity::class.java)
        return Robolectric.buildActivity(type).setup().get()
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
    fun everyDeclaredPageHasATitleBarWithAWayBack() {
        val pages = declared()
        assertTrue("manifest lists no activities", pages.size > withoutBack.size)
        assertEquals(emptyList<String>(), pages.flatMap(::faults))
    }

    @Test
    fun everyExceptionStillNamesADeclaredPage() {
        assertEquals(emptyList<String>(), (withoutBack.keys - declared().toSet()).toList())
    }
}
