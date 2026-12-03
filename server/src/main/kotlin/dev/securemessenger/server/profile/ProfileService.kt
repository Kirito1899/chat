package dev.securemessenger.server.profile

import dev.securemessenger.server.auth.AccountRecord
import dev.securemessenger.server.auth.AuthException
import dev.securemessenger.server.auth.AuthenticatedSession
import dev.securemessenger.server.security.PasswordHasher
import dev.securemessenger.shared.ChangePasswordRequest
import dev.securemessenger.shared.PasswordError
import dev.securemessenger.shared.PasswordPolicy
import dev.securemessenger.shared.UpdateProfileRequest
import dev.securemessenger.shared.UserProfileResponse
import dev.securemessenger.shared.UsernameNormalizer
import dev.securemessenger.shared.ValidationException
import java.time.Clock
import java.util.UUID
import java.util.concurrent.Semaphore

interface ProfileRepository {
    fun find(accountId: UUID): AccountRecord?
    fun updateDisplayName(accountId: UUID, displayName: String): AccountRecord?
    fun updateAvatar(accountId: UUID, avatar: ByteArray): AccountRecord?
    fun deleteAvatar(accountId: UUID): AccountRecord?
    fun avatarByUsername(username: String): ByteArray?
    fun changePassword(
        accountId: UUID,
        currentHash: String,
        newHash: String,
        exceptSessionId: UUID,
        now: java.time.Instant,
    ): Boolean
}

class ProfileService(
    private val repository: ProfileRepository,
    private val passwordHasher: PasswordHasher,
    private val avatarCodec: AvatarCodec,
    private val clock: Clock,
) {
    private val hashSlots = Semaphore(2)

    fun profile(session: AuthenticatedSession): UserProfileResponse =
        requireNotNull(repository.find(session.accountId)).response(session)

    fun update(session: AuthenticatedSession, request: UpdateProfileRequest): UserProfileResponse {
        val displayName = request.displayName.trim()
        if (displayName.length > 40 || displayName.any { it.isISOControl() }) {
            throw ValidationException("INVALID_DISPLAY_NAME")
        }
        return requireNotNull(repository.updateDisplayName(session.accountId, displayName)).response(session)
    }

    fun updateAvatar(session: AuthenticatedSession, bytes: ByteArray): UserProfileResponse {
        val avatar = avatarCodec.normalize(bytes)
        return requireNotNull(repository.updateAvatar(session.accountId, avatar)).response(session)
    }

    fun deleteAvatar(session: AuthenticatedSession): UserProfileResponse =
        requireNotNull(repository.deleteAvatar(session.accountId)).response(session)

    fun avatar(username: String): ByteArray? =
        repository.avatarByUsername(UsernameNormalizer.normalize(username))

    fun changePassword(session: AuthenticatedSession, request: ChangePasswordRequest) {
        when (PasswordPolicy.validate(request.newPassword)) {
            PasswordError.TOO_SHORT -> throw AuthException("PASSWORD_TOO_SHORT")
            PasswordError.TOO_LONG -> throw AuthException("PASSWORD_TOO_LONG")
            null -> Unit
        }
        val account = repository.find(session.accountId) ?: throw AuthException("INVALID_CREDENTIALS")
        val matches = withHashSlot { passwordHasher.verify(request.currentPassword, account.passwordHash) }
        if (!matches) throw AuthException("INVALID_CREDENTIALS")
        val newHash = withHashSlot { passwordHasher.hash(request.newPassword) }
        if (!repository.changePassword(account.id, account.passwordHash, newHash, session.sessionId, clock.instant())) {
            throw AuthException("INVALID_CREDENTIALS")
        }
    }

    private fun AccountRecord.response(session: AuthenticatedSession) = UserProfileResponse(
        accountId = id.toString(),
        deviceId = session.deviceId.toString(),
        username = username,
        displayName = displayName,
        email = email,
        avatarVersion = avatarVersion,
    )

    private inline fun <T> withHashSlot(block: () -> T): T {
        hashSlots.acquire()
        return try {
            block()
        } finally {
            hashSlots.release()
        }
    }
}
