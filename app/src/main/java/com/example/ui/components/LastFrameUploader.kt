package com.example.ui.components

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LastPage
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.example.R
import com.example.model.ImageAssetMeta
import com.example.ui.theme.CineCyan

@Composable
fun LastFrameUploader(
    lastFrame: ImageAssetMeta?,
    onSelectFrame: (Uri) -> Unit,
    onRemoveFrame: () -> Unit,
    modifier: Modifier = Modifier
) {
    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) onSelectFrame(uri)
    }

    KeyframeUploaderCard(
        title = stringResource(R.string.upload_last_frame),
        subtitle = "Ending keyframe • defines destination visual state",
        badge = "END FRAME",
        icon = Icons.Rounded.LastPage,
        accent = CineCyan,
        frame = lastFrame,
        pickTestTag = "pick_last_frame_button",
        removeTestTag = "remove_last_frame_button",
        onPick = {
            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        },
        onRemove = onRemoveFrame,
        modifier = modifier
    )
}
