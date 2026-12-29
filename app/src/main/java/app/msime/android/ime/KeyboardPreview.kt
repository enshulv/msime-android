/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.util.AttributeSet
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import app.msime.android.R
import app.msime.android.core.MsimeEngine
import app.msime.android.input.InputFeedbacks
import app.msime.android.keyboard.CandidateView
import app.msime.android.keyboard.KeyboardView
import app.msime.android.keyboard.PreeditChip
import app.msime.android.keyboard.SoundEffect
import app.msime.android.keyboard.SwipeTable
import app.msime.android.panels.ToolbarView
import app.msime.android.settings.PreviewSettingsContext
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.ToolbarSettings
import app.msime.android.settings.read
import app.msime.android.settings.ui.SettingsPreview
import kotlin.math.roundToInt

private const val UPRIGHT_ROOM_SHARE = 0.65f
private const val SIDEWAYS_ROOM_SHARE = 0.4f
private const val SMALLEST_DP = 96f
private const val KEYBOARD_PADDING_DP = 5f

class KeyboardPreview(context: Context, attrs: AttributeSet?) :
    ViewGroup(context, attrs),
    SettingsPreview {
    private class Drawn(val root: View, val settings: SettingsStore, val chrome: KeyboardChrome)

    private val pending = HashMap<String, Int>()
    private var drawn: Drawn? = null
    private var reserved = 0

    init {
        contentDescription = context.getString(R.string.keyboard_preview)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
    }

    override fun show(pending: Map<String, Int>) {
        this.pending.clear()
        this.pending.putAll(pending)
        val current = drawn ?: build().also { drawn = it }
        restyle(current)
        requestLayout()
    }

    override fun reserve(tallest: Map<String, Int>) {
        show(tallest)
        val root = drawn?.root ?: return
        root.measure(
            MeasureSpec.makeMeasureSpec(resources.displayMetrics.widthPixels, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        )
        reserved = root.measuredHeight
    }

    override fun automaticHeightPercent(): Int {
        val layout = layoutFor(false, MsimeEngine.MODE_CHINESE, SettingsStore(context).keyboardType(), false)
        val metrics = resources.displayMetrics
        var height = (layout.heightDp + KEYBOARD_PADDING_DP) * metrics.density
        if (resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) {
            height = minOf(height, metrics.heightPixels * KeyboardView.LANDSCAPE_SHARE)
        }
        return (height * 100 / metrics.heightPixels).roundToInt()
    }

    override fun tryOut(key: String, from: View) {
        InputFeedbacks.init(context)
        val settings = SettingsStore(context)
        when (key) {
            SettingKeys.AndroidSoundVolume.KEY -> InputFeedbacks.sound(context, SoundEffect.STANDARD)
            SettingKeys.AndroidVibrateMs.KEY -> InputFeedbacks.haptic(from, false)
            SettingKeys.AndroidVibrateLongMs.KEY -> InputFeedbacks.haptic(from, true)
            SettingKeys.AndroidVibrateAmplitude.KEY -> InputFeedbacks.haptic(from, settings.vibrateMs() == 0)
        }
    }

    private fun build(): Drawn {
        val configuration = Configuration(resources.configuration)
        val system = Resources.getSystem().configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        configuration.uiMode = configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv() or system
        val readOnly = PreviewSettingsContext(context.createConfigurationContext(configuration), pending)
        val themed = ContextThemeWrapper(readOnly, R.style.Theme_Msime)
        val root = LayoutInflater.from(themed).inflate(R.layout.ime_input, this, false)
        root.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        addView(root)
        val settings = SettingsStore(themed)
        val chrome = KeyboardChrome(settings, { error("the preview has no engine") }, NoHost, { true })
        chrome.attach(root)
        return Drawn(root, settings, chrome)
    }

    private fun restyle(current: Drawn) {
        val root = current.root
        val settings = current.settings
        val keyboard: KeyboardView = root.findViewById(R.id.keyboard_view)
        val candidates: CandidateView = root.findViewById(R.id.candidate_view)
        val chip: PreeditChip = root.findViewById(R.id.preedit_chip)
        keyboard.refreshColors()
        candidates.refreshColors()
        chip.refreshColors()
        keyboard.setLayout(layoutFor(false, MsimeEngine.MODE_CHINESE, settings.keyboardType(), false))
        keyboard.showLanguage(MsimeEngine.MODE_CHINESE)
        current.chrome.apply()
        swipeSymbols(settings, keyboard)
        SkinSurfaces().apply(root, null)
        root.findViewById<ToolbarView>(R.id.toolbar).visibility = GONE
        sample(settings, chip, candidates)
    }

    private fun swipeSymbols(settings: SettingsStore, keyboard: KeyboardView) {
        val customised = settings.keyboardType() == SettingsStore.KEYBOARD_26
        val table = if (customised) ToolbarSettings(settings).pinyinSwipeSymbols() else emptyMap()
        keyboard.setSwipeSymbols(
            SwipeTable(table),
            settings.showsChinesePunctuation(),
            settings.read(SettingKeys.AndroidFullWidth)
        )
    }

    private fun sample(settings: SettingsStore, chip: PreeditChip, candidates: CandidateView) {
        val spelling = resources.getString(R.string.keyboard_preview_spelling)
        val label = PreeditStyle.read(settings).label(MsimeEngine.MODE_CHINESE, spelling)
        chip.setText(label)
        chip.visibility = if (label == null) GONE else VISIBLE
        val words = resources.getStringArray(R.array.keyboard_preview_candidates)
        candidates.setCandidates(
            spelling,
            words.mapIndexed { index, word -> MsimeEngine.Candidate(word, "", "preview", index) }
        )
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val root = drawn?.root ?: return setMeasuredDimension(width, 0)
        root.measure(
            MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        )
        val room = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED) {
            resources.displayMetrics.heightPixels
        } else {
            MeasureSpec.getSize(heightMeasureSpec)
        }
        val upright = resources.configuration.orientation != Configuration.ORIENTATION_LANDSCAPE
        val allowed = (room * if (upright) UPRIGHT_ROOM_SHARE else SIDEWAYS_ROOM_SHARE).toInt()
        val wanted = if (upright) minOf(allowed, reserved) else allowed
        setMeasuredDimension(width, if (allowed < SMALLEST_DP * resources.displayMetrics.density) 0 else wanted)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        val root = drawn?.root ?: return
        val natural = root.measuredHeight
        root.layout(0, 0, root.measuredWidth, natural)
        val scale = if (natural == 0) 1f else minOf(1f, height.toFloat() / natural)
        root.pivotX = 0f
        root.pivotY = 0f
        root.scaleX = scale
        root.scaleY = scale
        root.translationX = (width - root.measuredWidth * scale) / 2f
        root.translationY = height - natural * scale
    }

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean = true

    @Suppress("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean = true

    override fun onInterceptHoverEvent(event: MotionEvent): Boolean = true

    override fun getAccessibilityClassName(): CharSequence = ImageView::class.java.name

    private object NoHost : KeyboardChrome.Host {
        override fun ready() = false

        override fun refresh() = Unit

        override fun toolbarBuilt(toolbar: ViewGroup) = Unit

        override fun openMenu() = Unit

        override fun openSettings() = Unit

        override fun openDictionary() = Unit

        override fun openClipboard() = Unit

        override fun openEmoji() = Unit

        override fun openSymbols() = Unit

        override fun closePanels() = Unit

        override fun hideKeyboard() = Unit
    }
}
