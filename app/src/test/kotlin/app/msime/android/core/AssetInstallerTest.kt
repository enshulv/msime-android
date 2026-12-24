package app.msime.android.core

import android.util.Log
import app.msime.android.engine.loadConversionTables
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowLog

@RunWith(RobolectricTestRunner::class)
class AssetInstallerTest {
    private val context = RuntimeEnvironment.getApplication()
    private val table = File(AssetInstaller.conversionDir(context), "STCharacters.txt")

    @Test
    fun conversionTablesArriveOnAnUpgradeThatKeepsTheVersionNumber() {
        @Suppress("DEPRECATION")
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        @Suppress("DEPRECATION")
        File(AssetInstaller.dictDir(context), ".version").writeText(info.versionName + "/" + info.versionCode)

        AssetInstaller.installIfNeeded(context)

        assertTrue(table.isFile)
    }

    @Test
    fun aReinstalledPackageCopiesItsFilesAgain() {
        AssetInstaller.installIfNeeded(context)
        table.delete()
        shadowOf(context.packageManager).getInternalMutablePackageInfo(context.packageName).lastUpdateTime += 1000

        AssetInstaller.installIfNeeded(context)

        assertTrue(table.isFile)
    }

    @Test
    fun aCopyThatDidNotFinishIsRepeatedOnTheNextStart() {
        File(table, "in-the-way").apply { parentFile!!.mkdirs() }.writeText("x")
        AssetInstaller.installIfNeeded(context)
        table.deleteRecursively()

        AssetInstaller.installIfNeeded(context)

        assertTrue(table.isFile)
    }

    @Test
    fun missingConversionTablesAreReported() {
        MsimeEngine().loadConversionTables(File(context.filesDir, "nowhere").absolutePath)

        assertTrue(ShadowLog.getLogs().any { it.type == Log.WARN && it.msg.contains("traditional") })
    }
}
