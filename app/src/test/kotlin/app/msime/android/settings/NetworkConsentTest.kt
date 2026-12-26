package app.msime.android.settings

import app.msime.android.testing.FakeContext
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkConsentTest {
    private val context = FakeContext()
    private val consent = NetworkConsent(context)

    @Test
    fun aRecordCoversExactlyTheDestinationsItWasGivenForOneFeature() {
        assertFalse(consent.accepted("ai", "a"))
        consent.accept("ai", listOf("a", "b"))
        assertTrue(NetworkConsent(context).accepted("ai", "a"))
        assertTrue(consent.accepted("ai", "b"))
        assertFalse(consent.accepted("cloud", "a"))
        consent.accept("ai", listOf("c"))
        assertFalse(consent.accepted("ai", "a"))
    }

    @Test
    fun consentStaysOutOfTheSettingsFile() {
        consent.accept("cloud", listOf("google"))
        assertTrue(context.preferences("msime_settings").all.isEmpty())
        assertFalse(context.preferences("msime_consent").all.isEmpty())
    }
}
