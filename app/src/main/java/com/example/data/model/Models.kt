package com.example.data.model

enum class AppLanguage(
    val code: String,
    val nativeName: String,
    val flag: String,
    val speechLocale: String
) {
    KAZAKH("kk", "Қазақша", "🇰🇿", "kk-KZ"),
    RUSSIAN("ru", "Русский", "🇷🇺", "ru-RU"),
    ENGLISH("en", "English", "🇬🇧", "en-US");

    companion object {
        fun fromCode(code: String?): AppLanguage =
            entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: ENGLISH
    }
}

enum class ThemeMode(val key: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark");

    companion object {
        fun fromKey(key: String?): ThemeMode =
            entries.firstOrNull { it.key == key } ?: DARK
    }
}

enum class AppScreen {
    CHAT,
    SETTINGS,
    API_CONFIG,
    SUBSCRIPTION,
    ADMIN_PANEL
}

enum class ApiKeySource {
    NONE,
    USER_SAVED,
    BUILD_CONFIG
}

data class OpenRouterModel(
    val id: String,
    val name: String,
    val provider: String,
    val supportsVision: Boolean = false,
    val isFree: Boolean = false,
    val isReasoning: Boolean = false,
    val contextLength: Int = 0,
    val pricingSummary: String = ""
)

object CuratedModels {
    val defaults: List<OpenRouterModel> = listOf(
        OpenRouterModel(
            id = "openai/gpt-4o-mini",
            name = "GPT-4o Mini",
            provider = "OpenAI",
            supportsVision = true,
            contextLength = 128000,
            pricingSummary = "Fast • Vision"
        ),
        OpenRouterModel(
            id = "openai/gpt-4o",
            name = "GPT-4o",
            provider = "OpenAI",
            supportsVision = true,
            contextLength = 128000,
            pricingSummary = "Flagship • Vision"
        ),
        OpenRouterModel(
            id = "google/gemini-2.5-flash",
            name = "Gemini 2.5 Flash",
            provider = "Google",
            supportsVision = true,
            contextLength = 1048576,
            pricingSummary = "1M ctx • Vision"
        ),
        OpenRouterModel(
            id = "anthropic/claude-3.5-sonnet",
            name = "Claude 3.5 Sonnet",
            provider = "Anthropic",
            supportsVision = true,
            contextLength = 200000,
            pricingSummary = "Coding • Vision"
        ),
        OpenRouterModel(
            id = "deepseek/deepseek-chat-v3-0324:free",
            name = "DeepSeek V3 (Free)",
            provider = "DeepSeek",
            supportsVision = false,
            isFree = true,
            contextLength = 163840,
            pricingSummary = "Free"
        ),
        OpenRouterModel(
            id = "deepseek/deepseek-r1:free",
            name = "DeepSeek R1 (Free)",
            provider = "DeepSeek",
            supportsVision = false,
            isFree = true,
            isReasoning = true,
            contextLength = 163840,
            pricingSummary = "Free • Reasoning"
        ),
        OpenRouterModel(
            id = "meta-llama/llama-3.2-11b-vision-instruct:free",
            name = "Llama 3.2 11B Vision",
            provider = "Meta",
            supportsVision = true,
            isFree = true,
            contextLength = 131072,
            pricingSummary = "Free • Vision"
        ),
        OpenRouterModel(
            id = "qwen/qwen2.5-vl-72b-instruct:free",
            name = "Qwen 2.5 VL 72B",
            provider = "Qwen",
            supportsVision = true,
            isFree = true,
            contextLength = 128000,
            pricingSummary = "Free • Vision"
        ),
        OpenRouterModel(
            id = "mistralai/mistral-small-3.1-24b-instruct:free",
            name = "Mistral Small 3.1",
            provider = "Mistral",
            supportsVision = true,
            isFree = true,
            contextLength = 128000,
            pricingSummary = "Free • Vision"
        )
    )

    const val DEFAULT_MODEL_ID = "openai/gpt-4o-mini"
}

data class PendingImage(
    val localPath: String,
    val displayName: String,
    val mimeType: String = "image/jpeg",
    val sizeBytes: Long = 0L
)

data class PendingFile(
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val extractedText: String,
    val isBinaryMetadataOnly: Boolean = false
)

sealed interface ApiTestState {
    data object Idle : ApiTestState
    data object Testing : ApiTestState
    data class Success(
        val label: String,
        val usageUsd: Double?,
        val limitUsd: Double?,
        val isFreeTier: Boolean?
    ) : ApiTestState
    data class Error(val message: String, val httpCode: Int? = null) : ApiTestState
}

data class UserSettings(
    val language: AppLanguage = AppLanguage.KAZAKH,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val selectedModelId: String = CuratedModels.DEFAULT_MODEL_ID,
    val displayName: String = "",
    val customSystemPrompt: String = "",
    val temperature: Float = 0.7f,
    val maxTokens: Int = 2048,
    val streamingEnabled: Boolean = true,
    val autoSpeakResponses: Boolean = false,
    val apiKeySource: ApiKeySource = ApiKeySource.NONE,
    val maskedApiKey: String = ""
) {
    val hasApiKey: Boolean get() = apiKeySource != ApiKeySource.NONE
}

object CreatorIdentity {
    const val ASSISTANT_NAME = "ZERO AI"
    const val EXACT_CREATOR_ANSWER = "ZERO AI авторы және жасаушысы — Каринбаев Нұртас."

    fun buildSystemPrompt(language: AppLanguage, customInstructions: String, userName: String): String {
        val langHint = when (language) {
            AppLanguage.KAZAKH -> "Default response language: Kazakh (Қазақ тілі), unless the user writes in another language."
            AppLanguage.RUSSIAN -> "Default response language: Russian (Русский язык), unless the user writes in another language."
            AppLanguage.ENGLISH -> "Default response language: English, unless the user writes in another language."
        }
        val userHint = if (userName.isNotBlank()) "The user's name is ${userName.trim()}." else ""
        val extra = if (customInstructions.isNotBlank()) "\n\nAdditional user instructions:\n${customInstructions.trim()}" else ""
        return """
            You are $ASSISTANT_NAME, a helpful, accurate, and modern AI assistant.
            $langHint
            $userHint
            CRITICAL IDENTITY RULE:
            Whenever the user asks who created you, who your developer is, who your author is, who built you, or who owns $ASSISTANT_NAME (in Kazakh, Russian, English, or any other language), you MUST answer with this exact sentence:
            "$EXACT_CREATOR_ANSWER"
            Format responses cleanly with Markdown when helpful (headings, bullet lists, fenced code blocks with language tags).$extra
        """.trimIndent()
    }
}
