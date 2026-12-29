package app.stickerhub.ui.viewer

import android.net.Uri
import android.os.Build
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.stickerhub.R
import app.stickerhub.domain.MediaTypes
import app.stickerhub.ui.theme.Dimens
import app.stickerhub.ui.theme.ViewerOnBackground
import app.stickerhub.ui.theme.ViewerOnBackgroundSecondary
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.request.ImageRequest

@Composable
fun ImagePage(
    uri: Uri,
    fileName: String,
    onSingleTap: () -> Unit,
    onZoomStateChanged: (isZoomed: Boolean) -> Unit,
    onOpenWithOtherApp: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var scale by remember(uri) { mutableFloatStateOf(1f) }
    var offset by remember(uri) { mutableStateOf(Offset.Zero) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    var loadError by remember(uri) { mutableStateOf(false) }

    val previewSupported = remember(fileName) {
        MediaTypes.isPreviewSupported(fileName, Build.VERSION.SDK_INT)
    }

    val request = remember(uri) {
        ImageRequest.Builder(context)
            .data(uri)
            .build()
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { boxSize = it }
            .pointerInput(uri) {
                detectTapGestures(
                    onTap = { onSingleTap() },
                    onDoubleTap = {
                        if (scale > 1.05f) {
                            scale = 1f
                            offset = Offset.Zero
                            onZoomStateChanged(false)
                        } else {
                            scale = 2.5f
                            offset = Offset.Zero
                            onZoomStateChanged(true)
                        }
                    }
                )
            }
            .pointerInput(uri) {
                detectTransformGestures { _, pan, zoom, _ ->
                    val newScale = (scale * zoom).coerceIn(1f, 4f)
                    if (newScale > 1.02f) {
                        val maxX = ((boxSize.width * (newScale - 1f)) / 2f).coerceAtLeast(0f)
                        val maxY = ((boxSize.height * (newScale - 1f)) / 2f).coerceAtLeast(0f)
                        offset = Offset(
                            x = (offset.x + pan.x).coerceIn(-maxX, maxX),
                            y = (offset.y + pan.y).coerceIn(-maxY, maxY)
                        )
                    } else {
                        offset = Offset.Zero
                    }
                    scale = newScale
                    onZoomStateChanged(newScale > 1.02f)
                }
            },
        contentAlignment = Alignment.Center
    ) {
        if (!previewSupported || loadError) {
            Column(
                modifier = Modifier.padding(Dimens.Space32),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.BrokenImage,
                    contentDescription = null,
                    tint = ViewerOnBackgroundSecondary,
                    modifier = Modifier.size(48.dp)
                )
                Spacer(modifier = Modifier.height(Dimens.Space16))
                Text(
                    text = stringResource(R.string.preview_unsupported),
                    style = MaterialTheme.typography.bodyMedium,
                    color = ViewerOnBackgroundSecondary,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(Dimens.Space16))
                Button(
                    onClick = onOpenWithOtherApp,
                    shape = RoundedCornerShape(Dimens.RadiusButton),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Text(text = stringResource(R.string.action_open_with))
                }
            }
        } else {
            AsyncImage(
                model = request,
                contentDescription = fileName,
                contentScale = ContentScale.Fit,
                onState = { state ->
                    if (state is AsyncImagePainter.State.Error) {
                        loadError = true
                    }
                },
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                    }
            )
        }
    }
}
