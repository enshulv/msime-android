package app.msime.android.upgrade

import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

object UpgradeGate {
    private val userData = ReentrantLock()

    fun <T> whileLoading(load: () -> T): T = userData.withLock(load)

    fun applyIfFree(apply: () -> Unit): Boolean {
        if (!userData.tryLock()) return false
        try {
            apply()
        } finally {
            userData.unlock()
        }
        return true
    }
}
