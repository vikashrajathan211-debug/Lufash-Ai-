package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Login
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.CreationStatus
import com.example.model.GenerationMode
import com.example.model.VideoCreation
import com.example.ui.theme.CineAmberGold
import com.example.ui.theme.CineBorder
import com.example.ui.theme.CineCharcoal
import com.example.ui.theme.CineCoral
import com.example.ui.theme.CineCyan
import com.example.ui.theme.CineEmerald
import com.example.ui.theme.CineObsidian
import com.example.ui.theme.CineSlate
import com.example.viewmodel.CreationsUiState

@Composable
fun MyCreationsScreen(
    isGuest: Boolean = false,
    creationsState: CreationsUiState,
    onBack: () -> Unit,
    onCreateNew: () -> Unit,
    onOpenPreview: (String) -> Unit,
    onRemixCreation: (VideoCreation) -> Unit,
    onDownloadCreation: (VideoCreation) -> Unit,
    onDeleteCreation: (VideoCreation) -> Unit,
    onContinueWithGoogle: () -> Unit = {}
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedModeFilter by remember { mutableStateOf<GenerationMode?>(null) }
    var pendingDelete by remember { mutableStateOf<VideoCreation?>(null) }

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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("creations_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = MaterialTheme.colorScheme.onBackground
                        )
                    }
                    Text(
                        text = stringResource(R.string.mode_my_creations),
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    if (isGuest) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Surface(
                            color = CineCyan.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(999.dp),
                            border = BorderStroke(1.dp, CineCyan.copy(alpha = 0.45f))
                        ) {
                            Text(
                                text = "GUEST",
                                style = MaterialTheme.typography.labelSmall,
                                color = CineCyan,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }

                if (isGuest) {
                    Button(
                        onClick = onContinueWithGoogle,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CineAmberGold,
                            contentColor = CineObsidian
                        ),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                        modifier = Modifier.testTag("creations_topbar_signin_button")
                    ) {
                        Icon(Icons.Rounded.Login, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Sign In")
                    }
                } else {
                    Button(
                        onClick = onCreateNew,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CineAmberGold,
                            contentColor = CineObsidian
                        ),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                        modifier = Modifier.testTag("creations_new_button")
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("New Cut")
                    }
                }
            }

            if (isGuest) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .widthIn(max = 920.dp)
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = MaterialTheme.shapes.extraLarge,
                        color = CineCharcoal,
                        border = BorderStroke(1.dp, CineBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.img_empty_vault),
                                contentDescription = "Protected screening room",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(140.dp)
                                    .clip(MaterialTheme.shapes.extraLarge)
                            )
                            Surface(
                                color = CineAmberGold.copy(alpha = 0.16f),
                                shape = RoundedCornerShape(999.dp),
                                border = BorderStroke(1.dp, CineAmberGold.copy(alpha = 0.45f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Lock,
                                        contentDescription = null,
                                        tint = CineAmberGold,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = "ACCOUNT REQUIRED",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = CineAmberGold
                                    )
                                }
                            }
                            Text(
                                text = "Private Screening Room",
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onBackground,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = "Guest mode cannot access saved projects or private account data. Sign in with Google to save generated videos, sync across devices, and manage your library.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Button(
                                onClick = onContinueWithGoogle,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = CineAmberGold,
                                    contentColor = CineObsidian
                                ),
                                shape = MaterialTheme.shapes.medium,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp)
                                    .testTag("creations_guest_signin_button")
                            ) {
                                Icon(Icons.Rounded.Login, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = stringResource(R.string.continue_with_google),
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                                )
                            }
                            OutlinedButton(
                                onClick = onBack,
                                border = BorderStroke(1.dp, CineBorder),
                                shape = MaterialTheme.shapes.medium,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                            ) {
                                Text("Back to Studio", color = MaterialTheme.colorScheme.onSurface)
                            }
                        }
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .widthIn(max = 920.dp)
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search prompts or titles...") },
                    leadingIcon = {
                        Icon(Icons.Rounded.Search, contentDescription = null)
                    },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CineAmberGold,
                        unfocusedBorderColor = CineBorder,
                        focusedContainerColor = CineCharcoal,
                        unfocusedContainerColor = CineCharcoal
                    ),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("creations_search_input")
                )

                Spacer(modifier = Modifier.height(10.dp))

                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        com.example.ui.components.StudioSettingPillChip(
                            label = "All",
                            selected = selectedModeFilter == null,
                            accent = CineAmberGold,
                            onClick = { selectedModeFilter = null }
                        )
                    }
                    items(GenerationMode.entries) { mode ->
                        com.example.ui.components.StudioSettingPillChip(
                            label = mode.shortLabel,
                            selected = selectedModeFilter == mode,
                            accent = CineAmberGold,
                            onClick = {
                                selectedModeFilter = if (selectedModeFilter == mode) null else mode
                            }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                when (creationsState) {
                    CreationsUiState.Loading -> {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = CineAmberGold)
                        }
                    }

                    is CreationsUiState.Error -> {
                        Surface(
                            shape = MaterialTheme.shapes.large,
                            color = CineCoral.copy(alpha = 0.12f),
                            border = BorderStroke(1.dp, CineCoral.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = CineCoral)
                                Text(
                                    text = creationsState.message,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }

                    is CreationsUiState.Success -> {
                        val filtered = remember(creationsState.items, searchQuery, selectedModeFilter) {
                            creationsState.items.filter { item ->
                                val modeOk = selectedModeFilter == null || item.parsedMode == selectedModeFilter
                                val q = searchQuery.trim().lowercase()
                                val queryOk = q.isEmpty() ||
                                    item.title.lowercase().contains(q) ||
                                    item.prompt.lowercase().contains(q)
                                modeOk && queryOk
                            }
                        }

                        if (filtered.isEmpty()) {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.padding(24.dp)
                                ) {
                                    Image(
                                        painter = painterResource(id = R.drawable.img_empty_vault),
                                        contentDescription = "Empty screening room",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(160.dp)
                                            .clip(MaterialTheme.shapes.extraLarge)
                                    )
                                    Spacer(modifier = Modifier.height(18.dp))
                                    Text(
                                        text = stringResource(R.string.empty_creations_title),
                                        style = MaterialTheme.typography.titleLarge,
                                        color = MaterialTheme.colorScheme.onBackground,
                                        textAlign = TextAlign.Center
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = stringResource(R.string.empty_creations_subtitle),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center
                                    )
                                    Spacer(modifier = Modifier.height(18.dp))
                                    Button(
                                        onClick = onCreateNew,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = CineAmberGold,
                                            contentColor = CineObsidian
                                        )
                                    ) {
                                        Text("Start Generating")
                                    }
                                }
                            }
                        } else {
                            LazyColumn(
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                contentPadding = PaddingValues(bottom = 24.dp)
                            ) {
                                items(filtered, key = { it.id }) { creation ->
                                    CreationLibraryCard(
                                        creation = creation,
                                        onPreview = { onOpenPreview(creation.id) },
                                        onRemix = { onRemixCreation(creation) },
                                        onDownload = { onDownloadCreation(creation) },
                                        onDelete = { pendingDelete = creation }
                                    )
                                }
                            }
                        }
                    }
                }
            }
            }
        }
    }

    pendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            containerColor = CineCharcoal,
            title = { Text("Delete Project?") },
            text = {
                Text("Remove \"${target.title}\" and its local video file from My Creations?")
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteCreation(target)
                        pendingDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CineCoral,
                        contentColor = CineObsidian
                    )
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text("Cancel", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        )
    }
}

