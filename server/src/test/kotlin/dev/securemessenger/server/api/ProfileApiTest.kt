package dev.securemessenger.server.api

import dev.securemessenger.server.ApplicationDependencies
import dev.securemessenger.server.auth.AccountRecord
import dev.securemessenger.server.auth.AuthService
import dev.securemessenger.server.auth.FakeAuthRepository
import dev.securemessenger.server.auth.RecordingMailSender
import dev.securemessenger.server.configureApp
import dev.securemessenger.server.profile.AvatarCodec
import dev.securemessenger.server.profile.ProfileRepository
import dev.securemessenger.server.profile.ProfileService
import dev.securemessenger.server.security.Argon2PasswordHasher
import dev.securemessenger.server.security.TokenService
import dev.securemessenger.shared.ChangePasswordRequest
import dev.securemessenger.shared.EmailCodeRequest
import dev.securemessenger.shared.InviteResponse
import dev.securemessenger.shared.LoginRequest
import dev.securemessenger.shared.RegisterRequest
import dev.securemessenger.shared.TokenResponse
import dev.securemessenger.shared.UpdateProfileRequest
import dev.securemessenger.shared.UserProfileResponse
import dev.securemessenger.shared.UserResponse
import io.ktor.client.call.body
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.testing.testApplication
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class ProfileApiTest {
    @Test
    fun `profile avatar and password are private and mutable`() = testApplication {
        val authRepository = FakeAuthRepository()
        val mail = RecordingMailSender()
        val hasher = Argon2PasswordHasher()
        val clock = Clock.fixed(Instant.parse("2026-12-03T12:00:00Z"), ZoneOffset.UTC)
        val auth = AuthService(authRepository, hasher, TokenService(ByteArray(32) { 8 }), mail, clock)
        val profiles = ProfileService(FakeProfileRepository(authRepository), hasher, AvatarCodec(), clock)
        application { configureApp(ApplicationDependencies(auth, "a".repeat(48), profileService = profiles)) }
        val client = createClient { install(ContentNegotiation) { json() } }

        val invite = client.post("/v1/admin/invites") { header("X-Admin-Token", "a".repeat(48)) }
            .body<InviteResponse>().inviteCode
        client.post("/v1/auth/register") {
            contentType(ContentType.Application.Json)
            setBody(RegisterRequest(invite, "profile@example.com", "profile_user", "initial-password-1"))
        }
        client.post("/v1/auth/verify-email") {
            contentType(ContentType.Application.Json)
            setBody(EmailCodeRequest("profile@example.com", mail.messages.single().code))
        }
        val deviceId = UUID.randomUUID().toString()
        val tokens = client.post("/v1/auth/login") {
            contentType(ContentType.Application.Json)
            setBody(LoginRequest("profile@example.com", "initial-password-1", deviceId))
        }.body<TokenResponse>()
        fun io.ktor.client.request.HttpRequestBuilder.auth() = header("Authorization", "Bearer ${tokens.accessToken}")

        assertEquals(HttpStatusCode.Unauthorized, client.get("/v1/profile").status)
        val initial = client.get("/v1/profile") { auth() }.body<UserProfileResponse>()
        assertEquals("profile@example.com", initial.email)
        assertEquals(deviceId, initial.deviceId)
        assertEquals("", initial.displayName)

        val updated = client.put("/v1/profile") {
            auth()
            contentType(ContentType.Application.Json)
            setBody(UpdateProfileRequest("  Alex  "))
        }.body<UserProfileResponse>()
        assertEquals("Alex", updated.displayName)
        assertEquals("Alex", client.get("/v1/users/by-username/profile_user/profile") { auth() }.body<UserResponse>().displayName)

        assertEquals(HttpStatusCode.NotFound, client.get("/v1/users/by-username/profile_user/avatar") { auth() }.status)
        val withAvatar = client.put("/v1/profile/avatar") {
            auth()
            contentType(ContentType.Image.PNG)
            setBody(testImage())
        }.body<UserProfileResponse>()
        assertTrue(withAvatar.avatarVersion > initial.avatarVersion)
        val avatar = client.get("/v1/users/by-username/profile_user/avatar") { auth() }
        assertEquals(HttpStatusCode.OK, avatar.status)
        assertEquals(512, ImageIO.read(avatar.body<ByteArray>().inputStream()).width)

        val withoutAvatar = client.delete("/v1/profile/avatar") { auth() }.body<UserProfileResponse>()
        assertTrue(withoutAvatar.avatarVersion > withAvatar.avatarVersion)
        assertEquals(HttpStatusCode.NotFound, client.get("/v1/users/by-username/profile_user/avatar") { auth() }.status)

        assertEquals(HttpStatusCode.Unauthorized, client.post("/v1/profile/password") {
            auth()
            contentType(ContentType.Application.Json)
            setBody(ChangePasswordRequest("wrong-password", "new-password-123"))
        }.status)
        assertEquals(HttpStatusCode.NoContent, client.post("/v1/profile/password") {
            auth()
            contentType(ContentType.Application.Json)
            setBody(ChangePasswordRequest("initial-password-1", "new-password-123"))
        }.status)
        assertEquals(HttpStatusCode.Unauthorized, client.post("/v1/auth/login") {
            contentType(ContentType.Application.Json)
            setBody(LoginRequest("profile@example.com", "initial-password-1", deviceId))
        }.status)
        val newTokens = client.post("/v1/auth/login") {
            contentType(ContentType.Application.Json)
            setBody(LoginRequest("profile@example.com", "new-password-123", deviceId))
        }.body<TokenResponse>()
        assertNotEquals(tokens.accessToken, newTokens.accessToken)
    }

    private fun testImage(): ByteArray {
        val image = BufferedImage(800, 400, BufferedImage.TYPE_INT_RGB)
        image.setRGB(100, 100, 0x00ff00)
        return ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray()
    }
}

private class FakeProfileRepository(private val auth: FakeAuthRepository) : ProfileRepository {
    private val avatars = mutableMapOf<UUID, ByteArray>()

    override fun find(accountId: UUID): AccountRecord? = auth.accounts[accountId]

    override fun updateDisplayName(accountId: UUID, displayName: String): AccountRecord? =
        find(accountId)?.copy(displayName = displayName)?.also { auth.accounts[accountId] = it }

    override fun updateAvatar(accountId: UUID, avatar: ByteArray): AccountRecord? {
        avatars[accountId] = avatar
        return find(accountId)?.copy(avatarVersion = find(accountId)!!.avatarVersion + 1)?.also { auth.accounts[accountId] = it }
    }

    override fun deleteAvatar(accountId: UUID): AccountRecord? {
        avatars.remove(accountId)
        return find(accountId)?.copy(avatarVersion = find(accountId)!!.avatarVersion + 1)?.also { auth.accounts[accountId] = it }
    }

    override fun avatarByUsername(username: String): ByteArray? =
        auth.findAccountByUsername(username)?.let { avatars[it.id] }

    override fun changePassword(
        accountId: UUID,
        currentHash: String,
        newHash: String,
        exceptSessionId: UUID,
        now: Instant,
    ): Boolean {
        val account = find(accountId)?.takeIf { it.passwordHash == currentHash } ?: return false
        auth.accounts[accountId] = account.copy(passwordHash = newHash)
        auth.sessions.filter { it.session.accountId == accountId && it.session.sessionId != exceptSessionId }
            .forEach { it.revoked = true }
        return true
    }
}
