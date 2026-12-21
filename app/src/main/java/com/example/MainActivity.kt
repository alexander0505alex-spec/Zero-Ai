package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.model.AppScreen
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
            ZeroAiAppEntry()
        }
    }
}

@Composable
private fun ZeroAiAppEntry() {
    val context = LocalContext.current
    val app = context.applicationContext as ZeroAiApplication
    val settings by app.preferences.settingsFlow.collectAsStateWithLifecycle()
    val firebaseAuth = app.firebaseAuth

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
                    factory = ZeroAiViewModel.Factory(app, user?.uid.orEmpty())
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
