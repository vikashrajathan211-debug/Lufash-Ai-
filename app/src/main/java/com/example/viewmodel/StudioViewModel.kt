package com.example.viewmodel

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.PromptDirectorService
import com.example.brain.GenerationRequestBuilder
import com.example.data.CreationsRepository
import com.example.data.MediaStorageHelper
import com.example.data.SettingsStore
import com.example.data.StudioEngineSettings
import com.example.engine.MissingVideoBackendCredentialsException
import com.example.gateway.LufashApiGateway
import com.example.model.AspectRatioOption
import com.example.model.CreationStatus
import com.example.model.GenerationJobUiState
import com.example.model.GenerationMode
import com.example.model.HybridBrainTrace
import com.example.model.OmniReferenceCategory
import com.example.model.OmniReferenceItem
import com.example.model.QualityPreset
import com.example.model.ResolutionOption
import com.example.model.VideoCreation
import com.example.model.VideoModelRegistry
import com.example.model.WorkspaceDraft
import com.example.model.validateGenerationDraft
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

private const val TAG = "StudioViewModel"

sealed interface CreationsUiState {
    data object Loading : CreationsUiState
    data class Success(val items: List<VideoCreation>) : CreationsUiState
    data class Error(val message: String) : CreationsUiState
}

class StudioViewModel(
    private val repository: CreationsRepository,
    private val settingsStore: SettingsStore,
    private val promptDirectorService: PromptDirectorService,
    private val apiGateway: LufashApiGateway,
    private val currentUserId: String
) : ViewModel() {

    val creationsState: StateFlow<CreationsUiState> = repository.observeCreations(currentUserId)
        .map<List<VideoCreation>, CreationsUiState> { CreationsUiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing creations", rootError)
            emit(CreationsUiState.Error(rootError.message ?: "Failed to load creations"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = CreationsUiState.Loading
        )

    val engineSettings: StateFlow<StudioEngineSettings> = settingsStore.settingsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = StudioEngineSettings()
        )

    private val _draft = MutableStateFlow(WorkspaceDraft())
    val draft: StateFlow<WorkspaceDraft> = _draft.asStateFlow()

    private val _jobState = MutableStateFlow<GenerationJobUiState>(GenerationJobUiState.Idle)
    val jobState: StateFlow<GenerationJobUiState> = _jobState.asStateFlow()

    private val _brainTrace = MutableStateFlow<HybridBrainTrace?>(null)
    val brainTrace: StateFlow<HybridBrainTrace?> = _brainTrace.asStateFlow()

    private val _isPlanningBrain = MutableStateFlow(false)
    val isPlanningBrain: StateFlow<Boolean> = _isPlanningBrain.asStateFlow()

    private val _isEnhancingPrompt = MutableStateFlow(false)
    val isEnhancingPrompt: StateFlow<Boolean> = _isEnhancingPrompt.asStateFlow()

    private val _bannerMessage = MutableStateFlow<String?>(null)
    val bannerMessage: StateFlow<String?> = _bannerMessage.asStateFlow()

    private var activeGenerationJob: Job? = null

    fun selectMode(mode: GenerationMode) {
        _draft.update { it.switchMode(mode) }
        _brainTrace.value = null
        if (_jobState.value is GenerationJobUiState.Failed) {
            _jobState.value = GenerationJobUiState.Idle
        }
    }

    fun updateTitle(value: String) {
        _draft.update { it.copy(title = value.take(120)) }
    }

    fun updatePrompt(value: String) {
        _draft.update { it.updateActivePrompt(value) }
        _brainTrace.value = null
        if (_jobState.value is GenerationJobUiState.Failed) {
            _jobState.value = GenerationJobUiState.Idle
        }
    }

    fun updateNegativePrompt(value: String) {
        _draft.update { it.copy(negativePrompt = value.take(1000)) }
        _brainTrace.value = null
    }

    fun updateCharacterMotion(value: String) {
        _draft.update { it.copy(characterMotion = value.take(160)) }
    }

    fun updateCameraMotion(value: String) {
        _draft.update { it.copy(cameraMotion = value.take(160)) }
    }

    fun updateCameraAngle(value: String) {
        _draft.update { it.copy(cameraAngle = value.take(160)) }
    }

    fun updateEnvironmentStyle(value: String) {
        _draft.update { it.copy(environmentStyle = value.take(200)) }
    }

    fun updateLightingStyle(value: String) {
        _draft.update { it.copy(lightingStyle = value.take(160)) }
    }

    fun updateVisualEffects(value: String) {
        _draft.update { it.copy(visualEffects = value.take(200)) }
    }

    fun updateMotionInstructions(value: String) {
        _draft.update { it.copy(motionInstructions = value.take(200)) }
    }

    fun addOmniReferences(
        context: Context,
        uris: List<Uri>,
        category: OmniReferenceCategory
    ) {
        if (uris.isEmpty()) return
        val appContext = context.applicationContext
        viewModelScope.launch {
            val newItems = mutableListOf<OmniReferenceItem>()
            var lastError: String? = null
            for (uri in uris) {
                MediaStorageHelper.inspectImageAsset(appContext, uri)
                    .onSuccess { meta ->
                        newItems.add(
                            OmniReferenceItem(
                                uri = meta.uri,
                                category = category,
                                widthPx = meta.widthPx,
                                heightPx = meta.heightPx,
                                mimeType = meta.mimeType,
                                formatLabel = meta.formatLabel
                            )
                        )
                    }
                    .onFailure { err ->
                        lastError = err.localizedMessage
                    }
            }
            if (newItems.isNotEmpty()) {
                _draft.update { current ->
                    val modelSpec = VideoModelRegistry.findById(current.modelId)
                    val cap = modelSpec.maxOmniReferences.coerceAtLeast(1)
                    val activeList = current.activeReferences
                    val existingUris = activeList.map { it.uri }.toSet()
                    val filteredNew = newItems.filterNot { it.uri in existingUris }
                    val merged = (activeList + filteredNew).take(cap)
                    current.updateActiveReferences(merged)
                }
                _brainTrace.value = null
                if (_jobState.value is GenerationJobUiState.Failed) {
                    _jobState.value = GenerationJobUiState.Idle
                }
            }
            if (lastError != null) {
                _bannerMessage.value = lastError
            }
        }
    }

    fun replaceOmniReference(context: Context, id: String, uri: Uri) {
        val appContext = context.applicationContext
        viewModelScope.launch {
            MediaStorageHelper.inspectImageAsset(appContext, uri)
                .onSuccess { meta ->
                    _draft.update { current ->
                        val updated = current.activeReferences.map { item ->
                            if (item.id == id) {
                                item.copy(
                                    uri = meta.uri,
                                    widthPx = meta.widthPx,
                                    heightPx = meta.heightPx,
                                    mimeType = meta.mimeType,
                                    formatLabel = meta.formatLabel
                                )
                            } else {
                                item
                            }
                        }
                        current.updateActiveReferences(updated)
                    }
                    _brainTrace.value = null
                }
                .onFailure { err ->
                    _bannerMessage.value = err.localizedMessage ?: "Unsupported reference image format."
                }
        }
    }

    fun removeOmniReference(id: String) {
        _draft.update { current ->
            current.updateActiveReferences(current.activeReferences.filterNot { it.id == id })
        }
        _brainTrace.value = null
    }

    fun updateOmniReferenceCategory(id: String, category: OmniReferenceCategory) {
        _draft.update { current ->
            current.updateActiveReferences(
                current.activeReferences.map {
                    if (it.id == id) it.copy(category = category) else it
                }
            )
        }
    }

    fun updateOmniReferenceDescription(id: String, description: String) {
        _draft.update { current ->
            current.updateActiveReferences(
                current.activeReferences.map {
                    if (it.id == id) it.copy(description = description.take(140)) else it
                }
            )
        }
    }

    fun moveOmniReference(fromIndex: Int, toIndex: Int) {
        _draft.update { current ->
            val list = current.activeReferences.toMutableList()
            if (fromIndex !in list.indices || toIndex !in list.indices) return@update current
            val moved = list.removeAt(fromIndex)
            list.add(toIndex, moved)
            current.updateActiveReferences(list)
        }
    }

    fun setImageToVideoUri(context: Context, uri: Uri?) {
        if (uri == null) {
            _draft.update { it.copy(imageToVideoFrame = null) }
            _brainTrace.value = null
            return
        }
        val appContext = context.applicationContext
        viewModelScope.launch {
            MediaStorageHelper.inspectImageAsset(appContext, uri)
                .onSuccess { meta ->
                    _draft.update { it.copy(imageToVideoFrame = meta) }
                    _brainTrace.value = null
                    if (_jobState.value is GenerationJobUiState.Failed) {
                        _jobState.value = GenerationJobUiState.Idle
                    }
                }
                .onFailure { err ->
                    _bannerMessage.value = err.localizedMessage ?: "Unsupported image format."
                }
        }
    }

    fun setFirstFrameUri(context: Context, uri: Uri?) {
        if (uri == null) {
            _draft.update { it.copy(firstFrame = null) }
            _brainTrace.value = null
            return
        }
        val appContext = context.applicationContext
        viewModelScope.launch {
            MediaStorageHelper.inspectImageAsset(appContext, uri)
                .onSuccess { meta ->
                    _draft.update { it.copy(firstFrame = meta) }
                    _brainTrace.value = null
                    if (_jobState.value is GenerationJobUiState.Failed) {
                        _jobState.value = GenerationJobUiState.Idle
                    }
                }
                .onFailure { err ->
                    _bannerMessage.value = err.localizedMessage ?: "Unsupported First Frame image."
                }
        }
    }

    fun setLastFrameUri(context: Context, uri: Uri?) {
        if (uri == null) {
            _draft.update { it.copy(lastFrame = null) }
            _brainTrace.value = null
            return
        }
        val appContext = context.applicationContext
        viewModelScope.launch {
            MediaStorageHelper.inspectImageAsset(appContext, uri)
                .onSuccess { meta ->
                    _draft.update { it.copy(lastFrame = meta) }
                    _brainTrace.value = null
                    if (_jobState.value is GenerationJobUiState.Failed) {
                        _jobState.value = GenerationJobUiState.Idle
                    }
                }
                .onFailure { err ->
                    _bannerMessage.value = err.localizedMessage ?: "Unsupported Last Frame image."
                }
        }
    }

    fun setDuration(seconds: Int) {
        _draft.update { current ->
            val spec = VideoModelRegistry.findById(current.modelId)
            if (seconds in spec.supportedDurations) current.copy(durationSec = seconds) else current
        }
    }

    fun setAspectRatio(ratio: AspectRatioOption) {
        _draft.update { current ->
            val spec = VideoModelRegistry.findById(current.modelId)
            if (ratio in spec.supportedAspectRatios) current.copy(aspectRatio = ratio) else current
        }
    }

    fun setResolution(resolution: ResolutionOption) {
        _draft.update { current ->
            val spec = VideoModelRegistry.findById(current.modelId)
            if (resolution in spec.supportedResolutions) current.copy(resolution = resolution) else current
        }
    }

    fun setQualityPreset(preset: QualityPreset) {
        _draft.update { it.copy(qualityPreset = preset) }
    }

    fun setModelId(modelId: String) {
        val spec = VideoModelRegistry.findById(modelId)
        _draft.update { it.coerceToModel(spec.id) }
        viewModelScope.launch {
            settingsStore.savePreferredModelId(spec.id)
        }
    }

    fun saveCustomBackendUrl(url: String) {
        viewModelScope.launch {
            settingsStore.saveCustomBackendUrl(url)
            _bannerMessage.value = if (url.isBlank()) {
                "Cleared private Lufash 1.0 backend URL."
            } else {
                "Saved private Lufash 1.0 backend URL."
            }
        }
    }

    fun saveOrchestratorSettings(
        hybridBrainEnabled: Boolean,
        qualityEvalEnabled: Boolean,
        maxRetryCorrections: Int
    ) {
        viewModelScope.launch {
            settingsStore.saveOrchestratorSettings(
                hybridBrainEnabled = hybridBrainEnabled,
                qualityEvaluationEnabled = qualityEvalEnabled,
                maxRetryCorrections = maxRetryCorrections
            )
        }
    }

    fun clearBanner() {
        _bannerMessage.value = null
    }

    fun clearJobState() {
        _jobState.value = GenerationJobUiState.Idle
    }

    fun loadCreationIntoDraft(creation: VideoCreation) {
        val targetMode = creation.parsedMode
        _draft.value = WorkspaceDraft(
            mode = targetMode,
            title = "${creation.title} (Remix)",
            prompt = creation.prompt,
            modePrompts = mapOf(targetMode to creation.prompt),
            negativePrompt = creation.negativePrompt,
            cameraMotion = creation.cameraMotion,
            cameraAngle = creation.cameraAngle,
            characterMotion = creation.characterMotion,
            environmentStyle = creation.environmentStyle,
            lightingStyle = creation.lightingStyle,
            visualEffects = creation.visualEffects,
            motionInstructions = creation.motionInstructions,
            durationSec = creation.durationSec.toInt(),
            aspectRatio = creation.parsedAspectRatio,
            resolution = creation.parsedResolution,
            qualityPreset = creation.parsedQuality,
            modelId = creation.modelId
        ).coerceToModel(creation.modelId)
        _brainTrace.value = null
        _jobState.value = GenerationJobUiState.Idle
    }

    fun enhancePromptWithAi(context: Context) {
        if (_isEnhancingPrompt.value) return
        val appContext = context.applicationContext
        val snapshot = _draft.value
        viewModelScope.launch {
            _isEnhancingPrompt.value = true
            val result = promptDirectorService.enhancePrompt(appContext, snapshot)
            _isEnhancingPrompt.value = false
            result.onSuccess { enhanced ->
                _draft.update { it.copy(prompt = enhanced.take(2000)) }
                _bannerMessage.value = "Prompt enhanced by AI Director."
            }.onFailure { err ->
                _bannerMessage.value = err.localizedMessage ?: "AI Director enhancement failed."
            }
        }
    }

    fun runHybridBrainPlan(context: Context) {
        if (_isPlanningBrain.value || activeGenerationJob?.isActive == true) return
        val appContext = context.applicationContext
        val snapshot = _draft.value
        viewModelScope.launch {
            _isPlanningBrain.value = true
            try {
                val trace = apiGateway.previewBrainPlan(
                    context = appContext,
                    userId = currentUserId,
                    draft = snapshot,
                    onTraceUpdate = { partial -> _brainTrace.value = partial }
                )
                _brainTrace.value = trace
                _bannerMessage.value = "Hybrid Brain Scene & Camera Plan ready."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Hybrid Brain planning failed", e)
                _bannerMessage.value = e.localizedMessage ?: "Hybrid Brain planning failed."
            } finally {
                _isPlanningBrain.value = false
            }
        }
    }

    fun applyBrainPlanToDraft() {
        val plan = _brainTrace.value?.scenePlan ?: return
        _draft.update { current ->
            current.copy(
                prompt = plan.masterPrompt.take(2000),
                negativePrompt = plan.consolidatedNegativePrompt.ifBlank { current.negativePrompt }.take(1000)
            )
        }
        _bannerMessage.value = "Applied Scene & Camera Plan to Prompt Editor."
    }

    fun generateVideo(context: Context, onReadyToPreview: (String) -> Unit) {
        if (activeGenerationJob?.isActive == true) return
        val appContext = context.applicationContext
        val currentDraft = _draft.value
        val connectedModel = VideoModelRegistry.findById(currentDraft.modelId)

        val validationError = validateGenerationDraft(currentDraft, connectedModel)
        if (validationError != null) {
            _jobState.value = GenerationJobUiState.Failed(validationError)
            return
        }

        val currentSettings = engineSettings.value
        activeGenerationJob = viewModelScope.launch {
            // Prepare & validate the structured request payload for the active mode before submission
            val requestBuilder = GenerationRequestBuilder()
            val preparationResult = runCatching {
                val assets = requestBuilder.encodeAssets(appContext, currentDraft)
                requestBuilder.buildRequest(
                    jobId = "prep_${System.currentTimeMillis()}",
                    draft = currentDraft,
                    assets = assets,
                    scenePlan = _brainTrace.value?.scenePlan,
                    targetModelId = connectedModel.id
                )
            }
            if (preparationResult.isFailure) {
                val errMsg = preparationResult.exceptionOrNull()?.localizedMessage
                    ?: "Failed to prepare uploaded images for generation."
                _jobState.value = GenerationJobUiState.Failed(errMsg)
                return@launch
            }

            // Never fake videos, simulated results, or fake progress if backend is not connected
            if (currentSettings.customBackendUrl.isBlank()) {
                _jobState.value = GenerationJobUiState.Failed(
                    "Video generation is not yet available. ${connectedModel.displayName} generation backend is not connected yet."
                )
                return@launch
            }

            val startTimeMs = System.currentTimeMillis()
            var createdJobId: String? = null
            var timerJob: Job? = null

            try {
                _jobState.value = GenerationJobUiState.Running(
                    jobId = "pending",
                    stageLabel = "Submitting request to ${connectedModel.displayName}...",
                    progressFraction = 0.04f,
                    elapsedSeconds = 0,
                    brainTrace = _brainTrace.value
                )

                timerJob = launch {
                    while (isActive) {
                        val elapsed = ((System.currentTimeMillis() - startTimeMs) / 1000L).toInt()
                        val cur = _jobState.value
                        if (cur is GenerationJobUiState.Running) {
                            _jobState.value = cur.copy(elapsedSeconds = elapsed)
                        }
                        delay(1000L)
                    }
                }

                val outcome = apiGateway.executeGenerationPipeline(
                    context = appContext,
                    userId = currentUserId,
                    draft = currentDraft,
                    settings = engineSettings.value,
                    precomputedTrace = _brainTrace.value,
                    onJobCreated = { jobId -> createdJobId = jobId },
                    onProgress = { jobId, progress ->
                        val elapsed = ((System.currentTimeMillis() - startTimeMs) / 1000L).toInt()
                        _brainTrace.value = progress.trace
                        _jobState.value = GenerationJobUiState.Running(
                            jobId = jobId,
                            stageLabel = progress.stageLabel,
                            progressFraction = progress.progressFraction,
                            elapsedSeconds = elapsed,
                            brainTrace = progress.trace
                        )
                    }
                )

                _brainTrace.value = outcome.finalTrace
                _jobState.value = GenerationJobUiState.Succeeded(
                    creation = outcome.creation,
                    brainTrace = outcome.finalTrace
                )
                onReadyToPreview(outcome.creation.id)
            } catch (e: CancellationException) {
                createdJobId?.let { id ->
                    repository.updateJobProgress(
                        userId = currentUserId,
                        creationId = id,
                        status = CreationStatus.FAILED,
                        errorMessage = "Generation cancelled by user."
                    )
                }
                _jobState.value = GenerationJobUiState.Idle
                throw e
            } catch (e: MissingVideoBackendCredentialsException) {
                createdJobId?.let { id ->
                    repository.updateJobProgress(
                        userId = currentUserId,
                        creationId = id,
                        status = CreationStatus.FAILED,
                        errorMessage = e.message
                    )
                }
                _jobState.value = GenerationJobUiState.Failed(
                    message = e.message ?: "Missing video engine credentials.",
                    jobId = createdJobId,
                    brainTrace = _brainTrace.value
                )
            } catch (e: Exception) {
                Log.e(TAG, "Video generation failed", e)
                val msg = e.localizedMessage ?: "Video generation failed."
                createdJobId?.let { id ->
                    repository.updateJobProgress(
                        userId = currentUserId,
                        creationId = id,
                        status = CreationStatus.FAILED,
                        errorMessage = msg
                    )
                }
                _jobState.value = GenerationJobUiState.Failed(
                    message = msg,
                    jobId = createdJobId,
                    brainTrace = _brainTrace.value
                )
            } finally {
                timerJob?.cancel()
            }
        }
    }

    fun cancelActiveGeneration() {
        activeGenerationJob?.cancel()
        activeGenerationJob = null
    }

    fun toggleSavedInLibrary(creation: VideoCreation) {
        viewModelScope.launch {
            val next = !creation.savedToLibrary
            val res = repository.updateCreationMetadata(
                userId = currentUserId,
                creationId = creation.id,
                savedToLibrary = next
            )
            res.onSuccess {
                _bannerMessage.value = if (next) "Saved to My Creations." else "Removed from pinned creations."
            }.onFailure { err ->
                _bannerMessage.value = err.localizedMessage ?: "Failed to update creation."
            }
        }
    }

    fun renameCreation(creation: VideoCreation, newTitle: String) {
        if (newTitle.isBlank()) return
        viewModelScope.launch {
            repository.updateCreationMetadata(
                userId = currentUserId,
                creationId = creation.id,
                title = newTitle
            ).onFailure { err ->
                _bannerMessage.value = err.localizedMessage ?: "Rename failed."
            }
        }
    }

    fun deleteCreation(creation: VideoCreation) {
        viewModelScope.launch {
            repository.deleteCreation(
                userId = currentUserId,
                creationId = creation.id,
                localFilePath = creation.localFilePath
            ).onSuccess {
                _bannerMessage.value = "Deleted \"${creation.title}\"."
            }.onFailure { err ->
                _bannerMessage.value = err.localizedMessage ?: "Failed to delete project."
            }
        }
    }

    fun downloadCreationToGallery(context: Context, creation: VideoCreation) {
        val path = creation.localFilePath
        if (path.isNullOrBlank()) {
            _bannerMessage.value = "Local video file not found for download."
            return
        }
        val appContext = context.applicationContext
        viewModelScope.launch {
            val res = MediaStorageHelper.exportVideoToGallery(
                context = appContext,
                sourceFile = File(path),
                displayTitle = creation.title
            )
            res.onSuccess {
                _bannerMessage.value = "Saved video to Movies/LufashAI."
            }.onFailure { err ->
                _bannerMessage.value = err.localizedMessage ?: "Download failed."
            }
        }
    }
}
