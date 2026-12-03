package dev.securemessenger.server.profile

import dev.securemessenger.server.auth.AccountRecord
import dev.securemessenger.server.storage.transaction
import java.sql.Connection
import java.sql.ResultSet
import java.sql.Timestamp
import java.time.Instant
import java.util.UUID
import javax.sql.DataSource

class JdbcProfileRepository(private val dataSource: DataSource) : ProfileRepository {
    override fun find(accountId: UUID): AccountRecord? = dataSource.connection.use { it.accountById(accountId) }

    override fun updateDisplayName(accountId: UUID, displayName: String): AccountRecord? = dataSource.transaction { connection ->
        connection.prepareStatement("UPDATE accounts SET display_name = ? WHERE id = ?").use { statement ->
            statement.setString(1, displayName)
            statement.setObject(2, accountId)
            statement.executeUpdate()
        }
        connection.accountById(accountId)
    }

    override fun updateAvatar(accountId: UUID, avatar: ByteArray): AccountRecord? = dataSource.transaction { connection ->
        connection.prepareStatement(
            "UPDATE accounts SET avatar = ?, avatar_version = avatar_version + 1 WHERE id = ?",
        ).use { statement ->
            statement.setBytes(1, avatar)
            statement.setObject(2, accountId)
            statement.executeUpdate()
        }
        connection.accountById(accountId)
    }

    override fun deleteAvatar(accountId: UUID): AccountRecord? = dataSource.transaction { connection ->
        connection.prepareStatement(
            "UPDATE accounts SET avatar = NULL, avatar_version = avatar_version + 1 WHERE id = ?",
        ).use { statement ->
            statement.setObject(1, accountId)
            statement.executeUpdate()
        }
        connection.accountById(accountId)
    }

    override fun avatarByUsername(username: String): ByteArray? = dataSource.connection.use { connection ->
        connection.prepareStatement(
            "SELECT avatar FROM accounts WHERE username_normalized = ? AND email_verified = TRUE",
        ).use { statement ->
            statement.setString(1, username)
            statement.executeQuery().use { result ->
                if (result.next()) result.getBytes("avatar") else null
            }
        }
    }

    override fun changePassword(
        accountId: UUID,
        currentHash: String,
        newHash: String,
        exceptSessionId: UUID,
        now: Instant,
    ): Boolean = dataSource.transaction { connection ->
        val updated = connection.prepareStatement(
            "UPDATE accounts SET password_hash = ? WHERE id = ? AND password_hash = ?",
        ).use { statement ->
            statement.setString(1, newHash)
            statement.setObject(2, accountId)
            statement.setString(3, currentHash)
            statement.executeUpdate()
        }
        if (updated == 0) return@transaction false
        connection.prepareStatement(
            "UPDATE sessions SET revoked_at = ? WHERE account_id = ? AND id <> ? AND revoked_at IS NULL",
        ).use { statement ->
            statement.setTimestamp(1, Timestamp.from(now))
            statement.setObject(2, accountId)
            statement.setObject(3, exceptSessionId)
            statement.executeUpdate()
        }
        true
    }

    private fun Connection.accountById(accountId: UUID): AccountRecord? =
        prepareStatement(
            """
            SELECT id, email, username, password_hash, email_verified, display_name, avatar_version
            FROM accounts WHERE id = ?
            """.trimIndent(),
        ).use { statement ->
            statement.setObject(1, accountId)
            statement.executeQuery().use { result ->
                if (result.next()) result.account() else null
            }
        }

    private fun ResultSet.account() = AccountRecord(
        id = getObject("id", UUID::class.java),
        email = getString("email"),
        username = getString("username"),
        passwordHash = getString("password_hash"),
        emailVerified = getBoolean("email_verified"),
        displayName = getString("display_name"),
        avatarVersion = getLong("avatar_version"),
    )
}
