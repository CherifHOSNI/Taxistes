package tn.taxistes.android.ui.report

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import tn.taxistes.android.R
import tn.taxistes.android.ui.common.SectionCard
import tn.taxistes.android.ui.theme.Tokens

/** Last step: up to three photos, videos or PDFs, never public (Phase 14). */
@Composable
fun EvidencePicker(ui: ReportUi, vm: ReportViewModel) {
    val left = (EvidenceLimits.MAX_FILES - ui.attachments.size).coerceAtLeast(1)
    val media = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(maxOf(2, left))) { uris ->
        vm.addAttachments(uris)
    }
    val singleMedia = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let { vm.addAttachments(listOf(it)) }
    }
    val pdf = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { vm.addAttachments(listOf(it)) }
    }
    val context = androidx.compose.ui.platform.LocalContext.current
    val request = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
    val pickMedia = { if (left >= 2) media.launch(request) else singleMedia.launch(request) }
    // the GPS position in photos is part of the evidence: Android hides it without this permission
    val mediaLocation = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { pickMedia() }
    val needsLocationPermission = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q &&
        androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.ACCESS_MEDIA_LOCATION) !=
        android.content.pm.PackageManager.PERMISSION_GRANTED
    SectionCard {
        Text(stringResource(R.string.evidence_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.evidence_hint), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        ui.attachments.forEach { a -> AttachmentRow(a, onRemove = { vm.removeAttachment(a.id) }) }
        if (ui.canAttachMore) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    if (needsLocationPermission) mediaLocation.launch(android.Manifest.permission.ACCESS_MEDIA_LOCATION) else pickMedia()
                }) {
                    Icon(Icons.Default.Image, null, Modifier.size(18.dp))
                    Text(" " + stringResource(R.string.evidence_add_media))
                }
                OutlinedButton(onClick = { pdf.launch(arrayOf("application/pdf")) }) {
                    Icon(Icons.Default.AttachFile, null, Modifier.size(18.dp))
                    Text(" " + stringResource(R.string.evidence_add_pdf))
                }
            }
        }
    }
}

@Composable
private fun AttachmentRow(a: Attachment, onRemove: (() -> Unit)?) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(when (a.kind) {
            EvidenceKind.PHOTO -> Icons.Default.Image
            EvidenceKind.VIDEO -> Icons.Default.Movie
            EvidenceKind.DOCUMENT -> Icons.Default.Description
        }, null)
        Column(Modifier.weight(1f)) {
            Text(a.name, maxLines = 1, style = MaterialTheme.typography.bodyMedium)
            val problem = when {
                a.tooLong -> stringResource(R.string.evidence_too_long, (EvidenceLimits.MAX_VIDEO_MS / 1000).toInt())
                a.tooLarge -> stringResource(R.string.evidence_too_large, (EvidenceLimits.MAX_DOCUMENT_BYTES / (1024 * 1024)).toInt())
                a.state == Attachment.State.FAILED -> a.error ?: stringResource(R.string.evidence_failed)
                else -> null
            }
            problem?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        }
        when (a.state) {
            Attachment.State.PREPARING, Attachment.State.UPLOADING -> CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            Attachment.State.SENT -> Icon(Icons.Default.CheckCircle, stringResource(R.string.evidence_sent), tint = Tokens.Success)
            Attachment.State.FAILED -> Icon(Icons.Default.ErrorOutline, null, tint = MaterialTheme.colorScheme.error)
            Attachment.State.WAITING -> onRemove?.let {
                IconButton(onClick = it) { Icon(Icons.Default.Close, stringResource(R.string.evidence_remove, a.name)) }
            }
        }
    }
}

/** On the confirmation screen: what happened to each file, and a retry when some failed. */
@Composable
fun EvidenceProgress(ui: ReportUi, onRetry: () -> Unit) {
    if (ui.attachments.isEmpty()) return
    SectionCard {
        Text(stringResource(R.string.evidence_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(when {
            ui.uploading -> R.string.evidence_uploading
            ui.uploadFailed -> R.string.evidence_some_failed
            else -> R.string.evidence_all_sent
        }), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodySmall)
        ui.attachments.forEach { AttachmentRow(it, onRemove = null) }
        if (ui.uploadFailed && !ui.uploading && ui.created?.evidenceUpload != null) {
            OutlinedButton(onClick = onRetry) { Text(stringResource(R.string.evidence_retry)) }
        }
    }
}
