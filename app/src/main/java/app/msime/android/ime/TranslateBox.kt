/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.content.Intent
import android.inputmethodservice.InputMethodService
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.FrameLayout
import app.msime.android.R
import app.msime.android.core.MenuPanel
import app.msime.android.core.MsimeEngine
import app.msime.android.net.NetFeature
import app.msime.android.panels.TranslateBoxView
import app.msime.android.panels.composingRange
import app.msime.android.privacy.PrivacyGate
import app.msime.android.privacy.isPasswordField
import app.msime.android.services.NetworkNotices
import app.msime.android.services.translation.LiveTranslation
import app.msime.android.services.translation.LiveTranslator
import app.msime.android.services.translation.Passage
import app.msime.android.services.translation.guessLanguage
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsActivity
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.choose
import app.msime.android.settings.read

class TranslateBox(
    private val service: InputMethodService,
    private val settings: SettingsStore,
    privacy: PrivacyGate,
    private val editor: EditorGateway,
    app: EditorGateway,
    private val host: Host
) : KeyboardFeature,
    EditorGateway.OwnField,
    TranslateBoxView.Listener {
    interface Host {
        val input: InputController

        val mode: Int

        fun targetChanging()

        fun targetChanged()

        fun enterChanged()

        fun choose(heading: Int, items: List<MenuPanel.Item>)

        fun chosen()

        fun boxSelection(start: Int, end: Int, composingStart: Int, composingEnd: Int)
    }

    private val handler = Handler(Looper.getMainLooper())
    private val client = translationClient(service, settings, privacy)
    private val services = translationServices(service, settings)
    private val live = LiveTranslator(services, client::send, handler.asScheduler(), ::translated)
    private val languages = TranslateLanguages(settings)
    private val notices = NetworkNotices(service)
    private val translation = AppTranslation(app)
    private val settling = Runnable(::settle)

    private var container: FrameLayout? = null
    private var box: TranslateBoxView? = null
    private var typing = false
    private var confirming = false
    private var handled: Int? = null
    private var field: AppField? = null

    private data class AppField(
        val app: String?,
        val id: Int,
        val name: String?,
        val hint: String?,
        val label: String?
    ) {
        constructor(info: EditorInfo) :
            this(info.packageName, info.fieldId, info.fieldName, info.hintText?.toString(), info.label?.toString())
    }

    override val view: View get() = checkNotNull(box).field

    override val info: EditorInfo
        get() {
            val outside = service.currentInputEditorInfo
            return EditorInfo().also {
                it.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                it.packageName = outside?.packageName
                it.imeOptions = if (typed.isEmpty()) outside?.imeOptions ?: 0 else EditorInfo.IME_ACTION_DONE
            }
        }

    private val typed: String get() = box?.takeIf { typing }?.field?.text?.toString().orEmpty()

    fun toggle() {
        if (box != null) return close()
        val info = service.currentInputEditorInfo
        if (info == null || !translatable(info)) return service.toast(service.getString(R.string.translate_not_here))
        field = AppField(info)
        services.refresh()
        if (allowed()) begin() else explain()
    }

    fun close() {
        if (typing) {
            host.targetChanging()
            host.input.leaveForSwitch()
            translation.keep()
            stop()
            host.input.inputStarted(service.currentInputEditorInfo, false)
            host.targetChanged()
        }
        show(null)
    }

    fun hidden() {
        if (box != null) close()
    }

    fun appMoved(start: Int, end: Int, composingEnd: Int): Boolean {
        if (!typing) return false
        if (translation.leftBehind(start, end, composingEnd) && typed.isNotEmpty()) {
            translation.keep()
            empty()
        }
        return true
    }

    fun unclaimed(event: KeyEvent?): Boolean? {
        if (event == null || box == null) return null
        if (event.keyCode == KeyEvent.KEYCODE_BACK) {
            close()
            return true
        }
        if (!typing || event.isCtrlPressed || event.isAltPressed || event.isMetaPressed) return null
        val typed = event.unicodeChar.takeIf { it > ' '.code - 1 }
        if (typed != null) {
            host.input.literal(String(Character.toChars(typed)))
            return true
        }
        if (event.keyCode == KeyEvent.KEYCODE_DEL &&
            this.typed.isNotEmpty()
        ) {
            return editor.deleteCharacter().let { true }
        }
        return pressed(event).takeIf { it }
    }

    override fun attached(root: View) {
        container = root.findViewById(R.id.translate_box)
        rebuild()
    }

    override fun toolbarBuilt(toolbar: ViewGroup) = followTheme()

    override fun inputViewStarted() = followTheme()

    override fun inputStarted(info: EditorInfo?, restarting: Boolean) {
        services.refresh()
        if (box == null) return
        if (info != null && stays(info, restarting)) {
            translation.unlink()
            if (typed.isEmpty()) translation.anchor()
            return
        }
        if (typing) {
            host.targetChanging()
            host.input.leaveForSwitch()
            translation.forget()
            stop()
        }
        show(null)
    }

    private fun stays(info: EditorInfo, restarting: Boolean): Boolean {
        val same = AppField(info) == field && (restarting || info.fieldId > 0)
        return same && translatable(info) && (typed.isEmpty() || translation.survives())
    }

    override fun destroyed() {
        handler.removeCallbacks(settling)
        live.forget()
        client.cancelAll()
    }

    override fun act(): Boolean {
        settle()
        if (typed.isEmpty()) return false
        confirming = true
        live.hurry()
        translated()
        return true
    }

    override fun pressed(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_UP) return (event.keyCode == handled).also { handled = null }
        settle()
        val taken = typed.isNotEmpty() && take(event.keyCode)
        handled = event.keyCode.takeIf { taken }
        return taken
    }

    private fun take(code: Int): Boolean {
        val field = checkNotNull(box).field
        when (code) {
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> return act()
            KeyEvent.KEYCODE_DPAD_LEFT -> field.setSelection(stepped(field.selectionStart, -1))
            KeyEvent.KEYCODE_DPAD_RIGHT -> field.setSelection(stepped(field.selectionEnd, 1))
            KeyEvent.KEYCODE_MOVE_HOME -> field.setSelection(0)
            KeyEvent.KEYCODE_MOVE_END -> field.setSelection(field.length())
            KeyEvent.KEYCODE_DEL, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> Unit
            else -> return false
        }
        return true
    }

    private fun stepped(from: Int, by: Int): Int =
        if (from + by in 0..typed.length) typed.offsetByCodePoints(from, by) else from

    override fun onBack() = close()

    override fun onClear() = empty()

    override fun onRetry() = live.hurry()

    override fun onEdited() {
        confirming = false
        handler.removeCallbacks(settling)
        handler.post(settling)
    }

    override fun onSource() =
        offer(R.string.translate_source_title, listOf(AUTO) + LANGUAGES.keys, languages.original, languages::from)

    override fun onTarget() =
        offer(R.string.translate_target_title, LANGUAGES.keys.toList(), languages.target, languages::to)

    override fun onSwap() {
        settle()
        val done = (live.state as? LiveTranslation.Done)?.text
        languages.swap(guessLanguage(finished()))
        if (!done.isNullOrBlank()) {
            host.input.leaveForSwitch()
            box?.field?.let {
                it.setText(done)
                it.setSelection(it.length())
            }
        }
        settle()
    }

    private fun begin() {
        host.targetChanging()
        host.input.leaveForSwitch()
        translation.anchor()
        val view = TranslateBoxView(themed(), this)
        show(view)
        typing = true
        editor.moveInto(this)
        view.field.requestFocus()
        host.input.inputStarted(info, false)
        showLanguages()
        host.targetChanged()
    }

    private fun stop() {
        typing = false
        confirming = false
        handler.removeCallbacks(settling)
        live.forget()
        editor.moveInto(null)
    }

    private fun show(view: TranslateBoxView?) {
        box = view
        val container = container ?: return
        container.removeAllViews()
        view?.let(container::addView)
        container.visibility = if (view == null) View.GONE else View.VISIBLE
        if (view == null) field = null
    }

    private fun themed() = checkNotNull(container).context

    private fun followTheme() {
        if (box?.matchesTheme == false) rebuild()
    }

    private fun rebuild() {
        val old = box ?: return
        if (!typing) return explain()
        if (old.field.composingRange != null) host.input.leaveForSwitch()
        val view = TranslateBoxView(themed(), this)
        view.field.setText(old.field.text.toString())
        view.field.setSelection(old.field.selectionStart, old.field.selectionEnd)
        show(view)
        editor.moveInto(this)
        view.field.requestFocus()
        showLanguages()
        showProgress()
    }

    private fun allowed(): Boolean = settings.read(SettingKeys.AndroidTranslateBox) &&
        notices.agreed(NetFeature.TYPED_TRANSLATION) && live.available(provider)

    private fun explain() {
        val view = TranslateBoxView(themed(), this)
        val offer = notices.offer(NetFeature.TYPED_TRANSLATION)
        val service = service.resources
        val name = service.getString(PROVIDERS.getValue(provider))
        val decline = service.getString(R.string.translate_decline) to ::close
        val notice = if (offer.hosts.isEmpty() || !live.available(provider)) {
            TranslateBoxView.Notice(
                service.getString(R.string.translate_unready, name),
                listOf(decline, service.getString(R.string.translate_settings) to ::openSettings)
            )
        } else {
            val proxy = offer.proxy?.let { service.getString(R.string.translate_offer_proxy, it) }.orEmpty()
            TranslateBoxView.Notice(
                service.getString(R.string.translate_offer, name, offer.hosts.joinToString()) + proxy,
                listOf(
                    decline,
                    service.getString(R.string.translate_other) to ::openSettings,
                    service.getString(R.string.translate_accept) to {
                        if (notices.accept(offer)) {
                            settings.setBool(SettingKeys.AndroidTranslateBox.STORAGE, true)
                            begin()
                        } else {
                            explain()
                        }
                    }
                )
            )
        }
        view.explain(notice)
        show(view)
    }

    private fun openSettings() {
        close()
        service.startActivity(
            Intent(service, SettingsActivity::class.java)
                .putExtra(SettingsActivity.EXTRA_DESIGN_PAGE, "translation")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    private fun settle() {
        handler.removeCallbacks(settling)
        val field = box?.takeIf { typing }?.field ?: return
        val composing = field.composingRange
        host.boxSelection(
            field.selectionStart,
            field.selectionEnd,
            composing?.first ?: -1,
            composing?.let { it.last + 1 } ?: -1
        )
        ask()
        host.enterChanged()
    }

    private fun ask() {
        if (!typing) return
        val text = finished()
        live.show(Passage(text, provider, languages.original, languages.target).takeIf { text.isNotBlank() })
        showLanguages()
    }

    private fun finished(): String {
        val field = checkNotNull(box).field
        val composing = field.composingRange?.takeIf { host.mode != MsimeEngine.MODE_ENGLISH }
        val whole = field.text.toString()
        return composing?.let { whole.removeRange(it) }?.toString() ?: whole
    }

    private fun empty() {
        host.input.leaveForSwitch()
        confirming = false
        box?.field?.setText("")
        settle()
    }

    private fun translated() {
        showProgress()
        when (val state = live.state) {
            LiveTranslation.Nothing -> if (typing) translation.write("")
            is LiveTranslation.Done -> arrived(state.text)
            LiveTranslation.Working, LiveTranslation.Failed -> Unit
        }
    }

    private fun arrived(text: String) {
        translation.write(text)
        if (!confirming) return
        translation.keep()
        empty()
    }

    private fun showProgress() = box?.show(
        when (live.state) {
            LiveTranslation.Working -> TranslateBoxView.Progress.WORKING
            LiveTranslation.Failed -> TranslateBoxView.Progress.FAILED
            else -> TranslateBoxView.Progress.NONE
        }
    )

    private val provider: String get() = settings.choose(SettingKeys.AndroidTranslateBoxProvider)

    private fun showLanguages() {
        val heard = if (languages.original == AUTO) guessLanguage(finished())?.let(::named) else null
        val from = heard?.let { service.getString(R.string.translate_detected, it) } ?: named(languages.original)
        box?.showLanguages(from, named(languages.target))
    }

    private fun named(language: String): String =
        service.getString(if (language == AUTO) R.string.translate_auto else LANGUAGES.getValue(language))

    private fun offer(heading: Int, choices: List<String>, current: String, pick: (String) -> Unit) = host.choose(
        heading,
        choices.map { language ->
            MenuPanel.Item(named(language), null, chosen = language == current) {
                pick(language)
                settle()
                host.chosen()
            }
        }
    )

    private fun translatable(info: EditorInfo): Boolean =
        info.inputType and InputType.TYPE_MASK_CLASS == InputType.TYPE_CLASS_TEXT &&
            !isPasswordField(info.inputType) &&
            info.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING == 0

    private companion object {
        val LANGUAGES = linkedMapOf(
            "zh" to R.string.language_zh,
            "en" to R.string.language_en,
            "ja" to R.string.language_ja,
            "ko" to R.string.language_ko,
            "fr" to R.string.language_fr,
            "de" to R.string.language_de,
            "es" to R.string.language_es,
            "ru" to R.string.language_ru,
            "it" to R.string.language_it,
            "th" to R.string.language_th,
            "vi" to R.string.language_vi
        )
        val PROVIDERS = mapOf(
            "bilibili" to R.string.translate_by_bilibili,
            "tencent" to R.string.translate_by_tencent,
            "aliyun" to R.string.translate_by_aliyun,
            "niutrans" to R.string.translate_by_niutrans,
            "custom" to R.string.translate_by_custom,
            "ai" to R.string.translate_by_ai
        )
    }
}
