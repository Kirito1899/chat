package dev.securemessenger.ui

import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Badge
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VideoCall
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.window.core.layout.WindowSizeClass
import dev.securemessenger.BuildConfig
import dev.securemessenger.MainActivity
import dev.securemessenger.R
import dev.securemessenger.data.calls.CallPhase
import dev.securemessenger.data.calls.CallsViewModel
import dev.securemessenger.data.GroupConversation
import dev.securemessenger.data.REACTION_EMOJIS
import dev.securemessenger.data.local.DirectConversationEntity
import dev.securemessenger.data.local.MessageEntity
import dev.securemessenger.data.media.MediaKind
import dev.securemessenger.shared.TokenResponse
import dev.securemessenger.shared.UserResponse
import java.text.SimpleDateFormat
import java.util.Date

private enum class PendingCallAction { OUTGOING, ACCEPT }

private fun pickMediaRequest(type: ActivityResultContracts.PickVisualMedia.VisualMediaType) =
    PickVisualMediaRequest.Builder().setMediaType(type).build()

@Composable
fun AdaptiveApp(
    notificationKey: String? = null,
    onNotificationHandled: () -> Unit = {},
    incomingCallAction: String? = null,
    onIncomingCallActionHandled: () -> Unit = {},
) {
    val authViewModel = hiltViewModel<AuthViewModel>()
    val chatsViewModel = hiltViewModel<ChatsViewModel>()
    val groupsViewModel = hiltViewModel<GroupsViewModel>()
    val callsViewModel = hiltViewModel<CallsViewModel>()
    val profileViewModel = hiltViewModel<ProfileViewModel>()
    val updateViewModel = hiltViewModel<UpdateViewModel>()
    val authState by authViewModel.state.collectAsStateWithLifecycle()
    val chatsState by chatsViewModel.state.collectAsStateWithLifecycle()
    val groupsState by groupsViewModel.state.collectAsStateWithLifecycle()
    val callState by callsViewModel.state.collectAsStateWithLifecycle()
    val profileState by profileViewModel.state.collectAsStateWithLifecycle()
    val updateState by updateViewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { updateViewModel.check() }
    val fold by rememberFoldState()
    val windowSizeClass = currentWindowAdaptiveInfoV2().windowSizeClass
    val session = authState.session
    val onMediaSelected: (Uri, MediaKind) -> Unit = { uri, kind ->
        if (groupsState.selectedGroup != null) groupsViewModel.sendUriMedia(uri, kind)
        else chatsViewModel.sendUriMedia(uri, kind)
    }
    val photoLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let { onMediaSelected(it, MediaKind.PHOTO) }
    }
    val videoLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let { onMediaSelected(it, MediaKind.VIDEO) }
    }
    val stickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let { onMediaSelected(it, MediaKind.STICKER) }
    }
    val fileLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { onMediaSelected(it, MediaKind.FILE) }
    }
    val onPickMedia: (MediaKind) -> Unit = { kind ->
        when (kind) {
            MediaKind.PHOTO -> photoLauncher.launch(pickMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            MediaKind.VIDEO, MediaKind.STICKER -> {
                if (kind == MediaKind.VIDEO) videoLauncher.launch(pickMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                else stickerLauncher.launch(pickMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }
            MediaKind.FILE -> fileLauncher.launch(arrayOf("*/*"))
            MediaKind.VOICE -> Unit
        }
    }

    val context = LocalContext.current
    val voiceAction = {
        if (groupsState.selectedGroup != null) {
            if (groupsState.isRecording) groupsViewModel.stopVoiceRecording() else groupsViewModel.startVoiceRecording()
        } else {
            if (chatsState.isRecording) chatsViewModel.stopVoiceRecording() else chatsViewModel.startVoiceRecording()
        }
    }
    val voicePermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) voiceAction()
    }
    val onVoiceClick = {
        if (groupsState.isRecording || chatsState.isRecording ||
            ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            voiceAction()
        } else {
            voicePermissionLauncher.launch(android.Manifest.permission.RECORD_AUDIO)
        }
    }

    var pendingCallAction by remember { mutableStateOf<PendingCallAction?>(null) }
    var showProfile by rememberSaveable { mutableStateOf(false) }
    var showArchived by rememberSaveable { mutableStateOf(false) }
    val callPermissionsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        val action = pendingCallAction
        if (result.values.all { it }) {
            when (action) {
                PendingCallAction.OUTGOING -> chatsState.selectedChat?.let(callsViewModel::startCall)
                PendingCallAction.ACCEPT -> callsViewModel.acceptCall()
                null -> Unit
            }
        } else {
            callsViewModel.permissionDenied()
        }
        pendingCallAction = null
    }
    val withCallPermissions: (PendingCallAction) -> Unit = { action ->
        pendingCallAction = action
        val permissions = arrayOf(android.Manifest.permission.RECORD_AUDIO, android.Manifest.permission.CAMERA)
        if (permissions.all { ContextCompat.checkSelfPermission(context, it) == android.content.pm.PackageManager.PERMISSION_GRANTED }) {
            when (action) {
                PendingCallAction.OUTGOING -> chatsState.selectedChat?.let(callsViewModel::startCall)
                PendingCallAction.ACCEPT -> callsViewModel.acceptCall()
            }
        } else {
            callPermissionsLauncher.launch(permissions)
        }
    }

    LaunchedEffect(incomingCallAction, callState.phase) {
        if (incomingCallAction == MainActivity.ACTION_ACCEPT_INCOMING_CALL) {
            if (callState.phase == CallPhase.INCOMING) {
                withCallPermissions(PendingCallAction.ACCEPT)
                onIncomingCallActionHandled()
            } else if (callState.phase == CallPhase.IDLE) {
                onIncomingCallActionHandled()
            }
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(session?.accountId) {
        chatsViewModel.setAccount(session?.accountId)
        showProfile = false
        if (session == null) profileViewModel.reset() else profileViewModel.load()
        if (session != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    LaunchedEffect(notificationKey, session?.accountId) {
        if (notificationKey != null && session != null) {
            chatsViewModel.openNotification(notificationKey)
            onNotificationHandled()
        }
    }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Surface(Modifier.fillMaxSize().systemBarsPadding().displayCutoutPadding()) {
        if (!authState.restoreComplete) {
        Box(Modifier.fillMaxSize().testTag("session_loading"), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
    } else if (chatsState.safetyNumber != null) {
        SafetyNumberScreen(
            safetyNumber = chatsState.safetyNumber!!,
            onBack = chatsViewModel::closeSafetyNumber,
            onConfirm = chatsViewModel::acceptSafetyNumber,
        )
    } else if (authState.destination == AuthDestination.CHATS && session != null) {
        if (showProfile) {
            ProfileScreen(
                onBack = { showProfile = false },
                onLogout = {
                    showProfile = false
                    chatsViewModel.reset()
                    groupsViewModel.reset()
                    authViewModel.logout()
                },
            )
        } else {
        HomeLayout(
            isWide = windowSizeClass.isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND),
            fold = fold,
            session = session,
            searchResult = chatsState.searchResult,
            selectedChat = chatsState.selectedChat,
            conversations = chatsState.conversations,
            draft = chatsState.draft,
            busy = chatsState.busy,
            error = chatsState.error,
            onSearch = chatsViewModel::search,
            onSelect = { user ->
                groupsViewModel.closeGroup()
                chatsViewModel.selectChat(user)
            },
            onCloseChat = chatsViewModel::closeChat,
            onDraftChange = chatsViewModel::updateDraft,
            onLogout = {
                chatsViewModel.reset()
                groupsViewModel.reset()
                authViewModel.logout()
            },
            messages = chatsState.messages,
            onSend = { chatsViewModel.sendCurrentDraft() },
            onOpenSafety = chatsViewModel::openSafetyNumber,
            groups = groupsState.groups,
            selectedGroup = groupsState.selectedGroup,
            groupMessages = groupsState.messages,
            groupDraft = groupsState.draft,
            groupBusy = groupsState.busy,
            groupError = groupsState.error,
            groupIsRecording = groupsState.isRecording,
            groupMediaProgress = groupsState.mediaProgress,
            directIsRecording = chatsState.isRecording,
            mediaProgress = chatsState.mediaProgress,
            onSelectGroup = { conversation ->
                chatsViewModel.closeChat()
                groupsViewModel.selectGroup(conversation)
            },
            onCreateGroup = groupsViewModel::createGroup,
            onCloseGroup = groupsViewModel::closeGroup,
            onGroupDraftChange = groupsViewModel::updateDraft,
            onSendGroup = groupsViewModel::sendCurrentDraft,
            onAddMember = groupsViewModel::addMember,
            onRemoveMember = groupsViewModel::removeMember,
            onPickMedia = onPickMedia,
            onVoice = onVoiceClick,
            onVoiceGroup = onVoiceClick,
            onVideoCall = { withCallPermissions(PendingCallAction.OUTGOING) },
            ownDisplayName = profileState.profile?.displayName.orEmpty(),
            ownAvatarVersion = profileState.profile?.avatarVersion ?: 0,
            onOpenProfile = { showProfile = true },
            showArchived = showArchived,
            onToggleArchived = { showArchived = !showArchived },
            pinned = chatsState.conversations.any { it.accountId == chatsState.selectedChat?.accountId && it.pinnedAt > 0 },
            muted = chatsState.conversations.any { it.accountId == chatsState.selectedChat?.accountId && it.muted },
            archived = chatsState.conversations.any { it.accountId == chatsState.selectedChat?.accountId && it.archived },
            onPinnedChange = chatsViewModel::setSelectedPinned,
            onMutedChange = chatsViewModel::setSelectedMuted,
            onArchivedChange = chatsViewModel::setSelectedArchived,
            updateVersion = updateState.available?.versionName,
            onUpdate = updateViewModel::downloadAndInstall,
            directInteractions = MessageInteractions(
                replyTo = chatsState.replyTo,
                onReply = chatsViewModel::setReplyTo,
                onClearReply = { chatsViewModel.setReplyTo(null) },
                onReaction = chatsViewModel::react,
            ),
            groupInteractions = MessageInteractions(
                replyTo = groupsState.replyTo,
                onReply = groupsViewModel::setReplyTo,
                onClearReply = { groupsViewModel.setReplyTo(null) },
                onReaction = groupsViewModel::react,
            ),
            compactHeight = !windowSizeClass.isHeightAtLeastBreakpoint(WindowSizeClass.HEIGHT_DP_MEDIUM_LOWER_BOUND),
        )
        }
    } else {
        AuthScreens(authState, authViewModel)
    }
    }
    if (BuildConfig.CALLS_ENABLED && callState.phase != CallPhase.IDLE) {
        CallScreen(
            state = callState,
            onAccept = { withCallPermissions(PendingCallAction.ACCEPT) },
            onReject = callsViewModel::rejectCall,
            onEnd = callsViewModel::endCall,
            onDismissError = callsViewModel::dismissError,
            onToggleMute = callsViewModel::toggleMute,
            onToggleVideo = callsViewModel::toggleVideo,
            onToggleSpeaker = callsViewModel::toggleSpeaker,
            onAttachRenderer = callsViewModel::attachRenderer,
            onDetachRenderer = callsViewModel::detachRenderer,
        )
    }
}
}

@Composable
fun HomeLayout(
    isWide: Boolean,
    fold: FoldState,
    session: TokenResponse,
    searchResult: UserResponse?,
    selectedChat: UserResponse?,
    draft: String,
    busy: Boolean,
    error: String?,
    onSearch: (String) -> Unit,
    onSelect: (UserResponse) -> Unit,
    onCloseChat: () -> Unit,
    onDraftChange: (String) -> Unit,
    onLogout: () -> Unit,
    messages: List<MessageEntity> = emptyList(),
    conversations: List<DirectConversationEntity> = emptyList(),
    onSend: (String) -> Unit = {},
    onOpenSafety: () -> Unit = {},
    groups: List<GroupConversation> = emptyList(),
    selectedGroup: GroupConversation? = null,
    groupMessages: List<MessageEntity> = emptyList(),
    groupDraft: String = "",
    groupBusy: Boolean = false,
    groupError: String? = null,
    groupIsRecording: Boolean = false,
    groupMediaProgress: String? = null,
    directIsRecording: Boolean = false,
    mediaProgress: String? = null,
    onSelectGroup: (GroupConversation) -> Unit = {},
    onCreateGroup: (String, List<String>) -> Unit = { _, _ -> },
    onCloseGroup: () -> Unit = {},
    onGroupDraftChange: (String) -> Unit = {},
    onSendGroup: () -> Unit = {},
    onAddMember: (String) -> Unit = {},
    onRemoveMember: (String) -> Unit = {},
    onPickMedia: (MediaKind) -> Unit = {},
    onVoice: () -> Unit = {},
    onVoiceGroup: () -> Unit = {},
    onVideoCall: () -> Unit = {},
    compactHeight: Boolean = false,
    ownDisplayName: String = "",
    ownAvatarVersion: Long = 0,
    onOpenProfile: () -> Unit = {},
    showArchived: Boolean = false,
    onToggleArchived: () -> Unit = {},
    pinned: Boolean = false,
    muted: Boolean = false,
    archived: Boolean = false,
    onPinnedChange: (Boolean) -> Unit = {},
    onMutedChange: (Boolean) -> Unit = {},
    onArchivedChange: (Boolean) -> Unit = {},
    updateVersion: String? = null,
    onUpdate: () -> Unit = {},
    directInteractions: MessageInteractions = MessageInteractions(),
    groupInteractions: MessageInteractions = MessageInteractions(),
) {
    if (isWide) {
        Row(Modifier.fillMaxSize()) {
            ChatListPane(
                modifier = Modifier.width(340.dp).testTag("chat_list_pane"),
                username = session.username,
                searchResult = searchResult,
                selectedChat = selectedChat,
                conversations = conversations,
                busy = busy,
                error = error,
                onSearch = onSearch,
                onSelect = onSelect,
                onLogout = onLogout,
                groups = groups,
                selectedGroup = selectedGroup,
                groupError = groupError,
                onSelectGroup = onSelectGroup,
                onCreateGroup = onCreateGroup,
                compactHeight = compactHeight,
                ownDisplayName = ownDisplayName,
                ownAvatarVersion = ownAvatarVersion,
                onOpenProfile = onOpenProfile,
                showArchived = showArchived,
                onToggleArchived = onToggleArchived,
                updateVersion = updateVersion,
                onUpdate = onUpdate,
            )
            Box(Modifier.weight(1f).testTag("chat_detail")) {
                when {
                    selectedGroup != null -> GroupChatDetail(
                        selectedGroup, session.accountId, groupMessages, groupDraft, fold, compactHeight, groupBusy, groupError,
                        groupIsRecording, groupMediaProgress, onCloseGroup, onGroupDraftChange, onSendGroup,
                        onPickMedia, onVoiceGroup, onAddMember, onRemoveMember, compactHeight,
                        interactions = groupInteractions,
                    )
                    selectedChat == null -> EmptyChat()
                    else -> ChatDetail(
                        selectedChat, draft, fold, compactHeight, onCloseChat, onDraftChange, messages, onSend,
                        error == "IDENTITY_CHANGED", onOpenSafety, onPickMedia, onVoice, directIsRecording, busy, mediaProgress, onVideoCall, compactHeight,
                        pinned, muted, archived, onPinnedChange, onMutedChange, onArchivedChange,
                        interactions = directInteractions,
                    )
                }
            }
        }
    } else if (selectedChat == null && selectedGroup == null) {
        ChatListPane(
            modifier = Modifier.fillMaxSize().testTag("chat_list_pane"),
            username = session.username,
            searchResult = searchResult,
            selectedChat = null,
            conversations = conversations,
            busy = busy,
            error = error,
            onSearch = onSearch,
            onSelect = onSelect,
            onLogout = onLogout,
            groups = groups,
            selectedGroup = selectedGroup,
            groupError = groupError,
            onSelectGroup = onSelectGroup,
            onCreateGroup = onCreateGroup,
            compactHeight = compactHeight,
            ownDisplayName = ownDisplayName,
            ownAvatarVersion = ownAvatarVersion,
            onOpenProfile = onOpenProfile,
            showArchived = showArchived,
            onToggleArchived = onToggleArchived,
            updateVersion = updateVersion,
            onUpdate = onUpdate,
        )
    } else if (selectedGroup != null) {
        GroupChatDetail(
            selectedGroup, session.accountId, groupMessages, groupDraft, fold, true, groupBusy, groupError,
            groupIsRecording, groupMediaProgress, onCloseGroup, onGroupDraftChange, onSendGroup,
            onPickMedia, onVoiceGroup, onAddMember, onRemoveMember, compactHeight,
                        interactions = groupInteractions,
        )
    } else {
        Box(Modifier.testTag("chat_detail")) {
            ChatDetail(
                requireNotNull(selectedChat), draft, fold, true, onCloseChat, onDraftChange, messages, onSend,
                error == "IDENTITY_CHANGED", onOpenSafety, onPickMedia, onVoice, directIsRecording, busy, mediaProgress, onVideoCall, compactHeight,
                        pinned, muted, archived, onPinnedChange, onMutedChange, onArchivedChange,
                        interactions = directInteractions,
            )
        }
    }
}

@Composable
private fun ChatListPane(
    modifier: Modifier,
    username: String,
    searchResult: UserResponse?,
    selectedChat: UserResponse?,
    busy: Boolean,
    error: String?,
    onSearch: (String) -> Unit,
    onSelect: (UserResponse) -> Unit,
    onLogout: () -> Unit,
    groups: List<GroupConversation> = emptyList(),
    conversations: List<DirectConversationEntity> = emptyList(),
    selectedGroup: GroupConversation? = null,
    groupError: String? = null,
    onSelectGroup: (GroupConversation) -> Unit = {},
    onCreateGroup: (String, List<String>) -> Unit = { _, _ -> },
    compactHeight: Boolean = false,
    ownDisplayName: String = "",
    ownAvatarVersion: Long = 0,
    onOpenProfile: () -> Unit = {},
    showArchived: Boolean = false,
    onToggleArchived: () -> Unit = {},
    updateVersion: String? = null,
    onUpdate: () -> Unit = {},
) {
    var search by rememberSaveable { mutableStateOf("") }
    val visibleConversations = conversations.filter { it.archived == showArchived }
    val archivedCount = conversations.count { it.archived }
    Column(
        modifier.padding(horizontal = 16.dp, vertical = if (compactHeight) 8.dp else 16.dp),
        verticalArrangement = Arrangement.spacedBy(if (compactHeight) 8.dp else 12.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            ChatAvatar(
                label = ownDisplayName.ifBlank { username },
                username = username,
                avatarVersion = ownAvatarVersion,
                modifier = Modifier.clickable(onClick = onOpenProfile).testTag("open_profile"),
            )
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text("Чаты", style = if (compactHeight) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineSmall)
                Text(
                    if (ownDisplayName.isBlank()) "@$username" else "$ownDisplayName · @$username",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            TextButton(onClick = onLogout) { Text("Выйти") }
        }
        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            label = { Text("Поиск по @username") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            singleLine = true,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth().testTag("username_search"),
        )
        Button(
            onClick = { onSearch(search) },
            enabled = !busy && search.isNotBlank(),
            modifier = Modifier.fillMaxWidth().height(if (compactHeight) 40.dp else 48.dp).testTag("search_button"),
        ) {
            Text("Найти пользователя")
        }
        updateVersion?.let { version ->
            Button(onClick = onUpdate, modifier = Modifier.fillMaxWidth().testTag("download_update")) {
                Text("Скачать обновление $version")
            }
        }
        if (busy) CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
        error?.let { Text(chatErrorText(it), color = MaterialTheme.colorScheme.error) }
        searchResult?.let { user ->
            Card(
                Modifier.fillMaxWidth().testTag("search_result").clickable { onSelect(user) },
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
            ) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    ChatAvatar(user.displayName.ifBlank { user.username }, username = user.username, avatarVersion = user.avatarVersion)
                    Text(
                        user.displayName.ifBlank { "@${user.username}" },
                        Modifier.padding(start = 12.dp),
                        style = MaterialTheme.typography.titleLarge,
                    )
                }
            }
        }
        if (showArchived || archivedCount > 0) {
            TextButton(onClick = onToggleArchived, modifier = Modifier.testTag("archive_toggle")) {
                Text(if (showArchived) "Вернуться к чатам" else "Архив ($archivedCount)")
            }
        }
        HorizontalDivider()
        LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("chat_list"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            selectedChat?.takeIf { selected -> !showArchived && conversations.none { it.accountId == selected.accountId } }?.let { chat ->
                item(key = "selected:${chat.accountId}") {
                    Card(Modifier.fillMaxWidth().clickable { onSelect(chat) }) {
                        Text("@${chat.username}", Modifier.padding(16.dp))
                    }
                }
            }
            items(visibleConversations, key = { "direct:${it.accountId}" }) { conversation ->
                DirectConversationCard(conversation, selectedChat?.accountId == conversation.accountId, onSelect)
            }
            if (selectedChat == null && visibleConversations.isEmpty() && (showArchived || groups.isEmpty())) {
                item(key = "empty_direct") {
                    Text(if (showArchived) "В архиве пока нет чатов" else "Чатов пока нет. Найдите пользователя по юзернейму.")
                }
            }
            if (!showArchived) {
                item(key = "group_creation") {
                    GroupCreationSection(groups.isNotEmpty(), selectedGroup, onCreateGroup, groupError)
                }
                groupCards(groups, selectedGroup, onSelectGroup)
            }
        }
    }
}

@Composable
private fun DirectConversationCard(
    conversation: DirectConversationEntity,
    selected: Boolean,
    onSelect: (UserResponse) -> Unit,
) {
    val locale = LocalLocale.current.platformLocale
    Column(
        Modifier.fillMaxWidth()
            .background(if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.08f) else Color.Transparent)
            .clickable {
                onSelect(UserResponse(conversation.accountId, conversation.username, conversation.displayName, conversation.avatarVersion))
            }
            .testTag("conversation_${conversation.accountId}"),
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            ChatAvatar(
                conversation.displayName.ifBlank { conversation.username },
                username = conversation.username,
                avatarVersion = conversation.avatarVersion,
            )
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        conversation.displayName.ifBlank { "@${conversation.username}" },
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (conversation.lastCreatedAt > 0) {
                        Text(
                            SimpleDateFormat("HH:mm", locale).format(Date(conversation.lastCreatedAt)),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    val body = conversation.lastBody.ifBlank {
                        if (conversation.lastCreatedAt == 0L) "Нет сообщений" else "Медиа"
                    }
                    Text(
                        (if (conversation.lastOutgoing) "Вы: " else "") + body,
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (conversation.unreadCount > 0) {
                        Badge { Text(conversation.unreadCount.toString()) }
                    }
                }
            }
        }
        HorizontalDivider(
            Modifier.padding(start = 56.dp),
            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
        )
    }
}

