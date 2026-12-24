package app.msime.android.core

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

class ManifestPermissionTest {
    @Test
    fun mergedManifestDeclaresVibrate() {
        val manifests = File("build/intermediates/merged_manifest")
            .walk()
            .filter { it.name == "AndroidManifest.xml" }
            .toList()
        assertTrue("no merged manifest under build/intermediates/merged_manifest", manifests.isNotEmpty())
        for (manifest in manifests) {
            assertTrue(manifest.path, "android.permission.VIBRATE" in permissions(manifest))
        }
    }

    private fun permissions(manifest: File): List<String> {
        val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(manifest)
        val nodes = document.getElementsByTagName("uses-permission")
        return (0 until nodes.length).map { (nodes.item(it) as Element).getAttribute("android:name") }
    }
}
