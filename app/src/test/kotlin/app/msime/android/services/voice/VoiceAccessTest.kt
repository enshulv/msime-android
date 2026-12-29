package app.msime.android.services.voice

import app.msime.android.settings.AsrProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceAccessTest {
    private fun context(
        enabled: Boolean = true,
        password: Boolean = false,
        noLearning: Boolean = false,
        composing: Boolean = false,
        provider: AsrProvider = AsrProvider.OPENAI,
        permission: Boolean = true,
        token: Boolean = true,
        endpoint: Boolean = true,
        localReady: Boolean = false,
        consented: Boolean = true
    ) = VoiceContext(
        enabled,
        password,
        noLearning,
        composing,
        provider,
        permission,
        token,
        endpoint,
        localReady,
        consented
    )

    private fun refused(problem: VoiceProblem) = VoiceAccess.Refused(problem)

    @Test
    fun theMicrophoneKeyExistsOnlyWhenVoiceCanBeUsedHere() {
        assertTrue(context().micVisible)
        assertFalse(context(enabled = false).micVisible)
        assertFalse(context(password = true).micVisible)
        assertFalse(context(composing = true).micVisible)
        assertTrue(context(permission = false, token = false).micVisible)
    }

    @Test
    fun theStartingTableIsFollowedRowByRow() {
        assertEquals(VoiceAccess.Hidden, voiceAccess(context(enabled = false)))
        assertEquals(VoiceAccess.Hidden, voiceAccess(context(password = true, noLearning = true)))
        assertEquals(refused(VoiceProblem.CLOUD_BLOCKED), voiceAccess(context(noLearning = true)))
        assertEquals(
            VoiceAccess.Allowed(polish = false),
            voiceAccess(context(noLearning = true, provider = AsrProvider.LOCAL, localReady = true))
        )
        assertEquals(VoiceAccess.NeedPermission, voiceAccess(context(permission = false, token = false)))
        assertEquals(refused(VoiceProblem.TOKEN_MISSING), voiceAccess(context(token = false)))
        assertEquals(refused(VoiceProblem.ENDPOINT_MISSING), voiceAccess(context(endpoint = false)))
        assertEquals(
            refused(VoiceProblem.LOCAL_UNAVAILABLE),
            voiceAccess(context(provider = AsrProvider.LOCAL, token = false, endpoint = false))
        )
        assertEquals(refused(VoiceProblem.FINISH_COMPOSING), voiceAccess(context(composing = true)))
        assertEquals(VoiceAccess.Allowed(polish = true), voiceAccess(context()))
    }

    @Test
    fun onlyTheNoticesWithSomethingToDoCarryAButton() {
        val linked = VoiceProblem.values().filter { it.opensSettings }.toSet()
        assertEquals(
            setOf(
                VoiceProblem.NOT_SET_UP,
                VoiceProblem.PERMISSION_MISSING,
                VoiceProblem.NEEDS_CONSENT,
                VoiceProblem.TOKEN_MISSING,
                VoiceProblem.KEY_ORIGIN,
                VoiceProblem.ENDPOINT_MISSING,
                VoiceProblem.LOCAL_UNAVAILABLE,
                VoiceProblem.DOUBAO_KEY_REJECTED,
                VoiceProblem.DOUBAO_LEGACY_REJECTED,
                VoiceProblem.LOCAL_LOAD_FAILED
            ),
            linked
        )
    }

    @Test
    fun aCloudProviderWithoutARecordSaysSoAndTheLocalModelNeedsNone() {
        assertEquals(VoiceAccess.Refused(VoiceProblem.NEEDS_CONSENT), voiceAccess(context(consented = false)))
        val local = context(provider = AsrProvider.LOCAL, localReady = true, consented = false)
        assertEquals(VoiceAccess.Allowed(polish = true), voiceAccess(local))
    }
}
