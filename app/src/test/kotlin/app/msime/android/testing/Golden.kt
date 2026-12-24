package app.msime.android.testing

import java.io.File
import org.junit.Assert.assertEquals

fun assertMatchesGolden(name: String, actual: String) {
    val expected = Thread.currentThread().contextClassLoader
        ?.getResource("golden/$name.txt")
        ?.readText()
        ?.replace("\r\n", "\n")
    if (expected != actual) {
        File("build/golden-actual").apply { mkdirs() }.resolve("$name.txt").writeText(actual)
    }
    assertEquals("golden/$name.txt", expected, actual)
}
