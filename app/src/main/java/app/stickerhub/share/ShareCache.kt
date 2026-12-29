package app.stickerhub.share

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import app.stickerhub.BuildConfig
import app.stickerhub.data.db.MediaFileEntity
import app.stickerhub.data.saf.RootFolderStore
import app.stickerhub.data.saf.SafFileSystem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * Copies SAF media files into cache/share/ preserving original file names & extensions
 * and exposes them via FileProvider URI.
 * - Enforces a 100 MB cap by evicting oldest files first.
 * - Cleans files older than 24h at startup.
 * - Never deletes cached files immediately after clipboard copy (paste may happen much later).
 */
class ShareCache(
    private val context: Context,
    private val rootFolderStore: RootFolderStore,
    private val saf: SafFileSystem
) {
    private val shareRootDir: File
        get() = File(context.cacheDir, "share").apply { mkdirs() }

    suspend fun stageForSharing(file: MediaFileEntity): Uri? = withContext(Dispatchers.IO) {
        val treeUri = rootFolderStore.getTreeUri() ?: return@withContext null
        val sourceUri = saf.buildDocumentUri(treeUri, file.docId)

        // Store under deterministic subfolder keyed by file id + lastModified so repeated shares reuse cache
        val bucket = File(shareRootDir, "${file.id}_${file.lastModified}").apply { mkdirs() }
        val safeName = file.name.replace('/', '_')
        val target = File(bucket, safeName)

        if (!target.exists() || target.length() == 0L) {
            val input = saf.openInput(sourceUri) ?: return@withContext null
            try {
                input.use { ins ->
                    FileOutputStream(target).use { out ->
                        ins.copyTo(out, bufferSize = 16 * 1024)
                        out.flush()
                    }
                }
            } catch (_: Throwable) {
                target.delete()
                return@withContext null
            }
        } else {
            target.setLastModified(System.currentTimeMillis())
        }

        enforceSizeCap(exclude = target)
        FileProvider.getUriForFile(context, AUTHORITY, target)
    }

    suspend fun cleanExpired() = withContext(Dispatchers.IO) {
        val cutoff = System.currentTimeMillis() - EXPIRE_MS
        val root = shareRootDir
        root.listFiles()?.forEach { child ->
            if (child.isDirectory) {
                val files = child.listFiles().orEmpty()
                files.filter { it.lastModified() < cutoff }.forEach { it.delete() }
                if (child.listFiles().isNullOrEmpty()) {
                    child.delete()
                }
            } else if (child.lastModified() < cutoff) {
                child.delete()
            }
        }
        enforceSizeCap(exclude = null)
    }

    suspend fun calculateTotalCacheBytes(): Long = withContext(Dispatchers.IO) {
        dirSize(shareRootDir) + dirSize(File(context.cacheDir, "image_cache"))
    }

    suspend fun clearAllCaches() = withContext(Dispatchers.IO) {
        shareRootDir.listFiles()?.forEach { it.deleteRecursively() }
        File(context.cacheDir, "image_cache").listFiles()?.forEach { it.deleteRecursively() }
    }

    private fun enforceSizeCap(exclude: File?) {
        val allFiles = shareRootDir.walkTopDown()
            .filter { it.isFile }
            .sortedBy { it.lastModified() }
            .toList()
        var total = allFiles.sumOf { it.length() }
        if (total <= MAX_BYTES) return

        for (file in allFiles) {
            if (total <= MAX_BYTES) break
            if (exclude != null && file.absolutePath == exclude.absolutePath) continue
            val len = file.length()
            val parent = file.parentFile
            if (file.delete()) {
                total -= len
                if (parent != null && parent != shareRootDir && parent.listFiles().isNullOrEmpty()) {
                    parent.delete()
                }
            }
        }
    }

    private fun dirSize(dir: File): Long {
        if (!dir.exists()) return 0L
        return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    companion object {
        const val AUTHORITY = "${BuildConfig.APPLICATION_ID}.fileprovider"
        private const val MAX_BYTES = 100L * 1024L * 1024L
        private const val EXPIRE_MS = 24L * 60L * 60L * 1000L
    }
}
