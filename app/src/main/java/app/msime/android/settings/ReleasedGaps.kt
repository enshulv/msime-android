/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.settings

import android.content.Context

sealed interface ReleasedGaps {
    object Pending : ReleasedGaps

    data class Known(val names: List<String>, val notes: List<String> = emptyList()) : ReleasedGaps
}

fun interface ReleasedGapSource {
    fun releasedGaps(context: Context): ReleasedGaps
}
