package app.msime.android.community

import app.msime.android.net.COMMUNITY_ADDRESS
import app.msime.android.net.NetFeature
import app.msime.android.services.NetworkNotices
import app.msime.android.settings.NetworkConsent
import app.msime.android.settings.SettingsStore
import app.msime.android.testing.FakeContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CommunityConsentTest {
    private val context = FakeContext()
    private val notices = NetworkNotices(SettingsStore(context), NetworkConsent(context))

    @Test
    fun theOnlyPlaceItGoesIsTheCommunityService() {
        assertEquals(listOf("api.msime.app"), notices.offer(NetFeature.COMMUNITY).hosts)
    }

    @Test
    fun nothingElsewhereAsksForItBecauseThereIsNoSwitch() {
        assertFalse(notices.pending(NetFeature.COMMUNITY))
        assertFalse(NetFeature.COMMUNITY in notices.pending())
    }

    @Test
    fun theGateOpensOnlyAfterTheUserAgreed() {
        val gate = NetworkNotices.gate(context, SettingsStore(context)) { false }
        val request = communityRequest(COMMUNITY_ADDRESS, "1", "/v1/community/skins?offset=0")
        assertEquals("NEEDS_CONSENT", gate.refusal(request)?.name)
        notices.accept(notices.offer(NetFeature.COMMUNITY))
        assertEquals(null, gate.refusal(request))
    }
}
