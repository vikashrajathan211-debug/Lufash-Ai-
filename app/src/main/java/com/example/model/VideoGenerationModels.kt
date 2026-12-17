package com.example.model

import android.net.Uri
import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import java.util.UUID

enum class GenerationMode(
    val displayTitle: String,
    val shortLabel: String,
    val subtitle: String,
    val requiresSourceImage: Boolean = false,
    val supportsMultipleReferences: Boolean = false,
    val usesFirstLastFrames: Boolean = false,
    val isCharacterFocused: Boolean = false
) {
    TEXT_TO_VIDEO(
        displayTitle = "Text to Video",
        shortLabel = "Text",
        subtitle = "Turn rich cinematic prompts into motion"
    ),
    IMAGE_TO_VIDEO(
        displayTitle = "Image to Video",
        shortLabel = "Image",
        subtitle = "Animate a starting frame with camera direction",
        requiresSourceImage = true
    ),
    REFERENCE_TO_VIDEO(
        displayTitle = "Omni Reference",
        shortLabel = "Omni Ref",
        subtitle = "Guide characters, props & environments across scenes",
        supportsMultipleReferences = true
    ),
    FIRST_LAST_FRAME(
        displayTitle = "First Frame / Last Frame",
        shortLabel = "Frames",
        subtitle = "Smooth AI interpolation between key frames",
        usesFirstLastFrames = true
    ),
    CHARACTER_REFERENCE(
        displayTitle = "Character Reference",
        shortLabel = "Character",
        subtitle = "Maintain consistent identity across shots",
        supportsMultipleReferences = true,
        isCharacterFocused = true
    );

    companion object {
        fun fromRaw(raw: String?): GenerationMode =
            entries.firstOrNull { it.name == raw } ?: TEXT_TO_VIDEO
    }
}

enum class OmniReferenceCategory(
    val label: String,
    val shortTag: String
) {
    CHARACTER("Character", "CHAR"),
    OBJECT_PROP("Object / Prop", "PROP"),
    ENVIRONMENT("Environment", "ENV"),
    STYLE("Style / Mood", "STYLE");

    companion object {
        fun fromRaw(raw: String?): OmniReferenceCategory =
            entries.firstOrNull { it.name == raw } ?: CHARACTER
    }
}

enum class SupportedImageFormat(
    val mimeType: String,
    val shortLabel: String
) {
    PNG("image/png", "PNG"),
    JPEG("image/jpeg", "JPG"),
    WEBP("image/webp", "WEBP");

    companion object {
        fun fromMimeType(mime: String?): SupportedImageFormat? {
            return when (mime?.lowercase()?.trim()) {
                "image/png" -> PNG
                "image/jpeg", "image/jpg" -> JPEG
                "image/webp" -> WEBP
                else -> null
            }
        }
    }
}

data class ImageAssetMeta(
    val uri: Uri,
    val widthPx: Int = 0,
    val heightPx: Int = 0,
    val mimeType: String = SupportedImageFormat.JPEG.mimeType,
    val formatLabel: String = SupportedImageFormat.JPEG.shortLabel
) {
    val aspectRatioFloat: Float
        get() = if (widthPx > 0 && heightPx > 0) {
            (widthPx.toFloat() / heightPx.toFloat()).coerceIn(0.35f, 2.8f)
        } else {
            16f / 9f
        }

    val dimensionsLabel: String
        get() = if (widthPx > 0 && heightPx > 0) {
            "$widthPx × $heightPx px"
        } else {
            "Dimensions pending"
        }
}

data class OmniReferenceItem(
    val id: String = UUID.randomUUID().toString(),
    val uri: Uri,
    val category: OmniReferenceCategory = OmniReferenceCategory.CHARACTER,
    val description: String = "",
    val widthPx: Int = 0,
    val heightPx: Int = 0,
    val mimeType: String = SupportedImageFormat.JPEG.mimeType,
    val formatLabel: String = SupportedImageFormat.JPEG.shortLabel
) {
    val dimensionsLabel: String
        get() = if (widthPx > 0 && heightPx > 0) "$widthPx × $heightPx" else ""
}

enum class AspectRatioOption(val wireValue: String, val label: String) {
    RATIO_16_9("16:9", "16:9 Cinema"),
    RATIO_9_16("9:16", "9:16 Vertical"),
    RATIO_1_1("1:1", "1:1 Square");

    companion object {
        fun fromWire(raw: String?): AspectRatioOption =
            entries.firstOrNull { it.wireValue == raw } ?: RATIO_16_9
    }
}

enum class ResolutionOption(val wireValue: String, val label: String) {
    RES_720P("720p", "720p HD"),
    RES_1080P("1080p", "1080p Full HD");

