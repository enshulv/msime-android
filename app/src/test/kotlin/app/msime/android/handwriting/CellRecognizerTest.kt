package app.msime.android.handwriting

import org.junit.Assert.assertEquals
import org.junit.Test

class CellRecognizerTest {
    private val single = FakeRecognizer().also { it.abilities = it.abilities.copy(wholeLine = false) }
    private val cells = CellRecognizer(single)

    private fun recognise(vararg strokes: Stroke) = cells.recognize(
        RecognitionRequest(Ink(strokes.toList(), 2000f, 2000f), HandwritingLanguage.SIMPLIFIED, null)
    )

    private fun sizes() = single.requests.map { it.ink.strokes.size }

    private fun left(request: RecognitionRequest) = request.ink.strokes.minOf { s -> s.minOf { it.x } }.toInt()

    private fun answerByPosition(vararg answers: List<String>) {
        single.answer = { Recognition.Candidates(answers[left(it) / 120]) }
    }

    @Test
    fun twoSquareCharactersSideBySideAreReadAsATwoCharacterString() {
        answerByPosition(listOf("你", "尔"), listOf("好", "妤"))
        val result = recognise(box(0, 0, 100, 100), box(130, 0, 100, 100))
        assertEquals(Recognition.Candidates(listOf("你好", "尔好", "你妤")), result)
    }

    @Test
    fun alternativesAreTakenRankByRankAndCappedAtTwelve() {
        answerByPosition((0 until 12).map { "a$it" }, (0 until 12).map { "b$it" })
        val result = recognise(box(0, 0, 100, 100), box(130, 0, 100, 100)) as Recognition.Candidates
        assertEquals(
            listOf("a0b0", "a1b0", "a0b1", "a2b0", "a0b2", "a3b0", "a0b3", "a4b0", "a0b4", "a5b0", "a0b5", "a6b0"),
            result.texts
        )
    }

    @Test
    fun repeatedStringsAreListedOnce() {
        answerByPosition(listOf("a", "aa"), listOf("aa", "a"))
        val result = recognise(box(0, 0, 100, 100), box(130, 0, 100, 100)) as Recognition.Candidates
        assertEquals(listOf("aaa", "aaaa", "aa"), result.texts)
    }

    @Test
    fun aCharacterOfTwoCloseHalvesStaysOne() {
        recognise(box(0, 0, 40, 100), box(50, 0, 50, 100))
        assertEquals(listOf(2), sizes())
    }

    @Test
    fun narrowHalvesInsideALineAreJoinedIntoOneCell() {
        recognise(box(0, 0, 40, 100), box(48, 0, 50, 100), box(160, 0, 100, 100))
        assertEquals(listOf(2, 1), sizes())
    }

    @Test
    fun aVerticalLineIsCutFromTopToBottom() {
        single.answer = { request ->
            val top = request.ink.strokes.minOf { s -> s.minOf { it.y } }
            Recognition.Candidates(listOf(if (top < 50) "上" else "下"))
        }
        assertEquals(Recognition.Candidates(listOf("上下")), recognise(box(0, 130, 100, 100), box(0, 0, 100, 100)))
    }

    @Test
    fun strokesThatOverlapBeyondOneCharacterAreCutAtTheWidestGap() {
        recognise(box(0, 0, 100, 100), stroke(60 to 50, 140 to 50), box(130, 0, 100, 100))
        assertEquals(listOf(2, 1), sizes())
    }

    @Test
    fun aSingleLongStrokeIsOneCharacter() {
        recognise(stroke(0 to 50, 900 to 52))
        assertEquals(listOf(1), sizes())
    }

    @Test
    fun eightCellsAreReadSeparatelyAndNineAsOne() {
        recognise(*Array(8) { box(it * 130, 0, 100, 100) })
        assertEquals((0 until 8).map { it * 130 }, single.requests.map(::left))
        single.requests.clear()
        recognise(*Array(9) { box(it * 130, 0, 100, 100) })
        assertEquals(listOf(9), sizes())
    }

    @Test
    fun aCellWithNoCandidateFallsBackToReadingEverythingAsOne() {
        single.answer = { Recognition.Candidates(if (it.ink.strokes.size == 1) emptyList() else listOf("整")) }
        assertEquals(Recognition.Candidates(listOf("整")), recognise(box(0, 0, 100, 100), box(130, 0, 100, 100)))
    }

    @Test
    fun aFailureInACellIsPassedOn() {
        single.answer = { Recognition.ModelBroken }
        assertEquals(Recognition.ModelBroken, recognise(box(0, 0, 100, 100), box(130, 0, 100, 100)))
    }

    @Test
    fun aRecogniserThatReadsWholeLinesIsLeftAlone() {
        single.abilities = single.abilities.copy(wholeLine = true)
        recognise(box(0, 0, 100, 100), box(130, 0, 100, 100))
        assertEquals(listOf(2), sizes())
    }

    @Test
    fun englishInkIsNeverCutIntoCells() {
        val fake = FakeRecognizer()
        fake.abilities = fake.abilities.copy(wholeLine = false)
        val dotted = listOf(stroke(10 to 40, 10 to 100), stroke(10 to 10, 11 to 11))
        CellRecognizer(fake).recognize(RecognitionRequest(Ink(dotted, 200f, 200f), HandwritingLanguage.ENGLISH, null))
        assertEquals(listOf(dotted), fake.requests.map { it.ink.strokes })
    }
}
