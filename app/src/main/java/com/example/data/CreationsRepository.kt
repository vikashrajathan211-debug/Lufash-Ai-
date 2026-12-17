package com.example.data

import android.content.Context
import com.example.R
import com.example.model.CreationStatus
import com.example.model.VideoCreation
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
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

class CreationsRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing creations.")
    }

    fun observeCreations(userId: String): Flow<List<VideoCreation>> = flow {
        val uid = auth.currentUser?.uid
        if (uid.isNullOrBlank() || uid != userId) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$userId/creations"
        emitAll(
            db.collection("users").document(userId).collection("creations")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        VideoCreation::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun createJob(creation: VideoCreation): Result<String> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/creations"
        return try {
            val uid = requireUserId()
            val trimmedPrompt = creation.prompt.trim()
            require(trimmedPrompt.isNotEmpty() && trimmedPrompt.length <= 2000) {
                "Prompt must be between 1 and 2000 characters."
            }
            require(creation.negativePrompt.length <= 1000) {
                "Negative prompt must be 1000 characters or fewer."
            }
            require(creation.referenceCount in 0L..6L) {
                "Reference image count must be between 0 and 6."
            }
            require(creation.durationSec in 4L..10L) {
                "Duration must be between 4 and 10 seconds."
            }

            val docRef = db.collection("users").document(uid).collection("creations").document()
            docPath = docRef.path
            val payload = creation.toCreateMap(uid)
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateJobProgress(
        userId: String,
        creationId: String,
        status: CreationStatus,
        operationName: String? = null,
        videoFileId: String? = null,
        remoteVideoUri: String? = null,
        localFilePath: String? = null,
        errorMessage: String? = null,
        qualityScore: Int? = null,
        qualitySummary: String? = null,
        retryCount: Int? = null,
        brainPlanSummary: String? = null
    ): Result<Unit> {
        var docPath = "users/$userId/creations/$creationId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch; refusing cross-user write." }
            require(creationId.isNotBlank()) { "Creation ID cannot be blank." }

            val docRef = db.collection("users").document(uid).collection("creations").document(creationId)
            docPath = docRef.path

            val updates = mutableMapOf<String, Any>(
                "status" to status.name,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (operationName != null) updates["operationName"] = operationName.take(500)
            if (videoFileId != null) updates["videoFileId"] = videoFileId.take(200)
            if (remoteVideoUri != null) updates["remoteVideoUri"] = remoteVideoUri.take(2000)
            if (localFilePath != null) updates["localFilePath"] = localFilePath.take(1000)
            if (errorMessage != null) updates["errorMessage"] = errorMessage.take(1000)
            if (qualityScore != null) updates["qualityScore"] = qualityScore.coerceIn(0, 100).toLong()
            if (qualitySummary != null) updates["qualitySummary"] = qualitySummary.take(500)
            if (retryCount != null) updates["retryCount"] = retryCount.coerceIn(0, 3).toLong()
            if (brainPlanSummary != null) updates["brainPlanSummary"] = brainPlanSummary.take(1000)

            docRef.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateCreationMetadata(
        userId: String,
        creationId: String,
        title: String? = null,
        savedToLibrary: Boolean? = null,
        localFilePath: String? = null
    ): Result<Unit> {
        var docPath = "users/$userId/creations/$creationId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch; refusing cross-user write." }
            require(creationId.isNotBlank()) { "Creation ID cannot be blank." }

            val docRef = db.collection("users").document(uid).collection("creations").document(creationId)
            docPath = docRef.path

            val updates = mutableMapOf<String, Any>(
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (title != null) {
                val safeTitle = title.trim().take(120)
                require(safeTitle.isNotEmpty()) { "Title cannot be empty." }
                updates["title"] = safeTitle
            }
            if (savedToLibrary != null) updates["savedToLibrary"] = savedToLibrary
            if (localFilePath != null) updates["localFilePath"] = localFilePath.take(1000)

            docRef.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteCreation(
        userId: String,
        creationId: String,
        localFilePath: String?
    ): Result<Unit> {
        var docPath = "users/$userId/creations/$creationId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch; refusing cross-user delete." }
            require(creationId.isNotBlank()) { "Creation ID cannot be blank." }

            val docRef = db.collection("users").document(uid).collection("creations").document(creationId)
            docPath = docRef.path
            docRef.delete().await()
            MediaStorageHelper.deleteLocalVideo(localFilePath)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }
}
