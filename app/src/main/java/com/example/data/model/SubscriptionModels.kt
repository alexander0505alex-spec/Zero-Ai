package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import java.util.Date

object AppConstants {
    const val ADMIN_EMAIL = "nbb468277@gmail.com"
    val ADMIN_CUSTOM_IDS = setOf("ZR-620152")
    const val CONTACT_PHONE = "+77770981644"
    const val WHATSAPP_DIGITS = "77770981644"
    const val FREE_MESSAGES_LIMIT = 25
    const val FREE_PHOTOS_LIMIT = 5
}

enum class SubscriptionPlan(
    val key: String,
    val priceKzt: Int,
    val messagesLimit: Int, // -1 means unlimited
    val photosLimit: Int    // -1 means unlimited
) {
    FREE("free", 0, AppConstants.FREE_MESSAGES_LIMIT, AppConstants.FREE_PHOTOS_LIMIT),
    PREMIUM("premium", 390, 150, 30),
    PRO("pro", 790, 500, 100),
    MAX("max", 1190, -1, -1);

    val isUnlimitedMessages: Boolean get() = messagesLimit < 0
    val isUnlimitedPhotos: Boolean get() = photosLimit < 0

    fun displayName(language: AppLanguage): String = when (this) {
        FREE -> when (language) {
            AppLanguage.KAZAKH -> "Тегін"
            AppLanguage.RUSSIAN -> "Бесплатный"
            AppLanguage.ENGLISH -> "Free"
        }
        PREMIUM -> when (language) {
            AppLanguage.KAZAKH -> "Премиум"
            AppLanguage.RUSSIAN -> "Премиум"
            AppLanguage.ENGLISH -> "Premium"
        }
        PRO -> when (language) {
            AppLanguage.KAZAKH -> "Про"
            AppLanguage.RUSSIAN -> "Про"
            AppLanguage.ENGLISH -> "Pro"
        }
        MAX -> when (language) {
            AppLanguage.KAZAKH -> "Макс"
            AppLanguage.RUSSIAN -> "Макс"
            AppLanguage.ENGLISH -> "Max"
        }
    }

    companion object {
        fun fromKey(raw: String?): SubscriptionPlan =
            entries.firstOrNull { it.key.equals(raw, ignoreCase = true) } ?: FREE
    }
}

@Keep
@IgnoreExtraProperties
data class UserAccount(
    @DocumentId val id: String = "",
    val userId: String = "",
    val customId: String = "",
    val displayName: String = "",
    val email: String = "",
    val photoUrl: String? = null,
    val plan: String = SubscriptionPlan.FREE.key,
    val messagesUsed: Long = 0L,
    val photosUsed: Long = 0L,
    val planExpiresAt: Timestamp? = null,
    val role: String = "user",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun rawPlan(): SubscriptionPlan = SubscriptionPlan.fromKey(plan)

    fun isPlanExpired(): Boolean {
        val raw = rawPlan()
        if (raw == SubscriptionPlan.FREE) return false
        val expires = planExpiresAt?.toDate() ?: return false
        return expires.before(Date())
    }

    fun effectivePlan(): SubscriptionPlan =
        if (isPlanExpired()) SubscriptionPlan.FREE else rawPlan()

    fun isAdminUser(emailVerified: Boolean): Boolean =
        (emailVerified && email.equals(AppConstants.ADMIN_EMAIL, ignoreCase = true)) ||
            customId.trim().uppercase() in AppConstants.ADMIN_CUSTOM_IDS ||
            role.equals("admin", ignoreCase = true)

    fun canSendMessage(isAdmin: Boolean): Boolean {
        if (isAdmin) return true
        val active = effectivePlan()
        return active.isUnlimitedMessages || messagesUsed < active.messagesLimit
    }

    fun canSendPhoto(isAdmin: Boolean): Boolean {
        if (isAdmin) return true
        val active = effectivePlan()
        return active.isUnlimitedPhotos || photosUsed < active.photosLimit
    }

    fun remainingMessages(isAdmin: Boolean): Int {
        if (isAdmin) return -1
        val active = effectivePlan()
        if (active.isUnlimitedMessages) return -1
        return (active.messagesLimit - messagesUsed.toInt()).coerceAtLeast(0)
    }

    fun remainingPhotos(isAdmin: Boolean): Int {
        if (isAdmin) return -1
        val active = effectivePlan()
        if (active.isUnlimitedPhotos) return -1
        return (active.photosLimit - photosUsed.toInt()).coerceAtLeast(0)
    }
}

sealed interface AccountUiState {
    data object Loading : AccountUiState
    data class Ready(val account: UserAccount) : AccountUiState
    data class Error(val message: String) : AccountUiState
}
