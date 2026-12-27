/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.engine

import app.msime.android.core.MsimeEngine

private object SeedNative {
    @JvmStatic external fun nativeSources(handle: Long): String

    @JvmStatic external fun nativeList(handle: Long): String

    @JvmStatic external fun nativeBrowse(handle: Long, source: String, offset: Int, limit: Int): String

    @JvmStatic external fun nativeReleaseSwitchedOff(handle: Long)

    @JvmStatic external fun nativeSwitch(handle: Long, source: String, on: Boolean): Boolean

    @JvmStatic external fun nativeRename(handle: Long, source: String, name: String): Boolean

    @JvmStatic external fun nativeDelete(handle: Long, source: String): Boolean

    @JvmStatic
    external fun nativeSave(
        handle: Long,
        source: String,
        oldKey: String,
        oldText: String,
        word: String,
        typed: String,
        weight: Long
    ): String

    @JvmStatic external fun nativePackDue(handle: Long, format: String): Boolean

    @JvmStatic external fun nativeForgetPack(handle: Long, pack: String): Int

    @JvmStatic external fun nativeImportBegin(handle: Long): Long

    @JvmStatic external fun nativeImportText(job: Long, content: String): String

    @JvmStatic external fun nativeImportPack(job: Long, path: String): String

    @JvmStatic external fun nativeImportProgress(job: Long): Int

    @JvmStatic external fun nativeImportCancel(job: Long)

    @JvmStatic external fun nativeImportCommit(job: Long, name: String, format: String): Boolean

    @JvmStatic external fun nativeImportFree(job: Long)
}

class SeedImportJob internal constructor(pointer: Long) : AutoCloseable {
    private val work = NativeHandle(pointer)
    private val control = NativeHandle(pointer)
    private var closed = false

    fun readText(content: String): String = work.use { SeedNative.nativeImportText(it, content) }

    fun readPack(path: String): String = work.use { SeedNative.nativeImportPack(it, path) }

    val progress: Int get() = if (closed) 0 else control.use { SeedNative.nativeImportProgress(it) }

    fun cancel() {
        if (!closed) control.use { SeedNative.nativeImportCancel(it) }
    }

    fun commit(name: String, format: String): Boolean = work.use { SeedNative.nativeImportCommit(it, name, format) }

    override fun close() {
        closed = true
        work.release(SeedNative::nativeImportFree)
    }
}

fun MsimeEngine.seedSources(): String = withHandle { SeedNative.nativeSources(it) }

fun MsimeEngine.listSeedSources(): String = withHandle { SeedNative.nativeList(it) }

fun MsimeEngine.browseSeed(source: String, offset: Int, limit: Int): String =
    withHandle { SeedNative.nativeBrowse(it, source, offset, limit) }

fun MsimeEngine.releaseSwitchedOffSeeds() = withHandle { SeedNative.nativeReleaseSwitchedOff(it) }

fun MsimeEngine.switchSeed(source: String, on: Boolean): Boolean =
    withHandle { SeedNative.nativeSwitch(it, source, on) }

fun MsimeEngine.renameSeed(source: String, name: String): Boolean =
    withHandle { SeedNative.nativeRename(it, source, name) }

fun MsimeEngine.deleteSeed(source: String): Boolean = withHandle { SeedNative.nativeDelete(it, source) }

fun MsimeEngine.saveSeedWord(
    source: String,
    oldKey: String,
    oldText: String,
    word: String,
    typed: String,
    weight: Long
): String = withHandle { SeedNative.nativeSave(it, source, oldKey, oldText, word, typed, weight) }

fun MsimeEngine.seedPackDue(format: String): Boolean = withHandle { SeedNative.nativePackDue(it, format) }

fun MsimeEngine.forgetSeedPack(pack: String): Int = withHandle { SeedNative.nativeForgetPack(it, pack) }

fun MsimeEngine.beginSeedImport(): SeedImportJob = SeedImportJob(withHandle { SeedNative.nativeImportBegin(it) })
