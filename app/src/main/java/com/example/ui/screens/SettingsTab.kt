package com.example.ui.screens

import android.app.Activity
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AlternateEmail
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SendToMobile
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.data.firebase.BaatCheetRepository
import com.example.data.firebase.PushRelayConfig
import com.example.data.model.AppUpdateConfig
import com.example.data.model.LockedToneState
import com.example.data.model.PrivateProfile
import com.example.data.model.PublicProfile
import com.example.data.model.UsernameAvailability
import com.example.data.preferences.ToneLockManager
import com.example.ui.components.AppApkShareHelper
import com.example.ui.components.ProfilePhotoPreview
import com.example.ui.components.UserAvatar
import com.example.ui.components.compressAvatarUriToDataUrl
import com.example.ui.components.formatByteSize
import com.example.ui.theme.LockAmber
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsTab(
    publicProfile: PublicProfile?,
    privateProfile: PrivateProfile?,
    darkMode: Boolean,
    lockedTone: LockedToneState,
    usernameAvailability: UsernameAvailability,
    isClaimingUsername: Boolean,
    usernameClaimError: String?,
    isUpdatingPhoto: Boolean = false,
    onCheckUsername: (String) -> Unit,
    onClaimUsername: (String, () -> Unit) -> Unit,
    onResetUsernameCheck: () -> Unit,
    onToggleDarkMode: (Boolean) -> Unit,
    onUpdateProfile: (name: String, about: String) -> Unit,
    onUpdateProfilePhoto: (photoDataUrl: String) -> Unit = {},
    onLockTonePermanently: (key: String, title: String, uriString: String) -> Unit,
    appUpdateConfig: AppUpdateConfig? = null,
    isCheckingUpdate: Boolean = false,
    isAppOwner: Boolean = false,
    onCheckForUpdate: () -> Unit = {},
    onOpenOwnerPublishUpdate: () -> Unit = {},
    onViewProfilePhoto: (ProfilePhotoPreview) -> Unit = {},
    realtimeBackgroundEnabled: Boolean = false,
    onToggleRealtimeBackground: (Boolean) -> Unit = {},
    pushRelayConfig: PushRelayConfig = PushRelayConfig(),
    isSavingPushRelay: Boolean = false,
    onSavePushRelay: (url: String, enabled: Boolean) -> Unit = { _, _ -> },
    onTestPushRelay: (url: String) -> Unit = {},
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isSharingApk by remember { mutableStateOf(false) }
    val apkSizeBytes = remember(context) { AppApkShareHelper.getInstalledApkSizeBytes(context) }
    var showEditProfile by remember { mutableStateOf(false) }
    var showPhotoSheet by remember { mutableStateOf(false) }
    var isProcessingPhoto by remember { mutableStateOf(false) }
    var showChangeUsername by remember { mutableStateOf(false) }
    var editName by remember(publicProfile) { mutableStateOf(publicProfile?.displayName.orEmpty()) }
    var editAbout by remember(publicProfile) { mutableStateOf(publicProfile?.about.orEmpty()) }
    var newUsername by remember(publicProfile?.username) { mutableStateOf(publicProfile?.username.orEmpty()) }

    val avatarBusy = isUpdatingPhoto || isProcessingPhoto

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                isProcessingPhoto = true
                val dataUrl = withContext(Dispatchers.IO) {
                    compressAvatarUriToDataUrl(context, uri, sizePx = 384)
                }
                isProcessingPhoto = false
                if (dataUrl != null) {
                    onUpdateProfilePhoto(dataUrl)
                    showPhotoSheet = false
                } else {
                    Toast.makeText(
                        context,
                        context.getString(R.string.profile_photo_error),
                        Toast.LENGTH_SHORT
                    ).show()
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
                title = { Text("Settings", style = MaterialTheme.typography.titleLarge) }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Profile Card
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showEditProfile = true }
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(68.dp)
                                .clip(CircleShape)
                                .clickable(enabled = !avatarBusy) { showPhotoSheet = true }
                                .testTag("settings_avatar_picker_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            UserAvatar(
                                name = publicProfile?.displayName ?: "User",
                                photoUrl = publicProfile?.photoUrl.orEmpty(),
                                size = 64.dp,
                                online = false
                            )
                            if (avatarBusy) {
                                Box(
                                    modifier = Modifier
                                        .size(64.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.45f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(22.dp),
                                        strokeWidth = 2.5.dp,
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                }
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(26.dp)
                                        .align(Alignment.BottomEnd)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.surfaceVariant)
                                        .padding(2.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primary),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.PhotoCamera,
                                        contentDescription = stringResource(R.string.profile_photo_change_cd),
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = publicProfile?.displayName ?: "Loading...",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            publicProfile?.username?.takeIf { it.isNotBlank() }?.let { handle ->
                                Text(
                                    text = "@$handle",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Text(
                                text = publicProfile?.about ?: "Hey there! I am using BaatCheet.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            privateProfile?.email?.takeIf { it.isNotBlank() }?.let { email ->
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = email,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        IconButton(onClick = { showEditProfile = true }) {
                            Icon(Icons.Filled.Edit, contentDescription = "Edit profile")
                        }
                    }
                    publicProfile?.username?.takeIf { it.isNotBlank() }?.let { handle ->
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(
                                onClick = {
                                    newUsername = handle
                                    onResetUsernameCheck()
                                    showChangeUsername = true
                                },
                                modifier = Modifier.testTag("change_username_button")
                            ) {
                                Icon(Icons.Filled.AlternateEmail, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Change username")
                            }
                            TextButton(
                                onClick = {
                                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(
                                            Intent.EXTRA_TEXT,
                                            AppApkShareHelper.buildInviteMessage(context, handle, appUpdateConfig)
                                        )
                                    }
                                    context.startActivity(Intent.createChooser(sendIntent, "Share @username"))
                                },
                                modifier = Modifier.testTag("share_username_button")
                            ) {
                                Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Share @$handle")
                            }
                        }
                    }
                }
            }

            // Refer & Share APK Card
            item {
                val myHandle = publicProfile?.username.orEmpty()
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("refer_apk_card")
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.SendToMobile,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = stringResource(R.string.refer_apk_title),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    if (apkSizeBytes > 0L) {
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Surface(
                                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                            shape = RoundedCornerShape(8.dp)
                                        ) {
                                            Text(
                                                text = formatByteSize(apkSizeBytes),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = stringResource(R.string.refer_apk_subtitle),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        val hasNewerRemote = AppApkShareHelper.isRemoteUpdateNewer(appUpdateConfig)
                        if (hasNewerRemote && appUpdateConfig != null) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Surface(
                                color = MaterialTheme.colorScheme.tertiaryContainer,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "v${appUpdateConfig.latestVersionName} link will be included automatically when sharing.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = {
                                    if (!isSharingApk) {
                                        scope.launch {
                                            isSharingApk = true
                                            AppApkShareHelper.shareApk(context, myHandle, appUpdateConfig)
                                            isSharingApk = false
                                        }
                                    }
                                },
                                enabled = !isSharingApk,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("settings_share_apk_button")
                            ) {
                                if (isSharingApk) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                } else {
                                    Icon(
                                        Icons.Filled.SendToMobile,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (isSharingApk) "Preparing..." else stringResource(R.string.share_apk_button),
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            OutlinedButton(
                                onClick = { AppApkShareHelper.shareInviteText(context, myHandle, appUpdateConfig) },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("settings_share_invite_button")
                            ) {
                                Icon(
                                    Icons.Filled.Share,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    if (hasNewerRemote && appUpdateConfig != null) "v${appUpdateConfig.latestVersionName} Link"
                                    else stringResource(R.string.share_invite_button)
                                )
                            }
                        }
                    }
                }
            }

            // Signature Feature: Permanently Locked Notification Tone Studio
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = if (lockedTone.isLocked) {
                            MaterialTheme.colorScheme.tertiaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        }
                    ),
                    shape = RoundedCornerShape(22.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            width = 1.5.dp,
                            color = if (lockedTone.isLocked) LockAmber.copy(alpha = 0.7f)
                            else MaterialTheme.colorScheme.outlineVariant,
                            shape = RoundedCornerShape(22.dp)
                        )
                ) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (lockedTone.isLocked) LockAmber.copy(alpha = 0.22f)
                                        else MaterialTheme.colorScheme.primaryContainer
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (lockedTone.isLocked) Icons.Filled.Lock else Icons.Filled.NotificationsActive,
                                    contentDescription = null,
                                    tint = if (lockedTone.isLocked) LockAmber else MaterialTheme.colorScheme.primary
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (lockedTone.isLocked) {
                                        stringResource(R.string.tone_locked_title)
                                    } else {
                                        "Set Permanent Notification Tone"
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (lockedTone.isLocked) MaterialTheme.colorScheme.onTertiaryContainer
                                    else MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = if (lockedTone.isLocked) {
                                        stringResource(R.string.tone_locked_subtitle)
                                    } else {
                                        "Choose carefully! Once locked, this tone cannot be changed."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (lockedTone.isLocked) MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.85f)
                                    else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        // Unchangeable Golden Global Locked Tone Card
                        Surface(
                            color = MaterialTheme.colorScheme.background.copy(alpha = 0.35f),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("locked_tone_status_card")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Filled.MusicNote, contentDescription = null, tint = LockAmber)
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = ToneLockManager.GLOBAL_TONE_TITLE,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer
                                    )
                                    Text(
                                        text = "Active for messages, calls & all alerts",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.8f)
                                    )
                                }
                                IconButton(
                                    onClick = { ToneLockManager.playGlobalToneOnce(context, bypassDebounce = true) },
                                    modifier = Modifier.testTag("play_locked_tone_button")
                                ) {
                                    Icon(Icons.Filled.PlayArrow, contentDescription = "Play locked tone", tint = LockAmber)
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Surface(
                            color = LockAmber.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Filled.Lock, contentDescription = null, tint = LockAmber, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Locked everywhere • Cannot be changed",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                            }
                        }
                    }
                }
            }

            // Background Alerts & Privacy Control Card
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("background_alerts_card")
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.NotificationsActive,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = "Background Alerts",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Surface(
                                        color = if (realtimeBackgroundEnabled) {
                                            MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                        } else {
                                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                                        },
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        Text(
                                            text = if (realtimeBackgroundEnabled) "Real-time" else "Private Mode",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (realtimeBackgroundEnabled) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.onSurfaceVariant,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = "Instant calls & messages when closed",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = realtimeBackgroundEnabled,
                                onCheckedChange = onToggleRealtimeBackground,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                                    checkedTrackColor = MaterialTheme.colorScheme.primary
                                ),
                                modifier = Modifier.testTag("realtime_bg_alerts_switch")
                            )
                        }

                        Surface(
                            color = MaterialTheme.colorScheme.background.copy(alpha = 0.4f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = if (realtimeBackgroundEnabled) {
                                    "Keeps a lightweight listener active when closed so calls ring immediately and messages arrive right away. Never uses mic, camera, or location unless you're in a call. Tap 'Turn off' on the notification anytime."
                                } else {
                                    "App stops completely when closed — no background 'Active app' indicator. Checks for new messages quietly every ~15 min. Live calls ring when the app is open (or turn this ON for instant calls)."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(12.dp)
                            )
                        }

                        TextButton(
                            onClick = {
                                try {
                                    val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                        }
                                    } else {
                                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                            data = Uri.parse("package:${context.packageName}")
                                        }
                                    }
                                    context.startActivity(intent)
                                } catch (_: Exception) {
                                }
                            },
                            modifier = Modifier.testTag("system_notif_settings_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.NotificationsActive,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("System notification settings")
                        }

                        if (pushRelayConfig.enabled && pushRelayConfig.workerUrl.startsWith("https://")) {
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.CheckCircle,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Instant Push Relay active (0% background running)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }

                        if (isAppOwner) {
                            var workerUrlInput by remember(pushRelayConfig.workerUrl) {
                                mutableStateOf(pushRelayConfig.workerUrl)
                            }
                            var relayEnabledInput by remember(pushRelayConfig.enabled) {
                                mutableStateOf(pushRelayConfig.enabled)
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Text(
                                text = "Owner Setup: Cloudflare Push Relay (Free)",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "Paste your deployed Cloudflare Worker HTTPS URL below to turn on instant closed-app notifications for all users (no rebuild needed).",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            OutlinedTextField(
                                value = workerUrlInput,
                                onValueChange = { workerUrlInput = it },
                                label = { Text("Worker URL (https://...workers.dev)") },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("push_relay_url_input")
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Enable Push Relay for all users",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Switch(
                                    checked = relayEnabledInput,
                                    onCheckedChange = { relayEnabledInput = it },
                                    modifier = Modifier.testTag("push_relay_enable_switch")
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { onTestPushRelay(workerUrlInput) },
                                    enabled = !isSavingPushRelay && workerUrlInput.trim().startsWith("https://"),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("push_relay_test_button")
                                ) {
                                    Text("Test")
                                }
                                Button(
                                    onClick = { onSavePushRelay(workerUrlInput, relayEnabledInput) },
                                    enabled = !isSavingPushRelay,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("push_relay_save_button")
                                ) {
                                    Text(if (isSavingPushRelay) "Saving..." else "Save Live")
                                }
                            }
                        }
                    }
                }
            }

            // Appearance & Privacy Card
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Filled.DarkMode, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Dark Mode", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    if (darkMode) "WhatsApp-style obsidian dark theme" else "Clean light theme",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = darkMode,
                                onCheckedChange = onToggleDarkMode,
                                colors = SwitchDefaults.colors(checkedThumbColor = MaterialTheme.colorScheme.onPrimary, checkedTrackColor = MaterialTheme.colorScheme.primary),
                                modifier = Modifier.testTag("dark_mode_switch")
                            )
                        }

                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant,
                            modifier = Modifier.padding(vertical = 12.dp)
                        )

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text("End-to-End Encryption", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "ECDH P-256 + AES-256-GCM. Private key stored in Android Keystore.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // App Updates Card (Check live update + Owner Push Update)
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Filled.SendToMobile,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("App Updates", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                val statusLine = when {
                                    appUpdateConfig != null && BuildConfig.VERSION_CODE < appUpdateConfig.latestVersionCode ->
                                        "Installed v${BuildConfig.VERSION_NAME} • New v${appUpdateConfig.latestVersionName} available"
                                    else ->
                                        "Installed v${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE}) • Up to date"
                                }
                                Text(
                                    text = statusLine,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        val hasDownloadableUpdate = appUpdateConfig != null &&
                            BuildConfig.VERSION_CODE < appUpdateConfig.latestVersionCode &&
                            appUpdateConfig.downloadUrl.trim().startsWith("https://")
                        if (hasDownloadableUpdate && appUpdateConfig != null) {
                            Button(
                                onClick = {
                                    com.example.ui.components.openSafeUpdateUrl(context, appUpdateConfig.downloadUrl)
                                },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("settings_update_now_button")
                            ) {
                                Text(
                                    text = "Update Now (v${appUpdateConfig.latestVersionName})",
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = onCheckForUpdate,
                                enabled = !isCheckingUpdate,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("settings_check_update_button")
                            ) {
                                Text(if (isCheckingUpdate) "Checking..." else "Check Update")
                            }
                            if (isAppOwner) {
                                Button(
                                    onClick = onOpenOwnerPublishUpdate,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("settings_push_update_button")
                                ) {
                                    Text("Push Update")
                                }
                            }
                        }
                    }
                }
            }

            // Sign Out button
            item {
                OutlinedButton(
                    onClick = onSignOut,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("sign_out_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Sign out of Google")
                }
            }
        }
    }

    if (showPhotoSheet) {
        val currentPhotoUrl = publicProfile?.photoUrl.orEmpty()
        ModalBottomSheet(
            onDismissRequest = { if (!avatarBusy) showPhotoSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = stringResource(R.string.profile_photo_sheet_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(18.dp))
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(enabled = !avatarBusy) {
                            showPhotoSheet = false
                            onViewProfilePhoto(
                                ProfilePhotoPreview(
                                    name = publicProfile?.displayName ?: "User",
                                    photoUrl = currentPhotoUrl,
                                    uid = publicProfile?.uid.orEmpty(),
                                    subtitle = publicProfile?.username?.takeIf { it.isNotBlank() }?.let { "@$it" }.orEmpty()
                                )
                            )
                        }
                        .testTag("settings_preview_full_photo_button")
                ) {
                    UserAvatar(
                        name = publicProfile?.displayName ?: "User",
                        photoUrl = currentPhotoUrl,
                        size = 112.dp,
                        online = false
                    )
                    if (avatarBusy) {
                        Box(
                            modifier = Modifier
                                .size(112.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.45f)),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(
                                color = MaterialTheme.colorScheme.onPrimary,
                                strokeWidth = 3.dp
                            )
                        }
                    }
                }
                if (currentPhotoUrl.isNotBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    TextButton(
                        onClick = {
                            showPhotoSheet = false
                            onViewProfilePhoto(
                                ProfilePhotoPreview(
                                    name = publicProfile?.displayName ?: "User",
                                    photoUrl = currentPhotoUrl,
                                    uid = publicProfile?.uid.orEmpty(),
                                    subtitle = publicProfile?.username?.takeIf { it.isNotBlank() }?.let { "@$it" }.orEmpty()
                                )
                            )
                        },
                        enabled = !avatarBusy,
                        modifier = Modifier.testTag("view_profile_photo_button")
                    ) {
                        Text("View full photo")
                    }
                }
                Spacer(modifier = Modifier.height(22.dp))
                Button(
                    onClick = {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    enabled = !avatarBusy,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("choose_profile_photo_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.PhotoLibrary,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (avatarBusy) "Saving..." else stringResource(R.string.profile_photo_choose_gallery),
                        fontWeight = FontWeight.SemiBold
                    )
                }
                if (currentPhotoUrl.isNotBlank()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = {
                            onUpdateProfilePhoto("")
                            showPhotoSheet = false
                        },
                        enabled = !avatarBusy,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.error
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("remove_profile_photo_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DeleteOutline,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.profile_photo_remove))
                    }
                }
            }
        }
    }

    if (showEditProfile) {
        AlertDialog(
            onDismissRequest = { showEditProfile = false },
            title = { Text("Edit Profile") },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            modifier = Modifier
                                .size(82.dp)
                                .clip(CircleShape)
                                .clickable(enabled = !avatarBusy) {
                                    showEditProfile = false
                                    showPhotoSheet = true
                                }
                                .testTag("edit_dialog_avatar_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            UserAvatar(
                                name = editName.ifBlank { publicProfile?.displayName ?: "User" },
                                photoUrl = publicProfile?.photoUrl.orEmpty(),
                                size = 78.dp,
                                online = false
                            )
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .align(Alignment.BottomEnd)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.surface)
                                    .padding(2.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.PhotoCamera,
                                    contentDescription = stringResource(R.string.profile_photo_change_cd),
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                        TextButton(
                            onClick = {
                                showEditProfile = false
                                showPhotoSheet = true
                            },
                            enabled = !avatarBusy,
                            modifier = Modifier.testTag("edit_dialog_change_photo_button")
                        ) {
                            Text("Change photo")
                        }
                    }
                    OutlinedTextField(
                        value = editName,
                        onValueChange = { editName = it },
                        label = { Text("Display name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = editAbout,
                        onValueChange = { editAbout = it },
                        label = { Text("About") },
                        maxLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (editName.isNotBlank()) onUpdateProfile(editName, editAbout)
                        showEditProfile = false
                    }
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showEditProfile = false }) { Text("Cancel") }
            }
        )
    }

    if (showChangeUsername) {
        val normalized = BaatCheetRepository.normalizeUsername(newUsername)
        val currentHandle = BaatCheetRepository.normalizeUsername(publicProfile?.username.orEmpty())
        val canSave = !isClaimingUsername &&
            normalized != currentHandle &&
            usernameAvailability is UsernameAvailability.Available &&
            usernameAvailability.username == normalized
        AlertDialog(
            onDismissRequest = {
                onResetUsernameCheck()
                showChangeUsername = false
            },
            title = { Text("Change unique @username") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Your old handle will be freed immediately and no two users can ever share the same username.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = newUsername,
                        onValueChange = { raw ->
                            val cleaned = raw.lowercase().filter { it.isLetterOrDigit() || it == '_' }.take(24)
                            newUsername = cleaned
                            onCheckUsername(cleaned)
                        },
                        label = { Text("New username") },
                        prefix = { Text("@", fontWeight = FontWeight.Bold) },
                        trailingIcon = {
                            when (usernameAvailability) {
                                is UsernameAvailability.Checking -> CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                is UsernameAvailability.Available -> Icon(Icons.Filled.CheckCircle, contentDescription = "Available", tint = MaterialTheme.colorScheme.primary)
                                is UsernameAvailability.Taken,
                                is UsernameAvailability.Invalid,
                                is UsernameAvailability.Error -> Icon(Icons.Filled.ErrorOutline, contentDescription = "Unavailable", tint = MaterialTheme.colorScheme.error)
                                UsernameAvailability.Idle -> Unit
                            }
                        },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("change_username_input")
                    )
                    when (usernameAvailability) {
                        is UsernameAvailability.Available -> if (normalized != currentHandle) {
                            Text("@$normalized is available!", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                        }
                        is UsernameAvailability.Taken -> Text("@${usernameAvailability.username} is already taken", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        is UsernameAvailability.Invalid -> Text(usernameAvailability.reason, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        is UsernameAvailability.Checking -> Text("Checking...", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        is UsernameAvailability.Error -> Text(usernameAvailability.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        UsernameAvailability.Idle -> Unit
                    }
                    if (!usernameClaimError.isNullOrBlank()) {
                        Text(usernameClaimError, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onClaimUsername(normalized) {
                            showChangeUsername = false
                        }
                    },
                    enabled = canSave,
                    modifier = Modifier.testTag("save_username_button")
                ) {
                    Text(if (isClaimingUsername) "Saving..." else "Claim")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        onResetUsernameCheck()
                        showChangeUsername = false
                    }
                ) { Text("Cancel") }
            }
        )
    }
}
