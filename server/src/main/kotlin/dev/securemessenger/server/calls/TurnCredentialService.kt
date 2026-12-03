package dev.securemessenger.server.calls

import dev.securemessenger.shared.TurnCredentialsResponse
import java.time.Clock
import java.time.Duration
import java.util.Base64
import java.util.UUID
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

class TurnCredentialService(
    secret: ByteArray,
    private val domain: String,
    private val ttl: Duration = Duration.ofHours(1),
    private val clock: Clock = Clock.systemUTC(),
) {
    private val secret = secret.copyOf()

    init {
        require(this.secret.size >= 32) { "TURN secret must contain at least 32 bytes" }
        require(domain.matches(Regex("[A-Za-z0-9.-]+"))) { "Invalid TURN domain" }
        require(!ttl.isNegative && !ttl.isZero && ttl <= Duration.ofHours(12)) { "Invalid TURN credential TTL" }
    }

    fun credentials(): TurnCredentialsResponse {
        val expiresAt = clock.instant() + ttl
        val username = "${expiresAt.epochSecond}:${UUID.randomUUID()}"
        val mac = Mac.getInstance("HmacSHA1")
        mac.init(SecretKeySpec(secret, "HmacSHA1"))
        return TurnCredentialsResponse(
            username = username,
            credential = Base64.getEncoder().encodeToString(mac.doFinal(username.toByteArray(Charsets.UTF_8))),
            expiresAt = expiresAt.toEpochMilli(),
            urls = listOf(
                "turn:$domain:3478?transport=udp",
                "turns:$domain:5349?transport=tcp",
            ),
        )
    }
}
