package dev.securemessenger.ui

import android.content.Context
import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dagger.hilt.android.EntryPointAccessors
import dev.securemessenger.MainActivity
import dev.securemessenger.di.AcceptanceEntryPoint
import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AvatarLargeImageTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun large_camera_photo_can_be_edited_and_uploaded() = runBlocking {
        val args = InstrumentationRegistry.getArguments()
        val email = args.getString("email") ?: error("email is required")
        val password = args.getString("password") ?: error("password is required")
        val context = ApplicationProvider.getApplicationContext<Context>()
        val entry = EntryPointAccessors.fromApplication(context, AcceptanceEntryPoint::class.java)
        entry.accounts().login(email, password)
        val image = File(context.filesDir, "updates/avatar-test.jpg")
        require(image.isFile && image.length() > 0) { "Avatar test image is not installed" }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", image)
        lateinit var viewModel: ProfileViewModel
        compose.activityRule.scenario.onActivity { activity ->
            activity.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            viewModel = ViewModelProvider(activity)[ProfileViewModel::class.java]
            activity.setContent {
                AvatarEditorDialog(
                    uri = uri,
                    onDismiss = {},
                    onSave = { rotation, cropScale, centerX, centerY ->
                        viewModel.updateAvatar(uri, rotation, cropScale, centerX, centerY)
                    },
                )
            }
        }

        compose.onNodeWithTag("avatar_save").assertIsDisplayed()
        compose.onNodeWithTag("avatar_rotate").performClick()
        compose.onNodeWithTag("avatar_save").performClick()
        compose.waitUntil(30_000) { viewModel.state.value.info == "AVATAR_SAVED" }
        assertTrue(requireNotNull(viewModel.state.value.profile).avatarVersion > 0)
        Unit
    }
}
