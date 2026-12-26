package app.msime.android.home

import android.content.DialogInterface
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import app.msime.android.credentials.CredentialStore
import app.msime.android.settings.SettingPage
import app.msime.android.settings.ui.ExternalEntries
import java.io.File
import java.security.Security
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowToast

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CredentialResetActivityTest {
    private val application = RuntimeEnvironment.getApplication()

    private fun views(view: View): Sequence<View> = sequence {
        yield(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) yieldAll(views(view.getChildAt(i)))
    }

    private val saved = File(CredentialStore.directory(application), "ai.openai.api_key")

    @Before
    fun saveAKey() {
        Security.addProvider(FakeKeyStore.Provider())
        FakeKeyStore.deleted.clear()
        FakeKeyStore.broken = false
        saved.parentFile?.mkdirs()
        saved.writeText("sealed")
    }

    @After
    fun forgetTheKeystore() = Security.removeProvider("AndroidKeyStore")

    private fun ask(): AlertDialog {
        val activity = Robolectric.buildActivity(CredentialResetActivity::class.java).setup().get()
        views(activity.findViewById(android.R.id.content))
            .filterIsInstance<TextView>()
            .first { it.text.toString() == "清空密钥" }
            .performClick()
        shadowOf(Looper.getMainLooper()).idle()
        return ShadowDialog.getLatestDialog() as AlertDialog
    }

    @Test
    fun thePageIsListedWithTheOnlineSettings() {
        val entry = ExternalEntries.load(application)
            .single { it.component.className == CredentialResetActivity::class.java.name }

        assertEquals(SettingPage.ONLINE, entry.item.page)
    }

    private fun answer(button: Int) {
        ask().getButton(button).performClick()
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun assertNothingCleared() {
        assertTrue(saved.isFile)
        assertEquals(emptyList<String>(), FakeKeyStore.deleted)
    }

    @Test
    fun nothingIsClearedBeforeTheQuestionIsAnswered() {
        ask()

        assertNothingCleared()
    }

    @Test
    fun answeringNoKeepsEveryKey() {
        answer(DialogInterface.BUTTON_NEGATIVE)

        assertNothingCleared()
        assertNull(ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun answeringYesClearsTheKeyAndTheSavedFiles() {
        answer(DialogInterface.BUTTON_POSITIVE)

        assertFalse(saved.exists())
        assertEquals(listOf("msime_credentials"), FakeKeyStore.deleted)
        assertEquals("已清空，请重新填写密钥", ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun aKeystoreThatRefusesIsReportedRatherThanClaimedCleared() {
        FakeKeyStore.broken = true

        answer(DialogInterface.BUTTON_POSITIVE)

        assertTrue(saved.isFile)
        assertEquals("没有清空成功", ShadowToast.getTextOfLatestToast())
    }
}
