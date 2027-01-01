package com.example.data.webrtc

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.example.data.model.CallSignal
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.Camera1Enumerator
import org.webrtc.Camera2Enumerator
import org.webrtc.CameraVideoCapturer
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpParameters
import org.webrtc.RtpReceiver
import org.webrtc.RtpSender
import org.webrtc.RtpTransceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.SurfaceTextureHelper
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoCapturer
import org.webrtc.VideoSource
import org.webrtc.VideoTrack
import org.webrtc.audio.JavaAudioDeviceModule
import java.util.concurrent.Executors

enum class VideoQualityMode(
    val key: String,
    val label: String,
    val width: Int,
    val height: Int,
    val fps: Int,
    val minBitrateBps: Int,
    val maxBitrateBps: Int,
    val degradation: RtpParameters.DegradationPreference
) {
    DATA_SAVER_480P(
        key = "DATA_SAVER_480P",
        label = "480p",
        width = 640,
        height = 480,
        fps = 24,
        minBitrateBps = 80_000,
        maxBitrateBps = 800_000,
        degradation = RtpParameters.DegradationPreference.BALANCED
    ),
    HD_720P(
        key = "HD_720P",
        label = "HD 720p",
        width = 1280,
        height = 720,
        fps = 30,
        minBitrateBps = 120_000,
        maxBitrateBps = 1_500_000,
        degradation = RtpParameters.DegradationPreference.BALANCED
    ),
    FULL_HD_1080P(
        key = "FULL_HD_1080P",
        label = "Full HD",
        width = 1920,
        height = 1080,
        fps = 30,
        minBitrateBps = 250_000,
        maxBitrateBps = 2_800_000,
        degradation = RtpParameters.DegradationPreference.MAINTAIN_FRAMERATE
    );

    companion object {
        fun fromKey(key: String): VideoQualityMode =
            entries.firstOrNull { it.key == key } ?: HD_720P
    }
}

enum class CallConnectionState {
    INITIALIZING,
    CONNECTING,
    CONNECTED,
    RECONNECTING,
    FAILED,
    CLOSED
}

enum class NetworkQuality {
    EXCELLENT,
    GOOD,
    FAIR,
    POOR,
    UNKNOWN
}

data class CallStatsSnapshot(
    val width: Int = 0,
    val height: Int = 0,
    val fps: Int = 0,
    val rttMs: Int = 0,
    val quality: NetworkQuality = NetworkQuality.UNKNOWN
) {
    fun shortLabel(): String {
        val parts = mutableListOf<String>()
        if (height > 0) parts += "${height}p"
        if (fps > 0) parts += "${fps}fps"
        if (rttMs > 0) parts += "${rttMs}ms"
        return parts.joinToString(" • ")
    }
}

