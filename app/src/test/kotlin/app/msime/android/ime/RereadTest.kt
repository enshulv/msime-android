package app.msime.android.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RereadTest {
    private var stamp = 1
    private var reads = 0
    private var broken = false

    private val reread = Reread({ stamp }) { seen ->
        check(!broken)
        reads++
        "read $seen"
    }

    @Test
    fun itReadsAgainOnlyWhenTheStampMoves() {
        assertEquals("read 1", reread.changed())
        assertNull(reread.changed())
        stamp = 2
        assertEquals("read 2", reread.changed())
        assertEquals(2, reads)
    }

    @Test
    fun aReadThatFailedIsTriedAgain() {
        broken = true
        runCatching { reread.changed() }
        broken = false

        assertEquals("read 1", reread.changed())
    }

    @Test
    fun forgettingMakesItReadAgain() {
        reread.changed()
        reread.forget()

        assertEquals("read 1", reread.changed())
    }
}
