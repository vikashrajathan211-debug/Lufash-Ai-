package com.example.brain

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.example.brain.GeminiJsonClient.Companion.optStringList
import com.example.data.MediaStorageHelper
import com.example.model.VisionIntelligenceResult
import com.example.model.WorkspaceDraft
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.content

class VisionIntelligenceAgent {

    private val schema = Schema.obj(
        properties = mapOf(
            "subjectIdentitySummary" to Schema.string("Appearance, wardrobe, materials, and identity traits visible across inputs"),
            "paletteAndLighting" to Schema.string("Dominant color palette, key light direction, contrast, and lens mood"),
            "keyframeDeltaSummary" to Schema.string("Spatial, pose, and camera progression implied between First Frame, Last Frame, and Omni References"),
            "consistencyGuardrails" to Schema.array(
                items = Schema.string(),
                description = "Concrete visual continuity constraints to preserve in the video"
            )
        )
    )

    private val client by lazy {
        GeminiJsonClient(
            systemPrompt = "You are Lufash AI Vision Intelligence. Inspect the attached keyframes (First Frame, Last Frame) " +
                "and ordered Omni Reference images (characters, objects, environments, styles). Extract precise visual identity traits, " +
                "lighting/palette consistency cues, and start-to-end transition dynamics. Return strict JSON.",
            responseSchema = schema,
            maxOutputTokens = 4096
        )
    }

    suspend fun analyze(
        context: Context,
        draft: WorkspaceDraft
    ): VisionIntelligenceResult {
        val visualSlots = buildList<Pair<String, Uri>> {
            draft.activeFirstFrame?.let { add("First Frame (${it.dimensionsLabel})" to it.uri) }
            draft.activeLastFrame?.let { add("Last Frame (${it.dimensionsLabel})" to it.uri) }
            draft.activeReferences.forEachIndexed { idx, ref ->
                add("@Ref${idx + 1} [${ref.category.label}] ${ref.description}".trim() to ref.uri)
            }
        }.distinctBy { it.second }.take(4)

        if (visualSlots.isEmpty()) {
            return VisionIntelligenceResult.empty()
        }

        val bitmaps = mutableListOf<Pair<String, Bitmap>>()
        return try {
            for ((label, uri) in visualSlots) {
                MediaStorageHelper.decodeUriToBitmap(context, uri, maxDimension = 512)?.let { bmp ->
                    bitmaps.add(label to bmp)
                }
            }
            if (bitmaps.isEmpty()) {
                return VisionIntelligenceResult.empty()
            }

            val input = content {
                bitmaps.forEach { (label, bmp) ->
                    text("Image asset: $label")
                    image(bmp)
                }
                text(
                    "Analyze these visual assets for video generation continuity. " +
                        "User prompt context: ${draft.prompt.ifBlank { "Interpolate and animate attached assets." }}"
                )
            }

            val json = client.generateJson(input)
            VisionIntelligenceResult(
                hasVisualInputs = true,
                subjectIdentitySummary = json.optString("subjectIdentitySummary", "Preserve attached reference identity.").trim(),
                paletteAndLighting = json.optString("paletteAndLighting", "Match reference lighting and palette.").trim(),
                keyframeDeltaSummary = json.optString("keyframeDeltaSummary", "Continuous transition across frames.").trim(),
                consistencyGuardrails = json.optStringList("consistencyGuardrails")
            )
        } finally {
            bitmaps.forEach { (_, bmp) -> if (!bmp.isRecycled) bmp.recycle() }
        }
    }
}
