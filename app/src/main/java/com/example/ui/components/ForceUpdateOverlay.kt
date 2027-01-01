package com.example.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.data.model.AppUpdateConfig
import com.example.ui.theme.LockAmber

fun openSafeUpdateUrl(context: Context, url: String) {
    val clean = url.trim()
    if (!clean.startsWith("https://")) {
        Toast.makeText(
            context,
            "Ask the app admin to attach a valid https:// download link.",
            Toast.LENGTH_LONG
        ).show()
        return
    }
    try {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(clean)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    } catch (_: Exception) {
        Toast.makeText(context, "Could not open update link on this device.", Toast.LENGTH_SHORT).show()
    }
}

/**
 * Non-dismissible full-screen Force Update Gate. Blocks Back press and absorbs all taps
 * so the app cannot be used until the user installs the required update.
 */
@Composable
fun ForceUpdateGateScreen(
    config: AppUpdateConfig,
    isChecking: Boolean,
    isAppOwner: Boolean,
    onCheckAgain: () -> Unit,
    onOpenOwnerManage: () -> Unit = {}
) {
    val context = LocalContext.current

    // Strictly block back navigation while force update is required
    BackHandler(enabled = true) { /* Blocked intentionally until updated */ }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF0A1F24), Color(0xFF0B141A), Color(0xFF050A0D))
                )
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}
            )
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(24.dp)
            .testTag("force_update_blocking_screen"),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            color = Color(0xFF142128),
            shape = RoundedCornerShape(28.dp),
            tonalElevation = 8.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(76.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.SystemUpdate,
                        contentDescription = "Update required",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(40.dp)
                    )
                }

                Spacer(modifier = Modifier.height(18.dp))

                Text(
                    text = "Update Required",
                    style = MaterialTheme.typography.headlineSmall,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = "A newer version of BaatCheet is mandatory to continue using chats, Status, and calls.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color(0xFFB7C4CB),
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(16.dp))

                // Version comparison pill
                Surface(
                    color = Color(0xFF1F2E36),
                    shape = RoundedCornerShape(50)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "v${BuildConfig.VERSION_NAME}",
                            style = MaterialTheme.typography.labelLarge,
                            color = Color(0xFF94A3B8)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Icon(
                            imageVector = Icons.Filled.ArrowForward,
                            contentDescription = null,
                            tint = LockAmber,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "v${config.latestVersionName}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                if (config.releaseNotes.isNotBlank()) {
                    Spacer(modifier = Modifier.height(16.dp))
                    Surface(
                        color = Color(0xFF101A20),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text(
                                text = "What's new",
                                style = MaterialTheme.typography.labelMedium,
                                color = LockAmber,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = config.releaseNotes,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFFD8E1E6)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(22.dp))

                Button(
                    onClick = { openSafeUpdateUrl(context, config.downloadUrl) },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("force_update_download_button")
                ) {
                    Icon(
                        Icons.Filled.SystemUpdate,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (config.downloadUrl.isNotBlank()) "Update Now" else "Waiting for Download Link",
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedButton(
                    onClick = onCheckAgain,
                    enabled = !isChecking,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("force_update_recheck_button")
                ) {
                    if (isChecking) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(if (isChecking) "Checking..." else "Check Again")
                }

                if (isAppOwner) {
                    Spacer(modifier = Modifier.height(8.dp))
                    TextButton(
                        onClick = onOpenOwnerManage,
                        modifier = Modifier.testTag("force_update_owner_manage_button")
                    ) {
                        Text(
                            text = "Owner: Edit update settings",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF94A3B8)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun OptionalUpdateBanner(
    config: AppUpdateConfig,
    modifier: Modifier = Modifier,
    onDismiss: (() -> Unit)? = null
) {
    val context = LocalContext.current
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        shape = RoundedCornerShape(16.dp),
        tonalElevation = 4.dp,
        modifier = modifier
            .fillMaxWidth()
            .clickable { openSafeUpdateUrl(context, config.downloadUrl) }
            .testTag("optional_update_banner")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = if (onDismiss != null) 4.dp else 14.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Filled.SystemUpdate,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Update v${config.latestVersionName} available",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                if (config.releaseNotes.isNotBlank()) {
                    Text(
                        text = config.releaseNotes,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                        maxLines = 1
                    )
                }
            }
            Text(
                text = "Update",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 6.dp)
            )
            if (onDismiss != null) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("optional_update_dismiss_button")
                ) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = "Dismiss update banner",
                        tint = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PublishAppUpdateSheet(
    currentConfig: AppUpdateConfig?,
    myUsername: String = "",
    onDismiss: () -> Unit,
    onPublish: (
        latestVersionCode: Int,
        latestVersionName: String,
        minSupportedVersionCode: Int,
        forceUpdate: Boolean,
        releaseNotes: String,
        downloadUrl: String
    ) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isSharingApk by remember { mutableStateOf(false) }
    var versionCodeText by remember(currentConfig) {
        mutableStateOf(((currentConfig?.latestVersionCode ?: BuildConfig.VERSION_CODE).coerceAtLeast(BuildConfig.VERSION_CODE)).toString())
    }
    var versionName by remember(currentConfig) {
        mutableStateOf(currentConfig?.latestVersionName?.ifBlank { BuildConfig.VERSION_NAME } ?: BuildConfig.VERSION_NAME)
    }
    var minCodeText by remember(currentConfig) {
        mutableStateOf((currentConfig?.minSupportedVersionCode ?: BuildConfig.VERSION_CODE).toString())
    }
    var forceUpdate by remember(currentConfig) {
        mutableStateOf(currentConfig?.forceUpdate ?: true)
    }
    var downloadUrl by remember(currentConfig) {
        mutableStateOf(currentConfig?.downloadUrl.orEmpty())
    }
    var releaseNotes by remember(currentConfig) {
        mutableStateOf(currentConfig?.releaseNotes.orEmpty())
    }
    var validationError by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Push App Update (All Users)",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Your installed version: v${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE}). Set a higher build number only after uploading the new APK to your https:// link.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = versionCodeText,
                    onValueChange = { versionCodeText = it.filter(Char::isDigit) },
                    label = { Text("Latest build #") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = versionName,
                    onValueChange = { versionName = it },
                    label = { Text("Version name") },
                    placeholder = { Text("e.g. 2.1") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }

            OutlinedTextField(
                value = minCodeText,
                onValueChange = { minCodeText = it.filter(Char::isDigit) },
                label = { Text("Min required build #") },
                supportingText = { Text("Older builds will be blocked until updated") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Force update gate", style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = "Block app usage until user updates",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = forceUpdate,
                    onCheckedChange = { forceUpdate = it },
                    modifier = Modifier.testTag("publish_force_update_switch")
                )
            }

            OutlinedTextField(
                value = downloadUrl,
                onValueChange = { downloadUrl = it },
                label = { Text("APK / Play Store URL (https://)") },
                placeholder = { Text("https://github.com/.../BaatCheet.apk") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("publish_update_url_input")
            )

            OutlinedTextField(
                value = releaseNotes,
                onValueChange = { releaseNotes = it.take(600) },
                label = { Text("What's new") },
                placeholder = { Text("HD video calls, faster chat, bug fixes...") },
                minLines = 2,
                maxLines = 4,
                modifier = Modifier.fillMaxWidth()
            )

            validationError?.let { err ->
                Text(
                    text = err,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall
                )
            }

            Button(
                onClick = {
                    val latest = versionCodeText.toIntOrNull()
                    val min = minCodeText.toIntOrNull() ?: latest
                    val cleanUrl = downloadUrl.trim()
                    when {
                        latest == null || latest < 1 -> validationError = "Enter a valid latest build number."
                        versionName.trim().isEmpty() -> validationError = "Enter a valid version name."
                        cleanUrl.isNotEmpty() && !cleanUrl.startsWith("https://") ->
                            validationError = "Download link must start with https://"
                        else -> {
                            validationError = null
                            onPublish(
                                latest,
                                versionName.trim(),
                                (min ?: latest).coerceIn(1, latest),
                                forceUpdate,
                                releaseNotes.trim(),
                                cleanUrl
                            )
                        }
                    }
                },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("publish_update_submit_button")
            ) {
                Icon(Icons.Filled.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Push Update Live", fontWeight = FontWeight.Bold)
            }

            OutlinedButton(
                onClick = {
                    if (!isSharingApk) {
                        scope.launch {
                            isSharingApk = true
                            AppApkShareHelper.shareApk(context, myUsername, currentConfig)
                            isSharingApk = false
                        }
                    }
                },
                enabled = !isSharingApk,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("publish_update_share_apk_button")
            ) {
                if (isSharingApk) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(if (isSharingApk) "Preparing APK..." else "Share This APK (v${BuildConfig.VERSION_NAME})")
            }
        }
    }
}
