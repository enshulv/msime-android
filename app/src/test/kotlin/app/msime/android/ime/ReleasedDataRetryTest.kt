package app.msime.android.ime

import android.content.Context
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import app.msime.android.R
import app.msime.android.core.AssetInstaller
import app.msime.android.core.MsimeEngine
import app.msime.android.settings.upgradeRecords
import app.msime.android.upgrade.Category
import app.msime.android.upgrade.LegacyFixture
import app.msime.android.upgrade.UpgradeRunner
import app.msime.android.upgrade.operation
import app.msime.android.upgrade.releasedDataTarget
import java.io.File
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

private const val RUN_LIMIT_NANOS = 60_000_000_000L
private val PAGE_REFRESH = Duration.ofSeconds(2)

@RunWith(RobolectricTestRunner::class)
class ReleasedDataRetryTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val state = upgradeRecords(context)
    private val old = LegacyFixture(context.filesDir, state)

    @Before
    fun setUp() {
        assertFalse("another test left a run unfinished", UpgradeRunner.running)
        state.edit().clear().commit()
        AssetInstaller.userDataDir(context).deleteRecursively()
        releasedDataTarget(context).close()
    }

    @After
    fun tearDown() {
        settle()
        state.edit().clear().commit()
        File(context.filesDir, "bootstrap").deleteRecursively()
        old.delete()
    }

    private fun settle() {
        val until = System.nanoTime() + RUN_LIMIT_NANOS
        do {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(20)
        } while (UpgradeRunner.running && System.nanoTime() < until)
        shadowOf(Looper.getMainLooper()).idleFor(PAGE_REFRESH)
    }

    private fun button(view: View, text: String): View? = when {
        view is TextView && view.text.toString() == text -> view
        view is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { button(view.getChildAt(it), text) }
        else -> null
    }

    private fun userWords(): List<String> {
        val engine = MsimeEngine()
        try {
            val dictionaries = AssetInstaller.dictDir(context)
            assertTrue(
                engine.init(
                    File(dictionaries, "pinyin.msd").absolutePath,
                    File(dictionaries, "english.msd").absolutePath,
                    AssetInstaller.userDataDir(context).absolutePath
                )
            )
            return engine.userWords().map(Any::toString)
        } finally {
            engine.close()
        }
    }

    @Test
    fun tryingAgainOnThePageBringsOverAKindThatWasPausedForCrashing() {
        old.journal { operation("pinyin", "ni'hao", "泥嚎", userInserted = 1) }
        repeat(3) {
            File(context.filesDir, "upgrade-in-flight").writeText("WORDS:prepare")
            old.upgrade().prepare()
        }
        val installed = context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode
        state.edit().putLong("attempts_build", installed).commit()
        val screen = Robolectric.buildActivity(ReleasedDataActivity::class.java).setup().get()
        settle()
        assertEquals("Crashed", old.upgrade().failures()[Category.WORDS])

        val retry = button(screen.window.decorView, context.getString(R.string.released_data_retry))
        checkNotNull(retry) { "the page offers no way to try again" }.performClick()
        settle()

        assertTrue(userWords().toString(), userWords().any { "泥嚎" in it })
        assertFalse(Category.WORDS in old.upgrade().failures())
    }
}