@Composable
private fun ChatDetail(
    chat: UserResponse,
    draft: String,
    fold: FoldState,
    showBack: Boolean,
    onBack: () -> Unit,
    onDraftChange: (String) -> Unit,
    messages: List<MessageEntity>,
    onSend: (String) -> Unit,
    identityChanged: Boolean,
    onOpenSafety: () -> Unit,
    onPick: (MediaKind) -> Unit = {},
    onVoice: () -> Unit = {},
    isRecording: Boolean = false,
    busy: Boolean = false,
    mediaProgress: String? = null,
    onVideoCall: () -> Unit = {},
    compactHeight: Boolean = false,
    pinned: Boolean = false,
    muted: Boolean = false,
    archived: Boolean = false,
    onPinnedChange: (Boolean) -> Unit = {},
    onMutedChange: (Boolean) -> Unit = {},
    onArchivedChange: (Boolean) -> Unit = {},
    interactions: MessageInteractions = MessageInteractions(),
) {
    if (showBack) BackHandler(onBack = onBack)
    var settingsExpanded by remember { mutableStateOf(false) }
    var showSearch by rememberSaveable { mutableStateOf(false) }
    var scrollTarget by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(chat.accountId) {
        showSearch = false
        scrollTarget = null
    }
    val compactInput = compactHeight && WindowInsets.ime.getBottom(LocalDensity.current) > 0
    Column(Modifier.fillMaxSize().imePadding()) {
        Row(
            Modifier.fillMaxWidth().padding(
                horizontal = 16.dp,
                vertical = when {
                    compactInput -> 0.dp
                    compactHeight -> 8.dp
                    else -> 16.dp
                },
            ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showBack) TextButton(onClick = onBack) { Text("Назад") }
            ChatAvatar(chat.displayName.ifBlank { chat.username }, username = chat.username, avatarVersion = chat.avatarVersion)
            Text(
                chat.displayName.ifBlank { "@${chat.username}" },
                style = if (compactInput) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f).padding(start = 12.dp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (BuildConfig.CALLS_ENABLED) {
                IconButton(onClick = onVideoCall, modifier = Modifier.testTag("video_call_button")) {
                    Icon(Icons.Default.VideoCall, contentDescription = "Видеозвонок")
                }
            }
            Box {
                IconButton(onClick = { settingsExpanded = true }, modifier = Modifier.testTag("chat_settings")) {
                    Icon(Icons.Default.MoreVert, contentDescription = "Настройки чата")
                }
                DropdownMenu(expanded = settingsExpanded, onDismissRequest = { settingsExpanded = false }) {
                    DropdownMenuItem(
                        text = { Text("Поиск сообщений") },
                        onClick = {
                            settingsExpanded = false
                            showSearch = true
                        },
                        modifier = Modifier.testTag("search_messages_toggle"),
                    )
                    DropdownMenuItem(
                        text = { Text(if (pinned) "Открепить чат" else "Закрепить чат") },
                        onClick = {
                            settingsExpanded = false
                            onPinnedChange(!pinned)
                        },
                        modifier = Modifier.testTag("chat_pin"),
                    )
                    DropdownMenuItem(
                        text = { Text(if (muted) "Включить уведомления" else "Отключить уведомления") },
                        onClick = {
                            settingsExpanded = false
                            onMutedChange(!muted)
                        },
                        modifier = Modifier.testTag("chat_mute"),
                    )
                    DropdownMenuItem(
                        text = { Text(if (archived) "Вернуть из архива" else "Архивировать") },
                        onClick = {
                            settingsExpanded = false
                            onArchivedChange(!archived)
                        },
                        modifier = Modifier.testTag("chat_archive"),
                    )
                }
            }
        }
        if (!compactInput) {
            TextButton(onClick = onOpenSafety, modifier = Modifier.testTag("open_safety")) {
                Text(if (identityChanged) "Ключ изменился. Проверить safety number" else "Проверить safety number")
            }
        }
        if (showSearch) {
            MessageSearchPanel(
                messages = messages,
                onSelect = { scrollTarget = it; showSearch = false },
                onClose = { showSearch = false },
            )
        }
        HorizontalDivider()
        if (fold.halfOpened && fold.horizontal) {
            Box(Modifier.weight(1f).fillMaxWidth().testTag("flex_content")) {
                MessageHistory(messages, interactions = interactions, scrollToMessageId = scrollTarget)
            }
            HorizontalDivider()
            Box(Modifier.weight(1f).fillMaxWidth().testTag("flex_input")) {
                Composer(draft, onDraftChange, onSend, onPick, onVoice, isRecording, busy, mediaProgress, compactInput, interactions)
            }
        } else {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                MessageHistory(messages, interactions = interactions, scrollToMessageId = scrollTarget)
            }
            Composer(draft, onDraftChange, onSend, onPick, onVoice, isRecording, busy, mediaProgress, compactInput, interactions)
        }
    }
}

