/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

enum class SoundEffect {
    STANDARD,
    SPACE_BAR,
    DELETE,
    RETURN
}

interface KeySamples {
    fun play(effect: SoundEffect, volume: Int): Boolean
}

object KeySamplesInUse {
    @Volatile
    var current: KeySamples? = null
}
