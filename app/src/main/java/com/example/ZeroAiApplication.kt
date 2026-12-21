package com.example

import android.app.Application
import com.example.data.local.SecurePreferences
import com.example.data.local.ZeroAiDatabase
import com.example.data.remote.AccountRepository
import com.example.data.remote.OpenRouterClient
import com.example.data.repository.ChatRepository
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore

class ZeroAiApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        if (FirebaseApp.getApps(this).none { it.name == FirebaseApp.DEFAULT_APP_NAME }) {
            FirebaseApp.initializeApp(this)
        }
    }

    val firebaseAuth: FirebaseAuth? by lazy {
        FirebaseApp.getApps(this)
            .firstOrNull { it.name == FirebaseApp.DEFAULT_APP_NAME }
            ?.let { FirebaseAuth.getInstance(it) }
    }

    val database: ZeroAiDatabase by lazy { ZeroAiDatabase.getInstance(this) }
    val preferences: SecurePreferences by lazy { SecurePreferences(this) }
    val openRouterClient: OpenRouterClient by lazy { OpenRouterClient() }
    val firestore: FirebaseFirestore by lazy {
        FirebaseFirestore.getInstance(getString(R.string.firestore_database_id))
    }
    val accountRepository: AccountRepository by lazy { AccountRepository(firestore) }
    val chatRepository: ChatRepository by lazy {
        ChatRepository(
            dao = database.zeroAiDao(),
            openRouterClient = openRouterClient,
            preferences = preferences
        )
    }
}
