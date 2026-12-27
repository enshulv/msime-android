package app.msime.android.skin

import android.content.Context
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class SkinChoiceTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val settings = SettingsStore(context).raw()
    private val designs = mutableMapOf("a" to SkinDesign(accent = 1), "b" to SkinDesign(accent = 2))
    private val choice = SkinChoice(settings) { designs[it] }

    @Before
    fun clear() {
        settings.edit().clear().commit()
    }

    private fun keyboardTheme(id: String) {
        settings.edit().putString(SettingKeys.AndroidKeyboardTheme.STORAGE, id).commit()
    }

    private fun chosen() = listOf(choice.chosen(false), choice.chosen(true))

    private fun design(id: String) = Look.Design(id, designs.getValue(id))

    @Test
    fun nothingChosenFollowsTheKeyboardTheme() {
        assertEquals(listOf(Look.Theme("auto"), Look.Theme("auto")), chosen())

        keyboardTheme("nord_dark")

        assertEquals(listOf(Look.Theme("nord_dark"), Look.Theme("nord_dark")), chosen())
    }

    @Test
    fun lightAndDarkAreChosenApart() {
        keyboardTheme("nord_dark")

        choice.choose(false, design("a"))

        assertEquals(listOf(design("a"), Look.Theme("nord_dark")), chosen())

        choice.choose(true, Look.Theme("auto"))

        assertEquals(listOf(design("a"), Look.Theme("auto")), chosen())
    }

    @Test
    fun whatWasPickedIsKnownApartFromWhatFollows() {
        assertNull(choice.picked(false))

        choice.choose(false, Look.Theme("auto"))
        choice.choose(true, design("a"))

        assertEquals(Look.Theme("auto"), choice.picked(false))
        assertEquals(design("a"), choice.picked(true))
        designs.remove("a")
        assertNull(choice.picked(true))
    }

    @Test
    fun aSlotCanGoBackToFollowing() {
        choice.choose(false, design("a"))
        choice.choose(false, null)
        keyboardTheme("pixel_dark")

        assertEquals(Look.Theme("pixel_dark"), choice.chosen(false))
    }

    @Test
    fun aSkinThatIsGoneFallsBackToTheKeyboardTheme() {
        keyboardTheme("pixel_dark")
        choice.choose(false, design("a"))
        choice.choose(true, design("b"))

        designs.remove("a")

        assertEquals(listOf(Look.Theme("pixel_dark"), design("b")), chosen())
    }

    @Test
    fun forgettingASkinClearsOnlyTheSlotsThatNameIt() {
        choice.choose(false, design("a"))
        choice.choose(true, design("b"))

        choice.forget("a")
        designs["a"] = SkinDesign(accent = 9)

        assertEquals(listOf(Look.Theme("auto"), design("b")), chosen())
    }

    @Test
    fun anUnreadableSlotFollowsTheKeyboardTheme() {
        keyboardTheme("pixel_dark")
        for (value in listOf("theme:nowhere", "design:nowhere", "a", "design:", "theme:")) {
            settings.edit().putString(SettingKeys.AndroidKeyboardSkinLight.STORAGE, value).commit()

            assertEquals(value, Look.Theme("pixel_dark"), choice.chosen(false))
        }
        settings.edit().putInt(SettingKeys.AndroidKeyboardSkinLight.STORAGE, 3).commit()

        assertEquals(Look.Theme("pixel_dark"), choice.chosen(false))
    }

    @Test
    fun theStoredFormNamesTheKind() {
        choice.choose(false, design("a"))
        choice.choose(true, Look.Theme("ink"))

        assertEquals("design:a", settings.getString(SettingKeys.AndroidKeyboardSkinLight.STORAGE, null))
        assertEquals("theme:ink", settings.getString(SettingKeys.AndroidKeyboardSkinDark.STORAGE, null))
    }
}
