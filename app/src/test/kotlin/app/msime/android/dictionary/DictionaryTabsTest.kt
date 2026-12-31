/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.dictionary

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import com.google.android.material.tabs.TabLayout
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

private fun tabBar(): TabLayout {
    val activity = Robolectric.buildActivity(DictionaryActivity::class.java).setup().visible().get()
    shadowOf(Looper.getMainLooper()).idle()
    fun find(view: View): TabLayout? = view as? TabLayout
        ?: (view as? ViewGroup)?.let { group ->
            (0 until group.childCount).firstNotNullOfOrNull { find(group.getChildAt(it)) }
        }
    return find(activity.findViewById(android.R.id.content))!!
}

private fun TabLayout.dp(value: Int): Int = Math.round(value * resources.displayMetrics.density)

private fun TabLayout.tab(index: Int): View = getTabAt(index)!!.view

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-420dpi")
class DictionaryTabsTest {
    @Test
    fun theBarSpansThePageBetweenItsSideInsets() {
        val bar = tabBar()
        val at = IntArray(2)
        bar.getLocationInWindow(at)

        assertEquals(bar.dp(16), at[0])
        assertEquals(bar.resources.displayMetrics.widthPixels - 2 * bar.dp(16), bar.width)
    }

    @Test
    fun aTwoCharacterTitleDoesNotKeepTheDefaultTabWidth() {
        val bar = tabBar()

        assertTrue("${bar.tab(0).width} wide", bar.tab(0).width < bar.dp(60))
    }

    @Test
    fun theScrollPositionOfTheBarIsNotRestored() = assertFalse(tabBar().isSaveEnabled)

    @Test
    fun everyTabIsAPillWithFourteenDpSidesAndStillEasyToHit() {
        val bar = tabBar()

        assertEquals(7, bar.tabCount)
        for (index in 0 until bar.tabCount) {
            val tab = bar.tab(index)
            assertEquals(bar.dp(14), tab.paddingStart)
            assertEquals(bar.dp(14), tab.paddingEnd)
            assertTrue("tab $index is ${tab.width} wide", tab.width >= bar.dp(44))
            assertTrue("tab $index is ${tab.height} tall", tab.height >= bar.dp(48))
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w220dp-h640dp-420dpi")
class DictionaryTabsOnANarrowScreenTest {
    @Test
    fun theChosenTabIsScrolledFullyIntoView() {
        val bar = tabBar()
        val last = bar.tabCount - 1
        assertTrue("the tabs all fit", bar.tab(last).right > bar.width)

        bar.selectTab(bar.getTabAt(last))
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))

        val tab = bar.tab(last)
        assertTrue("${tab.left - bar.scrollX}", tab.left - bar.scrollX >= 0)
        assertTrue("${tab.right - bar.scrollX} of ${bar.width}", tab.right - bar.scrollX <= bar.width)
    }
}
