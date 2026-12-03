package dev.securemessenger.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.securemessenger.data.calls.CallDirection
import dev.securemessenger.data.calls.CallPhase
import dev.securemessenger.data.calls.CallUiState
import dev.securemessenger.shared.UserResponse
import org.junit.Rule
import org.junit.runner.RunWith
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertTrue

@RunWith(AndroidJUnit4::class)
class CallScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val peer = UserResponse(UUID.randomUUID().toString(), "peer")

    @Test
    fun incoming_call_can_be_accepted_or_rejected() {
        var accepted = false
        var rejected = false
        compose.setContent {
            MessengerTheme {
                CallScreen(
                    state = CallUiState(CallPhase.INCOMING, UUID.randomUUID().toString(), peer, CallDirection.INCOMING),
                    onAccept = { accepted = true },
                    onReject = { rejected = true },
                    onEnd = {},
                    onDismissError = {},
                    onToggleMute = {},
                    onToggleVideo = {},
                    onToggleSpeaker = {},
                    onAttachRenderer = { _, _ -> },
                    onDetachRenderer = {},
                )
            }
        }

        compose.onNodeWithText("Входящий видеозвонок").assertIsDisplayed()
        compose.onNodeWithText("Принять").performClick()
        compose.onNodeWithText("Отклонить").performClick()
        assertTrue(accepted)
        assertTrue(rejected)
    }

    @Test
    fun active_call_shows_both_renderers_and_working_controls() {
        var muted = false
        var video = false
        var speaker = false
        var ended = false
        compose.setContent {
            MessengerTheme {
                CallScreen(
                    state = CallUiState(
                        phase = CallPhase.ACTIVE,
                        callId = UUID.randomUUID().toString(),
                        peer = peer,
                        direction = CallDirection.OUTGOING,
                        connectedAt = 1,
                    ),
                    onAccept = {},
                    onReject = {},
                    onEnd = { ended = true },
                    onDismissError = {},
                    onToggleMute = { muted = true },
                    onToggleVideo = { video = true },
                    onToggleSpeaker = { speaker = true },
                    onAttachRenderer = { _, _ -> },
                    onDetachRenderer = {},
                )
            }
        }

        compose.onNodeWithTag("remote_video").assertIsDisplayed()
        compose.onNodeWithTag("local_video").assertIsDisplayed()
        compose.onNodeWithContentDescription("Выключить микрофон").performClick()
        compose.onNodeWithContentDescription("Выключить камеру").performClick()
        compose.onNodeWithContentDescription("Выключить громкую связь").performClick()
        compose.onNodeWithContentDescription("Завершить звонок").performClick()
        assertTrue(muted)
        assertTrue(video)
        assertTrue(speaker)
        assertTrue(ended)
    }
}
