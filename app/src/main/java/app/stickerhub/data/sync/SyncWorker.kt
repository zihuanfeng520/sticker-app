package app.stickerhub.data.sync

import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import app.stickerhub.StickerHubApp
import app.stickerhub.domain.AppError
import app.stickerhub.domain.AppErrorException
import kotlinx.coroutines.CancellationException

class SyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? StickerHubApp ?: return Result.failure()
        val container = app.container
        val repoId = inputData.getLong(KEY_REPO_ID, -1L)

        // Periodic sync-all mode when repoId == -1L
        if (repoId <= 0L) {
            val repos = container.database.repoDao().getAll()
            for (repo in repos) {
                container.syncScheduler.syncNow(repo.id)
            }
            return Result.success()
        }

        val repo = container.database.repoDao().getById(repoId) ?: return Result.failure()
        val notifications = container.syncNotifications
        val notifId = SyncNotifications.progressNotificationId(repoId)

        fun createForegroundInfo(completed: Int, total: Int): ForegroundInfo {
            val notification = notifications.buildForegroundNotification(
                repoName = repo.folderName,
                completed = completed,
                total = total,
                workId = id
            )
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ForegroundInfo(notifId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            } else {
                ForegroundInfo(notifId, notification)
            }
        }

        runCatching { setForeground(createForegroundInfo(0, 0)) }

        return try {
            var lastNotifTime = 0L
            val result = container.syncEngine.syncRepo(repoId) { progress ->
                setProgress(
                    workDataOf(
                        KEY_PHASE to progress.phase.name,
                        KEY_COMPLETED to progress.completed,
                        KEY_TOTAL to progress.total
                    )
                )
                val now = System.currentTimeMillis()
                if (now - lastNotifTime >= 400L || progress.completed == progress.total) {
                    lastNotifTime = now
                    runCatching { setForeground(createForegroundInfo(progress.completed, progress.total)) }
                }
            }

            notifications.showCompletedNotification(repoId, repo.folderName, result)
            Result.success(
                workDataOf(
                    KEY_ADDED to result.added,
                    KEY_UPDATED to result.updated,
                    KEY_SKIPPED to result.skipped,
                    KEY_FAILED to result.failed
                )
            )
        } catch (ce: CancellationException) {
            // Android 15 dataSync foreground service timeout triggers WorkManager stop with timeout reason
            val stoppedDueToTimeout = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                stopReason == WorkInfo.STOP_REASON_FOREGROUND_SERVICE_TIMEOUT
            if (stoppedDueToTimeout) {
                Result.retry()
            } else {
                throw ce
            }
        } catch (ae: AppErrorException) {
            val err = ae.appError
            val isTransient = err == AppError.Timeout ||
                err == AppError.NetworkUnavailable ||
                err == AppError.WifiRequired
            if (isTransient && runAttemptCount < MAX_AUTO_RETRIES) {
                // WorkManager respects network constraints and resumes remaining PENDING items automatically
                Result.retry()
            } else {
                notifications.showFailedNotification(repoId, repo.folderName, err)
                Result.failure(workDataOf(KEY_ERROR_CODE to err.code))
            }
        } catch (_: Throwable) {
            notifications.showFailedNotification(repoId, repo.folderName, AppError.Unknown)
            Result.failure(workDataOf(KEY_ERROR_CODE to AppError.Unknown.code))
        }
    }

    companion object {
        private const val MAX_AUTO_RETRIES = 6
        const val KEY_REPO_ID = "repo_id"
        const val KEY_PHASE = "phase"
        const val KEY_COMPLETED = "completed"
        const val KEY_TOTAL = "total"
        const val KEY_ADDED = "added"
        const val KEY_UPDATED = "updated"
        const val KEY_SKIPPED = "skipped"
        const val KEY_FAILED = "failed"
        const val KEY_ERROR_CODE = "error_code"
    }
}
