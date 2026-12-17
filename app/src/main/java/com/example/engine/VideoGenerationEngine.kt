package com.example.engine

import android.content.Context
import com.example.data.MediaStorageHelper
import com.example.data.StudioEngineSettings
import com.example.model.AspectRatioOption
import com.example.model.EncodedFrameAsset
import com.example.model.EncodedImage
import com.example.model.EncodedOmniReference
import com.example.model.GenerationMode
import com.example.model.ResolutionOption
import com.example.model.VideoModelRegistry
import com.example.model.WorkspaceDraft
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

private const val POLL_INTERVAL_MS = 4_000L
private const val MAX_POLL_ATTEMPTS = 75 // Up to 5 minutes

/**
 * Structured request prepared by the Lufash AI generation workflow containing all
 * validated inputs for the private Lufash 1.0 video generation backend.
 */
data class StructuredVideoGenerationRequest(
    val jobId: String,
    val draft: WorkspaceDraft,
    val omniReferences: List<EncodedOmniReference>,
    val firstFrame: EncodedFrameAsset?,
    val lastFrame: EncodedFrameAsset?,
    val prompt: String,
    val negativePrompt: String,
    val durationSeconds: Int,
    val aspectRatio: AspectRatioOption,
    val resolution: ResolutionOption,
    val modelId: String,
    val originalPrompt: String = draft.prompt.trim(),
    val enhancedPrompt: String? = null,
    val enhancedPromptApproved: Boolean = false
)

typealias VideoGenerationRequest = StructuredVideoGenerationRequest

data class VideoGenerationProgress(
    val stageLabel: String,
    val progressFraction: Float,
    val operationName: String? = null
)

data class VideoGenerationResult(
    val operationName: String?,
    val remoteVideoUri: String?,
    val localVideoFile: File,
    val videoFileId: String? = null
)

class MissingVideoBackendCredentialsException(message: String) : IllegalStateException(message)

interface VideoGenerationEngine {
    val engineName: String
    suspend fun generateVideo(
        context: Context,
        request: StructuredVideoGenerationRequest,
        onProgress: suspend (VideoGenerationProgress) -> Unit
    ): VideoGenerationResult
}

internal fun buildComposedCinematicPrompt(draft: WorkspaceDraft): String {
    val parts = mutableListOf<String>()
    val base = draft.prompt.trim()
    if (base.isNotEmpty()) parts.add(base)

    val refHints = draft.activeReferences.mapIndexedNotNull { idx, ref ->
        val desc = ref.description.trim()
        if (desc.isNotEmpty()) {
            "@Ref${idx + 1} (${ref.category.label}): $desc"
        } else {
            null
        }
    }
    if (refHints.isNotEmpty()) {
        parts.add("Omni References: ${refHints.joinToString("; ")}")
    }

    return parts.joinToString(". ").take(1950)
}

/**
 * Guard engine used when no private Lufash 1.0 backend HTTPS endpoint has been connected yet.
 * Never fakes video generation or routes to any third-party external model.
 */
class LufashUnconfiguredPrivateEngine : VideoGenerationEngine {
    override val engineName: String = "Lufash 1.0 Backend"

    override suspend fun generateVideo(
        context: Context,
        request: StructuredVideoGenerationRequest,
        onProgress: suspend (VideoGenerationProgress) -> Unit
    ): VideoGenerationResult {
        val modelSpec = VideoModelRegistry.findById(request.modelId)
        throw MissingVideoBackendCredentialsException(
            "Video generation is not yet available. ${modelSpec.displayName} generation backend is not connected yet."
        )
    }
}

/**
 * Dedicated client-side Model Adapter for Lufash 1.0 communicating with the modular
 * Lufash Video Generation Backend (/v1/uploads, /v1/videos/generate, /v1/videos/jobs/:id,
 * /v1/videos/jobs/:id/output).
 */
