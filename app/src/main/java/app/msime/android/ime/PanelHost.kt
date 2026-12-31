/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.content.res.Configuration
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import app.msime.android.keyboard.CandidateView
import app.msime.android.keyboard.ExpandedCandidateView
import app.msime.android.keyboard.KeyboardView
import app.msime.android.keyboard.TopArea
import app.msime.android.panels.KeyboardPanel

class PanelHost(private val actions: KeyboardPanel.Actions) {
    class Views(
        val topStrip: View,
        val toolbar: View,
        val candidateBar: View,
        val preedit: View?,
        val keyboard: View,
        val expanded: View,
        val container: ViewGroup,
        val menu: View
    )

    var surface: Surface = Surface.Keyboard
        private set

    var softKeys = true
    var labelled = true

    private val registered = ArrayList<KeyboardPanel>()
    private var views: Views? = null
    private var spelling = ""

    val available: List<KeyboardPanel>
        get() = registered.filter { it.listedInMenu && it.available() }

    fun register(panel: KeyboardPanel) {
        registered.add(panel)
    }

    fun attach(views: Views) {
        this.views = views
        for (panel in registered) {
            (panel.view.parent as ViewGroup?)?.removeView(panel.view)
            panel.view.visibility = View.GONE
            views.container.addView(panel.view)
        }
    }

    fun spelled(raw: String) {
        if (raw == spelling) return
        spelling = raw
        (views?.candidateBar as? CandidateView)?.resetPage()
        (views?.expanded as? ExpandedCandidateView)?.resetPage()
    }

    fun show(next: Surface) {
        val before = surface.custom
        surface = next
        val after = next.custom
        if (before !== after) {
            before?.closed()
            after?.opened(actions)
        }
    }

    fun key(event: KeyEvent): Boolean = surface.custom?.key(event) == true

    fun backspace(): Boolean = surface.custom?.backspace() == true

    fun marksChanged() {
        surface.custom?.marksChanged()
    }

    fun render(composing: Boolean, ready: Boolean): Boolean {
        val views = views ?: return false
        val shown = surface.shown(composing, ready)
        val preeditChanged = views.preedit?.let { visible(it, shown.preedit && labelled) } == true
        visible(views.topStrip, shown.toolbar || shown.candidateBar)
        visible(views.toolbar, shown.toolbar)
        visible(views.candidateBar, shown.candidateBar)
        visible(views.keyboard, shown.keyboard && softKeys)
        visible(views.expanded, shown.expanded)
        visible(views.container, shown.panel != null)
        if (shown.expanded) {
            resize(views.expanded, heightBesideSpelling(views.topStrip) + keyboardHeight(views.keyboard))
        }
        val panel = shown.panel ?: return preeditChanged
        visible(views.menu, panel == Surface.Menu)
        for (extra in registered) visible(extra.view, extra === panel.custom)
        val height = when {
            panel == Surface.Menu -> topRowHeight(views.topStrip) + keyboardHeight(views.keyboard)
            panel.coversTopRow -> topRowHeight(views.topStrip) + heightOf(views.keyboard)
            else -> keyboardHeight(views.keyboard)
        }
        resize(views.container, height)
        return preeditChanged
    }

    private fun topRowHeight(topStrip: View): Int =
        (topStrip.parent as? TopArea)?.fullHeight ?: topStrip.layoutParams.height

    private fun heightBesideSpelling(topStrip: View): Int =
        (topStrip.parent as? TopArea)?.heightBesideSpelling ?: topStrip.layoutParams.height

    private fun keyboardHeight(keyboard: View): Int {
        val sideways = keyboard.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        return if (sideways) maxOf(heightOf(keyboard), leastSidewaysHeight(keyboard)) else heightOf(keyboard)
    }

    private fun leastSidewaysHeight(keyboard: View): Int {
        val metrics = keyboard.resources.displayMetrics
        val tappableKeys = Math.round(LOWEST_SIDEWAYS_DP * metrics.density)
        return minOf(tappableKeys, Math.round(metrics.heightPixels * KeyboardView.LANDSCAPE_SHARE))
    }

    private fun resize(view: View, height: Int) {
        val params = view.layoutParams ?: return
        if (params.height == height) return
        params.height = height
        view.layoutParams = params
    }

    private fun heightOf(keyboard: View): Int {
        if (keyboard.height > 0) return keyboard.height
        val free = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        keyboard.measure(free, free)
        return keyboard.measuredHeight
    }

    private fun visible(view: View, show: Boolean): Boolean {
        val wanted = if (show) View.VISIBLE else View.GONE
        if (view.visibility == wanted) return false
        view.visibility = wanted
        return true
    }

    private companion object {
        const val LOWEST_SIDEWAYS_DP = 174
    }
}
