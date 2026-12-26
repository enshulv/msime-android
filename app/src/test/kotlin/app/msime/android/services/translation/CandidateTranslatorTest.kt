package app.msime.android.services.translation

import app.msime.android.data.CustomTranslations
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CandidateTranslatorTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val harness = OnlineHarness()
    private var preferences = TranslationPreferences(chineseOn = true)
    private var japanese = false
    private val chineseGloss = mutableMapOf("你好" to listOf("hello"), "苹果" to listOf("apple", "Apple"))
    private val englishGloss = mutableMapOf("apple" to listOf("苹果；苹果树"))
    private val phonetics = mutableMapOf("hello" to "həˈloʊ", "apple" to "ˈæpəl", "ice" to "aɪs", "cream" to "kriːm")
    private val file by lazy { File(folder.root, "custom_translations.txt") }

    private val translator by lazy {
        CandidateTranslator(
            preferences = { preferences },
            custom = CustomTranslations(file),
            chineseGloss = { word, limit -> chineseGloss[word].orEmpty().take(limit) },
            englishGloss = { word, limit -> englishGloss[word].orEmpty().take(limit) },
            phonetics = { word, limit -> listOfNotNull(phonetics[word]).take(limit) },
            online = harness.online,
            simplified = { it.replace("蘋", "苹") },
            japanese = { japanese }
        )
    }

    private val hello = VisibleCandidate("你好", "quanpin")
    private val apple = VisibleCandidate("apple", "english")
    private val unknown = VisibleCandidate("拟好", "quanpin")

    private fun comments(vararg visible: VisibleCandidate) =
        translator.annotations(visible.toList()).map { it?.comment("") }

    @Test
    fun theTwoSwitchesAreIndependent() {
        assertEquals(listOf("hello", null), comments(hello, apple))
        preferences = TranslationPreferences(englishOn = true)
        assertEquals(listOf(null, "苹果；苹果树"), comments(hello, apple))
        preferences = TranslationPreferences()
        assertEquals(listOf(null, null), comments(hello, apple))
    }

    @Test
    fun datesEmojiAndJapaneseHaveNoTranslation() {
        chineseGloss["今天"] = listOf("today")
        assertEquals(listOf(null), comments(VisibleCandidate("今天", "datetime")))
        japanese = true
        assertEquals(listOf(null), comments(hello))
    }

    @Test
    fun traditionalCandidatesAreLookedUpBySimplifiedWord() {
        assertEquals(listOf("apple; Apple"), comments(VisibleCandidate("蘋果", "quanpin")))
    }

    @Test
    fun theCustomFileWinsAndAppliesOnlyToTheDefaultPairs() {
        file.writeText("你好\thi\napple\t果\n")
        preferences = TranslationPreferences(chineseOn = true, englishOn = true)
        assertEquals(listOf("hi", "果"), comments(hello, apple))
        preferences = preferences.copy(chineseTarget = "ja", englishTarget = "fr")
        assertEquals(listOf(null, null), comments(hello, apple))
    }

    @Test
    fun aLocalGlossMeansNoRequest() {
        preferences = TranslationPreferences(chineseOn = true, chineseProvider = "bilibili")
        translator.show(listOf(hello, unknown))
        harness.settle()
        assertEquals(listOf("拟好"), harness.sent.single().words)
        harness.sent.single().answer("Well, I see")
        preferences = preferences.copy(chineseSingleSense = true)
        assertEquals(listOf("Well, I see"), comments(unknown))
    }

    @Test
    fun anotherTargetLanguageSkipsLocalDataAndGoesOnline() {
        preferences = TranslationPreferences(chineseOn = true, chineseProvider = "bilibili", chineseTarget = "ja")
        translator.show(listOf(hello))
        harness.settle()
        assertEquals("ja", harness.sent.single().to)
    }

    @Test
    fun withoutAProviderAMissingWordStaysBare() {
        translator.show(listOf(unknown))
        harness.settle()
        assertEquals(0, harness.sent.size)
        assertEquals(listOf(null), comments(unknown))
    }

    @Test
    fun aSwitchThatIsOffSendsNothing() {
        preferences = TranslationPreferences(englishProvider = "bilibili", chineseProvider = "bilibili")
        translator.show(listOf(unknown, VisibleCandidate("zzz", "english")))
        harness.settle()
        assertEquals(0, harness.sent.size)
    }

    @Test
    fun displaySettingsAreSeparateForTheTwoKindsOfCandidate() {
        chineseGloss["课"] = listOf("v. teach, instruct", "n. lesson")
        englishGloss["lesson"] = listOf("n. 课")
        val lesson = VisibleCandidate("课", "quanpin")
        val word = VisibleCandidate("lesson", "english")
        preferences = TranslationPreferences(chineseOn = true, englishOn = true, chineseShowPos = false)
        assertEquals(listOf("teach, instruct; lesson", "n. 课"), comments(lesson, word))
        preferences = preferences.copy(chineseShowPos = true, chineseSingleSense = true, englishShowPos = false)
        assertEquals(listOf("v. teach", "课"), comments(lesson, word))
    }

    @Test
    fun chineseCandidatesCarryThePhoneticsOfTheEnglishTranslation() {
        preferences = TranslationPreferences(chineseOn = true, chinesePhonetics = true)
        assertEquals(listOf("hello /həˈloʊ/"), comments(hello))
        chineseGloss["冰淇淋"] = listOf("ice cream")
        chineseGloss["冰"] = listOf("ice floe")
        assertEquals(
            listOf("ice cream /aɪs kriːm/", "ice floe"),
            comments(VisibleCandidate("冰淇淋", "quanpin"), VisibleCandidate("冰", "quanpin"))
        )
        preferences = preferences.copy(chineseTarget = "fr", chineseProvider = "bilibili")
        translator.show(listOf(hello))
        harness.settle()
        harness.sent.single().answer("apple")
        assertEquals(listOf("apple"), comments(hello))
    }

    @Test
    fun englishCandidatesCarryTheirOwnPhoneticsWithOrWithoutTranslation() {
        preferences = TranslationPreferences(englishPhonetics = true)
        assertEquals(listOf("/ˈæpəl/"), comments(apple))
        preferences = preferences.copy(englishOn = true)
        assertEquals(listOf("/ˈæpəl/ 苹果；苹果树"), comments(apple))
        assertEquals(listOf(null), comments(VisibleCandidate("zzz", "english")))
    }

    @Test
    fun theEngineAnnotationComesBeforeTheTranslation() {
        assertEquals("aa hello", translator.annotations(listOf(hello)).single()!!.comment("aa"))
    }

    @Test
    fun committedSensesIgnoreTheDisplaySettingsAndTags() {
        chineseGloss["课"] = listOf("v. teach, instruct", "n. lesson")
        preferences = TranslationPreferences(chineseOn = true, chineseSingleSense = true)
        assertEquals(listOf("teach, instruct", "lesson"), translator.senses(VisibleCandidate("课", "quanpin")))
        assertEquals(emptyList<String>(), translator.senses(apple))
        assertEquals(emptyList<String>(), translator.senses(unknown))
    }

    @Test
    fun theDictionaryIsConsultedWhateverTheSwitchesSay() {
        preferences = TranslationPreferences()
        assertTrue(translator.hasDictionaryEntry(hello))
        assertTrue(translator.hasDictionaryEntry(apple))
        assertFalse(translator.hasDictionaryEntry(unknown))
        assertFalse(translator.hasDictionaryEntry(VisibleCandidate("今天", "datetime")))
        assertEquals("hello", translator.dictionaryEntry(hello))
        assertNull(translator.dictionaryEntry(unknown))
    }
}
