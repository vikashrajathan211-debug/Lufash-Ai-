package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.VideoCreation
import com.example.model.VideoModelRegistry
import com.example.ui.components.VideoPreview
import com.example.ui.theme.CineAmberGold
import com.example.ui.theme.CineBorder
import com.example.ui.theme.CineCharcoal
import com.example.ui.theme.CineCoral
import com.example.ui.theme.CineObsidian
import com.example.ui.theme.CineSlate

@Composable
fun VideoPreviewScreen(
    creation: VideoCreation?,
    onBack: () -> Unit,
    onGenerateAgain: (VideoCreation) -> Unit,
    onToggleSave: (VideoCreation) -> Unit,
    onDownload: (VideoCreation) -> Unit
) {
    var requestFullscreen by remember { mutableStateOf(false) }

    if (creation == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(CineObsidian)
                .windowInsetsPadding(WindowInsets.safeDrawing),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "Video not found",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Spacer(modifier = Modifier.height(12.dp))
                Button(onClick = onBack) { Text("Back to Library") }
            }
        }
        return
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CineObsidian)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top Bar
            Row(
                modifier = Modifier
                    .widthIn(max = 920.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("preview_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = MaterialTheme.colorScheme.onBackground
                        )
                    }
                    Column {
                        Text(
                            text = creation.title,
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1
                        )
                        Text(
                            text = "${creation.parsedMode.displayTitle} • ${creation.aspectRatio} • ${creation.resolution}",
                            style = MaterialTheme.typography.labelSmall,
                            color = CineAmberGold
                        )
                    }
                }

                IconButton(
                    onClick = { requestFullscreen = true },
                    modifier = Modifier.testTag("preview_fullscreen_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Fullscreen,
                        contentDescription = stringResource(R.string.fullscreen_preview),
                        tint = MaterialTheme.colorScheme.onBackground
                    )
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .widthIn(max = 920.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                VideoPreview(
                    creation = creation,
                    onDownload = onDownload,
                    onRegenerate = onGenerateAgain,
                    onToggleSave = onToggleSave,
                    externalFullscreenRequest = requestFullscreen,
                    onFullscreenConsumed = { requestFullscreen = false }
                )

                // Technical Spec Sheet
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = CineCharcoal,
                    border = BorderStroke(1.dp, CineBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "SCENE DETAILS",
                            style = MaterialTheme.typography.labelMedium,
                            color = CineAmberGold
                        )
                        Text(
                            text = creation.prompt,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (creation.negativePrompt.isNotBlank()) {
                            Text(
                                text = "Negative: ${creation.negativePrompt}",
                                style = MaterialTheme.typography.bodySmall,
                                color = CineCoral
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SpecBadge(VideoModelRegistry.findById(creation.modelId).displayName)
                            SpecBadge("${creation.durationSec}s")
                            SpecBadge(creation.parsedQuality.label)
                            if (creation.referenceCount > 0) {
                                SpecBadge("${creation.referenceCount} Refs")
                            }
                        }
                        val directives = listOfNotNull(
                            creation.cameraMotion.takeIf { it.isNotBlank() },
                            creation.cameraAngle.takeIf { it.isNotBlank() },
                            creation.characterMotion.takeIf { it.isNotBlank() },
                            creation.environmentStyle.takeIf { it.isNotBlank() },
                            creation.lightingStyle.takeIf { it.isNotBlank() },
                            creation.visualEffects.takeIf { it.isNotBlank() },
                            creation.motionInstructions.takeIf { it.isNotBlank() }
                        )
                        if (directives.isNotEmpty()) {
                            Text(
                                text = directives.joinToString(" • "),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun SpecBadge(text: String) {
    Surface(
        color = CineSlate,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, CineBorder)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
        )
    }
}
