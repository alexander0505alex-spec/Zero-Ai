package com.example.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "messages",
    foreignKeys = [
        ForeignKey(
            entity = ChatEntity::class,
            parentColumns = ["id"],
            childColumns = ["chatId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("chatId")]
)
data class MessageEntity(
    @PrimaryKey val id: String,
    val chatId: String,
    val role: String, // "user" or "assistant"
    val content: String,
    val imageLocalPath: String? = null,
    val attachmentName: String? = null,
    val attachmentSizeBytes: Long = 0L,
    val attachmentContent: String? = null,
    val modelId: String? = null,
    val isError: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)
