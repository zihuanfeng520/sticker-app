package app.stickerhub.data.github

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class GitHubRepoMetadata(
    val name: String = "",
    @SerialName("default_branch") val defaultBranch: String = "main",
    @SerialName("private") val isPrivate: Boolean = false
)

@Serializable
data class GitHubTreeResponse(
    val sha: String = "",
    val tree: List<GitHubTreeEntry> = emptyList(),
    val truncated: Boolean = false
)

@Serializable
data class GitHubTreeEntry(
    val path: String,
    val mode: String = "",
    val type: String = "",
    val sha: String = "",
    val size: Long = 0L
)

sealed interface CommitCheckResult {
    data object NotModified : CommitCheckResult
    data class HeadCommit(val sha: String, val etag: String?) : CommitCheckResult
}
