package dev.securemessenger.server.api

import dev.securemessenger.server.ApplicationDependencies
import dev.securemessenger.server.auth.AuthService
import dev.securemessenger.server.auth.FakeAuthRepository
import dev.securemessenger.server.auth.RecordingMailSender
import dev.securemessenger.server.configureApp
import dev.securemessenger.server.security.Argon2PasswordHasher
import dev.securemessenger.server.security.TokenService
import dev.securemessenger.server.updates.LocalUpdateStore
import dev.securemessenger.shared.UpdateManifest
import io.ktor.client.call.body
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.testing.testApplication
import java.nio.file.Files
import java.time.Clock
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlinx.serialization.json.Json

class UpdateApiTest {
    @Test
    fun `update manifest and apk are public but variant is restricted`() = testApplication {
        val root = Files.createTempDirectory("ami-update-test")
        val manifest = UpdateManifest("a", 4, "0.4.0", "ab".repeat(32), 4)
        Files.writeString(root.resolve("a.json"), Json.encodeToString(manifest))
        Files.write(root.resolve("a.apk"), byteArrayOf(1, 2, 3, 4))
        val auth = AuthService(
            FakeAuthRepository(),
            Argon2PasswordHasher(),
            TokenService(ByteArray(32) { 8 }),
            RecordingMailSender(),
            Clock.systemUTC(),
        )
        application {
            configureApp(ApplicationDependencies(auth, "a".repeat(48), updateStore = LocalUpdateStore(root)))
        }
        val client = createClient { install(ContentNegotiation) { json() } }

        assertEquals(manifest, client.get("/v1/updates/a/manifest").body<UpdateManifest>())
        assertContentEquals(byteArrayOf(1, 2, 3, 4), client.get("/v1/updates/a/download").body<ByteArray>())
        assertEquals(HttpStatusCode.NotFound, client.get("/v1/updates/b/manifest").status)
        assertEquals(HttpStatusCode.BadRequest, client.get("/v1/updates/c/manifest").status)
    }
}
