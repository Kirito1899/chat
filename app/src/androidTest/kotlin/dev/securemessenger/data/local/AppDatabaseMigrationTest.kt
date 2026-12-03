package dev.securemessenger.data.local

import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import java.util.UUID
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.junit.Rule
import org.junit.Test

class AppDatabaseMigrationTest {
    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        AppDatabase::class.java,
        emptyList(),
        SupportOpenHelperFactory("migration-test-passphrase".toByteArray()),
    )

    init {
        System.loadLibrary("sqlcipher")
    }

    @Test
    fun direct_conversations_migration_preserves_existing_drafts() {
        val name = "migration-conversations-${UUID.randomUUID()}"
        helper.createDatabase(name, 5).use { database ->
            database.execSQL("INSERT INTO drafts(chatId, body, updatedAt) VALUES ('direct:peer', 'saved draft', 123)")
        }

        helper.runMigrationsAndValidate(name, 6, false, MIGRATION_5_6).use { database ->
            database.query("SELECT body FROM drafts WHERE chatId = 'direct:peer'").use { cursor ->
                check(cursor.moveToFirst())
                check(cursor.getString(0) == "saved draft")
            }
            database.query("PRAGMA table_info(direct_conversations)").use { cursor ->
                val columns = buildList { while (cursor.moveToNext()) add(cursor.getString(1)) }
                check("ownerAccountId" in columns)
                check("notificationKey" in columns)
                check("unreadCount" in columns)
            }
        }
    }

    @Test
    fun profile_and_chat_settings_migration_preserves_conversation() {
        val name = "migration-settings-${UUID.randomUUID()}"
        helper.createDatabase(name, 6).use { database ->
            database.execSQL(
                "INSERT INTO direct_conversations(ownerAccountId, accountId, username, notificationKey, lastBody, lastCreatedAt, lastOutgoing, unreadCount) VALUES ('owner', 'peer', 'peer_user', 'notification', 'saved message', 123, 0, 1)",
            )
        }

        helper.runMigrationsAndValidate(name, 7, false, MIGRATION_6_7).use { database ->
            database.query("SELECT lastBody, unreadCount, displayName, avatarVersion, pinnedAt, muted, archived FROM direct_conversations").use { cursor ->
                check(cursor.moveToFirst())
                check(cursor.getString(0) == "saved message")
                check(cursor.getInt(1) == 1)
                check(cursor.getString(2).isEmpty())
                check(cursor.getLong(3) == 0L)
                check(cursor.getLong(4) == 0L)
                check(cursor.getInt(5) == 0)
                check(cursor.getInt(6) == 0)
            }
        }
    }

    @Test
    fun replies_reactions_and_voice_metadata_migration_preserves_message() {
        val name = "migration-replies-${UUID.randomUUID()}"
        helper.createDatabase(name, 7).use { database ->
            database.execSQL("INSERT INTO messages(messageId, chatId, body, outgoing, createdAt, status) VALUES ('message', 'direct:peer', 'saved body', 0, 123, 'READ')")
        }

        helper.runMigrationsAndValidate(name, 8, false, MIGRATION_7_8).use { database ->
            database.query("SELECT body, reactionsJson FROM messages WHERE messageId = 'message'").use { cursor ->
                check(cursor.moveToFirst())
                check(cursor.getString(0) == "saved body")
                check(cursor.getString(1) == "{}")
            }
            database.query("PRAGMA table_info(media_uploads)").use { cursor ->
                val columns = buildList { while (cursor.moveToNext()) add(cursor.getString(1)) }
                check("durationMs" in columns)
                check("waveformJson" in columns)
            }
        }
    }

    @Test
    fun version_two_outbox_survives_migration_to_groups_and_media() {
        val name = "migration-${UUID.randomUUID()}"
        val messageId = UUID.randomUUID().toString()
        helper.createDatabase(name, 2).use { database ->
            database.execSQL("INSERT INTO outbox(messageId, requestJson, createdAt) VALUES (?, '{}', 123)", arrayOf(messageId))
        }

        // Signal tables have their own schema assertions in PersistentSignalStoreTest.
        helper.runMigrationsAndValidate(name, 4, false, MIGRATION_2_3, MIGRATION_3_4).use { database ->
            database.query("SELECT envelopeId, messageId, groupId FROM outbox WHERE messageId = ?", arrayOf(messageId)).use { cursor ->
                check(cursor.moveToFirst())
                check(cursor.getString(0) == messageId)
                check(cursor.getString(1) == messageId)
                check(cursor.isNull(2))
            }
            database.query("SELECT name FROM sqlite_master WHERE type = 'table' AND name = 'media_uploads'").use { cursor ->
                check(cursor.moveToFirst())
            }
            database.query("PRAGMA table_info(messages)").use { cursor ->
                val columns = buildList { while (cursor.moveToNext()) add(cursor.getString(1)) }
                check("mediaJson" in columns)
                check("senderAccountId" in columns)
            }
        }
    }
}
