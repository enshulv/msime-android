package app.msime.android.service

import android.view.View
import android.view.ViewGroup
import app.msime.android.R
import app.msime.android.core.MsimeInputService
import app.msime.android.net.NetFeature
import app.msime.android.panels.ToolbarView
import app.msime.android.services.NetworkNotices
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

private const val NEEDED = "需要确认后才会联网"

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h800dp-mdpi")
class ConsentToolbarTest {
    private fun ServiceHarness.toolbar(): ToolbarView = (
        MsimeInputService::class.java.getDeclaredField("rootView")
            .also { it.isAccessible = true }
            .get(service) as View
        ).findViewById(R.id.toolbar)

    private fun ServiceHarness.hints(): List<View> {
        val bar: ViewGroup = toolbar()
        return (0 until bar.childCount).map(bar::getChildAt).filter { it.contentDescription == NEEDED }
    }

    private fun ServiceHarness.restart() = service.onStartInputView(service.currentInputEditorInfo, false)

    @Test
    fun theMarkShowsOnlyWhileSomethingWaitsAndOpensTheSettings() {
        val harness = ServiceHarness()
        assertEquals(0, harness.hints().size)
        settingsPreferences().edit().putBoolean("general.cloud_candidates", true).commit()
        harness.restart()
        harness.hints().single().performClick()
        val application = RuntimeEnvironment.getApplication()
        assertEquals(
            "app.msime.android.settings.SettingsActivity",
            shadowOf(application).nextStartedActivity.component?.className
        )
        NetworkNotices(application).accept(NetworkNotices(application).offer(NetFeature.CLOUD))
        harness.restart()
        assertEquals(0, harness.hints().size)
    }
}
