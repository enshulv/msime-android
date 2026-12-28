/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.data

private const val COMMUNITY = "pack:community-"

data class CommunitySource(val work: String, val revision: Long) {
    val mark: String get() = "$COMMUNITY$work:$revision"

    companion object {
        fun read(mark: String): CommunitySource? {
            if (!mark.startsWith(COMMUNITY)) return null
            val named = mark.removePrefix(COMMUNITY)
            val revision = named.substringAfterLast(':').toLongOrNull() ?: return null
            return CommunitySource(named.substringBeforeLast(':'), revision)
        }

        fun isOf(mark: String, work: String): Boolean = mark.startsWith("$COMMUNITY$work:")
    }
}

fun legacySourceMark(dictionary: String): String = "legacy:$dictionary"
