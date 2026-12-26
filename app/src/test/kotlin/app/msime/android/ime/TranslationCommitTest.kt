package app.msime.android.ime

import app.msime.android.services.translation.VisibleCandidate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TranslationCommitTest {
    private val medal = VisibleCandidate("银牌", "quanpin")
    private val two = VisibleCandidate("甲", "quanpin")
    private val bare = VisibleCandidate("乙", "quanpin")
    private var on = true
    private val senses = mapOf(medal to listOf("silver medal"), two to listOf("a", "b"))
    private val commit = TranslationCommit(enabled = { on }, senses = { senses[it].orEmpty() })
    private val visible = listOf(medal, two, bare)

    @Test
    fun oneSenseIsCommittedAtOnce() {
        assertEquals(TranslationAction.Commit("silver medal"), commit.translate(visible, 0))
        assertNull(commit.choosing)
    }

    @Test
    fun severalSensesOpenAListAndOnePickCommits() {
        assertEquals(TranslationAction.Choose(listOf("a", "b")), commit.translate(visible, 1))
        assertEquals(listOf("a", "b"), commit.choosing)
        assertNull(commit.pick(2))
        assertEquals(listOf("a", "b"), commit.choosing)
        assertEquals("b", commit.pick(1))
        assertNull(commit.choosing)
        assertNull(commit.pick(0))
    }

    @Test
    fun dismissingTheListBringsTheCandidatesBack() {
        commit.translate(visible, 1)
        commit.dismiss()
        assertNull(commit.choosing)
        assertNull(commit.pick(0))
    }

    @Test
    fun noTranslationSwallowsTheKey() {
        assertEquals(TranslationAction.Ignore, commit.translate(visible, 2))
        assertEquals(TranslationAction.Ignore, commit.translate(visible, 8))
    }

    @Test
    fun theKeyBelongsToTheApplicationWhenBothSwitchesAreOffOrNothingIsShown() {
        on = false
        assertEquals(TranslationAction.PassThrough, commit.translate(visible, 0))
        on = true
        assertEquals(TranslationAction.PassThrough, commit.translate(emptyList(), 0))
    }
}
