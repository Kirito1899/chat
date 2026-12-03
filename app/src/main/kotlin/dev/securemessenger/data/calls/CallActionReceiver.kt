package dev.securemessenger.data.calls

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dagger.hilt.android.AndroidEntryPoint
import dev.securemessenger.MainActivity
import javax.inject.Inject

@AndroidEntryPoint
class CallActionReceiver : BroadcastReceiver() {
    @Inject lateinit var calls: CallManager

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == MainActivity.ACTION_REJECT_INCOMING_CALL) calls.rejectCall()
    }
}
