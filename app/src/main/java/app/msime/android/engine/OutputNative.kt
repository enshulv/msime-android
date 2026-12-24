/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.engine

import app.msime.android.core.MsimeEngine

object OutputNative {
    @JvmStatic external fun nativeLoadConverter(directory: String): Long

    @JvmStatic external fun nativeUseConverter(handle: Long, converter: Long)

    @JvmStatic external fun nativeSetRegion(handle: Long, country: String)

    @JvmStatic external fun nativeConvertText(handle: Long, text: String): String
}

fun MsimeEngine.loadConversionTables(directory: String) {
    val converter = OutputNative.nativeLoadConverter(directory)
    withHandle { OutputNative.nativeUseConverter(it, converter) }
}

fun MsimeEngine.setRegion(country: String) = withHandle { OutputNative.nativeSetRegion(it, country) }

fun MsimeEngine.convertText(text: String): String = withHandle { OutputNative.nativeConvertText(it, text) }
