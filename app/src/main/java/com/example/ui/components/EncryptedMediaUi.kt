package com.example.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.view.WindowManager
import android.widget.VideoView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LooksOne
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.window.SecureFlagPolicy
import com.example.ui.theme.LockAmber
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Locale

// Full original quality via lossless chunked encryption in Firestore (up to 15 MB per photo/video/status)
const val MAX_ORIGINAL_MEDIA_BYTES = 15L * 1024L * 1024L
const val MAX_VIDEO_BYTES = 15 * 1024 * 1024

data class OriginalMediaReadResult(
    val bytes: ByteArray?,
    val sizeBytes: Long,
    val tooLarge: Boolean = false
)

data class VideoReadResult(
    val bytes: ByteArray?,
    val durationSec: Long,
    val sizeBytes: Long,
    val tooLarge: Boolean = false
)

data class PendingMediaDraft(
    val messageType: String, // "IMAGE" or "VIDEO"
    val bytes: ByteArray,
    val durationSec: Long = 0L,
    val thumbnailBytes: ByteArray? = null
)

fun formatByteSize(bytes: Long): String {
    return when {
        bytes >= 1_048_576L -> String.format(Locale.getDefault(), "%.1f MB", bytes / 1_048_576f)
        bytes >= 1024L -> "${bytes / 1024L} KB"
        else -> "$bytes B"
    }
}

/**
 * Reads exact raw original bytes of a photo or file from a zero-permission Photo Picker URI
 * with ZERO resizing, ZERO JPEG re-encoding, and ZERO quality loss.
 */
fun readOriginalMediaUri(
    context: Context,
    uri: Uri,
    maxBytes: Long = MAX_ORIGINAL_MEDIA_BYTES
): OriginalMediaReadResult {
    var knownSize = -1L
    try {
        context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
            if (afd.length >= 0L) knownSize = afd.length
        }
    } catch (_: Exception) {
    }
    if (knownSize > maxBytes) {
        return OriginalMediaReadResult(bytes = null, sizeBytes = knownSize, tooLarge = true)
    }
    return try {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(32 * 1024)
        var total = 0L
        context.contentResolver.openInputStream(uri)?.use { input ->
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                total += read
                if (total > maxBytes) {
                    return OriginalMediaReadResult(
                        bytes = null,
                        sizeBytes = if (knownSize > total) knownSize else total,
                        tooLarge = true
                    )
                }
                out.write(buf, 0, read)
            }
        } ?: return OriginalMediaReadResult(null, 0L)
        val raw = out.toByteArray()
        OriginalMediaReadResult(
            bytes = raw.takeIf { it.isNotEmpty() },
            sizeBytes = raw.size.toLong(),
            tooLarge = false
        )
    } catch (_: Exception) {
        OriginalMediaReadResult(null, knownSize.coerceAtLeast(0L))
    }
}

/**
 * Decodes full original-resolution bitmap bytes without downscaling, with a safe OOM fallback.
 */
fun decodeFullQualityBitmapSafe(bytes: ByteArray): Bitmap? {
    if (bytes.isEmpty()) return null
    val sampleCandidates = intArrayOf(1, 2, 4)
    for (sample in sampleCandidates) {
        try {
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        } catch (_: OutOfMemoryError) {
            System.gc()
        } catch (_: Exception) {
            return null
        }
    }
    return null
}

/**
 * Decodes a lightweight preview bitmap (for chat thumbnails/preview dialogs) while keeping
 * the underlying sent ByteArray 100% original and uncompressed.
 */
fun decodePreviewBitmapSafe(bytes: ByteArray, maxDim: Int = 1080): Bitmap? {
    if (bytes.isEmpty()) return null
    return try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (bounds.outWidth / sample > maxDim || bounds.outHeight / sample > maxDim) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    } catch (_: OutOfMemoryError) {
        decodeFullQualityBitmapSafe(bytes)
    } catch (_: Exception) {
        null
    }
}

/**
 * Safely reads an original-quality video clip from a zero-permission Photo Picker URI.
 * Checks size with bounded streaming so huge files never cause OOM.
 */
