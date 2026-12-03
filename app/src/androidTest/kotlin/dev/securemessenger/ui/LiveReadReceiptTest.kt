package dev.securemessenger.ui

import android.content.Context
import android.view.WindowManager
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dagger.hilt.android.EntryPointAccessors
import dev.securemessenger.MainActivity
import dev.securemessenger.di.AcceptanceEntryPoint
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LiveReadReceiptTest {
    @Test
    fun sender_receives_read_receipt_without_reopening_activity() = runBlocking {
        val args = InstrumentationRegistry.getArguments()
        val email = args.getString("email") ?: error("email is required")
        val password = args.getString("password") ?: error("password is required")
        val peer = args.getString("peer_username") ?: error("peer_username is required")
        val original = args.getString("display_name") ?: error("display_name is required")
        val entry = EntryPointAccessors.fromApplication(
            ApplicationProvider.getApplicationContext<Context>(),
            AcceptanceEntryPoint::class.java,
        )
        if (entry.accounts().restore() == null) entry.accounts().login(email, password)
        val user = entry.accounts().searchByUsername(peer)
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        var initialActivity = 0
        scenario.onActivity { activity ->
            activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            initialActivity = activity.hashCode()
            ViewModelProvider(activity)[ChatsViewModel::class.java].selectChat(user)
        }

        withTimeout(45_000) {
            entry.messages().observeMessages(user.accountId).first { chat ->
                chat.any { it.body == "Reply to $original" && it.status == "READ" }
            }
        }
        scenario.onActivity { activity ->
            assertEquals(initialActivity, activity.hashCode(), "Sender activity must remain open")
            activity.finish()
        }
        Unit
    }
}
