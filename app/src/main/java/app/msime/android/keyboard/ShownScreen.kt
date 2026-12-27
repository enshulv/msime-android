/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import android.content.res.Configuration
import android.content.res.Resources

data class ShownScreen(val landscape: Boolean, val height: Int, val turnedSinceResources: Boolean) {
    companion object {
        fun of(resources: Resources, windowWidth: Int): ShownScreen {
            val metrics = resources.displayMetrics
            val landscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
            android.util.Log.i(
                "E2eMetrics",
                "metrics=${metrics.widthPixels}x${metrics.heightPixels} " +
                    "orientation=${resources.configuration.orientation} window=$windowWidth"
            )
            if (!landscape && windowWidth > metrics.widthPixels) return ShownScreen(true, metrics.widthPixels, true)
            return ShownScreen(landscape, metrics.heightPixels, false)
        }
    }
}
