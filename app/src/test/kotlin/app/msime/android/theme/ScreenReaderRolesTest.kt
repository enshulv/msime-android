/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.theme

import android.app.Activity
import android.content.Intent
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.TextView
import app.msime.android.R
import app.msime.android.home.HomeActivity
import app.msime.android.settings.SettingsActivity
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-420dpi")
class ScreenReaderRolesTest {
    private val app get() = RuntimeEnvironment.getApplication()

    private fun descendants(view: View): Sequence<View> = sequence {
        yield(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) yieldAll(descendants(view.getChildAt(i)))
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    @Suppress("DEPRECATION")
    private fun said(view: View): Triple<String, Boolean, Boolean> {
        val node: AccessibilityNodeInfo = view.createAccessibilityNodeInfo()
        return Triple(node.className.toString(), node.isCheckable, node.isChecked)
    }

    private fun screen() = Robolectric.buildActivity(HomeActivity::class.java).setup().visible().get()

    private fun <T : View> shown(build: (Activity) -> T): T {
        val activity = screen()
        return build(activity).also {
            activity.setContentView(it)
            idle()
        }
    }

    private fun radio(checked: Boolean) = Triple("android.widget.RadioButton", true, checked)

    private fun page(intent: Intent) =
        Robolectric.buildActivity(SettingsActivity::class.java, intent).setup().visible().get().also { idle() }

    @Test
    fun theSwitchSaysItIsASwitchAndWhetherItIsOn() {
        val switch = shown { Ui.switchView(it) }

        assertEquals(Triple("android.widget.Switch", true, false), said(switch))
        switch.toggle()
        assertEquals(Triple("android.widget.Switch", true, true), said(switch))
    }

    @Test
    fun aSegmentSaysWhichOfTheChoicesIsTheChosenOne() {
        val row = shown { activity -> DesignSegmented(activity).apply { show(listOf("中文", "日语"), 0) {} } }
        fun segments() = (0 until row.childCount).map { said(row.getChildAt(it)) }

        assertEquals(listOf(radio(true), radio(false)), segments())
        row.select(1)
        assertEquals(listOf(radio(false), radio(true)), segments())
    }

    @Test
    fun aSchemeTileSaysWhichSchemeIsTheChosenOne() {
        val input = Intent(app, SettingsActivity::class.java).putExtra(SettingsActivity.EXTRA_DESIGN_PAGE, "input")
        val screen = page(input)
        fun tile(name: String): View {
            val title = descendants(screen.window.decorView).filterIsInstance<TextView>()
                .first { it.text.toString() == name }
            return generateSequence<View>(title) { it.parent as? View }.first { it.hasOnClickListeners() }
        }

        assertEquals(radio(true), said(tile("全拼")))
        assertEquals(radio(false), said(tile("双拼")))
        tile("双拼").performClick()
        idle()
        assertEquals(radio(false), said(tile("全拼")))
        assertEquals(radio(true), said(tile("双拼")))
    }

    @Test
    fun theFloatingTryItButtonSaysItIsAButton() {
        val screen = page(Intent(app, SettingsActivity::class.java))
        val label = app.getString(R.string.home_try_button)
        val button = descendants(screen.window.decorView).first { it.contentDescription?.toString() == label }

        assertEquals("android.widget.Button", said(button).first)
    }
}
