package com.example.ui.components

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.data.model.PublicProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import kotlin.math.abs

data class ProfilePhotoPreview(
    val name: String,
    val photoUrl: String = "",
    val uid: String = "",
    val subtitle: String = "",
    val isGroup: Boolean = false
)

private val ViewerPalette = listOf(
    Color(0xFF00A884),
    Color(0xFF2563EB),
    Color(0xFF7C3AED),
    Color(0xFFDB2777),
    Color(0xFFD97706),
    Color(0xFF0891B2),
    Color(0xFF059669),
    Color(0xFFE11D48)
)

@Composable
fun ProfilePhotoViewerDialog(
    preview: ProfilePhotoPreview,
    onFetchLatestProfile: (suspend (String) -> PublicProfile?)? = null,
    liveProfileFlow: Flow<PublicProfile?>? = null,
    onDismiss: () -> Unit
) {
    var liveProfile by remember(preview.uid) { mutableStateOf<PublicProfile?>(null) }
    var isRefreshing by remember(preview.uid) { mutableStateOf(false) }

    LaunchedEffect(preview.uid, liveProfileFlow) {
        if (preview.uid.isBlank() || preview.isGroup) return@LaunchedEffect
        if (liveProfileFlow != null) {
            isRefreshing = true
            liveProfileFlow.collect { updated ->
                if (updated != null) {
                    liveProfile = updated
                    isRefreshing = false
                }
            }
        } else if (onFetchLatestProfile != null) {
            isRefreshing = true
            liveProfile = try {
                onFetchLatestProfile(preview.uid)
            } catch (_: Exception) {
                null
            }
            isRefreshing = false
        }
    }

    val effectiveName = liveProfile?.displayName?.takeIf { it.isNotBlank() } ?: preview.name
    val effectivePhotoUrl = liveProfile?.photoUrl?.takeIf { it.isNotBlank() } ?: preview.photoUrl
    val effectiveSubtitle = remember(liveProfile, preview.subtitle) {
        val handle = liveProfile?.username?.takeIf { it.isNotBlank() }?.let { "@$it" }
        val status = when {
            liveProfile?.online == true -> "Online"
            else -> null
        }
        listOfNotNull(handle, status).joinToString(" • ").ifBlank { preview.subtitle }
    }
    val effectiveAbout = liveProfile?.about?.takeIf { it.isNotBlank() }.orEmpty()

    var scale by remember(effectivePhotoUrl) { mutableFloatStateOf(1f) }
    var offset by remember(effectivePhotoUrl) { mutableStateOf(Offset.Zero) }

    val isDataUri = effectivePhotoUrl.startsWith("data:image/")
    val decodedBitmap by produceState<ImageBitmap?>(initialValue = null, key1 = effectivePhotoUrl) {
        if (!isDataUri) {
            value = null
            return@produceState
        }
        value = withContext(Dispatchers.Default) {
            try {
                val b64 = effectivePhotoUrl.substringAfter("base64,", "")
                if (b64.isNotEmpty()) {
                    val bytes = Base64.decode(b64, Base64.DEFAULT)
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                } else null
            } catch (_: Exception) {
                null
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        BackHandler { onDismiss() }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .testTag("profile_photo_viewer_dialog")
        ) {
            // Zoomable & pannable main photo stage
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(effectivePhotoUrl) {
                        detectTapGestures(
                            onDoubleTap = {
                                if (scale > 1.2f) {
                                    scale = 1f
                                    offset = Offset.Zero
                                } else {
                                    scale = 2.5f
                                }
                            }
                        )
                    }
                    .pointerInput(effectivePhotoUrl) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val nextScale = (scale * zoom).coerceIn(1f, 4f)
                            if (nextScale <= 1.01f) {
                                scale = 1f
                                offset = Offset.Zero
                            } else {
                                val maxPanX = (size.width * (nextScale - 1f)) / 2f
                                val maxPanY = (size.height * (nextScale - 1f)) / 2f
                                scale = nextScale
                                offset = Offset(
                                    x = (offset.x + pan.x).coerceIn(-maxPanX, maxPanX),
                                    y = (offset.y + pan.y).coerceIn(-maxPanY, maxPanY)
                                )
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                val bmp = decodedBitmap
                when {
                    effectivePhotoUrl.isNotBlank() && !preview.isGroup && isDataUri && bmp != null -> {
                        Image(
                            bitmap = bmp,
                            contentDescription = "$effectiveName profile photo",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer {
                                    scaleX = scale
                                    scaleY = scale
                                    translationX = offset.x
                                    translationY = offset.y
                                }
                        )
                    }
                    effectivePhotoUrl.isNotBlank() && !preview.isGroup && isDataUri && bmp == null -> {
                        CircularProgressIndicator(color = Color.White)
                    }
                    effectivePhotoUrl.isNotBlank() && !preview.isGroup -> {
                        AsyncImage(
                            model = effectivePhotoUrl,
                            contentDescription = "$effectiveName profile photo",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer {
                                    scaleX = scale
                                    scaleY = scale
                                    translationX = offset.x
                                    translationY = offset.y
                                }
                        )
                    }
                    else -> {
                        val bg = ViewerPalette[abs(effectiveName.hashCode()) % ViewerPalette.size]
                        val initials = effectiveName.trim()
                            .split(Regex("\\s+"))
                            .filter { it.isNotEmpty() }
                            .take(2)
                            .joinToString("") { it.first().uppercaseChar().toString() }
                            .ifEmpty { "B" }
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier.padding(horizontal = 32.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.72f)
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(28.dp))
                                    .background(bg),
                                contentAlignment = Alignment.Center
                            ) {
                                if (preview.isGroup) {
                                    Icon(
                                        imageVector = Icons.Filled.Group,
                                        contentDescription = "$effectiveName group",
                                        tint = Color.White,
                                        modifier = Modifier.size(96.dp)
                                    )
                                } else {
                                    Text(
                                        text = initials,
                                        color = Color.White,
                                        style = MaterialTheme.typography.displayLarge,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(16.dp))
                            Text(
                                text = if (preview.isGroup) "Group profile photo" else "No profile photo yet",
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White.copy(alpha = 0.72f)
                            )
                        }
                    }
                }
            }

            // Top chrome bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Black.copy(alpha = 0.8f), Color.Transparent)
                        )
                    )
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(horizontal = 6.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("profile_photo_viewer_close")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Close profile photo",
                        tint = Color.White
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = effectiveName,
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (effectiveSubtitle.isNotBlank()) {
                        Text(
                            text = effectiveSubtitle,
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.78f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (isRefreshing) {
                    CircularProgressIndicator(
                        modifier = Modifier
                            .padding(end = 14.dp)
                            .size(18.dp),
                        strokeWidth = 2.dp,
                        color = Color.White.copy(alpha = 0.85f)
                    )
                }
            }

            // Bottom about / encryption hint
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.82f))
                        )
                    )
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (effectiveAbout.isNotBlank()) {
                    Surface(
                        color = Color.White.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = effectiveAbout,
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Lock,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.65f),
                        modifier = Modifier.size(12.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (effectivePhotoUrl.isNotBlank() && !preview.isGroup) {
                            "Pinch or double-tap to zoom"
                        } else {
                            "BaatCheet profile"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.72f)
                    )
                }
            }
        }
    }
}
