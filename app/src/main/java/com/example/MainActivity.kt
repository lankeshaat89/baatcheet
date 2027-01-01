package com.example

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.firebase.BaatCheetRepository
import com.example.data.notifications.BaatCheetNotifyService
import com.example.data.preferences.AppPreferences
import com.example.data.preferences.ToneLockManager
import com.example.ui.BaatCheetApp
import com.example.ui.auth.AuthScreen
import com.example.ui.theme.BaatCheetTheme
import com.example.ui.viewmodel.BaatCheetViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {

    private val pendingOpenChatId = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleLaunchIntent(intent)
        setContent {
            val openChatId by pendingOpenChatId.collectAsStateWithLifecycle()
            AppContent(
                pendingOpenChatId = openChatId,
                onConsumedOpenChatId = { pendingOpenChatId.value = null }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleLaunchIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        BaatCheetNotifyService.isAppForeground = true
    }

    override fun onStop() {
        BaatCheetNotifyService.isAppForeground = false
        super.onStop()
    }

    private fun handleLaunchIntent(intent: Intent?) {
        if (intent == null) return
        val chatId = intent.getStringExtra(ToneLockManager.EXTRA_OPEN_CHAT_ID)
            ?.takeIf { it.isNotBlank() }
            ?: intent.getStringExtra("chatId")?.takeIf { it.isNotBlank() }
        if (!chatId.isNullOrBlank()) {
            pendingOpenChatId.value = chatId
            intent.removeExtra(ToneLockManager.EXTRA_OPEN_CHAT_ID)
            intent.removeExtra("chatId")
        }
        val isIncomingCall = intent.getBooleanExtra(ToneLockManager.EXTRA_IS_INCOMING_CALL, false)
        if (isIncomingCall) {
            allowShowOverLockScreen()
            intent.removeExtra(ToneLockManager.EXTRA_IS_INCOMING_CALL)
        }
    }

    private fun allowShowOverLockScreen() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                setShowWhenLocked(true)
                setTurnScreenOn(true)
            } else {
                @Suppress("DEPRECATION")
                window.addFlags(
                    WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                        WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
                )
            }
        } catch (_: Exception) {}
    }
}

@Composable
fun AppContent(
    pendingOpenChatId: String? = null,
    onConsumedOpenChatId: () -> Unit = {}
) {
    val context = LocalContext.current
    val preferences = remember(context) { AppPreferences(context.applicationContext) }
    val darkMode by preferences.darkModeFlow.collectAsStateWithLifecycle(initialValue = true)

    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose {
            Firebase.auth.removeAuthStateListener(listener)
        }
    }

    BaatCheetTheme(darkTheme = darkMode) {
        val user = currentUser
        if (user == null) {
            AuthScreen(onAuthSuccess = { currentUser = Firebase.auth.currentUser })
        } else {
            val uid = user.uid
            key(uid) {
                val viewModel: BaatCheetViewModel = viewModel(
                    key = uid,
                    factory = viewModelFactory {
                        initializer {
                            val app = checkNotNull(this[APPLICATION_KEY]) {
                                "APPLICATION_KEY missing from CreationExtras"
                            }
                            BaatCheetViewModel(
                                repository = BaatCheetRepository(app, uid),
                                preferences = AppPreferences(app),
                                currentUserId = uid,
                                currentUser = user
                            )
                        }
                    }
                )
                val vmDarkMode by viewModel.darkMode.collectAsStateWithLifecycle()
                BaatCheetApp(
                    viewModel = viewModel,
                    currentUserId = uid,
                    darkMode = vmDarkMode,
                    pendingOpenChatId = pendingOpenChatId,
                    onConsumedOpenChatId = onConsumedOpenChatId
                )
            }
        }
    }
}
