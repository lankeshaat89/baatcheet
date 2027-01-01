package com.example.ui.screens

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.PublicProfile
import com.example.data.model.StatusUpdate
import com.example.data.model.StatusViewer
import com.example.data.model.UiState
import android.widget.Toast
import com.example.ui.components.MAX_ORIGINAL_MEDIA_BYTES
import com.example.ui.components.ProfilePhotoPreview
import com.example.ui.components.ProfilePhotoViewerDialog
import com.example.ui.components.UserAvatar
import com.example.ui.components.decodeFullQualityBitmapSafe
import com.example.ui.components.formatByteSize
import com.example.ui.components.formatChatTime
import com.example.ui.components.formatViewedDateTime
import com.example.ui.components.parseHexColor
import com.example.ui.components.readOriginalMediaUri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val StatusBgColors = listOf(
    "#005C4B",
    "#1D4ED8",
    "#7C3AED",
    "#BE123C",
    "#B45309",
    "#0F172A"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatusTab(
    currentUserId: String,
    myProfile: PublicProfile?,
    statusesState: UiState<List<StatusUpdate>>,
    statusViewersState: UiState<List<StatusViewer>> = UiState.Success(emptyList()),
    onObserveStatusViewers: (String?) -> Unit = {},
    onPostTextStatus: (text: String, bgHex: String) -> Unit,
    onPostImageStatus: (caption: String, imageBytes: ByteArray) -> Unit,
    onLoadStatusImage: suspend (StatusUpdate) -> ByteArray? = { null },
    onMarkViewed: (String) -> Unit,
    onDeleteStatus: (String) -> Unit,
    onViewProfilePhoto: (ProfilePhotoPreview) -> Unit = {},
    onFetchLatestProfile: (suspend (String) -> PublicProfile?)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var showTextComposer by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf("") }
    var selectedBgHex by remember { mutableStateOf(StatusBgColors.first()) }
    var viewingStatus by remember { mutableStateOf<StatusUpdate?>(null) }
    var viewersSheetStatus by remember { mutableStateOf<StatusUpdate?>(null) }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    readOriginalMediaUri(context, uri, MAX_ORIGINAL_MEDIA_BYTES)
                }
                when {
                    result.tooLarge -> Toast.makeText(
                        context,
                        "Photo is ${formatByteSize(result.sizeBytes)} — max ${formatByteSize(MAX_ORIGINAL_MEDIA_BYTES)} original quality",
                        Toast.LENGTH_LONG
                    ).show()
                    result.bytes != null && result.bytes.isNotEmpty() -> {
                        onPostImageStatus("", result.bytes)
                    }
                    else -> Toast.makeText(context, "Could not load selected photo", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                title = {
                    Text(
                        text = "Updates",
                        style = MaterialTheme.typography.titleLarge
                    )
                },
                actions = {
                    IconButton(
                        onClick = { showTextComposer = true },
                        modifier = Modifier.testTag("status_compose_text_topbar")
                    ) {
                        Icon(Icons.Filled.Edit, contentDescription = "Post text status")
                    }
                }
            )
        },
        floatingActionButton = {
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                SmallFloatingActionButton(
                    onClick = { showTextComposer = true },
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.testTag("status_text_fab")
                ) {
                    Icon(Icons.Filled.Edit, contentDescription = "Text status")
                }
                FloatingActionButton(
                    onClick = {
                        photoPicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.testTag("status_photo_fab")
                ) {
                    Icon(Icons.Filled.CameraAlt, contentDescription = "Photo status")
                }
            }
        }
    ) { innerPadding ->
        when (statusesState) {
            is UiState.Loading -> {
                Box(Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            }
            is UiState.Error -> {
                Box(Modifier.fillMaxSize().padding(innerPadding).padding(24.dp), contentAlignment = Alignment.Center) {
                    Text(statusesState.message, color = MaterialTheme.colorScheme.error)
                }
            }
            is UiState.Success -> {
                val myStatuses = statusesState.data.filter { it.authorUid == currentUserId }
                val otherStatuses = statusesState.data.filter { it.authorUid != currentUserId }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    contentPadding = PaddingValues(bottom = 120.dp)
                ) {
                    item {
                        Text(
                            text = "Status",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                        )
                    }

                    // My Status Card
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (myStatuses.isNotEmpty()) viewingStatus = myStatuses.first()
                                    else showTextComposer = true
                                }
                                .padding(horizontal = 16.dp, vertical = 10.dp)
                                .testTag("my_status_row"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(CircleShape)
                                    .clickable {
                                        onViewProfilePhoto(
                                            ProfilePhotoPreview(
                                                name = myProfile?.displayName ?: "Me",
                                                photoUrl = myProfile?.photoUrl.orEmpty(),
                                                uid = myProfile?.uid ?: currentUserId,
                                                subtitle = myProfile?.username?.takeIf { it.isNotBlank() }?.let { "@$it" }.orEmpty()
                                            )
                                        )
                                    }
                            ) {
                                UserAvatar(
                                    name = myProfile?.displayName ?: "Me",
                                    photoUrl = myProfile?.photoUrl.orEmpty(),
                                    size = 56.dp,
                                    statusRing = myStatuses.isNotEmpty()
                                )
                                if (myStatuses.isEmpty()) {
                                    Box(
                                        modifier = Modifier
                                            .size(22.dp)
                                            .align(Alignment.BottomEnd)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primary)
                                            .border(2.dp, MaterialTheme.colorScheme.background, CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            Icons.Filled.Add,
                                            contentDescription = "Add status",
                                            tint = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "My status",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = if (myStatuses.isEmpty()) {
                                        "Tap to add a 24-hour text or photo status"
                                    } else {
                                        "${myStatuses.size} active • ${myStatuses.first().viewerCount} views"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    if (myStatuses.isNotEmpty()) {
                        items(myStatuses, key = { "mine_${it.id}" }) { st ->
                            StatusListRow(
                                status = st,
                                isMine = true,
                                onClick = { viewingStatus = st },
                                onViewersClick = {
                                    onObserveStatusViewers(st.id)
                                    viewersSheetStatus = st
                                },
                                onDelete = { onDeleteStatus(st.id) },
                                onAvatarClick = {
                                    onViewProfilePhoto(
                                        ProfilePhotoPreview(
                                            name = st.authorName,
                                            photoUrl = st.authorPhotoUrl,
                                            uid = st.authorUid
                                        )
                                    )
                                }
                            )
                        }
                    }

                    item {
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                        Text(
                            text = "Recent updates",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                        )
                    }

                    if (otherStatuses.isEmpty()) {
                        item {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 10.dp)
                            ) {
                                Column(
                                    modifier = Modifier.padding(20.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = "No recent updates from contacts",
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "Status updates disappear automatically after 24 hours.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    } else {
                        items(otherStatuses, key = { it.id }) { st ->
                            StatusListRow(
                                status = st,
                                isMine = false,
                                onClick = {
                                    onMarkViewed(st.id)
                                    viewingStatus = st
                                },
                                onViewersClick = {},
                                onDelete = {},
                                onAvatarClick = {
                                    onViewProfilePhoto(
                                        ProfilePhotoPreview(
                                            name = st.authorName,
                                            photoUrl = st.authorPhotoUrl,
                                            uid = st.authorUid
                                        )
                                    )
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    // Text Status Composer Dialog
    if (showTextComposer) {
        AlertDialog(
            onDismissRequest = { showTextComposer = false },
            title = { Text("Post a Text Status") },
            text = {
                Column {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(140.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(parseHexColor(selectedBgHex)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = statusText.ifBlank { "Type your update..." },
                            color = Color.White,
                            style = MaterialTheme.typography.titleMedium,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        StatusBgColors.forEach { hex ->
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(parseHexColor(hex))
                                    .border(
                                        width = if (hex == selectedBgHex) 3.dp else 0.dp,
                                        color = Color.White,
                                        shape = CircleShape
                                    )
                                    .clickable { selectedBgHex = hex }
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedTextField(
                        value = statusText,
                        onValueChange = { if (it.length <= 280) statusText = it },
                        placeholder = { Text("What's on your mind?") },
                        maxLines = 3,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("status_text_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (statusText.isNotBlank()) {
                            onPostTextStatus(statusText, selectedBgHex)
                            statusText = ""
                            showTextComposer = false
                        }
                    },
                    modifier = Modifier.testTag("status_post_button")
                ) {
                    Text("Post (24h)")
                }
            },
            dismissButton = {
                TextButton(onClick = { showTextComposer = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Full-screen Status Viewer
    viewingStatus?.let { st ->
        val isMine = st.authorUid == currentUserId
        StatusViewerDialog(
            status = st,
            isMine = isMine,
            paused = viewersSheetStatus?.id == st.id,
            onLoadStatusImage = onLoadStatusImage,
            onOpenViewers = {
                if (isMine) {
                    onObserveStatusViewers(st.id)
                    viewersSheetStatus = st
                }
            },
            onDismiss = { viewingStatus = null },
            onDelete = {
                onDeleteStatus(st.id)
                viewingStatus = null
            },
            onFetchLatestProfile = onFetchLatestProfile
        )
    }

    // WhatsApp-style "Viewed by" Sheet (who viewed & exact time)
    viewersSheetStatus?.let { st ->
        ModalBottomSheet(
            onDismissRequest = {
                viewersSheetStatus = null
                onObserveStatusViewers(null)
            },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp)
                    .testTag("status_viewers_sheet")
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.Visibility,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    val totalViews = when (statusViewersState) {
                        is UiState.Success -> maxOf(statusViewersState.data.size.toLong(), st.viewerCount)
                        else -> st.viewerCount
                    }
                    Text(
                        text = if (totalViews == 1L) "Viewed by 1 person" else "Viewed by $totalViews people",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = {
                            viewersSheetStatus = null
                            onObserveStatusViewers(null)
                        }
                    ) {
                        Icon(Icons.Filled.Close, contentDescription = "Close viewers")
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Spacer(modifier = Modifier.height(10.dp))

                when (statusViewersState) {
                    is UiState.Loading -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 28.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                        }
                    }
                    is UiState.Error -> {
                        Text(
                            text = statusViewersState.message,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(vertical = 16.dp)
                        )
                    }
                    is UiState.Success -> {
                        if (statusViewersState.data.isEmpty()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Visibility,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(32.dp)
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = "No views yet",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "When contacts view this status, their name and exact time will appear here.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(top = 4.dp)
                                )
                            }
                        } else {
                            statusViewersState.data.forEach { viewer ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 8.dp)
                                        .testTag("status_viewer_row_${viewer.uid}"),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .clickable {
                                                onViewProfilePhoto(
                                                    ProfilePhotoPreview(
                                                        name = viewer.displayName,
                                                        photoUrl = viewer.photoUrl,
                                                        uid = viewer.uid,
                                                        subtitle = "Viewed ${formatViewedDateTime(viewer.viewedAt)}"
                                                    )
                                                )
                                            }
                                    ) {
                                        UserAvatar(
                                            name = viewer.displayName,
                                            photoUrl = viewer.photoUrl,
                                            size = 44.dp
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = viewer.displayName,
                                            style = MaterialTheme.typography.bodyLarge,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1
                                        )
                                        Text(
                                            text = formatViewedDateTime(viewer.viewedAt),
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
    }
}

@Composable
private fun StatusListRow(
    status: StatusUpdate,
    isMine: Boolean,
    onClick: () -> Unit,
    onViewersClick: () -> Unit,
    onDelete: () -> Unit,
    onAvatarClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .clickable(onClick = onAvatarClick)
        ) {
            UserAvatar(
                name = status.authorName,
                photoUrl = status.authorPhotoUrl,
                size = 48.dp,
                statusRing = true
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = if (isMine) (status.text.ifBlank { "Photo status" }) else status.authorName,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1
            )
            Text(
                text = if (isMine) {
                    "${formatChatTime(status.createdAt)} • ${status.viewerCount} views"
                } else {
                    formatChatTime(status.createdAt)
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (isMine) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .clickable(onClick = onViewersClick)
                    .padding(end = 4.dp)
                    .testTag("status_viewers_button_${status.id}")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.Visibility,
                        contentDescription = "See who viewed this status",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "${status.viewerCount}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
            IconButton(onClick = onDelete) {
                Icon(
                    Icons.Filled.Delete,
                    contentDescription = "Delete status",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun StatusViewerDialog(
    status: StatusUpdate,
    isMine: Boolean,
    paused: Boolean,
    onLoadStatusImage: suspend (StatusUpdate) -> ByteArray?,
    onOpenViewers: () -> Unit,
    onDismiss: () -> Unit,
    onDelete: () -> Unit,
    onFetchLatestProfile: (suspend (String) -> PublicProfile?)? = null,
    onFinished: (() -> Unit)? = null
) {
    var progress by remember(status.id) { mutableFloatStateOf(0f) }
    var loadedBytes by remember(status.id) { mutableStateOf<ByteArray?>(null) }
    var authorPhotoPreview by remember(status.id) { mutableStateOf<ProfilePhotoPreview?>(null) }
    var isLoadingFullImage by remember(status.id) {
        mutableStateOf(status.contentType == "IMAGE" && status.imageData.isBlank() && status.imageChunkCount > 0L)
    }

    LaunchedEffect(status.id) {
        if (status.contentType == "IMAGE") {
            if (status.imageData.isNotBlank()) {
                loadedBytes = withContext(Dispatchers.IO) {
                    try { Base64.decode(status.imageData, Base64.NO_WRAP) } catch (_: Exception) { null }
                }
            } else if (status.imageChunkCount > 0L) {
                isLoadingFullImage = true
                loadedBytes = onLoadStatusImage(status)
                isLoadingFullImage = false
            }
        }
    }

    LaunchedEffect(status.id, isLoadingFullImage, paused, authorPhotoPreview) {
        if (isLoadingFullImage || paused || authorPhotoPreview != null) return@LaunchedEffect
        val steps = 60
        val startStep = (progress * steps).toInt().coerceIn(0, steps)
        for (i in (startStep + 1)..steps) {
            delay(85L)
            progress = i.toFloat() / steps
        }
        (onFinished ?: onDismiss)()
    }

    val decodedImage by androidx.compose.runtime.produceState<androidx.compose.ui.graphics.ImageBitmap?>(
        initialValue = null,
        key1 = loadedBytes
    ) {
        val bytes = loadedBytes ?: return@produceState
        value = withContext(Dispatchers.Default) {
            decodeFullQualityBitmapSafe(bytes)?.asImageBitmap()
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(parseHexColor(status.bgColorHex))
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .clickable { onDismiss() }
        ) {
            val statusImg = decodedImage
            if (statusImg != null) {
                Image(
                    bitmap = statusImg,
                    contentDescription = "Full quality status photo",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            } else if (isLoadingFullImage) {
                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    CircularProgressIndicator(
                        color = Color.White,
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(38.dp)
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "Loading...",
                        color = Color.White.copy(alpha = 0.9f),
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = status.text,
                        color = Color.White,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center
                    )
                }
            }

            // Top progress & author header
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                LinearProgressIndicator(
                    progress = { progress },
                    color = Color.White,
                    trackColor = Color.White.copy(alpha = 0.3f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                )
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable {
                                authorPhotoPreview = ProfilePhotoPreview(
                                    name = status.authorName,
                                    photoUrl = status.authorPhotoUrl,
                                    uid = status.authorUid
                                )
                            }
                    ) {
                        UserAvatar(name = status.authorName, photoUrl = status.authorPhotoUrl, size = 38.dp)
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(status.authorName, color = Color.White, style = MaterialTheme.typography.titleSmall)
                        Text(
                            formatChatTime(status.createdAt),
                            color = Color.White.copy(alpha = 0.8f),
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                    if (isMine) {
                        IconButton(onClick = onDelete) {
                            Icon(Icons.Filled.Delete, contentDescription = "Delete", tint = Color.White)
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, contentDescription = "Close", tint = Color.White)
                    }
                }
            }

            authorPhotoPreview?.let { preview ->
                ProfilePhotoViewerDialog(
                    preview = preview,
                    onFetchLatestProfile = onFetchLatestProfile,
                    onDismiss = { authorPhotoPreview = null }
                )
            }

            // Bottom views indicator — visible only to the status author
            if (isMine) {
                Surface(
                    color = Color.Black.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 24.dp)
                        .clickable(onClick = onOpenViewers)
                        .testTag("status_viewer_views_pill")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Filled.KeyboardArrowUp,
                            contentDescription = "Open viewer list",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(Icons.Filled.Visibility, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "${status.viewerCount} views • Tap to see",
                            color = Color.White,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        }
    }
}