class LufashSelfHostedVideoEngine(
    private val baseUrl: String,
    private val httpClient: OkHttpClient
) : VideoGenerationEngine {

    override val engineName: String = "Lufash 1.0 Adapter"

    override suspend fun generateVideo(
        context: Context,
        request: StructuredVideoGenerationRequest,
        onProgress: suspend (VideoGenerationProgress) -> Unit
    ): VideoGenerationResult {
        val normalizedBase = baseUrl.trim().trimEnd('/')
        require(normalizedBase.startsWith("https://")) {
            "Private Lufash AI backend URL must use HTTPS."
        }

        val idToken = Firebase.auth.currentUser?.getIdToken(false)?.await()?.token
            ?: throw IllegalStateException("Google Sign-In session expired; please sign in again.")

        onProgress(VideoGenerationProgress("Uploading private reference assets...", 0.10f))

        // 1. Upload private assets via FileUploadManager endpoint (/v1/uploads)
        val firstFrameAssetId = request.firstFrame?.let { frame ->
            uploadPrivateAsset(
                normalizedBase = normalizedBase,
                idToken = idToken,
                purpose = "FIRST_FRAME",
                encoded = frame.encodedImage,
                widthPx = frame.widthPx,
                heightPx = frame.heightPx
            )
        }

        val lastFrameAssetId = request.lastFrame?.let { frame ->
            uploadPrivateAsset(
                normalizedBase = normalizedBase,
                idToken = idToken,
                purpose = "LAST_FRAME",
                encoded = frame.encodedImage,
                widthPx = frame.widthPx,
                heightPx = frame.heightPx
            )
        }

        val refPurpose = if (request.draft.mode == GenerationMode.CHARACTER_REFERENCE) {
            "CHARACTER_REFERENCE"
        } else {
            "REFERENCE_IMAGE"
        }
        val uploadedRefs = request.omniReferences.sortedBy { it.orderIndex }.map { ref ->
            val assetId = uploadPrivateAsset(
                normalizedBase = normalizedBase,
                idToken = idToken,
                purpose = refPurpose,
                encoded = ref.encodedImage,
                widthPx = ref.widthPx,
                heightPx = ref.heightPx
            )
            JSONObject()
                .put("assetId", assetId)
                .put("orderIndex", ref.orderIndex)
                .put("category", ref.category.name)
                .put("description", ref.description)
        }

        onProgress(VideoGenerationProgress("Submitting structured request to Lufash 1.0...", 0.16f))

        // 2. Submit validated structured request to /v1/videos/generate
        val bodyJson = JSONObject().apply {
            put("mode", request.draft.mode.name)
            put("modelId", request.modelId)
            put("originalPrompt", request.originalPrompt)
            put("prompt", request.prompt)
            request.enhancedPrompt?.takeIf { it.isNotBlank() }?.let {
                put("enhancedPrompt", it)
            }
            put("enhancedPromptApproved", request.enhancedPromptApproved)
            put("durationSeconds", request.durationSeconds)
            put("aspectRatio", request.aspectRatio.wireValue)
            put("quality", request.resolution.wireValue)

            firstFrameAssetId?.let { id ->
                put("firstFrame", JSONObject().put("assetId", id))
            }
            lastFrameAssetId?.let { id ->
                put("lastFrame", JSONObject().put("assetId", id))
            }
            if (uploadedRefs.isNotEmpty()) {
                val arr = JSONArray()
                uploadedRefs.forEach { arr.put(it) }
                put("uploadedImageReferences", arr)
            }
        }

        val submitResp = executeJsonPost(
            url = "$normalizedBase/v1/videos/generate",
            idToken = idToken,
            payload = bodyJson
        )
        val jobJson = submitResp.optJSONObject("job") ?: submitResp
        val backendJobId = jobJson.optString("jobId")
            .ifBlank { submitResp.optString("operationName") }
            .ifBlank { request.jobId }

        var outputDownloadUrl: String? = extractDownloadUrl(normalizedBase, jobJson)
        var videoFileId: String? = jobJson.optJSONObject("videoOutput")?.optString("fileId")?.takeIf { it.isNotBlank() }
        var status = jobJson.optString("status", "WAITING").uppercase()

        if (status == "FAILED") {
            val errObj = jobJson.optJSONObject("error")
            error(errObj?.optString("message")?.ifBlank { null } ?: "Lufash 1.0 backend generation failed.")
        }

        // 3. Poll real backend status (WAITING -> PROCESSING -> COMPLETED / FAILED)
        var attempt = 0
        while ((status != "COMPLETED" || outputDownloadUrl == null) && attempt < MAX_POLL_ATTEMPTS) {
            currentCoroutineContext().ensureActive()
            attempt++
            delay(POLL_INTERVAL_MS)

            val pollResp = executeJsonGet(
                url = "$normalizedBase/v1/videos/jobs/$backendJobId",
                idToken = idToken
            )
            val polledJob = pollResp.optJSONObject("job") ?: pollResp
            status = polledJob.optString("status", "PROCESSING").uppercase()

            when (status) {
                "FAILED", "ERROR" -> {
                    val errMsg = polledJob.optJSONObject("error")?.optString("message")
                        ?.takeIf { it.isNotBlank() }
                        ?: polledJob.optString("errorMessage", "Lufash 1.0 backend generation failed.")
                    error(errMsg)
                }
                "COMPLETED", "DONE" -> {
                    videoFileId = polledJob.optJSONObject("videoOutput")?.optString("fileId")
                        ?.takeIf { it.isNotBlank() }
                    outputDownloadUrl = extractDownloadUrl(normalizedBase, polledJob)
                        ?: error("Backend marked job completed without an output download path.")
                }
                else -> {
                    val detail = polledJob.optString("statusDetail")
                        .takeIf { it.isNotBlank() && it != "null" }
                        ?: if (status == "WAITING") "Waiting in Lufash 1.0 job queue..." else "Processing on Lufash 1.0 GPU server..."
                    val fraction = (0.20f + (attempt.toFloat() / MAX_POLL_ATTEMPTS) * 0.68f).coerceAtMost(0.88f)
                    onProgress(
                        VideoGenerationProgress(
                            stageLabel = detail,
                            progressFraction = fraction,
                            operationName = backendJobId
                        )
                    )
                }
            }
        }

        val finalUrl = outputDownloadUrl ?: error("Timed out waiting for Lufash 1.0 backend generation.")
        onProgress(VideoGenerationProgress("Downloading verified video output...", 0.93f, backendJobId))

        // 4. Download authenticated private MP4 output
        val localFile = withContext(Dispatchers.IO) {
            val req = Request.Builder()
                .url(finalUrl)
                .addHeader("Authorization", "Bearer $idToken")
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throwBackendHttpError(resp.code, resp.body?.string().orEmpty())
                }
                val stream = resp.body?.byteStream() ?: error("Empty video output response.")
                MediaStorageHelper.saveVideoStreamToAppStorage(context, request.jobId, stream)
            }
        }

        return VideoGenerationResult(
            operationName = backendJobId,
            remoteVideoUri = finalUrl,
            localVideoFile = localFile,
            videoFileId = videoFileId
        )
    }

    private suspend fun uploadPrivateAsset(
        normalizedBase: String,
        idToken: String,
        purpose: String,
        encoded: EncodedImage,
        widthPx: Int,
        heightPx: Int
    ): String {
        val body = JSONObject()
            .put("purpose", purpose)
            .put("mimeType", encoded.mimeType)
            .put("base64", encoded.base64)
            .put("widthPx", widthPx)
            .put("heightPx", heightPx)

        val resp = executeJsonPost(
            url = "$normalizedBase/v1/uploads",
            idToken = idToken,
            payload = body
        )
        val assetId = resp.optJSONObject("asset")?.optString("assetId").orEmpty()
        require(assetId.isNotBlank()) { "Backend upload did not return a valid assetId." }
        return assetId
    }

    private suspend fun executeJsonPost(
        url: String,
        idToken: String,
        payload: JSONObject
    ): JSONObject = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url(url)
            .addHeader("Authorization", "Bearer $idToken")
            .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()
        httpClient.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throwBackendHttpError(resp.code, raw)
            JSONObject(raw)
        }
    }

    private suspend fun executeJsonGet(
        url: String,
        idToken: String
    ): JSONObject = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url(url)
            .addHeader("Authorization", "Bearer $idToken")
            .get()
            .build()
        httpClient.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throwBackendHttpError(resp.code, raw)
            JSONObject(raw)
        }
    }

    private fun extractDownloadUrl(normalizedBase: String, jobJson: JSONObject): String? {
        val downloadPath = jobJson.optJSONObject("videoOutput")?.optString("downloadPath")?.takeIf { it.isNotBlank() }
        if (downloadPath != null) {
            return if (downloadPath.startsWith("http")) downloadPath else "$normalizedBase$downloadPath"
        }
        return jobJson.optString("videoUrl").takeIf { it.isNotBlank() }
    }

    private fun throwBackendHttpError(statusCode: Int, rawBody: String): Nothing {
        val parsed = runCatching { JSONObject(rawBody) }.getOrNull()
        val errorObj = parsed?.optJSONObject("error")
        val code = errorObj?.optString("code").orEmpty()
        val message = errorObj?.optString("message")
            ?.takeIf { it.isNotBlank() }
            ?: parsed?.optString("message")?.takeIf { it.isNotBlank() }
            ?: "Backend HTTP $statusCode: ${rawBody.take(240)}"

        if (statusCode == 503 || code == "BACKEND_NOT_CONFIGURED") {
            throw MissingVideoBackendCredentialsException(message)
        }
        error(message)
    }
}

typealias Lufash10ModelAdapter = LufashSelfHostedVideoEngine

class ModularVideoEngineRouter {
    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .writeTimeout(90, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    fun resolveEngine(settings: StudioEngineSettings, modelId: String): VideoGenerationEngine {
        val customUrl = settings.customBackendUrl.trim()
        VideoModelRegistry.findById(modelId)
        return if (customUrl.isNotEmpty()) {
            Lufash10ModelAdapter(baseUrl = customUrl, httpClient = httpClient)
        } else {
            LufashUnconfiguredPrivateEngine()
        }
    }
}
