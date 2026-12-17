package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.HybridBrainTrace
import com.example.model.PipelineStage
import com.example.model.PipelineStepStatus
import com.example.ui.theme.CineAmberGold
import com.example.ui.theme.CineBorder
import com.example.ui.theme.CineCharcoal
import com.example.ui.theme.CineCoral
import com.example.ui.theme.CineCyan
import com.example.ui.theme.CineEmerald
import com.example.ui.theme.CineObsidian
import com.example.ui.theme.CineSlate
import com.example.ui.theme.CineViolet

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HybridBrainPipelinePanel(
    hybridBrainEnabled: Boolean,
    qualityEvalEnabled: Boolean,
    maxRetries: Int,
    trace: HybridBrainTrace?,
    isPlanning: Boolean,
    isGenerating: Boolean,
    onRunBrainPlan: () -> Unit,
    onApplyPlanToEditor: () -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by rememberSaveable { mutableStateOf(false) }

    Surface(
        shape = MaterialTheme.shapes.large,
        color = CineCharcoal,
        border = BorderStroke(
            1.dp,
            if (trace?.scenePlan != null || isPlanning) CineViolet.copy(alpha = 0.55f) else CineBorder
        ),
        modifier = modifier
            .fillMaxWidth()
            .testTag("hybrid_brain_pipeline_panel")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Hub,
                        contentDescription = null,
                        tint = CineViolet,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = "HYBRID BRAIN ORCHESTRATOR",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = CineViolet
                        )
                        Text(
                            text = buildString {
                                append(if (hybridBrainEnabled) "Prompt + Vision + Memory + Planner" else "Direct Mode")
                                append(" • ")
                                append(if (qualityEvalEnabled) "QC + ${maxRetries}x Retry" else "No Auto QC")
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(
                        onClick = onRunBrainPlan,
                        enabled = !isPlanning && !isGenerating,
                        border = BorderStroke(1.dp, CineViolet.copy(alpha = 0.6f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = CineViolet),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("run_hybrid_brain_plan_button")
                    ) {
                        if (isPlanning) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                color = CineViolet,
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Planning...", style = MaterialTheme.typography.labelMedium)
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text("Plan Shot", style = MaterialTheme.typography.labelMedium)
                        }
                    }

                    if (trace != null) {
                        IconButton(
                            onClick = { expanded = !expanded },
                            modifier = Modifier.testTag("toggle_brain_trace_button")
                        ) {
                            Icon(
                                imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = if (expanded) "Collapse pipeline details" else "Expand pipeline details",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Pipeline Node Flow Badges
            val displayNodes = trace?.nodes ?: defaultPreviewNodes()
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                displayNodes.forEach { node ->
                    val chipColor = when (node.status) {
                        PipelineStepStatus.ACTIVE -> CineAmberGold
                        PipelineStepStatus.PASSED -> CineEmerald
                        PipelineStepStatus.RETRYING -> CineCoral
                        PipelineStepStatus.FAILED -> CineCoral
                        PipelineStepStatus.SKIPPED -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                        PipelineStepStatus.PENDING -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    Surface(
                        color = when (node.status) {
                            PipelineStepStatus.ACTIVE, PipelineStepStatus.PASSED, PipelineStepStatus.RETRYING ->
                                chipColor.copy(alpha = 0.14f)
                            else -> CineObsidian
                        },
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(
                            1.dp,
                            when (node.status) {
                                PipelineStepStatus.ACTIVE, PipelineStepStatus.PASSED, PipelineStepStatus.RETRYING ->
                                    chipColor.copy(alpha = 0.5f)
                                else -> CineBorder
                            }
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (node.status == PipelineStepStatus.ACTIVE) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(10.dp),
                                    color = chipColor,
                                    strokeWidth = 1.5.dp
                                )
                            } else if (node.status == PipelineStepStatus.PASSED) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = chipColor,
                                    modifier = Modifier.size(11.dp)
                                )
                            } else if (node.status == PipelineStepStatus.RETRYING) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = null,
                                    tint = chipColor,
                                    modifier = Modifier.size(11.dp)
                                )
                            }
                            Text(
                                text = node.stage.shortLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = chipColor
                            )
                        }
                    }
                }
            }

            // Highlight Active Plan or Quality Report even when collapsed
            trace?.scenePlan?.let { plan ->
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = CineSlate,
                    border = BorderStroke(1.dp, CineBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Scene & Camera Plan • ${plan.shotList.size} Beats",
                                style = MaterialTheme.typography.labelLarge,
                                color = CineCyan
                            )
                            TextButton(
                                onClick = onApplyPlanToEditor,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                modifier = Modifier.testTag("apply_brain_plan_button")
                            ) {
                                Text("Apply Prompt", color = CineAmberGold)
                            }
                        }
                        Text(
                            text = plan.rationale,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = if (expanded) 4 else 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            trace?.qualityReport?.let { qc ->
                QualityEvaluationBanner(
                    score = qc.score,
                    promptAdherence = qc.promptAdherence,
                    visualConsistency = qc.visualConsistency,
                    motionContinuity = qc.motionContinuity,
                    retryCount = trace.retryCount,
                    summary = qc.technicalSummary
                )
            }

            AnimatedVisibility(visible = expanded && trace != null) {
                trace?.let { t ->
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        t.promptIntel?.let { pi ->
                            TraceSectionCard(
                                title = "Prompt Intelligence",
                                accent = CineAmberGold,
                                body = "Subject: ${pi.subjectFocus} • Mood: ${pi.moodTone} • Pacing: ${pi.pacingCue}"
                            )
                        }
                        t.visionIntel?.takeIf { it.hasVisualInputs }?.let { vi ->
                            TraceSectionCard(
                                title = "Vision Intelligence",
                                accent = CineCyan,
                                body = "${vi.subjectIdentitySummary}\nPalette: ${vi.paletteAndLighting}"
                            )
                        }
                        t.memoryContext?.let { mem ->
                            TraceSectionCard(
                                title = "Memory System (${mem.entriesCount} anchors)",
                                accent = CineViolet,
                                body = if (mem.hasMemories) {
                                    (mem.preferredStyleTags + mem.recurringSubjects)
                                        .distinct()
                                        .take(3)
                                        .joinToString(" • ")
                                } else {
                                    "First studio cut will seed your style and character memory."
                                }
                            )
                        }
                        t.scenePlan?.shotList?.takeIf { it.isNotEmpty() }?.let { shots ->
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = CineObsidian,
                                border = BorderStroke(1.dp, CineBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "SHOT BEAT SHEET",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = CineAmberGold
                                    )
                                    shots.forEach { beat ->
                                        Text(
                                            text = "${beat.timeRange} • ${beat.cameraAngle}, ${beat.cameraMovement}: ${beat.action}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }
                        if (t.routingReason.isNotBlank()) {
                            TraceSectionCard(
                                title = "AI Model Router (${t.routedEngineName})",
                                accent = CineEmerald,
                                body = t.routingReason
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun QualityEvaluationBanner(
    score: Int,
    promptAdherence: Int?,
    visualConsistency: Int?,
    motionContinuity: Int?,
    retryCount: Int,
    summary: String,
    modifier: Modifier = Modifier
) {
    val accent = when {
        score >= 80 -> CineEmerald
        score >= 65 -> CineAmberGold
        else -> CineCoral
    }
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = accent.copy(alpha = 0.10f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Verified,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Quality Evaluation: $score/100",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = accent
                    )
                }
                if (retryCount > 0) {
                    Surface(
                        color = CineAmberGold.copy(alpha = 0.18f),
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Text(
                            text = "$retryCount Auto-Correction",
                            style = MaterialTheme.typography.labelSmall,
                            color = CineAmberGold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            if (promptAdherence != null && visualConsistency != null && motionContinuity != null) {
                Text(
                    text = "Prompt $promptAdherence% • Consistency $visualConsistency% • Motion $motionContinuity%",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (summary.isNotBlank()) {
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
private fun TraceSectionCard(
    title: String,
    accent: Color,
    body: String
) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = CineObsidian,
        border = BorderStroke(1.dp, CineBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Memory,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = accent
                )
            }
            Text(
                text = body,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

private fun defaultPreviewNodes() = PipelineStage.entries.map {
    com.example.model.PipelineNodeStatus(it, PipelineStepStatus.PENDING)
}
