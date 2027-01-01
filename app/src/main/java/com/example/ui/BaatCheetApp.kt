package com.example.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.RadioButtonChecked
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.BuildConfig
import com.example.data.model.CallLog
import com.example.data.model.PublicProfile
import com.example.data.model.UiState
import com.example.data.notifications.BaatCheetMessagingService
import com.example.data.notifications.BaatCheetNotifyService
import com.example.data.notifications.BackgroundAlertsPrefs
import com.example.data.preferences.ToneLockManager
import com.example.ui.auth.signOutFromBaatCheet
import com.example.ui.components.ForceUpdateGateScreen
import com.example.ui.components.OptionalUpdateBanner
import com.example.ui.components.ProfilePhotoPreview
import com.example.ui.components.ProfilePhotoViewerDialog
import com.example.ui.components.PublishAppUpdateSheet
import com.example.ui.components.UserAvatar
import com.example.ui.screens.CallScreen
import com.example.ui.screens.CallsTab
import com.example.ui.screens.ChatRoomScreen
import com.example.ui.screens.ChatsTab
import com.example.ui.screens.NewChatScreen
import com.example.ui.screens.SettingsTab
import com.example.ui.screens.StatusTab
import com.example.ui.screens.UsernameSetupScreen
import com.example.ui.theme.CallGreen
import com.example.ui.theme.CallRed
import com.example.ui.viewmodel.BaatCheetViewModel

const val ROUTE_CHATS = "chats"
const val ROUTE_STATUS = "status"
const val ROUTE_CALLS = "calls"
const val ROUTE_SETTINGS = "settings"
const val ROUTE_CHAT_ROOM = "chat_room"
const val ROUTE_NEW_CHAT = "new_chat"

