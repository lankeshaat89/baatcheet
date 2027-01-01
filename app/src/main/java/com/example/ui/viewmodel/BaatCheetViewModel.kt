package com.example.ui.viewmodel

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.data.firebase.BaatCheetRepository
import com.example.data.firebase.PushRelayConfig
import com.example.data.model.AppUpdateConfig
import com.example.data.model.CallLog
import com.example.data.model.CallSignal
import com.example.data.model.ChatMember
import com.example.data.model.ChatRef
import com.example.data.model.ChatRoom
import com.example.data.model.DecryptedChatRef
import com.example.data.model.DecryptedMessage
import com.example.data.model.LockedToneState
import com.example.data.model.MessageSearchHit
import com.example.data.model.PrivateProfile
import com.example.data.model.PublicProfile
import com.example.data.model.StatusUpdate
import com.example.data.model.StatusViewer
import com.example.data.model.UiState
import com.example.data.model.UsernameAvailability
import com.example.data.notifications.PushRelayClient
import com.example.data.preferences.AppPreferences
import com.example.data.preferences.ToneLockManager
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class BaatCheetViewModel(
    private val repository: BaatCheetRepository,
    private val preferences: AppPreferences,
    private val currentUserId: String,
    private val currentUser: FirebaseUser
) : ViewModel() {

    private val _toastEvents = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val toastEvents = _toastEvents.asSharedFlow()

    val darkMode: StateFlow<Boolean> = preferences.darkModeFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), true)

    val lockedTone: StateFlow<LockedToneState> = preferences.lockedToneFlow
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(STOP_TIMEOUT),
            LockedToneState(
                isLocked = true,
                key = ToneLockManager.GLOBAL_TONE_KEY,
                title = ToneLockManager.GLOBAL_TONE_TITLE,
                uriString = "android.resource://raw/baatcheet_global_tone"
            )
        )

    val publicProfile: StateFlow<PublicProfile?> = repository.observePublicProfile(currentUserId)
        .catch { error -> unwrapOrThrow(error, "observePublicProfile") }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), null)

    val privateProfile: StateFlow<PrivateProfile?> = repository.observePrivateProfile(currentUserId)
        .catch { error -> unwrapOrThrow(error, "observePrivateProfile") }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), null)

    val publicProfileLoaded: StateFlow<Boolean> = publicProfile
        .map { it != null }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), false)

    private val _profileReady = MutableStateFlow(false)
    val profileReady: StateFlow<Boolean> = _profileReady.asStateFlow()

    private val _profileSyncError = MutableStateFlow<String?>(null)
    val profileSyncError: StateFlow<String?> = _profileSyncError.asStateFlow()

    private val _groupKeyRevision = MutableStateFlow(0)

    private val _usernameAvailability = MutableStateFlow<UsernameAvailability>(UsernameAvailability.Idle)
    val usernameAvailability: StateFlow<UsernameAvailability> = _usernameAvailability.asStateFlow()

    private val _claimingUsername = MutableStateFlow(false)
    val claimingUsername: StateFlow<Boolean> = _claimingUsername.asStateFlow()

    private val _usernameClaimError = MutableStateFlow<String?>(null)
    val usernameClaimError: StateFlow<String?> = _usernameClaimError.asStateFlow()

    private val _isUpdatingProfilePhoto = MutableStateFlow(false)
    val isUpdatingProfilePhoto: StateFlow<Boolean> = _isUpdatingProfilePhoto.asStateFlow()

    private val _searchedUser = MutableStateFlow<PublicProfile?>(null)
    val searchedUser: StateFlow<PublicProfile?> = _searchedUser.asStateFlow()

    private val _usernameSearchLoading = MutableStateFlow(false)
    val usernameSearchLoading: StateFlow<Boolean> = _usernameSearchLoading.asStateFlow()

    private val _usernameSearchError = MutableStateFlow<String?>(null)
    val usernameSearchError: StateFlow<String?> = _usernameSearchError.asStateFlow()

    private val _messageSearchHits = MutableStateFlow<List<MessageSearchHit>>(emptyList())
    val messageSearchHits: StateFlow<List<MessageSearchHit>> = _messageSearchHits.asStateFlow()

    private val _isSearchingMessages = MutableStateFlow(false)
    val isSearchingMessages: StateFlow<Boolean> = _isSearchingMessages.asStateFlow()

    private var availabilityJob: Job? = null
    private var messageSearchJob: Job? = null
    private var lastSyncedLocationLabel: String? = null
    private var lastSyncedLocationChatId: String? = null

    private val _liveProfiles = MutableStateFlow<Map<String, PublicProfile>>(emptyMap())
    val liveProfiles: StateFlow<Map<String, PublicProfile>> = _liveProfiles.asStateFlow()
    private val peerProfileJobs = mutableMapOf<String, Job>()

    private fun ensureLiveProfiles(uids: Collection<String>) {
        val candidates = uids
            .asSequence()
            .filter { it.isNotBlank() && it != currentUserId }
            .distinct()
            .take(MAX_LIVE_PEER_LISTENERS)
            .toList()
        for (uid in candidates) {
            if (peerProfileJobs.containsKey(uid)) continue
            if (peerProfileJobs.size >= MAX_LIVE_PEER_LISTENERS) break
            peerProfileJobs[uid] = viewModelScope.launch {
                repository.observePublicProfile(uid)
                    .catch { error -> unwrapOrThrow(error, "observePeerProfile($uid)") }
                    .collect { profile ->
                        if (profile != null) {
                            _liveProfiles.update { current ->
                                val prev = current[uid]
                                if (prev != null &&
                                    prev.displayName == profile.displayName &&
                                    prev.username == profile.username &&
                                    prev.photoUrl == profile.photoUrl &&
                                    prev.publicKey == profile.publicKey &&
                                    prev.online == profile.online &&
                                    prev.about == profile.about &&
                                    prev.locationLabel == profile.locationLabel
                                ) {
                                    current
                                } else {
                                    current + (uid to profile)
                                }
                            }
                        }
                    }
            }
        }
    }

    fun observePeerProfileLive(userId: String): Flow<PublicProfile?> {
        if (userId.isBlank()) return flowOf(null)
        if (userId == currentUserId) return publicProfile
        ensureLiveProfiles(listOf(userId))
        return combine(
            _liveProfiles.map { it[userId] }.distinctUntilChanged(),
            repository.observePublicProfile(userId)
                .catch { error -> unwrapOrThrow(error, "observePeerProfileLive($userId)"); emit(null) }
        ) { cached, live -> live ?: cached }
    }

    private val rawChatRefs: StateFlow<UiState<List<DecryptedChatRef>>> = repository.observeChatRefs(currentUserId)
        .map<List<DecryptedChatRef>, UiState<List<DecryptedChatRef>>> { UiState.Success(it) }
        .catch { error ->
            val root = unwrapOrThrow(error, "observeChatRefs")
            emit(UiState.Error(root.message ?: "Failed to load chats"))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), UiState.Loading)

    val chatRefs: StateFlow<UiState<List<DecryptedChatRef>>> = combine(rawChatRefs, _liveProfiles, _groupKeyRevision) { state, profiles, _ ->
        if (state !is UiState.Success) state
        else UiState.Success(
            state.data.map { item ->
                val ref = item.ref
                if (ref.chatType == "DIRECT" && ref.peerUid.isNotBlank()) {
                    val live = profiles[ref.peerUid]
                    if (live != null) {
                        val updatedRef = ref.copy(
                            title = live.displayName.ifBlank { ref.title },
                            photoUrl = live.photoUrl,
                            peerPublicKey = live.publicKey.ifBlank { ref.peerPublicKey }
                        )
                        val updatedPreview = if (
                            live.publicKey.isNotBlank() &&
                            (live.publicKey != ref.peerPublicKey ||
                                item.previewText == com.example.data.crypto.E2eeCryptoManager.UNDECRYPTABLE_PLACEHOLDER)
                        ) {
                            repository.decryptChatRefPreview(updatedRef, livePeerPublicKey = live.publicKey)
                        } else {
                            item.previewText
                        }
                        item.copy(ref = updatedRef, previewText = updatedPreview)
                    } else if (item.previewText == com.example.data.crypto.E2eeCryptoManager.UNDECRYPTABLE_PLACEHOLDER) {
                        item.copy(previewText = repository.decryptChatRefPreview(ref))
                    } else item
                } else if (item.previewText == com.example.data.crypto.E2eeCryptoManager.UNDECRYPTABLE_PLACEHOLDER) {
                    item.copy(previewText = repository.decryptChatRefPreview(ref))
                } else item
            }
        )
    }.flowOn(kotlinx.coroutines.Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), UiState.Loading)

    private val _selectedStatusIdForViewers = MutableStateFlow<String?>(null)
    private val rawSelectedStatusViewers: StateFlow<UiState<List<StatusViewer>>> = _selectedStatusIdForViewers
        .flatMapLatest { statusId ->
            if (statusId.isNullOrBlank()) {
                flowOf(UiState.Success(emptyList()))
            } else {
                repository.observeStatusViewers(statusId, currentUserId)
                    .map<List<StatusViewer>, UiState<List<StatusViewer>>> { UiState.Success(it) }
                    .catch { error ->
                        val root = unwrapOrThrow(error, "observeStatusViewers")
                        emit(UiState.Error(root.message ?: "Failed to load viewers"))
                    }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), UiState.Loading)

    val selectedStatusViewers: StateFlow<UiState<List<StatusViewer>>> =
        combine(rawSelectedStatusViewers, _liveProfiles, publicProfile) { state, profiles, me ->
            if (state !is UiState.Success) state
            else UiState.Success(
                state.data.map { viewer ->
                    val live = if (viewer.uid == currentUserId) me else profiles[viewer.uid]
                    if (live != null) {
                        viewer.copy(
                            displayName = live.displayName.ifBlank { viewer.displayName },
                            photoUrl = live.photoUrl
                        )
                    } else viewer
                }
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), UiState.Loading)

    fun observeViewersForStatus(statusId: String?) {
        _selectedStatusIdForViewers.value = statusId
    }

    private val rawStatuses: StateFlow<UiState<List<StatusUpdate>>> = repository.observeStatuses(currentUserId)
        .map<List<StatusUpdate>, UiState<List<StatusUpdate>>> { UiState.Success(it) }
        .catch { error ->
            val root = unwrapOrThrow(error, "observeStatuses")
            emit(UiState.Error(root.message ?: "Failed to load status updates"))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), UiState.Loading)

    val statuses: StateFlow<UiState<List<StatusUpdate>>> =
        combine(rawStatuses, _liveProfiles, publicProfile) { state, profiles, me ->
            if (state !is UiState.Success) state
            else UiState.Success(
                state.data.map { st ->
                    val live = if (st.authorUid == currentUserId) me else profiles[st.authorUid]
                    if (live != null) {
                        st.copy(
                            authorName = live.displayName.ifBlank { st.authorName },
                            authorPhotoUrl = live.photoUrl
                        )
                    } else st
                }
            )
        }.flowOn(kotlinx.coroutines.Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), UiState.Loading)

    private val rawCalls: StateFlow<UiState<List<CallLog>>> = repository.observeCalls(currentUserId)
        .map<List<CallLog>, UiState<List<CallLog>>> { UiState.Success(it) }
        .catch { error ->
            val root = unwrapOrThrow(error, "observeCalls")
            emit(UiState.Error(root.message ?: "Failed to load call history"))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), UiState.Loading)

    val calls: StateFlow<UiState<List<CallLog>>> =
        combine(rawCalls, _liveProfiles, publicProfile) { state, profiles, me ->
            if (state !is UiState.Success) state
            else UiState.Success(
                state.data.map { call ->
                    val callerLive = if (call.callerUid == currentUserId) me else profiles[call.callerUid]
                    val peerUid = call.participantUids.firstOrNull { it != currentUserId }
                    val peerLive = peerUid?.let { profiles[it] }
                    val isDirectCall = call.participantUids.size <= 2 && peerLive != null
                    call.copy(
                        callerName = callerLive?.displayName?.ifBlank { call.callerName } ?: call.callerName,
                        callerPhotoUrl = callerLive?.photoUrl ?: call.callerPhotoUrl,
                        chatTitle = if (isDirectCall) peerLive!!.displayName.ifBlank { call.chatTitle } else call.chatTitle
                    )
                }
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), UiState.Loading)

    private val _selectedChatId = MutableStateFlow<String?>(null)
    val selectedChatId: StateFlow<String?> = _selectedChatId.asStateFlow()

    private val rawSelectedChatRef: StateFlow<ChatRef?> = combine(_selectedChatId, rawChatRefs) { chatId, state ->
        if (chatId == null || state !is UiState.Success) null
        else state.data.firstOrNull { it.ref.chatId == chatId }?.ref
    }.distinctUntilChanged { a, b ->
        a?.chatId == b?.chatId && a?.peerPublicKey == b?.peerPublicKey && a?.chatType == b?.chatType
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), null)

    val selectedChatRef: StateFlow<ChatRef?> = combine(_selectedChatId, chatRefs) { chatId, state ->
        if (chatId == null || state !is UiState.Success) null
        else state.data.firstOrNull { it.ref.chatId == chatId }?.ref
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), null)

    val selectedChatRoom: StateFlow<ChatRoom?> = _selectedChatId
        .flatMapLatest { chatId ->
            if (chatId.isNullOrBlank()) flowOf(null)
            else repository.observeChatRoom(chatId, currentUserId)
                .catch { error -> unwrapOrThrow(error, "observeChatRoom"); emit(null) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), null)

    private val rawSelectedChatMembers: StateFlow<List<ChatMember>> = _selectedChatId
        .flatMapLatest { chatId ->
            if (chatId.isNullOrBlank()) flowOf(emptyList())
            else repository.observeChatMembers(
                chatId = chatId,
                currentUserId = currentUserId,
                onGroupKeyUnwrapped = { _groupKeyRevision.update { it + 1 } }
            )
                .catch { error -> unwrapOrThrow(error, "observeChatMembers"); emit(emptyList()) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), emptyList())

    val selectedChatMembers: StateFlow<List<ChatMember>> =
        combine(rawSelectedChatMembers, _liveProfiles, publicProfile) { members, profiles, me ->
            members.map { member ->
                val live = if (member.uid == currentUserId) me else profiles[member.uid]
                if (live != null) {
                    member.copy(
                        displayName = live.displayName.ifBlank { member.displayName },
                        photoUrl = live.photoUrl,
                        publicKey = live.publicKey.ifBlank { member.publicKey },
                        locationLabel = member.locationLabel.ifBlank { live.locationLabel }
                    )
                } else member
            }
        }.flowOn(kotlinx.coroutines.Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), emptyList())

    private val selectedMessageKeyContext = combine(
        _selectedChatId,
        rawSelectedChatRef,
        _liveProfiles,
        rawSelectedChatMembers,
        _groupKeyRevision
    ) { chatId, ref, profiles, members, rev ->
        val peerUid = ref?.peerUid?.takeIf { it.isNotBlank() }
            ?: if (chatId?.startsWith("dm_") == true) {
                members.firstOrNull { it.uid.isNotBlank() && it.uid != currentUserId }?.uid.orEmpty()
            } else ""
        val livePeerKey = if (peerUid.isNotBlank()) profiles[peerUid]?.publicKey.orEmpty() else ""
        val memberPeerKey = if (peerUid.isNotBlank()) {
            members.firstOrNull { it.uid == peerUid }?.publicKey.orEmpty()
        } else ""
        MessageDecryptContext(
            chatId = chatId,
            ref = ref,
            livePeerPublicKey = livePeerKey,
            memberPeerPublicKey = memberPeerKey,
            groupKeyRevision = rev
        )
    }.distinctUntilChanged { a, b ->
        a.chatId == b.chatId &&
            a.ref?.peerPublicKey == b.ref?.peerPublicKey &&
            a.ref?.chatType == b.ref?.chatType &&
            a.livePeerPublicKey == b.livePeerPublicKey &&
            a.memberPeerPublicKey == b.memberPeerPublicKey &&
            a.groupKeyRevision == b.groupKeyRevision
    }

    val selectedChatMessages: StateFlow<UiState<List<DecryptedMessage>>> =
        selectedMessageKeyContext
            .flatMapLatest { ctx ->
                val chatId = ctx.chatId
                if (chatId.isNullOrBlank()) flowOf(UiState.Success(emptyList()))
                else repository.observeMessages(
                    chatId = chatId,
                    chatRef = ctx.ref,
                    currentUserId = currentUserId,
                    livePeerPublicKey = ctx.livePeerPublicKey,
                    memberPeerPublicKey = ctx.memberPeerPublicKey
                )
                    .map<List<DecryptedMessage>, UiState<List<DecryptedMessage>>> { UiState.Success(it) }
                    .catch { error ->
                        val root = unwrapOrThrow(error, "observeMessages")
                        emit(UiState.Error(root.message ?: "Failed to load messages"))
                    }
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), UiState.Loading)

    private val _activeCall = MutableStateFlow<CallLog?>(null)
    val activeCall: StateFlow<CallLog?> = _activeCall.asStateFlow()

    val activeCallSignals: StateFlow<List<CallSignal>> = _activeCall
        .map { it?.id.orEmpty() }
        .distinctUntilChanged()
        .flatMapLatest { callId ->
            if (callId.isBlank()) flowOf(emptyList())
            else repository.observeCallSignals(callId, currentUserId)
                .catch { error -> unwrapOrThrow(error, "observeCallSignals"); emit(emptyList()) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), emptyList())

    val incomingCall: StateFlow<CallLog?> = combine(calls, _activeCall) { callState, currentActive ->
        if (currentActive != null || callState !is UiState.Success) null
        else callState.data.firstOrNull {
            it.status == "RINGING" && it.callerUid != currentUserId
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), null)

    init {
        viewModelScope.launch {
            _activeCall
                .map { it?.id.orEmpty() }
                .distinctUntilChanged()
                .flatMapLatest { callId ->
                    if (callId.isBlank()) flowOf(null)
                    else repository.observeCall(callId, currentUserId)
                }
                .collect { live ->
                    val current = _activeCall.value ?: return@collect
                    if (live == null || live.id != current.id) return@collect
                    when (live.status) {
                        "DECLINED" -> {
                            _activeCall.value = null
                            _toastEvents.tryEmit("Call declined")
                            repository.cleanupCallSignals(live.id, currentUserId)
                        }
                        "ENDED", "MISSED" -> {
                            _activeCall.value = null
                            _toastEvents.tryEmit("Call ended")
                            repository.cleanupCallSignals(live.id, currentUserId)
                        }
                        "CONNECTED" -> {
                            if (current.status != "CONNECTED") {
                                _activeCall.value = live
                            }
                        }
                    }
                }
        }
        // Automatically attach real-time publicProfile listeners for all active contacts, members, statuses, viewers & calls
        viewModelScope.launch {
            combine(
                rawChatRefs,
                rawSelectedChatMembers,
                rawStatuses,
                rawCalls,
                rawSelectedStatusViewers
            ) { chats, members, stState, callState, viewerState ->
                buildSet {
                    (chats as? UiState.Success)?.data?.forEach {
                        if (it.ref.peerUid.isNotBlank()) add(it.ref.peerUid)
                    }
                    members.forEach { if (it.uid.isNotBlank()) add(it.uid) }
                    (stState as? UiState.Success)?.data?.forEach {
                        if (it.authorUid.isNotBlank()) add(it.authorUid)
                    }
                    (callState as? UiState.Success)?.data?.forEach { c ->
                        if (c.callerUid.isNotBlank()) add(c.callerUid)
                        c.participantUids.forEach { if (it.isNotBlank()) add(it) }
                    }
                    (viewerState as? UiState.Success)?.data?.forEach {
                        if (it.uid.isNotBlank()) add(it.uid)
                    }
                }
            }.collect { uids ->
                ensureLiveProfiles(uids)
            }
        }
    }

    init {
        retryProfileSync()
    }

    fun retryProfileSync() {
        viewModelScope.launch {
            _profileSyncError.value = null
            try {
                val result = kotlinx.coroutines.withTimeoutOrNull(12_000L) {
                    repository.ensureUserProfiles(
                        user = currentUser,
                        onKeyRestored = { _groupKeyRevision.update { it + 1 } }
                    )
                }
                if (result == null) {
                    _profileSyncError.value = "Slow internet connection — tap Retry to continue."
                } else {
                    result.onSuccess { priv ->
                        if (!priv.toneLocked) {
                            repository.lockNotificationToneInCloud(
                                ToneLockManager.GLOBAL_TONE_KEY,
                                ToneLockManager.GLOBAL_TONE_TITLE,
                                "android.resource://raw/baatcheet_global_tone"
                            )
                        }
                        preferences.syncLockedToneFromCloud(
                            ToneLockManager.GLOBAL_TONE_KEY,
                            ToneLockManager.GLOBAL_TONE_TITLE,
                            "android.resource://raw/baatcheet_global_tone"
                        )
                    }.onFailure { err ->
                        val msg = err.localizedMessage ?: "Profile sync issue"
                        _profileSyncError.value = msg
                        _toastEvents.tryEmit(msg)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _profileSyncError.value = e.localizedMessage ?: "Could not connect to server"
            } finally {
                _profileReady.value = true
            }
        }
    }

    fun suggestedUsername(): String =
        BaatCheetRepository.suggestUsername(currentUser.displayName, currentUser.email)

    fun checkUsernameAvailability(rawInput: String) {
        availabilityJob?.cancel()
        _usernameClaimError.value = null
        val candidate = BaatCheetRepository.normalizeUsername(rawInput)
        if (candidate.isEmpty()) {
            _usernameAvailability.value = UsernameAvailability.Idle
            return
        }
        val formatError = BaatCheetRepository.validateUsername(candidate)
        if (formatError != null) {
            _usernameAvailability.value = UsernameAvailability.Invalid(formatError)
            return
        }
        val myCurrent = BaatCheetRepository.normalizeUsername(publicProfile.value?.username.orEmpty())
        if (candidate == myCurrent && myCurrent.isNotBlank()) {
            _usernameAvailability.value = UsernameAvailability.Available(candidate)
            return
        }
        availabilityJob = viewModelScope.launch {
            _usernameAvailability.value = UsernameAvailability.Checking(candidate)
            delay(300L)
            repository.checkUsernameAvailability(candidate, currentUserId)
                .onSuccess { available ->
                    _usernameAvailability.value = if (available) {
                        UsernameAvailability.Available(candidate)
                    } else {
                        UsernameAvailability.Taken(candidate)
                    }
                }
                .onFailure { err ->
                    _usernameAvailability.value = UsernameAvailability.Error(
                        err.localizedMessage ?: "Could not check username"
                    )
                }
        }
    }

    fun claimUsername(rawInput: String, onSuccess: (String) -> Unit = {}) {
        val candidate = BaatCheetRepository.normalizeUsername(rawInput)
        val formatError = BaatCheetRepository.validateUsername(candidate)
        if (formatError != null) {
            _usernameClaimError.value = formatError
            _usernameAvailability.value = UsernameAvailability.Invalid(formatError)
            return
        }
        val me = currentPublicProfileFallback()
        viewModelScope.launch {
            _claimingUsername.value = true
            _usernameClaimError.value = null
            repository.claimUsername(me, candidate)
                .onSuccess { claimed ->
                    _usernameAvailability.value = UsernameAvailability.Available(claimed)
                    _toastEvents.tryEmit("@$claimed is now yours!")
                    onSuccess(claimed)
                }
                .onFailure { err ->
                    val msg = err.message ?: "Could not reserve @$candidate"
                    _usernameClaimError.value = msg
                    if (msg.contains("already taken", ignoreCase = true)) {
                        _usernameAvailability.value = UsernameAvailability.Taken(candidate)
                    }
                    _toastEvents.tryEmit(msg)
                }
            _claimingUsername.value = false
        }
    }

    fun resetUsernameCheck() {
        availabilityJob?.cancel()
        _usernameAvailability.value = UsernameAvailability.Idle
        _usernameClaimError.value = null
    }

    fun searchUserByUsername(rawInput: String) {
        val candidate = BaatCheetRepository.normalizeUsername(rawInput)
        val formatError = BaatCheetRepository.validateUsername(candidate)
        if (formatError != null) {
            _searchedUser.value = null
            _usernameSearchError.value = formatError
            return
        }
        viewModelScope.launch {
            _usernameSearchLoading.value = true
            _usernameSearchError.value = null
            _searchedUser.value = null
            repository.lookupProfileByUsername(candidate)
                .onSuccess { found ->
                    when {
                        found == null -> _usernameSearchError.value = "No user found with @$candidate"
                        found.uid == currentUserId -> _usernameSearchError.value = "That's your own username (@$candidate)"
                        else -> _searchedUser.value = found
                    }
                }
                .onFailure { err ->
                    _usernameSearchError.value = err.localizedMessage ?: "Search failed"
                }
            _usernameSearchLoading.value = false
        }
    }

    fun clearUsernameSearch() {
        _searchedUser.value = null
        _usernameSearchError.value = null
        _usernameSearchLoading.value = false
    }

    fun searchMessageHistory(rawQuery: String) {
        messageSearchJob?.cancel()
        val trimmed = rawQuery.trim()
        if (trimmed.length < 2) {
            _messageSearchHits.value = emptyList()
            _isSearchingMessages.value = false
            return
        }
        val refs = (chatRefs.value as? UiState.Success)?.data?.map { it.ref }.orEmpty()
        if (refs.isEmpty()) {
            _messageSearchHits.value = emptyList()
            _isSearchingMessages.value = false
            return
        }
        messageSearchJob = viewModelScope.launch {
            _isSearchingMessages.value = true
            delay(280L)
            val results = repository.searchMessageHistory(trimmed, refs)
            _messageSearchHits.value = results
            _isSearchingMessages.value = false
        }
    }

    fun clearMessageSearch() {
        messageSearchJob?.cancel()
        _messageSearchHits.value = emptyList()
        _isSearchingMessages.value = false
    }

    private val pendingReadMessageIds = mutableSetOf<String>()
    private var pendingReadChatId: String? = null

    fun selectChat(chatId: String?) {
        _selectedChatId.value = chatId
        if (pendingReadChatId != chatId) {
            pendingReadMessageIds.clear()
            pendingReadChatId = chatId
        }
        if (!chatId.isNullOrBlank()) {
            viewModelScope.launch { repository.markChatRead(chatId) }
        }
    }

    fun markIncomingMessagesRead(messages: List<DecryptedMessage>) {
        val chatId = _selectedChatId.value ?: return
        val ref = selectedChatRef.value
        if (pendingReadChatId != chatId) {
            pendingReadMessageIds.clear()
            pendingReadChatId = chatId
        }

        // Skip unopened view-once messages so they are only marked READ when actually viewed
        val unreadIncoming = messages.filter { item ->
            val msg = item.message
            msg.id.isNotBlank() &&
                msg.senderId != currentUserId &&
                msg.status != "READ" &&
                msg.messageType != "SYSTEM" &&
                !(msg.viewOnce && !msg.deletedForAll) &&
                msg.id !in pendingReadMessageIds
        }

        val senderUidsToSync = buildSet {
            val latestNonSystem = messages.lastOrNull { it.message.messageType != "SYSTEM" }?.message
            if (latestNonSystem != null &&
                latestNonSystem.senderId != currentUserId &&
                !(latestNonSystem.viewOnce && !latestNonSystem.deletedForAll) &&
                latestNonSystem.status != "READ"
            ) {
                add(latestNonSystem.senderId)
            }
            if (ref != null && ref.chatType == "DIRECT" && ref.peerUid.isNotBlank() && unreadIncoming.isNotEmpty()) {
                add(ref.peerUid)
            }
        }.toList()

        if (unreadIncoming.isEmpty() && senderUidsToSync.isEmpty()) return

        val idsToMark = unreadIncoming.map { it.message.id }.take(50)
        pendingReadMessageIds.addAll(idsToMark)

        viewModelScope.launch {
            val result = repository.markMessagesAsRead(
                chatId = chatId,
                messageIds = idsToMark,
                senderChatRefUids = senderUidsToSync
            )
            if (result.isFailure) {
                pendingReadMessageIds.removeAll(idsToMark.toSet())
            } else if ((ref?.unreadCount ?: 0L) > 0L || idsToMark.isNotEmpty()) {
                repository.markChatRead(chatId)
            }
        }
    }

    fun openDirectChat(peer: PublicProfile, onOpened: (String) -> Unit) {
        val me = currentPublicProfileFallback()
        viewModelScope.launch {
            repository.createOrGetDirectChat(me, peer)
                .onSuccess { chatId ->
                    selectChat(chatId)
                    onOpened(chatId)
                }
                .onFailure { _toastEvents.tryEmit(it.localizedMessage ?: "Unable to start chat") }
        }
    }

    fun createGroupChat(
        title: String,
        description: String,
        members: List<PublicProfile>,
        onCreated: (String) -> Unit
    ) {
        val me = currentPublicProfileFallback()
        viewModelScope.launch {
            repository.createGroupChat(me, title, description, members)
                .onSuccess { chatId ->
                    selectChat(chatId)
                    onCreated(chatId)
                    _toastEvents.tryEmit("Encrypted group created!")
                }
                .onFailure { _toastEvents.tryEmit(it.localizedMessage ?: "Unable to create group") }
        }
    }

    fun addMemberToCurrentGroup(peer: PublicProfile) {
        val room = selectedChatRoom.value ?: return
        val currentCount = selectedChatMembers.value.size.toLong().coerceAtLeast(room.memberCount)
        if (selectedChatMembers.value.any { it.uid == peer.uid }) {
            _toastEvents.tryEmit("${peer.displayName} is already in this group")
            return
        }
        viewModelScope.launch {
            repository.addMemberToGroup(room, peer, currentCount)
                .onSuccess { _toastEvents.tryEmit("Added ${peer.displayName}") }
                .onFailure { _toastEvents.tryEmit(it.localizedMessage ?: "Could not add member") }
        }
    }

    fun sendMessage(
        text: String,
        messageType: String = "TEXT",
        mediaBytes: ByteArray? = null,
        voiceDurationSec: Long = 0L,
        replyToId: String = "",
        replyToPlainText: String = "",
        viewOnce: Boolean = false
    ) {
        val chatId = _selectedChatId.value ?: return
        val isDm = chatId.startsWith("dm_")
        val ref = selectedChatRef.value ?: ChatRef(
            chatId = chatId,
            chatType = if (isDm) "DIRECT" else "GROUP",
            peerUid = if (isDm) {
                selectedChatMembers.value.firstOrNull { it.uid != currentUserId }?.uid.orEmpty()
            } else "",
            title = "Chat"
        )
        val me = currentPublicProfileFallback()
        val memberUids = selectedChatMembers.value.map { it.uid }
        val peerUid = ref.peerUid.ifBlank {
            if (isDm) memberUids.firstOrNull { it.isNotBlank() && it != currentUserId }.orEmpty() else ""
        }
        val livePeerKey = if (peerUid.isNotBlank()) _liveProfiles.value[peerUid]?.publicKey.orEmpty() else ""
        val memberPeerKey = if (peerUid.isNotBlank()) {
            selectedChatMembers.value.firstOrNull { it.uid == peerUid }?.publicKey.orEmpty()
        } else ""
        viewModelScope.launch {
            repository.sendEncryptedMessage(
                chatId = chatId,
                chatRef = ref,
                senderName = me.displayName,
                text = text,
                messageType = messageType,
                mediaBytes = mediaBytes,
                voiceDurationSec = voiceDurationSec,
                replyToId = replyToId,
                replyToPlainText = replyToPlainText,
                memberUids = memberUids,
                viewOnce = viewOnce,
                livePeerPublicKey = livePeerKey,
                memberPeerPublicKey = memberPeerKey
            ).onFailure {
                _toastEvents.tryEmit(it.localizedMessage ?: "Message failed to send")
            }
        }
    }

    fun consumeViewOnceMessage(messageId: String) {
        val chatId = _selectedChatId.value ?: return
        val ref = selectedChatRef.value ?: ChatRef(chatId = chatId, chatType = "GROUP", title = "Chat")
        viewModelScope.launch {
            repository.consumeViewOnceMessage(chatId, ref, messageId)
                .onSuccess { _toastEvents.tryEmit("View-once message deleted after seen") }
                .onFailure { _toastEvents.tryEmit(it.localizedMessage ?: "Could not delete view-once message") }
        }
    }

    fun notifyScreenshotTaken(isViewOnce: Boolean = false) {
        val chatId = _selectedChatId.value ?: return
        val ref = selectedChatRef.value ?: ChatRef(chatId = chatId, chatType = "GROUP", title = "Chat")
        val me = currentPublicProfileFallback()
        val memberUids = selectedChatMembers.value.map { it.uid }
        val label = me.username.takeIf { it.isNotBlank() }?.let { "@$it" } ?: me.displayName
        viewModelScope.launch {
            repository.sendScreenshotAlert(
                chatId = chatId,
                chatRef = ref,
                senderName = label,
                isViewOnce = isViewOnce,
                memberUids = memberUids
            )
            _toastEvents.tryEmit("Screenshot detected — chat notified")
        }
    }

    fun reactToMessage(messageId: String, emoji: String) {
        val chatId = _selectedChatId.value ?: return
        viewModelScope.launch {
            repository.reactToMessage(chatId, messageId, emoji)
        }
    }

    fun toggleStar(messageId: String, starred: Boolean) {
        val chatId = _selectedChatId.value ?: return
        viewModelScope.launch {
            repository.toggleStarMessage(chatId, messageId, starred)
        }
    }

    fun editMessage(messageId: String, newText: String) {
        val chatId = _selectedChatId.value ?: return
        val ref = selectedChatRef.value ?: return
        viewModelScope.launch {
            repository.editMessage(chatId, ref, messageId, newText)
                .onFailure { _toastEvents.tryEmit("Failed to edit message") }
        }
    }

    fun deleteMessage(messageId: String) {
        val chatId = _selectedChatId.value ?: return
        viewModelScope.launch {
            repository.deleteMessageForEveryone(chatId, messageId)
        }
    }

    fun togglePin(chatId: String, pinned: Boolean) {
        viewModelScope.launch { repository.toggleChatPin(chatId, pinned) }
    }

    fun toggleMute(chatId: String, muted: Boolean) {
        viewModelScope.launch { repository.toggleChatMute(chatId, muted) }
    }

    fun deleteChat(chatId: String, onDeleted: () -> Unit = {}) {
        viewModelScope.launch {
            repository.deleteChat(chatId)
                .onSuccess {
                    if (_selectedChatId.value == chatId) {
                        _selectedChatId.value = null
                    }
                    _toastEvents.tryEmit("Chat deleted")
                    onDeleted()
                }
                .onFailure {
                    _toastEvents.tryEmit(it.localizedMessage ?: "Could not delete chat")
                }
        }
    }

    fun setTyping(typing: Boolean) {
        val chatId = _selectedChatId.value ?: return
        viewModelScope.launch { repository.setTypingStatus(chatId, typing) }
    }

    fun setRecording(recording: Boolean) {
        val chatId = _selectedChatId.value ?: return
        viewModelScope.launch { repository.setRecordingStatus(chatId, recording) }
    }

    fun syncLocationLabel(label: String, force: Boolean = false) {
        val clean = label.trim().take(80)
        val chatId = _selectedChatId.value
        if (!force && lastSyncedLocationLabel == clean && lastSyncedLocationChatId == chatId) {
            return
        }
        lastSyncedLocationLabel = clean
        lastSyncedLocationChatId = chatId
        viewModelScope.launch {
            repository.updateMyLocationLabel(clean, chatId)
        }
    }

    fun clearPresenceFlags() {
        val chatId = _selectedChatId.value ?: return
        viewModelScope.launch {
            repository.setTypingStatus(chatId, false)
            repository.setRecordingStatus(chatId, false)
        }
    }

    fun postTextStatus(text: String, bgColorHex: String) {
        val me = currentPublicProfileFallback()
        viewModelScope.launch {
            repository.postTextStatus(me, text, bgColorHex)
                .onSuccess { _toastEvents.tryEmit("Status posted (24h)") }
                .onFailure { _toastEvents.tryEmit(it.localizedMessage ?: "Could not post status") }
        }
    }

    fun postImageStatus(caption: String, imageBytes: ByteArray) {
        val me = currentPublicProfileFallback()
        viewModelScope.launch {
            if (imageBytes.size > BaatCheetRepository.INLINE_MEDIA_MAX_BYTES) {
                _toastEvents.tryEmit("Uploading full-quality status...")
            }
            repository.postImageStatus(me, caption, imageBytes)
                .onSuccess { _toastEvents.tryEmit("Full-quality status posted (24h)") }
                .onFailure { _toastEvents.tryEmit(it.localizedMessage ?: "Could not post status") }
        }
    }

    suspend fun loadMessageMedia(message: com.example.data.model.ChatMessage): ByteArray? {
        val chatId = _selectedChatId.value ?: return null
        val ref = selectedChatRef.value
        val peerUid = ref?.peerUid?.takeIf { it.isNotBlank() }
            ?: if (chatId.startsWith("dm_")) {
                selectedChatMembers.value.firstOrNull { it.uid != currentUserId }?.uid.orEmpty()
            } else ""
        val livePeerKey = if (peerUid.isNotBlank()) _liveProfiles.value[peerUid]?.publicKey.orEmpty() else ""
        val memberPeerKey = if (peerUid.isNotBlank()) {
            selectedChatMembers.value.firstOrNull { it.uid == peerUid }?.publicKey.orEmpty()
        } else ""
        return repository.loadMessageMediaBytes(
            chatId = chatId,
            chatRef = ref,
            message = message,
            livePeerPublicKey = livePeerKey,
            memberPeerPublicKey = memberPeerKey
        )
    }

    suspend fun loadStatusImage(status: StatusUpdate): ByteArray? {
        return repository.loadStatusImageBytes(status)
    }

    fun markStatusViewed(statusId: String) {
        val me = currentPublicProfileFallback()
        viewModelScope.launch { repository.markStatusViewed(statusId, me.displayName, me.photoUrl) }
    }

    fun deleteStatus(statusId: String) {
        viewModelScope.launch {
            repository.deleteStatus(statusId)
                .onSuccess { _toastEvents.tryEmit("Status deleted") }
        }
    }

    fun startCall(
        chatId: String,
        chatTitle: String,
        callType: String,
        participantUids: List<String>,
        onStarted: () -> Unit
    ) {
        val me = currentPublicProfileFallback()
        viewModelScope.launch {
            repository.startCall(me, chatId, chatTitle, callType, participantUids)
                .onSuccess { call ->
                    _activeCall.value = call
                    onStarted()
                }
                .onFailure { _toastEvents.tryEmit(it.localizedMessage ?: "Could not start call") }
        }
    }

    fun acceptIncomingCall(call: CallLog, onAccepted: () -> Unit) {
        _activeCall.value = call.copy(status = "CONNECTED")
        viewModelScope.launch {
            repository.updateCallStatus(call.id, "CONNECTED", 0L)
        }
        onAccepted()
    }

    fun sendCallSignal(
        callId: String,
        participantUids: List<String>,
        signalType: String,
        fields: Map<String, Any>
    ) {
        viewModelScope.launch {
            repository.sendCallSignal(callId, participantUids, signalType, fields)
                .onFailure { err ->
                    Log.w(TAG, "Failed to send WebRTC signal ($signalType): ${err.message}")
                }
        }
    }

    fun declineIncomingCall(call: CallLog) {
        viewModelScope.launch {
            repository.updateCallStatus(call.id, "DECLINED", 0L)
            repository.cleanupCallSignals(call.id, currentUserId)
        }
    }

    fun endActiveCall(durationSeconds: Long) {
        val call = _activeCall.value ?: return
        _activeCall.value = null
        viewModelScope.launch {
            repository.updateCallStatus(call.id, "ENDED", durationSeconds)
            repository.cleanupCallSignals(call.id, currentUserId)
        }
    }

    fun updateProfile(displayName: String, about: String) {
        val currentUsername = publicProfile.value?.username.orEmpty()
        viewModelScope.launch {
            repository.updatePublicProfile(displayName, about, currentUsername)
                .onSuccess { _toastEvents.tryEmit("Profile updated") }
                .onFailure { _toastEvents.tryEmit(it.localizedMessage ?: "Failed to update profile") }
        }
    }

    fun updateProfilePhoto(photoUrl: String) {
        if (_isUpdatingProfilePhoto.value) return
        val currentUsername = publicProfile.value?.username.orEmpty()
        viewModelScope.launch {
            _isUpdatingProfilePhoto.value = true
            repository.updateProfilePhoto(photoUrl, currentUsername)
                .onSuccess {
                    _toastEvents.tryEmit(
                        if (photoUrl.isBlank()) "Profile photo removed" else "Profile photo updated"
                    )
                }
                .onFailure {
                    _toastEvents.tryEmit(it.localizedMessage ?: "Failed to update profile photo")
                }
            _isUpdatingProfilePhoto.value = false
        }
    }

    fun toggleDarkMode(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setDarkMode(enabled)
            repository.updateDarkModeInCloud(enabled)
        }
    }

    /**
     * One-way permanent lock for notification tone — enforced in DataStore,
     * Android NotificationChannel, AND Firestore Security Rules!
     */
    fun lockNotificationTonePermanently(
        context: Context,
        key: String,
        title: String,
        uriString: String
    ) {
        viewModelScope.launch {
            if (lockedTone.value.isLocked) {
                _toastEvents.tryEmit("Notification tone is already permanently locked.")
                return@launch
            }
            val didLock = preferences.lockNotificationToneOnce(key, title, uriString)
            if (didLock) {
                repository.lockNotificationToneInCloud(key, title, uriString)
                    .onSuccess {
                        ToneLockManager.playTonePreview(context, key, uriString)
                        _toastEvents.tryEmit("\"$title\" is now permanently locked!")
                    }
                    .onFailure {
                        ToneLockManager.playTonePreview(context, key, uriString)
                        _toastEvents.tryEmit("\"$title\" locked on this device!")
                    }
            }
        }
    }

    suspend fun fetchLatestPublicProfile(userId: String): PublicProfile? {
        return repository.fetchPublicProfile(userId)
    }

    val isAppOwner: Boolean
        get() = currentUser.email.equals(OWNER_EMAIL, ignoreCase = true) && currentUser.isEmailVerified

    val appUpdateConfig: StateFlow<AppUpdateConfig?> = repository.observeAppUpdateConfig(currentUserId)
        .catch { error -> unwrapOrThrow(error, "observeAppUpdateConfig"); emit(null) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), null)

    private val _isCheckingUpdate = MutableStateFlow(false)
    val isCheckingUpdate: StateFlow<Boolean> = _isCheckingUpdate.asStateFlow()

    fun checkForUpdateNow() {
        if (_isCheckingUpdate.value) return
        viewModelScope.launch {
            _isCheckingUpdate.value = true
            val cfg = repository.fetchAppUpdateConfig()
            _isCheckingUpdate.value = false
            val currentCode = BuildConfig.VERSION_CODE
            when {
                cfg == null -> _toastEvents.tryEmit("You're on the latest version (v${BuildConfig.VERSION_NAME})")
                currentCode < cfg.latestVersionCode ->
                    _toastEvents.tryEmit("Update v${cfg.latestVersionName} is available!")
                else ->
                    _toastEvents.tryEmit("BaatCheet v${BuildConfig.VERSION_NAME} is up to date")
            }
        }
    }

    fun publishAppUpdateConfig(
        latestVersionCode: Int,
        latestVersionName: String,
        minSupportedVersionCode: Int,
        forceUpdate: Boolean,
        releaseNotes: String,
        downloadUrl: String,
        onSuccess: () -> Unit = {}
    ) {
        viewModelScope.launch {
            repository.publishAppUpdateConfig(
                latestVersionCode = latestVersionCode,
                latestVersionName = latestVersionName,
                minSupportedVersionCode = minSupportedVersionCode,
                forceUpdate = forceUpdate,
                releaseNotes = releaseNotes,
                downloadUrl = downloadUrl
            ).onSuccess {
                _toastEvents.tryEmit("Update v$latestVersionName pushed live to all users!")
                onSuccess()
            }.onFailure { err ->
                _toastEvents.tryEmit(err.localizedMessage ?: "Failed to publish update")
            }
        }
    }

    val pushRelayConfig: StateFlow<PushRelayConfig> = repository.observePushRelayConfig(currentUserId)
        .onEach { cfg -> PushRelayClient.updateConfig(cfg.workerUrl, cfg.enabled) }
        .catch { error -> unwrapOrThrow(error, "observePushRelayConfig"); emit(PushRelayConfig()) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, PushRelayConfig())

    private val _isSavingPushRelay = MutableStateFlow(false)
    val isSavingPushRelay: StateFlow<Boolean> = _isSavingPushRelay.asStateFlow()

    fun savePushRelayConfig(workerUrl: String, enabled: Boolean) {
        if (_isSavingPushRelay.value) return
        viewModelScope.launch {
            _isSavingPushRelay.value = true
            repository.savePushRelayConfig(workerUrl, enabled)
                .onSuccess {
                    _toastEvents.tryEmit(
                        if (enabled) "Instant FCM Push Relay enabled for all users!"
                        else "Push Relay disabled."
                    )
                }
                .onFailure { err ->
                    _toastEvents.tryEmit(err.localizedMessage ?: "Failed to save Push Relay URL")
                }
            _isSavingPushRelay.value = false
        }
    }

    fun testPushRelay(workerUrl: String) {
        if (_isSavingPushRelay.value) return
        viewModelScope.launch {
            _isSavingPushRelay.value = true
            val res = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                PushRelayClient.testHealth(workerUrl)
            }
            _isSavingPushRelay.value = false
            res.onSuccess { configured ->
                if (configured) {
                    _toastEvents.tryEmit("Worker is LIVE and Firebase secret is configured!")
                } else {
                    _toastEvents.tryEmit("Worker responded, but FIREBASE_SERVICE_ACCOUNT secret is missing.")
                }
            }.onFailure { err ->
                _toastEvents.tryEmit("Test failed: ${err.localizedMessage ?: "Unreachable"}")
            }
        }
    }

    suspend fun goOfflineBeforeSignOut() {
        repository.setOnlinePresence(false)
    }

    private fun currentPublicProfileFallback(): PublicProfile {
        val existing = publicProfile.value
        if (existing != null) {
            return if (existing.publicKey.isNotBlank()) existing
            else existing.copy(publicKey = repository.getMyPublicKeyBase64())
        }
        return PublicProfile(
            uid = currentUserId,
            displayName = currentUser.displayName?.takeIf { it.isNotBlank() }
                ?: currentUser.email?.substringBefore("@")
                ?: "BaatCheet User",
            displayNameLower = (currentUser.displayName ?: "user").lowercase(),
            photoUrl = currentUser.photoUrl?.toString().orEmpty(),
            publicKey = repository.getMyPublicKeyBase64()
        )
    }

    private fun unwrapOrThrow(error: Throwable, tag: String): Throwable {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val root = firestoreError ?: error
        Log.w(TAG, "$tag error", root)
        return root
    }

    override fun onCleared() {
        peerProfileJobs.values.forEach { it.cancel() }
        peerProfileJobs.clear()
        super.onCleared()
    }

    private companion object {
        const val TAG = "BaatCheetVM"
        const val STOP_TIMEOUT = 5000L
        const val MAX_LIVE_PEER_LISTENERS = 60
        const val OWNER_EMAIL = "lankeshaat89@gmail.com"
    }
}

private data class MessageDecryptContext(
    val chatId: String?,
    val ref: ChatRef?,
    val livePeerPublicKey: String,
    val memberPeerPublicKey: String,
    val groupKeyRevision: Int
)
