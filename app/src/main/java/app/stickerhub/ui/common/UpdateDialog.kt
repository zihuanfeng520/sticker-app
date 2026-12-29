package app.stickerhub.ui.common

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.stickerhub.BuildConfig
import app.stickerhub.R
import app.stickerhub.data.github.AppUpdateInfo
import app.stickerhub.ui.theme.Dimens
import app.stickerhub.ui.theme.tabularNums

@Composable
fun UpdateAvailableDialog(
    info: AppUpdateInfo,
    onDownload: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(Dimens.RadiusCard),
        title = {
            Text(
                text = stringResource(R.string.update_available_title, info.versionTag),
                style = MaterialTheme.typography.titleLarge.tabularNums(),
                color = MaterialTheme.colorScheme.onSurface
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 280.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = stringResource(
                        R.string.update_version_compare,
                        BuildConfig.VERSION_NAME,
                        info.versionTag
                    ),
                    style = MaterialTheme.typography.bodySmall.tabularNums(),
                    color = MaterialTheme.colorScheme.primary
                )
                if (info.releaseNotes.isNotBlank()) {
                    Spacer(modifier = Modifier.height(Dimens.Space12))
                    Text(
                        text = info.releaseNotes,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = Dimens.MinTouchTarget)
            ) {
                Text(
                    text = stringResource(R.string.update_later),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onDownload,
                shape = RoundedCornerShape(Dimens.RadiusButton),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier.heightIn(min = Dimens.MinTouchTarget)
            ) {
                Text(text = stringResource(R.string.update_download))
            }
        }
    )
}

fun openUpdateDownloadUrl(context: Context, info: AppUpdateInfo) {
    val targetUrl = info.downloadUrl.ifBlank { info.releasePageUrl }
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl)))
    }
}
