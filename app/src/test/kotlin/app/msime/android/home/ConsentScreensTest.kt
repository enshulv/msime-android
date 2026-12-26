package app.msime.android.home

import android.content.Context
import android.content.Intent
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.CompoundButton
import android.widget.Spinner
import android.widget.TextView
import app.msime.android.net.NetFeature
import app.msime.android.online.AiAccountActivity
import app.msime.android.services.NetworkNotices
import app.msime.android.settings.SettingPage
import app.msime.android.settings.SettingsActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

private const val NEEDED = "需要确认后才会联网"

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN")
class ConsentScreensTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val preferences get() = context.getSharedPreferences("msime_settings", Context.MODE_PRIVATE)
    private val notices get() = NetworkNotices(context)

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun settings(page: SettingPage? = null) = Robolectric.buildActivity(
        SettingsActivity::class.java,
        Intent(context, SettingsActivity::class.java).apply {
            if (page != null) putExtra(SettingsActivity.EXTRA_PAGE, page.name)
        }
    ).setup().also { idle() }

    private fun cloudOnWithoutARecord() = preferences.edit().putBoolean("general.cloud_candidates", true).commit()

    private fun views(view: View): Sequence<View> = sequence {
        yield(view)
        if (view is ViewGroup) for (index in 0 until view.childCount) yieldAll(views(view.getChildAt(index)))
    }

    private fun SettingsActivity.switchBeside(title: String): CompoundButton {
        val labels = views(findViewById(android.R.id.content))
            .filter { it is TextView && it.text.toString() == title }
        return labels.firstNotNullOf { label ->
            generateSequence(label.parent as View) { it.parent as? View }
                .take(3)
                .firstNotNullOfOrNull { row -> views(row).filterIsInstance<CompoundButton>().singleOrNull() }
        }
    }

    @Test
    fun theSettingsFrontPageSaysWhatWaitsAndForgetsItAsSoonAsItIsAgreedTo() {
        cloudOnWithoutARecord()
        val screen = settings().get()
        assertTrue(screen.screen().toString(), "云候选" in screen.screen())
        screen.tap(NEEDED)
        assertTrue(dialogText(), "inputtools.google.com" in dialogText())
        decline()
        assertTrue(NEEDED in screen.screen())
        screen.tap(NEEDED)
        confirm()
        assertEquals(emptyList<NetFeature>(), notices.pending())
        assertFalse(screen.screen().toString(), NEEDED in screen.screen())
    }

    @Test
    fun aSettingsPageDropsAndRaisesTheLineWithItsSwitch() {
        cloudOnWithoutARecord()
        val screen = settings(SettingPage.ONLINE).get()
        assertTrue(NEEDED in screen.screen())
        screen.switchBeside("云候选").toggle()
        idle()
        assertFalse(screen.screen().toString(), NEEDED in screen.screen())
        screen.switchBeside("云候选").toggle()
        idle()
        confirm()
        assertFalse(screen.screen().toString(), NEEDED in screen.screen())
    }

    @Test
    fun agreeingSomewhereElseShowsOnComingBack() {
        cloudOnWithoutARecord()
        val page = settings()
        notices.accept(notices.offer(NetFeature.CLOUD))
        page.pause().resume()
        idle()
        assertFalse(page.get().screen().toString(), NEEDED in page.get().screen())
    }

    @Test
    fun theSyncPageSaysWhereItWouldUploadAndDropsTheLineOnceAgreed() {
        preferences.edit()
            .putString("sync.backend", "webdav")
            .putString("sync.webdav_url", "https://dav.example.com/me")
            .putBoolean("sync.enabled", true)
            .commit()
        val screen = Robolectric.buildActivity(SyncActivity::class.java).setup().get()
        screen.tap(NEEDED)
        assertTrue(dialogText(), "dav.example.com" in dialogText())
        confirm()
        assertFalse(screen.screen().toString(), NEEDED in screen.screen())
    }

    @Test
    fun theSyncDialogRecordsOnlyTheAddressItShowed() {
        preferences.edit()
            .putString("sync.backend", "webdav")
            .putString("sync.webdav_url", "https://shown.example/me")
            .putBoolean("sync.enabled", true)
            .commit()
        val screen = Robolectric.buildActivity(SyncActivity::class.java).setup().get()
        screen.tap(NEEDED)
        preferences.edit().putString("sync.webdav_url", "https://unseen.example/me").commit()
        confirm()
        assertEquals(listOf(NetFeature.SYNC), notices.pending())
        assertTrue(dialogText(), "unseen.example" in dialogText())
        decline()
        assertEquals(listOf(NetFeature.SYNC), notices.pending())
    }

    @Test
    fun theSyncDialogNamesTheHostTheRequestsGoToAndNotWhatTheAddressLooksLike() {
        preferences.edit()
            .putString("sync.backend", "webdav")
            .putString("sync.webdav_url", "https://dav.good.example@other.example/")
            .putBoolean("sync.enabled", true)
            .commit()
        val screen = Robolectric.buildActivity(SyncActivity::class.java).setup().get()
        screen.tap(NEEDED)
        assertTrue(dialogText(), "other.example" in dialogText())
        assertFalse(dialogText(), "dav.good.example" in dialogText())
    }

    @Test
    fun theAiAccountDialogRecordsOnlyTheAddressItShowed() {
        preferences.edit()
            .putString("ai_assistant.provider", "custom")
            .putString("ai_assistant.endpoint_custom", "https://shown.example/v1")
            .commit()
        val screen = aiAccount()
        screen.tap(NEEDED)
        assertTrue(dialogText(), "候选词" in dialogText())
        preferences.edit().putString("ai_assistant.endpoint_custom", "https://unseen.example/v1").commit()
        confirm()
        assertEquals(listOf(NetFeature.AI), notices.pending())
        assertTrue(dialogText(), "unseen.example" in dialogText())
    }

    @Test
    fun declineToChangeProviderAndThePageStillShowsTheOldOne() {
        val screen = aiAccount()
        val spinner = views(screen.findViewById(android.R.id.content)).filterIsInstance<Spinner>()
            .first { it.tag == "provider" }
        val before = spinner.selectedItemPosition
        val other = (0 until spinner.count).first { spinner.getItemAtPosition(it) == "openai" }
        spinner.setSelection(other)
        idle()
        decline()
        assertEquals(before, spinner.selectedItemPosition)
    }

    @Test
    fun savingANewAddressRaisesTheLineAtOnce() {
        preferences.edit()
            .putString("ai_assistant.provider", "custom")
            .putString("ai_assistant.endpoint_custom", "https://first.example/v1")
            .commit()
        notices.accept(notices.offer(NetFeature.AI))
        val screen = aiAccount()
        assertFalse(NEEDED in screen.screen())
        val content = screen.findViewById<View>(android.R.id.content)
        views(content).filterIsInstance<TextView>().first { it.tag == "endpoint" }.text = "https://second.example/v1"
        views(content).first { it.tag == "save" }.performClick()
        idle()
        assertTrue(screen.screen().toString(), NEEDED in screen.screen())
    }

    private fun aiAccount(): AiAccountActivity {
        preferences.edit().putBoolean("ai_assistant.enabled", true).commit()
        return Robolectric.buildActivity(AiAccountActivity::class.java).setup().get().also { idle() }
    }

    @Test
    fun theAiAccountPageLineAsksAndGoesAway() {
        val screen = aiAccount()
        val host = notices.destinations(NetFeature.AI).single().host
        screen.tap(NEEDED)
        assertTrue(dialogText(), host in dialogText())
        confirm()
        assertFalse(screen.screen().toString(), NEEDED in screen.screen())
    }

    @Test
    fun agreeingWhileChoosingAProviderTakesTheAiAccountLineDownToo() {
        val screen = aiAccount()
        assertTrue(NEEDED in screen.screen())
        val spinner = views(screen.findViewById(android.R.id.content)).filterIsInstance<Spinner>()
            .first { it.tag == "provider" }
        val other = (0 until spinner.count).first { spinner.getItemAtPosition(it) == "openai" }
        spinner.onItemSelectedListener!!.onItemSelected(spinner, null, other, 0L)
        idle()
        confirm()
        assertFalse(screen.screen().toString(), NEEDED in screen.screen())
    }
}
