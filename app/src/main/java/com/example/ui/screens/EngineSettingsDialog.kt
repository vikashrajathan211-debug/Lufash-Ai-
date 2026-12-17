package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.StudioEngineSettings
import com.example.model.VideoModelRegistry
import com.example.ui.components.StudioSettingPillChip
import com.example.ui.theme.CineAmberGold
import com.example.ui.theme.CineBorder
import com.example.ui.theme.CineCharcoal
import com.example.ui.theme.CineCoral
import com.example.ui.theme.CineCyan
import com.example.ui.theme.CineEmerald
import com.example.ui.theme.CineObsidian
import com.example.ui.theme.CineSlate
import com.example.ui.theme.CineViolet

@Composable
fun EngineSettingsDialog(
    settings: StudioEngineSettings,
    onSaveBackendUrl: (String) -> Unit,
    onSelectDefaultModel: (String) -> Unit,
    onSaveOrchestratorSettings: (Boolean, Boolean, Int) -> Unit = { _, _, _ -> },
    onDismiss: () -> Unit
) {
    var backendUrlInput by remember(settings.customBackendUrl) {
        mutableStateOf(settings.customBackendUrl)
    }
    var hybridBrainEnabled by remember(settings.hybridBrainEnabled) {
        mutableStateOf(settings.hybridBrainEnabled)
    }
    var qualityEvalEnabled by remember(settings.qualityEvaluationEnabled) {
        mutableStateOf(settings.qualityEvaluationEnabled)
    }
    var maxRetries by remember(settings.maxRetryCorrections) {
        mutableIntStateOf(settings.maxRetryCorrections.coerceIn(0, 2))
    }

    val isPrivateBackendConnected = settings.customBackendUrl.isNotBlank()

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CineCharcoal,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        title = {
            Text(
                text = stringResource(R.string.engine_settings_title),
                style = MaterialTheme.typography.headlineSmall
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = CineSlate,
                    border = BorderStroke(1.dp, CineBorder)
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = if (isPrivateBackendConnected) {
                                Icons.Rounded.CloudDone
                            } else {
                                Icons.Rounded.CloudOff
                            },
                            contentDescription = null,
                            tint = if (isPrivateBackendConnected) CineEmerald else CineAmberGold
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isPrivateBackendConnected) {
                                    "Lufash 1.0 Backend Connected"
                                } else {
                                    "Private Backend Not Connected"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (isPrivateBackendConnected) {
                                    "Routing Lufash 1.0 generation requests to ${settings.customBackendUrl}"
                                } else {
                                    "Enter your private Lufash 1.0 HTTPS backend endpoint below to enable video generation."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // Hybrid Brain Orchestrator Controls
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = CineSlate,
                    border = BorderStroke(1.dp, CineViolet.copy(alpha = 0.4f))
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "HYBRID BRAIN ORCHESTRATOR",
                            style = MaterialTheme.typography.labelSmall,
                            color = CineViolet
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Multi-Agent Scene Planning",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Runs Prompt, Vision & Memory agents before rendering",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = hybridBrainEnabled,
                                onCheckedChange = { hybridBrainEnabled = it },
                                colors = SwitchDefaults.colors(checkedTrackColor = CineViolet)
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Quality Evaluation & Retry",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Audits output frames and applies limited correction retry",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = qualityEvalEnabled,
                                onCheckedChange = { qualityEvalEnabled = it },
                                colors = SwitchDefaults.colors(checkedTrackColor = CineEmerald)
                            )
                        }

                        if (qualityEvalEnabled) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = "Limited Retry Cap",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    listOf(0, 1, 2).forEach { cap ->
                                        StudioSettingPillChip(
                                            label = if (cap == 0) "No Retry" else "${cap}x Retry",
                                            selected = maxRetries == cap,
                                            accent = CineAmberGold,
                                            onClick = { maxRetries = cap },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Text(
                    text = "PRIVATE AI MODEL",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    VideoModelRegistry.models.forEach { model ->
                        val selected = model.id == settings.preferredModelId
                        Surface(
                            onClick = { onSelectDefaultModel(model.id) },
                            shape = MaterialTheme.shapes.small,
                            color = if (selected) CineAmberGold.copy(alpha = 0.14f) else CineSlate,
                            border = BorderStroke(
                                1.dp,
                                if (selected) CineAmberGold else CineBorder
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = model.displayName,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "${model.providerLabel} • ${model.supportedResolutions.joinToString("/") { it.wireValue }}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (selected) {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = "Selected",
                                        tint = CineAmberGold
                                    )
                                }
                            }
                        }
                    }
                }

                Text(
                    text = "PRIVATE LUFASH 1.0 BACKEND URL (HTTPS)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = backendUrlInput,
                    onValueChange = { backendUrlInput = it },
                    placeholder = {
                        Text(
                            text = "https://lufash-engine.your-domain.com",
                            style = MaterialTheme.typography.bodySmall
                        )
                    },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CineCyan,
                        unfocusedBorderColor = CineBorder,
                        focusedContainerColor = CineObsidian,
                        unfocusedContainerColor = CineObsidian
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("custom_backend_url_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSaveBackendUrl(backendUrlInput)
                    onSaveOrchestratorSettings(hybridBrainEnabled, qualityEvalEnabled, maxRetries)
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = CineAmberGold,
                    contentColor = CineObsidian
                ),
                modifier = Modifier.testTag("save_engine_settings_button")
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            Row {
                if (backendUrlInput.isNotBlank()) {
                    TextButton(onClick = {
                        backendUrlInput = ""
                        onSaveBackendUrl("")
                        onSaveOrchestratorSettings(hybridBrainEnabled, qualityEvalEnabled, maxRetries)
                        onDismiss()
                    }) {
                        Text("Disconnect", color = CineCoral)
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                }
                TextButton(onClick = onDismiss) {
                    Text("Close", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    )
}
