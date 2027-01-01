package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Hd
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.NetworkCell
import androidx.compose.material.icons.filled.PhoneInTalk
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.model.CallLog
import com.example.data.model.CallSignal
import com.example.data.webrtc.CallConnectionState
import com.example.data.webrtc.NetworkQuality
import com.example.data.webrtc.VideoQualityMode
import com.example.data.webrtc.WebRtcCallManager
import com.example.ui.components.UserAvatar
import com.example.ui.components.formatDuration
import com.example.ui.theme.CallGreen
import com.example.ui.theme.CallRed
import com.example.ui.theme.LockAmber
import kotlinx.coroutines.delay
import org.webrtc.EglBase
import org.webrtc.RendererCommon
import org.webrtc.SurfaceViewRenderer
import kotlin.math.roundToInt

@Composable
fun CallScreen(
    call: CallLog,
    currentUserId: String,
    signals: List<CallSignal>,
    onSendSignal: (signalType: String, payload: Map<String, Any>) -> Unit,
    onEndCall: (durationSeconds: Long) -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
    val isVideoCall = call.callType == "VIDEO"
    val isCaller = call.callerUid == currentUserId

    var isMuted by remember(call.id) { mutableStateOf(false) }
    var isSpeakerOn by remember(call.id) { mutableStateOf(isVideoCall) }
    var isCameraEnabled by remember(call.id) { mutableStateOf(isVideoCall) }
    var swapPipViews by remember(call.id) { mutableStateOf(false) }
    var showQualityMenu by remember(call.id) { mutableStateOf(false) }
    var controlsVisible by remember(call.id) { mutableStateOf(true) }
    var elapsedSec by remember(call.id) { mutableLongStateOf(0L) }

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var permissionsResolved by remember(call.id) {
        mutableStateOf(hasMicPermission && (!isVideoCall || hasCameraPermission))
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        hasCameraPermission = results[Manifest.permission.CAMERA] ?: hasCameraPermission
        hasMicPermission = results[Manifest.permission.RECORD_AUDIO] ?: hasMicPermission
        permissionsResolved = true
    }

    val callManager = remember(call.id) {
        WebRtcCallManager(
            context = context.applicationContext,
            isCaller = isCaller,
            isVideoCall = isVideoCall,
            onSendSignal = onSendSignal
        )
    }

    val connectionState by callManager.connectionState.collectAsStateWithLifecycle()
    val hasRemoteVideo by callManager.hasRemoteVideo.collectAsStateWithLifecycle()
    val remoteVideoEnabled by callManager.remoteVideoEnabled.collectAsStateWithLifecycle()
    val remoteAudioEnabled by callManager.remoteAudioEnabled.collectAsStateWithLifecycle()
    val hasLocalVideo by callManager.hasLocalVideo.collectAsStateWithLifecycle()
    val isFrontCamera by callManager.isFrontCamera.collectAsStateWithLifecycle()
    val qualityMode by callManager.qualityMode.collectAsStateWithLifecycle()
    val stats by callManager.stats.collectAsStateWithLifecycle()
    val rtcError by callManager.errorMessage.collectAsStateWithLifecycle()

    // Keep screen awake during active call
    DisposableEffect(view, call.id) {
        val oldKeep = view.keepScreenOn
        view.keepScreenOn = true
        onDispose {
            view.keepScreenOn = oldKeep
            callManager.dispose()
        }
    }

    BackHandler { onEndCall(elapsedSec) }

    // Request permissions immediately if missing
    LaunchedEffect(call.id) {
        val perms = buildList {
            if (!hasMicPermission) add(Manifest.permission.RECORD_AUDIO)
            if (isVideoCall && !hasCameraPermission) add(Manifest.permission.CAMERA)
        }
        if (perms.isNotEmpty()) {
            permissionLauncher.launch(perms.toTypedArray())
        } else {
            permissionsResolved = true
        }
    }

    // Start only after permission decision arrives so audio/video tracks are in the very first SDP offer/answer
    LaunchedEffect(call.id, permissionsResolved, hasMicPermission, hasCameraPermission) {
        if (!permissionsResolved) return@LaunchedEffect
        callManager.start(
            hasMicPermission = hasMicPermission,
            hasCameraPermission = hasCameraPermission,
            speakerOn = isSpeakerOn
        )
    }

    // Forward incoming WebRTC signals from Firestore
    LaunchedEffect(signals, currentUserId, connectionState) {
        callManager.handleIncomingSignals(signals, currentUserId)
    }

    // Ringing tone is handled by notification/banner outside active call so it never fights WebRTC AudioFocus.

    // Accurate connected call duration timer
    val isEffectivelyConnected =
        connectionState == CallConnectionState.CONNECTED || call.status == "CONNECTED"
    LaunchedEffect(call.id, isEffectivelyConnected) {
        if (isEffectivelyConnected) {
            while (true) {
                delay(1000L)
                elapsedSec += 1L
            }
        }
    }

    // Show controls whenever not connected, reconnecting, or waiting for remote video
    LaunchedEffect(connectionState, hasRemoteVideo) {
        if (connectionState != CallConnectionState.CONNECTED || (isVideoCall && !hasRemoteVideo)) {
            controlsVisible = true
        }
    }

    val pulse = rememberInfiniteTransition(label = "call_pulse").animateFloat(
        initialValue = 1f,
        targetValue = 1.16f,
        animationSpec = infiniteRepeatable(tween(950), RepeatMode.Reverse),
        label = "pulse_scale"
    )

    val showRemoteFullScreen = isVideoCall && hasRemoteVideo && remoteVideoEnabled && !swapPipViews
    val showLocalFullScreen = isVideoCall && isCameraEnabled && hasCameraPermission && hasLocalVideo &&
        (!hasRemoteVideo || !remoteVideoEnabled || swapPipViews)
    val showPip = isVideoCall && hasRemoteVideo && remoteVideoEnabled && isCameraEnabled && hasCameraPermission && hasLocalVideo

    val statusText = when {
        rtcError != null -> rtcError ?: "Connection issue"
        connectionState == CallConnectionState.RECONNECTING -> "Reconnecting..."
        connectionState == CallConnectionState.FAILED -> "Weak connection — retrying..."
        connectionState == CallConnectionState.CONNECTED -> formatDuration(elapsedSec)
        call.status == "CONNECTED" -> "Connecting HD..."
        isCaller -> "Ringing..."
        else -> "Connecting..."
    }

    val qualityColor = when (stats.quality) {
        NetworkQuality.EXCELLENT -> CallGreen
        NetworkQuality.GOOD -> Color(0xFF4ADE80)
        NetworkQuality.FAIR -> LockAmber
        NetworkQuality.POOR -> CallRed
        NetworkQuality.UNKNOWN -> Color(0xFF94A3B8)
    }

    val displayName = if (isCaller) call.chatTitle else call.callerName.ifBlank { call.chatTitle }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF0A1F24), Color(0xFF0B141A), Color(0xFF050A0D))
                )
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                if (isVideoCall && connectionState == CallConnectionState.CONNECTED) {
                    controlsVisible = !controlsVisible
                    if (!controlsVisible) showQualityMenu = false
                }
            }
    ) {
        val density = LocalDensity.current
        val pipWidth = 112.dp
        val pipHeight = 160.dp
        val maxOffsetX = with(density) { (maxWidth - pipWidth - 24.dp).toPx().coerceAtLeast(0f) }
        val maxOffsetY = with(density) { (maxHeight - pipHeight - 160.dp).toPx().coerceAtLeast(0f) }
        var pipOffsetX by remember(call.id) { mutableFloatStateOf(maxOffsetX) }
        var pipOffsetY by remember(call.id) { mutableFloatStateOf(with(density) { 108.dp.toPx() }) }

        // Full-screen WebRTC Video Renderer
        if (isVideoCall) {
            val eglContext = remember(callManager) { callManager.getEglBaseContextOrNull() }
            if (eglContext != null && showRemoteFullScreen) {
                androidx.compose.runtime.key("remote_full") {
                    WebRtcSurfaceView(
                        eglContext = eglContext,
                        isOverlay = false,
                        mirror = false,
                        onReady = { renderer ->
                            callManager.registerRenderer(renderer)
                            callManager.attachRemoteRenderer(renderer)
                        },
                        onRelease = { renderer -> callManager.releaseRenderer(renderer) },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            } else if (eglContext != null && showLocalFullScreen) {
                androidx.compose.runtime.key("local_full") {
                    WebRtcSurfaceView(
                        eglContext = eglContext,
                        isOverlay = false,
                        mirror = isFrontCamera,
                        onReady = { renderer ->
                            callManager.registerRenderer(renderer)
                            callManager.attachLocalRenderer(renderer)
                        },
                        onRelease = { renderer -> callManager.releaseRenderer(renderer) },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            if (showRemoteFullScreen || showLocalFullScreen) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color.Black.copy(alpha = 0.45f),
                                    Color.Transparent,
                                    Color.Transparent,
                                    Color.Black.copy(alpha = 0.55f)
                                )
                            )
                        )
                )
            }

            // Draggable PiP card when both remote and local streams are live
            if (showPip) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    shadowElevation = 10.dp,
                    color = Color.Black,
                    modifier = Modifier
                        .offset {
                            IntOffset(
                                pipOffsetX.coerceIn(0f, maxOffsetX).roundToInt(),
                                pipOffsetY.coerceIn(0f, maxOffsetY).roundToInt()
                            )
                        }
                        .padding(start = 12.dp, top = 12.dp)
                        .size(width = pipWidth, height = pipHeight)
                        .border(1.5.dp, Color.White.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                        .clip(RoundedCornerShape(16.dp))
                        .pointerInput(maxOffsetX, maxOffsetY) {
                            detectDragGestures { change, dragAmount ->
                                change.consume()
                                pipOffsetX = (pipOffsetX + dragAmount.x).coerceIn(0f, maxOffsetX)
                                pipOffsetY = (pipOffsetY + dragAmount.y).coerceIn(0f, maxOffsetY)
                            }
                        }
                        .clickable { swapPipViews = !swapPipViews }
                        .testTag("pip_preview_card")
                ) {
                    if (eglContext != null) {
                        if (swapPipViews) {
                            androidx.compose.runtime.key("remote_pip") {
                                WebRtcSurfaceView(
                                    eglContext = eglContext,
                                    isOverlay = true,
                                    mirror = false,
                                    onReady = { renderer ->
                                        callManager.registerRenderer(renderer)
                                        callManager.attachRemoteRenderer(renderer)
                                    },
                                    onRelease = { renderer -> callManager.releaseRenderer(renderer) },
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        } else {
                            androidx.compose.runtime.key("local_pip") {
                                WebRtcSurfaceView(
                                    eglContext = eglContext,
                                    isOverlay = true,
                                    mirror = isFrontCamera,
                                    onReady = { renderer ->
                                        callManager.registerRenderer(renderer)
                                        callManager.attachLocalRenderer(renderer)
                                    },
                                    onRelease = { renderer -> callManager.releaseRenderer(renderer) },
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }
                }
            }
        }

        // Center Avatar when voice call or video not currently shown
        if (!showRemoteFullScreen && !showLocalFullScreen) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(contentAlignment = Alignment.Center) {
                        Box(
                            modifier = Modifier
                                .size(176.dp)
                                .scale(pulse.value)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f))
                        )
                        UserAvatar(
                            name = displayName,
                            photoUrl = call.callerPhotoUrl,
                            size = 128.dp
                        )
                    }
                    if (isVideoCall && connectionState == CallConnectionState.CONNECTED && !remoteVideoEnabled) {
                        Spacer(modifier = Modifier.height(14.dp))
                        Surface(
                            color = Color.Black.copy(alpha = 0.55f),
                            shape = RoundedCornerShape(50)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Filled.VideocamOff,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "$displayName turned camera off",
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }
                    } else if (!hasMicPermission) {
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = "Microphone permission needed for call audio",
                            color = LockAmber,
                            style = MaterialTheme.typography.labelSmall,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }

        // Top overlay + bottom control dock
        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(180)),
            modifier = Modifier.fillMaxSize()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // Top Info Bar
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Encrypted badge
                        Surface(
                            color = Color.Black.copy(alpha = 0.50f),
                            shape = RoundedCornerShape(50)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Filled.Lock,
                                    contentDescription = null,
                                    tint = LockAmber,
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = if (isVideoCall) "E2EE Video" else "E2EE Voice",
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }

                        // Tappable Video Quality & Network Pill
                        if (isVideoCall) {
                            Surface(
                                color = Color.Black.copy(alpha = 0.55f),
                                shape = RoundedCornerShape(50),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(50))
                                    .clickable { showQualityMenu = !showQualityMenu }
                                    .testTag("quality_selector_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = if (connectionState == CallConnectionState.CONNECTED) {
                                            Icons.Filled.NetworkCell
                                        } else {
                                            Icons.Filled.Hd
                                        },
                                        contentDescription = "Call video quality",
                                        tint = qualityColor,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(5.dp))
                                    val statsText = stats.shortLabel()
                                    Text(
                                        text = if (connectionState == CallConnectionState.CONNECTED && statsText.isNotEmpty()) {
                                            statsText
                                        } else {
                                            qualityMode.label
                                        },
                                        color = Color.White,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        } else {
                            Surface(
                                color = Color.Black.copy(alpha = 0.45f),
                                shape = RoundedCornerShape(50)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        Icons.Filled.GraphicEq,
                                        contentDescription = null,
                                        tint = qualityColor,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = if (stats.rttMs > 0) "${stats.rttMs}ms" else "HD Audio",
                                        color = Color.White,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            }
                        }
                    }

                    // Expandable live Video Quality Selector strip
                    AnimatedVisibility(visible = showQualityMenu && isVideoCall) {
                        Row(
                            modifier = Modifier
                                .padding(top = 8.dp)
                                .background(Color(0xFF142127).copy(alpha = 0.94f), RoundedCornerShape(24.dp))
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            VideoQualityMode.entries.forEach { mode ->
                                val selected = mode == qualityMode
                                Surface(
                                    color = if (selected) CallGreen else Color.White.copy(alpha = 0.12f),
                                    shape = RoundedCornerShape(50),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(50))
                                        .clickable {
                                            callManager.setVideoQuality(mode)
                                            showQualityMenu = false
                                        }
                                        .testTag("quality_option_${mode.key.lowercase()}")
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                    ) {
                                        Text(
                                            text = mode.label,
                                            color = Color.White,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = displayName,
                        color = Color.White,
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (connectionState == CallConnectionState.CONNECTED) {
                            Icon(
                                Icons.Filled.PhoneInTalk,
                                contentDescription = null,
                                tint = CallGreen,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                        Text(
                            text = statusText,
                            color = when (connectionState) {
                                CallConnectionState.RECONNECTING, CallConnectionState.FAILED -> LockAmber
                                else -> Color.White.copy(alpha = 0.9f)
                            },
                            style = MaterialTheme.typography.titleSmall
                        )
                    }
                    if (!remoteAudioEnabled && connectionState == CallConnectionState.CONNECTED) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Surface(
                            color = Color.Black.copy(alpha = 0.55f),
                            shape = RoundedCornerShape(50)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Filled.MicOff,
                                    contentDescription = null,
                                    tint = LockAmber,
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = "$displayName is muted",
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }
                    } else if (connectionState != CallConnectionState.CONNECTED) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = stringResource(R.string.call_signaling_note),
                            color = Color.White.copy(alpha = 0.65f),
                            style = MaterialTheme.typography.labelSmall,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                // Bottom Call Controls Bar
                Surface(
                    color = Color(0xFF162229).copy(alpha = 0.94f),
                    shape = RoundedCornerShape(32.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CallControlButton(
                            icon = if (isMuted) Icons.Filled.MicOff else Icons.Filled.Mic,
                            label = if (isMuted) "Unmute" else "Mute",
                            active = isMuted,
                            testTag = "mute_call_button",
                            onClick = {
                                isMuted = !isMuted
                                callManager.setMuted(isMuted)
                            }
                        )
                        CallControlButton(
                            icon = Icons.Filled.VolumeUp,
                            label = if (isSpeakerOn) "Speaker" else "Earpiece",
                            active = isSpeakerOn,
                            testTag = "speaker_call_button",
                            onClick = {
                                isSpeakerOn = !isSpeakerOn
                                callManager.setSpeakerOn(isSpeakerOn)
                            }
                        )
                        if (isVideoCall) {
                            CallControlButton(
                                icon = if (isCameraEnabled) Icons.Filled.Videocam else Icons.Filled.VideocamOff,
                                label = "Camera",
                                active = !isCameraEnabled,
                                testTag = "camera_toggle_button",
                                onClick = {
                                    isCameraEnabled = !isCameraEnabled
                                    callManager.setCameraEnabled(isCameraEnabled, hasCameraPermission)
                                }
                            )
                            CallControlButton(
                                icon = Icons.Filled.Cameraswitch,
                                label = "Flip",
                                active = false,
                                testTag = "flip_camera_button",
                                onClick = { callManager.switchCamera() }
                            )
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Surface(
                                color = CallRed,
                                shape = CircleShape,
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(CircleShape)
                                    .clickable { onEndCall(elapsedSec) }
                                    .testTag("end_call_button")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Filled.CallEnd,
                                        contentDescription = "End call",
                                        tint = Color.White,
                                        modifier = Modifier.size(28.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                "End",
                                color = Color.White.copy(alpha = 0.85f),
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WebRtcSurfaceView(
    eglContext: EglBase.Context,
    isOverlay: Boolean,
    mirror: Boolean,
    onReady: (SurfaceViewRenderer) -> Unit,
    onRelease: (SurfaceViewRenderer) -> Unit,
    modifier: Modifier = Modifier
) {
    val rendererHolder = remember { arrayOfNulls<SurfaceViewRenderer>(1) }
    DisposableEffect(Unit) {
        onDispose {
            val r = rendererHolder[0]
            if (r != null) {
                onRelease(r)
            }
            rendererHolder[0] = null
        }
    }
    AndroidView(
        factory = { ctx ->
            SurfaceViewRenderer(ctx).apply {
                setZOrderMediaOverlay(isOverlay)
                setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL)
                setEnableHardwareScaler(false)
                setMirror(mirror)
                try {
                    init(eglContext, null)
                } catch (_: Exception) {}
                rendererHolder[0] = this
                onReady(this)
            }
        },
        update = { renderer ->
            renderer.setMirror(mirror)
        },
        modifier = modifier
    )
}

@Composable
private fun CallControlButton(
    icon: ImageVector,
    label: String,
    active: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            color = if (active) Color.White else Color.White.copy(alpha = 0.16f),
            shape = CircleShape,
            modifier = Modifier
                .size(50.dp)
                .clip(CircleShape)
                .clickable(onClick = onClick)
                .testTag(testTag)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = if (active) Color(0xFF0B141A) else Color.White,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(label, color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.labelSmall)
    }
}
