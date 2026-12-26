package app.msime.android.services.ai

import org.junit.Assert.assertEquals
import org.junit.Test

class AiContextTest {
    private val context = AiContext { it.replace("測試", "测试") }

    private fun after(vararg words: String): String {
        context.clear()
        words.forEach(context::append)
        return context.text()
    }

    @Test
    fun committedWordsAreJoinedInOrder() {
        assertEquals("你好世界", after("你好", "世界"))
        assertEquals("", after())
    }

    @Test
    fun traditionalTextIsKeptSimplified() {
        assertEquals("测试", after("測試"))
    }

    @Test
    fun runsThatLookLikeCredentialsAreRemoved() {
        assertEquals("密码是  好的", after("密码是 ", "Abc12345", " 好的"))
        assertEquals("用 keyboard 打字", after("用 keyboard 打字"))
        assertEquals("订单 12345678", after("订单 12345678"))
        assertEquals("", after("pw=abc123"))
        assertEquals("短 a1b2c3 留下", after("短 a1b2c3 留下"))
        assertEquals("!!!!!!!!", after("!!!!!!!!"))
        assertEquals("的", after("x@y.com12的"))
    }

    @Test
    fun aCredentialSplitAcrossCommitsIsStillRemoved() {
        assertEquals("", after("Abcd", "1234"))
    }

    @Test
    fun onlyTheLast1024BytesAreKeptWithoutCuttingACharacter() {
        assertEquals("汉".repeat(341), after("头", "汉".repeat(341)))
        assertEquals(341, after("汉".repeat(400)).length)
        assertEquals("😀".repeat(256), after("a", "😀".repeat(256)))
        assertEquals("汉".repeat(340) + "bbb", after("汉".repeat(341), "bbb"))
    }

    @Test
    fun aCredentialAtTheCutIsRemovedBeforeCutting() {
        assertEquals("汉".repeat(340), after("Abc12345", "汉".repeat(340)))
    }

    @Test
    fun clearingForgetsEverything() {
        context.append("秘密")
        context.clear()
        assertEquals("", context.text())
    }
}
