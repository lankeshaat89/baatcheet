package com.example.ui.components

import android.content.Context
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.widget.Toast
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.theme.CallRed
import kotlinx.coroutines.delay
import java.io.File
import java.util.UUID
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToLong
import kotlin.math.sqrt

const val MAX_VOICE_DURATION_SEC = 90L
const val MAX_VOICE_BYTES = 280_000
private val PlaybackSpeeds = listOf(1.0f, 1.5f, 2.0f)

data class VoiceRecordingResult(
    val audioBytes: ByteArray?,
    val durationSec: Long,
    val tooLarge: Boolean = false
)

/**
 * Records AAC-LC mono 24 kbps voice notes to app cache (zero storage permissions).
 * Output stays comfortably below Firestore's 400 KB base64 mediaCipher ceiling up to ~90s.
 */
class VoiceNoteRecorder(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var outputFile: File? = null
    private var startedAtMs: Long = 0L

    fun start(): Boolean {
        cancel()
        return try {
            val file = File(context.cacheDir, "voice_rec_${UUID.randomUUID()}.m4a")
            val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            mr.setAudioSource(MediaRecorder.AudioSource.MIC)
            mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            mr.setAudioChannels(1)
            mr.setAudioSamplingRate(16000)
            mr.setAudioEncodingBitRate(24000)
            mr.setMaxDuration((MAX_VOICE_DURATION_SEC * 1000L).toInt())
            mr.setOutputFile(file.absolutePath)
            mr.prepare()
            mr.start()

            recorder = mr
            outputFile = file
            startedAtMs = System.currentTimeMillis()
            true
        } catch (_: Exception) {
            cancel()
            false
        }
    }

    /** Returns normalized mic amplitude in 0.12f..1.0f using a sqrt curve for lively bars. */
    fun sampleAmplitude(): Float {
        val raw = try {
            recorder?.maxAmplitude ?: 0
        } catch (_: Exception) {
            0
        }
        val normalized = (raw / 22000f).coerceIn(0f, 1f)
        return (0.12f + 0.88f * sqrt(normalized)).coerceIn(0.12f, 1f)
    }

    fun stopAndReadBytes(): VoiceRecordingResult {
        val file = outputFile
        val elapsedSec = ((System.currentTimeMillis() - startedAtMs) / 1000L).coerceAtLeast(1L)
        releaseRecorder()
        outputFile = null
        startedAtMs = 0L

        if (file == null || !file.exists()) {
            return VoiceRecordingResult(null, elapsedSec)
        }
        return try {
            val length = file.length()
            if (length <= 0L) {
                file.delete()
                VoiceRecordingResult(null, elapsedSec)
            } else if (length > MAX_VOICE_BYTES) {
                file.delete()
                VoiceRecordingResult(null, elapsedSec, tooLarge = true)
            } else {
                val bytes = file.readBytes()
                file.delete()
                VoiceRecordingResult(bytes, elapsedSec.coerceAtMost(MAX_VOICE_DURATION_SEC))
            }
        } catch (_: Exception) {
            try { file.delete() } catch (_: Exception) {}
            VoiceRecordingResult(null, elapsedSec)
        }
    }

    fun cancel() {
        releaseRecorder()
        outputFile?.let { f ->
            try { if (f.exists()) f.delete() } catch (_: Exception) {}
        }
        outputFile = null
        startedAtMs = 0L
    }

    private fun releaseRecorder() {
        val mr = recorder ?: return
        recorder = null
        try { mr.stop() } catch (_: Exception) {}
        try { mr.reset() } catch (_: Exception) {}
        try { mr.release() } catch (_: Exception) {}
    }
}

/**
 * Generates normalized waveform bars directly from the decrypted audio bytes
 * (with a deterministic fallback for legacy metadata-only voice notes).
 */
