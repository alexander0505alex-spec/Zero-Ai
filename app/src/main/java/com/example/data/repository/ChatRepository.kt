package com.example.data.repository

import com.example.data.local.ChatEntity
import com.example.data.local.MessageEntity
import com.example.data.local.SecurePreferences
import com.example.data.local.ZeroAiDao
import com.example.data.model.ApiTestState
import com.example.data.model.CreatorIdentity
import com.example.data.model.OpenRouterModel
import com.example.data.model.PendingFile
import com.example.data.model.PendingImage
import com.example.data.model.UserSettings
import com.example.data.remote.OpenRouterClient
import com.example.data.remote.OutboundMessage
import com.example.data.remote.StreamEvent
import com.example.util.MediaHelper
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import java.util.UUID

class ChatRepository(
    private val dao: ZeroAiDao,
    private val openRouterClient: OpenRouterClient,
    val preferences: SecurePreferences
) {
    val chatsFlow: Flow<List<ChatEntity>> = dao.observeAllChats()
    val settingsFlow: StateFlow<UserSettings> = preferences.settingsFlow

    fun observeMessages(chatId: String): Flow<List<MessageEntity>> =
        dao.observeMessagesForChat(chatId)

    suspend fun ensureChat(chatId: String?, firstMessageText: String, modelId: String): ChatEntity {
        if (!chatId.isNullOrBlank()) {
            val existing = dao.getChatById(chatId)
            if (existing != null) return existing
        }
        val id = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val title = generateTitle(firstMessageText)
        val chat = ChatEntity(
            id = id,
            title = title,
            modelId = modelId,
            createdAt = now,
            updatedAt = now
        )
        dao.upsertChat(chat)
        return chat
    }

    suspend fun renameChat(chatId: String, newTitle: String) {
        val cleaned = newTitle.trim().take(80)
        if (cleaned.isNotEmpty()) {
            dao.renameChat(chatId, cleaned)
        }
    }

    suspend fun deleteChat(chatId: String) {
        val images = dao.getImagePathsForChat(chatId)
        images.forEach { MediaHelper.deleteLocalImage(it) }
        dao.deleteChatById(chatId)
    }

    suspend fun deleteAllChats() {
        val images = dao.getAllImagePaths()
        images.forEach { MediaHelper.deleteLocalImage(it) }
        dao.deleteAllChats()
    }

    suspend fun insertUserMessage(
        chatId: String,
        text: String,
        image: PendingImage?,
        file: PendingFile?,
        modelId: String
    ): MessageEntity {
        val msg = MessageEntity(
            id = UUID.randomUUID().toString(),
            chatId = chatId,
            role = "user",
            content = text.trim(),
            imageLocalPath = image?.localPath,
            attachmentName = file?.displayName,
            attachmentSizeBytes = file?.sizeBytes ?: 0L,
            attachmentContent = file?.extractedText,
            modelId = modelId,
            createdAt = System.currentTimeMillis()
        )
        dao.upsertMessage(msg)
        dao.touchChat(chatId, msg.createdAt)
        return msg
    }

    suspend fun insertAssistantPlaceholder(chatId: String, modelId: String): MessageEntity {
        val msg = MessageEntity(
            id = UUID.randomUUID().toString(),
            chatId = chatId,
            role = "assistant",
            content = "",
            modelId = modelId,
            createdAt = System.currentTimeMillis() + 1
        )
        dao.upsertMessage(msg)
        return msg
    }

    suspend fun updateMessageContent(messageId: String, content: String, isError: Boolean = false) {
        dao.updateMessageContent(messageId, content, isError)
    }

    suspend fun deleteMessage(messageId: String) {
        dao.deleteMessageById(messageId)
    }

    suspend fun buildOutboundMessages(
        chatId: String,
        settings: UserSettings,
        upToTimestamp: Long? = null
    ): List<OutboundMessage> {
        val history = dao.getMessagesForChat(chatId)
            .filter { !it.isError }
            .filter { upToTimestamp == null || it.createdAt <= upToTimestamp }
            .takeLast(MAX_CONTEXT_MESSAGES)

        val result = mutableListOf<OutboundMessage>()
        val systemPrompt = CreatorIdentity.buildSystemPrompt(
            language = settings.language,
            customInstructions = settings.customSystemPrompt,
            userName = settings.displayName
        )
        result.add(OutboundMessage(role = "system", text = systemPrompt))

        for (item in history) {
            if (item.role == "assistant" && item.content.isBlank()) continue
            val textBuilder = StringBuilder()
            if (item.content.isNotBlank()) {
                textBuilder.append(item.content)
            }
            if (!item.attachmentName.isNullOrBlank() && !item.attachmentContent.isNullOrBlank()) {
                if (textBuilder.isNotEmpty()) textBuilder.append("\n\n")
                textBuilder.append("--- Attached file: ${item.attachmentName} ---\n")
                textBuilder.append(item.attachmentContent)
                textBuilder.append("\n--- End of file ---")
            }

            // Encode local image only for the latest messages to keep payloads fast
            val isRecent = item === history.lastOrNull() ||
                item === history.getOrNull(history.size - 2)
            val dataUrl = if (isRecent && !item.imageLocalPath.isNullOrBlank()) {
                MediaHelper.encodeImageToDataUrl(item.imageLocalPath)
            } else null

            result.add(
                OutboundMessage(
                    role = item.role,
                    text = textBuilder.toString().ifBlank { "Please analyze the attached content." },
                    imageDataUrl = dataUrl
                )
            )
        }
        return result
    }

    fun streamCompletion(
        modelId: String,
        messages: List<OutboundMessage>,
        settings: UserSettings
    ): Flow<StreamEvent> {
        val apiKey = preferences.getEffectiveApiKey()
        return openRouterClient.streamChatCompletion(
            apiKey = apiKey,
            modelId = modelId,
            messages = messages,
            temperature = settings.temperature,
            maxTokens = settings.maxTokens
        )
    }

    suspend fun nonStreamCompletion(
        modelId: String,
        messages: List<OutboundMessage>,
        settings: UserSettings
    ): Result<String> {
        val apiKey = preferences.getEffectiveApiKey()
        return openRouterClient.chatCompletion(
            apiKey = apiKey,
            modelId = modelId,
            messages = messages,
            temperature = settings.temperature,
            maxTokens = settings.maxTokens
        )
    }

    suspend fun verifyApiKey(candidateKey: String? = null): ApiTestState {
        val key = candidateKey?.trim()?.takeIf { it.isNotEmpty() }
            ?: preferences.getEffectiveApiKey()
        return openRouterClient.verifyApiKey(key)
    }

    suspend fun fetchLiveModels(): Result<List<OpenRouterModel>> {
        val key = preferences.getEffectiveApiKey().takeIf { it.isNotBlank() }
        return openRouterClient.fetchModels(key)
    }

    suspend fun getMessagesForChat(chatId: String): List<MessageEntity> =
        dao.getMessagesForChat(chatId)

    suspend fun updateChatModel(chatId: String, modelId: String) {
        dao.updateChatModel(chatId, modelId)
    }

    private fun generateTitle(text: String): String {
        val singleLine = text.replace(Regex("\\s+"), " ").trim()
        if (singleLine.isEmpty()) return "New Chat"
        return if (singleLine.length <= 42) singleLine else singleLine.take(40).trimEnd() + "…"
    }

    companion object {
        private const val MAX_CONTEXT_MESSAGES = 24
    }
}
