package app.msime.android.service

import android.app.Activity
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import app.msime.android.R
import app.msime.android.core.MsimeEngine
import app.msime.android.panels.ToolDrawable
import app.msime.android.panels.ToolStates
import app.msime.android.panels.ToolbarTool
import app.msime.android.panels.ToolbarView
import app.msime.android.panels.face
import app.msime.android.settings.SettingKeys
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

private val traditional = ToolStates(traditional = true)

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h800dp-mdpi")
class ToolbarStateServiceTest {
    @Before
    fun theScriptSwitchIsOnTheToolbar() {
        settingsPreferences().edit().putString("android.toolbar_tools", "clipboard,emoji,phrases,trad").commit()
    }

    private fun View.all(): List<View> = listOf(this) +
        (this as? ViewGroup)?.let { g -> (0 until g.childCount).flatMap { g.getChildAt(it).all() } }.orEmpty()

    private fun ServiceHarness.toolbar(): ToolbarView = rootView.findViewById(R.id.toolbar)

    private fun ServiceHarness.button(name: String): ImageView =
        toolbar().all().first { it.contentDescription?.startsWith(name) == true } as ImageView

    private fun ServiceHarness.spoken(name: String) = button(name).contentDescription.toString()

    private fun ServiceHarness.icon(name: String) = (button(name).drawable as ToolDrawable).icon

    private fun store(tools: String) = settingsPreferences().edit().putString("android.toolbar_tools", tools).commit()

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun ServiceHarness.shortcut(code: Int) {
        val meta = KeyEvent.META_CTRL_ON or KeyEvent.META_SHIFT_ON
        service.onKeyDown(code, KeyEvent(0, 0, KeyEvent.ACTION_DOWN, code, 0, meta))
        service.onKeyUp(code, KeyEvent(0, 0, KeyEvent.ACTION_UP, code, 0, meta))
        idle()
    }

    private fun ServiceHarness.putOnScreen() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().visible().get()
        activity.setContentView(rootView)
        idle()
    }

    @Test
    fun tappingSwapsTheFaceAndSpeaksTheNewStateWithoutAPopUp() {
        store("trad,punct,width")
        val harness = ServiceHarness()
        val script = harness.button("简繁")
        ShadowToast.reset()
        script.performClick()
        assertSame(script, harness.button("简繁"))
        assertEquals("简繁，繁体", harness.spoken("简繁"))
        assertEquals(ToolbarTool.TRAD.face(traditional).icon, harness.icon("简繁"))
        harness.button("中英标点").performClick()
        assertEquals("中英标点，英文标点", harness.spoken("中英标点"))
        harness.button("全半角").performClick()
        assertEquals("全半角，全角", harness.spoken("全半角"))
        assertNull(ShadowToast.getLatestToast())
    }

    @Test
    fun everyTapCountsEvenWhileTheFaceIsStillChanging() {
        store("trad")
        val harness = ServiceHarness()
        repeat(3) { harness.button("简繁").performClick() }
        assertEquals("简繁，繁体", harness.spoken("简繁"))
        assertEquals(true, settingsPreferences().getBoolean(SettingKeys.InputCharacterSet.STORAGE, false))
    }

    @Test
    fun aChangeMadeElsewhereShowsUpOnTheBar() {
        store("trad,width,punct,one_handed")
        val harness = ServiceHarness()
        settingsPreferences().edit()
            .putBoolean(SettingKeys.InputCharacterSet.STORAGE, true)
            .putBoolean(SettingKeys.AndroidFullWidth.STORAGE, true)
            .putString("input.punctuation_lock", "english")
            .putString("android.one_handed", "left")
            .commit()
        idle()
        assertEquals("简繁，繁体", harness.spoken("简繁"))
        assertEquals("全半角，全角", harness.spoken("全半角"))
        assertEquals("中英标点，英文标点", harness.spoken("中英标点"))
        assertEquals("单手模式，靠左", harness.spoken("单手模式"))
    }

    @Test
    fun aRestoredToolbarArrangementShowsUpWithoutReopeningTheKeyboard() {
        val harness = ServiceHarness()
        store("width")
        idle()
        assertEquals("全半角，半角", harness.spoken("全半角"))
    }

    @Test
    fun aShortcutStillSaysTheStateWhenTheBarIsNotOnScreen() {
        RuntimeEnvironment.setQualifiers("+keysexposed-qwerty")
        store("trad")
        val harness = ServiceHarness()
        ShadowToast.reset()
        harness.shortcut(KeyEvent.KEYCODE_F)
        assertEquals("繁体输出", ShadowToast.getTextOfLatestToast())
        assertEquals("简繁，繁体", harness.spoken("简繁"))
    }

    @Test
    fun aShortcutStaysQuietWhenTheBarAlreadyShowsIt() {
        RuntimeEnvironment.setQualifiers("+keysexposed-qwerty")
        store("trad")
        val harness = ServiceHarness()
        harness.putOnScreen()
        ShadowToast.reset()
        harness.shortcut(KeyEvent.KEYCODE_F)
        assertEquals("简繁，繁体", harness.spoken("简繁"))
        assertNull(ShadowToast.getLatestToast())
    }

    @Test
    fun theFunctionMenuDrawsTheSameFacesAndSwitchesThemWithoutAPopUp() {
        val harness = ServiceHarness()
        harness.openMenuPanel()
        fun tile(title: String) =
            harness.menuPanel.all().first { it.contentDescription?.startsWith(title) == true } as ViewGroup
        fun face(title: String) = ((tile(title).getChildAt(0) as ImageView).drawable as ToolDrawable).icon
        assertEquals(ToolbarTool.TRAD.face(ToolStates()).icon, face("简体输出"))
        assertEquals(ToolbarTool.CLIPBOARD.face(ToolStates()).icon, face("剪贴板"))
        ShadowToast.reset()
        tile("简体输出").performClick()
        assertEquals(ToolbarTool.TRAD.face(traditional).icon, face("繁体输出"))
        assertEquals("简繁，繁体", harness.spoken("简繁"))
        assertNull(ShadowToast.getLatestToast())
    }
}
