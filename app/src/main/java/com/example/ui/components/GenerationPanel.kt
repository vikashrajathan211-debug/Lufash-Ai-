package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.model.GenerationJobUiState
import com.example.ui.theme.CineAmberGold
import com.example.ui.theme.CineCoral
import com.example.ui.theme.CineObsidian
import com.example.ui.theme.CineSlate

@Composable
fun GenerationPanel(
    jobState: GenerationJobUiState,
    onCancelGeneration: () -> Unit,
    onClearJobState: () -> Unit,
    onOpenEngineSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = jobState is GenerationJobUiState.Running || jobState is GenerationJobUiState.Failed,
        modifier = modifier.fillMaxWidth()
    ) {
        when (jobState) {
            is GenerationJobUiState.Running -> {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = CineSlate,
                    border = BorderStroke(1.dp, CineAmberGold.copy(alpha = 0.6f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = jobState.stageLabel,
                                style = MaterialTheme.typography.titleSmall,
                                color = CineAmberGold,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "${jobState.elapsedSeconds}s",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        LinearProgressIndicator(
                            progress = { jobState.progressFraction },
                            color = CineAmberGold,
                            trackColor = CineObsidian,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            TextButton(onClick = onCancelGeneration) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = null,
                                    tint = CineCoral,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Cancel Render", color = CineCoral)
                            }
                        }
                    }
                }
            }

            is GenerationJobUiState.Failed -> {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = CineCoral.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, CineCoral.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                tint = CineCoral
                            )
                            Text(
                                text = "Generation Error",
                                style = MaterialTheme.typography.titleSmall,
                                color = CineCoral
                            )
                        }
                        Text(
                            text = jobState.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = onOpenEngineSettings) {
                                Text("Engine Settings", color = CineAmberGold)
                            }
                            TextButton(onClick = onClearJobState) {
                                Text("Dismiss", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }

            else -> Unit
        }
    }
}
