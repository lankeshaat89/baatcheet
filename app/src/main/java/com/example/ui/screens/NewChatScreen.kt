package com.example.ui.screens

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AlternateEmail
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.firebase.BaatCheetRepository
import com.example.data.model.PublicProfile
import com.example.ui.components.ProfilePhotoPreview
import com.example.ui.components.UserAvatar

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewChatScreen(
    currentUserId: String,
    myUsername: String,
    recentContacts: List<PublicProfile>,
    searchedUser: PublicProfile?,
    isSearching: Boolean,
    searchError: String?,
    initialGroupMode: Boolean,
    onSearchUsername: (String) -> Unit,
    onClearSearch: () -> Unit,
    onBack: () -> Unit,
    onStartDirectChat: (PublicProfile) -> Unit,
    onCreateGroup: (title: String, description: String, members: List<PublicProfile>) -> Unit,
    onViewProfilePhoto: (ProfilePhotoPreview) -> Unit = {}
) {
    val context = LocalContext.current
    BackHandler {
        onClearSearch()
        onBack()
    }
    DisposableEffect(Unit) {
        onDispose { onClearSearch() }
    }

    var groupMode by remember { mutableStateOf(initialGroupMode) }
    var searchQuery by remember { mutableStateOf("") }
    var groupTitle by remember { mutableStateOf("") }
    var groupDescription by remember { mutableStateOf("") }
    val selectedMembers = remember { mutableStateListOf<PublicProfile>() }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                navigationIcon = {
                    IconButton(
                        onClick = {
                            onClearSearch()
                            onBack()
                        },
                        modifier = Modifier.testTag("new_chat_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Column {
                        Text(
                            text = if (groupMode) "New Encrypted Group" else "New Chat",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = if (groupMode) {
                                "${selectedMembers.size} selected • Add by @username"
                            } else {
                                "Find anyone by exact @username"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            groupMode = !groupMode
                            if (!groupMode) selectedMembers.clear()
                        },
                        modifier = Modifier.testTag("toggle_group_mode_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Groups,
                            contentDescription = "Toggle group mode",
                            tint = if (groupMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            )
        },
        floatingActionButton = {
            if (groupMode && groupTitle.isNotBlank()) {
                ExtendedFloatingActionButton(
                    onClick = {
                        onCreateGroup(groupTitle.trim(), groupDescription.trim(), selectedMembers.toList())
                    },
                    icon = { Icon(Icons.Filled.Check, contentDescription = null) },
                    text = { Text("Create Group") },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.testTag("create_group_confirm_button")
                )
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            AnimatedVisibility(visible = groupMode) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                        OutlinedTextField(
                            value = groupTitle,
                            onValueChange = { groupTitle = it },
                            label = { Text("Group name (required)") },
                            singleLine = true,
                            leadingIcon = { Icon(Icons.Filled.Groups, contentDescription = null) },
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("group_title_input")
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = groupDescription,
                            onValueChange = { groupDescription = it },
                            label = { Text("Group description (optional)") },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("group_desc_input")
                        )
                        if (selectedMembers.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(8.dp))
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(selectedMembers, key = { it.uid }) { member ->
                                    InputChip(
                                        selected = true,
                                        onClick = { selectedMembers.remove(member) },
                                        label = {
                                            Text(
                                                if (member.username.isNotBlank()) "@${member.username}"
                                                else member.displayName
                                            )
                                        },
                                        trailingIcon = {
                                            Icon(
                                                Icons.Filled.Close,
                                                contentDescription = "Remove",
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Exact @username lookup bar (O(1) scale even with 1 lakh+ users)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { raw ->
                        val cleaned = raw.lowercase().filter { it.isLetterOrDigit() || it == '_' || it == '@' }.take(25)
                        searchQuery = cleaned
                        if (cleaned.isBlank()) onClearSearch()
                    },
                    placeholder = { Text("Enter exact username") },
                    prefix = {
                        Text(
                            text = "@",
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                    },
                    leadingIcon = { Icon(Icons.Filled.AlternateEmail, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(
                                onClick = {
                                    searchQuery = ""
                                    onClearSearch()
                                }
                            ) {
                                Icon(Icons.Filled.Close, contentDescription = "Clear")
                            }
                        }
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.None,
                        autoCorrectEnabled = false,
                        keyboardType = KeyboardType.Ascii,
                        imeAction = ImeAction.Search
                    ),
                    keyboardActions = KeyboardActions(
                        onSearch = {
                            if (searchQuery.isNotBlank()) onSearchUsername(searchQuery)
                        }
                    ),
                    shape = RoundedCornerShape(28.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("username_search_input")
                )
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = { onSearchUsername(searchQuery) },
                    enabled = !isSearching && BaatCheetRepository.normalizeUsername(searchQuery).length >= 3,
                    shape = RoundedCornerShape(24.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    modifier = Modifier
                        .height(52.dp)
                        .testTag("username_search_button")
                ) {
                    if (isSearching) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        Icon(Icons.Filled.Search, contentDescription = "Find user")
                    }
                }
            }

            // Search feedback / exact match result card
            if (!searchError.isNullOrBlank()) {
                Text(
                    text = searchError,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
                )
            }

            searchedUser?.let { found ->
                val isSelected = selectedMembers.any { it.uid == found.uid }
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .testTag("searched_user_card")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (groupMode) {
                                    if (!isSelected) selectedMembers.add(found)
                                } else {
                                    onStartDirectChat(found)
                                }
                            }
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable {
                                    onViewProfilePhoto(
                                        ProfilePhotoPreview(
                                            name = found.displayName,
                                            photoUrl = found.photoUrl,
                                            uid = found.uid,
                                            subtitle = found.username.takeIf { it.isNotBlank() }?.let { "@$it" }.orEmpty()
                                        )
                                    )
                                }
                        ) {
                            UserAvatar(
                                name = found.displayName,
                                photoUrl = found.photoUrl,
                                size = 48.dp,
                                online = found.online
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = found.displayName,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "@${found.username}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Medium
                            )
                            if (found.about.isNotBlank()) {
                                Text(
                                    text = found.about,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Button(
                            onClick = {
                                if (groupMode) {
                                    if (isSelected) selectedMembers.removeAll { it.uid == found.uid }
                                    else selectedMembers.add(found)
                                } else {
                                    onStartDirectChat(found)
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            modifier = Modifier.testTag("searched_user_action_button")
                        ) {
                            Icon(
                                imageVector = if (groupMode) {
                                    if (isSelected) Icons.Filled.Check else Icons.Filled.PersonAdd
                                } else Icons.Filled.PersonAdd,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = when {
                                    groupMode && isSelected -> "Added"
                                    groupMode -> "Add"
                                    else -> "Chat"
                                }
                            )
                        }
                    }
                }
            }

            // Share invite link with @username
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        val handle = myUsername.ifBlank { currentUserId.take(10) }
                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(
                                Intent.EXTRA_TEXT,
                                context.getString(R.string.invite_share_text, handle)
                            )
                        }
                        context.startActivity(Intent.createChooser(sendIntent, "Invite friends"))
                    }
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .testTag("invite_friends_row"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Share,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (myUsername.isNotBlank()) "Share your @$myUsername" else "Invite unlimited friends",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Send your unique handle so friends can find you instantly",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 96.dp)
            ) {
                if (recentContacts.isEmpty()) {
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 28.dp, vertical = 48.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                Icons.Filled.AlternateEmail,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                                modifier = Modifier.size(44.dp)
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = "Private Username Search",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Ask your friend for their @username and type it above. Strangers are never listed — keeping chats private even with lakhs of users.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    item {
                        Text(
                            text = "Recent contacts",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                        )
                    }
                    items(recentContacts, key = { it.uid }) { user ->
                        val isSelected = selectedMembers.any { it.uid == user.uid }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (groupMode) {
                                        if (isSelected) selectedMembers.removeAll { it.uid == user.uid }
                                        else selectedMembers.add(user)
                                    } else {
                                        onStartDirectChat(user)
                                    }
                                }
                                .padding(horizontal = 16.dp, vertical = 10.dp)
                                .testTag("contact_row_${user.uid}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable {
                                        onViewProfilePhoto(
                                            ProfilePhotoPreview(
                                                name = user.displayName,
                                                photoUrl = user.photoUrl,
                                                uid = user.uid,
                                                subtitle = user.username.takeIf { it.isNotBlank() }?.let { "@$it" }.orEmpty()
                                            )
                                        )
                                    }
                            ) {
                                UserAvatar(
                                    name = user.displayName,
                                    photoUrl = user.photoUrl,
                                    size = 48.dp,
                                    online = user.online
                                )
                            }
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = user.displayName,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (user.username.isNotBlank()) "@${user.username}"
                                    else "Existing encrypted contact",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (groupMode) {
                                Checkbox(
                                    checked = isSelected,
                                    onCheckedChange = { checked ->
                                        if (checked && !isSelected) selectedMembers.add(user)
                                        else if (!checked) selectedMembers.removeAll { it.uid == user.uid }
                                    },
                                    colors = CheckboxDefaults.colors(
                                        checkedColor = MaterialTheme.colorScheme.primary
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
