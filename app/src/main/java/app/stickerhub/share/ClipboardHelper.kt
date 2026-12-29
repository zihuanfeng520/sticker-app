package app.stickerhub.share

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.widget.Toast
import app.stickerhub.R
import app.stickerhub.data.db.MediaFileEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class ClipboardHelper(
    private val context: Context,
    private val shareCache: ShareCache
) {
    /**
     * Stages the file into ShareCache and puts its FileProvider URI into the system clipboard.
     * On Android < 13 shows a Toast; on Android 13+ the system shows its native clipboard overlay
     * and the UI can optionally show a brief confirmation snackbar.
     */
    suspend fun copy(file: MediaFileEntity): Boolean {
        val uri = shareCache.stageForSharing(file) ?: return false
        return withContext(Dispatchers.Main) {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                ?: return@withContext false
            val clip = ClipData.newUri(context.contentResolver, file.name, uri)
            cm.setPrimaryClip(clip)
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                Toast.makeText(context, R.string.clipboard_copied, Toast.LENGTH_SHORT).show()
            }
            true
        }
    }
}
