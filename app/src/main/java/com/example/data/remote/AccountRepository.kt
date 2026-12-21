package com.example.data.remote

import android.content.Context
import com.example.R
import com.example.data.model.AppConstants
import com.example.data.model.SubscriptionPlan
import com.example.data.model.UserAccount
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.Date
import kotlin.random.Random

class AccountRepository(private val db: FirebaseFirestore) {

    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val auth = Firebase.auth

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    private fun usersCollection() = db.collection("users")
    private fun userIdsCollection() = db.collection("user_ids")

    suspend fun ensureUserAccount(): Result<UserAccount> {
        val currentUser = auth.currentUser
            ?: return Result.failure(IllegalStateException("Not authenticated"))
        val uid = currentUser.uid
        val userDocRef = usersCollection().document(uid)
        return try {
            val snap = userDocRef.get().await()
            if (snap.exists()) {
                val existing = snap.toObject(
                    UserAccount::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                ) ?: return Result.failure(IllegalStateException("Invalid account document"))

                // Sync display name / photo if changed (partial update)
                val freshName = currentUser.displayName.orEmpty()
                    .ifBlank { existing.displayName }
                    .take(100)
                val freshPhoto = currentUser.photoUrl?.toString()?.take(500)
                if (freshName != existing.displayName || (freshPhoto != null && freshPhoto != existing.photoUrl)) {
                    val patch = mutableMapOf<String, Any>(
                        "displayName" to freshName,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    if (freshPhoto != null) patch["photoUrl"] = freshPhoto
                    runCatching { userDocRef.update(patch).await() }
                }
                return Result.success(existing)
            }

            // Generate unique Special ID (ZR-XXXXXX)
            val customId = allocateUniqueCustomId()
            val cleanName = currentUser.displayName.orEmpty().ifBlank {
                currentUser.email?.substringBefore("@").orEmpty()
            }.take(100)
            val cleanEmail = currentUser.email.orEmpty().take(200)
            val photoUrl = currentUser.photoUrl?.toString()?.take(500)

            val userPayload = mutableMapOf<String, Any>(
                "userId" to uid,
                "customId" to customId,
                "displayName" to cleanName,
                "email" to cleanEmail,
                "plan" to SubscriptionPlan.FREE.key,
                "messagesUsed" to 0L,
                "photosUsed" to 0L,
                "role" to "user",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (photoUrl != null) {
                userPayload["photoUrl"] = photoUrl
            }

            val indexPayload = mapOf(
                "userId" to uid,
                "customId" to customId,
                "createdAt" to FieldValue.serverTimestamp()
            )

            val batch = db.batch()
            batch.set(userIdsCollection().document(customId), indexPayload)
            batch.set(userDocRef, userPayload)
            batch.commit().await()

            val createdSnap = userDocRef.get().await()
            val createdAccount = createdSnap.toObject(
                UserAccount::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ) ?: UserAccount(
                id = uid,
                userId = uid,
                customId = customId,
                displayName = cleanName,
                email = cleanEmail,
                photoUrl = photoUrl,
                plan = SubscriptionPlan.FREE.key,
                messagesUsed = 0L,
                photosUsed = 0L,
                role = "user"
            )
            Result.success(createdAccount)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, userDocRef.path)
            Result.failure(e)
        }
    }

    private suspend fun allocateUniqueCustomId(): String {
        repeat(8) {
            val number = Random.nextInt(100000, 1000000)
            val candidate = "ZR-$number"
            val taken = try {
                userIdsCollection().document(candidate).get().await().exists()
            } catch (e: FirebaseFirestoreException) {
                if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                    true
                } else {
                    throw e
                }
            }
            if (!taken) return candidate
        }
        error("Could not generate a unique Special ID. Please retry.")
    }

