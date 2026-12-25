/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.settings

import android.content.SharedPreferences

class DefaultingPreferences(private val stored: SharedPreferences) : SharedPreferences by stored {
    private inline fun <T> readOr(default: T, read: () -> T): T = try {
        read()
    } catch (ignored: ClassCastException) {
        default
    }

    override fun getBoolean(key: String, defValue: Boolean): Boolean =
        readOr(defValue) { stored.getBoolean(key, defValue) }

    override fun getInt(key: String, defValue: Int): Int = readOr(defValue) { stored.getInt(key, defValue) }

    override fun getLong(key: String, defValue: Long): Long = readOr(defValue) { stored.getLong(key, defValue) }

    override fun getFloat(key: String, defValue: Float): Float = readOr(defValue) { stored.getFloat(key, defValue) }

    override fun getString(key: String, defValue: String?): String? =
        readOr(defValue) { stored.getString(key, defValue) }

    override fun getStringSet(key: String, defValues: MutableSet<String>?): MutableSet<String>? =
        readOr(defValues) { stored.getStringSet(key, defValues) }
}
