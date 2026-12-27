package app.msime.android.keyboard

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class KeyAlternativesTest {
    @Test
    fun holdingANineKeyOffersItsExactLettersAndItsDigit() {
        val offered = KeyAlternatives.of(KeyAction.Digit('7'))!!
        assertArrayEquals(arrayOf("P", "Q", "R", "S", "7"), offered.labels)
        assertEquals(KeyAction.Letter('Q'), offered.action("Q"))
        assertEquals(KeyAction.Literal("7"), offered.action("7"))
    }

    @Test
    fun letterKeysKeepInsertingTheirPresetsAsText() {
        val offered = KeyAlternatives.of(KeyAction.Letter('q'))!!
        assertEquals(KeyAction.Literal("Q"), offered.action("Q"))
    }

    @Test
    fun aLetterKeyAlsoOffersTheMarkPrintedOnItOnce() {
        assertArrayEquals(arrayOf("X", "×", "\""), KeyAlternatives.of(KeyAction.Letter('x'), printed = "\"")!!.labels)
        assertEquals(1, KeyAlternatives.of(KeyAction.Letter('z'), printed = "`")!!.labels.count { it == "`" })
        assertEquals(0, KeyAlternatives.of(KeyAction.Letter('s'), printed = "#")!!.labels.count { it == "#" })
    }

    @Test
    fun otherKeysHaveNoPopup() {
        assertNull(KeyAlternatives.of(KeyAction.Digit('1')))
        assertNull(KeyAlternatives.of(KeyAction.Digit('0')))
        assertNull(KeyAlternatives.of(KeyAction.Group("qw")))
    }
}
