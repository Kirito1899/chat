package dev.securemessenger.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import dev.securemessenger.data.local.DirectConversationEntity
import dev.securemessenger.data.local.MessageEntity
import dev.securemessenger.shared.TokenResponse
import dev.securemessenger.shared.UserResponse
import dev.securemessenger.shared.GroupResponse
import dev.securemessenger.shared.GroupMemberResponse
import dev.securemessenger.data.GroupConversation
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.runner.RunWith
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals

@RunWith(AndroidJUnit4::class)
class AdaptiveAppTest {
    @get:Rule
    val compose = createComposeRule()

    private val session = TokenResponse(
        "access",
        "refresh",
        1,
        2,
        UUID.randomUUID().toString(),
        UUID.randomUUID().toString(),
        "test_user",
    )
    private val chat = UserResponse(UUID.randomUUID().toString(), "friend_user")

    @Test
    fun wide_layout_keeps_list_and_selected_chat_visible() {
        compose.setContent {
            HomeLayout(
                isWide = true,
                fold = FoldState(),
                session = session,
                searchResult = null,
                selectedChat = chat,
                draft = "",
                busy = false,
                error = null,
                onSearch = {},
                onSelect = {},
                onCloseChat = {},
                onDraftChange = {},
                onLogout = {},
            )
        }
        compose.onNodeWithTag("chat_list").assertIsDisplayed()
        compose.onNodeWithTag("chat_detail").assertIsDisplayed()
    }

    @Test
    fun horizontal_half_opened_fold_separates_content_and_input() {
        compose.setContent {
            HomeLayout(
                isWide = false,
                fold = FoldState(halfOpened = true, horizontal = true),
                session = session,
                searchResult = null,
                selectedChat = chat,
                draft = "Черновик",
                busy = false,
                error = null,
                onSearch = {},
                onSelect = {},
                onCloseChat = {},
                onDraftChange = {},
                onLogout = {},
            )
        }
        compose.onNodeWithTag("flex_content").assertIsDisplayed()
        compose.onNodeWithTag("flex_input").assertIsDisplayed()
        compose.onNodeWithTag("message_input").assertIsDisplayed()
    }

    @Test
    fun message_history_displays_incoming_and_outgoing_messages() {
        val messages = listOf(
            message(id = "incoming", body = "Входящее сообщение", outgoing = false, status = "DELIVERED"),
            message(id = "outgoing", body = "Исходящее сообщение", outgoing = true, status = "SENT"),
        )

        showChat(messages = messages)

        compose.onNodeWithText("Входящее сообщение").assertIsDisplayed()
        compose.onNodeWithText("Исходящее сообщение").assertIsDisplayed()
    }

    @Test
    fun message_history_displays_all_outgoing_delivery_statuses() {
        val statuses = listOf("PENDING", "SENT", "DELIVERED", "READ")
        val messages = statuses.map { status ->
            message(id = status, body = "Сообщение $status", outgoing = true, status = status)
        }

        showChat(messages = messages)

        statuses.forEach { status ->
            compose.onNodeWithText("Сообщение $status").assertIsDisplayed()
            compose.onNodeWithContentDescription(
                when (status) {
                    "PENDING" -> "Ожидает отправки"
                    "SENT" -> "Отправлено"
                    "DELIVERED" -> "Доставлено"
                    else -> "Прочитано"
                },
            ).assertIsDisplayed()
        }
    }

    @Test
    fun composer_enables_send_for_nonblank_draft_and_sends_it() {
        var sentDraft: String? = null
        showChat(draft = "  Сообщение  ", onSend = { sentDraft = it })

        compose.onNodeWithTag("send_button").assertIsEnabled().performClick()

        assertEquals("  Сообщение  ", sentDraft)
    }

    @Test
    fun composer_disables_send_for_blank_draft() {
        showChat(draft = " \n\t ")

        compose.onNodeWithTag("send_button").assertIsNotEnabled()
    }