@Composable
private fun CreationLibraryCard(
    creation: VideoCreation,
    onPreview: () -> Unit,
    onRemix: () -> Unit,
    onDownload: () -> Unit,
    onDelete: () -> Unit
) {
    val status = creation.parsedStatus
    val statusColor = when (status) {
        CreationStatus.COMPLETED -> CineEmerald
        CreationStatus.WAITING, CreationStatus.PROCESSING, CreationStatus.QUEUED -> CineAmberGold
        CreationStatus.FAILED -> CineCoral
    }

    Surface(
        onClick = {
            if (status == CreationStatus.COMPLETED) onPreview() else onRemix()
        },
        shape = MaterialTheme.shapes.large,
        color = CineCharcoal,
        border = BorderStroke(1.dp, CineBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("creation_card_${creation.id}")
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
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = CineSlate,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = creation.parsedMode.shortLabel.uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            color = CineCyan,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    Surface(
                        color = statusColor.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = status.name,
                            style = MaterialTheme.typography.labelSmall,
                            color = statusColor,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    creation.qualityScore?.let { qc ->
                        Surface(
                            color = CineAmberGold.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = "QC $qc%",
                                style = MaterialTheme.typography.labelSmall,
                                color = CineAmberGold,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                            )
                        }
                    }
                }

                Text(
                    text = "${creation.aspectRatio} • ${creation.resolution} • ${creation.durationSec}s",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Text(
                text = creation.title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Text(
                text = creation.prompt,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            if (status == CreationStatus.FAILED && !creation.errorMessage.isNullOrBlank()) {
                Text(
                    text = creation.errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = CineCoral,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (status == CreationStatus.COMPLETED) {
                        Button(
                            onClick = onPreview,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CineAmberGold,
                                contentColor = CineObsidian
                            ),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Preview")
                        }
                    }

                    Surface(
                        onClick = onRemix,
                        shape = RoundedCornerShape(10.dp),
                        color = CineSlate,
                        border = BorderStroke(1.dp, CineBorder)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Remix prompt",
                                tint = CineCyan,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Remix",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                Row {
                    if (status == CreationStatus.COMPLETED && !creation.localFilePath.isNullOrBlank()) {
                        IconButton(
                            onClick = onDownload,
                            modifier = Modifier.testTag("download_creation_${creation.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Download,
                                contentDescription = "Download video",
                                tint = CineAmberGold
                            )
                        }
                    }
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.testTag("delete_creation_${creation.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Delete project",
                            tint = CineCoral
                        )
                    }
                }
            }
        }
    }
}
