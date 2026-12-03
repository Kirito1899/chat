package dev.securemessenger.data.updates

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.securemessenger.BuildConfig
import dev.securemessenger.data.remote.MessengerApi
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class UpdateAcceptanceTest {
    @Test
    fun available_update_downloads_and_passes_integrity_and_signature_checks() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val api = MessengerApi(
            BuildConfig.API_BASE_URL,
            OkHttpClient(),
            Json,
            BuildConfig.API_FALLBACK_URL.ifBlank { null },
        )
        val manager = UpdateManager(context, api)
        val manifest = assertNotNull(manager.check())
        assertTrue(manifest.versionCode > BuildConfig.VERSION_CODE)
        val file = manager.download(manifest) {}

        assertEquals(manifest.sizeBytes, file.length())
        assertEquals(context.packageName, context.packageManager.getPackageArchiveInfo(file.absolutePath, 0)?.packageName)
        Unit
    }
}
