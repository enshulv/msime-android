package app.msime.android.upgrade

import android.content.Context
import app.msime.android.core.AssetInstaller
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class UpgradedResourcesTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    @Test
    fun afterAnUpgradeEveryBundledTableOfTheNewFeaturesIsInstalled() {
        File(context.filesDir, "bootstrap/state").mkdirs()
        File(context.filesDir, "runtime-options.json").writeText("{}")

        AssetInstaller.installIfNeeded(context)

        for ((asset, directory) in listOf(
            "dict" to AssetInstaller.dictDir(context),
            "opencc" to AssetInstaller.conversionDir(context),
            "helpcode" to File(context.filesDir, "helpcode")
        )) {
            val bundled = context.assets.list(asset).orEmpty().toSet()
            assertEquals(emptySet<String>(), bundled - directory.list().orEmpty().toSet())
        }
        assertEquals(
            emptyList<String>(),
            listOf("pinyin.msd", "wubi86.msd", "wubi98.msd", "wubixsj.msd")
                .filterNot { File(AssetInstaller.dictDir(context), it).length() > 0 }
        )
        assertEquals(false, AssetInstaller.conversionDir(context).list().isNullOrEmpty())
    }
}
