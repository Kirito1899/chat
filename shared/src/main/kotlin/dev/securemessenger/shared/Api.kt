package dev.securemessenger.shared

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.Serializable

@Serializable
data class InviteResponse(val inviteCode: String)

@Serializable
data class RegisterRequest(
    val inviteCode: String,
    val email: String,
    val username: String,
    val password: String,
)

@Serializable
data class RegisterResponse(val accountId: String, val email: String)

@Serializable
data class EmailCodeRequest(val email: String, val code: String)

@Serializable
data class ResendVerificationRequest(val email: String)

@Serializable
data class LoginRequest(val email: String, val password: String, val deviceId: String)

@Serializable
data class TokenResponse(
    val accessToken: String,
    val refreshToken: String,
    val accessExpiresAt: Long,
    val refreshExpiresAt: Long,
    val accountId: String,
    val deviceId: String,
    val username: String,
)

@Serializable
data class RefreshRequest(val refreshToken: String)

@Serializable
data class LogoutRequest(val refreshToken: String)

@Serializable
data class RecoveryRequest(val email: String)

@Serializable
data class PasswordResetRequest(val email: String, val code: String, val newPassword: String)

@Serializable
data class UserResponse(
    val accountId: String,
    val username: String,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val displayName: String = "",
    @EncodeDefault(EncodeDefault.Mode.NEVER) val avatarVersion: Long = 0,
)

@Serializable
data class UserProfileResponse(
    val accountId: String,
    val deviceId: String,
    val username: String,
    val displayName: String,
    val email: String,
    val avatarVersion: Long,
)

@Serializable
data class UpdateProfileRequest(val displayName: String)

@Serializable
data class ChangePasswordRequest(val currentPassword: String, val newPassword: String)

@Serializable
data class ErrorResponse(val code: String)

@Serializable
data class HealthResponse(val status: String)

@Serializable
data class UpdateManifest(
    val variant: String,
    val versionCode: Int,
    val versionName: String,
    val sha256: String,
    val sizeBytes: Long,
)
