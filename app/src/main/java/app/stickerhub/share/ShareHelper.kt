package app.stickerhub.share

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import app.stickerhub.R
import app.stickerhub.data.db.MediaFileEntity
import app.stickerhub.domain.MediaKind
import app.stickerhub.domain.MediaTypes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class SocialAppShortcut(
    val packageName: String,
    val label: String,
    val icon: Drawable
)

enum class LargeFileWarningKind {
    NONE,
    GIF,
    VIDEO
}

class ShareHelper(
    private val context: Context,
    private val shareCache: ShareCache
) {
    fun checkLargeFileWarning(files: List<MediaFileEntity>): LargeFileWarningKind {
        for (file in files) {
            val kind = runCatching { MediaKind.valueOf(file.kind) }.getOrDefault(MediaKind.IMAGE)
            if (kind == MediaKind.VIDEO && file.sizeBytes > LARGE_VIDEO_BYTES) {
                return LargeFileWarningKind.VIDEO
            }
            if (kind == MediaKind.GIF && file.sizeBytes > LARGE_GIF_BYTES) {
                return LargeFileWarningKind.GIF
            }
        }
        return LargeFileWarningKind.NONE
    }

    suspend fun queryInstalledSocialApps(): List<SocialAppShortcut> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val probe = Intent(Intent.ACTION_SEND).apply {
            type = "*/*"
        }
        val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(probe, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(probe, 0)
        }

        val installedByPkg = resolved
            .mapNotNull { info -> info.activityInfo?.packageName?.let { it to info } }
            .associate { it }

        KNOWN_SOCIAL_PACKAGES.mapNotNull { pkg ->
            val info = installedByPkg[pkg] ?: return@mapNotNull null
            runCatching {
                val appInfo = pm.getApplicationInfo(pkg, 0)
                val label = pm.getApplicationLabel(appInfo).toString()
                val icon = pm.getApplicationIcon(appInfo)
                SocialAppShortcut(packageName = pkg, label = label, icon = icon)
            }.getOrElse {
                SocialAppShortcut(
                    packageName = pkg,
                    label = info.loadLabel(pm).toString(),
                    icon = info.loadIcon(pm)
                )
            }
        }
    }

    suspend fun shareSingle(
        activityContext: Context,
        file: MediaFileEntity,
        targetPackage: String? = null
    ): Boolean {
        val uri = shareCache.stageForSharing(file) ?: return false
        val mime = MediaTypes.mimeForFileName(file.name)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newUri(context.contentResolver, file.name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (!targetPackage.isNullOrBlank()) {
                setPackage(targetPackage)
            }
        }
        return launchIntent(activityContext, intent, useChooser = targetPackage.isNullOrBlank())
    }

    suspend fun shareMultiple(
        activityContext: Context,
        files: List<MediaFileEntity>,
        targetPackage: String? = null
    ): Boolean {
        if (files.isEmpty()) return false
        if (files.size == 1) {
            return shareSingle(activityContext, files.first(), targetPackage)
        }

        val uris = ArrayList<Uri>(files.size)
        val mimes = HashSet<String>()
        for (file in files) {
            val uri = shareCache.stageForSharing(file) ?: continue
            uris.add(uri)
            mimes.add(MediaTypes.mimeForFileName(file.name))
        }
        if (uris.isEmpty()) return false

        val commonMime = resolveCommonMime(mimes)
        val clip = ClipData.newUri(context.contentResolver, files.first().name, uris.first())
        for (i in 1 until uris.size) {
            clip.addItem(ClipData.Item(uris[i]))
        }

        val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = commonMime
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            clipData = clip
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (!targetPackage.isNullOrBlank()) {
                setPackage(targetPackage)
            }
        }
        return launchIntent(activityContext, intent, useChooser = targetPackage.isNullOrBlank())
    }

    suspend fun openWithOtherApp(activityContext: Context, file: MediaFileEntity): Boolean {
        val uri = shareCache.stageForSharing(file) ?: return false
        val mime = MediaTypes.mimeForFileName(file.name)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return launchIntent(activityContext, intent, useChooser = true)
    }

    private suspend fun launchIntent(
        activityContext: Context,
        intent: Intent,
        useChooser: Boolean
    ): Boolean = withContext(Dispatchers.Main) {
        val toStart = if (useChooser) {
            Intent.createChooser(intent, context.getString(R.string.share_chooser_title))
        } else {
            intent
        }
        runCatching {
            activityContext.startActivity(toStart)
            true
        }.getOrElse {
            // Fallback to system chooser if direct package launch fails
            if (!useChooser) {
                intent.setPackage(null)
                runCatching {
                    activityContext.startActivity(
                        Intent.createChooser(intent, context.getString(R.string.share_chooser_title))
                    )
                    true
                }.getOrDefault(false)
            } else {
                false
            }
        }
    }

    private fun resolveCommonMime(mimes: Set<String>): String {
        if (mimes.size == 1) return mimes.first()
        val prefixes = mimes.map { it.substringBefore('/') }.toSet()
        return if (prefixes.size == 1) "${prefixes.first()}/*" else "*/*"
    }

    companion object {
        const val LARGE_VIDEO_MB = 16
        const val LARGE_GIF_MB = 10
        private const val LARGE_VIDEO_BYTES = LARGE_VIDEO_MB * 1024L * 1024L
        private const val LARGE_GIF_BYTES = LARGE_GIF_MB * 1024L * 1024L

        val KNOWN_SOCIAL_PACKAGES = listOf(
            "jp.naver.line.android",       // LINE
            "org.telegram.messenger",      // Telegram
            "com.whatsapp",                // WhatsApp
            "com.facebook.orca",           // Messenger
            "com.discord",                 // Discord
            "com.instagram.android",       // Instagram
            "com.twitter.android",         // X
            "org.thoughtcrime.securesms",  // Signal
            "com.viber.voip",              // Viber
            "com.tencent.mm",              // WeChat
            "com.kakao.talk"               // KakaoTalk
        )
    }
}
