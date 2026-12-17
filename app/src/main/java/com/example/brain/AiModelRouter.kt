package com.example.brain

import com.example.data.StudioEngineSettings
import com.example.engine.ModularVideoEngineRouter
import com.example.engine.StructuredVideoGenerationRequest
import com.example.engine.VideoGenerationEngine
import com.example.model.VideoModelRegistry

data class ModelRoutingDecision(
    val effectiveModelId: String,
    val engine: VideoGenerationEngine,
    val engineName: String,
    val routingReason: String
)

class AiModelRouter(
    private val engineRouter: ModularVideoEngineRouter
) {
    fun route(
        request: StructuredVideoGenerationRequest,
        settings: StudioEngineSettings,
        retryAttempt: Int,
        recommendedModelId: String? = null
    ): ModelRoutingDecision {
        val customUrl = settings.customBackendUrl.trim()
        val spec = VideoModelRegistry.findById(request.modelId)
        val engine = engineRouter.resolveEngine(settings, spec.id)

        val reason = when {
            customUrl.isNotEmpty() && retryAttempt > 0 ->
                "Retrying ${spec.displayName} on private backend (attempt ${retryAttempt + 1})."
            customUrl.isNotEmpty() ->
                "Routed to ${spec.displayName} via ${engine.engineName} (${request.durationSeconds}s ${request.resolution.wireValue})."
            else ->
                "${spec.displayName} selected; private backend connection required in Settings."
        }

        return ModelRoutingDecision(
            effectiveModelId = spec.id,
            engine = engine,
            engineName = engine.engineName,
            routingReason = reason
        )
    }
}
