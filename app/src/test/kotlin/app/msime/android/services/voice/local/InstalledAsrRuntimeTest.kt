package app.msime.android.services.voice.local

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

private class StandInRuntime : AsrRuntime {
    override fun load(request: LoadRequest): LoadedModel = error("not loaded in this test")
}

class InstalledAsrRuntimeTest {
    private val name = StandInRuntime::class.java.name

    @Test
    fun aPackageWithTheNativeLibraryHasARuntime() {
        assertNotNull(installedAsrRuntime(name) { true })
    }

    @Test
    fun aPackageBuiltWithoutTheNativeLibraryHasNone() {
        assertNull(installedAsrRuntime(name) { false })
    }
}
