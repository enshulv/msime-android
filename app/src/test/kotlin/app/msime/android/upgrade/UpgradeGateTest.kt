package app.msime.android.upgrade

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpgradeGateTest {
    @Test
    fun oldDataIsNeverAppliedWhileTheDictionariesAreLoading() {
        val loading = CountDownLatch(1)
        val release = CountDownLatch(1)
        val loader = Thread {
            UpgradeGate.whileLoading {
                loading.countDown()
                release.await(5, TimeUnit.SECONDS)
            }
        }
        loader.start()
        assertTrue(loading.await(5, TimeUnit.SECONDS))
        var applied = false

        assertFalse(UpgradeGate.applyIfFree { applied = true })
        assertFalse(applied)
        release.countDown()
        loader.join()
        assertTrue(UpgradeGate.applyIfFree { applied = true })
        assertTrue(applied)
    }
}
