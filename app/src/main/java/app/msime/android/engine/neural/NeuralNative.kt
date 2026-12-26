/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.engine.neural

import app.msime.android.core.MsimeEngine
import app.msime.android.engine.NativeHandle

private object NeuralNative {
    @JvmStatic external fun nativeOpen(path: String): Long

    @JvmStatic external fun nativeFree(model: Long)

    @JvmStatic external fun nativePrepare(session: Long, chooseSentence: Boolean, rerankWords: Boolean): Long

    @JvmStatic external fun nativeRun(model: Long, job: Long, context: String)

    @JvmStatic external fun nativeApply(session: Long, job: Long): Boolean

    @JvmStatic external fun nativeJobCancel(job: Long)

    @JvmStatic external fun nativeJobFree(job: Long)
}

class NeuralModel private constructor(handle: Long) : AutoCloseable {
    private val owned = NativeHandle(handle)

    fun run(job: NativeRankingJob, context: String) = owned.use {
        if (it != 0L) NeuralNative.nativeRun(it, job.handle, context)
    }

    override fun close() = owned.release(NeuralNative::nativeFree)

    companion object {
        fun open(path: String): NeuralModel? {
            System.loadLibrary("msime")
            val handle = NeuralNative.nativeOpen(path)
            return if (handle != 0L) NeuralModel(handle) else null
        }
    }
}

class NativeRankingJob internal constructor(handle: Long) {
    internal var handle = handle
        private set

    fun cancel() = NeuralNative.nativeJobCancel(handle)

    fun free() {
        NeuralNative.nativeJobFree(handle)
        handle = 0
    }
}

fun MsimeEngine.prepareRanking(chooseSentence: Boolean, rerankWords: Boolean): NativeRankingJob? =
    withHandle { session ->
        val job = NeuralNative.nativePrepare(session, chooseSentence, rerankWords)
        if (job != 0L) NativeRankingJob(job) else null
    }

fun MsimeEngine.applyRanking(job: NativeRankingJob): Boolean = withHandle { NeuralNative.nativeApply(it, job.handle) }
