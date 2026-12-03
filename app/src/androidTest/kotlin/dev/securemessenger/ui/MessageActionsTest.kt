package dev.securemessenger.ui

import android.content.ClipboardManager
import android.content.Context
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.longClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.securemessenger.MainActivity
import dev.securemessenger.data.local.MessageEntity
import kotlin.test.Test
import kotlin.test.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MessageActionsTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Before
    fun keepScreenOn() {
        compose.activityRule.scenario.onActivity { activity ->
            activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    private fun setTestContent(content: @Composable () -> Unit) {
        compose.activityRule.scenario.onActivity { activity ->
            activity.setContent(content = content)
        }
        compose.waitForIdle()
    }

    @Test
    fun long_press_copies_text_and_shows_read_report() {
        val message = MessageEntity("outgoing", "direct:peer", "Copied text", true, 1L, "READ")
        setTestContent { MessageHistory(listOf(message)) }

        compose.onNodeWithTag("latest_outgoing_body").performTouchInput { longClick() }
        compose.onNodeWithTag("copy_message").performClick()
        val clipboard = ApplicationProvider.getApplicationContext<Context>().getSystemService(ClipboardManager::class.java)
        assertEquals("Copied text", clipboard.primaryClip?.getItemAt(0)?.text?.toString())

        compose.onNodeWithTag("latest_outgoing_body").performTouchInput { longClick() }
        compose.onNodeWithText("Статус: прочитано").assertIsDisplayed()
    }

    @Test
    fun search_selects_and_scrolls_to_matching_message() {
        val messages = (1 until 40).map { index ->
            MessageEntity("m$index", "direct:peer", "Message $index", false, index.toLong(), "READ")
        } + MessageEntity("target", "direct:peer", "Нужное слово", false, 100L, "READ")
        var selected: String? = null
        setTestContent {
            MessageSearchPanel(messages, onSelect = { selected = it }, onClose = {})
        }

        compose.onNodeWithTag("message_search_input").performTextInput("НУЖНОЕ")
        compose.onNodeWithTag("search_result_target").performClick()
        assertEquals("target", selected)
    }

    @Test
    fun selected_search_result_scrolls_into_view() {
        val messages = (1..100).map { index ->
            MessageEntity("m$index", "direct:peer", "Message $index", false, index.toLong(), "READ")
        }
        val selected = mutableStateOf<String?>(null)
        setTestContent { MessageHistory(messages, scrollToMessageId = selected.value) }
        compose.onNodeWithText("Message 100").assertIsDisplayed()

        compose.runOnUiThread { selected.value = "m1" }

        compose.onNodeWithText("Message 1").assertIsDisplayed()
    }
}
