package dev.securemessenger.data.remote

import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.securemessenger.shared.RegisterRequest
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.runner.RunWith
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(AndroidJUnit4::class)
class ProductionNetworkTest {
    @Test
    fun https_health_and_registration_route_are_reachable() = runTest {
        val client = OkHttpClient()
        val base = "https://ami.87.247.142.137.sslip.io"
        client.newCall(Request.Builder().url("$base/v1/health").build()).execute().use { response ->
            assertEquals(200, response.code)
            assertTrue(response.body.string().contains("ok"))
        }
        val registration = Json.encodeToString(
            RegisterRequest.serializer(),
            RegisterRequest("a".repeat(43), "network@example.com", "network_test", "network-password-1"),
        )
        val request = Request.Builder()
            .url("$base/v1/auth/register")
            .post(registration.toRequestBody("application/json".toMediaType()))
            .build()
        client.newCall(request).execute().use { response ->
            assertEquals(400, response.code)
            assertTrue(response.body.string().contains("INVALID_INVITE"))
        }
    }
}
