package dev.securemessenger.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.view.WindowManager
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import dagger.hilt.android.EntryPointAccessors
import dev.securemessenger.MainActivity
import dev.securemessenger.data.local.DirectConversationEntity
import dev.securemessenger.di.AcceptanceEntryPoint
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Rule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ProfileAcceptanceTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun real_profile_and_chat_settings() = runBlocking {
        val args = InstrumentationRegistry.getArguments()
        val action = args.getString("action") ?: error("action is required")
        val email = args.getString("email") ?: error("email is required")
        val password = args.getString("password") ?: error("password is required")
        val peer = args.getString("peer_username").orEmpty()
        val displayName = args.getString("display_name").orEmpty()
        keepScreenOn()
        ensureLogin(email, password)
        val entry = entryPoint(email, password)
        when (action) {
            "profile" -> {
                compose.onNodeWithTag("open_profile").performClick()
                compose.onNodeWithTag("display_name_input").performTextClearance()
                compose.onNodeWithTag("display_name_input").performTextInput(displayName)
                compose.onNodeWithTag("save_profile").performClick()
                compose.waitUntil(30_000) { compose.onAllNodesWithText("Профиль сохранён").fetchSemanticsNodes().isNotEmpty() }
                val updated = entry.accounts().updateAvatar(testImage())
                assertTrue(updated.avatarVersion > 0)
                compose.activityRule.scenario.onActivity { activity ->
                    ViewModelProvider(activity)[ProfileViewModel::class.java].load()
                }
                compose.waitUntil(30_000) {
                    var version = 0L
                    compose.activityRule.scenario.onActivity { activity ->
                        version = ViewModelProvider(activity)[ProfileViewModel::class.java].state.value.profile?.avatarVersion ?: 0
                    }
                    version > 0
                }
                compose.onNodeWithTag("current_password").performScrollTo().performTextInput(password)
                val newPassword = "$password-new"
                compose.onNodeWithTag("new_password").performScrollTo().performTextInput(newPassword)
                compose.onNodeWithTag("confirm_password").performScrollTo().performTextInput(newPassword)
                compose.onNodeWithTag("change_password").performScrollTo().performClick()
                compose.waitUntil(30_000) {
                    compose.onAllNodesWithText("Пароль изменён. Другие сессии завершены.").fetchSemanticsNodes().isNotEmpty()
                }
                entry.accounts().login(email, newPassword)
            }
            "settings" -> {
                val user = entry.accounts().searchByUsername(peer)
                assertEquals(displayName, user.displayName)
                assertTrue(user.avatarVersion > 0)
                val avatar = entry.accounts().avatar(user.username)
                assertEquals(512, BitmapFactory.decodeByteArray(avatar, 0, avatar.size).width)
                compose.activityRule.scenario.onActivity { activity ->
                    ViewModelProvider(activity)[ChatsViewModel::class.java].selectChat(user)
                }
                compose.waitUntil(20_000) { compose.onAllNodesWithTag("chat_settings").fetchSemanticsNodes().isNotEmpty() }
                val owner = requireNotNull(entry.accounts().restore()).accountId
                compose.onNodeWithTag("chat_settings").performClick()
                compose.onNodeWithTag("chat_pin").performClick()
                awaitConversation(owner, user.accountId) { it.pinnedAt > 0 }
                compose.onNodeWithTag("chat_settings").performClick()
                compose.onNodeWithTag("chat_mute").performClick()
                awaitConversation(owner, user.accountId) { it.muted }
                compose.onNodeWithTag("chat_settings").performClick()
                compose.onNodeWithTag("chat_archive").performClick()
                awaitConversation(owner, user.accountId) { it.archived }
                compose.waitUntil(10_000) { compose.onAllNodesWithTag("archive_toggle").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithTag("archive_toggle").performClick()
                compose.onNodeWithTag("conversation_${user.accountId}").performClick()
                compose.waitUntil(10_000) { compose.onAllNodesWithTag("chat_settings").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithTag("chat_settings").performClick()
                compose.onNodeWithTag("chat_archive").performClick()
                awaitConversation(owner, user.accountId) { !it.archived && it.pinnedAt > 0 && it.muted }
            }
            else -> error("Unknown action $action")
        }
        Unit
    }

    private suspend fun awaitConversation(owner: String, accountId: String, condition: (DirectConversationEntity) -> Boolean) {
        val entry = EntryPointAccessors.fromApplication(
            ApplicationProvider.getApplicationContext<Context>(),
            AcceptanceEntryPoint::class.java,
        )
        var latest: DirectConversationEntity? = null
        try {
            withTimeout(15_000) {
                while (true) {
                    val value = entry.database().directConversations().byAccount(owner, accountId)
                    latest = value
                    if (value != null && condition(value)) return@withTimeout
                    delay(100)
                }
            }
        } catch (error: kotlinx.coroutines.TimeoutCancellationException) {
            throw AssertionError("Conversation settings did not update: $latest", error)
        }
    }

    private fun ensureLogin(email: String, password: String) {
        compose.waitUntil(20_000) { compose.activityRule.scenario.state == Lifecycle.State.RESUMED }
        compose.waitUntil(20_000) {
            compose.onAllNodesWithTag("chat_list").fetchSemanticsNodes().isNotEmpty() ||
                compose.onAllNodesWithTag("email_input").fetchSemanticsNodes().isNotEmpty()
        }
        if (compose.onAllNodesWithTag("chat_list").fetchSemanticsNodes().isNotEmpty()) return
        compose.onNodeWithTag("email_input").performTextInput(email)
        compose.onNodeWithTag("password_input").performTextInput(password)
        compose.onNodeWithTag("primary_action").performClick()
        compose.waitUntil(30_000) { compose.onAllNodesWithTag("chat_list").fetchSemanticsNodes().isNotEmpty() }
    }

    private suspend fun entryPoint(email: String, password: String): AcceptanceEntryPoint {
        val entry = EntryPointAccessors.fromApplication(
            ApplicationProvider.getApplicationContext<Context>(),
            AcceptanceEntryPoint::class.java,
        )
        if (entry.accounts().restore() == null) entry.accounts().login(email, password)
        return entry
    }

    private fun keepScreenOn() {
        compose.activityRule.scenario.onActivity { activity ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(
                    "pm grant ${activity.packageName} android.permission.POST_NOTIFICATIONS",
                ).close()
            }
            activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                activity.setShowWhenLocked(true)
                activity.setTurnScreenOn(true)
            }
        }
    }

    private fun testImage(): ByteArray {
        val bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(0xff00897b.toInt())
        return ByteArrayOutputStream().also {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            bitmap.recycle()
        }.toByteArray()
    }
}
