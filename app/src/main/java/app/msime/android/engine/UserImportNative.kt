/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.engine

import java.io.Closeable
import java.io.File

private object UserImportNative {
    init {
        System.loadLibrary("msime")
    }

    @JvmStatic external fun open(pinyinDictionary: String, userDataDirectory: String): Long

    @JvmStatic external fun stage(handle: Long, path: String): Int

    @JvmStatic external fun commit(handle: Long, path: String): Int

    @JvmStatic external fun persist(handle: Long): Boolean

    @JvmStatic external fun close(handle: Long)
}

class UserImport internal constructor(handle: Long) : Closeable {
    private val owned = NativeHandle(handle)

    fun stage(path: String): Int = owned.use { UserImportNative.stage(it, path) }

    fun commit(path: String): Int = owned.use { UserImportNative.commit(it, path) }

    fun persist(): Boolean = owned.use { UserImportNative.persist(it) }

    override fun close() = owned.release(UserImportNative::close)
}

fun File.openUserImport(userDataDirectory: File): UserImport? =
    UserImportNative.open(absolutePath, userDataDirectory.absolutePath).takeIf { it != 0L }?.let(::UserImport)
