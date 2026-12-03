package dev.securemessenger

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf
import dagger.hilt.android.AndroidEntryPoint
import dev.securemessenger.data.calls.CallManager
import dev.securemessenger.data.calls.CallPhase
import dev.securemessenger.data.sync.AppVisibility
import dev.securemessenger.data.sync.MessageNotifier
import dev.securemessenger.data.sync.SyncService
import dev.securemessenger.ui.AdaptiveApp
import dev.securemessenger.ui.MessengerTheme
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var callManager: CallManager
    private val notificationKey = mutableStateOf<String?>(null)
    private val incomingCallAction = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureIncomingCallLaunch()
        notificationKey.value = intent.notificationConversationKey()
        incomingCallAction.value = intent.action.takeIf { it == ACTION_ACCEPT_INCOMING_CALL }
        AppVisibility.foreground = true
        if (BuildConfig.DEBUG) {
            window.decorView.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        }
        enableEdgeToEdge()
        setContent {
            MessengerTheme {
                AdaptiveApp(
                    notificationKey = notificationKey.value,
                    onNotificationHandled = ::onNotificationHandled,
                    incomingCallAction = incomingCallAction.value,
                    onIncomingCallActionHandled = ::onIncomingCallActionHandled,
                )
            }
        }
        SyncService.start(this)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        configureIncomingCallLaunch()
        notificationKey.value = intent.notificationConversationKey()
        incomingCallAction.value = intent.action.takeIf { it == ACTION_ACCEPT_INCOMING_CALL }
    }

    override fun onResume() {
        super.onResume()
        configureIncomingCallLaunch()
        AppVisibility.foreground = true
        MessageNotifier.clearMessages(this)
    }

    override fun onPause() {
        AppVisibility.foreground = false
        super.onPause()
    }

    private fun onIncomingCallActionHandled() {
        incomingCallAction.value = null
        if (intent.action == ACTION_ACCEPT_INCOMING_CALL) intent.action = null
    }

    private fun configureIncomingCallLaunch() {
        val callAction = intent.action == ACTION_OPEN_INCOMING_CALL || intent.action == ACTION_ACCEPT_INCOMING_CALL
        val show = callAction && callManager.state.value.phase == CallPhase.INCOMING
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(show)
            setTurnScreenOn(show)
        } else {
            val flags = WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            if (show) window.addFlags(flags) else window.clearFlags(flags)
        }
    }

    private fun onNotificationHandled() {
        notificationKey.value = null
        intent.removeExtra(EXTRA_NOTIFICATION_KEY)
        if (intent.action == ACTION_OPEN_CONVERSATION) intent.action = null
    }

    private fun Intent.notificationConversationKey(): String? =
        if (action == ACTION_OPEN_CONVERSATION) getStringExtra(EXTRA_NOTIFICATION_KEY) else null

    companion object {
        const val ACTION_OPEN_CONVERSATION = "dev.securemessenger.OPEN_CONVERSATION"
        const val ACTION_OPEN_INCOMING_CALL = "dev.securemessenger.OPEN_INCOMING_CALL"
        const val ACTION_ACCEPT_INCOMING_CALL = "dev.securemessenger.ACCEPT_INCOMING_CALL"
        const val ACTION_REJECT_INCOMING_CALL = "dev.securemessenger.REJECT_INCOMING_CALL"
        const val EXTRA_NOTIFICATION_KEY = "notification_key"
    }
}
