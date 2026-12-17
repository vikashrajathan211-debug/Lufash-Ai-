package com.example.brain

import android.content.Context
import android.util.Log
import com.example.data.StudioEngineSettings
import com.example.engine.VideoGenerationResult
import com.example.model.HybridBrainTrace
import com.example.model.MemoryContext
import com.example.model.PipelineStage
import com.example.model.PipelineStepStatus
import com.example.model.PromptIntelligenceResult
import com.example.model.QualityEvaluationReport
import com.example.model.SceneCameraPlan
import com.example.model.VisionIntelligenceResult
import com.example.model.WorkspaceDraft
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

private const val TAG = "HybridBrainOrchestrator"

data class OrchestrationProgress(
    val stageLabel: String,
    val progressFraction: Float,
    val trace: HybridBrainTrace,
    val operationName: String? = null
)

data class OrchestrationOutput(
    val generationResult: VideoGenerationResult,
    val finalTrace: HybridBrainTrace,
    val effectiveModelId: String,
    val effectivePrompt: String
)

class HybridBrainOrchestrator(
    private val promptIntelligence: PromptIntelligenceAgent,
    private val visionIntelligence: VisionIntelligenceAgent,
    private val memorySystem: MemorySystem,
    private val sceneAndCameraPlanner: SceneAndCameraPlanner,
    private val requestBuilder: GenerationRequestBuilder,
    private val modelRouter: AiModelRouter,
    private val qualityEvaluator: QualityEvaluationAgent
) {

    suspend fun runPlanningPhase(
        context: Context,
        userId: String,
        gatewayRequestId: String,
        draft: WorkspaceDraft,
        initialTrace: HybridBrainTrace,
        onTrace: suspend (HybridBrainTrace) -> Unit
    ): HybridBrainTrace = coroutineScope {
        var trace = initialTrace
            .copy(gatewayRequestId = gatewayRequestId)
            .withStage(PipelineStage.HYBRID_BRAIN_ORCHESTRATOR, PipelineStepStatus.ACTIVE, "Dispatching Prompt, Vision & Memory agents")
            .withStage(PipelineStage.PROMPT_INTELLIGENCE, PipelineStepStatus.ACTIVE, "Analyzing intent & cinematography")
            .withStage(
                PipelineStage.VISION_INTELLIGENCE,
                if (draft.activeReferences.isNotEmpty() || draft.activeFirstFrame != null || draft.activeLastFrame != null) {
                    PipelineStepStatus.ACTIVE
                } else {
                    PipelineStepStatus.SKIPPED
                },
                if (draft.activeReferences.isNotEmpty() || draft.activeFirstFrame != null || draft.activeLastFrame != null) {
                    "Inspecting Omni Refs & keyframes"
                } else {
                    "No visual inputs attached"
                }
            )
            .withStage(PipelineStage.MEMORY_SYSTEM, PipelineStepStatus.ACTIVE, "Recalling user creative memory")
        onTrace(trace)

        val promptDeferred = async {
            runCatching { promptIntelligence.analyze(draft) }
                .onFailure { if (it is CancellationException) throw it }
                .getOrElse { err ->
                    Log.w(TAG, "Prompt Intelligence fallback", err)
                    PromptIntelligenceResult(
                        normalizedPrompt = draft.prompt.ifBlank { "Smooth cinematic shot matching attached references." },
                        refinedNegativePrompt = draft.negativePrompt,
                        subjectFocus = draft.characterMotion.ifBlank { "Scene subject" },
                        moodTone = draft.lightingStyle.ifBlank { "Cinematic" },
                        pacingCue = draft.motionInstructions.ifBlank { "Continuous motion" },
                        keyBeats = emptyList()
                    )
                }
        }

        val visionDeferred = async {
            runCatching { visionIntelligence.analyze(context, draft) }
                .onFailure { if (it is CancellationException) throw it }
                .getOrElse { err ->
                    Log.w(TAG, "Vision Intelligence fallback", err)
                    VisionIntelligenceResult.empty()
                }
        }

        val memoryDeferred = async {
            runCatching { memorySystem.recallContext(userId, draft) }
                .onFailure { if (it is CancellationException) throw it }
                .getOrElse { err ->
                    Log.w(TAG, "Memory System fallback", err)
                    MemoryContext()
                }
        }

        val promptIntel = promptDeferred.await()
        val visionIntel = visionDeferred.await()
        val memoryCtx = memoryDeferred.await()

        trace = trace
            .copy(
                promptIntel = promptIntel,
                visionIntel = visionIntel,
                memoryContext = memoryCtx
            )
            .withStage(PipelineStage.PROMPT_INTELLIGENCE, PipelineStepStatus.PASSED, promptIntel.moodTone)
            .withStage(
                PipelineStage.VISION_INTELLIGENCE,
                if (visionIntel.hasVisualInputs) PipelineStepStatus.PASSED else PipelineStepStatus.SKIPPED,
                visionIntel.paletteAndLighting
            )
            .withStage(
                PipelineStage.MEMORY_SYSTEM,
                PipelineStepStatus.PASSED,
                if (memoryCtx.hasMemories) "${memoryCtx.entriesCount} memory anchors applied" else "Clean baseline"
            )
            .withStage(PipelineStage.SCENE_CAMERA_PLANNER, PipelineStepStatus.ACTIVE, "Synthesizing shot list & master prompt")
        onTrace(trace)

        val scenePlan = runCatching {
            sceneAndCameraPlanner.createPlan(draft, promptIntel, visionIntel, memoryCtx)
        }.onFailure {
            if (it is CancellationException) throw it
        }.getOrElse { err ->
            Log.w(TAG, "Scene & Camera Planner fallback", err)
            SceneCameraPlan(
                masterPrompt = promptIntel.normalizedPrompt,
                consolidatedNegativePrompt = promptIntel.refinedNegativePrompt,
                cameraChoreography = "${draft.cameraAngle} • ${draft.cameraMotion}".trim(' ', '•'),
                continuityAnchors = visionIntel.consistencyGuardrails,
                shotList = emptyList(),
                recommendedModelId = draft.modelId,
                rationale = "Direct composition from Prompt, Vision & Memory context."
            )
        }

        trace = trace
            .copy(scenePlan = scenePlan)
            .withStage(PipelineStage.HYBRID_BRAIN_ORCHESTRATOR, PipelineStepStatus.PASSED, "Intelligence & planning complete")
            .withStage(PipelineStage.SCENE_CAMERA_PLANNER, PipelineStepStatus.PASSED, scenePlan.rationale)

        onTrace(trace)
        trace
    }

    suspend fun orchestrateGeneration(
        context: Context,
        userId: String,
        jobId: String,
        gatewayRequestId: String,
        draft: WorkspaceDraft,
        settings: StudioEngineSettings,
        precomputedTrace: HybridBrainTrace? = null,
        onProgress: suspend (OrchestrationProgress) -> Unit
    ): OrchestrationOutput {
        val maxRetries = if (settings.qualityEvaluationEnabled) {
            settings.maxRetryCorrections.coerceIn(0, 2)
        } else {
            0
        }

        var trace = HybridBrainTrace(
            gatewayRequestId = gatewayRequestId,
            maxRetries = maxRetries
        ).withStage(PipelineStage.API_GATEWAY, PipelineStepStatus.PASSED, "Authenticated & validated ($gatewayRequestId)")

        // Phase 1: Hybrid Brain Intelligence + Scene & Camera Planner
        trace = if (settings.hybridBrainEnabled) {
            if (precomputedTrace?.scenePlan != null) {
                val reused = precomputedTrace.copy(
                    gatewayRequestId = gatewayRequestId,
                    maxRetries = maxRetries
                ).withStage(PipelineStage.API_GATEWAY, PipelineStepStatus.PASSED, "Authenticated & validated ($gatewayRequestId)")
                onProgress(
                    OrchestrationProgress(
                        stageLabel = "Applying Hybrid Brain Scene & Camera Plan...",
                        progressFraction = 0.14f,
                        trace = reused
                    )
                )
                reused
            } else {
                runPlanningPhase(
                    context = context,
                    userId = userId,
                    gatewayRequestId = gatewayRequestId,
                    draft = draft,
                    initialTrace = trace
                ) { updatedTrace ->
                    onProgress(
                        OrchestrationProgress(
                            stageLabel = "${updatedTrace.currentStage.title}...",
                            progressFraction = when (updatedTrace.currentStage) {
                                PipelineStage.HYBRID_BRAIN_ORCHESTRATOR,
                                PipelineStage.PROMPT_INTELLIGENCE,
                                PipelineStage.VISION_INTELLIGENCE,
                                PipelineStage.MEMORY_SYSTEM -> 0.08f
                                PipelineStage.SCENE_CAMERA_PLANNER -> 0.14f
                                else -> 0.16f
                            },
                            trace = updatedTrace
                        )
                    )
                }
            }
        } else {
            trace
                .withStage(PipelineStage.HYBRID_BRAIN_ORCHESTRATOR, PipelineStepStatus.SKIPPED, "Direct mode")
                .withStage(PipelineStage.PROMPT_INTELLIGENCE, PipelineStepStatus.SKIPPED)
                .withStage(PipelineStage.VISION_INTELLIGENCE, PipelineStepStatus.SKIPPED)
                .withStage(PipelineStage.MEMORY_SYSTEM, PipelineStepStatus.SKIPPED)
                .withStage(PipelineStage.SCENE_CAMERA_PLANNER, PipelineStepStatus.SKIPPED)
        }

        // Phase 2: Generation Request Builder (Encode assets once)
        trace = trace.withStage(PipelineStage.REQUEST_BUILDER, PipelineStepStatus.ACTIVE, "Encoding Omni Refs & Keyframes")
        onProgress(
            OrchestrationProgress(
                stageLabel = "Building structured generation request...",
                progressFraction = 0.18f,
                trace = trace
            )
        )

        val encodedAssets = requestBuilder.encodeAssets(context, draft)

        var correctionPromptDelta = ""
        var correctionNegativeDelta = ""
        var bestResult: VideoGenerationResult? = null
        var bestQuality: QualityEvaluationReport? = null
        var latestModelId = draft.modelId
        var latestPrompt = trace.scenePlan?.masterPrompt?.takeIf { it.isNotBlank() } ?: draft.prompt

        for (attempt in 0..maxRetries) {
            val attemptSuffix = if (attempt > 0) " (Retry $attempt/$maxRetries)" else ""

            val builtRequest = requestBuilder.buildRequest(
                jobId = if (attempt == 0) jobId else "${jobId}_r$attempt",
                draft = draft,
                assets = encodedAssets,
                scenePlan = trace.scenePlan,
                correctionPromptDelta = correctionPromptDelta,
                correctionNegativeDelta = correctionNegativeDelta,
                targetModelId = latestModelId
            )

            trace = trace.withStage(
                PipelineStage.REQUEST_BUILDER,
                PipelineStepStatus.PASSED,
                "Payload ready (${builtRequest.omniReferences.size} refs)$attemptSuffix"
            )

            // Phase 3: AI Model Router
            val routingDecision = modelRouter.route(
                request = builtRequest,
                settings = settings,
                retryAttempt = attempt,
                recommendedModelId = trace.scenePlan?.recommendedModelId
            )
            latestModelId = routingDecision.effectiveModelId

            val routedRequest = requestBuilder.buildRequest(
                jobId = builtRequest.jobId,
                draft = draft,
                assets = encodedAssets,
                scenePlan = trace.scenePlan,
                correctionPromptDelta = correctionPromptDelta,
                correctionNegativeDelta = correctionNegativeDelta,
                targetModelId = routingDecision.effectiveModelId
            )
            latestPrompt = routedRequest.prompt

            trace = trace
                .copy(
                    routedModelId = routingDecision.effectiveModelId,
                    routedEngineName = routingDecision.engineName,
                    routingReason = routingDecision.routingReason,
                    retryCount = attempt
                )
                .withStage(PipelineStage.AI_MODEL_ROUTER, PipelineStepStatus.PASSED, routingDecision.routingReason)
                .withStage(PipelineStage.VIDEO_GENERATION_ENGINE, PipelineStepStatus.ACTIVE, "${routingDecision.engineName}$attemptSuffix")

            onProgress(
                OrchestrationProgress(
                    stageLabel = "AI Model Router -> ${routingDecision.engineName}$attemptSuffix",
                    progressFraction = 0.22f,
                    trace = trace
                )
            )

            // Phase 4: Video Generation Engine
            val renderResult = routingDecision.engine.generateVideo(context, routedRequest) { engineProgress ->
                val mappedFraction = 0.22f + (engineProgress.progressFraction.coerceIn(0f, 1f) * 0.62f)
                trace = trace.withStage(
                    PipelineStage.VIDEO_GENERATION_ENGINE,
                    PipelineStepStatus.ACTIVE,
                    engineProgress.stageLabel
                )
                onProgress(
                    OrchestrationProgress(
                        stageLabel = "${engineProgress.stageLabel}$attemptSuffix",
                        progressFraction = mappedFraction,
                        trace = trace,
                        operationName = engineProgress.operationName
                    )
                )
            }

            trace = trace.withStage(
                PipelineStage.VIDEO_GENERATION_ENGINE,
                PipelineStepStatus.PASSED,
                "Rendered via ${routingDecision.effectiveModelId}"
            )

            // Phase 5: Quality Evaluation & Decision Gate
            if (!settings.qualityEvaluationEnabled) {
                trace = trace
                    .withStage(PipelineStage.QUALITY_EVALUATION, PipelineStepStatus.SKIPPED, "Quality QC disabled")
                    .withStage(PipelineStage.LIMITED_RETRY_CORRECTION, PipelineStepStatus.SKIPPED)
                    .withStage(PipelineStage.FINAL_VIDEO, PipelineStepStatus.PASSED, "Final cut ready")
                bestResult = renderResult
                break
            }

            trace = trace.withStage(
                PipelineStage.QUALITY_EVALUATION,
                PipelineStepStatus.ACTIVE,
                "Auditing rendered keyframes & continuity$attemptSuffix"
            )
            onProgress(
                OrchestrationProgress(
                    stageLabel = "Quality Evaluation: Inspecting rendered frames$attemptSuffix...",
                    progressFraction = 0.88f,
                    trace = trace,
                    operationName = renderResult.operationName
                )
            )

            val report = qualityEvaluator.evaluate(renderResult.localVideoFile, routedRequest, trace.scenePlan)
            trace = trace.copy(qualityReport = report)

            val previousBestScore = bestQuality?.score ?: -1
            if (bestResult == null || report.score >= previousBestScore) {
                bestResult = renderResult
                bestQuality = report
            }

            if (report.acceptable || attempt >= maxRetries) {
                val statusLabel = if (report.acceptable) {
                    "Score ${report.score}/100 • Accepted"
                } else {
                    "Score ${report.score}/100 • Max retries reached"
                }
                trace = trace
                    .withStage(PipelineStage.QUALITY_EVALUATION, PipelineStepStatus.PASSED, statusLabel)
                    .withStage(
                        PipelineStage.LIMITED_RETRY_CORRECTION,
                        if (attempt > 0) PipelineStepStatus.PASSED else PipelineStepStatus.SKIPPED,
                        if (attempt > 0) "Completed after $attempt correction pass" else "No retry needed"
                    )
                    .withStage(PipelineStage.FINAL_VIDEO, PipelineStepStatus.PASSED, "Final video ready")
                break
            } else {
                // Quality unacceptable -> Limited Retry / Correction loop back to AI Model Router
                correctionPromptDelta = report.correctionPromptDelta.ifBlank {
                    "Enforce strict visual continuity, crisp focus, and exact prompt adherence."
                }
                correctionNegativeDelta = report.correctionNegativeDelta
                trace = trace
                    .withStage(
                        PipelineStage.QUALITY_EVALUATION,
                        PipelineStepStatus.RETRYING,
                        "Score ${report.score}/100 below threshold; triggering correction"
                    )
                    .withStage(
                        PipelineStage.LIMITED_RETRY_CORRECTION,
                        PipelineStepStatus.ACTIVE,
                        "Applying correction: ${correctionPromptDelta.take(90)}"
                    )
                onProgress(
                    OrchestrationProgress(
                        stageLabel = "QC Score ${report.score}/100 — Running Limited Retry & Correction...",
                        progressFraction = 0.30f,
                        trace = trace,
                        operationName = renderResult.operationName
                    )
                )
            }
        }

        val finalVideo = bestResult ?: error("Video generation did not produce a valid output file.")
        val finalTrace = trace.copy(qualityReport = bestQuality ?: trace.qualityReport)

        return OrchestrationOutput(
            generationResult = finalVideo,
            finalTrace = finalTrace,
            effectiveModelId = latestModelId,
            effectivePrompt = latestPrompt
        )
    }
}
