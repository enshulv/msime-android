/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.engine

import app.msime.android.core.MsimeEngine
import app.msime.android.privacy.RecordPermit

private object LearningNative {
    @JvmStatic external fun nativeCandidateActions(handle: Long, index: Int): Int

    @JvmStatic external fun nativeFixedPosition(handle: Long, index: Int): Int

    @JvmStatic external fun nativeFixCandidate(handle: Long, text: String, position: Int): Boolean

    @JvmStatic external fun nativeUseUserData(handle: Long, directory: String): Boolean

    @JvmStatic external fun nativeExportUserData(handle: Long, path: String): Boolean

    @JvmStatic external fun nativeMergeUserData(handle: Long, snapshotPath: String, seedsDir: String): Int

    @JvmStatic external fun nativeClearUserData(handle: Long): Boolean
}

data class CandidateActions(val pin: Boolean, val fix: Boolean, val delete: Boolean, val forget: Boolean)

fun MsimeEngine.candidateActions(index: Int): CandidateActions {
    val bits = withHandle { LearningNative.nativeCandidateActions(it, index) }
    return CandidateActions(bits and 1 != 0, bits and 2 != 0, bits and 4 != 0, bits and 8 != 0)
}

fun MsimeEngine.fixedPosition(index: Int): Int = withHandle { LearningNative.nativeFixedPosition(it, index) }

fun MsimeEngine.fixCandidate(permit: RecordPermit, text: String, position: Int): Boolean =
    permit.current && withHandle { LearningNative.nativeFixCandidate(it, text, position) }

fun MsimeEngine.useUserData(directory: String): Boolean = withHandle { LearningNative.nativeUseUserData(it, directory) }

fun MsimeEngine.exportUserData(path: String): Boolean = withHandle { LearningNative.nativeExportUserData(it, path) }

fun MsimeEngine.mergeUserData(snapshotPath: String, seedsDir: String): Int =
    withHandle { LearningNative.nativeMergeUserData(it, snapshotPath, seedsDir) }

fun MsimeEngine.clearUserData(): Boolean = withHandle { LearningNative.nativeClearUserData(it) }
