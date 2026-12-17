package com.example.ui.components

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material.icons.rounded.Landscape
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.model.OmniReferenceCategory
import com.example.model.OmniReferenceItem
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
fun OmniReferenceUploader(
    references: List<OmniReferenceItem>,
    maxReferences: Int,
    supportsOmniReference: Boolean,
    characterFocused: Boolean = false,
    onAddReferences: (List<Uri>, OmniReferenceCategory) -> Unit,
    onReplaceReference: (String, Uri) -> Unit,
    onRemoveReference: (String) -> Unit,
    onUpdateCategory: (String, OmniReferenceCategory) -> Unit,
    onUpdateDescription: (String, String) -> Unit,
    onMoveReference: (Int, Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var pendingAddCategory by remember(characterFocused) { mutableStateOf(OmniReferenceCategory.CHARACTER) }
    var replaceTargetId by remember { mutableStateOf<String?>(null) }

    val multiPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(6)
    ) { uris ->
        if (uris.isNotEmpty()) {
            onAddReferences(uris, pendingAddCategory)
        }
    }

    val singleReplacePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        val targetId = replaceTargetId
        if (uri != null && targetId != null) {
            onReplaceReference(targetId, uri)
        }
        replaceTargetId = null
    }

    Surface(
        shape = MaterialTheme.shapes.large,
        color = CineCharcoal,
        border = BorderStroke(1.dp, CineBorder),
        modifier = modifier
            .fillMaxWidth()
            .testTag("omni_reference_uploader")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(CineViolet.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Layers,
                            contentDescription = null,
                            tint = CineViolet,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column {
                        Text(
                            text = if (characterFocused) "CHARACTER REFERENCE LOCK" else "OMNI REFERENCE SYSTEM",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (characterFocused) {
                                "Maintain consistent facial identity, wardrobe & silhouette across shots"
                            } else {
                                "Lock characters, props & environments in ordered sequence"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Surface(
                    color = CineViolet.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.dp, CineViolet.copy(alpha = 0.45f))
                ) {
                    Text(
                        text = if (supportsOmniReference) {
                            "${references.size}/$maxReferences"
                        } else {
                            "UNSUPPORTED"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (supportsOmniReference) CineViolet else CineCoral,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            if (!supportsOmniReference) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = CineCoral.copy(alpha = 0.10f),
                    border = BorderStroke(1.dp, CineCoral.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Selected model does not support multi-image Omni References.",
                        style = MaterialTheme.typography.bodySmall,
                        color = CineCoral,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            } else {
                // Quick-add Category Buttons
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (characterFocused) {
                        item {
                            OmniCategoryAddChip(
                                label = "+ Add Character Images",
                                icon = Icons.Rounded.Face,
                                accent = CineCyan,
                                enabled = references.size < maxReferences,
                                testTag = "omni_add_character_button",
                                onClick = {
                                    pendingAddCategory = OmniReferenceCategory.CHARACTER
                                    multiPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                }
                            )
                        }
                    } else {
                        item {
                            OmniCategoryAddChip(
                                label = "+ Character",
                                icon = Icons.Rounded.Face,
                                accent = CineCyan,
                                enabled = references.size < maxReferences,
                                testTag = "omni_add_character_button",
                                onClick = {
                                    pendingAddCategory = OmniReferenceCategory.CHARACTER
                                    multiPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                }
                            )
                        }
                        item {
                            OmniCategoryAddChip(
                                label = "+ Object / Prop",
                                icon = Icons.Rounded.Category,
                                accent = CineAmberGold,
                                enabled = references.size < maxReferences,
                                testTag = "omni_add_prop_button",
                                onClick = {
                                    pendingAddCategory = OmniReferenceCategory.OBJECT_PROP
                                    multiPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                }
                            )
                        }
                        item {
                            OmniCategoryAddChip(
                                label = "+ Environment",
                                icon = Icons.Rounded.Landscape,
                                accent = CineEmerald,
                                enabled = references.size < maxReferences,
                                testTag = "omni_add_environment_button",
                                onClick = {
                                    pendingAddCategory = OmniReferenceCategory.ENVIRONMENT
                                    multiPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                }
                            )
                        }
                        item {
                            OmniCategoryAddChip(
                                label = "+ Style",
                                icon = Icons.Rounded.Palette,
                                accent = CineViolet,
                                enabled = references.size < maxReferences,
                                testTag = "omni_add_style_button",
                                onClick = {
                                    pendingAddCategory = OmniReferenceCategory.STYLE
                                    multiPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                }
                            )
                        }
                    }
                }

                // Empty Dropzone or Ordered Reference Cards
                AnimatedVisibility(
                    visible = references.isEmpty(),
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    Surface(
                        onClick = {
                            pendingAddCategory = OmniReferenceCategory.CHARACTER
                            multiPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        shape = MaterialTheme.shapes.medium,
                        color = CineObsidian,
                        border = BorderStroke(1.dp, CineViolet.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(126.dp)
                            .testTag("omni_empty_upload_button")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AddPhotoAlternate,
                                contentDescription = if (characterFocused) {
                                    "Upload Character Reference images"
                                } else {
                                    "Upload Omni Reference images"
                                },
                                tint = CineViolet,
                                modifier = Modifier.size(30.dp)
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = if (characterFocused) {
                                    "Add multiple character reference images"
                                } else {
                                    "Add multiple Character, Prop & Environment references"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Supports PNG, JPG, WEBP • Ordered @Ref1..@$maxReferences",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                if (references.isNotEmpty()) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        contentPadding = PaddingValues(vertical = 2.dp)
                    ) {
                        itemsIndexed(
                            items = references,
                            key = { _, item -> item.id }
                        ) { index, item ->
                            OmniReferenceCard(
                                index = index,
                                totalCount = references.size,
                                item = item,
                                onReplace = {
                                    replaceTargetId = item.id
                                    singleReplacePicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                onRemove = { onRemoveReference(item.id) },
                                onCategoryChange = { nextCat -> onUpdateCategory(item.id, nextCat) },
                                onDescriptionChange = { desc -> onUpdateDescription(item.id, desc) },
                                onMoveLeft = { if (index > 0) onMoveReference(index, index - 1) },
                                onMoveRight = { if (index < references.lastIndex) onMoveReference(index, index + 1) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OmniCategoryAddChip(
    label: String,
    icon: ImageVector,
    accent: Color,
    enabled: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(10.dp),
        color = if (enabled) accent.copy(alpha = 0.13f) else CineObsidian.copy(alpha = 0.5f),
        border = BorderStroke(
            width = 1.dp,
            color = if (enabled) accent.copy(alpha = 0.55f) else CineBorder.copy(alpha = 0.4f)
        ),
        modifier = Modifier.testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (enabled) accent else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (enabled) accent else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
            )
        }
    }
}

@Composable
private fun OmniReferenceCard(
    index: Int,
    totalCount: Int,
    item: OmniReferenceItem,
    onReplace: () -> Unit,
    onRemove: () -> Unit,
    onCategoryChange: (OmniReferenceCategory) -> Unit,
    onDescriptionChange: (String) -> Unit,
    onMoveLeft: () -> Unit,
    onMoveRight: () -> Unit
) {
    val categoryAccent = when (item.category) {
        OmniReferenceCategory.CHARACTER -> CineCyan
        OmniReferenceCategory.OBJECT_PROP -> CineAmberGold
        OmniReferenceCategory.ENVIRONMENT -> CineEmerald
        OmniReferenceCategory.STYLE -> CineViolet
    }

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = CineSlate,
        border = BorderStroke(1.dp, CineBorder),
        modifier = Modifier
            .width(220.dp)
            .testTag("omni_ref_card_$index")
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Thumbnail with order tag & actions
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(144.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(CineObsidian)
            ) {
                AsyncImage(
                    model = item.uri,
                    contentDescription = "Omni reference ${index + 1}",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )

                // Order & Format Badges
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Surface(
                        color = CineObsidian.copy(alpha = 0.85f),
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, categoryAccent.copy(alpha = 0.6f))
                    ) {
                        Text(
                            text = "@Ref${index + 1}",
                            style = MaterialTheme.typography.labelSmall,
                            color = categoryAccent,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    Surface(
                        color = CineObsidian.copy(alpha = 0.82f),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = buildString {
                                append(item.formatLabel)
                                if (item.dimensionsLabel.isNotBlank()) {
                                    append(" • ")
                                    append(item.dimensionsLabel)
                                }
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }

                // Replace & Remove actions (48dp touch targets)
                Row(
                    modifier = Modifier.align(Alignment.BottomEnd),
                    horizontalArrangement = Arrangement.spacedBy(0.dp)
                ) {
                    IconButton(
                        onClick = onReplace,
                        modifier = Modifier.testTag("replace_reference_$index")
                    ) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(CineObsidian.copy(alpha = 0.88f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Replace reference ${index + 1}",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    IconButton(
                        onClick = onRemove,
                        modifier = Modifier.testTag("remove_reference_$index")
                    ) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(CineObsidian.copy(alpha = 0.88f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Remove reference ${index + 1}",
                                tint = CineCoral,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            // Category Switcher & Order Controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Surface(
                    onClick = {
                        val entries = OmniReferenceCategory.entries
                        val next = entries[(entries.indexOf(item.category) + 1) % entries.size]
                        onCategoryChange(next)
                    },
                    shape = RoundedCornerShape(8.dp),
                    color = categoryAccent.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, categoryAccent.copy(alpha = 0.45f)),
                    modifier = Modifier.testTag("cycle_ref_category_$index")
                ) {
                    Text(
                        text = item.category.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = categoryAccent,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onMoveLeft,
                        enabled = index > 0,
                        modifier = Modifier.testTag("move_ref_left_$index")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Move reference earlier",
                            tint = if (index > 0) MaterialTheme.colorScheme.onSurface else CineBorder,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    IconButton(
                        onClick = onMoveRight,
                        enabled = index < totalCount - 1,
                        modifier = Modifier.testTag("move_ref_right_$index")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                            contentDescription = "Move reference later",
                            tint = if (index < totalCount - 1) MaterialTheme.colorScheme.onSurface else CineBorder,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            // Optional Reference Description
            OutlinedTextField(
                value = item.description,
                onValueChange = onDescriptionChange,
                placeholder = {
                    Text(
                        text = "Optional description (e.g. jacket, sword)",
                        style = MaterialTheme.typography.bodySmall
                    )
                },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodySmall,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = categoryAccent,
                    unfocusedBorderColor = CineBorder,
                    focusedContainerColor = CineObsidian,
                    unfocusedContainerColor = CineObsidian
                ),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("omni_ref_description_$index")
            )
        }
    }
}
