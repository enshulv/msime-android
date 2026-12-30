/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.engine

import app.msime.android.core.MsimeEngine

private object SingleCharacterNative {
    @JvmStatic external fun offered(handle: Long): Boolean

    @JvmStatic external fun shown(handle: Long): Boolean

    @JvmStatic external fun show(handle: Long, only: Boolean): Boolean

    @JvmStatic external fun append(handle: Long, on: Boolean): Boolean

    @JvmStatic external fun appends(handle: Long): Boolean
}

fun MsimeEngine.offersSingleCharacters(): Boolean = withHandle { SingleCharacterNative.offered(it) }

fun MsimeEngine.showsSingleCharacters(): Boolean = withHandle { SingleCharacterNative.shown(it) }

fun MsimeEngine.showSingleCharacters(only: Boolean): Boolean = withHandle { SingleCharacterNative.show(it, only) }

fun MsimeEngine.appendsCharacters(): Boolean = withHandle { SingleCharacterNative.appends(it) }

fun MsimeEngine.appendCharacters(on: Boolean): Boolean = withHandle { SingleCharacterNative.append(it, on) }
