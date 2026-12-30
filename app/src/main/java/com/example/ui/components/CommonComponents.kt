package com.example.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.util.Base64
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.example.ui.theme.LockAmber
import com.example.ui.theme.ReadTickBlue
import com.example.ui.theme.ReadTickBlueLight
import com.google.firebase.Timestamp
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs

private val AvatarPalette = listOf(
    Color(0xFF00A884),
    Color(0xFF2563EB),
    Color(0xFF7C3AED),
    Color(0xFFDB2777),
    Color(0xFFD97706),
    Color(0xFF0891B2),
    Color(0xFF059669),
    Color(0xFFE11D48)
)

private val AvatarBitmapCache = LruCache<String, ImageBitmap>(40)

@Composable
fun UserAvatar(
    name: String,
    photoUrl: String = "",
    size: Dp = 48.dp,
    isGroup: Boolean = false,
    online: Boolean = false,
    statusRing: Boolean = false,
    modifier: Modifier = Modifier
) {
    val bgColor = AvatarPalette[abs(name.hashCode()) % AvatarPalette.size]
    val initials = name.trim()
        .split(Regex("\\s+"))
        .filter { it.isNotEmpty() }
        .take(2)
        .joinToString("") { it.first().uppercaseChar().toString() }
        .ifEmpty { "B" }

    Box(modifier = modifier.size(size)) {
        val ringModifier = if (statusRing) {
            Modifier
                .fillMaxSize()
                .border(
                    width = 2.5.dp,
                    brush = Brush.linearGradient(
                        listOf(
                            MaterialTheme.colorScheme.primary,
                            Color(0xFF25D366),
                            MaterialTheme.colorScheme.secondary
                        )
                    ),
                    shape = CircleShape
                )
                .padding(3.dp)
        } else {
            Modifier.fillMaxSize()
        }

        Box(
            modifier = ringModifier
                .clip(CircleShape)
                .background(if (isGroup) MaterialTheme.colorScheme.primaryContainer else bgColor),
            contentAlignment = Alignment.Center
        ) {
            if (photoUrl.isNotBlank() && !isGroup) {
                val isDataUri = photoUrl.startsWith("data:image/")
                val cacheKey = remember(photoUrl) {
                    if (isDataUri) "${photoUrl.length}_${photoUrl.hashCode()}" else ""
                }
                val decodedDataBitmap by produceState<ImageBitmap?>(
                    initialValue = if (isDataUri) AvatarBitmapCache.get(cacheKey) else null,
                    key1 = photoUrl
                ) {
                    if (!isDataUri) {
                        value = null
                        return@produceState
                    }
                    AvatarBitmapCache.get(cacheKey)?.let {
                        value = it
                        return@produceState
                    }
                    value = withContext(Dispatchers.Default) {
                        try {
                            val b64 = photoUrl.substringAfter("base64,", "")
                            if (b64.isNotEmpty()) {
                                val bytes = Base64.decode(b64, Base64.DEFAULT)
                                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                                    ?.also { AvatarBitmapCache.put(cacheKey, it) }
                            } else null
                        } catch (_: Exception) {
                            null
                        }
                    }
                }
                val avatarBmp = decodedDataBitmap
                if (avatarBmp != null) {
                    Image(
                        bitmap = avatarBmp,
                        contentDescription = "$name avatar",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else if (!photoUrl.startsWith("data:image/")) {
                    AsyncImage(
                        model = photoUrl,
                        contentDescription = "$name avatar",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Text(
                        text = initials,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        style = if (size >= 56.dp) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleSmall
                    )
                }
            } else if (isGroup) {
                Icon(
                    imageVector = Icons.Filled.Group,
                    contentDescription = "$name group",
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(size * 0.52f)
                )
            } else {
                Text(
                    text = initials,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    style = if (size >= 56.dp) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleSmall
                )
            }
        }

        if (online && !isGroup) {
            Box(
                modifier = Modifier
                    .size(13.dp)
                    .align(Alignment.BottomEnd)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.background)
                    .padding(2.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF25D366))
            )
        }
    }
}

@Composable
fun MessageStatusTicks(
    status: String,
    tintOverride: Color? = null,
    size: Dp = 16.dp,
    modifier: Modifier = Modifier
) {
    val isDarkSurface = MaterialTheme.colorScheme.surface.red < 0.5f
    val icon = if (status == "SENT") Icons.Filled.Done else Icons.Filled.DoneAll
    val tint = tintOverride ?: when (status) {
        "READ" -> if (isDarkSurface) ReadTickBlue else ReadTickBlueLight
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val description = when (status) {
        "READ" -> "Read"
        "DELIVERED" -> "Delivered"
        "SENT" -> "Sent"
        else -> status.lowercase()
    }
    Icon(
        imageVector = icon,
        contentDescription = description,
        tint = tint,
        modifier = modifier.size(size)
    )
}

@Composable
fun E2eeBannerPill(
    text: String = "End-to-end encrypted with AES-256-GCM",
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.72f),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Filled.Lock,
                contentDescription = null,
                tint = LockAmber,
                modifier = Modifier.size(13.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onTertiaryContainer
            )
        }
    }
}

