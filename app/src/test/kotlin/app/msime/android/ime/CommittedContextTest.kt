package app.msime.android.ime

import android.text.InputType
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import app.msime.android.privacy.PrivacyGate
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CommittedContextTest {
    private val connection = BaseInputConnection(View(RuntimeEnvironment.getApplication()), true)
    private val editor = EditorGateway({ connection }, { null })
    private val privacy = PrivacyGate()

    @Test
    fun theTextStillBeingComposedIsNotPartOfTheContext() {
        editor.commit("昨天下雨")
        editor.compose("wo xiang")

        assertEquals("昨天下雨", editor.committedBefore(64))

        editor.commit("我想")
        assertEquals("昨天下雨我想", editor.committedBefore(64))
    }

    @Test
    fun onlyTheLastCharactersAreKeptAndAPairIsNotSplit() {
        editor.commit("甲".repeat(100) + "\uD842\uDFB7乙")

        assertEquals("甲".repeat(62) + "\uD842\uDFB7乙", editor.committedBefore(64))
        assertEquals("\uD842\uDFB7乙", editor.committedBefore(2))
    }

    @Test
    fun passwordFieldsAndNoPersonalizedLearningGiveNoContext() {
        editor.commit("秘密")
        privacy.onEditor(InputType.TYPE_CLASS_TEXT, 0)
        assertEquals("秘密", committedContext(editor, privacy))

        privacy.onEditor(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD, 0)
        assertEquals("", committedContext(editor, privacy))

        privacy.onEditor(InputType.TYPE_CLASS_TEXT, EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)
        assertEquals("", committedContext(editor, privacy))
    }
}
