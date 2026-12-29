package app.stickerhub.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

object SyncRecordState {
    const val PENDING = "PENDING"
    const val SYNCED = "SYNCED"
    const val FAILED = "FAILED"
    const val REMOTE_REMOVED = "REMOTE_REMOVED"
    const val USER_DELETED = "USER_DELETED"
}

object RepoSyncStatus {
    const val NEVER = "NEVER"
    const val OK = "OK"
    const val SYNCING = "SYNCING"
    const val FAILED = "FAILED"
    const val CANCELLED = "CANCELLED"
}

@Entity(
    tableName = "repo",
    indices = [Index(value = ["folderName"], unique = true)]
)
data class RepoEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val folderName: String,
    val owner: String,
    val repoName: String,
    val url: String,
    val branch: String? = null,
    val tokenEnc: String? = null,
    val lastCommitSha: String? = null,
    val commitEtag: String? = null,
    val lastSyncAt: Long? = null,
    val lastSyncStatus: String = RepoSyncStatus.NEVER,
    val lastError: String? = null,
    val lastErrorMeta: Long? = null,
    val lastAdded: Int = 0,
    val lastUpdated: Int = 0,
    val lastSkipped: Int = 0,
    val lastFailed: Int = 0,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "folder",
    indices = [
        Index(value = ["parentId"]),
        Index(value = ["nameNorm"]),
        Index(value = ["relPath"], unique = true)
    ]
)
data class FolderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val parentId: Long? = null,
    val docId: String,
    val name: String,
    val nameNorm: String,
    val relPath: String,
    val repoId: Long? = null,
    val lastScanAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "media_file",
    foreignKeys = [
        ForeignKey(
            entity = FolderEntity::class,
            parentColumns = ["id"],
            childColumns = ["folderId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["folderId"]),
        Index(value = ["nameNorm"]),
        Index(value = ["relPath"], unique = true),
        Index(value = ["isFavorite"])
    ]
)
data class MediaFileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val folderId: Long,
    val docId: String,
    val name: String,
    val nameNorm: String,
    val relPath: String,
    val kind: String,
    val mime: String,
    val sizeBytes: Long,
    val lastModified: Long,
    val indexedAt: Long = System.currentTimeMillis(),
    val isFavorite: Boolean = false
)

@Entity(
    tableName = "sync_record",
    primaryKeys = ["repoId", "remotePath"],
    indices = [Index(value = ["repoId", "localRelPath"])]
)
data class SyncRecordEntity(
    val repoId: Long,
    val remotePath: String,
    val blobSha: String,
    val remoteSize: Long,
    val localRelPath: String,
    val state: String,
    val failCount: Int = 0,
    val lastError: String? = null,
    val updatedAt: Long = System.currentTimeMillis()
)
