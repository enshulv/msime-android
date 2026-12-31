/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.home

import android.content.Intent
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import app.msime.android.R
import app.msime.android.panels.ToolDrawable
import app.msime.android.panels.ToolIcon
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.ToolbarSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN")
class ToolbarSettingsActivityTest {
    private fun View.all(): List<View> = listOf(this) +
        (this as? ViewGroup)?.let { g -> (0 until g.childCount).flatMap { g.getChildAt(it).all() } }.orEmpty()

    @Test
    fun bothPagesAreListedAsSettingsEntries() {
        val app = RuntimeEnvironment.getApplication()
        val entries = app.packageManager
            .queryIntentActivities(Intent("app.msime.android.action.SETTINGS_ENTRY").setPackage(app.packageName), 0)
            .map { it.activityInfo.name.substringAfterLast('.') }
        assertTrue(entries.containsAll(listOf("SwipeSymbolsActivity", "ToolbarSettingsActivity")))
    }

    @Test
    fun editsOnTheToolbarPageAreStored() {
        val screen = Robolectric.buildActivity(ToolbarSettingsActivity::class.java).setup().get()
        screen.window.decorView.all().first { it.contentDescription == "单手模式" }.performClick()
        assertEquals(
            listOf("settings", "translate", "skin", "clipboard", "one_handed"),
            ToolbarSettings(SettingsStore(screen)).toolbarItems()
        )
    }

    private fun ToolbarSettingsActivity.shown(description: String): View =
        window.decorView.all().first { it.contentDescription == description }

    private fun ToolbarSettingsActivity.stored() = ToolbarSettings(SettingsStore(this)).toolbarItems()

    @Test
    fun theToolbarPageShowsTheCurrentStatesAndFollowsThemOnReturn() {
        ToolbarSettings(SettingsStore(RuntimeEnvironment.getApplication())).setToolbarItems(listOf("trad"))
        val controller = Robolectric.buildActivity(ToolbarSettingsActivity::class.java).setup()
        val screen = controller.get()
        fun scripts() = screen.window.decorView.all()
            .mapNotNull { ((it as? ImageView)?.drawable as? ToolDrawable)?.icon }
            .filterIsInstance<ToolIcon.Glyph>()
            .map { screen.getString(it.text) }
        assertEquals(listOf("简", "简"), scripts())
        controller.pause()
        SettingsStore(screen).setBool(SettingKeys.InputCharacterSet.STORAGE, true)
        controller.resume()
        assertEquals(listOf("繁", "繁"), scripts())
    }

    @Test
    fun anArrangementMadeElsewhereIsShownOnReturnAndSurvivesTheNextEdit() {
        val controller = Robolectric.buildActivity(ToolbarSettingsActivity::class.java).setup()
        val screen = controller.get()
        controller.pause()
        ToolbarSettings(SettingsStore(screen)).setToolbarItems(listOf("trad", "symbols"))
        controller.resume()

        screen.shown("移除简繁").performClick()

        assertEquals(listOf("symbols"), screen.stored())
    }

    @Test
    fun aToolIsRemovedWithItsCrossAndTheFactoryRowComesBackWithRestore() {
        val screen = Robolectric.buildActivity(ToolbarSettingsActivity::class.java).setup().get()
        val restore = screen.window.decorView.all().filterIsInstance<TextView>().first { "${it.text}" == "恢复默认" }
        assertEquals(View.GONE, restore.visibility)

        screen.shown("移除翻译").performClick()

        assertEquals(listOf("settings", "skin", "clipboard"), screen.stored())
        assertEquals(View.VISIBLE, restore.visibility)
        restore.performClick()
        assertEquals(SettingKeys.AndroidToolbarItems.DEFAULT, screen.stored())
    }

    private fun ToolbarSettingsActivity.touch(action: Int, x: Float, y: Float) {
        val event = MotionEvent.obtain(0, 0, action, x, y, 0)
        window.decorView.dispatchTouchEvent(event)
        event.recycle()
    }

    private fun ToolbarSettingsActivity.grab(): Triple<Float, Float, Int> {
        val row = shown("工具栏上的设置") as ViewGroup
        val at = IntArray(2)
        row.getChildAt(0).getLocationInWindow(at)
        val x = at[0] + row.getChildAt(0).width / 2f
        val y = at[1] + row.height / 2f
        touch(MotionEvent.ACTION_DOWN, x, y)
        return Triple(x, y, row.height)
    }

    private fun ToolbarSettingsActivity.rows(): List<String> {
        shadowOf(Looper.getMainLooper()).idle()
        val list = shown("工具栏上的设置").parent as ViewGroup
        return (0 until list.childCount).map { "${list.getChildAt(it).contentDescription}".removePrefix("工具栏上的") }
    }

    private fun opened() = Robolectric.buildActivity(ToolbarSettingsActivity::class.java).setup().visible()

    @Test
    fun draggingTheHandleMovesATool() {
        val screen = opened().get()
        val (x, y, height) = screen.grab()
        screen.touch(MotionEvent.ACTION_MOVE, x, y + height * 2f)
        assertEquals(SettingKeys.AndroidToolbarItems.DEFAULT, screen.stored())
        screen.touch(MotionEvent.ACTION_UP, x, y + height * 2f)

        assertEquals(listOf("translate", "skin", "settings", "clipboard"), screen.stored())
        assertEquals(listOf("翻译", "皮肤", "设置", "剪贴板"), screen.rows())
    }

    @Test
    fun aDragTheSystemTakesAwayChangesNothing() {
        val screen = opened().get()
        val (x, y, height) = screen.grab()
        screen.touch(MotionEvent.ACTION_MOVE, x, y + height)
        screen.touch(MotionEvent.ACTION_CANCEL, x, y + height)

        assertEquals(SettingKeys.AndroidToolbarItems.DEFAULT, screen.stored())
        assertEquals(listOf("设置", "翻译", "皮肤", "剪贴板"), screen.rows())
        assertEquals(0f, screen.shown("工具栏上的设置").translationY)
    }

    @Test
    fun comingBackDuringADragLeavesTheRowsUnderTheFinger() {
        val controller = opened()
        val screen = controller.get()
        val (x, y, height) = screen.grab()
        screen.touch(MotionEvent.ACTION_MOVE, x, y + height)
        SettingsStore(screen).setBool(SettingKeys.InputCharacterSet.STORAGE, true)
        controller.pause().resume()
        screen.touch(MotionEvent.ACTION_UP, x, y + height)

        assertEquals(listOf("翻译", "设置", "皮肤", "剪贴板"), screen.rows())
    }

    @Test
    fun aScreenReaderCanMoveAToolWithoutDragging() {
        val screen = Robolectric.buildActivity(ToolbarSettingsActivity::class.java).setup().get()

        assertTrue(screen.shown("工具栏上的设置").performAccessibilityAction(R.id.toolbar_move_right, null))
        assertEquals(listOf("translate", "settings", "skin", "clipboard"), screen.stored())

        assertTrue(screen.shown("工具栏上的设置").performAccessibilityAction(R.id.toolbar_move_left, null))
        assertEquals(SettingKeys.AndroidToolbarItems.DEFAULT, screen.stored())
    }
}
