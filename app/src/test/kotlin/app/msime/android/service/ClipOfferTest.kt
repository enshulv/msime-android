/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.os.Looper
import android.os.PersistableBundle
import android.text.InputType
import android.view.View
import android.widget.TextView
import app.msime.android.R
import app.msime.android.keyboard.KeyAction
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import app.msime.android.testing.lockDevice
import app.msime.android.testing.screenOff
import app.msime.android.testing.unlockDevice
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

private const val PLAIN = InputType.TYPE_CLASS_TEXT
private const val PASSWORD = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ClipOfferTest {
    private fun copy(text: String, sensitive: Boolean = false) {
        val clip = ClipData.newPlainText("", text)
        if (sensitive) {
            clip.description.extras = PersistableBundle().apply {
                putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
            }
        }
        copy(clip)
    }

    private fun copy(clip: ClipData) {
        val manager = RuntimeEnvironment.getApplication()
            .getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        manager.setPrimaryClip(clip)
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun ServiceHarness.offered(): String? {
        val offer: View = rootView.findViewById(R.id.clip_offer)
        if (offer.visibility != View.VISIBLE) return null
        return offer.findViewById<TextView>(R.id.clip_offer_text).text.toString()
    }

    private fun ServiceHarness.tap(id: Int) {
        rootView.findViewById<View>(id).performClick()
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun whatWasJustCopiedStandsInTheToolbarOnOneLineAndATapPastesIt() {
        val harness = ServiceHarness()

        copy("第一行\n第二行")

        assertEquals("第一行 第二行", harness.offered())
        assertEquals(View.INVISIBLE, harness.rootView.findViewById<View>(R.id.toolbar).visibility)
        harness.tap(R.id.clip_offer_text)
        assertEquals(listOf("第一行\n第二行"), harness.committed)
        assertEquals(null, harness.offered())
        assertEquals(View.VISIBLE, harness.rootView.findViewById<View>(R.id.toolbar).visibility)
    }

    @Test
    fun aKeyOrAMinuteGivesTheToolbarBack() {
        val harness = ServiceHarness()

        copy("甲")
        harness.press(KeyAction.Letter('n'))
        assertEquals(null, harness.offered())
        harness.press(KeyAction.Delete)
        assertEquals(null, harness.offered())

        copy("乙")
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(59))
        assertEquals("乙", harness.offered())
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
        assertEquals(null, harness.offered())
    }

    @Test
    fun whatWasClosedOrPastedIsNotOfferedAgain() {
        val harness = ServiceHarness()

        copy("甲")
        harness.tap(R.id.clip_offer_close)
        assertEquals(null, harness.offered())
        copy("甲")
        assertEquals(null, harness.offered())
        copy("乙")
        assertEquals("乙", harness.offered())
    }

    @Test
    fun aLockedDeviceShowsNoOfferAndUnlockingDoesNotBringItBack() {
        val harness = ServiceHarness()
        copy("甲")

        lockDevice()
        harness.enterField(PLAIN)

        assertEquals(null, harness.offered())
        unlockDevice()
        harness.enterField(PLAIN)
        assertEquals(null, harness.offered())
    }

    @Test
    fun anOfferStillOnScreenPastesNothingOnceTheDeviceIsLocked() {
        val harness = ServiceHarness()
        copy("甲")

        lockDevice()
        harness.tap(R.id.clip_offer_text)

        assertEquals(emptyList<String>(), harness.committed)
        assertEquals(null, harness.offered())
    }

    @Test
    fun turningTheScreenOffWithALockSetVoidsTheOfferEvenIfTheKeyboardNeverSeesTheLock() {
        val harness = ServiceHarness()
        copy("甲")

        screenOff(secure = true)

        harness.enterField(PLAIN)
        assertEquals(null, harness.offered())
    }

    @Test
    fun withoutALockTheScreenGoingOffKeepsTheOffer() {
        val harness = ServiceHarness()
        copy("甲")

        screenOff(secure = false)

        harness.enterField(PLAIN)
        assertEquals("甲", harness.offered())
    }

    @Test
    fun whatIsCopiedOnALockedDeviceIsNeverOffered() {
        val harness = ServiceHarness()
        lockDevice()

        copy("甲")

        assertEquals(null, harness.offered())
        unlockDevice()
        harness.enterField(PLAIN)
        assertEquals(null, harness.offered())
    }

    private fun offering(enabled: Boolean) = SettingsStore(RuntimeEnvironment.getApplication())
        .setBool(SettingKeys.AndroidClipboardOffer.STORAGE, enabled)

    @Test
    fun switchedOffNothingCopiedIsTakenUp() {
        val harness = ServiceHarness()
        offering(false)

        copy("甲")

        assertEquals(null, harness.offered())
        offering(true)
        harness.enterField(PLAIN)
        assertEquals(null, harness.offered())
        copy("乙")
        assertEquals("乙", harness.offered())
    }

    @Test
    fun switchingItOffTakesDownTheOfferOnShow() {
        val harness = ServiceHarness()
        copy("甲")

        offering(false)
        harness.enterField(PLAIN)

        assertEquals(null, harness.offered())
        offering(true)
        harness.enterField(PLAIN)
        assertEquals(null, harness.offered())
    }

    @Test
    fun aCopiedPictureOffersNothing() {
        val harness = ServiceHarness()

        copy(ClipData.newRawUri("图", Uri.parse("content://pictures/1")))

        assertEquals(null, harness.offered())
    }

    @Test
    fun secretsAreNeverShown() {
        val harness = ServiceHarness()

        copy("口令", sensitive = true)
        assertEquals(null, harness.offered())

        copy("甲")
        harness.enterField(PASSWORD)
        assertEquals(null, harness.offered())
        copy("乙")
        harness.enterField(InputType.TYPE_CLASS_TEXT)
        assertEquals(null, harness.offered())
    }
}
