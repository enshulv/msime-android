/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.content.Context
import android.os.Looper
import android.text.InputType
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import app.msime.android.core.MsimeEngine
import app.msime.android.core.MsimeInputService
import app.msime.android.ime.InputController
import app.msime.android.ime.KeyboardWindow
import app.msime.android.ime.LanguageState
import app.msime.android.ime.ServiceHardwareSurface
import app.msime.android.keyboard.CandidateView
import app.msime.android.keyboard.KeyAction
import app.msime.android.keyboard.KeyboardLayouts
import app.msime.android.testing.EndOfTest
import java.lang.reflect.Proxy
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

val application: Context get() = RuntimeEnvironment.getApplication()

fun settingsPreferences() = application.getSharedPreferences("msime_settings", Context.MODE_PRIVATE)

class RecordingWindow : KeyboardWindow {
    var requests = 0
        private set

    override var shown = false
        private set

    override fun requestShow() {
        requests++
        shown = true
    }
}

class ServiceHarness(inputType: Int = InputType.TYPE_CLASS_TEXT) {
    val edits = mutableListOf<String>()

    val window = RecordingWindow()

    private var settled = ""
    private var composing = ""

    val screen: String get() = settled + composing

    fun editorLetsGoOfComposing() {
        settled += composing
        composing = ""
    }

    val service: MsimeInputService = Robolectric.buildService(MsimeInputService::class.java).create().get()

    init {
        EndOfTest.release { if (field("engine") != null) service.onDestroy() }
        var waited = 0
        while (field("engineReady") != true) {
            check(waited++ < 600) { "engine did not load" }
            Thread.sleep(50)
        }
        shadowOf(Looper.getMainLooper()).idle()
        hardwareSurface().window = window
        val info = EditorInfo().also { it.inputType = inputType }
        set("mStartedInputConnection", recorder())
        set("mInputEditorInfo", info)
        service.onCreateInputView()
        service.onStartInput(info, false)
        service.onStartInputView(info, false)
        edits.clear()
    }

    val engine: MsimeEngine get() = field("engine") as MsimeEngine

    val input: InputController get() = field("input") as InputController

    val languageMode: Int get() = (field("languages") as LanguageState).mode

    val committed: List<String>
        get() = edits.filter { it.startsWith("commitText ") }.map { it.removePrefix("commitText ") }

    fun press(action: KeyAction, gesture: Int = KeyboardLayouts.ACTION_TAP) =
        service.onKey(KeyboardLayouts.Key("", action), gesture)

    fun enterField(type: Int, options: Int = 0) {
        val info = EditorInfo().also {
            it.inputType = type
            it.imeOptions = options
        }
        set("mInputEditorInfo", info)
        service.onStartInput(info, false)
        service.onStartInputView(info, false)
    }

    fun type(text: String) = text.forEach { press(KeyAction.Letter(it)) }

    private fun hardwareSurface() = (field("hardwareSurface\$delegate") as Lazy<*>).value as ServiceHardwareSurface

    private fun recorder() = Proxy.newProxyInstance(
        InputConnection::class.java.classLoader,
        arrayOf(InputConnection::class.java)
    ) { _, method, args ->
        when (method.name) {
            "commitText" -> {
                edits.add("commitText ${args!![0]}")
                settled += args[0]
                composing = ""
            }

            "setComposingText" -> {
                edits.add("setComposingText ${args!![0]}")
                composing = args[0].toString()
            }

            "finishComposingText" -> editorLetsGoOfComposing()

            "deleteSurroundingText" -> {
                edits.add("delete ${args!![0]}")
                settled = settled.dropLast(args[0] as Int)
            }

            "sendKeyEvent" -> (args!![0] as KeyEvent).let {
                if (it.action == KeyEvent.ACTION_DOWN) edits.add("key ${it.keyCode}")
            }
        }
        when (method.returnType) {
            Boolean::class.javaPrimitiveType -> true
            Int::class.javaPrimitiveType -> 0
            else -> null
        }
    } as InputConnection

    private fun declared(name: String) = generateSequence<Class<*>>(service.javaClass) { it.superclass }
        .flatMap { it.declaredFields.asSequence() }
        .first { it.name == name }
        .also { it.isAccessible = true }

    private fun field(name: String): Any? = declared(name).get(service)

    private fun set(name: String, value: Any?) = declared(name).set(service, value)

    val candidateStrip: CandidateView get() = field("candidateView") as CandidateView
}
