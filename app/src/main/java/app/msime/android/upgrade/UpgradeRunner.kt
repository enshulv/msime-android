package app.msime.android.upgrade

import android.content.Context
import android.os.Handler
import android.os.Looper
import app.msime.android.data.AppModeRepository
import app.msime.android.settings.RecentItems
import app.msime.android.settings.releasedPreferences
import java.util.concurrent.CountDownLatch

private const val RETRY_MILLIS = 500L

object UpgradeRunner {
    @Volatile
    var running = false
        private set

    @Synchronized
    fun start(
        context: Context,
        upgrade: LegacyUpgrade,
        open: (Context) -> UserDataTarget = ::releasedDataTarget,
        typing: Handler = Handler(Looper.getMainLooper()),
        spawn: (Runnable) -> Unit = { Thread(it, "msime-upgrade").start() }
    ) {
        if (running) return
        upgrade.forgiveAfterUpdate()
        upgrade.settleHelpcodeCopies()
        if (!upgrade.pending()) return
        upgrade.reopenFailed()
        running = true
        val application = context.applicationContext
        val work = Runnable {
            try {
                bringOver(application, upgrade, open, typing)
            } catch (error: Throwable) {
                upgrade.abandon(error)
            } finally {
                running = false
            }
        }
        try {
            spawn(work)
        } catch (error: Throwable) {
            running = false
            upgrade.abandon(error)
        }
    }

    private fun bringOver(
        context: Context,
        upgrade: LegacyUpgrade,
        open: (Context) -> UserDataTarget,
        typing: Handler
    ) {
        upgrade.importSettings()
        upgrade.importUsage(releasedPreferences(context), RecentItems(context), AppModeRepository.of(context))
        val prepared = upgrade.prepare()
        open(context).use { target ->
            upgrade.stage(prepared, target)
            val application = upgrade.application(prepared, target)
            do {
                application.announce()
                val more = onTypingThread(typing, application::step)
                application.seal()
            } while (more)
        }
    }

    private fun onTypingThread(main: Handler, step: () -> Boolean): Boolean {
        val done = CountDownLatch(1)
        var outcome = Result.success(false)
        val task = object : Runnable {
            override fun run() {
                outcome = runCatching {
                    var more = false
                    if (!UpgradeGate.applyIfFree { more = step() }) {
                        if (main.postDelayed(this, RETRY_MILLIS)) return
                        error("the typing thread takes no messages")
                    }
                    more
                }
                done.countDown()
            }
        }
        check(main.post(task)) { "the typing thread takes no messages" }
        done.await()
        return outcome.getOrThrow()
    }
}