    companion object {
        fun fromWire(raw: String?): ResolutionOption =
            entries.firstOrNull { it.wireValue == raw } ?: RES_720P
    }
}

enum class QualityPreset(val label: String, val promptDirective: String) {
    STANDARD("Standard", "clean natural motion, sharp focus"),
    HIGH("High Cinema", "cinematic 35mm film grain, rich dynamic range, crisp motion coherence"),
    ULTRA("Ultra Master", "anamorphic cinema lens, IMAX photorealism, ultra-detailed textures, volumetric lighting");

    companion object {
        fun fromRaw(raw: String?): QualityPreset =
            entries.firstOrNull { it.name == raw } ?: HIGH
    }
}

enum class CreationStatus {
    WAITING,
    QUEUED,
    PROCESSING,
    COMPLETED,
    FAILED;

    companion object {
        fun fromRaw(raw: String?): CreationStatus =
            entries.firstOrNull { it.name == raw } ?: WAITING
    }
}

data class VideoModelSpec(
    val id: String,
    val displayName: String,
    val providerLabel: String,
    val badge: String,
    val supportedDurations: List<Int>,
    val supportedAspectRatios: List<AspectRatioOption>,
    val supportedResolutions: List<ResolutionOption>,
    val supportsOmniReference: Boolean,
    val maxOmniReferences: Int,
    val supportsFirstLastFrame: Boolean,
    val supportsNegativePrompt: Boolean,
    val requiresCustomBackend: Boolean = false
) {
    val supports1080p: Boolean get() = ResolutionOption.RES_1080P in supportedResolutions
    val supportsReferenceImages: Boolean get() = supportsOmniReference
}

object VideoModelRegistry {
    const val DEFAULT_MODEL_ID = "lufash-1.0"

    val models: List<VideoModelSpec> = listOf(
        VideoModelSpec(
            id = DEFAULT_MODEL_ID,
            displayName = "Lufash 1.0",
            providerLabel = "Your Private AI Model",
            badge = "PRIVATE",
            supportedDurations = listOf(5, 6, 8, 10),
            supportedAspectRatios = listOf(
                AspectRatioOption.RATIO_16_9,
                AspectRatioOption.RATIO_9_16,
                AspectRatioOption.RATIO_1_1
            ),
            supportedResolutions = listOf(ResolutionOption.RES_720P, ResolutionOption.RES_1080P),
            supportsOmniReference = true,
            maxOmniReferences = 6,
            supportsFirstLastFrame = true,
            supportsNegativePrompt = false,
            requiresCustomBackend = true
        )
    )

    fun findById(id: String): VideoModelSpec =
        models.firstOrNull { it.id == id } ?: models.first()
}

