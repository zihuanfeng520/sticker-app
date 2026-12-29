package app.stickerhub.data.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import app.stickerhub.data.db.RepoDao
import app.stickerhub.data.settings.AutoSyncInterval
import app.stickerhub.data.settings.SettingsStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.concurrent.TimeUnit

data class RepoSyncUiProgress(
    val isRunning: Boolean = false,
    val phase: SyncPhase = SyncPhase.CHECKING,
    val completed: Int = 0,
    val total: Int = 0
)

class SyncScheduler(
    private val context: Context,
    private val repoDao: RepoDao,
    private val settingsStore: SettingsStore
) {
    private val workManager: WorkManager get() = WorkManager.getInstance(context)

    suspend fun syncNow(repoId: Long) {
        val settings = settingsStore.settingsFlow.first()
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(
                if (settings.wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED
            )
            .build()

        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setInputData(workDataOf(SyncWorker.KEY_REPO_ID to repoId))
            .setConstraints(constraints)
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
            .addTag(TAG_SYNC_ALL)
            .addTag(repoTag(repoId))
            .build()

        workManager.enqueueUniqueWork(
            uniqueWorkName(repoId),
            ExistingWorkPolicy.KEEP,
            request
        )
    }

    suspend fun syncAll() {
        val repos = repoDao.getAll()
        for (repo in repos) {
            syncNow(repo.id)
        }
    }

    fun cancel(repoId: Long) {
        workManager.cancelUniqueWork(uniqueWorkName(repoId))
    }

    fun observe(repoId: Long): Flow<RepoSyncUiProgress> {
        return workManager.getWorkInfosForUniqueWorkFlow(uniqueWorkName(repoId)).map { list ->
            val active = list.firstOrNull {
                it.state == WorkInfo.State.RUNNING || it.state == WorkInfo.State.ENQUEUED
            }
            if (active == null) {
                RepoSyncUiProgress(isRunning = false)
            } else {
                val phaseStr = active.progress.getString(SyncWorker.KEY_PHASE)
                val phase = runCatching { SyncPhase.valueOf(phaseStr ?: "") }
                    .getOrDefault(SyncPhase.CHECKING)
                RepoSyncUiProgress(
                    isRunning = true,
                    phase = phase,
                    completed = active.progress.getInt(SyncWorker.KEY_COMPLETED, 0),
                    total = active.progress.getInt(SyncWorker.KEY_TOTAL, 0)
                )
            }
        }
    }

    fun observeAllRunning(): Flow<Map<Long, RepoSyncUiProgress>> {
        return workManager.getWorkInfosByTagFlow(TAG_SYNC_ALL).map { infos ->
            val result = HashMap<Long, RepoSyncUiProgress>()
            for (info in infos) {
                if (info.state != WorkInfo.State.RUNNING && info.state != WorkInfo.State.ENQUEUED) continue
                val idTag = info.tags.firstOrNull { it.startsWith(REPO_TAG_PREFIX) } ?: continue
                val repoId = idTag.removePrefix(REPO_TAG_PREFIX).toLongOrNull() ?: continue
                val phaseStr = info.progress.getString(SyncWorker.KEY_PHASE)
                val phase = runCatching { SyncPhase.valueOf(phaseStr ?: "") }
                    .getOrDefault(SyncPhase.CHECKING)
                result[repoId] = RepoSyncUiProgress(
                    isRunning = true,
                    phase = phase,
                    completed = info.progress.getInt(SyncWorker.KEY_COMPLETED, 0),
                    total = info.progress.getInt(SyncWorker.KEY_TOTAL, 0)
                )
            }
            result
        }
    }

    fun updatePeriodicSchedule(interval: AutoSyncInterval, wifiOnly: Boolean) {
        if (interval == AutoSyncInterval.OFF) {
            workManager.cancelUniqueWork(PERIODIC_WORK_NAME)
            return
        }
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
            .build()

        val request = PeriodicWorkRequestBuilder<SyncWorker>(interval.hours, TimeUnit.HOURS)
            .setConstraints(constraints)
            .build()

        workManager.enqueueUniquePeriodicWork(
            PERIODIC_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request
        )
    }

    companion object {
        private const val TAG_SYNC_ALL = "stickerhub_sync"
        private const val REPO_TAG_PREFIX = "sync_repo_"
        private const val PERIODIC_WORK_NAME = "stickerhub_periodic_sync"

        fun uniqueWorkName(repoId: Long): String = "sync_$repoId"
        private fun repoTag(repoId: Long): String = "$REPO_TAG_PREFIX$repoId"
    }
}