fun extractWaveformBars(
    mediaBytes: ByteArray?,
    seed: String,
    barCount: Int = 34
): List<Float> {
    if (barCount <= 0) return emptyList()
    if (mediaBytes != null && mediaBytes.size >= barCount * 4) {
        val startOffset = (mediaBytes.size * 0.08).toInt().coerceAtMost(mediaBytes.size - barCount)
        val usableLen = (mediaBytes.size - startOffset).coerceAtLeast(barCount)
        val bucketSize = usableLen / barCount
        val raw = FloatArray(barCount)
        var maxEnergy = 1f
        for (i in 0 until barCount) {
            val base = startOffset + i * bucketSize
            var sum = 0f
            val step = max(1, bucketSize / 24)
            var count = 0
            var idx = base
            while (idx < base + bucketSize && idx < mediaBytes.size) {
                val signed = mediaBytes[idx].toInt()
                sum += abs(signed).toFloat()
                count++
                idx += step
            }
            val energy = if (count > 0) sum / count else 0f
            raw[i] = energy
            if (energy > maxEnergy) maxEnergy = energy
        }
        return List(barCount) { i ->
            val prev = raw[(i - 1).coerceAtLeast(0)]
            val curr = raw[i]
            val next = raw[(i + 1).coerceAtMost(barCount - 1)]
            val smoothed = (prev * 0.2f + curr * 0.6f + next * 0.2f) / maxEnergy
            (0.18f + 0.82f * sqrt(smoothed.coerceIn(0f, 1f))).coerceIn(0.18f, 1f)
        }
    }

    // Gentle deterministic wave fallback if bytes are absent
    var hash = seed.hashCode().toLong()
    return List(barCount) { i ->
        hash = (hash * 6364136223846793005L + 1442695040888963407L)
        val pseudo = ((hash ushr 16) and 0xFF).toFloat() / 255f
        val envelope = 0.55f + 0.45f * kotlin.math.sin(i * 0.42f).let { abs(it) }
        (0.20f + 0.72f * pseudo * envelope).coerceIn(0.20f, 0.95f)
    }
}

@Composable
fun LiveRecordingIndicatorDot() {
    val transition = rememberInfiniteTransition(label = "rec_dot")
    val pulseAlpha by transition.animateFloat(
        initialValue = 1f,
        targetValue = 0.25f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 550),
            repeatMode = RepeatMode.Reverse
        ),
        label = "rec_alpha"
    )
    Box(
        modifier = Modifier
            .size(10.dp)
            .alpha(pulseAlpha)
            .clip(CircleShape)
            .background(CallRed)
    )
}

@Composable
fun LiveVoiceWaveform(
    amplitudes: List<Float>,
    modifier: Modifier = Modifier,
    barColor: Color = MaterialTheme.colorScheme.primary
) {
    val barsToDraw = remember(amplitudes) {
        if (amplitudes.isEmpty()) List(28) { 0.14f }
        else amplitudes.takeLast(32)
    }
    Canvas(
        modifier = modifier
            .height(28.dp)
            .fillMaxWidth()
    ) {
        val count = 32
        val gap = 3.dp.toPx()
        val barWidth = ((size.width - gap * (count - 1)) / count).coerceAtLeast(2f)
        val maxBarHeight = size.height
        val startIndex = count - barsToDraw.size
        for (i in 0 until count) {
            val amp = if (i < startIndex) 0.12f else barsToDraw[i - startIndex]
            val h = (maxBarHeight * amp).coerceAtLeast(barWidth)
            val x = i * (barWidth + gap)
            val y = (maxBarHeight - h) / 2f
            drawRoundRect(
                color = if (i < startIndex) barColor.copy(alpha = 0.25f) else barColor,
                topLeft = Offset(x, y),
                size = Size(barWidth, h),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
            )
        }
    }
}

