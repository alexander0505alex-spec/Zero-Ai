package com.example

import android.app.Application
import android.util.Log
import com.example.data.local.InMemoryZeroAiDao
import com.example.data.local.SecurePreferences
import com.example.data.local.ZeroAiDatabase
import com.example.data.remote.AccountRepository
import com.example.data.remote.OpenRouterClient
import com.example.data.repository.ChatRepository
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

class ZeroAiApplication : Application() {
    override fun onCreate() {
        super.onCreate()
    }

    val firebaseAuth: FirebaseAuth? by lazy {
        runCatching {
            val firebaseApp = FirebaseApp.getApps(this)
                .firstOrNull { it.name == FirebaseApp.DEFAULT_APP_NAME }
                ?: FirebaseApp.initializeApp(this)
            firebaseApp?.let(FirebaseAuth::getInstance)
        }.onFailure { error ->
            Log.e(STARTUP_TAG, "Firebase initialization failed; continuing as guest.", error)
        }.getOrNull()
    }

    val database: ZeroAiDatabase by lazy { ZeroAiDatabase.getInstance(this) }
    val preferences: SecurePreferences by lazy { SecurePreferences(this) }
    val openRouterClient: OpenRouterClient by lazy { OpenRouterClient() }
    val inMemoryDao: InMemoryZeroAiDao by lazy { InMemoryZeroAiDao() }
    val inMemoryChatRepository: ChatRepository by lazy {
        ChatRepository(
            dao = inMemoryDao,
            openRouterClient = openRouterClient,
            preferences = preferences
        )
    }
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

    suspend fun verifyLocalDatabase() {
        withContext(Dispatchers.IO) {
            database.zeroAiDao().observeAllChats().first()
        }
    }

    companion object {
        const val STARTUP_TAG = "ZeroAiStartup"
    }
}