@Composable
internal fun MessageSearchPanel(
    messages: List<MessageEntity>,
    onSelect: (String) -> Unit,
    onClose: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val normalized = query.trim()
    val results = if (normalized.length < 2) emptyList() else messages
        .filter { it.body.contains(normalized, ignoreCase = true) }
        .asReversed()
        .take(50)
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text("Поиск сообщений") },
                singleLine = true,
                modifier = Modifier.weight(1f).testTag("message_search_input"),
            )
            IconButton(onClick = onClose) {
                Icon(Icons.Default.Close, contentDescription = "Закрыть поиск")
            }
        }
        if (normalized.length >= 2 && results.isEmpty()) {
            Text("Ничего не найдено", Modifier.padding(12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 220.dp).testTag("message_search_results")) {
            items(results, key = { "search:${it.messageId}" }) { message ->
                Surface(
                    Modifier.fillMaxWidth().clickable { onSelect(message.messageId) }.testTag("search_result_${message.messageId}"),
                ) {
                    Column(Modifier.padding(8.dp)) {
                        Text(message.body.ifBlank { "Медиа" }, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(
                            SimpleDateFormat("dd.MM HH:mm", LocalLocale.current.platformLocale).format(Date(message.createdAt)),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun MessageHistory(
    messages: List<MessageEntity>,
    senderNames: Map<String, String> = emptyMap(),
    interactions: MessageInteractions = MessageInteractions(),
    scrollToMessageId: String? = null,
) {
    var actionMessage by remember { mutableStateOf<MessageEntity?>(null) }
    val clipboard = LocalClipboardManager.current
    if (messages.isEmpty()) {
        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Text("Сообщений пока нет", style = MaterialTheme.typography.bodyMedium)
        }
        return
    }
    val listState = rememberLazyListState()
    val latestOutgoingId = messages.lastOrNull { it.outgoing }?.messageId
    var initialScrollDone by remember { mutableStateOf(false) }
    LaunchedEffect(messages.size, scrollToMessageId) {
        if (messages.isEmpty()) return@LaunchedEffect
        val requestedIndex = scrollToMessageId?.let { id -> messages.indexOfFirst { it.messageId == id } } ?: -1
        if (requestedIndex >= 0) {
            listState.scrollToItem(requestedIndex)
        } else if (!initialScrollDone) {
            listState.scrollToItem(messages.lastIndex)
            initialScrollDone = true
        } else if (scrollToMessageId == null) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().padding(16.dp).testTag("message_history"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(messages, key = { it.messageId }) { message ->
            MessageBubble(
                message = message,
                latestOutgoing = message.messageId == latestOutgoingId,
                senderName = senderNames[message.senderAccountId],
                onLongClick = { actionMessage = message },
                onReaction = { interactions.onReaction(message, it) },
                highlighted = message.messageId == scrollToMessageId,
            )
        }
    }
    actionMessage?.let { message ->
        AlertDialog(
            onDismissRequest = { actionMessage = null },
            title = { Text("Действия с сообщением") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                        REACTION_EMOJIS.forEach { emoji ->
                            Text(
                                emoji,
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier
                                    .clickable {
                                        interactions.onReaction(message, emoji)
                                        actionMessage = null
                                    }
                                    .padding(horizontal = 7.dp, vertical = 4.dp)
                                    .testTag("reaction_choice_$emoji"),
                            )
                        }
                    }
                    TextButton(
                        onClick = {
                            interactions.onReply(message)
                            actionMessage = null
                        },
                        modifier = Modifier.testTag("reply_to_message"),
                    ) { Text("Ответить") }
                    TextButton(
                        onClick = {
                            clipboard.setText(AnnotatedString(message.body))
                            actionMessage = null
                        },
                        enabled = message.body.isNotBlank(),
                        modifier = Modifier.testTag("copy_message"),
                    ) { Text("Копировать текст") }
                    if (message.outgoing) {
                        Text(
                            "Статус: " + when (message.status) {
                                "READ" -> "прочитано"
                                "DELIVERED" -> "доставлено"
                                "SENT" -> "отправлено"
                                "PENDING" -> "ожидает отправки"
                                else -> "не доставлено"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.testTag("message_read_report"),
                        )
                    }
                }
            },
            confirmButton = {},
        )
    }
}

@Composable
internal fun Composer(
    draft: String,
    onDraftChange: (String) -> Unit,
    onSend: (String) -> Unit,
    onPick: (MediaKind) -> Unit = {},
    onVoice: () -> Unit = {},
    isRecording: Boolean = false,
    busy: Boolean = false,
    mediaProgress: String? = null,
    compact: Boolean = false,
    interactions: MessageInteractions = MessageInteractions(),
) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, shadowElevation = 4.dp) {
        Column(
            Modifier
                .fillMaxWidth()
                .then(if (compact) Modifier else Modifier.navigationBarsPadding())
                .padding(horizontal = 12.dp, vertical = if (compact) 0.dp else 8.dp),
        ) {
            interactions.replyTo?.let { reply ->
                Row(
                    Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)).padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Ответ", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        Text(reply.body.ifBlank { "Медиа" }, maxLines = 2, style = MaterialTheme.typography.bodySmall)
                    }
                    IconButton(onClick = interactions.onClearReply, modifier = Modifier.testTag("clear_reply")) {
                        Icon(Icons.Default.Close, contentDescription = "Отменить ответ")
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                AttachmentControls(onPick)
                OutlinedTextField(
                    value = draft,
                    onValueChange = onDraftChange,
                    placeholder = { Text("Черновик сообщения") },
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .weight(1f)
                        .then(if (compact) Modifier.height(56.dp) else Modifier)
                        .testTag("message_input"),
                    maxLines = if (compact) 1 else 4,
                )
                IconButton(onClick = onVoice, modifier = Modifier.testTag("voice_button")) {
                    Icon(if (isRecording) Icons.Default.Stop else Icons.Default.Mic, contentDescription = if (isRecording) "Остановить запись" else "Записать голосовое")
                }
                IconButton(
                    onClick = { onSend(draft) },
                    enabled = !busy && draft.isNotBlank(),
                    modifier = Modifier.padding(start = 8.dp).size(48.dp).background(
                        if (!busy && draft.isNotBlank()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                        CircleShape,
                    ).testTag("send_button"),
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.Send,
                        contentDescription = "Отправить",
                        tint = if (!busy && draft.isNotBlank()) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (!compact) mediaProgress?.let { Text("Загружено $it байт", style = MaterialTheme.typography.bodySmall) }
        }
    }
}

@Composable
private fun EmptyChat() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Image(
                painterResource(R.drawable.ic_ami_foreground),
                contentDescription = "Ami",
                modifier = Modifier.size(72.dp).padding(bottom = 12.dp),
            )
            Text("Выберите чат или найдите пользователя", style = MaterialTheme.typography.bodyLarge)
        }
    }
}

private fun chatErrorText(code: String): String = when (code) {
    "USER_NOT_FOUND" -> "Пользователь не найден"
    "INVALID_USERNAME" -> "Некорректный юзернейм"
    "INVALID_CREDENTIALS" -> "Сессия истекла. Войдите снова"
    "NETWORK_ERROR" -> "Сервер недоступен"
    else -> "Не удалось выполнить поиск"
}
