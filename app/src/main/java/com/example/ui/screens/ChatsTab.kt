package com.example.ui.screens

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddComment
import androidx.compose.material.icons.filled.AlternateEmail
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.PersonSearch
import androidx.compose.material.icons.filled.Photo
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SendToMobile
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.TextButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.firebase.BaatCheetRepository
import com.example.data.model.AppUpdateConfig
import com.example.data.model.DecryptedChatRef
import com.example.data.model.LockedToneState
import com.example.data.model.MessageSearchHit
import androidx.compose.runtime.mutableIntStateOf
import com.example.data.model.PublicProfile
import com.example.data.model.StatusUpdate
import com.example.data.model.UiState
import com.example.ui.components.AppApkShareHelper
import com.example.ui.components.MessageStatusTicks
import com.example.ui.components.ProfilePhotoPreview
import com.example.ui.components.UserAvatar
import com.example.ui.components.formatByteSize
import com.example.ui.components.formatChatTime
import com.example.ui.theme.LockAmber
import kotlinx.coroutines.launch

private enum class ChatFilter(val label: String) {
    ALL("All"),
    UNREAD("Unread"),
    GROUPS("Groups"),
    PINNED("Pinned")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatsTab(
    currentUserId: String,
    myUsername: String,
    chatsState: UiState<List<DecryptedChatRef>>,
    recentContacts: List<PublicProfile>,
    messageSearchHits: List<MessageSearchHit>,
    isSearchingMessages: Boolean,
    searchedUser: PublicProfile?,
    isSearchingUser: Boolean,
    searchUserError: String?,
    lockedTone: LockedToneState,
    onSearchMessageHistory: (String) -> Unit,
    onClearMessageSearch: () -> Unit,
    onSearchUsername: (String) -> Unit,
    onClearUsernameSearch: () -> Unit,
    onStartDirectChat: (PublicProfile) -> Unit,
    onOpenChat: (String) -> Unit,
    onNewChatClick: (startInGroupMode: Boolean) -> Unit,
    onTogglePin: (String, Boolean) -> Unit,
    onToggleMute: (String, Boolean) -> Unit,
    onDeleteChat: (String) -> Unit,
    onToneLockClick: () -> Unit,
    appUpdateConfig: AppUpdateConfig? = null,
    onViewProfilePhoto: (ProfilePhotoPreview) -> Unit = {},
    statusesState: UiState<List<StatusUpdate>> = UiState.Success(emptyList()),
    onLoadStatusImage: suspend (StatusUpdate) -> ByteArray? = { null },
    onMarkStatusViewed: (String) -> Unit = {},
    onDeleteStatus: (String) -> Unit = {},
    onFetchLatestProfile: (suspend (String) -> PublicProfile?)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf(ChatFilter.ALL) }
    var showReferSheet by remember { mutableStateOf(false) }
    var isSharingApk by remember { mutableStateOf(false) }
    var chatActionTarget by remember { mutableStateOf<DecryptedChatRef?>(null) }
    var pendingDeleteChat by remember { mutableStateOf<DecryptedChatRef?>(null) }
    var viewingStatusQueue by remember { mutableStateOf<List<StatusUpdate>>(emptyList()) }
    var viewingStatusIndex by remember { mutableIntStateOf(0) }
    val apkSizeBytes = remember(context) { AppApkShareHelper.getInstalledApkSizeBytes(context) }

    val activeStatusesByUid = remember(statusesState) {
        val nowMs = System.currentTimeMillis()
        (statusesState as? UiState.Success)?.data
            ?.filter { st -> st.expiresAt == null || st.expiresAt.toDate().time > nowMs }
            ?.sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
            ?.groupBy { it.authorUid }
            .orEmpty()
    }

