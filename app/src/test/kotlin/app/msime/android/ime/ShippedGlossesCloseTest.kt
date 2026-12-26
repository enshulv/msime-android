package app.msime.android.ime

import app.msime.android.resources.optionalResources
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ShippedGlossesCloseTest {
    @Test
    fun closingTwiceDoesNotThrow() {
        val application = RuntimeEnvironment.getApplication()
        val glosses = ShippedGlosses(application, optionalResources(application)) {}

        glosses.close()
        glosses.close()
    }
}