@Keep
@IgnoreExtraProperties
data class VideoCreation(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val mode: String = GenerationMode.TEXT_TO_VIDEO.name,
    val prompt: String = "",
    val negativePrompt: String = "",
    val cameraMotion: String = "",
    val cameraAngle: String = "",
    val characterMotion: String = "",
    val environmentStyle: String = "",
    val lightingStyle: String = "",
    val visualEffects: String = "",
    val motionInstructions: String = "",
    val durationSec: Long = 8L,
    val aspectRatio: String = AspectRatioOption.RATIO_16_9.wireValue,
    val resolution: String = ResolutionOption.RES_720P.wireValue,
    val qualityPreset: String = QualityPreset.HIGH.name,
    val modelId: String = VideoModelRegistry.models.first().id,
    val status: String = CreationStatus.WAITING.name,
    val referenceCount: Long = 0L,
    val hasFirstFrame: Boolean = false,
    val hasLastFrame: Boolean = false,
    val savedToLibrary: Boolean = true,
    val originalPrompt: String? = null,
    val enhancedPrompt: String? = null,
    val enhancedPromptApproved: Boolean = false,
    val operationName: String? = null,
    val videoFileId: String? = null,
    val remoteVideoUri: String? = null,
    val localFilePath: String? = null,
    val errorMessage: String? = null,
    val qualityScore: Long? = null,
    val qualitySummary: String? = null,
    val retryCount: Long = 0L,
    val brainPlanSummary: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedMode: GenerationMode get() = GenerationMode.fromRaw(mode)
    val parsedStatus: CreationStatus get() = CreationStatus.fromRaw(status)
    val parsedAspectRatio: AspectRatioOption get() = AspectRatioOption.fromWire(aspectRatio)
    val parsedResolution: ResolutionOption get() = ResolutionOption.fromWire(resolution)
    val parsedQuality: QualityPreset get() = QualityPreset.fromRaw(qualityPreset)

    fun toCreateMap(uid: String): Map<String, Any> {
        val raw = mutableMapOf<String, Any?>(
            "userId" to uid,
            "title" to title.trim().take(120).ifBlank { "Untitled Cut" },
            "mode" to parsedMode.name,
            "prompt" to prompt.trim().take(2000),
            "negativePrompt" to negativePrompt.trim().take(1000),
            "cameraMotion" to cameraMotion.trim().take(160),
            "cameraAngle" to cameraAngle.trim().take(160),
            "characterMotion" to characterMotion.trim().take(160),
            "environmentStyle" to environmentStyle.trim().take(200),
            "lightingStyle" to lightingStyle.trim().take(160),
            "visualEffects" to visualEffects.trim().take(200),
            "motionInstructions" to motionInstructions.trim().take(200),
            "durationSec" to durationSec.coerceIn(4L, 10L),
            "aspectRatio" to parsedAspectRatio.wireValue,
            "resolution" to parsedResolution.wireValue,
            "qualityPreset" to parsedQuality.name,
            "modelId" to modelId.trim().take(100),
            "status" to parsedStatus.name,
            "referenceCount" to referenceCount.coerceIn(0L, 6L),
            "hasFirstFrame" to hasFirstFrame,
            "hasLastFrame" to hasLastFrame,
            "savedToLibrary" to savedToLibrary,
            "originalPrompt" to originalPrompt?.take(2000),
            "enhancedPrompt" to enhancedPrompt?.take(2000),
            "enhancedPromptApproved" to enhancedPromptApproved,
            "operationName" to operationName?.take(500),
            "videoFileId" to videoFileId?.take(200),
            "remoteVideoUri" to remoteVideoUri?.take(2000),
            "localFilePath" to localFilePath?.take(1000),
            "errorMessage" to errorMessage?.take(1000),
            "qualityScore" to qualityScore?.coerceIn(0L, 100L),
            "qualitySummary" to qualitySummary?.take(500),
            "retryCount" to retryCount.coerceIn(0L, 3L),
            "brainPlanSummary" to brainPlanSummary?.take(1000),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        @Suppress("UNCHECKED_CAST")
        return raw.filterValues { it != null } as Map<String, Any>
    }
}

data class EncodedImage(
    val base64: String,
    val mimeType: String
)

data class EncodedOmniReference(
    val orderIndex: Int,
    val category: OmniReferenceCategory,
    val description: String,
    val encodedImage: EncodedImage,
    val widthPx: Int,
    val heightPx: Int
)

data class EncodedFrameAsset(
    val encodedImage: EncodedImage,
    val widthPx: Int,
    val heightPx: Int
)

data class WorkspaceDraft(
    val mode: GenerationMode = GenerationMode.TEXT_TO_VIDEO,
    val title: String = "",
    val prompt: String = "",
    val modePrompts: Map<GenerationMode, String> = emptyMap(),
    val negativePrompt: String = "",
    val characterNotes: String = "",
    val cameraMotion: String = "",
    val cameraAngle: String = "",
    val characterMotion: String = "",
    val environmentStyle: String = "",
    val lightingStyle: String = "",
    val visualEffects: String = "",
    val motionInstructions: String = "",
    val imageToVideoFrame: ImageAssetMeta? = null,
    val omniReferences: List<OmniReferenceItem> = emptyList(),
    val characterReferences: List<OmniReferenceItem> = emptyList(),
    val firstFrame: ImageAssetMeta? = null,
    val lastFrame: ImageAssetMeta? = null,
    val durationSec: Int = 8,
    val aspectRatio: AspectRatioOption = AspectRatioOption.RATIO_16_9,
    val resolution: ResolutionOption = ResolutionOption.RES_1080P,
    val qualityPreset: QualityPreset = QualityPreset.HIGH,
    val modelId: String = VideoModelRegistry.models.first().id
) {
    val activeFirstFrame: ImageAssetMeta?
        get() = when (mode) {
            GenerationMode.IMAGE_TO_VIDEO -> imageToVideoFrame
            GenerationMode.FIRST_LAST_FRAME -> firstFrame
            else -> null
        }

    val activeLastFrame: ImageAssetMeta?
        get() = if (mode == GenerationMode.FIRST_LAST_FRAME) lastFrame else null

    val activeReferences: List<OmniReferenceItem>
        get() = when (mode) {
            GenerationMode.REFERENCE_TO_VIDEO -> omniReferences
            GenerationMode.CHARACTER_REFERENCE -> characterReferences
            else -> emptyList()
        }

    val referenceUris: List<Uri> get() = activeReferences.map { it.uri }
    val firstFrameUri: Uri? get() = activeFirstFrame?.uri
    val lastFrameUri: Uri? get() = activeLastFrame?.uri

    fun switchMode(nextMode: GenerationMode): WorkspaceDraft {
        if (nextMode == mode) return this
        val savedPrompts = modePrompts + (mode to prompt)
        return copy(
            mode = nextMode,
            modePrompts = savedPrompts,
            prompt = savedPrompts[nextMode].orEmpty()
        )
    }

    fun updateActivePrompt(value: String): WorkspaceDraft {
        val trimmed = value.take(2000)
        return copy(
            prompt = trimmed,
            modePrompts = modePrompts + (mode to trimmed)
        )
    }

    fun updateActiveReferences(items: List<OmniReferenceItem>): WorkspaceDraft {
        return when (mode) {
            GenerationMode.CHARACTER_REFERENCE -> copy(characterReferences = items)
            else -> copy(omniReferences = items)
        }
    }

    fun coerceToModel(modelId: String): WorkspaceDraft {
        val spec = VideoModelRegistry.findById(modelId)
        val coercedDuration = if (durationSec in spec.supportedDurations) {
            durationSec
        } else {
            spec.supportedDurations.lastOrNull() ?: 8
        }
        val coercedAspect = if (aspectRatio in spec.supportedAspectRatios) {
            aspectRatio
        } else {
            spec.supportedAspectRatios.firstOrNull() ?: AspectRatioOption.RATIO_16_9
        }
        val coercedResolution = if (resolution in spec.supportedResolutions) {
            resolution
        } else {
            spec.supportedResolutions.firstOrNull() ?: ResolutionOption.RES_720P
        }
        return copy(
            modelId = spec.id,
            durationSec = coercedDuration,
            aspectRatio = coercedAspect,
            resolution = coercedResolution
        )
    }
}

fun validateGenerationDraft(draft: WorkspaceDraft, model: VideoModelSpec): String? {
    if (draft.prompt.length > 2000) {
        return "Prompt must be 2000 characters or fewer."
    }

    when (draft.mode) {
        GenerationMode.TEXT_TO_VIDEO -> {
            if (draft.prompt.isBlank()) {
                return "Enter a prompt describing the video you want to generate."
            }
        }
        GenerationMode.IMAGE_TO_VIDEO -> {
            if (draft.imageToVideoFrame == null) {
                return "Upload an image before generating in Image to Video mode."
            }
        }
        GenerationMode.REFERENCE_TO_VIDEO -> {
            if (!model.supportsOmniReference) {
                return "${model.displayName} does not support Omni References."
            }
            if (draft.omniReferences.isEmpty()) {
                return "Upload at least 1 reference image before generating in Omni Reference mode."
            }
            if (draft.omniReferences.size > model.maxOmniReferences) {
                return "${model.displayName} supports up to ${model.maxOmniReferences} reference images."
            }
        }
        GenerationMode.FIRST_LAST_FRAME -> {
            if (!model.supportsFirstLastFrame) {
                return "${model.displayName} does not support First Frame / Last Frame generation."
            }
            if (draft.firstFrame == null && draft.lastFrame == null) {
                return "Upload both a First Frame and a Last Frame before generating."
            }
            if (draft.firstFrame == null) {
                return "Upload a First Frame (starting image) before generating."
            }
            if (draft.lastFrame == null) {
                return "Upload a Last Frame (ending image) before generating."
            }
        }
        GenerationMode.CHARACTER_REFERENCE -> {
            if (!model.supportsOmniReference) {
                return "${model.displayName} does not support Character Reference images."
            }
            if (draft.characterReferences.isEmpty()) {
                return "Upload at least 1 character reference image before generating."
            }
            if (draft.characterReferences.size > model.maxOmniReferences) {
                return "${model.displayName} supports up to ${model.maxOmniReferences} character reference images."
            }
        }
    }

    if (draft.durationSec !in model.supportedDurations) {
        return "Selected duration (${draft.durationSec}s) is not supported by ${model.displayName}."
    }
    if (draft.aspectRatio !in model.supportedAspectRatios) {
        return "Selected aspect ratio (${draft.aspectRatio.wireValue}) is not supported by ${model.displayName}."
    }
    if (draft.resolution !in model.supportedResolutions) {
        return "Selected quality (${draft.resolution.wireValue}) is not supported by ${model.displayName}."
    }

    return null
}

sealed interface GenerationJobUiState {
    data object Idle : GenerationJobUiState
    data class Running(
        val jobId: String,
        val stageLabel: String,
        val progressFraction: Float,
        val elapsedSeconds: Int,
        val brainTrace: HybridBrainTrace? = null
    ) : GenerationJobUiState
    data class Succeeded(
        val creation: VideoCreation,
        val brainTrace: HybridBrainTrace? = null
    ) : GenerationJobUiState
    data class Failed(
        val message: String,
        val jobId: String? = null,
        val brainTrace: HybridBrainTrace? = null
    ) : GenerationJobUiState
}
