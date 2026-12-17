package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.AspectRatioOption
import com.example.model.ResolutionOption
import com.example.model.VideoModelRegistry
import com.example.model.WorkspaceDraft
import com.example.ui.theme.CineAmberGold
import com.example.ui.theme.CineBorder
import com.example.ui.theme.CineCharcoal
import com.example.ui.theme.CineCyan
import com.example.ui.theme.CineEmerald
import com.example.ui.theme.CineObsidian
import com.example.ui.theme.CineSlate

@Composable
fun VideoSettings(
    draft: WorkspaceDraft,
    onDurationChange: (Int) -> Unit,
    onAspectRatioChange: (AspectRatioOption) -> Unit,
    onResolutionChange: (ResolutionOption) -> Unit,
    onModelChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val selectedModel = VideoModelRegistry.findById(draft.modelId)
    var modelDropdownExpanded by remember { mutableStateOf(false) }

    Surface(
        shape = MaterialTheme.shapes.large,
        color = CineCharcoal,
        border = BorderStroke(1.dp, CineBorder),
        modifier = modifier
            .fillMaxWidth()
            .testTag("video_settings_panel")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Duration: 5, 6, 8, 10 seconds
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Duration",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    selectedModel.supportedDurations.forEach { sec ->
                        StudioSettingPillChip(
                            label = "${sec}s",
                            selected = draft.durationSec == sec,
                            accent = CineAmberGold,
                            onClick = { onDurationChange(sec) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("duration_chip_${sec}s")
                        )
                    }
                }
            }

            // 2. Aspect Ratio: 16:9, 9:16, 1:1
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Aspect Ratio",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    selectedModel.supportedAspectRatios.forEach { ratio ->
                        StudioSettingPillChip(
                            label = ratio.wireValue,
                            selected = draft.aspectRatio == ratio,
                            accent = CineCyan,
                            onClick = { onAspectRatioChange(ratio) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("aspect_ratio_chip_${ratio.wireValue}")
                        )
                    }
                }
            }

            // 3. Video Quality: 720p, 1080p
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Video Quality",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    selectedModel.supportedResolutions.forEach { res ->
                        StudioSettingPillChip(
                            label = res.wireValue,
                            selected = draft.resolution == res,
                            accent = CineEmerald,
                            onClick = { onResolutionChange(res) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("resolution_chip_${res.wireValue}")
                        )
                    }
                }
            }

            // 4. Select Model Dropdown (Lufash 1.0)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Select Model",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Box(modifier = Modifier.fillMaxWidth()) {
                    Surface(
                        onClick = { modelDropdownExpanded = true },
                        shape = RoundedCornerShape(12.dp),
                        color = CineObsidian,
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (modelDropdownExpanded) CineAmberGold else CineBorder
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .testTag("select_model_dropdown")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = selectedModel.displayName,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(
                                imageVector = if (modelDropdownExpanded) {
                                    Icons.Rounded.KeyboardArrowUp
                                } else {
                                    Icons.Rounded.KeyboardArrowDown
                                },
                                contentDescription = "Toggle model selector",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    DropdownMenu(
                        expanded = modelDropdownExpanded,
                        onDismissRequest = { modelDropdownExpanded = false },
                        containerColor = CineSlate,
                        modifier = Modifier.testTag("select_model_menu")
                    ) {
                        VideoModelRegistry.models.forEach { model ->
                            val isSelected = model.id == selectedModel.id
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = model.displayName,
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = if (isSelected) CineAmberGold else MaterialTheme.colorScheme.onSurface
                                    )
                                },
                                trailingIcon = if (isSelected) {
                                    {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = "Selected",
                                            tint = CineAmberGold,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                } else {
                                    null
                                },
                                onClick = {
                                    onModelChange(model.id)
                                    modelDropdownExpanded = false
                                },
                                modifier = Modifier.testTag("model_option_${model.id}")
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun StudioSettingPillChip(
    label: String,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(12.dp),
        color = when {
            !enabled -> CineObsidian.copy(alpha = 0.5f)
            selected -> accent.copy(alpha = 0.16f)
            else -> CineSlate
        },
        border = BorderStroke(
            width = 1.dp,
            color = when {
                !enabled -> CineBorder.copy(alpha = 0.4f)
                selected -> accent
                else -> CineBorder
            }
        ),
        modifier = modifier
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 13.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = when {
                    !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                    selected -> accent
                    else -> MaterialTheme.colorScheme.onSurface
                }
            )
        }
    }
}
