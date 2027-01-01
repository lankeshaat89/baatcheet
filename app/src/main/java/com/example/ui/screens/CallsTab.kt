package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallMade
import androidx.compose.material.icons.automirrored.filled.CallReceived
import androidx.compose.material.icons.filled.AddIcCall
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.model.CallLog
import com.example.data.model.PublicProfile
import com.example.data.model.UiState
import com.example.ui.components.ProfilePhotoPreview
import com.example.ui.components.UserAvatar
import com.example.ui.components.formatChatTime
import com.example.ui.components.formatDuration
import com.example.ui.theme.CallRed

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CallsTab(
    currentUserId: String,
    callsState: UiState<List<CallLog>>,
    recentContacts: List<PublicProfile>,
    searchedUser: PublicProfile?,
    isSearchingUser: Boolean,
    searchUserError: String?,
    onSearchUsername: (String) -> Unit,
    onClearUsernameSearch: () -> Unit,
    onStartCall: (chatId: String, chatTitle: String, callType: String, participants: List<String>) -> Unit,
    onViewProfilePhoto: (ProfilePhotoPreview) -> Unit = {}
) {
    var showDialDialog by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                title = {
                    Text(text = "Calls", style = MaterialTheme.typography.titleLarge)
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showDialDialog = true },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.testTag("new_call_fab")
            ) {
                Icon(Icons.Filled.AddIcCall, contentDescription = "Start new call")
            }
        }
    ) { innerPadding ->
        when (callsState) {
            is UiState.Loading -> {
                Box(Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            }
            is UiState.Error -> {
                Box(Modifier.fillMaxSize().padding(innerPadding).padding(24.dp), contentAlignment = Alignment.Center) {
                    Text(callsState.message, color = MaterialTheme.colorScheme.error)
                }
            }
            is UiState.Success -> {
                if (callsState.data.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                            .padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(80.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Filled.Call,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(38.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                        Text("No calls yet", style = MaterialTheme.typography.headlineSmall)
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Start a voice or video call from any chat or tap the call button below.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                        contentPadding = PaddingValues(bottom = 96.dp)
                    ) {
                        item {
                            Text(
                                text = "Recent",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                            )
                        }
                        items(callsState.data, key = { it.id }) { call ->
                            CallHistoryRow(
                                call = call,
                                currentUserId = currentUserId,
                                onCallBack = {
                                    onStartCall(
                                        call.chatId,
                                        call.chatTitle,
                                        call.callType,
                                        call.participantUids
                                    )
                                },
                                onAvatarClick = {
                                    val peerUid = if (call.callerUid == currentUserId) {
                                        call.participantUids.firstOrNull { it != currentUserId }.orEmpty()
                                    } else {
                                        call.callerUid
                                    }
                                    onViewProfilePhoto(
                                        ProfilePhotoPreview(
                                            name = call.chatTitle,
                                            photoUrl = if (call.callerUid == currentUserId) "" else call.callerPhotoUrl,
                                            uid = peerUid
                                        )
                                    )
                                }
                            )
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant,
                                modifier = Modifier.padding(start = 76.dp, end = 16.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    if (showDialDialog) {
        var dialHandle by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = {
                onClearUsernameSearch()
                showDialDialog = false
            },
            title = { Text("Start Voice or Video Call") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = dialHandle,
                        onValueChange = { raw ->
                            dialHandle = raw.lowercase().filter { it.isLetterOrDigit() || it == '_' || it == '@' }.take(25)
                        },
                        label = { Text("Call by @username") },
                        prefix = { Text("@") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    TextButton(
                        onClick = { onSearchUsername(dialHandle) },
                        enabled = !isSearchingUser && dialHandle.trim().removePrefix("@").length >= 3,
                        modifier = Modifier.align(Alignment.End)
                    ) {
                        if (isSearchingUser) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                        Text("Find user")
                    }
                    if (!searchUserError.isNullOrBlank()) {
                        Text(searchUserError, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                    searchedUser?.let { contact ->
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .clickable {
                                            onViewProfilePhoto(
                                                ProfilePhotoPreview(
                                                    name = contact.displayName,
                                                    photoUrl = contact.photoUrl,
                                                    uid = contact.uid,
                                                    subtitle = contact.username.takeIf { it.isNotBlank() }?.let { "@$it" }.orEmpty()
                                                )
                                            )
                                        }
                                ) {
                                    UserAvatar(name = contact.displayName, photoUrl = contact.photoUrl, size = 36.dp)
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(contact.displayName, style = MaterialTheme.typography.bodyMedium)
                                    Text("@${contact.username}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                }
                                IconButton(
                                    onClick = {
                                        onClearUsernameSearch()
                                        showDialDialog = false
                                        onStartCall("dm_${contact.uid.take(12)}", contact.displayName, "VOICE", listOf(contact.uid))
                                    }
                                ) {
                                    Icon(Icons.Filled.Call, contentDescription = "Voice call", tint = MaterialTheme.colorScheme.primary)
                                }
                                IconButton(
                                    onClick = {
                                        onClearUsernameSearch()
                                        showDialDialog = false
                                        onStartCall("dm_${contact.uid.take(12)}", contact.displayName, "VIDEO", listOf(contact.uid))
                                    }
                                ) {
                                    Icon(Icons.Filled.Videocam, contentDescription = "Video call", tint = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                    if (recentContacts.isNotEmpty()) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Text("Recent contacts", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        recentContacts.take(6).forEach { contact ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .clickable {
                                            onViewProfilePhoto(
                                                ProfilePhotoPreview(
                                                    name = contact.displayName,
                                                    photoUrl = contact.photoUrl,
                                                    uid = contact.uid,
                                                    subtitle = contact.username.takeIf { it.isNotBlank() }?.let { "@$it" }.orEmpty()
                                                )
                                            )
                                        }
                                ) {
                                    UserAvatar(name = contact.displayName, photoUrl = contact.photoUrl, size = 36.dp)
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(contact.displayName, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                IconButton(
                                    onClick = {
                                        onClearUsernameSearch()
                                        showDialDialog = false
                                        onStartCall("dm_${contact.uid.take(12)}", contact.displayName, "VOICE", listOf(contact.uid))
                                    }
                                ) {
                                    Icon(Icons.Filled.Call, contentDescription = "Voice call", tint = MaterialTheme.colorScheme.primary)
                                }
                                IconButton(
                                    onClick = {
                                        onClearUsernameSearch()
                                        showDialDialog = false
                                        onStartCall("dm_${contact.uid.take(12)}", contact.displayName, "VIDEO", listOf(contact.uid))
                                    }
                                ) {
                                    Icon(Icons.Filled.Videocam, contentDescription = "Video call", tint = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onClearUsernameSearch()
                        showDialDialog = false
                        onStartCall("self_preview", "Camera / Mic Preview", "VIDEO", listOf(currentUserId))
                    }
                ) { Text("Test Video Call") }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        onClearUsernameSearch()
                        showDialDialog = false
                    }
                ) { Text("Close") }
            }
        )
    }
}

@Composable
private fun CallHistoryRow(
    call: CallLog,
    currentUserId: String,
    onCallBack: () -> Unit,
    onAvatarClick: () -> Unit
) {
    val isOutgoing = call.callerUid == currentUserId
    val isMissed = call.status == "MISSED" || call.status == "DECLINED"
    val directionIcon = if (isOutgoing) Icons.AutoMirrored.Filled.CallMade else Icons.AutoMirrored.Filled.CallReceived
    val directionTint = if (isMissed) CallRed else MaterialTheme.colorScheme.primary

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onCallBack)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .clickable(onClick = onAvatarClick)
        ) {
            UserAvatar(name = call.chatTitle, photoUrl = if (isOutgoing) "" else call.callerPhotoUrl, size = 48.dp)
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = call.chatTitle,
                style = MaterialTheme.typography.titleMedium,
                color = if (isMissed) CallRed else MaterialTheme.colorScheme.onBackground
            )
            Spacer(modifier = Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    directionIcon,
                    contentDescription = null,
                    tint = directionTint,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                val meta = buildString {
                    append(formatChatTime(call.createdAt))
                    if (call.durationSeconds > 0) append(" • ${formatDuration(call.durationSeconds)}")
                    else if (isMissed) append(" • Missed")
                }
                Text(
                    text = meta,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        IconButton(onClick = onCallBack) {
            Icon(
                imageVector = if (call.callType == "VIDEO") Icons.Filled.Videocam else Icons.Filled.Call,
                contentDescription = "Call back",
                tint = MaterialTheme.colorScheme.primary
            )
        }
    }
}