private data class MainTabItem(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

private val MainTabs = listOf(
    MainTabItem(ROUTE_CHATS, "Chats", Icons.AutoMirrored.Filled.Chat, Icons.AutoMirrored.Outlined.Chat),
    MainTabItem(ROUTE_STATUS, "Updates", Icons.Filled.RadioButtonChecked, Icons.Outlined.RadioButtonChecked),
    MainTabItem(ROUTE_CALLS, "Calls", Icons.Filled.Call, Icons.Outlined.Call),
    MainTabItem(ROUTE_SETTINGS, "Settings", Icons.Filled.Settings, Icons.Outlined.Settings)
)

@Composable
fun BaatCheetApp(
    viewModel: BaatCheetViewModel,
    currentUserId: String,
    darkMode: Boolean,
    pendingOpenChatId: String? = null,
    onConsumedOpenChatId: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }

    val publicProfile by viewModel.publicProfile.collectAsStateWithLifecycle()
    val privateProfile by viewModel.privateProfile.collectAsStateWithLifecycle()
    val profileReady by viewModel.profileReady.collectAsStateWithLifecycle()
    val profileSyncError by viewModel.profileSyncError.collectAsStateWithLifecycle()
    val usernameAvailability by viewModel.usernameAvailability.collectAsStateWithLifecycle()
    val claimingUsername by viewModel.claimingUsername.collectAsStateWithLifecycle()
    val usernameClaimError by viewModel.usernameClaimError.collectAsStateWithLifecycle()
    val isUpdatingProfilePhoto by viewModel.isUpdatingProfilePhoto.collectAsStateWithLifecycle()
    val searchedUser by viewModel.searchedUser.collectAsStateWithLifecycle()
    val usernameSearchLoading by viewModel.usernameSearchLoading.collectAsStateWithLifecycle()
    val usernameSearchError by viewModel.usernameSearchError.collectAsStateWithLifecycle()
    val messageSearchHits by viewModel.messageSearchHits.collectAsStateWithLifecycle()
    val isSearchingMessages by viewModel.isSearchingMessages.collectAsStateWithLifecycle()
    val chatsState by viewModel.chatRefs.collectAsStateWithLifecycle()
    val statusesState by viewModel.statuses.collectAsStateWithLifecycle()
    val statusViewersState by viewModel.selectedStatusViewers.collectAsStateWithLifecycle()
    val callsState by viewModel.calls.collectAsStateWithLifecycle()
    val lockedTone by viewModel.lockedTone.collectAsStateWithLifecycle()
    val appUpdateConfig by viewModel.appUpdateConfig.collectAsStateWithLifecycle()
    val isCheckingUpdate by viewModel.isCheckingUpdate.collectAsStateWithLifecycle()
    val pushRelayConfig by viewModel.pushRelayConfig.collectAsStateWithLifecycle()
    val isSavingPushRelay by viewModel.isSavingPushRelay.collectAsStateWithLifecycle()
    var showOwnerPublishSheet by remember { mutableStateOf(false) }
    var viewingProfilePhoto by remember { mutableStateOf<ProfilePhotoPreview?>(null) }

    val forceUpdateRequired = appUpdateConfig?.let { cfg ->
        BuildConfig.VERSION_CODE < cfg.minSupportedVersionCode ||
            (cfg.forceUpdate && BuildConfig.VERSION_CODE < cfg.latestVersionCode)
    } == true
    val optionalUpdateAvailable = !forceUpdateRequired && appUpdateConfig?.let { cfg ->
        BuildConfig.VERSION_CODE < cfg.latestVersionCode
    } == true
    var dismissedOptionalVersionCode by remember { mutableStateOf(-1) }
    LaunchedEffect(appUpdateConfig?.latestVersionCode, appUpdateConfig?.latestVersionName) {
        val cfg = appUpdateConfig ?: return@LaunchedEffect
        if (cfg.latestVersionCode > BuildConfig.VERSION_CODE) {
            val prefs = context.getSharedPreferences("baatcheet_updates", android.content.Context.MODE_PRIVATE)
            val notifiedCode = prefs.getInt("last_notified_version_code", -1)
            if (cfg.latestVersionCode > notifiedCode) {
                prefs.edit().putInt("last_notified_version_code", cfg.latestVersionCode).apply()
                ToneLockManager.postSystemAlertNotification(
                    context = context,
                    title = "BaatCheet v${cfg.latestVersionName} Update Available",
                    body = cfg.releaseNotes.ifBlank { "Open BaatCheet Settings to update to the latest version." }
                )
            }
        }
    }

    val selectedChatRef by viewModel.selectedChatRef.collectAsStateWithLifecycle()
    val selectedChatRoom by viewModel.selectedChatRoom.collectAsStateWithLifecycle()
    val selectedChatMembers by viewModel.selectedChatMembers.collectAsStateWithLifecycle()
    val selectedChatMessages by viewModel.selectedChatMessages.collectAsStateWithLifecycle()
    val liveProfiles by viewModel.liveProfiles.collectAsStateWithLifecycle()
    val activeCall by viewModel.activeCall.collectAsStateWithLifecycle()
    val activeCallSignals by viewModel.activeCallSignals.collectAsStateWithLifecycle()
    val incomingCall by viewModel.incomingCall.collectAsStateWithLifecycle()

    val recentContacts = remember(chatsState, liveProfiles, currentUserId) {
        (chatsState as? UiState.Success)?.data
            ?.filter { it.ref.chatType == "DIRECT" && it.ref.peerUid.isNotBlank() && it.ref.peerUid != currentUserId }
            ?.distinctBy { it.ref.peerUid }
            ?.map {
                val live = liveProfiles[it.ref.peerUid]
                live ?: PublicProfile(
                    id = it.ref.peerUid,
                    uid = it.ref.peerUid,
                    displayName = it.ref.title,
                    displayNameLower = it.ref.title.lowercase(),
                    photoUrl = it.ref.photoUrl,
                    publicKey = it.ref.peerPublicKey
                )
            }.orEmpty()
    }

    var startNewChatInGroupMode by remember { mutableStateOf(false) }

    // Sync background alert preference and request POST_NOTIFICATIONS once on Android 13+
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val realtimeBgEnabled by BackgroundAlertsPrefs.realtimeEnabledFlow.collectAsStateWithLifecycle()
    val notifPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        val started = lifecycleOwner.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)
        BackgroundAlertsPrefs.applyCurrentMode(context, canStartForeground = started)
    }
    LaunchedEffect(currentUserId) {
        BackgroundAlertsPrefs.isRealtimeBackgroundEnabled(context)
        androidx.compose.runtime.withFrameNanos { }
        kotlinx.coroutines.delay(450L)
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            ToneLockManager.createAllLockedChannels(context)
            BaatCheetMessagingService.syncCurrentToken(context)
        }
        val needsNotifPerm = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        if (needsNotifPerm) {
            kotlinx.coroutines.delay(350L)
            if (lifecycleOwner.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) {
                notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        } else {
            val started = lifecycleOwner.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)
            BackgroundAlertsPrefs.applyCurrentMode(context, canStartForeground = started)
        }
    }

    // Keep service aware of currently open chat so it never notifies for the chat you're reading
    LaunchedEffect(selectedChatRef?.chatId) {
        val openId = selectedChatRef?.chatId
        BaatCheetNotifyService.activeOpenChatId = openId
        if (!openId.isNullOrBlank()) {
            ToneLockManager.cancelChatNotification(context, openId)
        }
    }

    // Open exact chat when tapping a background or lock-screen notification
    LaunchedEffect(pendingOpenChatId) {
        if (!pendingOpenChatId.isNullOrBlank()) {
            viewModel.selectChat(pendingOpenChatId)
            navController.navigate(ROUTE_CHAT_ROOM) {
                launchSingleTop = true
            }
            onConsumedOpenChatId()
        }
    }

    // Loop global locked tone continuously whenever an incoming call is ringing
    androidx.compose.runtime.DisposableEffect(incomingCall?.id, activeCall?.id) {
        val ringingCall = if (activeCall == null) incomingCall else null
        if (ringingCall != null) {
            ToneLockManager.startCallRingtoneLoop(context)
            ToneLockManager.postIncomingCallNotification(context, ringingCall.callerName, ringingCall.callType)
        } else {
            ToneLockManager.stopCallRingtone()
            ToneLockManager.cancelIncomingCallNotification(context)
        }
        onDispose {
            ToneLockManager.stopCallRingtone()
            ToneLockManager.cancelIncomingCallNotification(context)
        }
    }

    // Play locked notification tone when total unread count increases (skip currently open chat)
    var lastUnreadTotal by remember { mutableLongStateOf(-1L) }
    LaunchedEffect(chatsState, lockedTone) {
        val state = chatsState
        if (state is UiState.Success) {
            val totalUnread = state.data.sumOf { if (it.ref.muted) 0L else it.ref.unreadCount }
            if (lastUnreadTotal >= 0L && totalUnread > lastUnreadTotal) {
                val newest = state.data.firstOrNull {
                    it.ref.unreadCount > 0L && !it.ref.muted && it.ref.chatId != selectedChatRef?.chatId
                }
                if (newest != null) {
                    ToneLockManager.postIncomingNotification(
                        context = context,
                        senderName = newest.ref.title,
                        messagePreview = newest.previewText.ifBlank { "New encrypted message" },
                        lockedTone = lockedTone,
                        chatId = newest.ref.chatId
                    )
                }
            }
            lastUnreadTotal = totalUnread
            BackgroundAlertsPrefs.recordUnreadSnapshot(context, currentUserId, state.data.map { it.ref })
        }
    }

    LaunchedEffect(Unit) {
        viewModel.toastEvents.collect { msg ->
            if (msg.contains("screenshot", ignoreCase = true)) {
                ToneLockManager.postSystemAlertNotification(context, "Screenshot Alert", msg)
            }
            snackbarHostState.showSnackbar(msg)
        }
    }

    val backStack by navController.currentBackStackEntryAsState()
    val currentDestination = backStack?.destination
    val showMainChrome = currentDestination?.route in MainTabs.map { it.route }

    val totalUnreadBadge = remember(chatsState) {
        (chatsState as? UiState.Success)?.data?.count { it.ref.unreadCount > 0L } ?: 0
    }

    // Never trap the user on an infinite startup spinner if network is slow or offline
    if (!profileReady || publicProfile == null) {
        var startupTimedOut by remember(currentUserId) { mutableStateOf(false) }
        LaunchedEffect(currentUserId, profileReady, publicProfile) {
            startupTimedOut = false
            if (publicProfile == null) {
                kotlinx.coroutines.delay(8_000L)
                if (publicProfile == null) {
                    startupTimedOut = true
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(horizontal = 28.dp),
            contentAlignment = Alignment.Center
        ) {
            if (profileSyncError != null || (profileReady && publicProfile == null) || startupTimedOut) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Unable to connect right now",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = profileSyncError ?: "Please check your internet connection and try again.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                    androidx.compose.material3.Button(
                        onClick = {
                            startupTimedOut = false
                            viewModel.retryProfileSync()
                        },
                        modifier = Modifier.testTag("startup_retry_button")
                    ) {
                        Text("Retry")
                    }
                    androidx.compose.material3.TextButton(
                        onClick = {
                            signOutFromBaatCheet(
                                context = context,
                                scope = scope,
                                onBeforeSignOut = { viewModel.goOfflineBeforeSignOut() }
                            )
                        },
                        modifier = Modifier.testTag("startup_sign_out_button")
                    ) {
                        Text("Sign out")
                    }
                }
            } else {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    Text(
                        text = "Opening BaatCheet...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        return
    }

    if (publicProfile?.username.isNullOrBlank()) {
        UsernameSetupScreen(
            suggestedUsername = remember { viewModel.suggestedUsername() },
            availability = usernameAvailability,
            isClaiming = claimingUsername,
            claimError = usernameClaimError,
            onInputChanged = { viewModel.checkUsernameAvailability(it) },
            onClaimClicked = { viewModel.claimUsername(it) },
            onSignOut = {
                signOutFromBaatCheet(
                    context = context,
                    scope = scope,
                    onBeforeSignOut = { viewModel.goOfflineBeforeSignOut() }
                )
            }
        )
        return
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            bottomBar = {
                if (showMainChrome && !useRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        windowInsets = WindowInsets.navigationBars
                    ) {
                        MainTabs.forEach { tab ->
                            val selected = currentDestination?.hierarchy?.any { it.route == tab.route } == true
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(tab.route) {
                                        popUpTo(ROUTE_CHATS) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = {
                                    Box {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = tab.label
                                        )
                                        if (tab.route == ROUTE_CHATS && totalUnreadBadge > 0) {
                                            Box(
                                                modifier = Modifier
                                                    .size(9.dp)
                                                    .align(Alignment.TopEnd)
                                                    .clip(CircleShape)
                                                    .background(MaterialTheme.colorScheme.primary)
                                            )
                                        }
                                    }
                                },
                                label = { Text(tab.label, style = MaterialTheme.typography.labelSmall) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    selectedTextColor = MaterialTheme.colorScheme.onBackground,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer
                                ),
                                modifier = Modifier.testTag("nav_tab_${tab.route}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (showMainChrome && useRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        Spacer(modifier = Modifier.weight(0.2f))
                        MainTabs.forEach { tab ->
                            val selected = currentDestination?.hierarchy?.any { it.route == tab.route } == true
                            NavigationRailItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(tab.route) {
                                        popUpTo(ROUTE_CHATS) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label) }
                            )
                        }
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = ROUTE_CHATS,
                    modifier = Modifier.weight(1f)
                ) {
                    composable(ROUTE_CHATS) {
                        ChatsTab(
                            currentUserId = currentUserId,
                            myUsername = publicProfile?.username.orEmpty(),
                            chatsState = chatsState,
                            recentContacts = recentContacts,
                            messageSearchHits = messageSearchHits,
                            isSearchingMessages = isSearchingMessages,
                            searchedUser = searchedUser,
                            isSearchingUser = usernameSearchLoading,
                            searchUserError = usernameSearchError,
                            lockedTone = lockedTone,
                            onSearchMessageHistory = { viewModel.searchMessageHistory(it) },
                            onClearMessageSearch = { viewModel.clearMessageSearch() },
                            onSearchUsername = { viewModel.searchUserByUsername(it) },
                            onClearUsernameSearch = { viewModel.clearUsernameSearch() },
                            onStartDirectChat = { peer ->
                                viewModel.clearUsernameSearch()
                                viewModel.clearMessageSearch()
                                viewModel.openDirectChat(peer) {
                                    navController.navigate(ROUTE_CHAT_ROOM)
                                }
                            },
                            onOpenChat = { chatId ->
                                viewModel.selectChat(chatId)
                                navController.navigate(ROUTE_CHAT_ROOM)
                            },
                            onNewChatClick = { groupMode ->
                                startNewChatInGroupMode = groupMode
                                navController.navigate(ROUTE_NEW_CHAT)
                            },
                            onTogglePin = { id, pin -> viewModel.togglePin(id, pin) },
                            onToggleMute = { id, mute -> viewModel.toggleMute(id, mute) },
                            onDeleteChat = { id ->
                                ToneLockManager.cancelChatNotification(context, id)
                                viewModel.deleteChat(id)
                            },
                            onToneLockClick = {
                                navController.navigate(ROUTE_SETTINGS) {
                                    popUpTo(ROUTE_CHATS) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            appUpdateConfig = appUpdateConfig,
                            onViewProfilePhoto = { preview -> viewingProfilePhoto = preview },
                            statusesState = statusesState,
                            onLoadStatusImage = { st -> viewModel.loadStatusImage(st) },
                            onMarkStatusViewed = { id -> viewModel.markStatusViewed(id) },
                            onDeleteStatus = { id -> viewModel.deleteStatus(id) },
                            onFetchLatestProfile = { uid -> viewModel.fetchLatestPublicProfile(uid) }
                        )
                    }

                    composable(ROUTE_NEW_CHAT) {
                        NewChatScreen(
                            currentUserId = currentUserId,
                            myUsername = publicProfile?.username.orEmpty(),
                            recentContacts = recentContacts,
                            searchedUser = searchedUser,
                            isSearching = usernameSearchLoading,
                            searchError = usernameSearchError,
                            initialGroupMode = startNewChatInGroupMode,
                            onSearchUsername = { viewModel.searchUserByUsername(it) },
                            onClearSearch = { viewModel.clearUsernameSearch() },
                            onBack = { navController.popBackStack() },
                            onStartDirectChat = { peer ->
                                viewModel.openDirectChat(peer) {
                                    navController.navigate(ROUTE_CHAT_ROOM) {
                                        popUpTo(ROUTE_NEW_CHAT) { inclusive = true }
                                    }
                                }
                            },
                            onCreateGroup = { title, desc, members ->
                                viewModel.createGroupChat(title, desc, members) {
                                    navController.navigate(ROUTE_CHAT_ROOM) {
                                        popUpTo(ROUTE_NEW_CHAT) { inclusive = true }
                                    }
                                }
                            },
                            onViewProfilePhoto = { preview -> viewingProfilePhoto = preview }
                        )
                    }

                    composable(ROUTE_CHAT_ROOM) {
                        LaunchedEffect(selectedChatRef?.chatId, selectedChatMessages) {
                            val state = selectedChatMessages
                            if (state is UiState.Success) {
                                viewModel.markIncomingMessagesRead(state.data)
                            }
                        }
                        val peerUidForStatus = selectedChatRef?.peerUid.orEmpty()
                        val peerStatuses = remember(statusesState, peerUidForStatus) {
                            if (peerUidForStatus.isBlank()) {
                                emptyList()
                            } else {
                                val nowMs = System.currentTimeMillis()
                                (statusesState as? UiState.Success)?.data
                                    ?.filter { st ->
                                        st.authorUid == peerUidForStatus &&
                                            (st.expiresAt == null || st.expiresAt.toDate().time > nowMs)
                                    }
                                    ?.sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
                                    .orEmpty()
                            }
                        }
                        ChatRoomScreen(
                            currentUserId = currentUserId,
                            darkTheme = darkMode,
                            chatRef = selectedChatRef,
                            chatRoom = selectedChatRoom,
                            members = selectedChatMembers,
                            peerProfile = selectedChatRef?.peerUid?.takeIf { it.isNotBlank() }?.let { liveProfiles[it] },
                            messagesState = selectedChatMessages,
                            searchedUser = searchedUser,
                            isSearchingUser = usernameSearchLoading,
                            searchUserError = usernameSearchError,
                            onSearchUsername = { viewModel.searchUserByUsername(it) },
                            onClearUsernameSearch = { viewModel.clearUsernameSearch() },
                            onBack = {
                                viewModel.clearPresenceFlags()
                                viewModel.selectChat(null)
                                navController.popBackStack()
                            },
                            onSendMessage = { text, type, media, voiceDur, replyId, replyPlain, viewOnce ->
                                viewModel.sendMessage(text, type, media, voiceDur, replyId, replyPlain, viewOnce)
                            },
                            onConsumeViewOnce = { id -> viewModel.consumeViewOnceMessage(id) },
                            onScreenshotTaken = { isViewOnce -> viewModel.notifyScreenshotTaken(isViewOnce) },
                            onReact = { id, emoji -> viewModel.reactToMessage(id, emoji) },
                            onToggleStar = { id, starred -> viewModel.toggleStar(id, starred) },
                            onEditMessage = { id, text -> viewModel.editMessage(id, text) },
                            onDeleteMessage = { id -> viewModel.deleteMessage(id) },
                            onTogglePin = { pin -> selectedChatRef?.chatId?.let { viewModel.togglePin(it, pin) } },
                            onToggleMute = { mute -> selectedChatRef?.chatId?.let { viewModel.toggleMute(it, mute) } },
                            onDeleteChat = {
                                val cid = selectedChatRef?.chatId ?: selectedChatRoom?.id ?: return@ChatRoomScreen
                                ToneLockManager.cancelChatNotification(context, cid)
                                viewModel.clearPresenceFlags()
                                viewModel.deleteChat(cid) {
                                    navController.popBackStack()
                                }
                            },
                            onAddMember = { peer -> viewModel.addMemberToCurrentGroup(peer) },
                            onTypingChanged = { typing -> viewModel.setTyping(typing) },
                            onRecordingChanged = { recording -> viewModel.setRecording(recording) },
                            onLocationLabelResolved = { label -> viewModel.syncLocationLabel(label) },
                            onLoadMessageMedia = { msg -> viewModel.loadMessageMedia(msg) },
                            onStartCall = { type, participants ->
                                val cid = selectedChatRef?.chatId ?: selectedChatRoom?.id ?: return@ChatRoomScreen
                                val ctitle = selectedChatRef?.title ?: selectedChatRoom?.title ?: "Encrypted Call"
                                viewModel.startCall(cid, ctitle, type, participants) {}
                            },
                            onViewProfilePhoto = { preview -> viewingProfilePhoto = preview },
                            peerStatuses = peerStatuses,
                            onLoadStatusImage = { st -> viewModel.loadStatusImage(st) },
                            onMarkStatusViewed = { id -> viewModel.markStatusViewed(id) },
                            onDeleteStatus = { id -> viewModel.deleteStatus(id) },
                            onFetchLatestProfile = { uid -> viewModel.fetchLatestPublicProfile(uid) }
                        )
                    }

                    composable(ROUTE_STATUS) {
                        StatusTab(
                            currentUserId = currentUserId,
                            myProfile = publicProfile,
                            statusesState = statusesState,
                            statusViewersState = statusViewersState,
                            onObserveStatusViewers = { statusId -> viewModel.observeViewersForStatus(statusId) },
                            onPostTextStatus = { text, bg -> viewModel.postTextStatus(text, bg) },
                            onPostImageStatus = { caption, bytes -> viewModel.postImageStatus(caption, bytes) },
                            onLoadStatusImage = { st -> viewModel.loadStatusImage(st) },
                            onMarkViewed = { id -> viewModel.markStatusViewed(id) },
                            onDeleteStatus = { id -> viewModel.deleteStatus(id) },
                            onViewProfilePhoto = { preview -> viewingProfilePhoto = preview },
                            onFetchLatestProfile = { uid -> viewModel.fetchLatestPublicProfile(uid) }
                        )
                    }

                    composable(ROUTE_CALLS) {
                        CallsTab(
                            currentUserId = currentUserId,
                            callsState = callsState,
                            recentContacts = recentContacts,
                            searchedUser = searchedUser,
                            isSearchingUser = usernameSearchLoading,
                            searchUserError = usernameSearchError,
                            onSearchUsername = { viewModel.searchUserByUsername(it) },
                            onClearUsernameSearch = { viewModel.clearUsernameSearch() },
                            onStartCall = { chatId, title, type, participants ->
                                viewModel.startCall(chatId, title, type, participants) {}
                            },
                            onViewProfilePhoto = { preview -> viewingProfilePhoto = preview }
                        )
                    }

                    composable(ROUTE_SETTINGS) {
                        SettingsTab(
                            publicProfile = publicProfile,
                            privateProfile = privateProfile,
                            darkMode = darkMode,
                            lockedTone = lockedTone,
                            usernameAvailability = usernameAvailability,
                            isClaimingUsername = claimingUsername,
                            usernameClaimError = usernameClaimError,
                            isUpdatingPhoto = isUpdatingProfilePhoto,
                            onCheckUsername = { viewModel.checkUsernameAvailability(it) },
                            onClaimUsername = { raw, done -> viewModel.claimUsername(raw) { done() } },
                            onResetUsernameCheck = { viewModel.resetUsernameCheck() },
                            onToggleDarkMode = { enabled -> viewModel.toggleDarkMode(enabled) },
                            onUpdateProfile = { name, about -> viewModel.updateProfile(name, about) },
                            onUpdateProfilePhoto = { dataUrl -> viewModel.updateProfilePhoto(dataUrl) },
                            onLockTonePermanently = { key, title, uri ->
                                viewModel.lockNotificationTonePermanently(context, key, title, uri)
                            },
                            appUpdateConfig = appUpdateConfig,
                            isCheckingUpdate = isCheckingUpdate,
                            isAppOwner = viewModel.isAppOwner,
                            onCheckForUpdate = { viewModel.checkForUpdateNow() },
                            onOpenOwnerPublishUpdate = { showOwnerPublishSheet = true },
                            onViewProfilePhoto = { preview -> viewingProfilePhoto = preview },
                            realtimeBackgroundEnabled = realtimeBgEnabled,
                            onToggleRealtimeBackground = { enabled ->
                                val started = lifecycleOwner.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)
                                BackgroundAlertsPrefs.setRealtimeBackgroundEnabled(
                                    context = context,
                                    enabled = enabled,
                                    canStartForeground = started
                                )
                            },
                            pushRelayConfig = pushRelayConfig,
                            isSavingPushRelay = isSavingPushRelay,
                            onSavePushRelay = { url, enabled -> viewModel.savePushRelayConfig(url, enabled) },
                            onTestPushRelay = { url -> viewModel.testPushRelay(url) },
                            onSignOut = {
                                signOutFromBaatCheet(
                                    context = context,
                                    scope = scope,
                                    onBeforeSignOut = { viewModel.goOfflineBeforeSignOut() }
                                )
                            }
                        )
                    }
                }
            }
        }

        // Incoming Call Floating Banner
        AnimatedVisibility(
            visible = incomingCall != null && activeCall == null,
            enter = slideInVertically { -it },
            exit = slideOutVertically { -it },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            incomingCall?.let { call ->
                IncomingCallBanner(
                    call = call,
                    onAccept = { viewModel.acceptIncomingCall(call) {} },
                    onDecline = { viewModel.declineIncomingCall(call) }
                )
            }
        }

        // Active Voice / Video Call Fullscreen Overlay
        activeCall?.let { call ->
            CallScreen(
                call = call,
                currentUserId = currentUserId,
                signals = activeCallSignals,
                onSendSignal = { signalType, payload ->
                    viewModel.sendCallSignal(call.id, call.participantUids, signalType, payload)
                },
                onEndCall = { duration -> viewModel.endActiveCall(duration) }
            )
        }

        // Optional Update Banner (when update is available but not forced)
        if (optionalUpdateAvailable &&
            activeCall == null &&
            appUpdateConfig != null &&
            dismissedOptionalVersionCode != appUpdateConfig!!.latestVersionCode
        ) {
            OptionalUpdateBanner(
                config = appUpdateConfig!!,
                onDismiss = { dismissedOptionalVersionCode = appUpdateConfig!!.latestVersionCode },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            )
        }

        // Mandatory Force Update Blocking Gate (cannot bypass or use app until updated)
        if (forceUpdateRequired && appUpdateConfig != null) {
            ForceUpdateGateScreen(
                config = appUpdateConfig!!,
                isChecking = isCheckingUpdate,
                isAppOwner = viewModel.isAppOwner,
                onCheckAgain = { viewModel.checkForUpdateNow() },
                onOpenOwnerManage = { showOwnerPublishSheet = true }
            )
        }

        if (showOwnerPublishSheet && viewModel.isAppOwner) {
            PublishAppUpdateSheet(
                currentConfig = appUpdateConfig,
                myUsername = publicProfile?.username.orEmpty(),
                onDismiss = { showOwnerPublishSheet = false },
                onPublish = { latestCode, latestName, minCode, force, notes, url ->
                    viewModel.publishAppUpdateConfig(
                        latestVersionCode = latestCode,
                        latestVersionName = latestName,
                        minSupportedVersionCode = minCode,
                        forceUpdate = force,
                        releaseNotes = notes,
                        downloadUrl = url,
                        onSuccess = { showOwnerPublishSheet = false }
                    )
                }
            )
        }
        viewingProfilePhoto?.let { preview ->
            val liveFlow = remember(preview.uid, preview.isGroup) {
                if (preview.uid.isNotBlank() && !preview.isGroup) {
                    viewModel.observePeerProfileLive(preview.uid)
                } else null
            }
            ProfilePhotoViewerDialog(
                preview = preview,
                onFetchLatestProfile = { uid -> viewModel.fetchLatestPublicProfile(uid) },
                liveProfileFlow = liveFlow,
                onDismiss = { viewingProfilePhoto = null }
            )
        }
    }
}

@Composable
private fun IncomingCallBanner(
    call: CallLog,
    onAccept: () -> Unit,
    onDecline: () -> Unit
) {
    Surface(
        color = Color(0xFF1F2C34),
        shape = RoundedCornerShape(22.dp),
        tonalElevation = 8.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            UserAvatar(name = call.callerName, photoUrl = call.callerPhotoUrl, size = 46.dp)
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(call.callerName, color = Color.White, style = MaterialTheme.typography.titleSmall)
                Text(
                    text = "Incoming ${call.callType.lowercase()} call...",
                    color = Color(0xFFB7C4CB),
                    style = MaterialTheme.typography.bodySmall
                )
            }
            IconButton(
                onClick = onDecline,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(CallRed)
            ) {
                Icon(Icons.Filled.CallEnd, contentDescription = "Decline call", tint = Color.White)
            }
            Spacer(modifier = Modifier.width(8.dp))
            IconButton(
                onClick = onAccept,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(CallGreen)
            ) {
                Icon(
                    imageVector = if (call.callType == "VIDEO") Icons.Filled.Videocam else Icons.Filled.Call,
                    contentDescription = "Accept call",
                    tint = Color.White
                )
            }
        }
    }
}
