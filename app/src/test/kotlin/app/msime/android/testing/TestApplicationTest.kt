/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.testing

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.w3c.dom.Element

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TestApplicationTest {
    @Test
    fun theApplicationUnderTestRunsTheStartupTheManifestDeclares() {
        val application = RuntimeEnvironment.getApplication()
        for (declared in declaredApplications()) {
            assertTrue(
                "清单登记的 Application 是 $declared，测试用的 ${application.javaClass.name} 不是它的子类，" +
                    "它的启动代码在测试里不会执行。把 $declared 声明成 open，" +
                    "让 app/src/test/kotlin/app/msime/android/testing/ReleasingApplication.kt 继承它",
                Class.forName(declared).isInstance(application)
            )
        }
    }

    private fun declaredApplications(): List<String> {
        val manifests = File("build/intermediates/merged_manifest")
            .walk()
            .filter { it.name == "AndroidManifest.xml" }
            .toList()
        assertTrue("no merged manifest under build/intermediates/merged_manifest", manifests.isNotEmpty())
        val parser = DocumentBuilderFactory.newInstance().newDocumentBuilder()
        return manifests
            .map { parser.parse(it).getElementsByTagName("application").item(0) as Element }
            .map { it.getAttribute("android:name") }
            .filter { it.isNotEmpty() }
    }
}
