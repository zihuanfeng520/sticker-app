package app.stickerhub.ui.common

import android.net.Uri
import android.os.Build
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.stickerhub.R
import app.stickerhub.data.settings.PreviewBg
import app.stickerhub.domain.MediaKind
import app.stickerhub.domain.MediaTypes
import app.stickerhub.ui.theme.CheckerDarkA
import app.stickerhub.ui.theme.CheckerDarkB
import app.stickerhub.ui.theme.CheckerLightA
import app.stickerhub.ui.theme.CheckerLightB
import app.stickerhub.ui.theme.Dimens
import app.stickerhub.ui.theme.LocalReducedMotion
import app.stickerhub.ui.theme.Motion
import app.stickerhub.ui.theme.ViewerOnBackground
import app.stickerhub.ui.theme.ViewerScrim
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.gif.repeatCount
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.video.videoFrameMillis

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun StickerThumbnail(
    uri: Uri,
    fileName: String,
    kind: MediaKind,
    previewBg: PreviewBg,
    animateGif: Boolean,
    selectionMode: Boolean,
    isSelected: Boolean,
    isFavorite: Boolean = false,
    onToggleFavorite: (() -> Unit)? = null,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val reducedMotion = LocalReducedMotion.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val pressScale by animateFloatAsState(
        targetValue = if (isPressed && !reducedMotion) Motion.PressScale else 1f,
        animationSpec = Motion.pressReleaseSpring(reducedMotion),
        label = "thumbPressScale"
    )

    val checkScale by animateFloatAsState(
        targetValue = if (isSelected) 1f else 0.8f,
        animationSpec = Motion.selectionPopSpring(reducedMotion),
        label = "thumbCheckScale"
    )

    val heartScale by animateFloatAsState(
        targetValue = if (isFavorite) 1f else 0.9f,
        animationSpec = Motion.selectionPopSpring(reducedMotion),
        label = "thumbHeartScale"
    )

    val previewSupported = remember(fileName) {
        MediaTypes.isPreviewSupported(fileName, Build.VERSION.SDK_INT)
    }

    var loadState by remember(uri) { mutableStateOf<AsyncImagePainter.State>(AsyncImagePainter.State.Empty) }

    val imageRequest = remember(uri, kind, animateGif, reducedMotion) {
        ImageRequest.Builder(context)
            .data(uri)
            .crossfade(if (reducedMotion) 0 else Motion.CrossfadeImageMs)
            .apply {
                if (kind == MediaKind.GIF && !animateGif) {
                    repeatCount(0)
                }
                if (kind == MediaKind.VIDEO) {
                    videoFrameMillis(500L)
                }
            }
            .build()
    }

    val shape = RoundedCornerShape(Dimens.RadiusThumbnail)

    Box(
        modifier = modifier
            .aspectRatio(1f)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .clip(shape)
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = {
                    if (selectionMode) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    onClick()
                },
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongClick()
                }
            )
    ) {
        // Preview backdrop
        PreviewBackdrop(
            previewBg = previewBg,
            modifier = Modifier.fillMaxSize()
        )

        if (!previewSupported || loadState is AsyncImagePainter.State.Error) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surfaceContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.BrokenImage,
                    contentDescription = fileName,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(28.dp)
                )
            }
        } else {
            AsyncImage(
                model = imageRequest,
                contentDescription = fileName,
                contentScale = ContentScale.Fit,
                onState = { loadState = it },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(Dimens.Space4)
            )

            // Soft low-contrast loading shimmer while decoding
            if (loadState is AsyncImagePainter.State.Loading && !reducedMotion) {
                SubtleSkeletonOverlay(modifier = Modifier.fillMaxSize())
            }
        }

        // Pressed state layer (Spec 8.1.A: state layer instead of thick border)
        if (isPressed) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
            )
        }

        // Selected state layer (12% primary tint + crisp check badge)
        if (isSelected) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f))
            )
        }

        // Media kind badge (bottom-end)
        when (kind) {
            MediaKind.GIF -> {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(Dimens.Space4)
                        .clip(RoundedCornerShape(6.dp))
                        .background(ViewerScrim)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = stringResource(R.string.badge_gif),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = ViewerOnBackground
                    )
                }
            }
            MediaKind.VIDEO -> {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(Dimens.Space4)
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(ViewerScrim),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = stringResource(R.string.badge_video),
                        tint = ViewerOnBackground,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            MediaKind.IMAGE -> Unit
        }

        // Top-end overlay: selection check in multi-select mode, or favorite heart badge in browse/search
        if (selectionMode) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(22.dp)
                    .graphicsLayer {
                        scaleX = checkScale
                        scaleY = checkScale
                    }
                    .clip(CircleShape)
                    .background(
                        if (isSelected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f)
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (isSelected) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        } else if (onToggleFavorite != null) {
            // Crisp white pill badge: outline charcoal heart when off, Apple Red filled heart when favorited
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(36.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onToggleFavorite()
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .graphicsLayer {
                            scaleX = heartScale
                            scaleY = heartScale
                        }
                        .clip(CircleShape)
                        .background(
                            if (isFavorite) Color.White.copy(alpha = 0.94f)
                            else Color.White.copy(alpha = 0.88f)
                        )
                        .border(
                            width = 0.75.dp,
                            color = Color.Black.copy(alpha = 0.10f),
                            shape = CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        contentDescription = stringResource(
                            if (isFavorite) R.string.action_favorited else R.string.action_favorite
                        ),
                        tint = if (isFavorite) Color(0xFFFF3B30) else Color(0xFF3A3A42),
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun PreviewBackdrop(
    previewBg: PreviewBg,
    modifier: Modifier = Modifier
) {
    val isDark = isSystemInDarkTheme()
    when (previewBg) {
        PreviewBg.AUTO -> {
            Box(modifier = modifier.background(MaterialTheme.colorScheme.surfaceContainerLow))
        }
        PreviewBg.LIGHT -> {
            Box(modifier = modifier.background(Color(0xFFF6F6F9)))
        }
        PreviewBg.DARK -> {
            Box(modifier = modifier.background(Color(0xFF1D1E22)))
        }
        PreviewBg.CHECKER -> {
            val colA = if (isDark) CheckerDarkA else CheckerLightA
            val colB = if (isDark) CheckerDarkB else CheckerLightB
            Canvas(modifier = modifier) {
                val cellPx = 10.dp.toPx()
                val cols = (size.width / cellPx).toInt() + 1
                val rows = (size.height / cellPx).toInt() + 1
                drawRect(color = colA)
                for (r in 0 until rows) {
                    for (c in 0 until cols) {
                        if ((r + c) % 2 == 1) {
                            drawRect(
                                color = colB,
                                topLeft = Offset(c * cellPx, r * cellPx),
                                size = Size(cellPx, cellPx)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SubtleSkeletonOverlay(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "skeleton")
    val alpha by transition.animateFloat(
        initialValue = 0.04f,
        targetValue = 0.12f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "skeletonAlpha"
    )
    Box(modifier = modifier.background(MaterialTheme.colorScheme.onSurface.copy(alpha = alpha)))
}