fun readAndValidateVideoUri(
    context: Context,
    uri: Uri,
    maxBytes: Int = MAX_VIDEO_BYTES
): VideoReadResult {
    var knownSize = -1L
    try {
        context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
            if (afd.length >= 0L) knownSize = afd.length
        }
    } catch (_: Exception) {
    }

    var durationSec = 0L
    val retriever = MediaMetadataRetriever()
    try {
        retriever.setDataSource(context, uri)
        val durMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        durationSec = (durMs / 1000L).coerceAtLeast(1L)
    } catch (_: Exception) {
    } finally {
        try { retriever.release() } catch (_: Exception) {}
    }

    if (knownSize > maxBytes) {
        return VideoReadResult(bytes = null, durationSec = durationSec, sizeBytes = knownSize, tooLarge = true)
    }

    return try {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0L
        context.contentResolver.openInputStream(uri)?.use { input ->
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                total += read
                if (total > maxBytes) {
                    return VideoReadResult(
                        bytes = null,
                        durationSec = durationSec,
                        sizeBytes = if (knownSize > total) knownSize else total,
                        tooLarge = true
                    )
                }
                out.write(buf, 0, read)
            }
        } ?: return VideoReadResult(null, durationSec, 0L)
        val raw = out.toByteArray()
        VideoReadResult(
            bytes = raw.takeIf { it.isNotEmpty() },
            durationSec = durationSec.coerceAtLeast(1L),
            sizeBytes = raw.size.toLong(),
            tooLarge = false
        )
    } catch (_: Exception) {
        VideoReadResult(null, durationSec, knownSize.coerceAtLeast(0L))
    }
}

/**
 * Extracts a lightweight JPEG thumbnail from decrypted video bytes (or a video URI).
 * Temporary file is wiped immediately after extraction.
 */
fun extractVideoThumbnailBytes(
    context: Context,
    videoBytes: ByteArray? = null,
    videoUri: Uri? = null,
    maxDimension: Int = 480
): ByteArray? {
    val retriever = MediaMetadataRetriever()
    var tempFile: File? = null
    return try {
        when {
            videoBytes != null && videoBytes.isNotEmpty() -> {
                tempFile = File(context.cacheDir, "vid_thumb_${System.nanoTime()}.mp4")
                tempFile.writeBytes(videoBytes)
                retriever.setDataSource(tempFile.absolutePath)
            }
            videoUri != null -> retriever.setDataSource(context, videoUri)
            else -> return null
        }
        val frame = retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            ?: retriever.frameAtTime
            ?: return null
        val ratio = minOf(
            maxDimension.toFloat() / frame.width.coerceAtLeast(1),
            maxDimension.toFloat() / frame.height.coerceAtLeast(1),
            1f
        )
        val scaled = if (ratio < 1f) {
            Bitmap.createScaledBitmap(
                frame,
                (frame.width * ratio).toInt().coerceAtLeast(1),
                (frame.height * ratio).toInt().coerceAtLeast(1),
                true
            )
        } else frame
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 72, out)
        if (scaled !== frame) scaled.recycle()
        frame.recycle()
        out.toByteArray()
    } catch (_: Exception) {
        null
    } finally {
        try { retriever.release() } catch (_: Exception) {}
        tempFile?.let { f ->
            try { if (f.exists()) f.delete() } catch (_: Exception) {}
        }
    }
}

/**
 * Compact thumbnail card rendered inside VIDEO message bubbles.
 */
private val VideoThumbBitmapCache = android.util.LruCache<String, Bitmap>(24)

