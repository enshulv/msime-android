package app.msime.android.engine

import app.msime.android.core.MsimeEngine
import java.io.File
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LanguageModelNativeTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun aMissingOrForeignFileOpensNoModel() {
        assertNull(LanguageModel.open(File(folder.root, "none.lm").path))
        val text = folder.newFile("text.lm").apply { writeText("not a model at all, only text") }
        assertNull(LanguageModel.open(text.path))
        MsimeEngine().use { it.useLanguageModel(null) }
    }
}
