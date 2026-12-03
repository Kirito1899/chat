package dev.securemessenger.ui

import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dagger.hilt.android.EntryPointAccessors
import dev.securemessenger.MainActivity
import dev.securemessenger.di.AcceptanceEntryPoint
import java.io.ByteArrayOutputStream
import kotlin.test.Test
import kotlinx.coroutines.runBlocking
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProfileUpdateTest {
    @Test
    fun profile_and_avatar_are_updated_on_server() = runBlocking {
        val args = InstrumentationRegistry.getArguments()
        val email = args.getString("email") ?: error("email is required")
        val password = args.getString("password") ?: error("password is required")
        val displayName = args.getString("display_name") ?: error("display_name is required")
        val entry = EntryPointAccessors.fromApplication(
            ApplicationProvider.getApplicationContext<Context>(),
            AcceptanceEntryPoint::class.java,
        )
        if (entry.accounts().restore() == null) entry.accounts().login(email, password)
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        entry.messages().sync()
        entry.accounts().updateProfile(displayName)
        entry.accounts().updateAvatar(testImage())
        scenario.onActivity { it.finish() }
        Unit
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
