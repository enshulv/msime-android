/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.home

import android.content.Context
import app.msime.android.R
import app.msime.android.packs.BUILT_IN_SOUNDS
import app.msime.android.packs.Pack
import app.msime.android.packs.PackKind

private val BUILT_IN_NAMES = listOf(
    R.string.packs_sound_default,
    R.string.packs_sound_typewriter,
    R.string.packs_sound_bubble,
    R.string.packs_sound_8bit,
    R.string.packs_sound_woodblock
)

internal fun Context.keySounds(installed: List<Pack>): List<Pair<String?, String>> =
    listOf(null to getString(R.string.packs_sound_system)) +
        BUILT_IN_SOUNDS.zip(BUILT_IN_NAMES.map(::getString)) +
        installed.filter { it.kind == PackKind.SOUND }.map { it.id to it.name }
