/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.content.Context
import app.msime.android.core.MsimeEngine
import app.msime.android.engine.pickedText
import app.msime.android.privacy.PrivacyGate
import app.msime.android.resources.optionalResources
import java.util.ServiceLoader

private const val CONTEXT_CHARACTERS = 64

class KeyboardHost(
    val context: Context,
    val engine: MsimeEngine,
    val contextBefore: () -> String,
    val browsing: () -> Boolean,
    val refresh: () -> Unit
)

interface KeyboardExtension {
    fun create(host: KeyboardHost): KeyboardFeature
}

fun committedContext(editor: EditorGateway, privacy: PrivacyGate): String =
    if (privacy.sensitive) "" else editor.committedBefore(CONTEXT_CHARACTERS)

fun KeyboardFeatures.install(
    context: Context,
    engine: MsimeEngine,
    editor: EditorGateway,
    privacy: PrivacyGate,
    panels: PanelHost,
    hardware: HardwareInput,
    refresh: () -> Unit
) {
    add(EnglishPhrasesFeature(engine, optionalResources(context)))
    add(languageModelFeature(context, engine))
    val host = KeyboardHost(
        context,
        engine,
        { if (privacy.sensitive) "" else committedContext(editor, privacy) + engine.pickedText() },
        { panels.surface is Surface.Expanded || hardware.browsing },
        refresh
    )
    ServiceLoader.load(KeyboardExtension::class.java, KeyboardExtension::class.java.classLoader)
        .forEach { add(it.create(host)) }
    engine.listChanged = {
        if (context.mainLooper.isCurrentThread) refresh() else context.mainExecutor.execute(refresh)
    }
}
