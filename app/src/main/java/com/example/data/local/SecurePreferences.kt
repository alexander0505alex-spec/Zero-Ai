package com.example.data.local

import android.content.Context
import android.content.SharedPreferences
import com.example.BuildConfig
import com.example.data.model.ApiKeySource
import com.example.data.model.AppLanguage
import com.example.data.model.CuratedModels
import com.example.data.model.ThemeMode
import com.example.data.model.UserSettings
import com.example.util.SecurityHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class SecurePreferences(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _settingsFlow = MutableStateFlow(loadSettings())
    val settingsFlow: StateFlow<UserSettings> = _settingsFlow.asStateFlow()

    private fun buildConfigApiKey(): String {
        val key = BuildConfig.OPENROUTER_API_KEY.trim()
        return if (key.isEmpty() || key == PLACEHOLDER_KEY || key.startsWith("YOUR_")) "" else key
    }

    fun getEffectiveApiKey(): String {
        val userKey = SecurityHelper.decrypt(prefs.getString(KEY_API_KEY_ENC, null)).trim()
        if (userKey.isNotEmpty()) return userKey
        return buildConfigApiKey()
    }

    fun getApiKeySource(): ApiKeySource {
        val userKey = SecurityHelper.decrypt(prefs.getString(KEY_API_KEY_ENC, null)).trim()
        if (userKey.isNotEmpty()) return ApiKeySource.USER_SAVED
        if (buildConfigApiKey().isNotEmpty()) return ApiKeySource.BUILD_CONFIG
        return ApiKeySource.NONE
    }

    fun saveApiKey(rawKey: String) {
        val cleaned = rawKey.trim()
        if (cleaned.isEmpty()) {
            prefs.edit().remove(KEY_API_KEY_ENC).apply()
        } else {
            val encrypted = SecurityHelper.encrypt(cleaned)
            prefs.edit().putString(KEY_API_KEY_ENC, encrypted).apply()
        }
        emitUpdated()
    }

    fun clearUserApiKey() {
        prefs.edit().remove(KEY_API_KEY_ENC).apply()
        emitUpdated()
    }

    fun setLanguage(language: AppLanguage) {
        prefs.edit().putString(KEY_LANGUAGE, language.code).apply()
        emitUpdated()
    }

    fun setThemeMode(themeMode: ThemeMode) {
        prefs.edit().putString(KEY_THEME_MODE, themeMode.key).apply()
        emitUpdated()
    }

    fun setSelectedModelId(modelId: String) {
        val cleaned = modelId.trim()
        if (cleaned.isNotEmpty()) {
            prefs.edit().putString(KEY_MODEL_ID, cleaned).apply()
            emitUpdated()
        }
    }

    fun setDisplayName(name: String) {
        prefs.edit().putString(KEY_DISPLAY_NAME, name.trim()).apply()
        emitUpdated()
    }

    fun setCustomSystemPrompt(prompt: String) {
        prefs.edit().putString(KEY_SYSTEM_PROMPT, prompt).apply()
        emitUpdated()
    }

    fun setTemperature(temp: Float) {
        prefs.edit().putFloat(KEY_TEMPERATURE, temp.coerceIn(0f, 2f)).apply()
        emitUpdated()
    }

    fun setMaxTokens(maxTokens: Int) {
        prefs.edit().putInt(KEY_MAX_TOKENS, maxTokens.coerceIn(256, 8192)).apply()
        emitUpdated()
    }

    fun setStreamingEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_STREAMING, enabled).apply()
        emitUpdated()
    }

    fun setAutoSpeakResponses(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_SPEAK, enabled).apply()
        emitUpdated()
    }

    private fun emitUpdated() {
        _settingsFlow.value = loadSettings()
    }

    private fun loadSettings(): UserSettings {
        val effectiveKey = getEffectiveApiKey()
        return UserSettings(
            language = AppLanguage.fromCode(prefs.getString(KEY_LANGUAGE, AppLanguage.KAZAKH.code)),
            themeMode = ThemeMode.fromKey(prefs.getString(KEY_THEME_MODE, ThemeMode.DARK.key)),
            selectedModelId = prefs.getString(KEY_MODEL_ID, CuratedModels.DEFAULT_MODEL_ID)
                ?.takeIf { it.isNotBlank() } ?: CuratedModels.DEFAULT_MODEL_ID,
            displayName = prefs.getString(KEY_DISPLAY_NAME, "") ?: "",
            customSystemPrompt = prefs.getString(KEY_SYSTEM_PROMPT, "") ?: "",
            temperature = prefs.getFloat(KEY_TEMPERATURE, 0.7f).coerceIn(0f, 2f),
            maxTokens = prefs.getInt(KEY_MAX_TOKENS, 2048).coerceIn(256, 8192),
            streamingEnabled = prefs.getBoolean(KEY_STREAMING, true),
            autoSpeakResponses = prefs.getBoolean(KEY_AUTO_SPEAK, false),
            apiKeySource = getApiKeySource(),
            maskedApiKey = SecurityHelper.maskApiKey(effectiveKey)
        )
    }

    companion object {
        private const val PREFS_NAME = "zero_ai_secure_prefs"
        private const val KEY_API_KEY_ENC = "api_key_enc"
        private const val KEY_LANGUAGE = "language"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_MODEL_ID = "selected_model_id"
        private const val KEY_DISPLAY_NAME = "display_name"
        private const val KEY_SYSTEM_PROMPT = "custom_system_prompt"
        private const val KEY_TEMPERATURE = "temperature"
        private const val KEY_MAX_TOKENS = "max_tokens"
        private const val KEY_STREAMING = "streaming_enabled"
        private const val KEY_AUTO_SPEAK = "auto_speak_responses"
        private const val PLACEHOLDER_KEY = "MY_OPENROUTER_API_KEY"
    }
}
