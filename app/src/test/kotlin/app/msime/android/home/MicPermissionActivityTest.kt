package app.msime.android.home

import android.Manifest
import android.content.pm.PackageManager
import android.provider.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MicPermissionActivityTest {
    private val application = RuntimeEnvironment.getApplication()

    private fun launched() = Robolectric.buildActivity(MicPermissionActivity::class.java).setup().get()

    private fun answer(activity: MicPermissionActivity, result: Int) = activity.onRequestPermissionsResult(
        shadowOf(activity).lastRequestedPermission.requestCode,
        arrayOf(Manifest.permission.RECORD_AUDIO),
        intArrayOf(result)
    )

    @Test
    fun asksForTheMicrophoneAtOnce() {
        val request = shadowOf(launched()).lastRequestedPermission
        assertEquals(listOf(Manifest.permission.RECORD_AUDIO), request.requestedPermissions.toList())
    }

    @Test
    fun beingGrantedJustGoesBack() {
        val activity = launched()
        answer(activity, PackageManager.PERMISSION_GRANTED)
        assertTrue(activity.isFinishing)
        assertNotEquals(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            shadowOf(activity).nextStartedActivity?.action
        )
    }

    @Test
    fun aRefusalThatCanBeAskedAgainJustGoesBack() {
        val activity = launched()
        shadowOf(application.packageManager)
            .setShouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO, true)
        answer(activity, PackageManager.PERMISSION_DENIED)
        assertTrue(activity.isFinishing)
        assertNotEquals(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            shadowOf(activity).nextStartedActivity?.action
        )
    }

    @Test
    fun aFinalRefusalOpensTheAppsSystemPage() {
        val activity = launched()
        answer(activity, PackageManager.PERMISSION_DENIED)
        assertTrue(activity.isFinishing)
        val opened = shadowOf(activity).nextStartedActivity
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, opened.action)
        assertEquals("package:${activity.packageName}", opened.data.toString())
    }
}
