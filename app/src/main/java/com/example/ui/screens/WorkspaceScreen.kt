package com.example.ui.screens

import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.AspectRatioOption
import com.example.model.GenerationJobUiState
import com.example.model.GenerationMode
import com.example.model.OmniReferenceCategory
import com.example.model.ResolutionOption
import com.example.model.VideoCreation
import com.example.model.VideoModelRegistry
import com.example.model.WorkspaceDraft
import com.example.ui.components.CinematicPromptEditor
import com.example.ui.components.FirstFrameUploader
import com.example.ui.components.GenerationPanel
import com.example.ui.components.ImageToVideoUploader
import com.example.ui.components.LastFrameUploader
import com.example.ui.components.OmniReferenceUploader
import com.example.ui.components.StudioBottomDock
import com.example.ui.components.VideoPreview
import com.example.ui.components.VideoSettings
import com.example.ui.theme.CineAmberGold
import com.example.ui.theme.CineBorder
import com.example.ui.theme.CineCharcoal
import com.example.ui.theme.CineCoral
import com.example.ui.theme.CineCyan
import com.example.ui.theme.CineElevated
import com.example.ui.theme.CineEmerald
import com.example.ui.theme.CineObsidian
import com.example.ui.theme.CineSlate

@Composable
fun WorkspaceScreen(
    isGuest: Boolean = false,
    userEmail: String? = null,
    userDisplayName: String? = null,
    creationsCount: Int = 0,
    draft: WorkspaceDraft,
    jobState: GenerationJobUiState,
    onSelectMode: (GenerationMode) -> Unit,
    onUpdatePrompt: (String) -> Unit,
    onAddOmniReferences: (List<Uri>, OmniReferenceCategory) -> Unit,
    onReplaceOmniReference: (String, Uri) -> Unit,
    onRemoveOmniReference: (String) -> Unit,
    onUpdateOmniCategory: (String, OmniReferenceCategory) -> Unit,
    onUpdateOmniDescription: (String, String) -> Unit,
    onMoveOmniReference: (Int, Int) -> Unit,
    onSelectImageToVideo: (Uri) -> Unit,
    onRemoveImageToVideo: () -> Unit,
    onSelectFirstFrame: (Uri) -> Unit,
    onRemoveFirstFrame: () -> Unit,
    onSelectLastFrame: (Uri) -> Unit,
    onRemoveLastFrame: () -> Unit,
    onSetDuration: (Int) -> Unit,
    onSetAspectRatio: (AspectRatioOption) -> Unit,
    onSetResolution: (ResolutionOption) -> Unit,
    onSetModelId: (String) -> Unit,
    onGenerateVideo: () -> Unit,
    onCancelGeneration: () -> Unit,
    onClearJobState: () -> Unit,
    onDownloadCreation: (VideoCreation) -> Unit,
    onRegenerateCreation: (VideoCreation) -> Unit,
    onToggleSaveCreation: (VideoCreation) -> Unit,
    onOpenMyCreations: () -> Unit,
    onOpenFullPreview: (String) -> Unit,
    onOpenEngineSettings: () -> Unit,
    onRequestGoogleSignIn: () -> Unit = {},
    onSignOut: () -> Unit = {}
) {
    val connectedModel = VideoModelRegistry.findById(draft.modelId)
    val isGenerating = jobState is GenerationJobUiState.Running
    var showAccountMenu by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CineObsidian)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Minimal Studio Top Bar
            Surface(
                color = CineObsidian,
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(
                        WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
                    )
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(
                        modifier = Modifier
                            .widthIn(max = 960.dp)
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        // Left: Logo + App Name + Guest/Logged-In Badge
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.ic_cineforge_mark),
                                contentDescription = "Lufash AI logo",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(RoundedCornerShape(10.dp))
                            )
                            Text(
                                text = stringResource(R.string.app_name),
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Surface(
                                color = if (isGuest) {
                                    CineCyan.copy(alpha = 0.14f)
                                } else {
                                    CineAmberGold.copy(alpha = 0.14f)
                                },
                                shape = RoundedCornerShape(999.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (isGuest) CineCyan.copy(alpha = 0.45f) else CineAmberGold.copy(alpha = 0.4f)
                                ),
                                modifier = Modifier.testTag(
                                    if (isGuest) "guest_mode_badge" else "logged_in_badge"
                                )
                            ) {
                                Text(
                                    text = if (isGuest) "GUEST" else "PRO",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isGuest) CineCyan else CineAmberGold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }

                        // Right: My Creations, Settings & Profile
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            IconButton(
                                onClick = onOpenMyCreations,
                                modifier = Modifier.testTag("studio_creations_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.VideoLibrary,
                                    contentDescription = if (creationsCount > 0) {
                                        "My Creations ($creationsCount)"
                                    } else {
                                        "My Creations"
                                    },
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            IconButton(
                                onClick = onOpenEngineSettings,
                                modifier = Modifier.testTag("workspace_engine_settings_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Settings,
                                    contentDescription = "Settings",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            Box {
                                val initial = if (isGuest) {
                                    'G'
                                } else {
                                    (userDisplayName?.firstOrNull()
                                        ?: userEmail?.firstOrNull()
                                        ?: 'L').uppercaseChar()
                                }
                                Surface(
                                    onClick = { showAccountMenu = true },
                                    shape = CircleShape,
                                    color = CineElevated,
                                    border = BorderStroke(
                                        1.dp,
                                        if (isGuest) CineCyan.copy(alpha = 0.55f) else CineAmberGold.copy(alpha = 0.45f)
                                    ),
                                    modifier = Modifier.testTag("account_menu_button")
                                ) {
                                    Box(
                                        modifier = Modifier.size(48.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = initial.toString(),
                                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                            color = if (isGuest) CineCyan else CineAmberGold
                                        )
                                    }
                                }

                                DropdownMenu(
                                    expanded = showAccountMenu,
                                    onDismissRequest = { showAccountMenu = false },
                                    containerColor = CineSlate
                                ) {
                                    if (isGuest) {
                                        DropdownMenuItem(
                                            text = {
                                                Column {
                                                    Text(
                                                        text = "Guest Account",
                                                        style = MaterialTheme.typography.titleSmall,
                                                        color = CineCyan
                                                    )
                                                    Text(
                                                        text = "Preview mode only",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            },
                                            onClick = { showAccountMenu = false }
                                        )
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = stringResource(R.string.continue_with_google),
                                                    color = CineAmberGold
                                                )
                                            },
                                            onClick = {
                                                showAccountMenu = false
                                                onRequestGoogleSignIn()
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Exit Guest Mode", color = CineCoral) },
                                            leadingIcon = {
                                                Icon(
                                                    Icons.AutoMirrored.Rounded.Logout,
                                                    contentDescription = null,
                                                    tint = CineCoral
                                                )
                                            },
                                            onClick = {
                                                showAccountMenu = false
                                                onSignOut()
                                            }
                                        )
                                    } else {
                                        DropdownMenuItem(
                                            text = {
                                                Column {
                                                    Text(
                                                        text = userDisplayName?.takeIf { it.isNotBlank() } ?: "Google Account",
                                                        style = MaterialTheme.typography.titleSmall,
                                                        color = MaterialTheme.colorScheme.onSurface
                                                    )
                                                    if (!userEmail.isNullOrBlank()) {
                                                        Text(
                                                            text = userEmail,
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                    }
                                                }
                                            },
                                            onClick = { showAccountMenu = false }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("My Creations") },
                                            leadingIcon = {
                                                Icon(Icons.Rounded.VideoLibrary, contentDescription = null)
                                            },
                                            onClick = {
                                                showAccountMenu = false
                                                onOpenMyCreations()
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Settings") },
                                            leadingIcon = {
                                                Icon(Icons.Rounded.Settings, contentDescription = null)
                                            },
                                            onClick = {
                                                showAccountMenu = false
                                                onOpenEngineSettings()
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.sign_out), color = CineCoral) },
                                            leadingIcon = {
                                                Icon(
                                                    Icons.AutoMirrored.Rounded.Logout,
                                                    contentDescription = null,
                                                    tint = CineCoral
                                                )
                                            },
                                            onClick = {
                                                showAccountMenu = false
                                                onSignOut()
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                    HorizontalDivider(thickness = 1.dp, color = CineBorder)
                }
            }

            // Minimal Generation Workspace: Mode Uploaders (only when required) -> 3 Settings -> Prompt
            Column(
                modifier = Modifier
                    .weight(1f)
                    .widthIn(max = 960.dp)
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Mode-Required Image / Reference Upload Controls
                AnimatedVisibility(
                    visible = draft.mode == GenerationMode.REFERENCE_TO_VIDEO ||
                        draft.mode == GenerationMode.CHARACTER_REFERENCE,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    OmniReferenceUploader(
                        references = draft.activeReferences,
                        maxReferences = connectedModel.maxOmniReferences,
                        supportsOmniReference = connectedModel.supportsOmniReference,
                        characterFocused = draft.mode == GenerationMode.CHARACTER_REFERENCE,
                        onAddReferences = onAddOmniReferences,
                        onReplaceReference = onReplaceOmniReference,
                        onRemoveReference = onRemoveOmniReference,
                        onUpdateCategory = onUpdateOmniCategory,
                        onUpdateDescription = onUpdateOmniDescription,
                        onMoveReference = onMoveOmniReference
                    )
                }

                AnimatedVisibility(
                    visible = draft.mode == GenerationMode.IMAGE_TO_VIDEO,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    ImageToVideoUploader(
                        image = draft.imageToVideoFrame,
                        onSelectImage = onSelectImageToVideo,
                        onRemoveImage = onRemoveImageToVideo
                    )
                }

                AnimatedVisibility(
                    visible = draft.mode == GenerationMode.FIRST_LAST_FRAME,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                        val isWide = maxWidth >= 680.dp
                        if (isWide) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                FirstFrameUploader(
                                    firstFrame = draft.firstFrame,
                                    onSelectFrame = onSelectFirstFrame,
                                    onRemoveFrame = onRemoveFirstFrame,
                                    modifier = Modifier.weight(1f)
                                )
                                LastFrameUploader(
                                    lastFrame = draft.lastFrame,
                                    onSelectFrame = onSelectLastFrame,
                                    onRemoveFrame = onRemoveLastFrame,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        } else {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                FirstFrameUploader(
                                    firstFrame = draft.firstFrame,
                                    onSelectFrame = onSelectFirstFrame,
                                    onRemoveFrame = onRemoveFirstFrame
                                )
                                LastFrameUploader(
                                    lastFrame = draft.lastFrame,
                                    onSelectFrame = onSelectLastFrame,
                                    onRemoveFrame = onRemoveLastFrame
                                )
                            }
                        }
                    }
                }

                // Settings: Duration (5, 6, 8, 10s), Aspect Ratio (16:9, 9:16, 1:1), Video Quality (720p, 1080p) & Select Model (Lufash 1.0)
                VideoSettings(
                    draft = draft,
                    onDurationChange = onSetDuration,
                    onAspectRatioChange = onSetAspectRatio,
                    onResolutionChange = onSetResolution,
                    onModelChange = onSetModelId
                )

                // ONLY Prompt Input Box after the three settings
                CinematicPromptEditor(
                    draft = draft,
                    onUpdatePrompt = onUpdatePrompt
                )

                // Live Generation Progress / Error Feedback (only shown during or after a run)
                GenerationPanel(
                    jobState = jobState,
                    onCancelGeneration = onCancelGeneration,
                    onClearJobState = onClearJobState,
                    onOpenEngineSettings = onOpenEngineSettings
                )

                // Inline Generated Video Preview (only shown when a video is ready)
                AnimatedVisibility(visible = jobState is GenerationJobUiState.Succeeded) {
                    val succeeded = jobState as? GenerationJobUiState.Succeeded
                    if (succeeded != null) {
                        Surface(
                            shape = MaterialTheme.shapes.large,
                            color = CineCharcoal,
                            border = BorderStroke(1.dp, CineEmerald.copy(alpha = 0.5f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("workspace_inline_video_preview")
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
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "VIDEO READY",
                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                            color = CineEmerald
                                        )
                                        Text(
                                            text = succeeded.creation.title,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                    Surface(
                                        onClick = { onOpenFullPreview(succeeded.creation.id) },
                                        shape = RoundedCornerShape(10.dp),
                                        color = CineObsidian,
                                        border = BorderStroke(1.dp, CineBorder)
                                    ) {
                                        Text(
                                            text = "Fullscreen",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = CineAmberGold,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                        )
                                    }
                                }

                                VideoPreview(
                                    creation = succeeded.creation,
                                    onDownload = onDownloadCreation,
                                    onRegenerate = onRegenerateCreation,
                                    onToggleSave = onToggleSaveCreation,
                                    autoPlay = true
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))
            }

            // Generate Video CTA + Bottom Mode Selector
            StudioBottomDock(
                selectedMode = draft.mode,
                isGenerating = isGenerating,
                onSelectMode = onSelectMode,
                onGenerate = onGenerateVideo
            )
        }
    }
}
