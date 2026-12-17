package com.example.gateway

import android.content.Context
import com.example.brain.OrchestrationProgress
import com.example.brain.HybridBrainOrchestrator
import com.example.brain.MemorySystem
import com.example.data.CreationsRepository
import com.example.data.StudioEngineSettings
import com.example.model.CreationStatus
import com.example.model.HybridBrainTrace
import com.example.model.PipelineStage
import com.example.model.PipelineStepStatus
import com.example.model.VideoCreation
import com.example.model.WorkspaceDraft
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import java.util.UUID

data class GatewayGenerationOutcome(
    val creation: VideoCreation,
    val finalTrace: HybridBrainTrace
)

/**
 * Unified API Gateway boundary between the Lufash AI App UI and the
 * Hybrid Brain Orchestrator + Project Storage subsystems.
 */
class LufashApiGateway(
    private val orchestrator: HybridBrainOrchestrator,
    private val creationsRepository: CreationsRepository,
    private val memorySystem: MemorySystem
) {
    private fun newRequestId(): String =
        "gw_${UUID.randomUUID().toString().take(8)}"

    private fun verifySession(expectedUserId: String) {
        val activeUid = Firebase.auth.currentUser?.uid
            ?: throw IllegalStateException("Google Sign-In required by Lufash API Gateway.")
        check(activeUid == expectedUserId) {
            "Session user mismatch in Lufash API Gateway."
        }
    }

    suspend fun previewBrainPlan(
        context: Context,
        userId: String,
        draft: WorkspaceDraft,
        onTraceUpdate: suspend (HybridBrainTrace) -> Unit
    ): HybridBrainTrace {
        verifySession(userId)
        val reqId = newRequestId()
        val initialTrace = HybridBrainTrace(gatewayRequestId = reqId)
            .withStage(PipelineStage.API_GATEWAY, PipelineStepStatus.PASSED, "Gateway verified ($reqId)")
        return orchestrator.runPlanningPhase(
            context = context,
            userId = userId,
            gatewayRequestId = reqId,
            draft = draft,
            initialTrace = initialTrace,
            onTrace = onTraceUpdate
        )
    }

    suspend fun executeGenerationPipeline(
        context: Context,
        userId: String,
        draft: WorkspaceDraft,
        settings: StudioEngineSettings,
        precomputedTrace: HybridBrainTrace? = null,
        onProgress: suspend (jobId: String, progress: OrchestrationProgress) -> Unit,
        onJobCreated: (String) -> Unit
    ): GatewayGenerationOutcome {
        verifySession(userId)
        val gatewayReqId = newRequestId()

        val basePrompt = precomputedTrace?.scenePlan?.masterPrompt?.takeIf { it.isNotBlank() }
            ?: draft.prompt.trim().ifBlank {
                "Smooth cinematic motion transitioning seamlessly between the starting frame and ending frame."
            }
        val baseNegative = precomputedTrace?.scenePlan?.consolidatedNegativePrompt?.takeIf { it.isNotBlank() }
            ?: draft.negativePrompt.trim()

        val inferredTitle = draft.title.trim().ifBlank {
            basePrompt.split(Regex("\\s+")).take(5).joinToString(" ").take(60)
        }

        val initialCreation = VideoCreation(
            userId = userId,
            title = inferredTitle,
            mode = draft.mode.name,
            prompt = basePrompt,
            negativePrompt = baseNegative,
            cameraMotion = draft.cameraMotion,
            cameraAngle = draft.cameraAngle,
            characterMotion = draft.characterMotion,
            environmentStyle = draft.environmentStyle,
            lightingStyle = draft.lightingStyle,
            visualEffects = draft.visualEffects,
            motionInstructions = draft.motionInstructions,
            durationSec = draft.durationSec.toLong(),
            aspectRatio = draft.aspectRatio.wireValue,
            resolution = draft.resolution.wireValue,
            qualityPreset = draft.qualityPreset.name,
            modelId = draft.modelId,
            status = CreationStatus.WAITING.name,
            referenceCount = draft.activeReferences.size.toLong(),
            hasFirstFrame = draft.activeFirstFrame != null,
            hasLastFrame = draft.activeLastFrame != null,
            savedToLibrary = true,
            originalPrompt = draft.prompt.trim().takeIf { it.isNotBlank() },
            enhancedPrompt = precomputedTrace?.scenePlan?.masterPrompt?.takeIf { it.isNotBlank() },
            enhancedPromptApproved = precomputedTrace?.scenePlan != null,
            brainPlanSummary = precomputedTrace?.scenePlan?.rationale
        )

        val jobId = creationsRepository.createJob(initialCreation).getOrElse { err ->
            throw IllegalStateException(err.localizedMessage ?: "API Gateway failed to allocate Project Storage job.")
        }
        onJobCreated(jobId)

        creationsRepository.updateJobProgress(
            userId = userId,
            creationId = jobId,
            status = CreationStatus.PROCESSING
        )

        var lastSentOperation: String? = null
        val orchestrationOutput = orchestrator.orchestrateGeneration(
            context = context,
            userId = userId,
            jobId = jobId,
            gatewayRequestId = gatewayReqId,
            draft = draft,
            settings = settings,
            precomputedTrace = precomputedTrace
        ) { progress ->
            onProgress(jobId, progress)
            if (progress.operationName != null && progress.operationName != lastSentOperation) {
                lastSentOperation = progress.operationName
                creationsRepository.updateJobProgress(
                    userId = userId,
                    creationId = jobId,
                    status = CreationStatus.PROCESSING,
                    operationName = progress.operationName
                )
            }
        }

        // Persist Final Video -> Project Storage + update Memory System
        var storageTrace = orchestrationOutput.finalTrace.withStage(
            PipelineStage.PROJECT_STORAGE,
            PipelineStepStatus.ACTIVE,
            "Saving cut & updating Memory System"
        )
        onProgress(
            jobId,
            OrchestrationProgress(
                stageLabel = "Saving Final Video to Project Storage...",
                progressFraction = 0.96f,
                trace = storageTrace,
                operationName = orchestrationOutput.generationResult.operationName
            )
        )

        val qc = orchestrationOutput.finalTrace.qualityReport
        creationsRepository.updateJobProgress(
            userId = userId,
            creationId = jobId,
            status = CreationStatus.COMPLETED,
            operationName = orchestrationOutput.generationResult.operationName,
            videoFileId = orchestrationOutput.generationResult.videoFileId,
            remoteVideoUri = orchestrationOutput.generationResult.remoteVideoUri,
            localFilePath = orchestrationOutput.generationResult.localVideoFile.absolutePath,
            qualityScore = qc?.score,
            qualitySummary = qc?.technicalSummary,
            retryCount = orchestrationOutput.finalTrace.retryCount,
            brainPlanSummary = orchestrationOutput.finalTrace.scenePlan?.rationale
        )

        memorySystem.recordOutcome(
            userId = userId,
            draft = draft,
            qualityScore = qc?.score ?: 80,
            modelId = orchestrationOutput.effectiveModelId
        )

        storageTrace = storageTrace.withStage(
            PipelineStage.PROJECT_STORAGE,
            PipelineStepStatus.PASSED,
            "Saved to My Creations & Memory"
        )

        val completedCreation = initialCreation.copy(
            id = jobId,
            modelId = orchestrationOutput.effectiveModelId,
            status = CreationStatus.COMPLETED.name,
            operationName = orchestrationOutput.generationResult.operationName,
            videoFileId = orchestrationOutput.generationResult.videoFileId,
            remoteVideoUri = orchestrationOutput.generationResult.remoteVideoUri,
            localFilePath = orchestrationOutput.generationResult.localVideoFile.absolutePath,
            qualityScore = qc?.score?.toLong(),
            qualitySummary = qc?.technicalSummary,
            retryCount = orchestrationOutput.finalTrace.retryCount.toLong(),
            brainPlanSummary = orchestrationOutput.finalTrace.scenePlan?.rationale
        )

        return GatewayGenerationOutcome(
            creation = completedCreation,
            finalTrace = storageTrace
        )
    }
}
