/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.engine

import android.util.Log
import app.msime.android.core.MsimeEngine
import java.io.File

private object OutputNative {
    @JvmStatic external fun nativeLoadConverter(directory: String): Long

    @JvmStatic external fun nativeUseConverter(handle: Long, converter: Long)

    @JvmStatic external fun nativeSetRegion(handle: Long, country: String)

    @JvmStatic external fun nativeConvertText(handle: Long, text: String): String

    @JvmStatic external fun nativeKeyedText(handle: Long, text: String): String

    @JvmStatic external fun nativeSimplifiedText(handle: Long, text: String): String
}

fun MsimeEngine.loadConversionTables(directory: String) {
    if (File(directory, "STCharacters.txt").length() == 0L) {
        Log.w("msime", "no conversion tables in $directory, traditional output stays simplified")
    }
    val converter = OutputNative.nativeLoadConverter(directory)
    withHandle { OutputNative.nativeUseConverter(it, converter) }
}

fun MsimeEngine.setRegion(country: String) = withHandle {
    EngineWrites.record { "region $country" }
    OutputNative.nativeSetRegion(it, country)
}

fun MsimeEngine.convertText(text: String): String = withHandle { OutputNative.nativeConvertText(it, text) }

fun MsimeEngine.keyedText(text: String): String = withHandle { OutputNative.nativeKeyedText(it, text) }

fun MsimeEngine.simplifiedText(text: String): String = withHandle { OutputNative.nativeSimplifiedText(it, text) }