@Composable
fun EncryptedVideoBubbleThumbnail(
    messageId: String,
    videoBytes: ByteArray?,
    durationSec: Long,
    onClick: () -> Unit,
    isLoading: Boolean = false,
    isFailed: Boolean = false,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val cacheKey = remember(messageId) { "vthumb_$messageId" }
    var thumbBitmap by remember(messageId, videoBytes) {
        mutableStateOf<Bitmap?>(VideoThumbBitmapCache.get(cacheKey))
    }

    LaunchedEffect(messageId, videoBytes) {
        if (thumbBitmap != null) return@LaunchedEffect
        if (videoBytes != null && videoBytes.isNotEmpty()) {
            val decoded = withContext(Dispatchers.IO) {
                val bytes = extractVideoThumbnailBytes(context, videoBytes = videoBytes, maxDimension = 420)
                bytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
            }
            if (decoded != null) {
                VideoThumbBitmapCache.put(cacheKey, decoded)
            }
            thumbBitmap = decoded
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(176.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(
                Brush.linearGradient(
                    listOf(Color(0xFF102027), Color(0xFF1F3B47))
                )
            )
            .clickable(onClick = onClick)
            .testTag("video_bubble_$messageId")
    ) {
        thumbBitmap?.let { bmp ->
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = "Encrypted video thumbnail",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }

        // Dark scrim for crisp play icon & badges
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.28f))
        )

        // Centered Play / Loading spinner / Retry button
        Surface(
            color = Color.Black.copy(alpha = 0.65f),
            shape = CircleShape,
            modifier = Modifier
                .size(56.dp)
                .align(Alignment.Center)
        ) {
            Box(contentAlignment = Alignment.Center) {
                when {
                    isLoading -> {
                        androidx.compose.material3.CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 3.dp,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                    isFailed -> {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = "Retry video download",
                            tint = Color.White,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                    else -> {
                        Icon(
                            imageVector = Icons.Filled.PlayArrow,
                            contentDescription = "Play encrypted video",
                            tint = Color.White,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                }
            }
        }

        // Duration pill (bottom-left)
        Surface(
            color = Color.Black.copy(alpha = 0.65f),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Videocam,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(13.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = formatDuration(durationSec.coerceAtLeast(1L)),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.width(4.dp))
                Icon(
                    imageVector = Icons.Filled.Lock,
                    contentDescription = "Encrypted",
                    tint = Color(0xFF4ADE80),
                    modifier = Modifier.size(11.dp)
                )
            }
        }
    }
}

/**
 * Full-screen zoomable viewer for decrypted photos.
 */
@Composable
fun EncryptedPhotoViewerDialog(
    photoBytes: ByteArray,
    caption: String,
    senderName: String,
    blockScreenshots: Boolean = false,
    onDismiss: () -> Unit
) {
    val bitmap by androidx.compose.runtime.produceState<androidx.compose.ui.graphics.ImageBitmap?>(
        initialValue = null,
        key1 = photoBytes
    ) {
        value = withContext(Dispatchers.Default) {
            decodeFullQualityBitmapSafe(photoBytes)?.asImageBitmap()
        }
    }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            securePolicy = if (blockScreenshots) SecureFlagPolicy.SecureOn else SecureFlagPolicy.Inherit
        )
    ) {
        if (blockScreenshots) {
            val view = LocalView.current
            DisposableEffect(view) {
                val window = (view.parent as? DialogWindowProvider)?.window
                val hadSecure = ((window?.attributes?.flags ?: 0) and WindowManager.LayoutParams.FLAG_SECURE) != 0
                window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                onDispose {
                    if (!hadSecure) {
                        window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    }
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .testTag("photo_viewer_dialog")
        ) {
            val viewerBmp = bitmap
            if (viewerBmp != null) {
                Image(
                    bitmap = viewerBmp,
                    contentDescription = "Encrypted photo",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            detectTapGestures(onDoubleTap = {
                                if (scale > 1.2f) {
                                    scale = 1f
                                    offset = Offset.Zero
                                } else {
                                    scale = 2.5f
                                }
                            })
                        }
                        .pointerInput(Unit) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val nextScale = (scale * zoom).coerceIn(1f, 4f)
                                scale = nextScale
                                offset = if (nextScale > 1f) offset + pan else Offset.Zero
                            }
                        }
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offset.x
                            translationY = offset.y
                        }
                )
            }

            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.55f))
                    .padding(horizontal = 8.dp, vertical = 10.dp)
                    .align(Alignment.TopCenter),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("close_media_viewer_button")
                ) {
                    Icon(Icons.Filled.Close, contentDescription = "Close photo", tint = Color.White)
                }
                Spacer(modifier = Modifier.width(6.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = senderName,
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Filled.Lock,
                            contentDescription = null,
                            tint = Color(0xFF4ADE80),
                            modifier = Modifier.size(12.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Original quality (${formatByteSize(photoBytes.size.toLong())}) • E2EE • Double-tap to zoom",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.78f)
                        )
                    }
                }
            }

            if (caption.isNotBlank() && caption != "Photo") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.6f))
                        .padding(horizontal = 20.dp, vertical = 16.dp)
                        .align(Alignment.BottomCenter)
                ) {
                    Text(
                        text = caption,
                        style = MaterialTheme.typography.bodyLarge,
                        color = Color.White
                    )
                }
            }
        }
    }
}

/**
 * Reusable embedded video player that streams decrypted bytes from a private
 * cache file and wipes it automatically on dispose.
 */
