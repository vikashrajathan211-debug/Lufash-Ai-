package com.example.brain

import com.example.brain.GeminiJsonClient.Companion.optStringList
import com.example.model.PromptIntelligenceResult
import com.example.model.WorkspaceDraft
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.content

class PromptIntelligenceAgent {

    private val schema = Schema.obj(
        properties = mapOf(
            "normalizedPrompt" to Schema.string("Refined and expanded cinematic prompt preserving user intent"),
            "refinedNegativePrompt" to Schema.string("Targeted negative exclusions to prevent artifacts"),
            "subjectFocus" to Schema.string("Primary subject(s) and action focal point"),
            "moodTone" to Schema.string("Atmosphere, emotional tone, and color mood"),
            "pacingCue" to Schema.string("Temporal pacing and motion rhythm across duration"),
            "keyBeats" to Schema.array(
                items = Schema.string(),
                description = "2 to 4 chronological visual narrative beats"
            )
        )
    )

    private val client by lazy {
        GeminiJsonClient(
            systemPrompt = "You are Lufash AI Prompt Intelligence. Analyze the user's video prompt, generation mode, " +
                "and cinematic controls. Expand vague concepts into concrete visual cues while preserving every " +
                "explicit subject, style, and negative constraint. Return strict JSON matching the schema.",
            responseSchema = schema,
            maxOutputTokens = 4096
        )
    }

    suspend fun analyze(draft: WorkspaceDraft): PromptIntelligenceResult {
        val inputText = buildString {
            appendLine("Mode: ${draft.mode.displayTitle}")
            appendLine("Duration: ${draft.durationSec}s, Aspect Ratio: ${draft.aspectRatio.wireValue}, Resolution: ${draft.resolution.wireValue}, Quality: ${draft.qualityPreset.label}")
            appendLine("User Prompt: ${draft.prompt.ifBlank { "Smooth cinematic transition matching attached keyframes and Omni references." }}")
            if (draft.negativePrompt.isNotBlank()) appendLine("User Negative Prompt: ${draft.negativePrompt}")
            if (draft.characterMotion.isNotBlank()) appendLine("Character Action: ${draft.characterMotion}")
            if (draft.cameraMotion.isNotBlank()) appendLine("Camera Movement: ${draft.cameraMotion}")
            if (draft.cameraAngle.isNotBlank()) appendLine("Camera Angle: ${draft.cameraAngle}")
            if (draft.environmentStyle.isNotBlank()) appendLine("Environment: ${draft.environmentStyle}")
            if (draft.lightingStyle.isNotBlank()) appendLine("Lighting: ${draft.lightingStyle}")
            if (draft.visualEffects.isNotBlank()) appendLine("VFX: ${draft.visualEffects}")
            if (draft.motionInstructions.isNotBlank()) appendLine("Motion Pacing: ${draft.motionInstructions}")
            appendLine("Attached Reference Images count: ${draft.activeReferences.size}")
            appendLine("Has Start Image: ${draft.activeFirstFrame != null}, Has End Image: ${draft.activeLastFrame != null}")
        }

        val json = client.generateJson(content { text(inputText) })
        return PromptIntelligenceResult(
            normalizedPrompt = json.optString("normalizedPrompt", draft.prompt).trim(),
            refinedNegativePrompt = json.optString("refinedNegativePrompt", draft.negativePrompt).trim(),
            subjectFocus = json.optString("subjectFocus", "Primary scene subject").trim(),
            moodTone = json.optString("moodTone", draft.lightingStyle.ifBlank { "Cinematic" }).trim(),
            pacingCue = json.optString("pacingCue", draft.motionInstructions.ifBlank { "Smooth continuous motion" }).trim(),
            keyBeats = json.optStringList("keyBeats")
        )
    }
}
