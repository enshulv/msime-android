/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.testing

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private const val THIS_FILE = "RobolectricRuntimeTest.kt"
private const val HOW_TO_ADD =
    "在 app/build.gradle.kts 照 robolectricSdk34 加一个配置和依赖、放进 robolectricRuntimes，" +
        "版本号取自所用 Robolectric 的 DefaultSdkProvider，再把依赖那一行登记进 contracts/dependencies.toml"

private fun requestedSdks(text: String): List<String> {
    val annotated = Regex("""\bsdk\s*=\s*\[([^\]]*)]""").findAll(text).map { it.groupValues[1] }
    val configured = Regex("""(?m)^sdk\s*=\s*(.+)$""").findAll(text).map { it.groupValues[1] }
    return (annotated + configured).flatMap { it.split(",") }.map { it.trim() }.filter { it.isNotEmpty() }.toList()
}

private fun runtimeProblems(text: String, provided: Set<String>): List<String> {
    val ranges = Regex("""@Config\([^)]*\b(minSdk|maxSdk)\b""").findAll(text)
        .map { "@Config 用了 ${it.groupValues[1]}，改成写出数字的 sdk = [..]，才能知道要哪些系统包" }
    val asked = requestedSdks(text).filter { it !in provided }.map {
        if (it.all(Char::isDigit)) "用例要 SDK $it 的系统包，构建没提供。$HOW_TO_ADD" else "sdk 要直接写数字，不能写 $it"
    }
    return (ranges + asked).distinct().toList()
}

class RobolectricRuntimeTest {
    private val provided = checkNotNull(System.getProperty("msime.robolectric.sdks")).split(",").toSet()

    @Test
    fun everySdkTheTestsRunOnHasItsRuntimeFetchedByTheBuild() {
        val sources = File("src/test").walk()
            .filter { it.isFile && it.name != THIS_FILE && (it.extension in setOf("kt", "java", "properties")) }
            .toList()
        assertTrue(sources.isNotEmpty())
        val target = checkNotNull(System.getProperty("msime.targetSdk"))
        val found = sources.flatMap { file -> runtimeProblems(file.readText(), provided).map { "${file.path}: $it" } } +
            runtimeProblems("sdk=$target", provided)
        assertEquals(emptyList<String>(), found)
    }

    @Test
    fun anSdkWithoutARuntimeIsReported() {
        val asked = listOf(
            "@Config(sdk = [34, 28])",
            "@Config(sdk = [Build.VERSION_CODES.P])",
            "sdk=28",
            "@Config(minSdk = 29)"
        )
        for (text in asked) assertEquals(text, 1, runtimeProblems(text, setOf("34")).size)
        assertEquals(emptyList<String>(), runtimeProblems("@Config(sdk = [34], qualifiers = \"zh\")", setOf("34")))
    }

    @Test
    fun theRuntimesAreReadFromTheDirectoryTheBuildFilled() {
        assertEquals("true", System.getProperty("robolectric.offline"))
        val directory = File(checkNotNull(System.getProperty("robolectric.dependency.dir")))
        val jars = directory.listFiles().orEmpty().filter { it.name.startsWith("android-all-instrumented-") }
        assertEquals(provided.size, jars.size)
    }
}
