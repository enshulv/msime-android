package app.msime.android.asrcheck

import android.app.Activity
import android.os.Bundle
import android.util.Log
import java.io.File
import kotlin.concurrent.thread

private const val TAG = "ASRCHECK"

class AsrCheckActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val model = intent.getStringExtra("model").orEmpty()
        val inputs = File(filesDir, "asrcheck")
        val report = File(inputs, "result-$model.txt")
        inputs.mkdirs()
        report.delete()
        val say = { line: String ->
            Log.i(TAG, line)
            report.appendText("$line\n")
        }
        thread(name = "msime-asr-check") {
            runCatching { AsrCheck(applicationContext, inputs, say).run(model) }
                .onSuccess { say("DONE") }
                .onFailure { say("FAILED ${Log.getStackTraceString(it)}") }
            finish()
        }
    }
}
