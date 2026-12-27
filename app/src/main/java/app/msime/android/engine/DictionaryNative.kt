/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.engine

import app.msime.android.core.MsimeEngine

private object DictionaryNative {
    @JvmStatic
    external fun nativeBrowse(handle: Long, kind: Int, query: String, offset: Int, limit: Int): String

    @JvmStatic
    external fun nativeSave(
        handle: Long,
        kind: Int,
        oldKey: String?,
        oldText: String?,
        word: String,
        typed: String,
        weight: Long
    ): String

    @JvmStatic external fun nativeDelete(handle: Long, kind: Int, key: String, text: String): Int

    @JvmStatic external fun nativeExport(handle: Long, kind: Int): String

    @JvmStatic external fun nativeImport(handle: Long, kind: Int, content: String, annotate: Boolean): String

    @JvmStatic
    external fun nativeBrowsePhrases(handle: Long, query: String, wholeCode: Boolean, offset: Int, limit: Int): String

    @JvmStatic
    external fun nativeSavePhrase(
        handle: Long,
        oldCode: String?,
        oldText: String?,
        code: String,
        text: String,
        weight: Long,
        weighted: Boolean
    ): Int

    @JvmStatic external fun nativeDeletePhrase(handle: Long, code: String, text: String): Int

    @JvmStatic external fun nativeExportPhrases(handle: Long): String

    @JvmStatic external fun nativeImportPhrases(handle: Long, content: String): String
}

fun MsimeEngine.browseWords(kind: Int, query: String, offset: Int, limit: Int): String =
    withHandle { DictionaryNative.nativeBrowse(it, kind, query, offset, limit) }

fun MsimeEngine.saveWord(
    kind: Int,
    oldKey: String?,
    oldText: String?,
    word: String,
    typed: String,
    weight: Long
): String = withHandle { DictionaryNative.nativeSave(it, kind, oldKey, oldText, word, typed, weight) }

fun MsimeEngine.deleteWord(kind: Int, key: String, text: String): Int =
    withHandle { DictionaryNative.nativeDelete(it, kind, key, text) }

fun MsimeEngine.exportWords(kind: Int): String = withHandle { DictionaryNative.nativeExport(it, kind) }

fun MsimeEngine.importWords(kind: Int, content: String, annotate: Boolean): String =
    withHandle { DictionaryNative.nativeImport(it, kind, content, annotate) }

fun MsimeEngine.browsePhrases(query: String, wholeCode: Boolean, offset: Int, limit: Int): String =
    withHandle { DictionaryNative.nativeBrowsePhrases(it, query, wholeCode, offset, limit) }

fun MsimeEngine.savePhrase(oldCode: String?, oldText: String?, code: String, text: String, weight: Long?): Int =
    withHandle { DictionaryNative.nativeSavePhrase(it, oldCode, oldText, code, text, weight ?: 0, weight != null) }

fun MsimeEngine.deletePhrase(code: String, text: String): Int =
    withHandle { DictionaryNative.nativeDeletePhrase(it, code, text) }

fun MsimeEngine.exportPhrases(): String = withHandle { DictionaryNative.nativeExportPhrases(it) }

fun MsimeEngine.importPhrases(content: String): String =
    withHandle { DictionaryNative.nativeImportPhrases(it, content) }
