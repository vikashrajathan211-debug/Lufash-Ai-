package com.example.brain

import com.example.brain.GeminiJsonClient.Companion.optStringList
import com.example.model.MemoryContext
import com.example.model.PromptIntelligenceResult
import com.example.model.SceneCameraPlan
import com.example.model.ShotBeat
import com.example.model.VideoModelRegistry
import com.example.model.VisionIntelligenceResult
import com.example.model.WorkspaceDraft
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.content

class SceneAndCameraPlanner {

    private val shotBeatSchema = Schema.obj(
        properties = mapOf(
            "timeRange" to Schema.string("e.g. 0-3s"),
            "cameraMovement" to Schema.string("Camera movement during this beat"),
            "cameraAngle" to Schema.string("Lens angle and framing"),
            "action" to Schema.string("Subject motion and scene event"),
            "lightingNote" to Schema.string("Lighting and atmospheric state")
        )
    )

    private val planSchema = Schema.obj(
        properties = mapOf(
            "masterPrompt" to Schema.string("Single unified production-ready video prompt (max 900 chars) integrating prompt, vision, and memory"),
            "consolidatedNegativePrompt" to Schema.string("Consolidated negative prompt"),
            "cameraChoreography" to Schema.string("Overall camera movement arc and lens language"),
            "continuityAnchors" to Schema.array(
                items = Schema.string(),
                description = "Key character, prop, and lighting continuity locks"
            ),
            "shotList" to Schema.array(
                items = shotBeatSchema,
                description = "2 to 4 chronological shot beats spanning the duration"
            ),
            "recommendedModelId" to Schema.string("Best compatible model ID from provided available models"),
            "rationale" to Schema.string("1-sentence summary of the Scene & Camera Plan")
        )
    )

    private val client by lazy {
        GeminiJsonClient(
            systemPrompt = "You are Lufash AI Scene & Camera Planner. Synthesize Prompt Intelligence, Vision Intelligence, " +
                "and Memory System context into a cohesive production plan, ordered shot list, continuity anchors, and master prompt " +
                "tailored to the selected duration and model capabilities. Return strict JSON.",
            responseSchema = planSchema,
            maxOutputTokens = 4096
        )
    }

    suspend fun createPlan(
        draft: WorkspaceDraft,
        promptIntel: PromptIntelligenceResult,
        visionIntel: VisionIntelligenceResult,
        memoryContext: MemoryContext
    ): SceneCameraPlan {
        val availableIds = VideoModelRegistry.models.joinToString(", ") {
            "${it.id} (omni=${it.supportsOmniReference}, maxRefs=${it.maxOmniReferences}, keyframes=${it.supportsFirstLastFrame})"
        }

        val inputText = buildString {
            appendLine("=== TARGET SPEC ===")
            appendLine("Selected Model: ${draft.modelId}")
            appendLine("Available Models: $availableIds")
            appendLine("Duration: ${draft.durationSec}s | Aspect: ${draft.aspectRatio.wireValue} | Resolution: ${draft.resolution.wireValue} | Quality: ${draft.qualityPreset.label}")
            appendLine()
            appendLine("=== PROMPT INTELLIGENCE ===")
            appendLine("Normalized: ${promptIntel.normalizedPrompt}")
            appendLine("Subject Focus: ${promptIntel.subjectFocus}")
            appendLine("Mood/Tone: ${promptIntel.moodTone}")
            appendLine("Pacing: ${promptIntel.pacingCue}")
            appendLine("Refined Negative: ${promptIntel.refinedNegativePrompt}")
            if (promptIntel.keyBeats.isNotEmpty()) {
                appendLine("Beats: ${promptIntel.keyBeats.joinToString(" | ")}")
            }
            appendLine()
            appendLine("=== VISION INTELLIGENCE ===")
            appendLine("Has Visual Inputs: ${visionIntel.hasVisualInputs}")
            appendLine("Identity Summary: ${visionIntel.subjectIdentitySummary}")
            appendLine("Palette & Lighting: ${visionIntel.paletteAndLighting}")
            appendLine("Keyframe Delta: ${visionIntel.keyframeDeltaSummary}")
            if (visionIntel.consistencyGuardrails.isNotEmpty()) {
                appendLine("Guardrails: ${visionIntel.consistencyGuardrails.joinToString("; ")}")
            }
            appendLine()
            appendLine("=== MEMORY SYSTEM ===")
            if (memoryContext.hasMemories) {
                if (memoryContext.preferredStyleTags.isNotEmpty()) {
                    appendLine("Preferred Styles: ${memoryContext.preferredStyleTags.joinToString("; ")}")
                }
                if (memoryContext.recurringSubjects.isNotEmpty()) {
                    appendLine("Subject Anchors: ${memoryContext.recurringSubjects.joinToString("; ")}")
                }
                if (memoryContext.recentPromptThemes.isNotEmpty()) {
                    appendLine("Recent Project Context: ${memoryContext.recentPromptThemes.joinToString("; ")}")
                }
            } else {
                appendLine("No prior studio memories recorded yet.")
            }
        }

        val json = client.generateJson(content { text(inputText) })
        val shotsArr = json.optJSONArray("shotList")
        val shots = buildList {
            if (shotsArr != null) {
                for (i in 0 until shotsArr.length()) {
                    val obj = shotsArr.optJSONObject(i) ?: continue
                    add(
                        ShotBeat(
                            timeRange = obj.optString("timeRange", "${i * 2}s"),
                            cameraMovement = obj.optString("cameraMovement", draft.cameraMotion),
                            cameraAngle = obj.optString("cameraAngle", draft.cameraAngle),
                            action = obj.optString("action", draft.characterMotion),
                            lightingNote = obj.optString("lightingNote", draft.lightingStyle)
                        )
                    )
                }
            }
        }

        val rawRec = json.optString("recommendedModelId", draft.modelId).trim()
        val validRec = VideoModelRegistry.models.firstOrNull { it.id == rawRec }?.id ?: draft.modelId

        return SceneCameraPlan(
            masterPrompt = json.optString("masterPrompt", promptIntel.normalizedPrompt).trim().take(1800),
            consolidatedNegativePrompt = json.optString(
                "consolidatedNegativePrompt",
                promptIntel.refinedNegativePrompt
            ).trim().take(950),
            cameraChoreography = json.optString("cameraChoreography", "${draft.cameraAngle} • ${draft.cameraMotion}").trim(),
            continuityAnchors = json.optStringList("continuityAnchors"),
            shotList = shots,
            recommendedModelId = validRec,
            rationale = json.optString("rationale", "Unified prompt, vision continuity, and camera trajectory plan.").trim()
        )
    }
}
