package dev.securemessenger.shared

import kotlinx.serialization.Serializable

@Serializable
data class TurnCredentialsResponse(
    val username: String,
    val credential: String,
    val expiresAt: Long,
    val urls: List<String>,
)
