/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.resources

import androidx.annotation.StringRes
import java.io.File

private const val LARGEST_FILE = 128L shl 20

class ZipMember(val suffix: String, val fileName: String, val required: Boolean)

sealed interface Unpack {
    class Single(val fileName: String) : Unpack

    class Zip(val members: List<ZipMember>) : Unpack

    class TarBz2(val fileNames: List<String>, val unpackedLimit: Long, val digests: Map<String, String> = emptyMap()) :
        Unpack
}

enum class ImportRule { MATCHES_DIGEST, PASSES_CHECK }

class ResourceSpec(
    val id: String,
    @StringRes val name: Int,
    @StringRes val purpose: Int,
    val version: String,
    val url: String?,
    val bytes: Long,
    val sha256: String,
    @StringRes val licence: Int,
    @StringRes val attribution: Int,
    val unpack: Unpack,
    val importRule: ImportRule = ImportRule.MATCHES_DIGEST,
    val check: (File) -> Boolean = { true },
    val sizeLimit: Long = LARGEST_FILE,
    val offered: Boolean = true
) {
    val requiredFiles: List<String> = when (unpack) {
        is Unpack.Single -> listOf(unpack.fileName)
        is Unpack.Zip -> unpack.members.filter { it.required }.map { it.fileName }
        is Unpack.TarBz2 -> unpack.fileNames
    }
}

class ReadyResource(val directory: File, val version: String) {
    fun file(name: String) = File(directory, name)
}

sealed interface ResourceState {
    data object Absent : ResourceState

    data class Downloading(val received: Long, val total: Long) : ResourceState

    data class Unpacking(val done: Long, val total: Long) : ResourceState

    data class Installed(val version: String, val bytes: Long) : ResourceState

    data object Unavailable : ResourceState
}

enum class InstallResult {
    INSTALLED,
    NO_SOURCE,
    NEEDS_METERED_CONSENT,
    NETWORK,
    DIGEST_MISMATCH,
    NO_SPACE,
    INVALID,
    TOO_LARGE,
    DOWNLOAD_TOO_LARGE,
    BUSY,
    CANCELLED,
    STORAGE
}
