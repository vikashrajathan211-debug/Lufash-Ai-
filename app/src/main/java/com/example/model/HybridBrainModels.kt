package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class PipelineStage(
    val title: String,
    val shortLabel: String
) {
    API_GATEWAY("API Gateway", "Gateway"),
    HYBRID_BRAIN_ORCHESTRATOR("Hybrid Brain Orchestrator", "Orchestrator"),
    PROMPT_INTELLIGENCE("Prompt Intelligence", "Prompt Intel"),
    VISION_INTELLIGENCE("Vision Intelligence", "Vision Intel"),
    MEMORY_SYSTEM("Memory System", "Memory"),
    SCENE_CAMERA_PLANNER("Scene & Camera Planner", "Planner"),
    REQUEST_BUILDER("Generation Request Builder", "Builder"),
    AI_MODEL_ROUTER("AI Model Router", "Router"),
    VIDEO_GENERATION_ENGINE("Video Generation Engine", "Engine"),
    QUALITY_EVALUATION("Quality Evaluation", "Quality QC"),
    LIMITED_RETRY_CORRECTION("Limited Retry / Correction", "Retry"),
    FINAL_VIDEO("Final Video", "Final"),
    PROJECT_STORAGE("Project Storage", "Storage")
}

enum class PipelineStepStatus {
    PENDING,
    ACTIVE,
    PASSED,
    RETRYING,
    SKIPPED,
    FAILED
}

data class PipelineNodeStatus(
    val stage: PipelineStage,
    val status: PipelineStepStatus,
    val detail: String = ""
)

data class PromptIntelligenceResult(
    val normalizedPrompt: String,
    val refinedNegativePrompt: String,
    val subjectFocus: String,
    val moodTone: String,
    val pacingCue: String,
    val keyBeats: List<String>
)

data class VisionIntelligenceResult(
    val hasVisualInputs: Boolean,
    val subjectIdentitySummary: String,
    val paletteAndLighting: String,
    val keyframeDeltaSummary: String,
    val consistencyGuardrails: List<String>
) {
    companion object {
        fun empty() = VisionIntelligenceResult(
            hasVisualInputs = false,
            subjectIdentitySummary = "No reference frames attached (text-driven synthesis).",
            paletteAndLighting = "Defined by prompt lighting cues.",
            keyframeDeltaSummary = "No start/end keyframe transition constraints.",
            consistencyGuardrails = emptyList()
        )
    }
}

@Keep
@IgnoreExtraProperties
data class StudioMemoryEntry(
    @DocumentId val id: String = "",
    val userId: String = "",
    val category: String = "STYLE",
    val summary: String = "",
    val modelId: String = "",
    val qualityScore: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    fun toCreateMap(uid: String): Map<String, Any> = mapOf(
        "userId" to uid,
        "category" to category.trim().take(40).ifBlank { "STYLE" },
        "summary" to summary.trim().take(240).ifBlank { "Cinematic scene memory" },
        "modelId" to modelId.trim().take(100).ifBlank { VideoModelRegistry.models.first().id },
        "qualityScore" to qualityScore.coerceIn(0L, 100L),
        "createdAt" to FieldValue.serverTimestamp()
    )
}

data class MemoryContext(
    val preferredStyleTags: List<String> = emptyList(),
    val recurringSubjects: List<String> = emptyList(),
    val recentPromptThemes: List<String> = emptyList(),
    val entriesCount: Int = 0
) {
    val hasMemories: Boolean
        get() = entriesCount > 0 || preferredStyleTags.isNotEmpty() || recentPromptThemes.isNotEmpty()
}

data class ShotBeat(
    val timeRange: String,
    val cameraMovement: String,
    val cameraAngle: String,
    val action: String,
    val lightingNote: String
)

data class SceneCameraPlan(
    val masterPrompt: String,
    val consolidatedNegativePrompt: String,
    val cameraChoreography: String,
    val continuityAnchors: List<String>,
    val shotList: List<ShotBeat>,
    val recommendedModelId: String,
    val rationale: String
)

data class QualityEvaluationReport(
    val score: Int,
    val acceptable: Boolean,
    val promptAdherence: Int,
    val visualConsistency: Int,
    val motionContinuity: Int,
    val technicalSummary: String,
    val issues: List<String>,
    val correctionPromptDelta: String,
    val correctionNegativeDelta: String
)

data class HybridBrainTrace(
    val gatewayRequestId: String = "",
    val currentStage: PipelineStage = PipelineStage.API_GATEWAY,
    val nodes: List<PipelineNodeStatus> = PipelineStage.entries.map {
        PipelineNodeStatus(it, PipelineStepStatus.PENDING)
    },
    val promptIntel: PromptIntelligenceResult? = null,
    val visionIntel: VisionIntelligenceResult? = null,
    val memoryContext: MemoryContext? = null,
    val scenePlan: SceneCameraPlan? = null,
    val routedModelId: String = "",
    val routedEngineName: String = "",
    val routingReason: String = "",
    val retryCount: Int = 0,
    val maxRetries: Int = 1,
    val qualityReport: QualityEvaluationReport? = null
) {
    fun withStage(
        stage: PipelineStage,
        status: PipelineStepStatus,
        detail: String = ""
    ): HybridBrainTrace {
        val updated = nodes.map { node ->
            if (node.stage == stage) {
                node.copy(status = status, detail = detail.ifBlank { node.detail })
            } else {
                node
            }
        }
        return copy(currentStage = stage, nodes = updated)
    }
}