    fun openStatusesForPeer(statuses: List<StatusUpdate>) {
        if (statuses.isEmpty()) return
        viewingStatusQueue = statuses
        viewingStatusIndex = 0
        onMarkStatusViewed(statuses.first().id)
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                ),
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.titleLarge,
                            color = if (MaterialTheme.colorScheme.background.red < 0.2f) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.primary
                            }
                        )
                        if (lockedTone.isLocked) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Surface(
                                color = MaterialTheme.colorScheme.tertiaryContainer,
                                shape = RoundedCornerShape(50),
                                modifier = Modifier
                                    .clickable { onToneLockClick() }
                                    .testTag("tone_locked_header_badge")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Lock,
                                        contentDescription = "Tone locked",
                                        tint = LockAmber,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "Tone",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer
                                    )
                                }
                            }
                        }
                    }
                },
                actions = {
                    IconButton(
                        onClick = { showReferSheet = true },
                        modifier = Modifier.testTag("chats_refer_apk_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Share,
                            contentDescription = "Refer & share APK"
                        )
                    }
                    IconButton(
                        onClick = { onNewChatClick(true) },
                        modifier = Modifier.testTag("new_group_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Groups,
                            contentDescription = "New group"
                        )
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { onNewChatClick(false) },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.testTag("new_chat_fab")
            ) {
                Icon(
                    imageVector = Icons.Filled.AddComment,
                    contentDescription = "New chat"
                )
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Always-visible WhatsApp-style pill search bar for chats, message history & contacts
            OutlinedTextField(
                value = query,
                onValueChange = { next ->
                    query = next
                    if (next.isBlank()) {
                        onClearMessageSearch()
                        onClearUsernameSearch()
                    } else {
                        onSearchMessageHistory(next)
                    }
                },
                placeholder = {
                    Text(
                        text = "Search chats, messages & @contacts...",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                singleLine = true,
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Filled.Search,
                        contentDescription = "Search",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(
                            onClick = {
                                query = ""
                                onClearMessageSearch()
                                onClearUsernameSearch()
                            },
                            modifier = Modifier.testTag("chats_search_clear_button")
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = "Clear search")
                        }
                    }
                },
                shape = RoundedCornerShape(28.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = Color.Transparent
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .testTag("chats_search_input")
            )

            // Filter Chips
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(ChatFilter.entries) { filter ->
                    FilterChip(
                        selected = selectedFilter == filter,
                        onClick = { selectedFilter = filter },
                        label = { Text(filter.label, style = MaterialTheme.typography.labelMedium) },
                        shape = RoundedCornerShape(50),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                        ),
                        modifier = Modifier.testTag("filter_chip_${filter.name.lowercase()}")
                    )
                }
            }

            when (chatsState) {
                is UiState.Loading -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    }
                }
                is UiState.Error -> {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = chatsState.message,
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center
                        )
                    }
                }
                is UiState.Success -> {
                    val filtered = remember(chatsState.data, query, selectedFilter) {
                        chatsState.data.filter { item ->
                            val matchesFilter = when (selectedFilter) {
                                ChatFilter.ALL -> true
                                ChatFilter.UNREAD -> item.ref.unreadCount > 0
                                ChatFilter.GROUPS -> item.ref.chatType == "GROUP"
                                ChatFilter.PINNED -> item.ref.pinned
                            }
                            val q = query.trim().lowercase()
                            val matchesQuery = q.isEmpty() ||
                                item.ref.title.lowercase().contains(q) ||
                                item.previewText.lowercase().contains(q)
                            matchesFilter && matchesQuery
                        }
                    }

                    val isSearchActive = query.trim().isNotEmpty()
                    val cleanHandle = remember(query) { BaatCheetRepository.normalizeUsername(query) }
                    val canLookupUsername = remember(cleanHandle) {
                        BaatCheetRepository.isValidUsernameFormat(cleanHandle)
                    }
                    val matchedContacts = remember(recentContacts, query) {
                        val q = query.trim().lowercase().removePrefix("@")
                        if (q.isEmpty()) emptyList()
                        else recentContacts.filter { c ->
                            c.displayName.lowercase().contains(q) ||
                                c.username.lowercase().contains(q)
                        }
                    }

                    if (isSearchActive) {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("chats_search_results_list"),
                            contentPadding = PaddingValues(bottom = 92.dp)
                        ) {
                            // Global exact @username lookup action (O(1), privacy-safe)
                            if (canLookupUsername) {
                                item(key = "lookup_username") {
                                    Surface(
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 6.dp)
                                            .clickable { onSearchUsername(cleanHandle) }
                                            .testTag("chats_lookup_username_button")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.PersonSearch,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                            Spacer(modifier = Modifier.width(12.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = "Find @$cleanHandle",
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                                Text(
                                                    text = "Exact username search (private, no directory listing)",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            if (isSearchingUser) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(18.dp),
                                                    strokeWidth = 2.dp
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            searchedUser?.let { user ->
                                item(key = "found_global_user_${user.uid}") {
                                    SearchSectionHeader(title = "Username Match")
                                    val userStatuses = activeStatusesByUid[user.uid].orEmpty()
                                    ContactSearchRow(
                                        profile = user,
                                        subtitle = user.username.takeIf { it.isNotBlank() }?.let { "@$it • Tap to start encrypted chat" }
                                            ?: "Tap to start encrypted chat",
                                        hasStatus = userStatuses.isNotEmpty(),
                                        onClick = {
                                            query = ""
                                            onStartDirectChat(user)
                                        },
                                        onAvatarClick = {
                                            if (userStatuses.isNotEmpty()) {
                                                openStatusesForPeer(userStatuses)
                                            } else {
                                                onViewProfilePhoto(
                                                    ProfilePhotoPreview(
                                                        name = user.displayName,
                                                        photoUrl = user.photoUrl,
                                                        uid = user.uid,
                                                        subtitle = user.username.takeIf { it.isNotBlank() }?.let { "@$it" }.orEmpty()
                                                    )
                                                )
                                            }
                                        }
                                    )
                                }
                            }

                            if (!searchUserError.isNullOrBlank()) {
                                item(key = "username_search_error") {
                                    Text(
                                        text = searchUserError,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
                                    )
                                }
                            }

                            // Section: Matching Chats
                            if (filtered.isNotEmpty()) {
                                item(key = "header_chats") {
                                    SearchSectionHeader(title = "Chats (${filtered.size})")
                                }
                                items(filtered, key = { "chat_${it.ref.chatId}" }) { item ->
                                    val peerStatuses = if (item.ref.chatType == "DIRECT") {
                                        activeStatusesByUid[item.ref.peerUid].orEmpty()
                                    } else emptyList()
                                    ChatRow(
                                        item = item,
                                        currentUserId = currentUserId,
                                        hasActiveStatus = peerStatuses.isNotEmpty(),
                                        onClick = { onOpenChat(item.ref.chatId) },
                                        onLongClick = { chatActionTarget = item },
                                        onTogglePin = { onTogglePin(item.ref.chatId, !item.ref.pinned) },
                                        onAvatarClick = {
                                            if (peerStatuses.isNotEmpty()) {
                                                openStatusesForPeer(peerStatuses)
                                            } else {
                                                onViewProfilePhoto(
                                                    ProfilePhotoPreview(
                                                        name = item.ref.title,
                                                        photoUrl = item.ref.photoUrl,
                                                        uid = if (item.ref.chatType == "DIRECT") item.ref.peerUid else "",
                                                        subtitle = if (item.ref.chatType == "GROUP") "${item.ref.memberCount} members" else "",
                                                        isGroup = item.ref.chatType == "GROUP"
                                                    )
                                                )
                                            }
                                        }
                                    )
                                    HorizontalDivider(
                                        color = MaterialTheme.colorScheme.outlineVariant,
                                        modifier = Modifier.padding(start = 80.dp, end = 16.dp)
                                    )
                                }
                            }

                            // Section: Matching Recent Contacts
                            if (matchedContacts.isNotEmpty()) {
                                item(key = "header_contacts") {
                                    SearchSectionHeader(title = "Contacts (${matchedContacts.size})")
                                }
                                items(matchedContacts, key = { "contact_${it.uid}" }) { contact ->
                                    val contactStatuses = activeStatusesByUid[contact.uid].orEmpty()
                                    ContactSearchRow(
                                        profile = contact,
                                        subtitle = contact.username.takeIf { it.isNotBlank() }?.let { "@$it" }
                                            ?: "Direct encrypted contact",
                                        hasStatus = contactStatuses.isNotEmpty(),
                                        onClick = { onStartDirectChat(contact) },
                                        onAvatarClick = {
                                            if (contactStatuses.isNotEmpty()) {
                                                openStatusesForPeer(contactStatuses)
                                            } else {
                                                onViewProfilePhoto(
                                                    ProfilePhotoPreview(
                                                        name = contact.displayName,
                                                        photoUrl = contact.photoUrl,
                                                        uid = contact.uid,
                                                        subtitle = contact.username.takeIf { it.isNotBlank() }?.let { "@$it" }.orEmpty()
                                                    )
                                                )
                                            }
                                        }
                                    )
                                }
                            }

                            // Section: Matching Decrypted Conversation History
                            item(key = "header_messages") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Messages",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Bold
                                    )
                                    if (messageSearchHits.isNotEmpty()) {
                                        Text(
                                            text = " (${messageSearchHits.size})",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    if (isSearchingMessages) {
                                        Spacer(modifier = Modifier.width(8.dp))
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(14.dp),
                                            strokeWidth = 2.dp,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }

                            if (messageSearchHits.isNotEmpty()) {
                                items(messageSearchHits, key = { "msg_${it.chatId}_${it.messageId}" }) { hit ->
                                    MessageSearchHitRow(
                                        hit = hit,
                                        query = query.trim(),
                                        onClick = { onOpenChat(hit.chatId) }
                                    )
                                    HorizontalDivider(
                                        color = MaterialTheme.colorScheme.outlineVariant,
                                        modifier = Modifier.padding(start = 68.dp, end = 16.dp)
                                    )
                                }
                            } else if (!isSearchingMessages && query.trim().length >= 2 && filtered.isEmpty() && matchedContacts.isEmpty() && searchedUser == null) {
                                item(key = "no_search_results") {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 32.dp, vertical = 28.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.ChatBubbleOutline,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(40.dp)
                                        )
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Text(
                                            text = "No matching chats, contacts or messages for \"${query.trim()}\"",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                }
                            } else if (query.trim().length < 2) {
                                item(key = "min_chars_hint") {
                                    Text(
                                        text = "Type at least 2 characters to search encrypted message history",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    } else if (filtered.isEmpty()) {
                        EmptyChatsState(
                            isFiltered = selectedFilter != ChatFilter.ALL,
                            onNewChat = { onNewChatClick(false) },
                            onNewGroup = { onNewChatClick(true) },
                            onInvite = { showReferSheet = true }
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(bottom = 92.dp)
                        ) {
                            items(
                                items = filtered,
                                key = { it.ref.chatId },
                                contentType = { it.ref.chatType }
                            ) { item ->
                                val peerStatuses = if (item.ref.chatType == "DIRECT") {
                                    activeStatusesByUid[item.ref.peerUid].orEmpty()
                                } else emptyList()
                                ChatRow(
                                    item = item,
                                    currentUserId = currentUserId,
                                    hasActiveStatus = peerStatuses.isNotEmpty(),
                                    onClick = { onOpenChat(item.ref.chatId) },
                                    onLongClick = { chatActionTarget = item },
                                    onTogglePin = { onTogglePin(item.ref.chatId, !item.ref.pinned) },
                                    onAvatarClick = {
                                        if (peerStatuses.isNotEmpty()) {
                                            openStatusesForPeer(peerStatuses)
                                        } else {
                                            onViewProfilePhoto(
                                                ProfilePhotoPreview(
                                                    name = item.ref.title,
                                                    photoUrl = item.ref.photoUrl,
                                                    uid = if (item.ref.chatType == "DIRECT") item.ref.peerUid else "",
                                                    subtitle = if (item.ref.chatType == "GROUP") "${item.ref.memberCount} members" else "",
                                                    isGroup = item.ref.chatType == "GROUP"
                                                )
                                            )
                                        }
                                    }
                                )
                                HorizontalDivider(
                                    color = MaterialTheme.colorScheme.outlineVariant,
                                    modifier = Modifier.padding(start = 80.dp, end = 16.dp)
                                )
                            }

                            item {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 20.dp, horizontal = 24.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Lock,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Your personal messages are end-to-end encrypted",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showReferSheet) {
        ModalBottomSheet(
            onDismissRequest = { showReferSheet = false },
            sheetState = rememberModalBottomSheetState()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Filled.SendToMobile,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "Refer & Share BaatCheet APK",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (apkSizeBytes > 0L) {
                                "${AppApkShareHelper.getShareableFileName()} • ${formatByteSize(apkSizeBytes)}"
                            } else {
                                "Share directly via Quick Share, WhatsApp or Bluetooth"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                val hasNewerRemote = AppApkShareHelper.isRemoteUpdateNewer(appUpdateConfig)
                if (hasNewerRemote && appUpdateConfig != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Latest v${appUpdateConfig.latestVersionName} release link will be included automatically so your friend gets all newest features.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                        )
                    }
                }
                Button(
                    onClick = {
                        if (!isSharingApk) {
                            scope.launch {
                                isSharingApk = true
                                AppApkShareHelper.shareApk(context, myUsername, appUpdateConfig)
                                isSharingApk = false
                                showReferSheet = false
                            }
                        }
                    },
                    enabled = !isSharingApk,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("sheet_share_apk_button")
                ) {
                    if (isSharingApk) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        Icon(Icons.Filled.SendToMobile, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(if (isSharingApk) "Preparing APK..." else "Send ${AppApkShareHelper.getShareableFileName()}")
                }
                OutlinedButton(
                    onClick = {
                        showReferSheet = false
                        AppApkShareHelper.shareInviteText(context, myUsername, appUpdateConfig)
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("sheet_share_invite_button")
                ) {
                    Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        when {
                            hasNewerRemote && appUpdateConfig != null ->
                                "Share latest v${appUpdateConfig.latestVersionName} link"
                            myUsername.isNotBlank() ->
                                "Share invite with @$myUsername"
                            else -> "Share invite message"
                        }
                    )
                }
            }
        }
    }
    chatActionTarget?.let { target ->
        ModalBottomSheet(
            onDismissRequest = { chatActionTarget = null },
            sheetState = rememberModalBottomSheetState()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(bottom = 8.dp)
                ) {
                    UserAvatar(
                        name = target.ref.title,
                        photoUrl = target.ref.photoUrl,
                        size = 42.dp,
                        isGroup = target.ref.chatType == "GROUP"
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = target.ref.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (target.ref.chatType == "GROUP") "${target.ref.memberCount} members" else "Encrypted chat",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            onTogglePin(target.ref.chatId, !target.ref.pinned)
                            chatActionTarget = null
                        }
                        .padding(horizontal = 8.dp, vertical = 14.dp)
                        .testTag("chat_option_pin"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.PushPin, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface)
                    Spacer(modifier = Modifier.width(14.dp))
                    Text(
                        text = if (target.ref.pinned) "Unpin chat" else "Pin chat",
                        style = MaterialTheme.typography.bodyLarge
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            onToggleMute(target.ref.chatId, !target.ref.muted)
                            chatActionTarget = null
                        }
                        .padding(horizontal = 8.dp, vertical = 14.dp)
                        .testTag("chat_option_mute"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (target.ref.muted) Icons.Filled.NotificationsActive else Icons.Filled.NotificationsOff,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.width(14.dp))
                    Text(
                        text = if (target.ref.muted) "Unmute notifications" else "Mute notifications",
                        style = MaterialTheme.typography.bodyLarge
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            pendingDeleteChat = target
                            chatActionTarget = null
                        }
                        .padding(horizontal = 8.dp, vertical = 14.dp)
                        .testTag("chat_option_delete"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Filled.DeleteOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error
                    )
                    Spacer(modifier = Modifier.width(14.dp))
                    Text(
                        text = "Delete chat",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }

    pendingDeleteChat?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDeleteChat = null },
            title = { Text("Delete chat?") },
            text = {
                Text(
                    "Remove \"${target.ref.title}\" from your chats list? This deletes your chat shortcut without deleting messages for other participants."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteChat(target.ref.chatId)
                        pendingDeleteChat = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.testTag("confirm_delete_chat_button")
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteChat = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    val currentStatus = viewingStatusQueue.getOrNull(viewingStatusIndex)
    if (currentStatus != null) {
        val isMine = currentStatus.authorUid == currentUserId
        StatusViewerDialog(
            status = currentStatus,
            isMine = isMine,
            paused = false,
            onLoadStatusImage = onLoadStatusImage,
            onOpenViewers = {},
            onDismiss = {
                viewingStatusQueue = emptyList()
                viewingStatusIndex = 0
            },
            onFinished = {
                val nextIndex = viewingStatusIndex + 1
                if (nextIndex < viewingStatusQueue.size) {
                    viewingStatusIndex = nextIndex
                    onMarkStatusViewed(viewingStatusQueue[nextIndex].id)
                } else {
                    viewingStatusQueue = emptyList()
                    viewingStatusIndex = 0
                }
            },
            onDelete = {
                onDeleteStatus(currentStatus.id)
                viewingStatusQueue = emptyList()
                viewingStatusIndex = 0
            },
            onFetchLatestProfile = onFetchLatestProfile
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChatRow(
    item: DecryptedChatRef,
    currentUserId: String,
    hasActiveStatus: Boolean = false,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onTogglePin: () -> Unit,
    onAvatarClick: () -> Unit
) {
    val ref = item.ref
    val isUnread = ref.unreadCount > 0L
    val isFromMe = ref.lastMessageSenderId == currentUserId

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("chat_row_${ref.chatId}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .clickable(
                    onClick = onAvatarClick,
                    onClickLabel = if (hasActiveStatus) "View status" else "View profile photo"
                )
                .testTag(if (hasActiveStatus) "chat_avatar_status_${ref.chatId}" else "chat_avatar_${ref.chatId}")
        ) {
            UserAvatar(
                name = ref.title,
                photoUrl = ref.photoUrl,
                size = 54.dp,
                isGroup = ref.chatType == "GROUP",
                statusRing = hasActiveStatus && ref.chatType == "DIRECT",
                statusRingBlue = hasActiveStatus && ref.chatType == "DIRECT"
            )
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = ref.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = if (isUnread) FontWeight.Bold else FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    if (ref.chatType == "GROUP") {
                        Spacer(modifier = Modifier.width(6.dp))
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = "${ref.memberCount}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = formatChatTime(ref.lastMessageAt ?: ref.updatedAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isUnread) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isFromMe && ref.lastMessageType != "SYSTEM") {
                        MessageStatusTicks(status = ref.lastMessageStatus, size = 16.dp)
                        Spacer(modifier = Modifier.width(4.dp))
                    }
                    when (ref.lastMessageType) {
                        "IMAGE" -> {
                            Icon(
                                Icons.Filled.Photo,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                        }
                        "VOICE" -> {
                            Icon(
                                Icons.Filled.Mic,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                        }
                        "VIDEO" -> {
                            Icon(
                                Icons.Filled.Videocam,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                        }
                    }
                    Text(
                        text = item.previewText.ifBlank { "Tap to send encrypted message" },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (isUnread) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (ref.muted) {
                        Icon(
                            imageVector = Icons.Filled.NotificationsOff,
                            contentDescription = "Muted",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .padding(start = 6.dp)
                                .size(16.dp)
                        )
                    }
                    if (ref.pinned) {
                        IconButton(
                            onClick = onTogglePin,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PushPin,
                                contentDescription = "Unpin chat",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    if (isUnread) {
                        Box(
                            modifier = Modifier
                                .padding(start = 6.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary)
                                .padding(horizontal = 7.dp, vertical = 2.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = ref.unreadCount.toString(),
                                color = MaterialTheme.colorScheme.onPrimary,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyChatsState(
    isFiltered: Boolean,
    onNewChat: () -> Unit,
    onNewGroup: () -> Unit,
    onInvite: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(84.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Filled.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(40.dp)
            )
        }
        Spacer(modifier = Modifier.height(18.dp))
        Text(
            text = if (isFiltered) "No matching chats" else "Start your first encrypted chat",
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = if (isFiltered) {
                "Try another search term or switch back to All."
            } else {
                "Message friends 1-to-1 or create unlimited-member groups — completely free and secured with AES-256-GCM."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        if (!isFiltered) {
            Spacer(modifier = Modifier.height(24.dp))
            Button(
                onClick = onNewChat,
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("empty_start_chat_button")
            ) {
                Icon(Icons.Filled.AddComment, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Find Contacts")
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = onNewGroup,
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Filled.Groups, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("New Group")
                }
                OutlinedButton(
                    onClick = onInvite,
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Invite")
                }
            }
        }
    }
}

@Composable
private fun SearchSectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp)
    )
}

@Composable
private fun ContactSearchRow(
    profile: PublicProfile,
    subtitle: String,
    hasStatus: Boolean = false,
    onClick: () -> Unit,
    onAvatarClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .testTag("search_contact_row_${profile.uid}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .clickable(
                    onClick = onAvatarClick,
                    onClickLabel = if (hasStatus) "View status" else "View profile photo"
                )
        ) {
            UserAvatar(
                name = profile.displayName,
                photoUrl = profile.photoUrl,
                size = 46.dp,
                statusRing = hasStatus,
                statusRingBlue = hasStatus
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = profile.displayName,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun MessageSearchHitRow(
    hit: MessageSearchHit,
    query: String,
    onClick: () -> Unit
) {
    val highlightColor = MaterialTheme.colorScheme.primary
    val annotatedSnippet = remember(hit.snippet, query, highlightColor) {
        buildAnnotatedString {
            val lowerText = hit.snippet.lowercase()
            val lowerQuery = query.lowercase()
            var start = 0
            while (lowerQuery.isNotEmpty()) {
                val matchIdx = lowerText.indexOf(lowerQuery, startIndex = start)
                if (matchIdx < 0) {
                    append(hit.snippet.substring(start))
                    break
                }
                append(hit.snippet.substring(start, matchIdx))
                withStyle(SpanStyle(color = highlightColor, fontWeight = FontWeight.Bold)) {
                    append(hit.snippet.substring(matchIdx, matchIdx + lowerQuery.length))
                }
                start = matchIdx + lowerQuery.length
            }
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .testTag("search_message_hit_${hit.messageId}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        UserAvatar(
            name = hit.chatTitle,
            photoUrl = hit.chatPhotoUrl,
            size = 40.dp,
            isGroup = hit.isGroup
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = hit.chatTitle,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = formatChatTime(hit.createdAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                when (hit.messageType) {
                    "IMAGE" -> {
                        Icon(
                            Icons.Filled.Photo,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                    }
                    "VOICE" -> {
                        Icon(
                            Icons.Filled.Mic,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                    }
                    "VIDEO" -> {
                        Icon(
                            Icons.Filled.Videocam,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                    }
                }
                Text(
                    text = buildAnnotatedString {
                        if (hit.isGroup || hit.senderName == "You") {
                            withStyle(SpanStyle(fontWeight = FontWeight.Medium)) {
                                append("${hit.senderName}: ")
                            }
                        }
                        append(annotatedSnippet)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
