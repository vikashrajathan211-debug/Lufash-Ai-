package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.VideoModelRegistry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.studioSettingsDataStore by preferencesDataStore(name = "cineforge_settings")

data class StudioEngineSettings(
    val customBackendUrl: String = "",
    val preferredModelId: String = VideoModelRegistry.models.first().id,
    val hybridBrainEnabled: Boolean = true,
    val qualityEvaluationEnabled: Boolean = true,
    val maxRetryCorrections: Int = 1
)

class SettingsStore(private val context: Context) {
    private val keyCustomBackendUrl = stringPreferencesKey("custom_backend_url")
    private val keyPreferredModelId = stringPreferencesKey("preferred_model_id")
    private val keyHybridBrainEnabled = booleanPreferencesKey("hybrid_brain_enabled")
    private val keyQualityEvalEnabled = booleanPreferencesKey("quality_eval_enabled")
    private val keyMaxRetryCorrections = intPreferencesKey("max_retry_corrections")

    val settingsFlow: Flow<StudioEngineSettings> = context.studioSettingsDataStore.data.map { prefs ->
        StudioEngineSettings(
            customBackendUrl = prefs[keyCustomBackendUrl].orEmpty(),
            preferredModelId = VideoModelRegistry.findById(prefs[keyPreferredModelId].orEmpty()).id,
            hybridBrainEnabled = prefs[keyHybridBrainEnabled] ?: true,
            qualityEvaluationEnabled = prefs[keyQualityEvalEnabled] ?: true,
            maxRetryCorrections = (prefs[keyMaxRetryCorrections] ?: 1).coerceIn(0, 2)
        )
    }

    suspend fun saveCustomBackendUrl(url: String) {
        context.studioSettingsDataStore.edit { prefs ->
            prefs[keyCustomBackendUrl] = url.trim()
        }
    }

    suspend fun savePreferredModelId(modelId: String) {
        context.studioSettingsDataStore.edit { prefs ->
            prefs[keyPreferredModelId] = modelId
        }
    }

    suspend fun saveOrchestratorSettings(
        hybridBrainEnabled: Boolean,
        qualityEvaluationEnabled: Boolean,
        maxRetryCorrections: Int
    ) {
        context.studioSettingsDataStore.edit { prefs ->
            prefs[keyHybridBrainEnabled] = hybridBrainEnabled
            prefs[keyQualityEvalEnabled] = qualityEvaluationEnabled
            prefs[keyMaxRetryCorrections] = maxRetryCorrections.coerceIn(0, 2)
        }
    }
}
