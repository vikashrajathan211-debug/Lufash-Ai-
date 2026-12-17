package com.example.brain

import com.example.data.CreationsRepository
import com.example.data.OperationType
import com.example.data.handleFirestoreError
import com.example.model.CreationStatus
import com.example.model.MemoryContext
import com.example.model.StudioMemoryEntry
import com.example.model.WorkspaceDraft
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.tasks.await

class MemorySystem(
    private val db: FirebaseFirestore,
    private val creationsRepository: CreationsRepository,
    private val auth: FirebaseAuth = Firebase.auth
) {
    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google to access Memory System.")
    }

    suspend fun recallContext(
        userId: String,
        currentDraft: WorkspaceDraft
    ): MemoryContext {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch in MemorySystem." }

        val memoryPath = "users/$uid/memory"
        val entries = try {
            db.collection("users").document(uid).collection("memory")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(12)
                .get()
                .await()
                .toObjects(
                    StudioMemoryEntry::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, memoryPath)
            emptyList()
        }

        val recentCreations = runCatching {
            creationsRepository.observeCreations(uid).firstOrNull().orEmpty()
                .filter { it.parsedStatus == CreationStatus.COMPLETED }
                .take(6)
        }.getOrDefault(emptyList())

        val styleTags = buildList {
            entries.filter { it.category == "STYLE" || it.category == "CAMERA" }
                .mapTo(this) { it.summary }
            recentCreations.mapNotNullTo(this) { c ->
                listOf(c.lightingStyle, c.cameraMotion).filter { it.isNotBlank() }
                    .joinToString(" • ").takeIf { it.isNotBlank() }
            }
        }.distinct().take(4)

        val subjects = buildList {
            entries.filter { it.category == "CHARACTER" || it.category == "SUBJECT" }
                .mapTo(this) { it.summary }
            currentDraft.activeReferences
                .mapNotNull { it.description.trim().takeIf(String::isNotEmpty) }
                .forEach { add(it) }
        }.distinct().take(4)

        val themes = buildList {
            entries.filter { it.category == "SCENE" }.mapTo(this) { it.summary }
            recentCreations.mapTo(this) { it.title }
        }.distinct().take(4)

        return MemoryContext(
            preferredStyleTags = styleTags,
            recurringSubjects = subjects,
            recentPromptThemes = themes,
            entriesCount = entries.size
        )
    }

    suspend fun recordOutcome(
        userId: String,
        draft: WorkspaceDraft,
        qualityScore: Int,
        modelId: String
    ) {
        val uid = auth.currentUser?.uid ?: return
        if (uid != userId) return
        val docPath = "users/$uid/memory"
        try {
            val styleSummary = listOf(
                draft.lightingStyle,
                draft.cameraMotion,
                draft.cameraAngle,
                draft.environmentStyle
            ).filter { it.isNotBlank() }.joinToString(", ").ifBlank { draft.title.ifBlank { "Cinematic Scene" } }

            val entry = StudioMemoryEntry(
                userId = uid,
                category = "STYLE",
                summary = styleSummary.take(240),
                modelId = modelId,
                qualityScore = qualityScore.toLong().coerceIn(0L, 100L)
            )
            db.collection("users").document(uid).collection("memory")
                .document()
                .set(entry.toCreateMap(uid))
                .await()

            val characterDescs = draft.activeReferences
                .filter { it.description.isNotBlank() }
                .take(1)
            for (charRef in characterDescs) {
                val charEntry = StudioMemoryEntry(
                    userId = uid,
                    category = "CHARACTER",
                    summary = "${charRef.category.label}: ${charRef.description}".take(240),
                    modelId = modelId,
                    qualityScore = qualityScore.toLong().coerceIn(0L, 100L)
                )
                db.collection("users").document(uid).collection("memory")
                    .document()
                    .set(charEntry.toCreateMap(uid))
                    .await()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
        }
    }
}
