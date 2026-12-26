/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.engine

import java.io.File

class GlossFile internal constructor(handle: Long) : AutoCloseable {
    private val owned = NativeHandle(handle)

    fun texts(word: String, limit: Int): List<String> = owned.use { table ->
        if (table == 0L) {
            emptyList()
        } else {
            GlossNative.nativeLookup(table, word, limit).lines().filter(String::isNotEmpty)
        }
    }

    fun phraseGloss(phrase: String): String? =
        owned.use { if (it == 0L) null else GlossNative.nativePhrase(it, phrase).ifEmpty { null } }

    override fun close() = owned.release(GlossNative::nativeClose)
}

fun File.openGloss(): GlossFile? {
    System.loadLibrary("msime")
    val handle = GlossNative.nativeOpen(absolutePath)
    return if (handle != 0L) GlossFile(handle) else null
}

private object GlossNative {
    @JvmStatic external fun nativeOpen(path: String): Long

    @JvmStatic external fun nativeClose(table: Long)

    @JvmStatic external fun nativeLookup(table: Long, word: String, limit: Int): String

    @JvmStatic external fun nativePhrase(table: Long, phrase: String): String
}