@Composable
fun VoiceNotePlayerBubble(
    messageId: String,
    mediaBytes: ByteArray?,
    durationSec: Long,
    isActive: Boolean,
    isMine: Boolean,
    onRequestPlay: () -> Unit,
    onPlaybackEnded: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val bars = remember(messageId, mediaBytes) {
        extractWaveformBars(mediaBytes, messageId, barCount = 34)
    }
    val hasAudio = mediaBytes != null && mediaBytes.isNotEmpty()
    val currentOnEnded by rememberUpdatedState(onPlaybackEnded)

    var player by remember(messageId) { mutableStateOf<MediaPlayer?>(null) }
    var tempAudioFile by remember(messageId) { mutableStateOf<File?>(null) }
    var isPlaying by remember(messageId) { mutableStateOf(false) }
    var progress by remember(messageId) { mutableFloatStateOf(0f) }
    var currentPosMs by remember(messageId) { mutableLongStateOf(0L) }
    var totalDurMs by remember(messageId) { mutableLongStateOf((durationSec.coerceAtLeast(1L)) * 1000L) }
    var speedIndex by remember(messageId) { mutableStateOf(0) }

    fun releasePlayer() {
        isPlaying = false
        val mp = player
        player = null
        if (mp != null) {
            try { if (mp.isPlaying) mp.stop() } catch (_: Exception) {}
            try { mp.release() } catch (_: Exception) {}
        }
        tempAudioFile?.let { file ->
            try { if (file.exists()) file.delete() } catch (_: Exception) {}
        }
        tempAudioFile = null
    }

    fun applySpeed(mp: MediaPlayer, speed: Float) {
        try {
            mp.playbackParams = mp.playbackParams.setSpeed(speed)
        } catch (_: Exception) {
        }
    }

    fun startOrResume() {
        if (!hasAudio) {
            Toast.makeText(context, "Audio data unavailable for this older note", Toast.LENGTH_SHORT).show()
            return
        }
        val existing = player
        if (existing != null) {
            try {
                if (!existing.isPlaying) {
                    applySpeed(existing, PlaybackSpeeds[speedIndex])
                    existing.start()
                    isPlaying = true
                }
                return
            } catch (_: Exception) {
                releasePlayer()
            }
        }
        try {
            val safeId = messageId.replace(Regex("[^a-zA-Z0-9_-]"), "").take(24)
            val file = File(context.cacheDir, "voice_play_${safeId}_${System.nanoTime()}.m4a")
            file.writeBytes(mediaBytes!!)
            val mp = MediaPlayer().apply {
                setDataSource(file.absolutePath)
                prepare()
                if (duration > 0) totalDurMs = duration.toLong()
                if (progress in 0.01f..0.98f) {
                    seekTo((progress * totalDurMs).roundToLong().toInt())
                }
                setOnCompletionListener {
                    isPlaying = false
                    progress = 0f
                    currentPosMs = 0L
                    currentOnEnded()
                }
            }
            tempAudioFile = file
            player = mp
            applySpeed(mp, PlaybackSpeeds[speedIndex])
            mp.start()
            isPlaying = true
        } catch (_: Exception) {
            releasePlayer()
            Toast.makeText(context, "Unable to play this voice note", Toast.LENGTH_SHORT).show()
        }
    }

    // Pause automatically if another voice note becomes active
    LaunchedEffect(isActive) {
        if (!isActive && isPlaying) {
            try {
                player?.pause()
            } catch (_: Exception) {}
            isPlaying = false
        }
    }

    // Poll smooth waveform progress while actively playing
    LaunchedEffect(isPlaying, player) {
        while (isPlaying) {
            val mp = player
            if (mp != null) {
                try {
                    val dur = mp.duration.toLong().coerceAtLeast(1L)
                    val pos = mp.currentPosition.toLong().coerceIn(0L, dur)
                    totalDurMs = dur
                    currentPosMs = pos
                    progress = (pos.toFloat() / dur.toFloat()).coerceIn(0f, 1f)
                } catch (_: Exception) {
                }
            }
            delay(50L)
        }
    }

    // Always wipe decrypted temp audio file when leaving composition
    DisposableEffect(messageId) {
        onDispose { releasePlayer() }
    }

    val playedColor = MaterialTheme.colorScheme.primary
    val unplayedColor = if (isMine) {
        MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.28f)
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.34f)
    }
    val displayTimeSec = if (isPlaying || currentPosMs > 0L) {
        (currentPosMs / 1000L).coerceAtLeast(0L)
    } else {
        (totalDurMs / 1000L).coerceAtLeast(durationSec.coerceAtLeast(1L))
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .size(48.dp)
                .clip(CircleShape)
                .clickable {
                    if (isPlaying) {
                        try { player?.pause() } catch (_: Exception) {}
                        isPlaying = false
                    } else {
                        onRequestPlay()
                        startOrResume()
                    }
                }
                .testTag("voice_play_button_$messageId"),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(if (hasAudio) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = if (isPlaying) "Pause voice note" else "Play voice note",
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        Spacer(modifier = Modifier.width(6.dp))

        Column(modifier = Modifier.weight(1f)) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(30.dp)
                    .pointerInput(messageId, hasAudio, totalDurMs) {
                        if (!hasAudio) return@pointerInput
                        detectTapGestures { offset ->
                            val frac = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                            progress = frac
                            val seekMs = (frac * totalDurMs).roundToLong().coerceIn(0L, totalDurMs)
                            currentPosMs = seekMs
                            try {
                                player?.seekTo(seekMs.toInt())
                            } catch (_: Exception) {
                            }
                        }
                    }
                    .pointerInput(messageId, hasAudio, totalDurMs) {
                        if (!hasAudio) return@pointerInput
                        detectHorizontalDragGestures { change, _ ->
                            change.consume()
                            val frac = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                            progress = frac
                            val seekMs = (frac * totalDurMs).roundToLong().coerceIn(0L, totalDurMs)
                            currentPosMs = seekMs
                            try {
                                player?.seekTo(seekMs.toInt())
                            } catch (_: Exception) {
                            }
                        }
                    }
                    .testTag("voice_waveform_$messageId")
            ) {
                val count = bars.size
                val gap = 2.5.dp.toPx()
                val barWidth = ((size.width - gap * (count - 1)) / count).coerceAtLeast(2f)
                val maxH = size.height - 4.dp.toPx()
                val thumbX = (progress * size.width).coerceIn(4.dp.toPx(), size.width - 4.dp.toPx())

                for (i in 0 until count) {
                    val x = i * (barWidth + gap)
                    val centerFrac = (x + barWidth / 2f) / size.width
                    val barHeight = (maxH * bars[i]).coerceAtLeast(barWidth)
                    val y = (size.height - barHeight) / 2f
                    drawRoundRect(
                        color = if (centerFrac <= progress && (isPlaying || currentPosMs > 0L)) playedColor else unplayedColor,
                        topLeft = Offset(x, y),
                        size = Size(barWidth, barHeight),
                        cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
                    )
                }

                if (hasAudio) {
                    drawCircle(
                        color = playedColor,
                        radius = 4.5.dp.toPx(),
                        center = Offset(thumbX, size.height / 2f)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (hasAudio) formatDuration(displayTimeSec) else "Audio unavailable",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.Filled.Lock,
                        contentDescription = "Encrypted voice note",
                        tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
                        modifier = Modifier.size(11.dp)
                    )
                }

                if (hasAudio && (isPlaying || currentPosMs > 0L)) {
                    Surface(
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clickable {
                                speedIndex = (speedIndex + 1) % PlaybackSpeeds.size
                                player?.let { applySpeed(it, PlaybackSpeeds[speedIndex]) }
                            }
                            .testTag("voice_speed_chip_$messageId")
                    ) {
                        val speedLabel = when (PlaybackSpeeds[speedIndex]) {
                            1.0f -> "1×"
                            1.5f -> "1.5×"
                            else -> "2×"
                        }
                        Text(
                            text = speedLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }
    }
}
