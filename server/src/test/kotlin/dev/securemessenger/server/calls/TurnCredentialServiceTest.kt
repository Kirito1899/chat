package dev.securemessenger.server.calls

import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TurnCredentialServiceTest {
    @Test
    fun credentials_are_temporary_and_relay_only() {
        val now = Instant.parse("2026-11-27T12:00:00Z")
        val secret = ByteArray(32) { 7 }
        val service = TurnCredentialService(secret, "chat.example.org", clock = Clock.fixed(now, ZoneOffset.UTC))

        val first = service.credentials()
        val second = service.credentials()

        assertEquals(now.toEpochMilli() + 3_600_000, first.expiresAt)
        assertTrue(first.username.startsWith("${now.epochSecond + 3600}:"))
        assertEquals(20, Base64.getDecoder().decode(first.credential).size)
        assertFalse(first.credential == second.credential)
        assertEquals(
            listOf("turn:chat.example.org:3478?transport=udp", "turns:chat.example.org:5349?transport=tcp"),
            first.urls,
        )
    }
}
