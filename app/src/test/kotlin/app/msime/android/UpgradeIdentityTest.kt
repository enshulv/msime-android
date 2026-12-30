package app.msime.android

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodInfo
import android.view.inputmethod.InputMethodManager
import android.widget.TextView
import app.msime.android.core.MsimeInputService
import app.msime.android.home.HomeActivity
import app.msime.android.upgrade.PackageReplacedReceiver
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.w3c.dom.Element

private const val RELEASED_SERVICE = "app.msime.android.MSIMEInputService"
private const val RELEASED_VERSION_CODE = 11000L
private val RELEASED_ALIASES = listOf("Classic", "Forest", "Sky", "Dusk", "Vermilion")
    .map { "app.msime.android.MainActivity$it" }

@RunWith(RobolectricTestRunner::class)
class UpgradeIdentityTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    @Test
    fun theOnlyInputMethodKeepsTheReleasedComponentName() {
        val services = context.packageManager
            .queryIntentServices(
                Intent("android.view.InputMethod").setPackage(context.packageName),
                PackageManager.GET_META_DATA
            )
            .map { it.serviceInfo }

        assertEquals(listOf(RELEASED_SERVICE), services.map { it.name })
        assertEquals("android.permission.BIND_INPUT_METHOD", services.single().permission)
        assertTrue(services.single().metaData.containsKey("android.view.im"))
    }

    @Test
    fun thePackageKeepsTheReleasedName() {
        assertEquals("app.msime.android", context.packageName.removeSuffix(".dev"))
    }

    @Test
    fun noProductionCodeRefersToTheReleasedName() {
        val referring = File("src/main/java").walk()
            .filter { it.isFile && it.name != "MSIMEInputService.kt" }
            .filter { "MSIMEInputService" in it.readText() }
            .map { it.name }
            .toList()

        assertEquals(emptyList<String>(), referring)
    }

    @Test
    fun theReleasedComponentNameIsTheWorkingKeyboard() {
        val component = Class.forName(RELEASED_SERVICE)

        assertTrue(MsimeInputService::class.java.isAssignableFrom(component))
        component.getDeclaredConstructor().newInstance()
    }

    @Test
    @Config(qualifiers = "zh-rCN")
    fun homeSeesTheKeyboardAsEnabledUnderTheReleasedName() {
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        val component = ComponentName(context.packageName, RELEASED_SERVICE)
        shadowOf(imm).setEnabledInputMethodInfoList(
            listOf(InputMethodInfo(component.packageName, component.className, "ime", null))
        )

        val activity = Robolectric.buildActivity(HomeActivity::class.java).setup().get()

        val shown = texts(activity.window.decorView)
        assertTrue("$shown", "切换键盘" in shown && "启用键盘" !in shown)
    }

    @Test
    fun theDesktopKeepsOneIconUnderTheReleasedAliasNames() {
        val declared = launchers(PackageManager.MATCH_DISABLED_COMPONENTS)

        assertEquals(RELEASED_ALIASES.toSet(), declared.map { it.name }.toSet())
        assertEquals(setOf("app.msime.android.settings.SettingsActivity"), declared.map { it.targetActivity }.toSet())
        assertEquals(listOf("app.msime.android.MainActivityClassic"), launchers(0).map { it.name })
    }

    @Test
    fun aUserWhoSwitchedTheIconKeepsTheChosenOne() {
        val chosen = "app.msime.android.MainActivitySky"
        setState("app.msime.android.MainActivityClassic", PackageManager.COMPONENT_ENABLED_STATE_DISABLED)
        setState(chosen, PackageManager.COMPONENT_ENABLED_STATE_ENABLED)

        PackageReplacedReceiver().onReceive(context, Intent(Intent.ACTION_MY_PACKAGE_REPLACED))

        assertEquals(listOf(chosen), launchers(0).map { it.name })
    }

    @Test
    fun aDisabledHomeScreenIsRestoredAfterTheUpgrade() {
        val home = "app.msime.android.settings.SettingsActivity"
        setState(home, PackageManager.COMPONENT_ENABLED_STATE_DISABLED)

        PackageReplacedReceiver().onReceive(context, Intent(Intent.ACTION_MY_PACKAGE_REPLACED))

        assertEquals(
            PackageManager.COMPONENT_ENABLED_STATE_DEFAULT,
            context.packageManager.getComponentEnabledSetting(ComponentName(context.packageName, home))
        )
    }

    @Test
    fun otherBroadcastsChangeNothing() {
        val home = "app.msime.android.settings.SettingsActivity"
        setState(home, PackageManager.COMPONENT_ENABLED_STATE_DISABLED)

        PackageReplacedReceiver().onReceive(context, Intent(Intent.ACTION_BOOT_COMPLETED))

        assertEquals(
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            context.packageManager.getComponentEnabledSetting(ComponentName(context.packageName, home))
        )
    }

    private fun setState(name: String, state: Int) = context.packageManager.setComponentEnabledSetting(
        ComponentName(context.packageName, name),
        state,
        PackageManager.DONT_KILL_APP
    )

    private fun launchers(flags: Int): List<ActivityInfo> = context.packageManager
        .queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(context.packageName),
            flags
        )
        .map { it.activityInfo }

    @Test
    fun theVersionCodeInstallsOverTheReleasedPackage() {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        val (major, minor, patch) = info.versionName.orEmpty().substringBefore('-').split('.').map { it.toLong() }

        assertTrue(info.longVersionCode > RELEASED_VERSION_CODE)
        assertEquals((major + 1) * 1_000_000 + minor * 1_000 + patch, info.longVersionCode)
    }

    @Test
    fun oldDataIsLookedForBeforeAnythingElseRuns() {
        val manifest = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File("src/main/AndroidManifest.xml"))
        val application = manifest.getElementsByTagName("application").item(0) as Element

        assertEquals(".ime.MsimeApplication", application.getAttribute("android:name"))
    }

    @Test
    fun androidNineCanStillInstall() {
        assertEquals(28, context.applicationInfo.minSdkVersion)
    }

    private fun texts(view: View): List<String> = when (view) {
        is TextView -> listOf(view.text.toString())
        is ViewGroup -> (0 until view.childCount).flatMap { texts(view.getChildAt(it)) }
        else -> emptyList()
    }
}
