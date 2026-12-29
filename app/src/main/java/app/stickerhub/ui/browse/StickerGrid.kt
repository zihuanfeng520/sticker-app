package app.stickerhub.ui.browse

import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import app.stickerhub.R
import app.stickerhub.data.db.FolderWithPreview
import app.stickerhub.data.db.MediaFileEntity
import app.stickerhub.data.settings.PreviewBg
import app.stickerhub.data.settings.ThumbSize
import app.stickerhub.domain.MediaKind
import app.stickerhub.ui.common.StickerThumbnail
import app.stickerhub.ui.theme.Dimens
import app.stickerhub.ui.theme.LocalReducedMotion
import app.stickerhub.ui.theme.Motion

fun ThumbSize.toCellMinWidth(): Dp = when (this) {
    ThumbSize.SMALL -> Dimens.ThumbSmall
    ThumbSize.MEDIUM -> Dimens.ThumbMedium
    ThumbSize.LARGE -> Dimens.ThumbLarge
}

@Composable
fun StickerGrid(
    subfolders: List<FolderWithPreview>,
    files: List<MediaFileEntity>,
    thumbSize: ThumbSize,
    previewBg: PreviewBg,
    animateGif: Boolean,
    selectionMode: Boolean,
    selectedIds: Set<Long>,
    resolveUri: (docId: String) -> Uri?,
    onFolderClick: (FolderWithPreview) -> Unit,
    onFolderLongClick: (FolderWithPreview) -> Unit,
    onFileClick: (index: Int, file: MediaFileEntity) -> Unit,
    onFileLongClick: (file: MediaFileEntity) -> Unit,
    onToggleFavorite: (file: MediaFileEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val reducedMotion = LocalReducedMotion.current

    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = thumbSize.toCellMinWidth()),
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = Dimens.Space12,
            end = Dimens.Space12,
            top = Dimens.Space8,
            bottom = Dimens.Space24
        ),
        horizontalArrangement = Arrangement.spacedBy(Dimens.Space8),
        verticalArrangement = Arrangement.spacedBy(Dimens.Space8)
    ) {
        if (subfolders.isNotEmpty()) {
            item(
                key = "folders_block",
                span = { GridItemSpan(maxLineSpan) }
            ) {
                FolderListSection(
                    folders = subfolders,
                    resolveUri = resolveUri,
                    onFolderClick = onFolderClick,
                    onFolderLongClick = onFolderLongClick,
                    modifier = Modifier.padding(bottom = Dimens.Space8)
                )
            }
        }

        if (files.isNotEmpty() && subfolders.isNotEmpty()) {
            item(
                key = "stickers_header",
                span = { GridItemSpan(maxLineSpan) }
            ) {
                Text(
                    text = stringResource(R.string.browse_stickers_section),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(
                        start = Dimens.Space8,
                        top = Dimens.Space4,
                        bottom = Dimens.Space4
                    )
                )
            }
        }

        itemsIndexed(
            items = files,
            key = { _, item -> item.id }
        ) { index, file ->
            val uri = resolveUri(file.docId)
            if (uri != null) {
                val kind = runCatching { MediaKind.valueOf(file.kind) }.getOrDefault(MediaKind.IMAGE)
                StickerThumbnail(
                    uri = uri,
                    fileName = file.name,
                    kind = kind,
                    previewBg = previewBg,
                    animateGif = animateGif,
                    selectionMode = selectionMode,
                    isSelected = file.id in selectedIds,
                    isFavorite = file.isFavorite,
                    onToggleFavorite = { onToggleFavorite(file) },
                    onClick = { onFileClick(index, file) },
                    onLongClick = { onFileLongClick(file) },
                    modifier = Modifier.animateItem(
                        fadeInSpec = Motion.textFadeTween(reducedMotion),
                        fadeOutSpec = Motion.deleteTween(reducedMotion)
                    )
                )
            }
        }

        item(span = { GridItemSpan(maxLineSpan) }) {
            Spacer(modifier = Modifier.height(Dimens.Space16))
        }
    }
}
