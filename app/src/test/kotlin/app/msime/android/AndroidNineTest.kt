package app.msime.android

import android.content.Context
import app.msime.android.credentials.CredentialStatus
import app.msime.android.credentials.CredentialStore
import app.msime.android.credentials.softwareCipher
import app.msime.android.home.HomeActivity
import app.msime.android.home.screen
import app.msime.android.home.selectThisKeyboard
import app.msime.android.keyboard.KeyAction
import app.msime.android.net.save
import app.msime.android.service.ServiceHarness
import app.msime.android.settings.SettingsActivity
import app.msime.android.theme.Fonts
import app.msime.android.upgrade.LegacyFixture
import app.msime.android.upgrade.RecordingTarget
import app.msime.android.upgrade.operation
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], qualifiers = "zh-rCN")
class AndroidNineTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    @Test
    fun theKeyboardStartsAndTypes() {
        val keyboard = ServiceHarness()

        keyboard.type("nihao")
        keyboard.press(KeyAction.Space)

        assertEquals("你好", keyboard.screen)
    }

    @Test
    fun theHomeAndSettingsScreensOpen() {
        selectThisKeyboard()
        val home = Robolectric.buildActivity(HomeActivity::class.java).setup().get()
        assertTrue("周末看树" in home.screen())

        val settings = Robolectric.buildActivity(SettingsActivity::class.java).setup().get()
        assertTrue(settings.screen().isNotEmpty())
    }

    @Test
    fun theReleasedDataIsBroughtOver() {
        val old = LegacyFixture()
        old.preferences("""{"scheme":"shuangpin"}""")
        old.journal { operation("pinyin", "ni'hao", "泥嚎", userInserted = 1) }
        val target = RecordingTarget()

        val upgrade = old.run(target)

        assertEquals(emptyMap<Any, Any>(), upgrade.failures())
        assertEquals(1, old.settings.all["chinese_scheme"])
        assertTrue(target.words.any { "泥嚎" in it })
        old.delete()
    }

    @Test
    fun aKeyIsStoredAndReadBackAsFilled() {
        val directory = File(context.cacheDir, "android-nine-credentials")
        val editor = CredentialStore(directory, softwareCipher()).editor()

        assertTrue(editor.save("voice_input.asr_token_openai", "sk-example-1234", "https://api.openai.com/v1"))

        val status = editor.status("voice_input.asr_token_openai") as CredentialStatus.Filled
        assertEquals("1234", status.lastFour)
        directory.deleteRecursively()
    }

    @Test
    fun theKeyboardFontLoads() {
        assertNotNull(Fonts.regular(context))
        assertNotNull(Fonts.medium(context))
    }
}
