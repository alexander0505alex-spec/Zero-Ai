package com.example

import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.model.AppScreen
import com.example.data.repository.ChatRepository
import com.example.ui.screens.AdminPanelScreen
import com.example.ui.screens.ApiConfigScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SubscriptionScreen
import com.example.ui.theme.ZeroAiTheme
import com.example.ui.viewmodel.ZeroAiViewModel
import com.google.firebase.auth.FirebaseAuth

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            StartupDiagnosticRoot()
        }
    }
}

@Composable
private fun StartupDiagnosticRoot() {
    val context = LocalContext.current
    val app = context.applicationContext as ZeroAiApplication
    var retryToken by remember { mutableStateOf(0) }
    var startupState by remember { mutableStateOf<StartupState>(StartupState.Checking) }

    LaunchedEffect(retryToken) {
        startupState = StartupState.Checking
        try {
            app.verifyLocalDatabase()
            startupState = StartupState.Ready(
                repository = app.chatRepository,
                firebaseAuth = app.firebaseAuth
            )
        } catch (error: Exception) {
            Log.e(ZeroAiApplication.STARTUP_TAG, "Local database startup failed.", error)
            startupState = StartupState.DatabaseUnavailable
        }
    }

    when (val state = startupState) {
        StartupState.Checking, StartupState.DatabaseUnavailable ->
            StartupDiagnosticScreen(
                isChecking = state == StartupState.Checking,
                onRetry = { retryToken++ },
                onContinueWithoutHistory = {
                    startupState = StartupState.Ready(
                        repository = app.inMemoryChatRepository,
                        firebaseAuth = null
                    )
                }
            )
        is StartupState.Ready -> ZeroAiAppEntry(
            app = app,
            repository = state.repository,
            firebaseAuth = state.firebaseAuth
        )
    }
}

@Composable
private fun StartupDiagnosticScreen(
    isChecking: Boolean,
    onRetry: () -> Unit,
    onContinueWithoutHistory: () -> Unit
) {
    ZeroAiTheme {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                if (isChecking) "Starting ZERO AI…" else "Chat history could not be opened."
            )
            if (!isChecking) {
                Button(onClick = onRetry, modifier = Modifier.padding(top = 16.dp)) {
                    Text("Retry")
                }
                Button(
                    onClick = onContinueWithoutHistory,
                    modifier = Modifier.padding(top = 8.dp)
                ) {
                    Text("Continue without saved history")
                }
            }
        }
    }
}

private sealed interface StartupState {
    data object Checking : StartupState
    data object DatabaseUnavailable : StartupState
    data class Ready(
        val repository: ChatRepository,
        val firebaseAuth: FirebaseAuth?
    ) : StartupState
}

@Composable
private fun ZeroAiAppEntry(
    app: ZeroAiApplication,
    repository: ChatRepository,
    firebaseAuth: FirebaseAuth?
) {
    val settings by repository.settingsFlow.collectAsStateWithLifecycle()
    var currentUser by remember(firebaseAuth) { mutableStateOf(firebaseAuth?.currentUser) }

    DisposableEffect(firebaseAuth) {
        if (firebaseAuth == null) {
            onDispose {}
        } else {
            val listener = FirebaseAuth.AuthStateListener { auth ->
                currentUser = auth.currentUser
            }
            firebaseAuth.addAuthStateListener(listener)
            onDispose { firebaseAuth.removeAuthStateListener(listener) }
        }
    }

    ZeroAiTheme(themeMode = settings.themeMode) {
        val user = currentUser
        if (user == null && firebaseAuth != null) {
            AuthScreen(
                firebaseAuth = firebaseAuth,
                selectedLanguage = settings.language,
                onLanguageSelected = { lang -> app.preferences.setLanguage(lang) },
                onAuthSuccess = { currentUser = firebaseAuth?.currentUser }
            )
        } else {
            val sessionKey = user?.uid ?: "guest"
            key(sessionKey) {
                val vm: ZeroAiViewModel = viewModel(
                    key = sessionKey,
                    factory = ZeroAiViewModel.Factory(
                        application = app,
                        uid = user?.uid.orEmpty(),
                        repository = repository
                    )
                )
                ZeroAiAuthenticatedRoot(
                    viewModel = vm,
                    onSignedOut = { currentUser = null }
                )
            }
        }
    }
}

@Composable
private fun ZeroAiAuthenticatedRoot(
    viewModel: ZeroAiViewModel,
    onSignedOut: () -> Unit
) {
    val currentScreen by viewModel.currentScreen.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(viewModel) {
        viewModel.snackbarEvents.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    Crossfade(
        targetState = currentScreen,
        animationSpec = tween(220),
        label = "screenTransition"
    ) { screen ->
        when (screen) {
            AppScreen.CHAT -> ChatScreen(
                viewModel = viewModel,
                snackbarHostState = snackbarHostState
            )
            AppScreen.SETTINGS -> SettingsScreen(
                viewModel = viewModel,
                snackbarHostState = snackbarHostState,
                onSignedOut = onSignedOut,
                onBack = { viewModel.navigateTo(AppScreen.CHAT) }
            )
            AppScreen.API_CONFIG -> ApiConfigScreen(
                viewModel = viewModel,
                snackbarHostState = snackbarHostState,
                onBack = { viewModel.navigateTo(AppScreen.CHAT) }
            )
            AppScreen.SUBSCRIPTION -> SubscriptionScreen(
                viewModel = viewModel,
                snackbarHostState = snackbarHostState,
                onBack = { viewModel.navigateTo(AppScreen.CHAT) }
            )
            AppScreen.ADMIN_PANEL -> AdminPanelScreen(
                viewModel = viewModel,
                snackbarHostState = snackbarHostState,
                onBack = { viewModel.navigateTo(AppScreen.CHAT) }
            )
        }
    }
}
