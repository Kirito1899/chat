package dev.securemessenger.ui

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.media3.exoplayer.ExoPlayer
import org.junit.Rule
import org.junit.runner.RunWith
import kotlin.test.Test

@RunWith(AndroidJUnit4::class)
class MediaViewerTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun image_opens_fullscreen_and_closes() {
        compose.setContent {
            MessengerTheme {
                MediaImagePreview(ImageBitmap(32, 32), "photo.png")
            }
        }

        compose.onNodeWithTag("media_fullscreen").assertDoesNotExist()
        compose.onNodeWithTag("media_image").performClick()
        compose.onNodeWithTag("media_fullscreen").assertIsDisplayed()
        compose.onNodeWithContentDescription("Закрыть").performClick()
        compose.onNodeWithTag("media_fullscreen").assertDoesNotExist()
    }

    @Test
    fun video_opens_fullscreen_and_closes() {
        compose.setContent {
            val context = LocalContext.current
            val player = remember { ExoPlayer.Builder(context).build() }
            DisposableEffect(player) {
                onDispose { player.release() }
            }
            MessengerTheme {
                MediaVideoPlayer(player) { _, _ -> ExoPlayer.Builder(context).build() }
            }
        }

        compose.onNodeWithTag("open_video_fullscreen").performClick()
        compose.onNodeWithTag("media_video_fullscreen").assertIsDisplayed()
        compose.onNodeWithContentDescription("Закрыть").performClick()
        compose.onNodeWithTag("media_fullscreen").assertDoesNotExist()
    }
}
