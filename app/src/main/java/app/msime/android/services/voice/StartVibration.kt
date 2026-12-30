package app.msime.android.services.voice

import android.content.Context
import android.os.VibrationEffect
import android.os.Vibrator

private const val DURATION_MILLIS = 30L
private const val AMPLITUDE = 80

class StartVibration(private val context: Context) : () -> Unit {
    override fun invoke() {
        try {
            val vibrator = context.getSystemService(Vibrator::class.java) ?: return
            if (!vibrator.hasVibrator()) return
            vibrator.vibrate(VibrationEffect.createOneShot(DURATION_MILLIS, AMPLITUDE))
        } catch (e: Exception) {
            return
        }
    }
}
