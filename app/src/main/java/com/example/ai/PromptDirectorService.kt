package com.example.ai

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import com.example.data.MediaStorageHelper
import com.example.model.WorkspaceDraft
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout

private const val TAG = "PromptDirectorService"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

class PromptDirectorService {

    private val directorInstruction = content {
        text(
            "You are an expert AI film director and cinematographer for Lufash AI. " +
                "Rewrite the user's video idea into a single, vivid, production-ready prompt for an AI video generation model. " +
                "Include clear visual details: scene description, character actions, camera movement, camera angle, environment, lighting, visual effects, and motion continuity. " +
                "If Omni Reference images or First/Last keyframes are attached, reference and preserve the exact subject, prop, and environment appearance shown. " +
                "Return ONLY the refined prompt paragraph as plain text (no markdown, no quotes, no bullet lists, max 480 characters)."
        )
    }

    private fun createModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                maxOutputTokens = 1024
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = directorInstruction
        )

    private val primaryModel by lazy {
        createModel(modelName = "gemini-4-hydrogen", level = ThinkingLevel.LOW)
    }

    private val fallbackModel by lazy {
        createModel(modelName = "gemini-3.5-flash-lite", level = ThinkingLevel.MINIMAL)
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { it in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary director model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary director model hit transient failure; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    suspend fun enhancePrompt(
        context: Context,
        draft: WorkspaceDraft
    ): Result<String> {
        val bitmaps = mutableListOf<Bitmap>()
        return try {
            val urisToInspect = buildList<Uri> {
                draft.firstFrameUri?.let { add(it) }
                draft.lastFrameUri?.let { add(it) }
                addAll(draft.activeReferences.map { it.uri })
            }.distinct().take(4)

            for (uri in urisToInspect) {
                MediaStorageHelper.decodeUriToBitmap(context, uri, maxDimension = 512)
                    ?.let { bitmaps.add(it) }
            }

            val instructionText = buildString {
                appendLine("Aspect ratio: ${draft.aspectRatio.wireValue}, Duration: ${draft.durationSec}s, Resolution: ${draft.resolution.wireValue}")
                if (draft.activeReferences.isNotEmpty()) {
                    appendLine("References attached:")
                    draft.activeReferences.forEachIndexed { idx, ref ->
                        appendLine("  @Ref${idx + 1} [${ref.category.label}]: ${ref.description.ifBlank { "Preserve visual identity" }}")
                    }
                }
                if (draft.activeFirstFrame != null) appendLine("First Frame: Starting keyframe attached.")
                if (draft.activeLastFrame != null) appendLine("Last Frame: Ending keyframe attached.")
                if (draft.characterMotion.isNotBlank()) appendLine("Character action: ${draft.characterMotion}")
                if (draft.cameraMotion.isNotBlank()) appendLine("Camera movement: ${draft.cameraMotion}")
                if (draft.cameraAngle.isNotBlank()) appendLine("Camera angle: ${draft.cameraAngle}")
                if (draft.environmentStyle.isNotBlank()) appendLine("Environment: ${draft.environmentStyle}")
                if (draft.lightingStyle.isNotBlank()) appendLine("Lighting: ${draft.lightingStyle}")
                if (draft.visualEffects.isNotBlank()) appendLine("Visual effects: ${draft.visualEffects}")
                if (draft.motionInstructions.isNotBlank()) appendLine("Motion pacing: ${draft.motionInstructions}")
                if (draft.negativePrompt.isNotBlank()) appendLine("Avoid (negative prompt): ${draft.negativePrompt}")
                appendLine("User draft prompt: ${draft.prompt.ifBlank { "Create a cohesive cinematic sequence matching the attached frames and Omni References." }}")
            }

            val inputContent = content {
                bitmaps.forEach { bmp -> image(bmp) }
                text(instructionText)
            }

            val enhanced = runWithFallback { model ->
                val buffer = StringBuilder()
                model.generateContentStream(inputContent).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        buffer.append(delta)
                    }
                }
                buffer.toString().trim()
            }

            if (enhanced.isBlank()) {
                Result.failure(IllegalStateException("AI Director returned an empty prompt."))
            } else {
                Result.success(enhanced)
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "AI Director timed out after fallback", e)
            Result.failure(IllegalStateException("AI Director timed out. Please try again."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "AI Director enhancement failed", e)
            Result.failure(e)
        } finally {
            bitmaps.forEach { if (!it.isRecycled) it.recycle() }
        }
    }
}