    @Test
    fun first_incoming_conversation_shows_preview_time_and_unread_count_and_opens() {
        val conversation = DirectConversationEntity(
            ownerAccountId = session.accountId,
            accountId = chat.accountId,
            username = chat.username,
            lastBody = "Первое входящее",
            lastCreatedAt = System.currentTimeMillis(),
            unreadCount = 2,
        )
        var selected: UserResponse? = null
        compose.setContent {
            HomeLayout(
                isWide = false,
                fold = FoldState(),
                session = session,
                searchResult = null,
                selectedChat = null,
                draft = "",
                busy = false,
                error = null,
                onSearch = {},
                onSelect = { selected = it },
                onCloseChat = {},
                onDraftChange = {},
                onLogout = {},
                conversations = listOf(conversation),
            )
        }

        compose.onNodeWithText("@${chat.username}").assertIsDisplayed()
        compose.onNodeWithText("Первое входящее").assertIsDisplayed()
        compose.onNodeWithText("2").assertIsDisplayed()
        compose.onNodeWithTag("conversation_${chat.accountId}").performClick()

        assertEquals(chat, selected)
    }

    @Test
    fun group_card_click_selects_group() {
        val groups = List(30) { index ->
            GroupConversation(
                GroupResponse(
                    "group-$index",
                    session.accountId,
                    listOf(GroupMemberResponse(session.accountId, session.username, "OWNER")),
                ),
                "Private group $index",
            )
        }
        val target = groups.last()
        var selected: GroupConversation? = null
        compose.setContent {
            HomeLayout(
                isWide = false,
                fold = FoldState(),
                session = session,
                searchResult = null,
                selectedChat = null,
                draft = "",
                busy = false,
                error = null,
                onSearch = {},
                onSelect = {},
                onCloseChat = {},
                onDraftChange = {},
                onLogout = {},
                groups = groups,
                onSelectGroup = { selected = it },
            )
        }

        compose.onNodeWithTag("chat_list").performScrollToNode(hasTestTag("group_item_${target.group.groupId}"))
        compose.onNodeWithTag("group_item_${target.group.groupId}").performClick()

        assertEquals(target, selected)
    }

    @Test
    fun group_creation_form_survives_group_list_loading() {
        val groups = mutableStateOf(emptyList<GroupConversation>())
        compose.setContent {
            HomeLayout(
                isWide = false,
                fold = FoldState(),
                session = session,
                searchResult = null,
                selectedChat = null,
                draft = "",
                busy = false,
                error = null,
                onSearch = {},
                onSelect = {},
                onCloseChat = {},
                onDraftChange = {},
                onLogout = {},
                groups = groups.value,
            )
        }
        compose.onNodeWithTag("create_group_toggle").performClick()
        compose.onNodeWithTag("group_title_input").performTextInput("Новая группа")

        compose.runOnIdle {
            groups.value = listOf(
                GroupConversation(
                    GroupResponse(
                        "loaded-group",
                        session.accountId,
                        listOf(GroupMemberResponse(session.accountId, session.username, "OWNER")),
                    ),
                    "Loaded group",
                ),
            )
        }

        compose.onNodeWithTag("group_title_input").assertIsDisplayed()
        assertEquals(
            "Новая группа",
            compose.onNodeWithTag("group_title_input").fetchSemanticsNode().config[SemanticsProperties.EditableText].text,
        )
    }

    @Test
    fun group_key_readiness_error_is_visible() {
        compose.setContent {
            GroupCreationSection(false, null, { _, _ -> }, "RECIPIENT_NOT_READY")
        }

        compose.onNodeWithTag("group_error").assertIsDisplayed()
    }

