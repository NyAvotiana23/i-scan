package com.iscan.core.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickMultipleVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.iscan.core.model.ImageUri

/**
 * Two ways to add faces to a document. It stays open under the gallery, whose answer it receives: keep what opens it
 * in the saved state.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddFaceSheet(
    onScan: () -> Unit,
    onImport: (List<ImageUri>) -> Unit,
    onDismiss: () -> Unit,
) {
    val gallery =
        rememberLauncherForActivityResult(PickMultipleVisualMedia()) { uris ->
            onDismiss()
            if (uris.isNotEmpty()) onImport(uris.map { ImageUri(it.toString()) })
        }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        dragHandle = { SheetHandle() },
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
            Text(
                text = stringResource(R.string.ui_add_face),
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp).semantics { heading() },
                style = MaterialTheme.typography.titleLarge,
            )
            SheetChoice(
                icon = R.drawable.ui_document_scanner,
                title = stringResource(R.string.ui_add_face_scan),
                help = stringResource(R.string.ui_add_face_scan_help),
                onClick = {
                    onDismiss()
                    onScan()
                },
            )
            SheetChoice(
                icon = R.drawable.ui_add_photo_alternate,
                title = stringResource(R.string.ui_add_face_import),
                help = stringResource(R.string.ui_add_face_import_help),
                onClick = { gallery.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) },
            )
        }
    }
}

@Composable
private fun SheetChoice(
    @DrawableRes icon: Int,
    title: String,
    help: String,
    onClick: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClick = onClick)
                .heightIn(min = 72.dp)
                .padding(horizontal = 24.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Column {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            HelpText(help)
        }
    }
}
