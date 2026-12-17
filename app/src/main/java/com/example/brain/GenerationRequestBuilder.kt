package com.example.brain

import android.content.Context
import com.example.data.MediaStorageHelper
import com.example.engine.StructuredVideoGenerationRequest
import com.example.model.EncodedFrameAsset
import com.example.model.EncodedOmniReference
import com.example.model.SceneCameraPlan
import com.example.model.VideoModelRegistry
import com.example.model.WorkspaceDraft

data class EncodedWorkspaceAssets(
    val omniReferences: List<EncodedOmniReference>,
    val firstFrame: EncodedFrameAsset?,
    val lastFrame: EncodedFrameAsset?
)

class GenerationRequestBuilder {

    suspend fun encodeAssets(
        context: Context,
        draft: WorkspaceDraft
    ): EncodedWorkspaceAssets {
        val firstFrameAsset = draft.activeFirstFrame?.let { meta ->
            val encoded = MediaStorageHelper.encodeUriToBase64(
                context = context,
                uri = meta.uri,
                preferredMimeType = meta.mimeType
            ) ?: throw IllegalStateException("Failed to read uploaded image.")
            EncodedFrameAsset(encoded, meta.widthPx, meta.heightPx)
        }

        val lastFrameAsset = draft.activeLastFrame?.let { meta ->
            val encoded = MediaStorageHelper.encodeUriToBase64(
                context = context,
                uri = meta.uri,
                preferredMimeType = meta.mimeType
            ) ?: throw IllegalStateException("Failed to read Last Frame image.")
            EncodedFrameAsset(encoded, meta.widthPx, meta.heightPx)
        }

        val encodedOmniRefs = draft.activeReferences.mapIndexed { idx, ref ->
            val encoded = MediaStorageHelper.encodeUriToBase64(
                context = context,
                uri = ref.uri,
                preferredMimeType = ref.mimeType
            ) ?: throw IllegalStateException("Failed to read Reference Image #${idx + 1}.")
            EncodedOmniReference(
                orderIndex = idx,
                category = ref.category,
                description = ref.description.trim(),
                encodedImage = encoded,
                widthPx = ref.widthPx,
                heightPx = ref.heightPx
            )
        }

        return EncodedWorkspaceAssets(
            omniReferences = encodedOmniRefs,
            firstFrame = firstFrameAsset,
            lastFrame = lastFrameAsset
        )
    }

    fun buildRequest(
        jobId: String,
        draft: WorkspaceDraft,
        assets: EncodedWorkspaceAssets,
        scenePlan: SceneCameraPlan?,
        correctionPromptDelta: String = "",
        correctionNegativeDelta: String = "",
        targetModelId: String = draft.modelId
    ): StructuredVideoGenerationRequest {
        val coercedDraft = draft.coerceToModel(targetModelId)
        val modelSpec = VideoModelRegistry.findById(coercedDraft.modelId)

        val basePrompt = scenePlan?.masterPrompt?.takeIf { it.isNotBlank() }
            ?: coercedDraft.prompt.trim().ifBlank {
                "Smooth cinematic motion transitioning seamlessly between the starting frame and ending frame."
            }

        val finalPrompt = buildString {
            append(basePrompt)
            if (correctionPromptDelta.isNotBlank()) {
                append(". Refinement: ")
                append(correctionPromptDelta.trim())
            }
        }.take(2000)

        val baseNegative = scenePlan?.consolidatedNegativePrompt?.takeIf { it.isNotBlank() }
            ?: coercedDraft.negativePrompt.trim()

        val finalNegative = listOf(baseNegative, correctionNegativeDelta.trim())
            .filter { it.isNotBlank() }
            .joinToString(", ")
            .take(1000)

        return StructuredVideoGenerationRequest(
            jobId = jobId,
            draft = coercedDraft.copy(
                prompt = finalPrompt,
                negativePrompt = finalNegative
            ),
            omniReferences = assets.omniReferences.take(modelSpec.maxOmniReferences.coerceAtLeast(0)),
            firstFrame = assets.firstFrame,
            lastFrame = if (modelSpec.supportsFirstLastFrame) assets.lastFrame else null,
            prompt = finalPrompt,
            negativePrompt = finalNegative,
            durationSeconds = coercedDraft.durationSec,
            aspectRatio = coercedDraft.aspectRatio,
            resolution = coercedDraft.resolution,
            modelId = modelSpec.id,
            originalPrompt = coercedDraft.prompt.trim(),
            enhancedPrompt = scenePlan?.masterPrompt?.takeIf { it.isNotBlank() },
            enhancedPromptApproved = scenePlan != null
        )
    }
}