fun formatChatTime(timestamp: Timestamp?): String {
    if (timestamp == null) return ""
    val date = timestamp.toDate()
    val now = Calendar.getInstance()
    val cal = Calendar.getInstance().apply { time = date }
    return when {
        now.get(Calendar.YEAR) == cal.get(Calendar.YEAR) &&
            now.get(Calendar.DAY_OF_YEAR) == cal.get(Calendar.DAY_OF_YEAR) ->
            SimpleDateFormat("h:mm a", Locale.getDefault()).format(date)
        now.get(Calendar.YEAR) == cal.get(Calendar.YEAR) &&
            now.get(Calendar.DAY_OF_YEAR) - cal.get(Calendar.DAY_OF_YEAR) == 1 ->
            "Yesterday"
        else -> SimpleDateFormat("MMM d", Locale.getDefault()).format(date)
    }
}

fun formatMessageTime(timestamp: Timestamp?): String {
    if (timestamp == null) return "Now"
    return SimpleDateFormat("h:mm a", Locale.getDefault()).format(timestamp.toDate())
}

fun formatViewedDateTime(timestamp: Timestamp?): String {
    if (timestamp == null) return "Just now"
    val date = timestamp.toDate()
    val timeStr = SimpleDateFormat("h:mm a", Locale.getDefault()).format(date)
    val now = Calendar.getInstance()
    val cal = Calendar.getInstance().apply { time = date }
    return when {
        now.get(Calendar.YEAR) == cal.get(Calendar.YEAR) &&
            now.get(Calendar.DAY_OF_YEAR) == cal.get(Calendar.DAY_OF_YEAR) ->
            "Today, $timeStr"
        now.get(Calendar.YEAR) == cal.get(Calendar.YEAR) &&
            now.get(Calendar.DAY_OF_YEAR) - cal.get(Calendar.DAY_OF_YEAR) == 1 ->
            "Yesterday, $timeStr"
        else -> SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()).format(date)
    }
}

fun formatDuration(seconds: Long): String {
    val m = seconds / 60
    val s = seconds % 60
    return String.format(Locale.getDefault(), "%02d:%02d", m, s)
}

/**
 * Compresses a zero-permission Photo Picker URI into a lightweight JPEG ByteArray
 * safe for AES-256-GCM encryption inside Firestore documents (<= 240 KB).
 */
fun compressImageUri(context: Context, uri: Uri, maxDimension: Int = 720): ByteArray? {
    return try {
        val raw = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
        val decoded = BitmapFactory.decodeByteArray(raw, 0, raw.size) ?: return null
        val ratio = minOf(
            maxDimension.toFloat() / decoded.width.coerceAtLeast(1),
            maxDimension.toFloat() / decoded.height.coerceAtLeast(1),
            1f
        )
        val targetW = (decoded.width * ratio).toInt().coerceAtLeast(1)
        val targetH = (decoded.height * ratio).toInt().coerceAtLeast(1)
        val scaled = if (ratio < 1f) Bitmap.createScaledBitmap(decoded, targetW, targetH, true) else decoded
        var quality = 76
        var outBytes: ByteArray
        do {
            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
            outBytes = out.toByteArray()
            quality -= 12
        } while (outBytes.size > 210_000 && quality >= 30)
        if (scaled !== decoded) scaled.recycle()
        decoded.recycle()
        outBytes
    } catch (_: Exception) {
        null
    }
}

/**
 * Reads a zero-permission Photo Picker URI, applies EXIF orientation, center-crops
 * to a crisp square avatar (default 256×256), and encodes as a compact JPEG data URL
 * safe to store directly in Firestore (<= 90,000 chars).
 */
fun compressAvatarUriToDataUrl(
    context: Context,
    uri: Uri,
    sizePx: Int = 256
): String? {
    return try {
        val raw = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
        val orientation = try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            } ?: ExifInterface.ORIENTATION_NORMAL
        } catch (_: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        }

        val decoded = BitmapFactory.decodeByteArray(raw, 0, raw.size) ?: return null
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
        }
        val oriented = if (!matrix.isIdentity) {
            Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
                .also { if (it !== decoded) decoded.recycle() }
        } else decoded

        val side = minOf(oriented.width, oriented.height).coerceAtLeast(1)
        val x = ((oriented.width - side) / 2).coerceAtLeast(0)
        val y = ((oriented.height - side) / 2).coerceAtLeast(0)
        val square = Bitmap.createBitmap(oriented, x, y, side, side)
            .also { if (it !== oriented) oriented.recycle() }

        val scaled = if (side > sizePx) {
            Bitmap.createScaledBitmap(square, sizePx, sizePx, true)
                .also { if (it !== square) square.recycle() }
        } else square

        var quality = 80
        var b64: String
        do {
            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
            b64 = "data:image/jpeg;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
            quality -= 10
        } while (b64.length > 90_000 && quality >= 30)

        scaled.recycle()
        b64.takeIf { it.length <= 95_000 }
    } catch (_: Exception) {
        null
    }
}

fun parseHexColor(hex: String, fallback: Color = Color(0xFF005C4B)): Color {
    return try {
        Color(android.graphics.Color.parseColor(hex))
    } catch (_: Exception) {
        fallback
    }
}
