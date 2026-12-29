package app.stickerhub.domain

import androidx.annotation.StringRes
import app.stickerhub.R
import kotlin.math.ceil

sealed class AppError(
    val code: String,
    @param:StringRes val messageRes: Int
) {
    data object NetworkUnavailable : AppError("NETWORK_UNAVAILABLE", R.string.error_network_unavailable)
    data object WifiRequired : AppError("WIFI_REQUIRED", R.string.error_wifi_required)
    data object Timeout : AppError("TIMEOUT", R.string.error_timeout)
    data object TokenInvalid : AppError("TOKEN_INVALID", R.string.error_token_invalid)
    data object TokenMissing : AppError("TOKEN_MISSING", R.string.error_token_missing)
    data object RepoNotFoundNoToken : AppError("REPO_NOT_FOUND_NO_TOKEN", R.string.error_repo_not_found_no_token)
    data object RepoNotFoundWithToken : AppError("REPO_NOT_FOUND_WITH_TOKEN", R.string.error_repo_not_found_with_token)
    data class RateLimited(val resetEpochSeconds: Long?) : AppError("RATE_LIMITED", R.string.error_rate_limited) {
        fun minutesUntilReset(nowEpochSeconds: Long = System.currentTimeMillis() / 1000L): Int {
            val reset = resetEpochSeconds ?: return 60
            val diff = (reset - nowEpochSeconds).coerceAtLeast(60L)
            return ceil(diff / 60.0).toInt().coerceAtLeast(1)
        }
    }
    data object StorageFull : AppError("STORAGE_FULL", R.string.error_storage_full)
    data object PermissionLost : AppError("PERMISSION_LOST", R.string.error_permission_lost)
    data object DiskWriteFailed : AppError("DISK_WRITE_FAILED", R.string.error_disk_write)
    data object RepoTooLarge : AppError("REPO_TOO_LARGE", R.string.error_repo_too_large)
    data object LfsUnsupported : AppError("LFS_UNSUPPORTED", R.string.error_lfs_unsupported)
    data object SizeMismatch : AppError("SIZE_MISMATCH", R.string.error_size_mismatch)
    data object Cancelled : AppError("CANCELLED", R.string.error_cancelled)
    data object Unknown : AppError("UNKNOWN", R.string.error_unknown)

    companion object {
        fun fromCode(code: String?, resetEpochSeconds: Long? = null): AppError = when (code) {
            NetworkUnavailable.code -> NetworkUnavailable
            WifiRequired.code -> WifiRequired
            Timeout.code -> Timeout
            TokenInvalid.code -> TokenInvalid
            TokenMissing.code -> TokenMissing
            RepoNotFoundNoToken.code -> RepoNotFoundNoToken
            RepoNotFoundWithToken.code -> RepoNotFoundWithToken
            "RATE_LIMITED" -> RateLimited(resetEpochSeconds)
            StorageFull.code -> StorageFull
            PermissionLost.code -> PermissionLost
            DiskWriteFailed.code -> DiskWriteFailed
            RepoTooLarge.code -> RepoTooLarge
            LfsUnsupported.code -> LfsUnsupported
            SizeMismatch.code -> SizeMismatch
            Cancelled.code -> Cancelled
            else -> Unknown
        }
    }
}

class AppErrorException(val appError: AppError, cause: Throwable? = null) : Exception(appError.code, cause)