@Composable
fun EncryptedVideoPlayerSurface(
    videoBytes: ByteArray,
    cacheKey: String,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var tempFile by remember(cacheKey) { mutableStateOf<File?>(null) }
    var videoViewRef by remember(cacheKey) { mutableStateOf<VideoView?>(null) }
    var isPlaying by remember(cacheKey) { mutableStateOf(false) }
    var currentPosMs by remember(cacheKey) { mutableLongStateOf(0L) }
    var totalDurMs by remember(cacheKey) { mutableLongStateOf(1000L) }

    LaunchedEffect(cacheKey, videoBytes) {
        val file = withContext(Dispatchers.IO) {
            val safe = cacheKey.replace(Regex("[^a-zA-Z0-9_-]"), "").take(24)
            val f = File(context.cacheDir, "vid_play_${safe}_${System.nanoTime()}.mp4")
            f.writeBytes(videoBytes)
            f
        }
        tempFile = file
    }

    LaunchedEffect(isPlaying, videoViewRef) {
        while (isPlaying) {
            val vv = videoViewRef
            if (vv != null) {
                try {
                    val dur = vv.duration.toLong().coerceAtLeast(1L)
                    totalDurMs = dur
                    currentPosMs = vv.currentPosition.toLong().coerceIn(0L, dur)
                } catch (_: Exception) {
                }
            }
            delay(100L)
        }
    }

    DisposableEffect(cacheKey) {
        onDispose {
            try { videoViewRef?.stopPlayback() } catch (_: Exception) {}
            videoViewRef = null
            tempFile?.let { f ->
                try { if (f.exists()) f.delete() } catch (_: Exception) {}
            }
            tempFile = null
        }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = true)
                .background(Color.Black)
                .clickable {
                    val vv = videoViewRef ?: return@clickable
                    if (vv.isPlaying) {
                        vv.pause()
                        isPlaying = false
                    } else {
                        vv.start()
                        isPlaying = true
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            val file = tempFile
            if (file != null) {
                AndroidView(
                    factory = { ctx ->
                        VideoView(ctx).apply {
                            setVideoPath(file.absolutePath)
                            setOnPreparedListener { mp ->
                                totalDurMs = mp.duration.toLong().coerceAtLeast(1L)
                                start()
                                isPlaying = true
                            }
                            setOnCompletionListener {
                                isPlaying = false
                                currentPosMs = 0L
                                try { seekTo(0) } catch (_: Exception) {}
                            }
                            videoViewRef = this
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }

            if (!isPlaying && tempFile != null) {
                Surface(
                    color = Color.Black.copy(alpha = 0.62f),
                    shape = CircleShape,
                    modifier = Modifier.size(64.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Filled.PlayArrow,
                            contentDescription = "Play video",
                            tint = Color.White,
                            modifier = Modifier.size(36.dp)
                        )
                    }
                }
            }
        }

        // Playback controls bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.72f))
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = {
                    val vv = videoViewRef ?: return@IconButton
                    if (vv.isPlaying) {
                        vv.pause()
                        isPlaying = false
                    } else {
                        vv.start()
                        isPlaying = true
                    }
                },
                modifier = Modifier.testTag("video_play_pause_button")
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = if (isPlaying) "Pause" else "Play",
                    tint = Color.White
                )
            }
            Text(
                text = formatDuration(currentPosMs / 1000L),
                style = MaterialTheme.typography.labelSmall,
                color = Color.White
            )
            Slider(
                value = (currentPosMs.toFloat() / totalDurMs.coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f),
                onValueChange = { frac ->
                    val target = (frac * totalDurMs).toLong().coerceIn(0L, totalDurMs)
                    currentPosMs = target
                    try { videoViewRef?.seekTo(target.toInt()) } catch (_: Exception) {}
                },
                colors = SliderDefaults.colors(
                    thumbColor = MaterialTheme.colorScheme.primary,
                    activeTrackColor = MaterialTheme.colorScheme.primary,
                    inactiveTrackColor = Color.White.copy(alpha = 0.3f)
                ),
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 8.dp)
            )
            Text(
                text = formatDuration(totalDurMs / 1000L),
                style = MaterialTheme.typography.labelSmall,
                color = Color.White
            )
        }
    }
}

/**
 * Full-screen dialog wrapping EncryptedVideoPlayerSurface.
 */
