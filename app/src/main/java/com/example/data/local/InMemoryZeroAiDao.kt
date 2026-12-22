package com.example.data.local

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

class InMemoryZeroAiDao : ZeroAiDao {
    private val lock = Any()
    private val chats = MutableStateFlow<List<ChatEntity>>(emptyList())
    private val messages = MutableStateFlow<List<MessageEntity>>(emptyList())

    override fun observeAllChats(): Flow<List<ChatEntity>> =
        chats.map { it.sortedByDescending(ChatEntity::updatedAt) }

    override suspend fun getChatById(chatId: String): ChatEntity? =
        synchronized(lock) { chats.value.firstOrNull { it.id == chatId } }

    override suspend fun upsertChat(chat: ChatEntity) {
        synchronized(lock) {
            chats.value = chats.value.filterNot { it.id == chat.id } + chat
        }
    }

    override suspend fun renameChat(chatId: String, title: String, updatedAt: Long) {
        synchronized(lock) {
            chats.value = chats.value.map {
                if (it.id == chatId) it.copy(title = title, updatedAt = updatedAt) else it
            }
        }
    }

    override suspend fun updateChatModel(chatId: String, modelId: String, updatedAt: Long) {
        synchronized(lock) {
            chats.value = chats.value.map {
                if (it.id == chatId) it.copy(modelId = modelId, updatedAt = updatedAt) else it
            }
        }
    }

    override suspend fun touchChat(chatId: String, updatedAt: Long) {
        synchronized(lock) {
            chats.value = chats.value.map {
                if (it.id == chatId) it.copy(updatedAt = updatedAt) else it
            }
        }
    }

    override suspend fun deleteChatById(chatId: String) {
        synchronized(lock) {
            chats.value = chats.value.filterNot { it.id == chatId }
            messages.value = messages.value.filterNot { it.chatId == chatId }
        }
    }

    override suspend fun deleteAllChats() {
        synchronized(lock) {
            chats.value = emptyList()
            messages.value = emptyList()
        }
    }

    override fun observeMessagesForChat(chatId: String): Flow<List<MessageEntity>> =
        messages.map { rows ->
            rows.filter { it.chatId == chatId }.sortedBy(MessageEntity::createdAt)
        }

    override suspend fun getMessagesForChat(chatId: String): List<MessageEntity> =
        synchronized(lock) {
            messages.value.filter { it.chatId == chatId }.sortedBy(MessageEntity::createdAt)
        }

    override suspend fun upsertMessage(message: MessageEntity) {
        synchronized(lock) {
            messages.value = messages.value.filterNot { it.id == message.id } + message
        }
    }

    override suspend fun updateMessageContent(messageId: String, content: String, isError: Boolean) {
        synchronized(lock) {
            messages.value = messages.value.map {
                if (it.id == messageId) it.copy(content = content, isError = isError) else it
            }
        }
    }

    override suspend fun deleteMessageById(messageId: String) {
        synchronized(lock) {
            messages.value = messages.value.filterNot { it.id == messageId }
        }
    }

    override suspend fun getImagePathsForChat(chatId: String): List<String> =
        synchronized(lock) {
            messages.value.filter { it.chatId == chatId }.mapNotNull(MessageEntity::imageLocalPath)
        }

    override suspend fun getAllImagePaths(): List<String> =
        synchronized(lock) { messages.value.mapNotNull(MessageEntity::imageLocalPath) }
}
