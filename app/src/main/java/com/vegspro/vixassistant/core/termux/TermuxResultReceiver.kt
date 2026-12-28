package com.vegspro.vixassistant.core.termux

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class TermuxResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getIntExtra(EXTRA_EXECUTION_ID, -1)
        if (id < 0) return
        val bundle = intent.getBundleExtra("result")
        if (bundle == null) {
            TermuxResultBus.complete(id, TermuxExecutionResult(false, "", "", "Termux не вернул результат выполнения."))
            return
        }
        val stdout = bundle.getString("stdout").orEmpty().take(80_000)
        val stderr = bundle.getString("stderr").orEmpty().take(20_000)
        val error = bundle.getString("errmsg")
        val noServiceError = bundle.getInt("err", Activity.RESULT_OK) == Activity.RESULT_OK
        val exitCode = bundle.getInt("exitCode", -1)
        TermuxResultBus.complete(
            id,
            TermuxExecutionResult(noServiceError && exitCode == 0, stdout, stderr, error)
        )
    }

    companion object { const val EXTRA_EXECUTION_ID = "vix_termux_execution_id" }
}
