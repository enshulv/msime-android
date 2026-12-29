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
        single.answer = { request ->
            when {
                request.ink.strokes.size == 2 -> Recognition.Candidates(listOf("整", "体"))
                left(request) == 0 -> Recognition.Candidates(listOf("你", "尔"))
                else -> Recognition.Candidates(listOf("好", "妤"))
            }
        }
        val result = recognise(box(0, 0, 100, 100), box(130, 0, 100, 100))
        assertEquals(Recognition.Candidates(listOf("你好", "整", "尔好", "你妤", "体")), result)
    }

    @Test
    fun alternativesAreTakenRankByRankAndCappedAtTwelve() {
        answerByPosition((0 until 12).map { "a$it" }, (0 until 12).map { "b$it" })
        val result = recognise(box(0, 0, 100, 100), box(130, 0, 100, 100)) as Recognition.Candidates
        assertEquals(
            listOf("a0b0", "a0", "a1b0", "a0b1", "a2b0", "a1", "a0b2", "a3b0", "a0b3", "a4b0", "a0b4", "a5b0"),
            result.texts
        )
    }

    @Test
    fun repeatedStringsAreListedOnce() {
        answerByPosition(listOf("a", "aa"), listOf("aa", "a"))
        val result = recognise(box(0, 0, 100, 100), box(130, 0, 100, 100)) as Recognition.Candidates
        assertEquals(listOf("aaa", "a", "aaaa", "aa"), result.texts)
    }

    @Test
    fun aCharacterOfTwoCloseHalvesStaysOne() {
        recognise(box(0, 0, 40, 100), box(50, 0, 50, 100))
        assertEquals(listOf(2), sizes())
    }

    @Test
    fun narrowHalvesInsideALineAreJoinedIntoOneCell() {
        recognise(box(0, 0, 40, 100), box(48, 0, 50, 100), box(160, 0, 100, 100))
        assertEquals(listOf(2, 1, 3), sizes())
    }

    @Test
    fun aVerticalLineIsCutFromTopToBottom() {
        single.answer = { request ->
            val top = request.ink.strokes.minOf { s -> s.minOf { it.y } }
            Recognition.Candidates(listOf(if (top < 50) "上" else "下"))
        }
        assertEquals(Recognition.Candidates(listOf("上下", "上")), recognise(box(0, 130, 100, 100), box(0, 0, 100, 100)))
    }

    @Test
    fun strokesThatOverlapBeyondOneCharacterAreCutAtTheWidestGap() {
        recognise(box(0, 0, 100, 100), stroke(60 to 50, 140 to 50), box(130, 0, 100, 100))
        assertEquals(listOf(2, 1, 3), sizes())
    }

    @Test
    fun aSingleLongStrokeIsOneCharacter() {
        recognise(stroke(0 to 50, 900 to 52))
        assertEquals(listOf(1), sizes())
    }

    @Test
    fun eightCellsAreReadSeparatelyAndNineAsOne() {
        recognise(*Array(8) { box(it * 130, 0, 100, 100) })
        assertEquals((0 until 8).map { it * 130 } + 0, single.requests.map(::left))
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

    private val mouth = listOf(
        stroke(10 to 10, 12 to 90),
        stroke(10 to 10, 90 to 12, 88 to 90),
        stroke(12 to 88, 88 to 88)
    )

    private val tree = listOf(
        stroke(130 to 35, 230 to 33),
        stroke(180 to 5, 180 to 100),
        stroke(178 to 38, 135 to 85),
        stroke(182 to 38, 228 to 85)
    )

    private val flatSun = listOf(
        stroke(10 to 0, 11 to 58),
        stroke(10 to 0, 90 to 1, 89 to 58),
        stroke(11 to 29, 88 to 29),
        stroke(11 to 56, 88 to 56)
    )

    private val two = listOf(stroke(20 to 10, 80 to 12), stroke(5 to 55, 100 to 53))

    private val narrowStream = listOf(
        stroke(20 to 5, 18 to 70, 5 to 100),
        stroke(33 to 15, 33 to 80),
        stroke(58 to 5, 58 to 100)
    )

    private fun candidates(strokes: List<Stroke>) = (recognise(*strokes.toTypedArray()) as Recognition.Candidates).texts

    private fun answerWholeOrPart(ink: List<Stroke>, whole: String) {
        single.answer = { Recognition.Candidates(listOf(if (it.ink.strokes.size == ink.size) whole else "部")) }
    }

    @Test
    fun eachCellKeepsTheOrderItsStrokesWereWritten() {
        recognise(*(mouth + tree).toTypedArray())
        assertEquals(listOf(mouth, tree, mouth + tree), single.requests.map { it.ink.strokes })
    }

    @Test
    fun strokesWrittenBackAndForthBetweenCellsStayInWritingOrder() {
        recognise(tree[0], mouth[0], tree[1], mouth[1], tree[2], mouth[2], tree[3])
        assertEquals(listOf(mouth, tree), single.requests.take(2).map { it.ink.strokes })
    }

    @Test
    fun aFlattenedCharacterIsStillTheFirstCandidate() {
        answerWholeOrPart(flatSun, "日")
        assertEquals("日", candidates(flatSun).first())
    }

    @Test
    fun twoStackedLinesAreFirstReadAsOneCharacter() {
        answerWholeOrPart(two, "二")
        assertEquals("二", candidates(two).first())
    }

    @Test
    fun aNarrowCharacterWithSeparateStrokesIsFirstReadAsOne() {
        answerWholeOrPart(narrowStream, "川")
        assertEquals("川", candidates(narrowStream).first())
    }

    @Test
    fun charactersThatNearlyTouchAreOfferedAsOneFirstAndAsAStringSecond() {
        val near = tree.map { s -> s.map { it.copy(x = it.x - 35f) } }
        answerWholeOrPart(mouth + near, "整")
        assertEquals(listOf("整", "部部"), candidates(mouth + near))
    }

    @Test
    fun aLineTooLongToReadAsOneStillGivesTheString() {
        single.answer = { request ->
            if (request.ink.strokes.size == 2) {
                Recognition.TooManyStrokes
            } else {
                Recognition.Candidates(listOf("口"))
            }
        }
        assertEquals(listOf("口口"), candidates(listOf(box(0, 0, 100, 100), box(130, 0, 100, 100))))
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
