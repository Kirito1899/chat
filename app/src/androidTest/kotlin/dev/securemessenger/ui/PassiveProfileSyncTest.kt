package dev.securemessenger.ui

import android.content.Context
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dagger.hilt.android.EntryPointAccessors
import dev.securemessenger.MainActivity
import dev.securemessenger.di.AcceptanceEntryPoint
import kotlin.test.Test
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PassiveProfileSyncTest {
    @Test
    fun profile_updates_arrive_without_searching_again() = runBlocking {
        val args = InstrumentationRegistry.getArguments()
        val email = args.getString("email") ?: error("email is required")
        val password = args.getString("password") ?: error("password is required")
        val peer = args.getString("peer_username") ?: error("peer_username is required")
        val displayName = args.getString("display_name") ?: error("display_name is required")
        val entry = EntryPointAccessors.fromApplication(
            ApplicationProvider.getApplicationContext<Context>(),
            AcceptanceEntryPoint::class.java,
        )
        if (entry.accounts().restore() == null) entry.accounts().login(email, password)
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        val owner = requireNotNull(entry.accounts().restore()).accountId

        withTimeout(45_000) {
            entry.database().directConversations().observe(owner).first { conversations ->
                conversations.any { it.username == peer && it.displayName == displayName && it.avatarVersion >= 2 }
            }
        }
        scenario.onActivity { it.finish() }
        Unit
    }
}