    @Test
    fun chat_settings_menu_invokes_pin_mute_and_archive_callbacks() {
        var pinned: Boolean? = null
        var muted: Boolean? = null
        var archived: Boolean? = null
        compose.setContent {
            HomeLayout(
                isWide = false,
                fold = FoldState(),
                session = session,
                searchResult = null,
                selectedChat = chat,
                draft = "",
                busy = false,
                error = null,
                onSearch = {},
                onSelect = {},
                onCloseChat = {},
                onDraftChange = {},
                onLogout = {},
                onPinnedChange = { pinned = it },
                onMutedChange = { muted = it },
                onArchivedChange = { archived = it },
            )
        }

        compose.onNodeWithTag("chat_settings").performClick()
        compose.onNodeWithTag("chat_pin").performClick()
        compose.onNodeWithTag("chat_settings").performClick()
        compose.onNodeWithTag("chat_mute").performClick()
        compose.onNodeWithTag("chat_settings").performClick()
        compose.onNodeWithTag("chat_archive").performClick()

        assertEquals(true, pinned)
        assertEquals(true, muted)
        assertEquals(true, archived)
    }

    @Test
    fun archived_conversations_are_hidden_from_main_list() {
        val visible = DirectConversationEntity(session.accountId, "visible", "visible_user")
        val archived = DirectConversationEntity(session.accountId, "archived", "archived_user", archived = true)
        compose.setContent {
            HomeLayout(
                isWide = false,
                fold = FoldState(),
                session = session,
                searchResult = null,
                selectedChat = null,
                draft = "",
                busy = false,
                error = null,
                onSearch = {},
                onSelect = {},
                onCloseChat = {},
                onDraftChange = {},
                onLogout = {},
                conversations = listOf(visible, archived),
                showArchived = false,
            )
        }

        compose.onNodeWithText("@visible_user").assertIsDisplayed()
        compose.onNodeWithText("@archived_user").assertDoesNotExist()
        compose.onNodeWithTag("archive_toggle").assertIsDisplayed()
    }

    @Test
    fun reply_and_reaction_are_visible_in_message_bubble() {
        val message = MessageEntity(
            messageId = "message",
            chatId = chat.accountId,
            body = "Ответное сообщение",
            outgoing = false,
            createdAt = 1L,
            status = "READ",
            replyToId = "original",
            replyToBody = "Исходный текст",
            replyToSender = "friend_user",
            reactionsJson = "{\"🔥\":[\"one\",\"two\"]}",
        )
        compose.setContent { MessageBubble(message, latestOutgoing = false) }

        compose.onNodeWithText("Исходный текст").assertIsDisplayed()
        compose.onNodeWithText("🔥 2").assertIsDisplayed()
        compose.onNodeWithText("Ответное сообщение").assertIsDisplayed()
    }

    @Test
    fun available_update_button_invokes_download() {
        var clicked = false
        compose.setContent {
            HomeLayout(
                isWide = false,
                fold = FoldState(),
                session = session,
                searchResult = null,
                selectedChat = null,
                draft = "",
                busy = false,
                error = null,
                onSearch = {},
                onSelect = {},
                onCloseChat = {},
                onDraftChange = {},
                onLogout = {},
                updateVersion = "9.9.0",
                onUpdate = { clicked = true },
            )
        }

        compose.onNodeWithTag("download_update").performClick()
        assertEquals(true, clicked)
    }

    private fun showChat(
        draft: String = "",
        messages: List<MessageEntity> = emptyList(),
        onSend: (String) -> Unit = {},
    ) {
        compose.setContent {
            HomeLayout(
                isWide = false,
                fold = FoldState(),
                session = session,
                searchResult = null,
                selectedChat = chat,
                draft = draft,
                busy = false,
                error = null,
                onSearch = {},
                onSelect = {},
                onCloseChat = {},
                onDraftChange = {},
                onLogout = {},
                messages = messages,
                onSend = onSend,
            )
        }
    }

    private fun message(id: String, body: String, outgoing: Boolean, status: String) = MessageEntity(
        messageId = id,
        chatId = chat.accountId,
        body = body,
        outgoing = outgoing,
        createdAt = 1L,
        status = status,
    )
}
