package app.msime.android.testing

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences

class FakeContext : ContextWrapper(null) {
    private val files = mutableMapOf<String, FakePreferences>()

    fun preferences(name: String): FakePreferences = files.getOrPut(name) { FakePreferences() }

    override fun getApplicationContext(): Context = this

    override fun getSharedPreferences(name: String, mode: Int): SharedPreferences {
        require(mode == Context.MODE_PRIVATE)
        return preferences(name)
    }
}