@Composable
fun EncryptedVideoPlayerDialog(
    videoBytes: ByteArray,
    cacheKey: String,
    caption: String,
    senderName: String,
    blockScreenshots: Boolean = false,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            securePolicy = if (blockScreenshots) SecureFlagPolicy.SecureOn else SecureFlagPolicy.Inherit
        )
    ) {
        if (blockScreenshots) {
            val view = LocalView.current
            DisposableEffect(view) {
                val window = (view.parent as? DialogWindowProvider)?.window
                val hadSecure = ((window?.attributes?.flags ?: 0) and WindowManager.LayoutParams.FLAG_SECURE) != 0
                window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                onDispose {
                    if (!hadSecure) {
                        window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    }
                }
            }
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .testTag("video_viewer_dialog")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.72f))
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("close_media_viewer_button")
                ) {
                    Icon(Icons.Filled.Close, contentDescription = "Close video", tint = Color.White)
                }
                Spacer(modifier = Modifier.width(6.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(senderName, style = MaterialTheme.typography.titleMedium, color = Color.White)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Filled.Lock,
                            contentDescription = null,
                            tint = Color(0xFF4ADE80),
                            modifier = Modifier.size(12.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Original quality (${formatByteSize(videoBytes.size.toLong())}) • E2EE video",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.78f)
                        )
                    }
                }
            }

            EncryptedVideoPlayerSurface(
                videoBytes = videoBytes,
                cacheKey = cacheKey,
                modifier = Modifier.weight(1f)
            )

            if (caption.isNotBlank() && !caption.startsWith("Video")) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.8f))
                        .padding(horizontal = 20.dp, vertical = 12.dp)
                ) {
                    Text(caption, style = MaterialTheme.typography.bodyLarge, color = Color.White)
                }
            }
        }
    }
}

/**
 * Preview & caption dialog shown before encrypting and sending a photo or short video clip.
 */
@Composable
fun MediaCaptionPreviewDialog(
    draft: PendingMediaDraft,
    initialCaption: String,
    initialViewOnce: Boolean,
    onDismiss: () -> Unit,
    onSend: (caption: String, viewOnce: Boolean) -> Unit
) {
    var caption by remember { mutableStateOf(initialCaption) }
    var viewOnce by remember { mutableStateOf(initialViewOnce) }
    val previewBitmap by androidx.compose.runtime.produceState<androidx.compose.ui.graphics.ImageBitmap?>(
        initialValue = null,
        key1 = draft
    ) {
        val raw = if (draft.messageType == "IMAGE") draft.bytes else draft.thumbnailBytes
        if (raw == null) return@produceState
        value = withContext(Dispatchers.Default) {
            decodePreviewBitmapSafe(raw, maxDim = 960)?.asImageBitmap()
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.background,
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .testTag("media_caption_preview_dialog")
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Filled.Lock,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (draft.messageType == "VIDEO") {
                                "Send encrypted clip (${formatDuration(draft.durationSec)})"
                            } else {
                                "Send encrypted photo"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, contentDescription = "Cancel")
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(230.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF102027)),
                    contentAlignment = Alignment.Center
                ) {
                    val draftBmp = previewBitmap
                    if (draftBmp != null) {
                        Image(
                            bitmap = draftBmp,
                            contentDescription = "Media preview",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    if (draft.messageType == "VIDEO") {
                        Surface(
                            color = Color.Black.copy(alpha = 0.6f),
                            shape = CircleShape,
                            modifier = Modifier.size(52.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Filled.PlayArrow,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(30.dp)
                                )
                            }
                        }
                    }
                    Surface(
                        color = Color.Black.copy(alpha = 0.6f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(8.dp)
                    ) {
                        Text(
                            text = "Original • ${formatByteSize(draft.bytes.size.toLong())}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = caption,
                        onValueChange = { caption = it },
                        placeholder = { Text("Add a caption...") },
                        maxLines = 2,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("media_caption_input")
                    )
                    Surface(
                        color = if (viewOnce) LockAmber.copy(alpha = 0.25f) else MaterialTheme.colorScheme.surfaceVariant,
                        shape = CircleShape,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(48.dp)
                            .clickable { viewOnce = !viewOnce }
                            .testTag("media_preview_view_once_toggle")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Filled.LooksOne,
                                contentDescription = "Toggle view once",
                                tint = if (viewOnce) LockAmber else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Button(
                    onClick = { onSend(caption, viewOnce) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (viewOnce) LockAmber else MaterialTheme.colorScheme.primary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("media_preview_send_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (viewOnce) "Encrypt & Send View-Once" else "Encrypt & Send",
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}
