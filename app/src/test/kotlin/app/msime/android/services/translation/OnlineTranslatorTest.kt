package app.msime.android.services.translation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OnlineTranslatorTest {
    private val harness = OnlineHarness()

    @Test
    fun nothingIsSentUntilTheCandidatesHaveBeenStillForHalfASecond() {
        harness.want("你好")
        harness.scheduler.advance(499)
        assertEquals(0, harness.sent.size)
        harness.want("你好", "拟好")
        harness.scheduler.advance(499)
        assertEquals(0, harness.sent.size)
        harness.scheduler.advance(1)
        assertEquals(listOf("你好", "拟好"), harness.sent.single().words)
        assertEquals("zh" to "en", harness.sent.single().let { it.from to it.to })
    }

    @Test
    fun repeatingTheSameCandidatesDoesNotRestartTheWait() {
        harness.want("你好")
        harness.scheduler.advance(300)
        harness.want("你好")
        harness.scheduler.advance(200)
        assertEquals(1, harness.sent.size)
    }

    @Test
    fun anEmptyCompositionSendsNothing() {
        harness.want("你好")
        harness.online.want(emptyList())
        harness.scheduler.advance(1_000)
        assertEquals(0, harness.sent.size)
    }

    @Test
    fun onlyWordsTheServicesAcceptAreSent() {
        harness.online.want(
            listOf(
                harness.chinese("好".repeat(40)),
                harness.chinese("长".repeat(41)),
                harness.chinese("笑😀"),
                harness.chinese("第一行\n第二行"),
                harness.chinese("好"),
                harness.chinese("好"),
                harness.english("ice-cream o'clock"),
                harness.english("é"),
                harness.english("'-"),
                harness.english("a".repeat(41))
            )
        )
        harness.settle()
        assertEquals(listOf(listOf("好".repeat(40), "好"), listOf("ice-cream o'clock")), harness.sent.map { it.words })
    }

    @Test
    fun aProviderOfNoneOrMissingCredentialsSendsNothingAndBacksNothingOff() {
        harness.online.want(listOf(harness.chinese("好", provider = "none")))
        harness.settle()
        harness.configured = false
        harness.online.want(listOf(harness.chinese("好")))
        harness.settle()
        assertEquals(0, harness.sent.size)
        harness.configured = true
        harness.online.want(emptyList())
        harness.want("好")
        harness.settle()
        assertEquals(1, harness.sent.size)
    }

    @Test
    fun answersAreCleanedCachedAndAnnounced() {
        harness.want("你好", "世界")
        harness.settle()
        harness.sent.single().answer("  hello  \t there ", "world")
        assertEquals("hello there", harness.cached("你好"))
        assertEquals("world", harness.cached("世界"))
        assertEquals(1, harness.updates)
        harness.online.want(emptyList())
        harness.want("你好")
        harness.settle()
        assertEquals(1, harness.sent.size)
    }

    @Test
    fun aLateAnswerOnlyFillsTheCache() {
        harness.want("你好")
        harness.settle()
        harness.want("世界")
        harness.sent.single().answer("hello")
        assertEquals("hello", harness.cached("你好"))
        assertNull(harness.cached("世界"))
    }

    @Test
    fun switchingTheTargetLanguageMissesTheCache() {
        harness.want("你好")
        harness.settle()
        harness.sent.single().answer("hello")
        harness.online.want(listOf(harness.chinese("你好", target = "fr")))
        harness.settle()
        assertEquals("fr", harness.sent.last().to)
        assertNull(harness.online.cached(harness.chinese("你好", target = "fr")))
    }

    @Test
    fun emptyAndMalformedTranslationsAreFailures() {
        harness.want("一", "二", "三")
        harness.settle()
        harness.sent.single().answer("", "b\uFFFD", "c")
        assertNull(harness.cached("一"))
        assertNull(harness.cached("二"))
        assertEquals("c", harness.cached("三"))
    }

    @Test
    fun aFailedWordWaitsLongerEveryTimeAndIsForgivenOnSuccess() {
        val waits = listOf(15_000L, 30_000L, 60_000L, 120_000L, 240_000L, 480_000L, 480_000L)
        fun retype() {
            harness.online.want(emptyList())
            harness.want("好")
            harness.settle()
        }
        retype()
        for ((round, wait) in waits.withIndex()) {
            val before = harness.sent.size
            harness.sent.last().fail()
            harness.scheduler.advance(wait - 501)
            retype()
            assertEquals("round $round sent too early", before, harness.sent.size)
            retype()
            assertEquals("round $round not sent", before + 1, harness.sent.size)
        }
        harness.sent.last().answer("good")
        assertEquals("good", harness.cached("好"))
    }

    @Test
    fun aRequestThatFailedFiveSecondsAgoIsNotRepeated() {
        harness.want("好")
        harness.settle()
        harness.sent.single().fail()
        harness.scheduler.advance(5_000)
        harness.online.want(emptyList())
        harness.want("好")
        harness.settle()
        assertEquals(1, harness.sent.size)
    }

    @Test
    fun wordsInFlightAreNotSentTwice() {
        harness.want("好")
        harness.settle()
        harness.want("好", "的")
        harness.settle()
        assertEquals(listOf("的"), harness.sent.last().words)
    }

    @Test
    fun aCancelledOrRefusedRequestCostsTheWordNothing() {
        harness.want("好")
        harness.settle()
        harness.sent.single().cancellation.cancel()
        harness.want("好", "的")
        harness.settle()
        assertEquals(listOf("好", "的"), harness.sent.last().words)
        harness.sent.last().refuse()
        harness.want("好")
        harness.settle()
        assertEquals(3, harness.sent.size)
    }

    @Test
    fun aBatchThatNeverAnswersIsEventuallyTriedAgain() {
        harness.want("好")
        harness.settle()
        harness.scheduler.advance(60_000)
        harness.online.want(emptyList())
        harness.want("好")
        harness.settle()
        assertEquals(2, harness.sent.size)
    }

    @Test
    fun wordsGoOutInTurnWithinTheBudgetAndTheRestAreNotFailures() {
        val slow = OnlineHarness(batchSize = 1, requestMillis = 5_000, budgetMillis = 6_000)
        slow.want("一", "二", "三")
        slow.settle()
        assertEquals(listOf("一"), slow.sent.single().words)
        assertEquals(5_000L, slow.sent.single().timeouts.totalMillis)
        slow.scheduler.advance(4_000)
        slow.sent.last().answer("one")
        assertEquals(listOf("二"), slow.sent.last().words)
        assertEquals(2_000L, slow.sent.last().timeouts.totalMillis)
        assertEquals(1, slow.updates)
        slow.scheduler.advance(2_000)
        slow.sent.last().answer("two")
        assertEquals(2, slow.sent.size)
        slow.online.want(emptyList())
        slow.want("三")
        slow.settle()
        assertEquals(listOf("三"), slow.sent.last().words)
    }

    @Test
    fun aFailureStopsTheBatchOnlyForServicesThatSaySo() {
        val stopping = OnlineHarness(batchSize = 1, budgetMillis = 6_000, stopOnFailure = true)
        stopping.want("一", "二")
        stopping.settle()
        stopping.sent.single().fail()
        assertEquals(1, stopping.sent.size)
        stopping.online.want(emptyList())
        stopping.want("一", "二")
        stopping.settle()
        assertEquals(listOf("二"), stopping.sent.last().words)

        val carrying = OnlineHarness(batchSize = 1, budgetMillis = 6_000)
        carrying.want("一", "二")
        carrying.settle()
        carrying.sent.single().fail()
        assertEquals(listOf("二"), carrying.sent.last().words)
    }

    @Test
    fun aBatchLargerThanTheServiceLimitIsSplit() {
        val small = OnlineHarness(batchSize = 2, budgetMillis = 6_000)
        small.want("一", "二", "三")
        small.settle()
        assertEquals(listOf("一", "二"), small.sent.single().words)
        small.sent.single().answer("one", "two")
        assertEquals(listOf("三"), small.sent.last().words)
    }
}
