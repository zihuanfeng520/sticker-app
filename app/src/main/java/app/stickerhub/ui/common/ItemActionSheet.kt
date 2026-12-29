package app.stickerhub.ui.common

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import app.stickerhub.R
import app.stickerhub.data.db.MediaFileEntity
import app.stickerhub.share.LargeFileWarningKind
import app.stickerhub.share.ShareHelper
import app.stickerhub.share.SocialAppShortcut
import app.stickerhub.ui.theme.Dimens

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ItemActionSheet(
    file: MediaFileEntity,
    socialApps: List<SocialAppShortcut>,
    showInFolderOption: Boolean,
    onDismiss: () -> Unit,
    onCopy: () -> Unit,
    onShare: (targetPackage: String?) -> Unit,
    onDelete: () -> Unit,
    onInfo: () -> Unit,
    onSelect: () -> Unit,
    onShowInFolder: (() -> Unit)? = null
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
                .padding(bottom = Dimens.Space16)
        ) {
            // File name header
            Text(
                text = file.name,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = Dimens.Space24, vertical = Dimens.Space8)
            )

            // Installed social app shortcuts bar
            if (socialApps.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.share_quick_apps),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = Dimens.Space24, vertical = Dimens.Space4)
                )
                SocialAppShortcutsRow(
                    apps = socialApps,
                    onAppClick = { pkg ->
                        onDismiss()
                        onShare(pkg)
                    }
                )
                Spacer(modifier = Modifier.height(Dimens.Space8))
                HorizontalDivider(
                    thickness = Dimens.Hairline,
                    color = MaterialTheme.colorScheme.outlineVariant,
                    modifier = Modifier.padding(horizontal = Dimens.Space16)
                )
                Spacer(modifier = Modifier.height(Dimens.Space4))
            }

            SheetActionRow(
                icon = Icons.Rounded.ContentCopy,
                label = stringResource(R.string.action_copy),
                onClick = {
                    onDismiss()
                    onCopy()
                }
            )
            SheetActionRow(
                icon = Icons.Rounded.Share,
                label = stringResource(R.string.action_share),
                onClick = {
                    onDismiss()
                    onShare(null)
                }
            )
            SheetActionRow(
                icon = Icons.Rounded.Info,
                label = stringResource(R.string.action_info),
                onClick = {
                    onDismiss()
                    onInfo()
                }
            )
            SheetActionRow(
                icon = Icons.Rounded.CheckBox,
                label = stringResource(R.string.action_select),
                onClick = {
                    onDismiss()
                    onSelect()
                }
            )
            if (showInFolderOption && onShowInFolder != null) {
                SheetActionRow(
                    icon = Icons.Rounded.FolderOpen,
                    label = stringResource(R.string.action_show_in_folder),
                    onClick = {
                        onDismiss()
                        onShowInFolder()
                    }
                )
            }

            HorizontalDivider(
                thickness = Dimens.Hairline,
                color = MaterialTheme.colorScheme.outlineVariant,
                modifier = Modifier.padding(horizontal = Dimens.Space16, vertical = Dimens.Space4)
            )

            SheetActionRow(
                icon = Icons.Rounded.DeleteOutline,
                label = stringResource(R.string.action_delete),
                tint = MaterialTheme.colorScheme.error,
                onClick = {
                    onDismiss()
                    onDelete()
                }
            )
        }
    }
}

@Composable
fun SocialAppShortcutsRow(
    apps: List<SocialAppShortcut>,
    onAppClick: (packageName: String) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = Dimens.Space16, vertical = Dimens.Space8),
        horizontalArrangement = Arrangement.spacedBy(Dimens.Space12)
    ) {
        items(apps, key = { it.packageName }) { app ->
            val bitmap = remember(app.packageName) {
                app.icon.toBitmap(width = 96, height = 96).asImageBitmap()
            }
            Column(
                modifier = Modifier
                    .width(64.dp)
                    .clip(RoundedCornerShape(Dimens.RadiusThumbnail))
                    .clickable { onAppClick(app.packageName) }
                    .padding(vertical = Dimens.Space4),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Image(
                    bitmap = bitmap,
                    contentDescription = app.label,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                )
                Spacer(modifier = Modifier.height(Dimens.Space4))
                Text(
                    text = app.label,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun SheetActionRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    tint: Color = MaterialTheme.colorScheme.onSurface
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = Dimens.Space24, vertical = Dimens.Space12),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.width(Dimens.Space16))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = tint
        )
    }
}

@Composable
fun LargeFileWarningDialog(
    warningKind: LargeFileWarningKind,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val message = when (warningKind) {
        LargeFileWarningKind.GIF -> stringResource(R.string.share_large_gif_warning, ShareHelper.LARGE_GIF_MB)
        LargeFileWarningKind.VIDEO -> stringResource(R.string.share_large_video_warning, ShareHelper.LARGE_VIDEO_MB)
        LargeFileWarningKind.NONE -> return
    }
    ConfirmDialog(
        title = stringResource(R.string.share_large_file_warning_title),
        message = message,
        confirmLabel = stringResource(R.string.share_continue),
        onConfirm = onConfirm,
        onDismiss = onDismiss
    )
}
