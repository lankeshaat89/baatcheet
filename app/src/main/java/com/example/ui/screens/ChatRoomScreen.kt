package com.example.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.os.Build
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocationOff
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LooksOne
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Screenshot
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.example.R
import com.example.data.model.ChatMember
import com.example.data.model.ChatRef
import com.example.data.model.ChatRoom
import com.example.data.model.DecryptedMessage
import com.example.data.model.PublicProfile
import com.example.data.model.StatusUpdate
import com.example.data.model.UiState
import com.example.ui.components.DeviceLocationHelper
import com.example.ui.components.E2eeBannerPill
import com.example.ui.components.EncryptedPhotoViewerDialog
import com.example.ui.components.EncryptedVideoBubbleThumbnail
import com.example.ui.components.EncryptedVideoPlayerDialog
import com.example.ui.components.EncryptedVideoPlayerSurface
import com.example.ui.components.LiveRecordingIndicatorDot
import com.example.ui.components.LiveVoiceWaveform
import com.example.ui.components.MAX_ORIGINAL_MEDIA_BYTES
import com.example.ui.components.MAX_VIDEO_BYTES
import com.example.ui.components.MAX_VOICE_DURATION_SEC
import com.example.ui.components.MediaCaptionPreviewDialog
import com.example.ui.components.MessageStatusTicks
import com.example.ui.components.PendingMediaDraft
import com.example.ui.components.ProfilePhotoPreview
import com.example.ui.components.UserAvatar
import com.example.ui.components.VoiceNotePlayerBubble
import com.example.ui.components.VoiceNoteRecorder
import com.example.ui.components.decodeFullQualityBitmapSafe
import com.example.ui.components.decodePreviewBitmapSafe
import com.example.ui.components.extractVideoThumbnailBytes
import com.example.ui.components.formatByteSize
import com.example.ui.components.formatDuration
import com.example.ui.components.formatMessageTime
import com.example.ui.components.readAndValidateVideoUri
import com.example.ui.components.readOriginalMediaUri
import com.example.ui.theme.CallRed
import com.example.ui.theme.LockAmber
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val QuickReactions = listOf("👍", "❤️", "😂", "😮", "😢", "🙏")
private val ExtendedReactions = listOf(
    "🔥", "👏", "🎉", "😍", "🤩", "💯",
    "🥰", "🤔", "🤯", "😎", "🥳", "🤝",
    "👌", "✨", "💀", "😭", "😡", "👀"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatRoomScreen(
    currentUserId: String,
    darkTheme: Boolean,
    chatRef: ChatRef?,
    chatRoom: ChatRoom?,
    members: List<ChatMember>,
    peerProfile: PublicProfile? = null,
    messagesState: UiState<List<DecryptedMessage>>,
    searchedUser: PublicProfile?,
    isSearchingUser: Boolean,
    searchUserError: String?,
    onSearchUsername: (String) -> Unit,
    onClearUsernameSearch: () -> Unit,
    onBack: () -> Unit,
    onSendMessage: (
        text: String,
        messageType: String,
        mediaBytes: ByteArray?,
        voiceDurationSec: Long,
        replyToId: String,
        replyToPlainText: String,
        viewOnce: Boolean
    ) -> Unit,
    onConsumeViewOnce: (String) -> Unit,
    onScreenshotTaken: (isViewOnce: Boolean) -> Unit,
    onReact: (String, String) -> Unit,
    onToggleStar: (String, Boolean) -> Unit,
    onEditMessage: (String, String) -> Unit,
    onDeleteMessage: (String) -> Unit,
    onTogglePin: (Boolean) -> Unit,
    onToggleMute: (Boolean) -> Unit,
    onDeleteChat: () -> Unit = {},
    onAddMember: (PublicProfile) -> Unit,
    onTypingChanged: (Boolean) -> Unit,
    onRecordingChanged: (Boolean) -> Unit,
    onLocationLabelResolved: (String) -> Unit,
    onLoadMessageMedia: suspend (com.example.data.model.ChatMessage) -> ByteArray? = { null },
    onStartCall: (callType: String, participantUids: List<String>) -> Unit,
    onViewProfilePhoto: (ProfilePhotoPreview) -> Unit = {},
    peerStatuses: List<StatusUpdate> = emptyList(),
    onLoadStatusImage: suspend (StatusUpdate) -> ByteArray? = { null },
    onMarkStatusViewed: (String) -> Unit = {},
    onDeleteStatus: (String) -> Unit = {},
    onFetchLatestProfile: (suspend (String) -> PublicProfile?)? = null
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    BackHandler(onBack = onBack)

    var draft by remember { mutableStateOf("") }
    var viewOnceMode by remember { mutableStateOf(false) }
    var viewOnceViewerTarget by remember { mutableStateOf<DecryptedMessage?>(null) }
    var replyTarget by remember { mutableStateOf<DecryptedMessage?>(null) }
    var actionTarget by remember { mutableStateOf<DecryptedMessage?>(null) }
    var showExtendedEmojis by remember { mutableStateOf(false) }
    var editTarget by remember { mutableStateOf<DecryptedMessage?>(null) }
    var editText by remember { mutableStateOf("") }
    var showInfoSheet by remember { mutableStateOf(false) }
    var showAddMemberDialog by remember { mutableStateOf(false) }
    var showDeleteChatConfirm by remember { mutableStateOf(false) }
    var showAttachSheet by remember { mutableStateOf(false) }
    var pendingMediaDraft by remember { mutableStateOf<PendingMediaDraft?>(null) }
    var mediaViewerTarget by remember { mutableStateOf<DecryptedMessage?>(null) }
    var viewingStatusQueue by remember { mutableStateOf<List<StatusUpdate>>(emptyList()) }
    var viewingStatusIndex by remember { mutableIntStateOf(0) }
    val resolvedMediaMap = remember(chatRef?.chatId) { mutableStateMapOf<String, ByteArray>() }
    val loadingMediaIds = remember(chatRef?.chatId) { mutableStateMapOf<String, Boolean>() }
    val failedMediaIds = remember(chatRef?.chatId) { mutableStateMapOf<String, Boolean>() }

    fun openPeerStatuses() {
        if (peerStatuses.isEmpty()) return
        viewingStatusQueue = peerStatuses
        viewingStatusIndex = 0
        onMarkStatusViewed(peerStatuses.first().id)
    }

    var isRecordingVoice by remember { mutableStateOf(false) }
    var recordingSeconds by remember { mutableLongStateOf(0L) }
    val liveAmplitudes = remember { mutableStateListOf<Float>() }
    val voiceRecorder = remember(context) { VoiceNoteRecorder(context.applicationContext) }
    var currentlyPlayingVoiceId by remember { mutableStateOf<String?>(null) }

    val listState = rememberLazyListState()

    val startVoiceRecording: () -> Unit = {
        currentlyPlayingVoiceId = null
        liveAmplitudes.clear()
        recordingSeconds = 0L
        if (voiceRecorder.start()) {
            isRecordingVoice = true
        } else {
            Toast.makeText(context, "Microphone unavailable on this device", Toast.LENGTH_SHORT).show()
        }
    }

    val stopAndSendVoiceRecording: () -> Unit = {
        val wasRecording = isRecordingVoice
        isRecordingVoice = false
        liveAmplitudes.clear()
        val capturedReplyId = replyTarget?.message?.id.orEmpty()
        val capturedReplyPlain = replyTarget?.plainText.orEmpty()
        val capturedViewOnce = viewOnceMode
        if (wasRecording) {
            scope.launch {
                val res = withContext(Dispatchers.IO) { voiceRecorder.stopAndReadBytes() }
                recordingSeconds = 0L
                when {
                    res.tooLarge -> {
                        Toast.makeText(context, "Voice note exceeded size limit — try a shorter clip", Toast.LENGTH_SHORT).show()
                    }
                    res.audioBytes == null || res.audioBytes.isEmpty() -> {
                        Toast.makeText(context, "Could not capture voice audio", Toast.LENGTH_SHORT).show()
                    }
                    else -> {
                        onSendMessage(
                            "Voice message (${formatDuration(res.durationSec)})",
                            "VOICE",
                            res.audioBytes,
                            res.durationSec,
                            capturedReplyId,
                            capturedReplyPlain,
                            capturedViewOnce
                        )
                        replyTarget = null
                    }
                }
            }
        } else {
            recordingSeconds = 0L
        }
    }

    DisposableEffect(voiceRecorder) {
        onDispose { voiceRecorder.cancel() }
    }

    // Official Android 14+ (API 34+) screenshot detection callback — sends alert to chat
    val currentOnScreenshot by rememberUpdatedState(onScreenshotTaken)
    val currentViewingViewOnce by rememberUpdatedState(viewOnceViewerTarget != null)
    val lastScreenshotMs = remember { mutableLongStateOf(0L) }
    DisposableEffect(context, chatRef?.chatId) {
        val activity = context.findActivity()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && activity != null) {
            val callback = Activity.ScreenCaptureCallback {
                val now = System.currentTimeMillis()
                if (now - lastScreenshotMs.longValue > 2000L) {
                    lastScreenshotMs.longValue = now
                    currentOnScreenshot(currentViewingViewOnce)
                }
            }
            try {
                activity.registerScreenCaptureCallback(activity.mainExecutor, callback)
            } catch (_: Exception) {
            }
            onDispose {
                try {
                    activity.unregisterScreenCaptureCallback(callback)
                } catch (_: Exception) {
                }
            }
        } else {
            onDispose { }
        }
    }

    // Strictly block screenshots & screen recording on Activity window whenever a view-once message is open
    val isViewingSecureViewOnce = viewOnceViewerTarget != null || (mediaViewerTarget?.message?.viewOnce == true)
    DisposableEffect(context, isViewingSecureViewOnce) {
        val window = context.findActivity()?.window
        if (isViewingSecureViewOnce && window != null) {
            val hadSecure = (window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) != 0
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            onDispose {
                if (!hadSecure) {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            }
        } else {
            onDispose { }
        }
    }

    val typingMember = remember(members, currentUserId) {
        members.firstOrNull { it.uid != currentUserId && it.typing }
    }
    val recordingMember = remember(members, currentUserId) {
        members.firstOrNull { it.uid != currentUserId && it.recording }
    }
    val peerLocation = remember(members, currentUserId) {
        members.firstOrNull { it.uid != currentUserId && it.locationLabel.isNotBlank() }?.locationLabel.orEmpty()
    }
    var myLocationStatusText by remember { mutableStateOf("") }
    var isRefreshingLocation by remember { mutableStateOf(false) }

    val refreshAndSyncLocation: (Boolean) -> Unit = { showFeedback ->
        scope.launch {
            isRefreshingLocation = true
            val hasPerm = DeviceLocationHelper.hasLocationPermission(context)
            val gpsOn = DeviceLocationHelper.isDeviceLocationEnabled(context)
            if (!hasPerm || !gpsOn) {
                onLocationLabelResolved("")
                myLocationStatusText = if (!hasPerm) "Permission not granted" else "Device location is OFF"
                if (showFeedback) {
                    Toast.makeText(
                        context,
                        if (!hasPerm) "Allow location permission to share where you are"
                        else "Turn ON mobile location (GPS) to share your area",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            } else {
                val label = DeviceLocationHelper.fetchCurrentAreaLabel(context)
                onLocationLabelResolved(label)
                myLocationStatusText = if (label.isNotBlank()) "Sharing: $label" else "Waiting for GPS fix..."
                if (showFeedback && label.isNotBlank()) {
                    Toast.makeText(context, "Location updated: $label", Toast.LENGTH_SHORT).show()
                }
            }
            isRefreshingLocation = false
        }
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val granted = result[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            result[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) {
            refreshAndSyncLocation(true)
        } else {
            onLocationLabelResolved("")
            myLocationStatusText = "Permission not granted"
            Toast.makeText(context, "Location permission denied", Toast.LENGTH_SHORT).show()
        }
    }

    // Periodically sync real device location while in chat (clears automatically if GPS is OFF)
    LaunchedEffect(chatRef?.chatId) {
        while (true) {
            val hasPerm = DeviceLocationHelper.hasLocationPermission(context)
            val gpsOn = DeviceLocationHelper.isDeviceLocationEnabled(context)
            if (hasPerm && gpsOn) {
                val label = DeviceLocationHelper.fetchCurrentAreaLabel(context)
                onLocationLabelResolved(label)
                myLocationStatusText = if (label.isNotBlank()) "Sharing: $label" else "Waiting for GPS fix..."
            } else {
                onLocationLabelResolved("")
                myLocationStatusText = if (!hasPerm) "Tap to share your location" else "Device location is OFF"
            }
            delay(45_000L)
        }
    }

    DisposableEffect(chatRef?.chatId) {
        onDispose {
            onTypingChanged(false)
            onRecordingChanged(false)
        }
    }

    val isGroup = (chatRef?.chatType ?: chatRoom?.chatType) == "GROUP"
    val title = if (!isGroup && peerProfile != null && peerProfile.displayName.isNotBlank()) {
        peerProfile.displayName
    } else {
        chatRef?.title ?: chatRoom?.title ?: "Encrypted Chat"
    }
    val headerPhotoUrl = if (!isGroup && peerProfile != null) {
        peerProfile.photoUrl
    } else {
        chatRef?.photoUrl.orEmpty()
    }
    val defaultSubtitle = if (isGroup) {
        "${members.size.coerceAtLeast((chatRoom?.memberCount ?: 1L).toInt())} members • E2EE"
    } else {
        val handle = peerProfile?.username?.takeIf { it.isNotBlank() }?.let { "@$it" }
        val online = if (peerProfile?.online == true) "Online" else null
        listOfNotNull(online, handle).joinToString(" • ").ifBlank { "End-to-end encrypted" }
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    readOriginalMediaUri(context, uri, MAX_ORIGINAL_MEDIA_BYTES)
                }
                when {
                    result.tooLarge -> {
                        Toast.makeText(
                            context,
                            "Photo is ${formatByteSize(result.sizeBytes)} — max ${formatByteSize(MAX_ORIGINAL_MEDIA_BYTES)} original quality",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                    result.bytes != null && result.bytes.isNotEmpty() -> {
                        pendingMediaDraft = PendingMediaDraft(
                            messageType = "IMAGE",
                            bytes = result.bytes
                        )
                    }
                    else -> {
                        Toast.makeText(context, "Could not load selected photo", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    val videoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    readAndValidateVideoUri(context, uri, MAX_VIDEO_BYTES)
                }
                when {
                    result.tooLarge -> {
                        Toast.makeText(
                            context,
                            "Clip is ${formatByteSize(result.sizeBytes)} — pick a short clip under ${formatByteSize(MAX_VIDEO_BYTES.toLong())}",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                    result.bytes == null || result.bytes.isEmpty() -> {
                        Toast.makeText(context, "Could not read selected video clip", Toast.LENGTH_SHORT).show()
                    }
                    else -> {
                        val thumb = withContext(Dispatchers.IO) {
                            extractVideoThumbnailBytes(context, videoUri = uri, maxDimension = 480)
                        }
                        pendingMediaDraft = PendingMediaDraft(
                            messageType = "VIDEO",
                            bytes = result.bytes,
                            durationSec = result.durationSec,
                            thumbnailBytes = thumb
                        )
                    }
                }
            }
        }
    }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startVoiceRecording()
        } else {
            Toast.makeText(context, "Microphone permission is required for voice notes", Toast.LENGTH_SHORT).show()
        }
    }

    // Poll real mic amplitude for smooth live waveform bars while recording + sync recording presence
    LaunchedEffect(isRecordingVoice) {
        onRecordingChanged(isRecordingVoice)
        var elapsedMs = 0L
        while (isRecordingVoice) {
            liveAmplitudes.add(voiceRecorder.sampleAmplitude())
            if (liveAmplitudes.size > 48) {
                liveAmplitudes.removeAt(0)
            }
            delay(85L)
            elapsedMs += 85L
            val nextSec = elapsedMs / 1000L
            if (nextSec != recordingSeconds) {
                recordingSeconds = nextSec
            }
            if (recordingSeconds >= MAX_VOICE_DURATION_SEC) {
                Toast.makeText(context, "Max voice note length reached — sending", Toast.LENGTH_SHORT).show()
                stopAndSendVoiceRecording()
            }
        }
    }

    LaunchedEffect(draft.isNotBlank()) {
        onTypingChanged(draft.isNotBlank())
    }

    val activeChatKey = chatRef?.chatId ?: chatRoom?.id
    val loadedMessages = (messagesState as? UiState.Success)?.data
    val latestMsgId = loadedMessages?.lastOrNull()?.message?.id
    var initialScrollDone by remember(activeChatKey) { mutableStateOf(false) }
    LaunchedEffect(latestMsgId, loadedMessages?.size, activeChatKey) {
        val count = loadedMessages?.size ?: 0
        if (count > 0) {
            if (!initialScrollDone) {
                listState.scrollToItem(count - 1)
                initialScrollDone = true
            } else {
                listState.animateScrollToItem(count - 1)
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
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("chat_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showInfoSheet = true }
                            .testTag("chat_header_info"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val hasPeerStatus = !isGroup && peerStatuses.isNotEmpty()
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable(
                                    onClickLabel = if (hasPeerStatus) "View status" else "View profile photo"
                                ) {
                                    if (hasPeerStatus) {
                                        openPeerStatuses()
                                    } else {
                                        onViewProfilePhoto(
                                            ProfilePhotoPreview(
                                                name = title,
                                                photoUrl = headerPhotoUrl,
                                                uid = if (!isGroup) chatRef?.peerUid.orEmpty() else "",
                                                subtitle = if (isGroup) "${members.size} members" else peerLocation,
                                                isGroup = isGroup
                                            )
                                        )
                                    }
                                }
                                .testTag("chat_header_avatar")
                        ) {
                            UserAvatar(
                                name = title,
                                photoUrl = headerPhotoUrl,
                                size = 40.dp,
                                isGroup = isGroup,
                                statusRing = hasPeerStatus,
                                statusRingBlue = hasPeerStatus,
                                online = !isGroup && peerProfile?.online == true
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            ChatHeaderSubtitle(
                                isGroup = isGroup,
                                recordingMember = recordingMember,
                                typingMember = typingMember,
                                peerLocation = peerLocation,
                                defaultSubtitle = defaultSubtitle
                            )
                        }
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            val targets = members.map { it.uid }.ifEmpty {
                                listOfNotNull(chatRef?.peerUid?.takeIf { it.isNotBlank() })
                            }
                            onStartCall("VIDEO", targets)
                        },
                        modifier = Modifier.testTag("chat_video_call_button")
                    ) {
                        Icon(Icons.Filled.Videocam, contentDescription = "Video call")
                    }
                    IconButton(
                        onClick = {
                            val targets = members.map { it.uid }.ifEmpty {
                                listOfNotNull(chatRef?.peerUid?.takeIf { it.isNotBlank() })
                            }
                            onStartCall("VOICE", targets)
                        },
                        modifier = Modifier.testTag("chat_voice_call_button")
                    ) {
                        Icon(Icons.Filled.Call, contentDescription = "Voice call")
                    }
                    IconButton(
                        onClick = { showInfoSheet = true },
                        modifier = Modifier.testTag("chat_info_button")
                    ) {
                        Icon(Icons.Filled.Info, contentDescription = "Chat info")
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
        ) {
            // WhatsApp-style dark doodle wallpaper (direct bundled drawable — no Coil overhead)
            Image(
                painter = painterResource(R.drawable.img_chat_wallpaper_1798635266006),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .alpha(if (darkTheme) 0.72f else 0.12f)
            )

            Column(modifier = Modifier.fillMaxSize()) {
                when (messagesState) {
                    is UiState.Loading -> {
                        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                        }
                    }
                    is UiState.Error -> {
                        Box(Modifier.weight(1f).fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                            Text(messagesState.message, color = MaterialTheme.colorScheme.error)
                        }
                    }
                    is UiState.Success -> {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            item {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 10.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    E2eeBannerPill(
                                        text = "Messages are AES-256-GCM end-to-end encrypted"
                                    )
                                }
                            }

                            items(
                                items = messagesState.data,
                                key = { it.message.id },
                                contentType = { it.message.messageType }
                            ) { dec ->
                                if (dec.message.messageType == "SYSTEM") {
                                    SystemMessagePill(text = dec.plainText)
                                } else {
                                    val effectiveBytes = dec.mediaBytes ?: resolvedMediaMap[dec.message.id]
                                    val effectiveDec = if (dec.mediaBytes == null && effectiveBytes != null) {
                                        dec.copy(mediaBytes = effectiveBytes)
                                    } else dec
                                    val isMediaLoading = loadingMediaIds[dec.message.id] == true
                                    val isMediaFailed = failedMediaIds[dec.message.id] == true
                                    LaunchedEffect(dec.message.id, dec.message.mediaChunkCount, dec.message.deletedForAll) {
                                        if (!dec.message.deletedForAll &&
                                            dec.mediaBytes == null &&
                                            dec.message.mediaChunkCount > 0L &&
                                            !resolvedMediaMap.containsKey(dec.message.id) &&
                                            loadingMediaIds[dec.message.id] != true
                                        ) {
                                            loadingMediaIds[dec.message.id] = true
                                            failedMediaIds[dec.message.id] = false
                                            val loaded = onLoadMessageMedia(dec.message)
                                            if (loaded != null && loaded.isNotEmpty()) {
                                                resolvedMediaMap[dec.message.id] = loaded
                                            } else {
                                                failedMediaIds[dec.message.id] = true
                                            }
                                            loadingMediaIds[dec.message.id] = false
                                        }
                                    }
                                    MessageBubble(
                                        decrypted = effectiveDec,
                                        isMine = dec.message.senderId == currentUserId,
                                        showSenderName = isGroup && dec.message.senderId != currentUserId,
                                        isVoicePlaying = currentlyPlayingVoiceId == dec.message.id,
                                        isMediaLoading = isMediaLoading,
                                        isMediaFailed = isMediaFailed,
                                        onVoicePlayRequest = { currentlyPlayingVoiceId = dec.message.id },
                                        onVoicePlaybackEnded = {
                                            if (currentlyPlayingVoiceId == dec.message.id) {
                                                currentlyPlayingVoiceId = null
                                            }
                                        },
                                        onOpenMedia = {
                                            val bytes = effectiveDec.mediaBytes
                                            if (bytes != null && !dec.message.deletedForAll) {
                                                currentlyPlayingVoiceId = null
                                                mediaViewerTarget = effectiveDec
                                            } else if (dec.message.mediaChunkCount > 0L && !dec.message.deletedForAll && loadingMediaIds[dec.message.id] != true) {
                                                scope.launch {
                                                    loadingMediaIds[dec.message.id] = true
                                                    failedMediaIds[dec.message.id] = false
                                                    val loaded = onLoadMessageMedia(dec.message)
                                                    if (loaded != null && loaded.isNotEmpty()) {
                                                        resolvedMediaMap[dec.message.id] = loaded
                                                        mediaViewerTarget = dec.copy(mediaBytes = loaded)
                                                    } else {
                                                        failedMediaIds[dec.message.id] = true
                                                    }
                                                    loadingMediaIds[dec.message.id] = false
                                                }
                                            }
                                        },
                                        onOpenViewOnce = {
                                            if (!dec.message.deletedForAll && dec.message.viewOnce && dec.message.senderId != currentUserId) {
                                                currentlyPlayingVoiceId = null
                                                viewOnceViewerTarget = effectiveDec
                                            }
                                        },
                                        onQuickToggleReaction = { emoji ->
                                            val next = if (dec.message.reaction == emoji) "" else emoji
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onReact(dec.message.id, next)
                                        },
                                        onTapReactionBadge = {
                                            if (!(dec.message.viewOnce && !dec.message.deletedForAll && dec.message.senderId != currentUserId) && !dec.message.deletedForAll) {
                                                showExtendedEmojis = false
                                                actionTarget = dec
                                            }
                                        },
                                        onLongPress = {
                                            if (!(dec.message.viewOnce && !dec.message.deletedForAll && dec.message.senderId != currentUserId) && !dec.message.deletedForAll) {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                showExtendedEmojis = false
                                                actionTarget = dec
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                // Live incoming presence bubble (recording audio / typing)
                AnimatedVisibility(visible = recordingMember != null || typingMember != null) {
                    val activeMember = recordingMember ?: typingMember
                    val isRec = recordingMember != null
                    if (activeMember != null) {
                        LivePresenceBubble(
                            memberName = activeMember.displayName,
                            isRecording = isRec,
                            showSenderName = isGroup
                        )
                    }
                }

                // Reply preview strip
                AnimatedVisibility(visible = replyTarget != null) {
                    replyTarget?.let { rep ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(3.dp)
                                        .height(34.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(MaterialTheme.colorScheme.primary)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = rep.message.senderName,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = rep.plainText,
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(onClick = { replyTarget = null }) {
                                    Icon(Icons.Filled.Close, contentDescription = "Cancel reply")
                                }
                            }
                        }
                    }
                }

                // View-once mode indicator strip
                AnimatedVisibility(visible = viewOnceMode) {
                    Surface(
                        color = LockAmber.copy(alpha = 0.18f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                            .testTag("view_once_active_banner")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Filled.LooksOne,
                                contentDescription = null,
                                tint = LockAmber,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "View once ON • Deletes right after seen",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onBackground,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { viewOnceMode = false }
                            ) {
                                Icon(Icons.Filled.Close, contentDescription = "Turn off view once", tint = LockAmber)
                            }
                        }
                    }
                }

                // Bottom Composer Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.navigationBars)
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(28.dp),
                        tonalElevation = 2.dp,
                        modifier = Modifier.weight(1f)
                    ) {
                        if (isRecordingVoice) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
                                    .testTag("voice_recording_bar"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                LiveRecordingIndicatorDot()
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = formatDuration(recordingSeconds),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = CallRed,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                LiveVoiceWaveform(
                                    amplitudes = liveAmplitudes,
                                    barColor = if (viewOnceMode) LockAmber else MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                IconButton(
                                    onClick = {
                                        isRecordingVoice = false
                                        recordingSeconds = 0L
                                        liveAmplitudes.clear()
                                        voiceRecorder.cancel()
                                    },
                                    modifier = Modifier.testTag("discard_voice_note_button")
                                ) {
                                    Icon(
                                        Icons.Filled.Delete,
                                        contentDescription = "Discard voice note",
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedTextField(
                                    value = draft,
                                    onValueChange = { draft = it },
                                    placeholder = {
                                        Text(if (viewOnceMode) "1× View-once message..." else "Encrypted message...")
                                    },
                                    maxLines = 4,
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = Color.Transparent,
                                        unfocusedBorderColor = Color.Transparent,
                                        focusedContainerColor = Color.Transparent,
                                        unfocusedContainerColor = Color.Transparent
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("message_input")
                                )
                                IconButton(
                                    onClick = { viewOnceMode = !viewOnceMode },
                                    modifier = Modifier.testTag("view_once_toggle_button")
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(30.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (viewOnceMode) LockAmber.copy(alpha = 0.25f)
                                                else Color.Transparent
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            Icons.Filled.LooksOne,
                                            contentDescription = if (viewOnceMode) "Disable view once" else "Enable view once (delete after seen)",
                                            tint = if (viewOnceMode) LockAmber else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { showAttachSheet = true },
                                    modifier = Modifier.testTag("pick_photo_button")
                                ) {
                                    Icon(
                                        Icons.Filled.AttachFile,
                                        contentDescription = "Attach photo or short video",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    Surface(
                        color = if (viewOnceMode && (draft.isNotBlank() || isRecordingVoice)) LockAmber else MaterialTheme.colorScheme.primary,
                        shape = CircleShape,
                        modifier = Modifier
                            .size(50.dp)
                            .clickable {
                                when {
                                    isRecordingVoice -> stopAndSendVoiceRecording()
                                    draft.isNotBlank() -> {
                                        onSendMessage(
                                            draft,
                                            "TEXT",
                                            null,
                                            0L,
                                            replyTarget?.message?.id.orEmpty(),
                                            replyTarget?.plainText.orEmpty(),
                                            viewOnceMode
                                        )
                                        draft = ""
                                        replyTarget = null
                                    }
                                    else -> {
                                        val granted = ContextCompat.checkSelfPermission(
                                            context, Manifest.permission.RECORD_AUDIO
                                        ) == PackageManager.PERMISSION_GRANTED
                                        if (granted) {
                                            startVoiceRecording()
                                        } else {
                                            audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                        }
                                    }
                                }
                            }
                            .testTag("send_or_mic_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = when {
                                    isRecordingVoice || draft.isNotBlank() -> Icons.AutoMirrored.Filled.Send
                                    else -> Icons.Filled.Mic
                                },
                                contentDescription = when {
                                    isRecordingVoice -> "Stop and send encrypted voice note"
                                    draft.isNotBlank() -> "Send"
                                    else -> "Record voice note"
                                },
                                tint = MaterialTheme.colorScheme.onPrimary
                            )
                        }
                    }
                }
            }
        }
    }

    // Message Long-press Actions Sheet with WhatsApp-style Emoji Reaction Bar & Picker
    actionTarget?.let { target ->
        val currentReaction = target.message.reaction
        val toggleReaction: (String) -> Unit = { emoji ->
            val next = if (currentReaction == emoji) "" else emoji
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onReact(target.message.id, next)
            showExtendedEmojis = false
            actionTarget = null
        }

        ModalBottomSheet(
            onDismissRequest = {
                showExtendedEmojis = false
                actionTarget = null
            },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 28.dp)
            ) {
                // Floating pill quick-reaction bar (WhatsApp-style)
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(32.dp),
                    tonalElevation = 4.dp,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.16f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("quick_reaction_bar")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        QuickReactions.forEach { emoji ->
                            val isSelected = currentReaction == emoji
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
                                        else Color.Transparent
                                    )
                                    .then(
                                        if (isSelected) Modifier.border(1.5.dp, MaterialTheme.colorScheme.primary, CircleShape)
                                        else Modifier
                                    )
                                    .clickable { toggleReaction(emoji) }
                                    .testTag("react_emoji_$emoji"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = emoji,
                                    style = MaterialTheme.typography.titleLarge
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(
                                    if (showExtendedEmojis) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                                    else MaterialTheme.colorScheme.surface.copy(alpha = 0.7f)
                                )
                                .clickable { showExtendedEmojis = !showExtendedEmojis }
                                .testTag("expand_reactions_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (showExtendedEmojis) Icons.Filled.Close else Icons.Filled.Add,
                                contentDescription = if (showExtendedEmojis) "Hide more emojis" else "More emoji reactions",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }

                // Expandable emoji grid
                AnimatedVisibility(visible = showExtendedEmojis) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp)
                            .testTag("extended_reaction_grid"),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ExtendedReactions.chunked(6).forEach { rowEmojis ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly
                            ) {
                                rowEmojis.forEach { emoji ->
                                    val isSelected = currentReaction == emoji
                                    Box(
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .size(48.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
                                                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                                            )
                                            .then(
                                                if (isSelected) Modifier.border(1.5.dp, MaterialTheme.colorScheme.primary, CircleShape)
                                                else Modifier
                                            )
                                            .clickable { toggleReaction(emoji) }
                                            .testTag("react_emoji_$emoji"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = emoji,
                                            style = MaterialTheme.typography.titleLarge
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (currentReaction.isNotBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    TextButton(
                        onClick = { toggleReaction(currentReaction) },
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .testTag("remove_reaction_button")
                    ) {
                        Text(
                            text = "Tap to remove reaction $currentReaction",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                SheetActionRow(Icons.AutoMirrored.Filled.Reply, "Reply") {
                    replyTarget = target
                    showExtendedEmojis = false
                    actionTarget = null
                }
                SheetActionRow(
                    Icons.Filled.Star,
                    if (target.message.starred) "Unstar message" else "Star message"
                ) {
                    onToggleStar(target.message.id, !target.message.starred)
                    actionTarget = null
                }
                if (target.message.senderId == currentUserId && !target.message.deletedForAll) {
                    SheetActionRow(Icons.Filled.Edit, "Edit message") {
                        editTarget = target
                        editText = target.plainText
                        actionTarget = null
                    }
                    SheetActionRow(Icons.Filled.Delete, "Delete for everyone", isDestructive = true) {
                        onDeleteMessage(target.message.id)
                        actionTarget = null
                    }
                }
            }
        }
    }

    // Edit message dialog
    editTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { editTarget = null },
            title = { Text("Edit encrypted message") },
            text = {
                OutlinedTextField(
                    value = editText,
                    onValueChange = { editText = it },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (editText.isNotBlank()) onEditMessage(target.message.id, editText)
                        editTarget = null
                    }
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { editTarget = null }) { Text("Cancel") }
            }
        )
    }

    // Chat Info & Unlimited Members Sheet
    if (showInfoSheet) {
        ModalBottomSheet(
            onDismissRequest = { showInfoSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 32.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val hasInfoPeerStatus = !isGroup && peerStatuses.isNotEmpty()
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable(
                                onClickLabel = if (hasInfoPeerStatus) "View status" else "View profile photo"
                            ) {
                                if (hasInfoPeerStatus) {
                                    openPeerStatuses()
                                } else {
                                    onViewProfilePhoto(
                                        ProfilePhotoPreview(
                                            name = title,
                                            photoUrl = headerPhotoUrl,
                                            uid = if (!isGroup) chatRef?.peerUid.orEmpty() else "",
                                            subtitle = if (isGroup) "${members.size} members" else peerLocation,
                                            isGroup = isGroup
                                        )
                                    )
                                }
                            }
                            .testTag("chat_info_avatar")
                    ) {
                        UserAvatar(
                            name = title,
                            photoUrl = headerPhotoUrl,
                            size = 56.dp,
                            isGroup = isGroup,
                            statusRing = hasInfoPeerStatus,
                            statusRingBlue = hasInfoPeerStatus,
                            online = !isGroup && peerProfile?.online == true
                        )
                    }
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(title, style = MaterialTheme.typography.titleLarge)
                        if (!isGroup && !peerProfile?.username.isNullOrBlank()) {
                            Text(
                                text = "@${peerProfile!!.username}",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Text(
                            text = if (isGroup) {
                                "${members.size} members • Unlimited capacity"
                            } else {
                                peerProfile?.about?.takeIf { it.isNotBlank() } ?: "Direct encrypted chat"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Surface(
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Lock, contentDescription = null, tint = LockAmber, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "E2EE Safety Number",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = chatRoom?.safetyNumber?.ifBlank { "Verifying keys..." } ?: "Verifying keys...",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SheetChipAction(
                        icon = Icons.Filled.PushPin,
                        label = if (chatRef?.pinned == true) "Unpin" else "Pin",
                        modifier = Modifier.weight(1f)
                    ) { onTogglePin(!(chatRef?.pinned ?: false)) }
                    SheetChipAction(
                        icon = if (chatRef?.muted == true) Icons.Filled.NotificationsActive else Icons.Filled.NotificationsOff,
                        label = if (chatRef?.muted == true) "Unmute" else "Mute",
                        modifier = Modifier.weight(1f)
                    ) { onToggleMute(!(chatRef?.muted ?: false)) }
                    if (isGroup) {
                        SheetChipAction(
                            icon = Icons.Filled.PersonAdd,
                            label = "Add",
                            modifier = Modifier.weight(1f)
                        ) { showAddMemberDialog = true }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                val hasLocPerm = DeviceLocationHelper.hasLocationPermission(context)
                val isGpsOn = DeviceLocationHelper.isDeviceLocationEnabled(context)
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            if (!hasLocPerm) {
                                locationPermissionLauncher.launch(
                                    arrayOf(
                                        Manifest.permission.ACCESS_FINE_LOCATION,
                                        Manifest.permission.ACCESS_COARSE_LOCATION
                                    )
                                )
                            } else {
                                refreshAndSyncLocation(true)
                            }
                        }
                        .testTag("chat_info_share_location")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (hasLocPerm && isGpsOn) Icons.Filled.LocationOn else Icons.Filled.LocationOff,
                            contentDescription = "Share my live location",
                            tint = if (hasLocPerm && isGpsOn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "My live location",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = myLocationStatusText.ifBlank {
                                    if (!hasLocPerm) "Tap to allow location access"
                                    else if (!isGpsOn) "Turn ON mobile location (GPS) to share"
                                    else "Tap to refresh your current area"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (isRefreshingLocation) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Members (${members.size})",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(8.dp))
                members.take(12).forEach { member ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable {
                                    onViewProfilePhoto(
                                        ProfilePhotoPreview(
                                            name = member.displayName,
                                            photoUrl = member.photoUrl,
                                            uid = member.uid,
                                            subtitle = member.locationLabel
                                        )
                                    )
                                }
                        ) {
                            UserAvatar(name = member.displayName, photoUrl = member.photoUrl, size = 38.dp)
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(member.displayName, style = MaterialTheme.typography.bodyMedium)
                            val memberSub = when {
                                member.recording -> "recording audio..."
                                member.typing -> "typing..."
                                member.locationLabel.isNotBlank() -> member.locationLabel
                                else -> ""
                            }
                            if (memberSub.isNotBlank()) {
                                Text(
                                    text = memberSub,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = when {
                                        member.recording -> CallRed
                                        member.typing -> MaterialTheme.colorScheme.primary
                                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        if (member.role == "ADMIN") {
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = "Admin",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            showInfoSheet = false
                            showDeleteChatConfirm = true
                        }
                        .padding(horizontal = 8.dp, vertical = 14.dp)
                        .testTag("chat_info_delete_chat"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.Delete,
                        contentDescription = "Delete chat",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = "Delete chat",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }

    if (showDeleteChatConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteChatConfirm = false },
            title = { Text("Delete chat?") },
            text = {
                val targetName = chatRef?.title ?: chatRoom?.title ?: "this chat"
                Text(
                    "Remove \"$targetName\" from your chats list? This deletes your chat shortcut without deleting messages for other participants."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteChatConfirm = false
                        onDeleteChat()
                    },
                    modifier = Modifier.testTag("chat_room_confirm_delete_button")
                ) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteChatConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showAddMemberDialog) {
        var memberHandle by remember { mutableStateOf("") }
        val existingIds = remember(members) { members.map { it.uid }.toSet() }
        AlertDialog(
            onDismissRequest = {
                onClearUsernameSearch()
                showAddMemberDialog = false
            },
            title = { Text("Add member by @username") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = memberHandle,
                        onValueChange = { raw ->
                            memberHandle = raw.lowercase().filter { it.isLetterOrDigit() || it == '_' || it == '@' }.take(25)
                        },
                        label = { Text("Username") },
                        prefix = { Text("@", fontWeight = FontWeight.Bold) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("add_member_username_input")
                    )
                    TextButton(
                        onClick = { onSearchUsername(memberHandle) },
                        enabled = !isSearchingUser && memberHandle.trim().removePrefix("@").length >= 3,
                        modifier = Modifier
                            .align(Alignment.End)
                            .testTag("add_member_search_button")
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
                    searchedUser?.let { user ->
                        val alreadyInGroup = user.uid in existingIds
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = !alreadyInGroup) {
                                        onAddMember(user)
                                        onClearUsernameSearch()
                                        showAddMemberDialog = false
                                    }
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                UserAvatar(name = user.displayName, photoUrl = user.photoUrl, size = 40.dp)
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(user.displayName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                    Text("@${user.username}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                }
                                Text(
                                    text = if (alreadyInGroup) "Joined" else "Add",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (alreadyInGroup) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onClearUsernameSearch()
                        showAddMemberDialog = false
                    }
                ) { Text("Close") }
            }
        )
    }

    // One-time View-Once Viewer Dialog — auto-deletes from Firestore on close
    viewOnceViewerTarget?.let { target ->
        val mediaBitmap by androidx.compose.runtime.produceState<androidx.compose.ui.graphics.ImageBitmap?>(
            initialValue = null,
            key1 = target.message.id,
            key2 = target.mediaBytes
        ) {
            val bytes = target.mediaBytes ?: return@produceState
            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                decodeFullQualityBitmapSafe(bytes)?.asImageBitmap()
            }
        }
        val dismissAndDelete: () -> Unit = {
            val id = target.message.id
            if (currentlyPlayingVoiceId == "vo_$id") {
                currentlyPlayingVoiceId = null
            }
            viewOnceViewerTarget = null
            onConsumeViewOnce(id)
        }
        AlertDialog(
            onDismissRequest = dismissAndDelete,
            properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
            icon = { Icon(Icons.Filled.LooksOne, contentDescription = null, tint = LockAmber) },
            title = { Text("View-Once Message") },
            text = {
                val dialogView = LocalView.current
                DisposableEffect(dialogView) {
                    val dialogWindow = (dialogView.parent as? DialogWindowProvider)?.window
                    dialogWindow?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    onDispose { }
                }
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(
                        color = LockAmber.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Closing this will permanently delete it. Screenshots & screen recording are blocked.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                    if (target.message.messageType == "VOICE" && target.mediaBytes != null) {
                        VoiceNotePlayerBubble(
                            messageId = "vo_${target.message.id}",
                            mediaBytes = target.mediaBytes,
                            durationSec = target.message.voiceDurationSec,
                            isActive = currentlyPlayingVoiceId == "vo_${target.message.id}",
                            isMine = false,
                            onRequestPlay = { currentlyPlayingVoiceId = "vo_${target.message.id}" },
                            onPlaybackEnded = {
                                if (currentlyPlayingVoiceId == "vo_${target.message.id}") {
                                    currentlyPlayingVoiceId = null
                                }
                            }
                        )
                    } else if (target.message.messageType == "VIDEO" && target.mediaBytes != null) {
                        EncryptedVideoPlayerSurface(
                            videoBytes = target.mediaBytes,
                            cacheKey = "vo_${target.message.id}",
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(260.dp)
                                .clip(RoundedCornerShape(12.dp))
                        )
                    } else if (mediaBitmap != null) {
                        val viewOnceBmp = mediaBitmap!!
                        Image(
                            bitmap = viewOnceBmp,
                            contentDescription = "View once photo",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(240.dp)
                                .clip(RoundedCornerShape(12.dp))
                        )
                    }
                    Text(
                        text = target.plainText,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = dismissAndDelete,
                    modifier = Modifier.testTag("close_and_delete_view_once_button")
                ) {
                    Text("Close & Delete", color = LockAmber, fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    // Zero-permission Attachment Picker Sheet (Photo or Short Video Clip)
    if (showAttachSheet) {
        ModalBottomSheet(
            onDismissRequest = { showAttachSheet = false },
            sheetState = rememberModalBottomSheetState()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "Share encrypted media",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
                SheetActionRow(Icons.Filled.PhotoLibrary, "Photo (Original full quality)") {
                    showAttachSheet = false
                    photoPicker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                }
                SheetActionRow(Icons.Filled.VideoLibrary, "Video (Original quality, up to ${formatByteSize(MAX_VIDEO_BYTES.toLong())})") {
                    showAttachSheet = false
                    videoPicker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                    )
                }
            }
        }
    }

    // Media preview & caption composer before encrypting and sending
    pendingMediaDraft?.let { mediaDraft ->
        MediaCaptionPreviewDialog(
            draft = mediaDraft,
            initialCaption = draft,
            initialViewOnce = viewOnceMode,
            onDismiss = { pendingMediaDraft = null },
            onSend = { caption, sendViewOnce ->
                val defaultLabel = if (mediaDraft.messageType == "VIDEO") {
                    "Video (${formatDuration(mediaDraft.durationSec)})"
                } else {
                    "Photo"
                }
                onSendMessage(
                    caption.trim().ifBlank { defaultLabel },
                    mediaDraft.messageType,
                    mediaDraft.bytes,
                    mediaDraft.durationSec,
                    replyTarget?.message?.id.orEmpty(),
                    replyTarget?.plainText.orEmpty(),
                    sendViewOnce
                )
                pendingMediaDraft = null
                draft = ""
                replyTarget = null
            }
        )
    }

    // Full-screen zoomable Photo Viewer / Encrypted Video Player
    mediaViewerTarget?.let { target ->
        val bytes = target.mediaBytes
        if (bytes != null) {
            if (target.message.messageType == "VIDEO") {
                EncryptedVideoPlayerDialog(
                    videoBytes = bytes,
                    cacheKey = target.message.id,
                    caption = target.plainText,
                    senderName = target.message.senderName,
                    blockScreenshots = target.message.viewOnce,
                    onDismiss = { mediaViewerTarget = null }
                )
            } else {
                EncryptedPhotoViewerDialog(
                    photoBytes = bytes,
                    caption = target.plainText,
                    senderName = target.message.senderName,
                    blockScreenshots = target.message.viewOnce,
                    onDismiss = { mediaViewerTarget = null }
                )
            }
        } else {
            mediaViewerTarget = null
        }
    }

    // Status Viewer launched by tapping a peer's blue-ringed DP
    val currentViewingStatus = viewingStatusQueue.getOrNull(viewingStatusIndex)
    if (currentViewingStatus != null) {
        StatusViewerDialog(
            status = currentViewingStatus,
            isMine = currentViewingStatus.authorUid == currentUserId,
            paused = false,
            onLoadStatusImage = onLoadStatusImage,
            onOpenViewers = {},
            onDismiss = {
                viewingStatusQueue = emptyList()
                viewingStatusIndex = 0
            },
            onDelete = {
                onDeleteStatus(currentViewingStatus.id)
                val updated = viewingStatusQueue.filterNot { it.id == currentViewingStatus.id }
                if (updated.isEmpty()) {
                    viewingStatusQueue = emptyList()
                    viewingStatusIndex = 0
                } else {
                    viewingStatusQueue = updated
                    viewingStatusIndex = viewingStatusIndex.coerceAtMost(updated.lastIndex)
                }
            },
            onFetchLatestProfile = onFetchLatestProfile,
            onFinished = {
                val nextIndex = viewingStatusIndex + 1
                if (nextIndex < viewingStatusQueue.size) {
                    viewingStatusIndex = nextIndex
                    onMarkStatusViewed(viewingStatusQueue[nextIndex].id)
                } else {
                    viewingStatusQueue = emptyList()
                    viewingStatusIndex = 0
                }
            }
        )
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
private fun SystemMessagePill(text: String) {
    val isScreenshotAlert = text.contains("screenshot", ignoreCase = true)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            color = if (isScreenshotAlert) LockAmber.copy(alpha = 0.22f)
            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f),
            shape = RoundedCornerShape(16.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isScreenshotAlert) {
                    Icon(
                        imageVector = Icons.Filled.Screenshot,
                        contentDescription = "Screenshot alert",
                        tint = LockAmber,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Text(
                    text = text,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isScreenshotAlert) MaterialTheme.colorScheme.onBackground
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = if (isScreenshotAlert) FontWeight.SemiBold else FontWeight.Normal
                )
            }
        }
    }
}

private val MessageBubbleImageCache = android.util.LruCache<String, androidx.compose.ui.graphics.ImageBitmap>(30)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageBubble(
    decrypted: DecryptedMessage,
    isMine: Boolean,
    showSenderName: Boolean,
    isVoicePlaying: Boolean,
    isMediaLoading: Boolean = false,
    isMediaFailed: Boolean = false,
    onVoicePlayRequest: () -> Unit,
    onVoicePlaybackEnded: () -> Unit,
    onOpenMedia: () -> Unit,
    onOpenViewOnce: () -> Unit,
    onQuickToggleReaction: (String) -> Unit,
    onTapReactionBadge: () -> Unit,
    onLongPress: () -> Unit
) {
    val msg = decrypted.message
    val isLockedViewOnceForReceiver = msg.viewOnce && !msg.deletedForAll && !isMine
    val canDoubleTapHeart = !isLockedViewOnceForReceiver && !msg.deletedForAll && msg.messageType == "TEXT"
    val bubbleColor = when {
        isMine -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    val bubbleShape = if (isMine) {
        RoundedCornerShape(topStart = 16.dp, topEnd = 4.dp, bottomStart = 16.dp, bottomEnd = 16.dp)
    } else {
        RoundedCornerShape(topStart = 4.dp, topEnd = 16.dp, bottomStart = 16.dp, bottomEnd = 16.dp)
    }

    val imageCacheKey = if (msg.messageType == "IMAGE" && decrypted.mediaBytes != null) {
        "${msg.id}_${decrypted.mediaBytes.size}"
    } else ""
    val mediaBitmap by androidx.compose.runtime.produceState<androidx.compose.ui.graphics.ImageBitmap?>(
        initialValue = if (imageCacheKey.isNotEmpty()) MessageBubbleImageCache.get(imageCacheKey) else null,
        key1 = imageCacheKey
    ) {
        if (imageCacheKey.isEmpty()) {
            value = null
            return@produceState
        }
        MessageBubbleImageCache.get(imageCacheKey)?.let {
            value = it
            return@produceState
        }
        val bytes = decrypted.mediaBytes ?: return@produceState
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            decodePreviewBitmapSafe(bytes, maxDim = 960)?.asImageBitmap()
                ?.also { MessageBubbleImageCache.put(imageCacheKey, it) }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = if (msg.reaction.isNotBlank()) 6.dp else 0.dp),
        horizontalAlignment = if (isMine) Alignment.End else Alignment.Start
    ) {
        Box(contentAlignment = if (isMine) Alignment.BottomEnd else Alignment.BottomStart) {
            Surface(
                color = bubbleColor,
                shape = bubbleShape,
                tonalElevation = 1.dp,
                modifier = Modifier
                    .padding(bottom = if (msg.reaction.isNotBlank()) 12.dp else 0.dp)
                    .widthIn(min = 92.dp, max = 300.dp)
                    .combinedClickable(
                        onClick = { if (isLockedViewOnceForReceiver) onOpenViewOnce() },
                        onDoubleClick = if (canDoubleTapHeart) {
                            { onQuickToggleReaction("❤️") }
                        } else null,
                        onLongClick = onLongPress
                    )
                    .testTag("message_bubble_${msg.id}")
            ) {
                Column(modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp)) {
                    if (showSenderName) {
                        Text(
                            text = msg.senderName,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                    }

                    if (isLockedViewOnceForReceiver) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(vertical = 4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(LockAmber.copy(alpha = 0.25f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Filled.LooksOne,
                                    contentDescription = "View once message",
                                    tint = LockAmber,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = when (msg.messageType) {
                                        "IMAGE" -> "View-once photo"
                                        "VIDEO" -> "View-once video clip"
                                        "VOICE" -> "View-once voice note"
                                        else -> "View-once message"
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Tap to view • Deletes after seen",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = LockAmber
                                )
                            }
                        }
                    } else if (msg.deletedForAll && msg.viewedOnce) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(vertical = 2.dp)
                        ) {
                            Icon(
                                Icons.Filled.VisibilityOff,
                                contentDescription = "Viewed and deleted",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Viewed • Auto-deleted",
                                style = MaterialTheme.typography.bodyMedium,
                                fontStyle = FontStyle.Italic,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        if (msg.viewOnce && isMine && !msg.deletedForAll) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(bottom = 3.dp)
                            ) {
                                Icon(
                                    Icons.Filled.LooksOne,
                                    contentDescription = "Sent view once",
                                    tint = LockAmber,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "View once • Auto-deletes when seen",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = LockAmber,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        if (decrypted.replyPlainText.isNotBlank()) {
                            Surface(
                                color = MaterialTheme.colorScheme.background.copy(alpha = 0.25f),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 5.dp)
                            ) {
                                Row(modifier = Modifier.padding(6.dp)) {
                                    Box(
                                        modifier = Modifier
                                            .width(3.dp)
                                            .height(24.dp)
                                            .background(MaterialTheme.colorScheme.primary)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = decrypted.replyPlainText,
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        if (msg.messageType == "VIDEO" && !msg.deletedForAll) {
                            Box {
                                EncryptedVideoBubbleThumbnail(
                                    messageId = msg.id,
                                    videoBytes = decrypted.mediaBytes,
                                    durationSec = msg.voiceDurationSec,
                                    onClick = onOpenMedia,
                                    isLoading = decrypted.mediaBytes == null && msg.mediaChunkCount > 0L && (isMediaLoading || !isMediaFailed),
                                    isFailed = decrypted.mediaBytes == null && msg.mediaChunkCount > 0L && isMediaFailed,
                                    modifier = Modifier
                                        .widthIn(min = 210.dp, max = 268.dp)
                                        .padding(bottom = 4.dp)
                                )
                            }
                        } else if (msg.messageType == "IMAGE" && !msg.deletedForAll && decrypted.mediaBytes == null && msg.mediaChunkCount > 0L) {
                            Box(
                                modifier = Modifier
                                    .widthIn(min = 210.dp, max = 268.dp)
                                    .height(180.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0xFF102027))
                                    .clickable(onClick = onOpenMedia),
                                contentAlignment = Alignment.Center
                            ) {
                                Surface(
                                    color = Color.Black.copy(alpha = 0.55f),
                                    shape = CircleShape,
                                    modifier = Modifier.size(56.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        if (isMediaFailed) {
                                            Icon(
                                                imageVector = Icons.Filled.Refresh,
                                                contentDescription = "Retry photo download",
                                                tint = Color.White,
                                                modifier = Modifier.size(28.dp)
                                            )
                                        } else {
                                            CircularProgressIndicator(
                                                color = Color.White,
                                                strokeWidth = 3.dp,
                                                modifier = Modifier.size(30.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        } else if (mediaBitmap != null) {
                            val bubbleBmp = mediaBitmap!!
                            Box(modifier = Modifier.padding(bottom = 4.dp)) {
                                Image(
                                    bitmap = bubbleBmp,
                                    contentDescription = "Encrypted photo",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(200.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable(onClick = onOpenMedia)
                                        .testTag("photo_bubble_${msg.id}")
                                )
                            }
                        }

                        if (msg.messageType == "VOICE" && !msg.deletedForAll) {
                            VoiceNotePlayerBubble(
                                messageId = msg.id,
                                mediaBytes = decrypted.mediaBytes,
                                durationSec = msg.voiceDurationSec,
                                isActive = isVoicePlaying,
                                isMine = isMine,
                                onRequestPlay = onVoicePlayRequest,
                                onPlaybackEnded = onVoicePlaybackEnded,
                                modifier = Modifier.widthIn(min = 215.dp, max = 268.dp)
                            )
                        } else {
                            val hideDefaultMediaLabel =
                                !msg.deletedForAll &&
                                    ((msg.messageType == "VIDEO" && decrypted.plainText.startsWith("Video (")) ||
                                        (msg.messageType == "IMAGE" && decrypted.plainText == "Photo"))
                            if (!hideDefaultMediaLabel) {
                                Text(
                                    text = decrypted.plainText,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontStyle = if (msg.deletedForAll) FontStyle.Italic else FontStyle.Normal,
                                    color = if (msg.deletedForAll) MaterialTheme.colorScheme.onSurfaceVariant
                                    else MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(2.dp))
                    Row(
                        modifier = Modifier.align(Alignment.End),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (msg.starred) {
                            Icon(
                                Icons.Filled.Star,
                                contentDescription = "Starred",
                                tint = LockAmber,
                                modifier = Modifier
                                    .size(12.dp)
                                    .padding(end = 2.dp)
                            )
                        }
                        if (msg.edited && !msg.deletedForAll) {
                            Text(
                                text = "edited ",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = formatMessageTime(msg.createdAt),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (isMine) {
                            Spacer(modifier = Modifier.width(4.dp))
                            MessageStatusTicks(
                                status = msg.status,
                                size = 15.dp,
                                modifier = Modifier.testTag("message_status_${msg.id}")
                            )
                        }
                    }
                }
            }
            if (msg.reaction.isNotBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(50),
                    tonalElevation = 3.dp,
                    shadowElevation = 2.dp,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.background),
                    modifier = Modifier
                        .padding(horizontal = 8.dp)
                        .minimumInteractiveComponentSize()
                        .clickable(onClick = onTapReactionBadge)
                        .testTag("message_reaction_badge_${msg.id}")
                ) {
                    Text(
                        text = msg.reaction,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SheetActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    isDestructive: Boolean = false,
    onClick: () -> Unit
) {
    val tint = if (isDestructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
        Spacer(modifier = Modifier.width(16.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge, color = tint)
    }
}

@Composable
private fun SheetChipAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
            .height(64.dp)
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.height(4.dp))
            Text(label, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun ChatHeaderSubtitle(
    isGroup: Boolean,
    recordingMember: ChatMember?,
    typingMember: ChatMember?,
    peerLocation: String,
    defaultSubtitle: String
) {
    when {
        recordingMember != null -> {
            val pulse = rememberInfiniteTransition(label = "rec_pulse")
            val micAlpha by pulse.animateFloat(
                initialValue = 1f,
                targetValue = 0.35f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 550),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "rec_mic_alpha"
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.testTag("chat_header_recording_status")
            ) {
                Icon(
                    imageVector = Icons.Filled.Mic,
                    contentDescription = null,
                    tint = CallRed,
                    modifier = Modifier
                        .size(13.dp)
                        .alpha(micAlpha)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = if (isGroup) "${recordingMember.displayName} is recording audio..." else "recording audio...",
                    style = MaterialTheme.typography.labelSmall,
                    color = CallRed,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        typingMember != null -> {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.testTag("chat_header_typing_status")
            ) {
                TypingDotsIndicator(dotColor = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = if (isGroup) "${typingMember.displayName} is typing..." else "typing...",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        peerLocation.isNotBlank() -> {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.testTag("chat_header_location_status")
            ) {
                Icon(
                    imageVector = Icons.Filled.LocationOn,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(13.dp)
                )
                Spacer(modifier = Modifier.width(3.dp))
                Text(
                    text = peerLocation,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        else -> {
            Text(
                text = defaultSubtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun TypingDotsIndicator(
    dotColor: Color,
    dotSizeDp: Int = 5
) {
    val transition = rememberInfiniteTransition(label = "typing_dots")
    val phase1 by transition.animateFloat(
        initialValue = 0.28f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 500, delayMillis = 0),
            repeatMode = RepeatMode.Reverse
        ),
        label = "dot1"
    )
    val phase2 by transition.animateFloat(
        initialValue = 0.28f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 500, delayMillis = 150),
            repeatMode = RepeatMode.Reverse
        ),
        label = "dot2"
    )
    val phase3 by transition.animateFloat(
        initialValue = 0.28f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 500, delayMillis = 300),
            repeatMode = RepeatMode.Reverse
        ),
        label = "dot3"
    )
    Row(
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        listOf(phase1, phase2, phase3).forEach { a ->
            Box(
                modifier = Modifier
                    .size(dotSizeDp.dp)
                    .alpha(a)
                    .clip(CircleShape)
                    .background(dotColor)
            )
        }
    }
}

@Composable
private fun LivePresenceBubble(
    memberName: String,
    isRecording: Boolean,
    showSenderName: Boolean
) {
    val pulse = rememberInfiniteTransition(label = "bubble_rec_pulse")
    val micAlpha by pulse.animateFloat(
        initialValue = 1f,
        targetValue = 0.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 550),
            repeatMode = RepeatMode.Reverse
        ),
        label = "bubble_mic_alpha"
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .testTag(if (isRecording) "live_recording_bubble" else "live_typing_bubble"),
        horizontalArrangement = Arrangement.Start
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            shape = RoundedCornerShape(
                topStart = 4.dp,
                topEnd = 16.dp,
                bottomEnd = 16.dp,
                bottomStart = 16.dp
            ),
            border = BorderStroke(
                1.dp,
                if (isRecording) CallRed.copy(alpha = 0.35f)
                else MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
            )
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isRecording) {
                    Icon(
                        imageVector = Icons.Filled.Mic,
                        contentDescription = null,
                        tint = CallRed,
                        modifier = Modifier
                            .size(16.dp)
                            .alpha(micAlpha)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (showSenderName) "$memberName is recording audio..." else "Recording voice note...",
                        style = MaterialTheme.typography.bodySmall,
                        color = CallRed,
                        fontWeight = FontWeight.Medium
                    )
                } else {
                    TypingDotsIndicator(dotColor = MaterialTheme.colorScheme.primary, dotSizeDp = 6)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (showSenderName) "$memberName is typing..." else "Typing...",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontStyle = FontStyle.Italic
                    )
                }
            }
        }
    }
}

