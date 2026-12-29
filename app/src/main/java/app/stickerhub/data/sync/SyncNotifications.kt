package app.stickerhub.data.sync

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.WorkManager
import app.stickerhub.MainActivity
import app.stickerhub.R
import app.stickerhub.domain.AppError
import java.util.UUID

class SyncNotifications(private val context: Context) {

    fun ensureChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val progressChannel = NotificationChannel(
            CHANNEL_PROGRESS,
            context.getString(R.string.notif_channel_sync_progress_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = context.getString(R.string.notif_channel_sync_progress_desc)
            setShowBadge(false)
        }

        val resultChannel = NotificationChannel(
            CHANNEL_RESULT,
            context.getString(R.string.notif_channel_sync_result_name),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = context.getString(R.string.notif_channel_sync_result_desc)
        }

        manager.createNotificationChannel(progressChannel)
        manager.createNotificationChannel(resultChannel)
    }

    fun buildForegroundNotification(
        repoName: String,
        completed: Int,
        total: Int,
        workId: UUID
    ): Notification {
        val cancelIntent = WorkManager.getInstance(context).createCancelPendingIntent(workId)
        val openIntent = openAppPendingIntent()

        val contentText = if (total > 0) {
            context.getString(R.string.notif_sync_progress, completed, total)
        } else {
            context.getString(R.string.notif_sync_preparing)
        }

        val builder = NotificationCompat.Builder(context, CHANNEL_PROGRESS)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(context.getString(R.string.notif_sync_title, repoName))
            .setContentText(contentText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openIntent)
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                context.getString(R.string.action_cancel),
                cancelIntent
            )

        if (total > 0) {
            builder.setProgress(total, completed.coerceIn(0, total), false)
        } else {
            builder.setProgress(100, 0, true)
        }

        return builder.build()
    }

    fun showCompletedNotification(repoId: Long, repoName: String, result: SyncResult) {
        if (!canPostNotifications()) return
        val body = if (result.upToDate) {
            context.getString(R.string.notif_sync_uptodate_body)
        } else {
            context.getString(
                R.string.notif_sync_done_body,
                result.added,
                result.updated,
                result.skipped,
                result.failed
            )
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_RESULT)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(context.getString(R.string.notif_sync_done_title, repoName))
            .setContentText(body)
            .setAutoCancel(true)
            .setContentIntent(openAppPendingIntent())
            .build()

        NotificationManagerCompat.from(context).notify(resultNotificationId(repoId), notification)
    }

    fun showFailedNotification(repoId: Long, repoName: String, error: AppError) {
        if (!canPostNotifications()) return
        val body = when (error) {
            is AppError.RateLimited -> context.getString(error.messageRes, error.minutesUntilReset())
            else -> context.getString(error.messageRes)
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_RESULT)
            .setSmallIcon(android.R.drawable.stat_notify_error)
            .setContentTitle(context.getString(R.string.notif_sync_failed_title, repoName))
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setContentIntent(openAppPendingIntent())
            .build()

        NotificationManagerCompat.from(context).notify(resultNotificationId(repoId), notification)
    }

    private fun openAppPendingIntent(): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getActivity(context, 0, intent, flags)
    }

    private fun canPostNotifications(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    companion object {
        const val CHANNEL_PROGRESS = "stickerhub_sync_progress"
        const val CHANNEL_RESULT = "stickerhub_sync_result"

        fun progressNotificationId(repoId: Long): Int = 10000 + (repoId.toInt() and 0x1FFF)
        fun resultNotificationId(repoId: Long): Int = 20000 + (repoId.toInt() and 0x1FFF)
    }
}