class WebRtcCallManager(
    private val context: Context,
    private val isCaller: Boolean,
    private val isVideoCall: Boolean,
    private val onSendSignal: (signalType: String, payload: Map<String, Any>) -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val statsExecutor = Executors.newSingleThreadScheduledExecutor()

    @Volatile
    private var _eglBase: EglBase? = null
    private val eglLock = Any()

    private fun ensureEglBase(): EglBase? {
        if (disposed) return null
        _eglBase?.let { return it }
        synchronized(eglLock) {
            if (disposed) return null
            _eglBase?.let { return it }
            return try {
                EglBase.create().also { _eglBase = it }
            } catch (e: Exception) {
                Log.w(TAG, "EglBase.create() failed, trying fallback", e)
                try {
                    EglBase.createEgl14(EglBase.CONFIG_PLAIN).also { _eglBase = it }
                } catch (e2: Exception) {
                    Log.e(TAG, "Fallback EglBase creation failed", e2)
                    null
                }
            }
        }
    }

    fun getEglBaseContextOrNull(): EglBase.Context? {
        if (!isVideoCall || disposed) return null
        return ensureEglBase()?.eglBaseContext
    }

    private val _connectionState = MutableStateFlow(CallConnectionState.INITIALIZING)
    val connectionState: StateFlow<CallConnectionState> = _connectionState.asStateFlow()

    private val _hasRemoteVideo = MutableStateFlow(false)
    val hasRemoteVideo: StateFlow<Boolean> = _hasRemoteVideo.asStateFlow()

    private val _remoteVideoEnabled = MutableStateFlow(isVideoCall)
    val remoteVideoEnabled: StateFlow<Boolean> = _remoteVideoEnabled.asStateFlow()

    private val _remoteAudioEnabled = MutableStateFlow(true)
    val remoteAudioEnabled: StateFlow<Boolean> = _remoteAudioEnabled.asStateFlow()

    private val _isFrontCamera = MutableStateFlow(true)
    val isFrontCamera: StateFlow<Boolean> = _isFrontCamera.asStateFlow()

    private val _hasLocalVideo = MutableStateFlow(false)
    val hasLocalVideo: StateFlow<Boolean> = _hasLocalVideo.asStateFlow()

    private val _qualityMode = MutableStateFlow(VideoQualityMode.HD_720P)
    val qualityMode: StateFlow<VideoQualityMode> = _qualityMode.asStateFlow()

    private val _stats = MutableStateFlow(CallStatsSnapshot())
    val stats: StateFlow<CallStatsSnapshot> = _stats.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private var factory: PeerConnectionFactory? = null
    private var audioDeviceModule: JavaAudioDeviceModule? = null
    private var peerConnection: PeerConnection? = null

    private var audioSource: AudioSource? = null
    private var localAudioTrack: AudioTrack? = null

    private var videoSource: VideoSource? = null
    private var localVideoTrack: VideoTrack? = null
    private var videoCapturer: VideoCapturer? = null
    private var surfaceTextureHelper: SurfaceTextureHelper? = null
    private var videoSender: RtpSender? = null

    private var remoteVideoTrack: VideoTrack? = null
    private var localRenderer: SurfaceViewRenderer? = null
    private var remoteRenderer: SurfaceViewRenderer? = null
    private val activeRenderers = mutableSetOf<SurfaceViewRenderer>()

    private val pendingRemoteCandidates = mutableListOf<IceCandidate>()
    private val processedSignalIds = mutableSetOf<String>()
    private var hasRemoteDescription = false
    private var offerSent = false
    private var audioTrackAdded = false
    private var cameraStarted = false
    private var localVideoRequested = isVideoCall
    private var localAudioEnabled = true
    private var currentSpeakerOn = isVideoCall
    private var started = false
    @Volatile
    private var disposed = false

    private var lastReconnectAttemptAtMs = 0L
    private var disconnectGracePending = false
    private var statsTaskStarted = false

    // Audio routing restoration
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var previousAudioMode: Int = AudioManager.MODE_NORMAL
    private var previousSpeakerOn: Boolean = false
    private var audioFocusRequest: AudioFocusRequest? = null
    private var audioConfigured = false

    private val iceServers: List<PeerConnection.IceServer> = listOf(
        PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer(),
        PeerConnection.IceServer.builder("stun:stun1.l.google.com:19302").createIceServer(),
        PeerConnection.IceServer.builder("stun:stun.cloudflare.com:3478").createIceServer(),
        PeerConnection.IceServer.builder("stun:openrelay.metered.ca:80").createIceServer(),
        PeerConnection.IceServer.builder("turn:openrelay.metered.ca:80")
            .setUsername("openrelayproject")
            .setPassword("openrelayproject")
            .createIceServer(),
        PeerConnection.IceServer.builder("turn:openrelay.metered.ca:443")
            .setUsername("openrelayproject")
            .setPassword("openrelayproject")
            .createIceServer(),
        PeerConnection.IceServer.builder("turn:openrelay.metered.ca:443?transport=tcp")
            .setUsername("openrelayproject")
            .setPassword("openrelayproject")
            .createIceServer(),
        PeerConnection.IceServer.builder("turns:openrelay.metered.ca:443?transport=tcp")
            .setUsername("openrelayproject")
            .setPassword("openrelayproject")
            .createIceServer()
    )

    fun start(hasMicPermission: Boolean, hasCameraPermission: Boolean, speakerOn: Boolean) {
        if (disposed) return
        currentSpeakerOn = speakerOn
        if (started) {
            var needsRenegotiation = false
            if (hasMicPermission && !audioTrackAdded) {
                if (addLocalAudioTrack()) needsRenegotiation = true
            }
            if (isVideoCall && hasCameraPermission && !cameraStarted && localVideoRequested) {
                startVideoCaptureIfReady(hasCameraPermission)
            }
            if (needsRenegotiation && offerSent && isCaller) {
                createAndSendOffer(iceRestart = false)
            }
            return
        }
        started = true
        _connectionState.value = CallConnectionState.CONNECTING

        try {
            ensureFactoryInitialized(context.applicationContext)
            configureAudioRouting(speakerOn)

            val hwAec = JavaAudioDeviceModule.isBuiltInAcousticEchoCancelerSupported()
            val hwNs = JavaAudioDeviceModule.isBuiltInNoiseSuppressorSupported()
            val voiceAttrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()

            val adm = JavaAudioDeviceModule.builder(context.applicationContext)
                .setAudioSource(MediaRecorder.AudioSource.VOICE_COMMUNICATION)
                .setAudioAttributes(voiceAttrs)
                .setUseHardwareAcousticEchoCanceler(hwAec)
                .setUseHardwareNoiseSuppressor(hwNs)
                .setAudioRecordErrorCallback(object : JavaAudioDeviceModule.AudioRecordErrorCallback {
                    override fun onWebRtcAudioRecordInitError(errorMessage: String?) {
                        Log.w(TAG, "AudioRecord init error: $errorMessage")
                    }
                    override fun onWebRtcAudioRecordStartError(
                        errorCode: JavaAudioDeviceModule.AudioRecordStartErrorCode?,
                        errorMessage: String?
                    ) {
                        Log.w(TAG, "AudioRecord start error ($errorCode): $errorMessage")
                    }
                    override fun onWebRtcAudioRecordError(errorMessage: String?) {
                        Log.w(TAG, "AudioRecord error: $errorMessage")
                    }
                })
                .setAudioTrackErrorCallback(object : JavaAudioDeviceModule.AudioTrackErrorCallback {
                    override fun onWebRtcAudioTrackInitError(errorMessage: String?) {
                        Log.w(TAG, "AudioTrack init error: $errorMessage")
                    }
                    override fun onWebRtcAudioTrackStartError(
                        errorCode: JavaAudioDeviceModule.AudioTrackStartErrorCode?,
                        errorMessage: String?
                    ) {
                        Log.w(TAG, "AudioTrack start error ($errorCode): $errorMessage")
                    }
                    override fun onWebRtcAudioTrackError(errorMessage: String?) {
                        Log.w(TAG, "AudioTrack error: $errorMessage")
                    }
                })
                .createAudioDeviceModule()
            audioDeviceModule = adm

            val eglContext = if (isVideoCall) ensureEglBase()?.eglBaseContext else null
            val encoderFactory = DefaultVideoEncoderFactory(
                eglContext,
                true,  // enableIntelVp8Encoder
                true   // enableH264HighProfile for sharper HD encoding
            )
            val decoderFactory = DefaultVideoDecoderFactory(eglContext)

            val pcFactory = PeerConnectionFactory.builder()
                .setAudioDeviceModule(adm)
                .setVideoEncoderFactory(encoderFactory)
                .setVideoDecoderFactory(decoderFactory)
                .createPeerConnectionFactory()
            factory = pcFactory

            val rtcConfig = PeerConnection.RTCConfiguration(iceServers).apply {
                sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
                bundlePolicy = PeerConnection.BundlePolicy.MAXBUNDLE
                rtcpMuxPolicy = PeerConnection.RtcpMuxPolicy.REQUIRE
                tcpCandidatePolicy = PeerConnection.TcpCandidatePolicy.ENABLED
                continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
                iceCandidatePoolSize = 4
            }

            val pc = pcFactory.createPeerConnection(rtcConfig, peerObserver)
            if (pc == null) {
                _errorMessage.value = "Could not initialize call connection"
                _connectionState.value = CallConnectionState.FAILED
                return
            }
            peerConnection = pc

            // Always add crystal-clear voice audio track with AEC / NS / AGC
            if (hasMicPermission) {
                addLocalAudioTrack()
            }

            // Add HD video track for video calls
            if (isVideoCall) {
                val vSource = pcFactory.createVideoSource(false)
                videoSource = vSource
                val vTrack = pcFactory.createVideoTrack("baatcheet_video_0", vSource).apply {
                    setEnabled(localVideoRequested)
                }
                localVideoTrack = vTrack
                videoSender = pc.addTrack(vTrack, listOf("baatcheet_stream_0"))
                applyVideoQualityParameters(_qualityMode.value)
                mainHandler.post { attachLocalTrackLocked() }

                if (hasCameraPermission && localVideoRequested) {
                    startVideoCaptureIfReady(true)
                }
            }

            startStatsPolling()

            // Caller creates initial SDP Offer immediately
            if (isCaller) {
                createAndSendOffer(iceRestart = false)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start WebRTC call", e)
            _errorMessage.value = "Call setup error: ${e.localizedMessage ?: "Unknown"}"
            _connectionState.value = CallConnectionState.FAILED
        }
    }

    private fun addLocalAudioTrack(): Boolean {
        val pc = peerConnection ?: return false
        val pcFactory = factory ?: return false
        if (audioTrackAdded || disposed) return false
        return try {
            val audioConstraints = MediaConstraints().apply {
                mandatory.add(MediaConstraints.KeyValuePair("googEchoCancellation", "true"))
                mandatory.add(MediaConstraints.KeyValuePair("googAutoGainControl", "true"))
                mandatory.add(MediaConstraints.KeyValuePair("googNoiseSuppression", "true"))
                mandatory.add(MediaConstraints.KeyValuePair("googHighpassFilter", "true"))
                mandatory.add(MediaConstraints.KeyValuePair("googTypingNoiseDetection", "true"))
            }
            val aSource = pcFactory.createAudioSource(audioConstraints)
            audioSource = aSource
            val aTrack = pcFactory.createAudioTrack("baatcheet_audio_0", aSource).apply {
                setEnabled(localAudioEnabled)
            }
            localAudioTrack = aTrack
            pc.addTrack(aTrack, listOf("baatcheet_stream_0"))
            audioTrackAdded = true
            true
        } catch (e: Exception) {
            Log.w(TAG, "addLocalAudioTrack failed", e)
            false
        }
    }

    fun registerRenderer(renderer: SurfaceViewRenderer) {
        if (disposed) return
        activeRenderers.add(renderer)
    }

    fun releaseRenderer(renderer: SurfaceViewRenderer) {
        val removed = activeRenderers.remove(renderer)
        try {
            if (localRenderer === renderer) {
                localVideoTrack?.removeSink(renderer)
                localRenderer = null
            }
        } catch (_: Exception) {}
        try {
            if (remoteRenderer === renderer) {
                remoteVideoTrack?.removeSink(renderer)
                remoteRenderer = null
            }
        } catch (_: Exception) {}
        if (removed) {
            try {
                renderer.clearImage()
            } catch (_: Exception) {}
            try {
                renderer.release()
            } catch (_: Exception) {}
        }
    }

    fun attachLocalRenderer(renderer: SurfaceViewRenderer?) {
        if (renderer != null && !disposed) {
            activeRenderers.add(renderer)
        }
        mainHandler.post {
            if (disposed) return@post
            if (renderer != null && !activeRenderers.contains(renderer)) return@post
            if (localRenderer === renderer) return@post
            try {
                localRenderer?.let { old -> localVideoTrack?.removeSink(old) }
            } catch (_: Exception) {}
            localRenderer = renderer
            attachLocalTrackLocked()
        }
    }

    fun detachLocalRenderer(renderer: SurfaceViewRenderer) {
        mainHandler.post {
            if (localRenderer === renderer) {
                try {
                    localVideoTrack?.removeSink(renderer)
                } catch (_: Exception) {}
                localRenderer = null
            }
        }
    }

    fun attachRemoteRenderer(renderer: SurfaceViewRenderer?) {
        if (renderer != null && !disposed) {
            activeRenderers.add(renderer)
        }
        mainHandler.post {
            if (disposed) return@post
            if (renderer != null && !activeRenderers.contains(renderer)) return@post
            if (remoteRenderer === renderer) return@post
            try {
                remoteRenderer?.let { old -> remoteVideoTrack?.removeSink(old) }
            } catch (_: Exception) {}
            remoteRenderer = renderer
            attachRemoteTrackLocked()
        }
    }

    fun detachRemoteRenderer(renderer: SurfaceViewRenderer) {
        mainHandler.post {
            if (remoteRenderer === renderer) {
                try {
                    remoteVideoTrack?.removeSink(renderer)
                } catch (_: Exception) {}
                remoteRenderer = null
            }
        }
    }

    private fun attachLocalTrackLocked() {
        val renderer = localRenderer ?: return
        val track = localVideoTrack ?: return
        if (disposed) return
        try {
            renderer.setMirror(_isFrontCamera.value)
            track.removeSink(renderer)
            track.addSink(renderer)
        } catch (e: Exception) {
            Log.w(TAG, "attachLocalTrack error", e)
        }
    }

    private fun attachRemoteTrackLocked() {
        if (disposed) return
        if (remoteVideoTrack == null) {
            val fallbackTrack = peerConnection?.transceivers
                ?.firstOrNull { it.receiver?.track() is VideoTrack }
                ?.receiver?.track() as? VideoTrack
            if (fallbackTrack != null) {
                remoteVideoTrack = fallbackTrack
                fallbackTrack.setEnabled(true)
            }
        }
        val track = remoteVideoTrack ?: return
        // CRITICAL: Mark remote video available even before Compose mounts the remote SurfaceViewRenderer!
        _hasRemoteVideo.value = true
        val renderer = remoteRenderer ?: return
        try {
            renderer.setMirror(false)
            track.removeSink(renderer)
            track.addSink(renderer)
        } catch (e: Exception) {
            Log.w(TAG, "attachRemoteTrack error", e)
        }
    }

    private fun startVideoCaptureIfReady(hasCameraPermission: Boolean) {
        if (!isVideoCall || !hasCameraPermission || disposed || cameraStarted) return
        val vSource = videoSource ?: return
        try {
            val capturer = createCameraCapturer(_isFrontCamera.value)
            if (capturer == null) {
                Log.w(TAG, "No usable camera found on device")
                _hasLocalVideo.value = false
                return
            }
            videoCapturer = capturer
            val eglCtx = ensureEglBase()?.eglBaseContext ?: return
            val helper = SurfaceTextureHelper.create("WebRtcCaptureThread", eglCtx)
            surfaceTextureHelper = helper
            capturer.initialize(helper, context.applicationContext, vSource.capturerObserver)
            val q = _qualityMode.value
            val (w, h, fps) = resolveSupportedCaptureFormat(_isFrontCamera.value, q)
            capturer.startCapture(w, h, fps)
            cameraStarted = true
            _hasLocalVideo.value = true
            applyVideoQualityParameters(q)
            Log.d(TAG, "Started camera capture at ${w}x${h}@${fps}fps (${q.label})")
        } catch (e: Exception) {
            Log.e(TAG, "Camera capture failed", e)
            _hasLocalVideo.value = false
        }
    }

    private fun createCameraCapturer(preferFront: Boolean): VideoCapturer? {
        val enumerator = if (Camera2Enumerator.isSupported(context)) {
            Camera2Enumerator(context)
        } else {
            Camera1Enumerator(true)
        }
        val deviceNames = enumerator.deviceNames
        if (deviceNames.isEmpty()) return null

        val primary = deviceNames.firstOrNull { name ->
            if (preferFront) enumerator.isFrontFacing(name) else enumerator.isBackFacing(name)
        }
        val fallback = deviceNames.firstOrNull { name ->
            if (preferFront) !enumerator.isFrontFacing(name) else !enumerator.isBackFacing(name)
        }
        val chosen = primary ?: fallback ?: deviceNames.first()
        if (primary == null && fallback != null) {
            _isFrontCamera.value = enumerator.isFrontFacing(chosen)
        }
        return enumerator.createCapturer(chosen, null)
    }

    private fun resolveSupportedCaptureFormat(front: Boolean, target: VideoQualityMode): Triple<Int, Int, Int> {
        return try {
            val enumerator = if (Camera2Enumerator.isSupported(context)) {
                Camera2Enumerator(context)
            } else {
                Camera1Enumerator(true)
            }
            val deviceName = enumerator.deviceNames.firstOrNull {
                if (front) enumerator.isFrontFacing(it) else enumerator.isBackFacing(it)
            } ?: enumerator.deviceNames.firstOrNull()
                ?: return Triple(target.width, target.height, target.fps)

            val formats = enumerator.getSupportedFormats(deviceName)
            if (formats.isNullOrEmpty()) return Triple(target.width, target.height, target.fps)

            val best = formats
                .filter { it.width >= 320 && it.height >= 240 }
                .minByOrNull { f ->
                    val diffPixels = kotlin.math.abs((f.width * f.height) - (target.width * target.height))
                    val oversizePenalty = if (f.width > target.width || f.height > target.height) 2_000_000 else 0
                    diffPixels + oversizePenalty
                } ?: formats.first()

            val bestFps = target.fps.coerceAtMost((best.framerate.max / 1000).coerceAtLeast(15))
            Triple(best.width, best.height, bestFps)
        } catch (_: Exception) {
            Triple(target.width, target.height, target.fps)
        }
    }

    fun setVideoQuality(mode: VideoQualityMode) {
        if (disposed || _qualityMode.value == mode) return
        _qualityMode.value = mode
        if (isVideoCall && cameraStarted) {
            try {
                val (w, h, fps) = resolveSupportedCaptureFormat(_isFrontCamera.value, mode)
                videoCapturer?.changeCaptureFormat(w, h, fps)
                Log.d(TAG, "Switched video quality to ${w}x${h}@${fps}fps (${mode.label})")
            } catch (e: Exception) {
                Log.w(TAG, "changeCaptureFormat error", e)
            }
        }
        applyVideoQualityParameters(mode)
        sendMediaState()
    }

    private fun applyVideoQualityParameters(mode: VideoQualityMode) {
        val sender = videoSender ?: return
        try {
            val params = sender.parameters ?: return
            params.degradationPreference = mode.degradation
            if (params.encodings.isNotEmpty()) {
                for (encoding in params.encodings) {
                    encoding.minBitrateBps = mode.minBitrateBps
                    encoding.maxBitrateBps = mode.maxBitrateBps
                    encoding.maxFramerate = mode.fps
                }
            }
            sender.parameters = params
        } catch (e: Exception) {
            Log.w(TAG, "Failed to apply RTP video quality parameters", e)
        }
    }

    fun setMuted(muted: Boolean) {
        localAudioEnabled = !muted
        localAudioTrack?.setEnabled(localAudioEnabled)
        sendMediaState()
    }

    fun setCameraEnabled(enabled: Boolean, hasCameraPermission: Boolean) {
        localVideoRequested = enabled
        localVideoTrack?.setEnabled(enabled)
        if (enabled && hasCameraPermission && !cameraStarted) {
            startVideoCaptureIfReady(true)
        } else {
            _hasLocalVideo.value = enabled && cameraStarted
        }
        sendMediaState()
    }

    fun switchCamera() {
        val capturer = videoCapturer as? CameraVideoCapturer ?: return
        try {
            capturer.switchCamera(object : CameraVideoCapturer.CameraSwitchHandler {
                override fun onCameraSwitchDone(isFront: Boolean) {
                    _isFrontCamera.value = isFront
                    mainHandler.post { localRenderer?.setMirror(isFront) }
                }

                override fun onCameraSwitchError(errorDescription: String?) {
                    Log.w(TAG, "switchCamera error: $errorDescription")
                }
            })
        } catch (e: Exception) {
            Log.w(TAG, "switchCamera exception", e)
        }
    }

    fun setSpeakerOn(enabled: Boolean) {
        if (disposed) return
        currentSpeakerOn = enabled
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (enabled) {
                    val speaker = audioManager.availableCommunicationDevices
                        .firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                    if (speaker != null) audioManager.setCommunicationDevice(speaker)
                } else {
                    val preferred = audioManager.availableCommunicationDevices.firstOrNull {
                        it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                            it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                            it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                            it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
                    }
                    if (preferred != null) audioManager.setCommunicationDevice(preferred)
                    else audioManager.clearCommunicationDevice()
                }
            } else {
                @Suppress("DEPRECATION")
                audioManager.isSpeakerphoneOn = enabled
            }
        } catch (e: Exception) {
            Log.w(TAG, "setSpeakerOn failed", e)
        }
    }

    private fun configureAudioRouting(speakerOn: Boolean) {
        try {
            currentSpeakerOn = speakerOn
            previousAudioMode = audioManager.mode
            @Suppress("DEPRECATION")
            previousSpeakerOn = audioManager.isSpeakerphoneOn
            audioConfigured = true

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
                    .setAudioAttributes(attrs)
                    .setAcceptsDelayedFocusGain(true)
                    .build()
                audioFocusRequest = req
                audioManager.requestAudioFocus(req)
            } else {
                @Suppress("DEPRECATION")
                audioManager.requestAudioFocus(
                    null,
                    AudioManager.STREAM_VOICE_CALL,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE
                )
            }

            audioManager.isMicrophoneMute = false
            audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
            setSpeakerOn(speakerOn)
            // Re-apply after Android audio HAL settles into MODE_IN_COMMUNICATION
            mainHandler.postDelayed({
                if (!disposed) {
                    try {
                        audioManager.isMicrophoneMute = false
                        setSpeakerOn(currentSpeakerOn)
                    } catch (_: Exception) {}
                }
            }, 350L)
        } catch (e: Exception) {
            Log.w(TAG, "configureAudioRouting failed", e)
        }
    }

    private fun restoreAudioRouting() {
        if (!audioConfigured) return
        audioConfigured = false
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                audioManager.clearCommunicationDevice()
            } else {
                @Suppress("DEPRECATION")
                audioManager.isSpeakerphoneOn = previousSpeakerOn
            }
            audioManager.mode = previousAudioMode
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                audioFocusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
            } else {
                @Suppress("DEPRECATION")
                audioManager.abandonAudioFocus(null)
            }
        } catch (e: Exception) {
            Log.w(TAG, "restoreAudioRouting failed", e)
        }
    }

    private fun sendMediaState() {
        if (disposed) return
        onSendSignal(
            "MEDIA_STATE",
            mapOf(
                "videoEnabled" to localVideoRequested,
                "audioEnabled" to localAudioEnabled,
                "qualityMode" to _qualityMode.value.key
            )
        )
    }

    fun handleIncomingSignals(signals: List<CallSignal>, myUid: String) {
        if (disposed) return
        val pc = peerConnection ?: return

        val ordered = signals
            .filter { it.senderUid != myUid && it.id.isNotBlank() && it.id !in processedSignalIds }
            .sortedWith(
                compareBy<CallSignal> { it.createdAt?.toDate()?.time ?: 0L }
                    .thenBy { signalTypeOrder(it.signalType) }
            )

        for (signal in ordered) {
            processedSignalIds.add(signal.id)
            when (signal.signalType) {
                "OFFER" -> {
                    if (signal.sdp.isBlank()) continue
                    // NEVER mutate incoming remote SDP — apply directly!
                    val desc = SessionDescription(SessionDescription.Type.OFFER, signal.sdp)
                    val applyOffer = {
                        pc.setRemoteDescription(object : SimpleSdpObserver("setRemoteOffer") {
                            override fun onSetSuccess() {
                                hasRemoteDescription = true
                                drainPendingCandidates(pc)
                                createAndSendAnswer(pc)
                            }
                        }, desc)
                    }
                    if (pc.signalingState() == PeerConnection.SignalingState.HAVE_LOCAL_OFFER) {
                        pc.setRemoteDescription(object : SimpleSdpObserver("rollbackOffer") {
                            override fun onSetSuccess() { applyOffer() }
                            override fun onSetFailure(error: String?) { applyOffer() }
                        }, SessionDescription(SessionDescription.Type.ROLLBACK, ""))
                    } else {
                        applyOffer()
                    }
                }

                "ANSWER" -> {
                    if (signal.sdp.isBlank()) continue
                    // NEVER mutate incoming remote SDP — apply directly!
                    val desc = SessionDescription(SessionDescription.Type.ANSWER, signal.sdp)
                    pc.setRemoteDescription(object : SimpleSdpObserver("setRemoteAnswer") {
                        override fun onSetSuccess() {
                            hasRemoteDescription = true
                            drainPendingCandidates(pc)
                        }
                    }, desc)
                }

                "ICE" -> {
                    if (signal.candidate.isBlank()) continue
                    val candidate = IceCandidate(signal.sdpMid, signal.sdpMLineIndex, signal.candidate)
                    if (hasRemoteDescription) {
                        try {
                            pc.addIceCandidate(candidate)
                        } catch (e: Exception) {
                            Log.w(TAG, "addIceCandidate ignored: ${e.message}")
                        }
                    } else {
                        synchronized(pendingRemoteCandidates) {
                            pendingRemoteCandidates.add(candidate)
                        }
                    }
                }

                "MEDIA_STATE" -> {
                    _remoteVideoEnabled.value = signal.videoEnabled
                    _remoteAudioEnabled.value = signal.audioEnabled
                }
            }
        }
    }

    private fun signalTypeOrder(type: String): Int = when (type) {
        "OFFER" -> 0
        "ANSWER" -> 1
        "ICE" -> 2
        "MEDIA_STATE" -> 3
        else -> 4
    }

    private fun drainPendingCandidates(pc: PeerConnection) {
        val toAdd = synchronized(pendingRemoteCandidates) {
            val copy = pendingRemoteCandidates.toList()
            pendingRemoteCandidates.clear()
            copy
        }
        toAdd.forEach {
            try {
                pc.addIceCandidate(it)
            } catch (_: Exception) {}
        }
    }

    private fun createAndSendOffer(iceRestart: Boolean) {
        val pc = peerConnection ?: return
        if (disposed) return
        val constraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", if (isVideoCall) "true" else "false"))
            if (iceRestart) {
                mandatory.add(MediaConstraints.KeyValuePair("IceRestart", "true"))
            }
        }
        pc.createOffer(object : SimpleSdpObserver("createOffer") {
            override fun onCreateSuccess(sessionDescription: SessionDescription?) {
                val raw = sessionDescription ?: return
                val tuned = SessionDescription(raw.type, preferQualityCodecs(raw.description))
                pc.setLocalDescription(object : SimpleSdpObserver("setLocalOffer") {
                    override fun onSetSuccess() {
                        offerSent = true
                        onSendSignal("OFFER", mapOf("sdp" to tuned.description))
                        sendMediaState()
                    }
                }, tuned)
            }
        }, constraints)
    }

    private fun createAndSendAnswer(pc: PeerConnection) {
        if (disposed) return
        val constraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", if (isVideoCall) "true" else "false"))
        }
        pc.createAnswer(object : SimpleSdpObserver("createAnswer") {
            override fun onCreateSuccess(sessionDescription: SessionDescription?) {
                val raw = sessionDescription ?: return
                val tuned = SessionDescription(raw.type, preferQualityCodecs(raw.description))
                pc.setLocalDescription(object : SimpleSdpObserver("setLocalAnswer") {
                    override fun onSetSuccess() {
                        onSendSignal("ANSWER", mapOf("sdp" to tuned.description))
                        sendMediaState()
                    }
                }, tuned)
            }
        }, constraints)
    }

    /**
     * Prioritizes hardware-friendly H264/VP8 video codecs and enables higher starting bitrate hints
     * plus Opus in-band FEC/stereo clarity for crisp audio & video.
     */
    private fun preferQualityCodecs(sdp: String): String {
        val lines = sdp.split("\r\n").toMutableList()
        // Tune Opus for crystal-clear voice calls (in-band FEC, no choppy DTX gaps, 48 kbps target)
        val opusRtpmap = lines.firstOrNull {
            it.startsWith("a=rtpmap:") && it.contains("opus/48000", ignoreCase = true)
        }
        if (opusRtpmap != null) {
            val opusPt = opusRtpmap.substringAfter("a=rtpmap:").substringBefore(" ")
            val fmtpIdx = lines.indexOfFirst { it.startsWith("a=fmtp:$opusPt ") }
            val opusParams = "minptime=10;useinbandfec=1;usedtx=0;maxaveragebitrate=48000;stereo=0"
            if (fmtpIdx != -1) {
                val existing = lines[fmtpIdx]
                val updated = buildString {
                    append(existing.trimEnd(';'))
                    if (!existing.contains("useinbandfec", ignoreCase = true)) append(";useinbandfec=1")
                    if (!existing.contains("usedtx", ignoreCase = true)) append(";usedtx=0")
                    if (!existing.contains("maxaveragebitrate", ignoreCase = true)) append(";maxaveragebitrate=48000")
                }
                lines[fmtpIdx] = updated
            } else {
                val rtpmapIdx = lines.indexOf(opusRtpmap)
                if (rtpmapIdx != -1) {
                    lines.add(rtpmapIdx + 1, "a=fmtp:$opusPt $opusParams")
                }
            }
        }

        val videoIndex = lines.indexOfFirst { it.startsWith("m=video ") }
        if (videoIndex != -1) {
            val parts = lines[videoIndex].split(" ").toMutableList()
            if (parts.size > 3) {
                val header = parts.take(3)
                val payloads = parts.drop(3)
                val vp8 = mutableListOf<String>()
                val h264 = mutableListOf<String>()
                val vp9 = mutableListOf<String>()
                val others = mutableListOf<String>()
                for (pt in payloads) {
                    val rtpMap = lines.firstOrNull { it.startsWith("a=rtpmap:$pt ") }?.lowercase().orEmpty()
                    when {
                        rtpMap.contains("vp8/") -> vp8 += pt
                        rtpMap.contains("h264/") -> h264 += pt
                        rtpMap.contains("vp9/") -> vp9 += pt
                        else -> others += pt
                    }
                }
                val reordered = h264 + vp8 + vp9 + others
                lines[videoIndex] = (header + reordered).joinToString(" ")
            }
        }
        return lines.joinToString("\r\n")
    }

    private fun handleRemoteVideoTrack(track: VideoTrack) {
        Log.d(TAG, "Remote video track received: ${track.id()}")
        remoteVideoTrack = track
        track.setEnabled(true)
        _hasRemoteVideo.value = true
        mainHandler.post { attachRemoteTrackLocked() }
    }

    private val peerObserver = object : PeerConnection.Observer {
        override fun onSignalingChange(newState: PeerConnection.SignalingState?) {}

        override fun onIceConnectionChange(newState: PeerConnection.IceConnectionState?) {
            Log.d(TAG, "ICE connection state: $newState")
            when (newState) {
                PeerConnection.IceConnectionState.CONNECTED,
                PeerConnection.IceConnectionState.COMPLETED -> {
                    disconnectGracePending = false
                    _connectionState.value = CallConnectionState.CONNECTED
                    applyVideoQualityParameters(_qualityMode.value)
                    mainHandler.post {
                        if (!disposed) {
                            setSpeakerOn(currentSpeakerOn)
                            attachRemoteTrackLocked()
                        }
                    }
                }
                PeerConnection.IceConnectionState.DISCONNECTED -> {
                    _connectionState.value = CallConnectionState.RECONNECTING
                    scheduleIceRestartAfterGrace(2500L)
                }
                PeerConnection.IceConnectionState.FAILED -> {
                    _connectionState.value = CallConnectionState.RECONNECTING
                    scheduleIceRestartAfterGrace(800L)
                }
                PeerConnection.IceConnectionState.CLOSED -> {
                    _connectionState.value = CallConnectionState.CLOSED
                }
                else -> Unit
            }
        }

        override fun onConnectionChange(newState: PeerConnection.PeerConnectionState?) {
            Log.d(TAG, "Peer connection state: $newState")
            if (newState == PeerConnection.PeerConnectionState.CONNECTED) {
                disconnectGracePending = false
                _connectionState.value = CallConnectionState.CONNECTED
                mainHandler.post { if (!disposed) attachRemoteTrackLocked() }
            }
        }

        override fun onIceConnectionReceivingChange(receiving: Boolean) {}

        override fun onIceGatheringChange(newState: PeerConnection.IceGatheringState?) {}

        override fun onIceCandidate(candidate: IceCandidate?) {
            val c = candidate ?: return
            if (disposed) return
            onSendSignal(
                "ICE",
                mapOf(
                    "sdpMid" to (c.sdpMid ?: ""),
                    "sdpMLineIndex" to c.sdpMLineIndex.coerceIn(0, 64),
                    "candidate" to c.sdp
                )
            )
        }

        override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>?) {}

        override fun onAddStream(stream: org.webrtc.MediaStream?) {
            val vTrack = stream?.videoTracks?.firstOrNull()
            if (vTrack != null) {
                handleRemoteVideoTrack(vTrack)
            }
        }

        override fun onRemoveStream(stream: org.webrtc.MediaStream?) {}

        override fun onDataChannel(dataChannel: org.webrtc.DataChannel?) {}

        override fun onRenegotiationNeeded() {}

        override fun onAddTrack(receiver: RtpReceiver?, streams: Array<out org.webrtc.MediaStream>?) {
            val track = receiver?.track()
            if (track is VideoTrack) {
                handleRemoteVideoTrack(track)
            }
        }

        override fun onTrack(transceiver: RtpTransceiver?) {
            val track = transceiver?.receiver?.track() ?: return
            if (track is VideoTrack) {
                handleRemoteVideoTrack(track)
            }
        }
    }

    private fun scheduleIceRestartAfterGrace(delayMs: Long) {
        if (!isCaller || disposed || !offerSent || disconnectGracePending) return
        val now = System.currentTimeMillis()
        if (now - lastReconnectAttemptAtMs < 7000L) return
        disconnectGracePending = true
        mainHandler.postDelayed({
            disconnectGracePending = false
            if (!disposed &&
                (_connectionState.value == CallConnectionState.RECONNECTING ||
                    _connectionState.value == CallConnectionState.FAILED)
            ) {
                lastReconnectAttemptAtMs = System.currentTimeMillis()
                Log.d(TAG, "Attempting automatic ICE restart...")
                createAndSendOffer(iceRestart = true)
            }
        }, delayMs)
    }

    private fun startStatsPolling() {
        if (statsTaskStarted) return
        statsTaskStarted = true
        statsExecutor.scheduleAtFixedRate({
            if (disposed) return@scheduleAtFixedRate
            val pc = peerConnection ?: return@scheduleAtFixedRate
            if (_connectionState.value != CallConnectionState.CONNECTED) return@scheduleAtFixedRate
            try {
                pc.getStats { report ->
                    var width = 0
                    var height = 0
                    var fps = 0
                    var rttMs = 0

                    for (stat in report.statsMap.values) {
                        val m = stat.members
                        when (stat.type) {
                            "inbound-rtp" -> {
                                val kind = (m["kind"] ?: m["mediaType"]) as? String
                                if (kind == "video") {
                                    width = (m["frameWidth"] as? Number)?.toInt() ?: width
                                    height = (m["frameHeight"] as? Number)?.toInt() ?: height
                                    fps = (m["framesPerSecond"] as? Number)?.toInt() ?: fps
                                }
                            }
                            "outbound-rtp" -> {
                                if (height == 0) {
                                    val kind = (m["kind"] ?: m["mediaType"]) as? String
                                    if (kind == "video") {
                                        width = (m["frameWidth"] as? Number)?.toInt() ?: width
                                        height = (m["frameHeight"] as? Number)?.toInt() ?: height
                                        fps = (m["framesPerSecond"] as? Number)?.toInt() ?: fps
                                    }
                                }
                            }
                            "candidate-pair" -> {
                                val state = m["state"] as? String
                                if (state == "succeeded") {
                                    val rttSec = (m["currentRoundTripTime"] as? Number)?.toDouble()
                                    if (rttSec != null && rttSec >= 0.0) {
                                        rttMs = (rttSec * 1000.0).toInt()
                                    }
                                }
                            }
                        }
                    }

                    val quality = when {
                        rttMs in 1..100 && (!isVideoCall || height >= 480) -> NetworkQuality.EXCELLENT
                        rttMs in 1..200 -> NetworkQuality.GOOD
                        rttMs in 1..380 -> NetworkQuality.FAIR
                        rttMs > 380 -> NetworkQuality.POOR
                        height >= 720 -> NetworkQuality.EXCELLENT
                        height >= 480 -> NetworkQuality.GOOD
                        else -> NetworkQuality.UNKNOWN
                    }
                    _stats.value = CallStatsSnapshot(width, height, fps, rttMs, quality)
                }
            } catch (_: Exception) {}
        }, 1500L, 2000L, java.util.concurrent.TimeUnit.MILLISECONDS)
    }

    fun dispose() {
        if (disposed) return
        disposed = true
        _connectionState.value = CallConnectionState.CLOSED
        try {
            statsExecutor.shutdownNow()
        } catch (_: Exception) {}

        val renderersToRelease = activeRenderers.toList()
        activeRenderers.clear()
        try {
            localRenderer?.let { localVideoTrack?.removeSink(it) }
            remoteRenderer?.let { remoteVideoTrack?.removeSink(it) }
        } catch (_: Exception) {}
        renderersToRelease.forEach { renderer ->
            try { localVideoTrack?.removeSink(renderer) } catch (_: Exception) {}
            try { remoteVideoTrack?.removeSink(renderer) } catch (_: Exception) {}
            try { renderer.clearImage() } catch (_: Exception) {}
            try { renderer.release() } catch (_: Exception) {}
        }
        localRenderer = null
        remoteRenderer = null

        try {
            videoCapturer?.stopCapture()
        } catch (_: Exception) {}
        try {
            videoCapturer?.dispose()
        } catch (_: Exception) {}
        videoCapturer = null

        try {
            surfaceTextureHelper?.dispose()
        } catch (_: Exception) {}
        surfaceTextureHelper = null

        try {
            localVideoTrack?.dispose()
            localAudioTrack?.dispose()
            videoSource?.dispose()
            audioSource?.dispose()
        } catch (_: Exception) {}

        try {
            peerConnection?.close()
            peerConnection?.dispose()
        } catch (_: Exception) {}
        peerConnection = null

        try {
            audioDeviceModule?.release()
        } catch (_: Exception) {}
        audioDeviceModule = null

        try {
            factory?.dispose()
        } catch (_: Exception) {}
        factory = null

        synchronized(eglLock) {
            try {
                _eglBase?.release()
            } catch (_: Exception) {}
            _eglBase = null
        }

        restoreAudioRouting()
    }

    private open class SimpleSdpObserver(private val label: String) : SdpObserver {
        override fun onCreateSuccess(sessionDescription: SessionDescription?) {}
        override fun onSetSuccess() {}
        override fun onCreateFailure(error: String?) {
            Log.w(TAG, "$label create failure: $error")
        }
        override fun onSetFailure(error: String?) {
            Log.w(TAG, "$label set failure: $error")
        }
    }

    companion object {
        private const val TAG = "WebRtcCallManager"
        @Volatile
        private var factoryInitialized = false

        private fun ensureFactoryInitialized(appContext: Context) {
            if (factoryInitialized) return
            synchronized(this) {
                if (factoryInitialized) return
                val options = PeerConnectionFactory.InitializationOptions.builder(appContext)
                    .setEnableInternalTracer(false)
                    .createInitializationOptions()
                PeerConnectionFactory.initialize(options)
                factoryInitialized = true
            }
        }
    }
}
