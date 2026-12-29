package app.stickerhub.ui.viewer

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.stickerhub.R
import app.stickerhub.data.db.SyncRecordState
import app.stickerhub.data.repository.MediaFileDetailInfo
import app.stickerhub.ui.common.Formatters
import app.stickerhub.ui.theme.Dimens
import app.stickerhub.ui.theme.tabularNums

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InfoSheet(
    info: MediaFileDetailInfo,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = Dimens.RadiusSheetTop, topEnd = Dimens.RadiusSheetTop),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = Dimens.Space12, bottom = Dimens.Space8)
                    .size(width = 36.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f))
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = Dimens.Space24)
                .padding(bottom = Dimens.Space24)
        ) {
            Text(
                text = stringResource(R.string.info_title),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(Dimens.Space16))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(Dimens.RadiusCard))
                    .background(MaterialTheme.colorScheme.surfaceContainer)
            ) {
                InfoRow(label = stringResource(R.string.info_name), value = info.file.name)
                InfoDivider()
                InfoRow(
                    label = stringResource(R.string.info_size),
                    value = Formatters.formatFileSize(info.file.sizeBytes),
                    tabular = true
                )
                InfoDivider()
                InfoRow(
                    label = stringResource(R.string.info_modified),
                    value = Formatters.formatTimestamp(info.file.lastModified),
                    tabular = true
                )
                InfoDivider()
                InfoRow(label = stringResource(R.string.info_media_type), value = info.file.mime)
                InfoDivider()
                InfoRow(label = stringResource(R.string.info_rel_path), value = info.file.relPath)
                InfoDivider()
                InfoRow(
                    label = stringResource(R.string.info_source_repo),
                    value = info.repo?.let { "${it.owner}/${it.repoName}" }
                        ?: stringResource(R.string.info_source_local)
                )
                if (info.syncRecord != null) {
                    InfoDivider()
                    InfoRow(
                        label = stringResource(R.string.info_remote_path),
                        value = info.syncRecord.remotePath
                    )
                    InfoDivider()
                    val statusLabel = when (info.syncRecord.state) {
                        SyncRecordState.SYNCED -> stringResource(R.string.sync_state_synced)
                        SyncRecordState.PENDING -> stringResource(R.string.sync_state_pending)
                        SyncRecordState.FAILED -> stringResource(R.string.sync_state_failed)
                        SyncRecordState.REMOTE_REMOVED -> stringResource(R.string.sync_state_remote_removed)
                        SyncRecordState.USER_DELETED -> stringResource(R.string.sync_state_user_deleted)
                        else -> info.syncRecord.state
                    }
                    InfoRow(
                        label = stringResource(R.string.info_sync_status),
                        value = statusLabel
                    )
                }
            }
        }
    }
}

@Composable
private fun InfoRow(
    label: String,
    value: String,
    tabular: Boolean = false
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Dimens.Space16, vertical = Dimens.Space12)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(88.dp)
        )
        Spacer(modifier = Modifier.width(Dimens.Space12))
        Text(
            text = value,
            style = if (tabular) {
                MaterialTheme.typography.bodyMedium.tabularNums()
            } else {
                MaterialTheme.typography.bodyMedium
            },
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun InfoDivider() {
    HorizontalDivider(
        thickness = Dimens.Hairline,
        color = MaterialTheme.colorScheme.outlineVariant,
        modifier = Modifier.padding(horizontal = Dimens.Space16)
    )
}
