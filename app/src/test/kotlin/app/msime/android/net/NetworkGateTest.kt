package app.msime.android.net

import org.junit.Assert.assertEquals
import org.junit.Test

class NetworkGateTest {
    private val on = mutableSetOf<NetFeature>()
    private val consented = NetFeature.entries.toMutableSet()
    private var sensitive = false
    private val gate = NetworkGate({ feature, _ -> feature in consented }, { it in on }, { sensitive })

    private fun refusals(test: Boolean = false) =
        NetFeature.entries.associateWith { gate.refusal(request("http://127.0.0.1", it, connectionTest = test)) }

    private val inputFeatures = setOf(
        NetFeature.CLOUD,
        NetFeature.AI,
        NetFeature.TRANSLATION,
        NetFeature.TYPED_TRANSLATION,
        NetFeature.VOICE
    )
    private val consentFeatures = inputFeatures + NetFeature.SYNC + NetFeature.COMMUNITY

    @Test
    fun everythingIsRefusedWhileSwitchedOff() {
        assertEquals(NetFeature.entries.associateWith { NetRefusal.SWITCHED_OFF }, refusals())
    }

    @Test
    fun switchingOneFeatureOnAllowsOnlyThatOne() {
        for (feature in NetFeature.entries) {
            on.clear()
            on += feature
            assertEquals(listOf(feature), refusals().filterValues { it == null }.keys.toList())
        }
    }

    @Test
    fun withoutARecordOnlyWhatStartsOnAButtonGoesOut() {
        on += NetFeature.entries
        consented.clear()
        assertEquals(
            NetFeature.entries.associateWith { if (it in consentFeatures) NetRefusal.NEEDS_CONSENT else null },
            refusals()
        )
    }

    @Test
    fun aSensitiveFieldRefusesWhatBelongsToTheFieldButNotSyncOrUpdates() {
        on += NetFeature.entries
        sensitive = true
        assertEquals(
            NetFeature.entries.associateWith { if (it in inputFeatures) NetRefusal.SENSITIVE_INPUT else null },
            refusals()
        )
    }

    @Test
    fun aConnectionTestIsAnExplicitActionAndIsAlwaysAllowed() {
        consented.clear()
        assertEquals(NetFeature.entries.associateWith { null }, refusals(test = true))
    }

    @Test
    fun theSettingsPageGateSendsNothingButConnectionTests() {
        for (feature in NetFeature.entries) {
            assertEquals(
                NetRefusal.SWITCHED_OFF,
                NetworkGate.TESTS_ONLY.refusal(request("http://127.0.0.1", feature))
            )
        }
    }
}