    fun observeCurrentAccount(): Flow<UserAccount?> = flow {
        val uid = requireUserId()
        val path = "users/$uid"
        emitAll(
            usersCollection().document(uid)
                .snapshots()
                .map { snap ->
                    if (!snap.exists()) null
                    else snap.toObject(
                        UserAccount::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    suspend fun recordUsage(hasPhoto: Boolean): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}"
        return try {
            val uid = requireUserId()
            val ref = usersCollection().document(uid)
            docPath = ref.path
            val updates = mutableMapOf<String, Any>(
                "messagesUsed" to FieldValue.increment(1L),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (hasPhoto) {
                updates["photosUsed"] = FieldValue.increment(1L)
            }
            ref.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    // --- Admin Operations (enforced server-side by firestore.rules isAdmin()) ---

    fun isCurrentUserAdmin(account: UserAccount? = null): Boolean {
        val user = auth.currentUser ?: return false
        val isPrimaryEmail = user.isEmailVerified &&
            user.email.equals(AppConstants.ADMIN_EMAIL, ignoreCase = true)
        val isCustomIdAdmin = account?.customId?.trim()?.uppercase() in AppConstants.ADMIN_CUSTOM_IDS
        val hasAdminRole = account?.role.equals("admin", ignoreCase = true)
        return isPrimaryEmail || isCustomIdAdmin || hasAdminRole
    }

    fun observeAllUsers(): Flow<List<UserAccount>> = flow {
        val uid = requireUserId()
        val path = "users"
        emitAll(
            usersCollection()
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        UserAccount::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun findUserByCustomId(rawCustomId: String): Result<UserAccount?> {
        val normalized = normalizeCustomId(rawCustomId)
        val path = "user_ids/$normalized"
        return try {
            requireUserId()
            if (!CUSTOM_ID_REGEX.matches(normalized)) {
                return Result.failure(IllegalArgumentException("ID format must be ZR-XXXXXX"))
            }
            val indexSnap = userIdsCollection().document(normalized).get().await()
            if (!indexSnap.exists()) return Result.success(null)
            val targetUid = indexSnap.getString("userId")
                ?.takeIf { it.isNotBlank() }
                ?: return Result.success(null)
            val userSnap = usersCollection().document(targetUid).get().await()
            val account = userSnap.toObject(
                UserAccount::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            )
            Result.success(account)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            Result.failure(e)
        }
    }

    suspend fun adminUpdateSubscription(
        targetUid: String,
        newPlan: SubscriptionPlan,
        durationDays: Int = 30,
        resetUsage: Boolean = true
    ): Result<Unit> {
        val docPath = "users/$targetUid"
        return try {
            requireUserId()
            require(targetUid.isNotBlank()) { "Target user ID is required" }
            val updates = mutableMapOf<String, Any>(
                "plan" to newPlan.key,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (newPlan == SubscriptionPlan.FREE) {
                updates["planExpiresAt"] = FieldValue.delete()
            } else {
                val expiresMs = System.currentTimeMillis() + (durationDays.coerceAtLeast(1) * 86_400_000L)
                updates["planExpiresAt"] = Timestamp(Date(expiresMs))
            }
            if (resetUsage) {
                updates["messagesUsed"] = 0L
                updates["photosUsed"] = 0L
            }
            usersCollection().document(targetUid).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun adminResetUsage(targetUid: String): Result<Unit> {
        val docPath = "users/$targetUid"
        return try {
            requireUserId()
            require(targetUid.isNotBlank()) { "Target user ID is required" }
            usersCollection().document(targetUid).update(
                mapOf(
                    "messagesUsed" to 0L,
                    "photosUsed" to 0L,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    companion object {
        private val CUSTOM_ID_REGEX = Regex("^ZR-[0-9]{6}$")

        fun normalizeCustomId(raw: String): String {
            val cleaned = raw.trim().uppercase().replace(" ", "")
            return when {
                CUSTOM_ID_REGEX.matches(cleaned) -> cleaned
                Regex("^[0-9]{6}$").matches(cleaned) -> "ZR-$cleaned"
                cleaned.startsWith("ZR") && Regex("^[0-9]{6}$").matches(cleaned.removePrefix("ZR").removePrefix("-")) ->
                    "ZR-${cleaned.removePrefix("ZR").removePrefix("-")}"
                else -> cleaned
            }
        }
    }
}
