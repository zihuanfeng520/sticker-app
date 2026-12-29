package app.stickerhub.data.github

import app.stickerhub.domain.AppError
import app.stickerhub.domain.AppErrorException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

class GitHubClient {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    suspend fun getRepoMetadata(
        owner: String,
        repo: String,
        token: String?
    ): GitHubRepoMetadata = withContext(Dispatchers.IO) {
        val url = "$API_BASE/repos/$owner/$repo"
        val req = baseRequest(url, token)
            .header("Accept", ACCEPT_JSON)
            .build()
        executeChecked(req, hasToken = !token.isNullOrBlank()) { response ->
            val body = response.body.string()
            json.decodeFromString(GitHubRepoMetadata.serializer(), body)
        }
    }

    suspend fun getLatestCommitSha(
        owner: String,
        repo: String,
        branch: String,
        token: String?,
        etag: String?
    ): CommitCheckResult = withContext(Dispatchers.IO) {
        val encodedBranch = encodePathSegments(branch)
        val url = "$API_BASE/repos/$owner/$repo/commits/$encodedBranch"
        val builder = baseRequest(url, token)
            .header("Accept", ACCEPT_SHA)
        if (!etag.isNullOrBlank()) {
            builder.header("If-None-Match", etag)
        }
        try {
            client.newCall(builder.build()).execute().use { response ->
                if (response.code == 304) {
                    return@withContext CommitCheckResult.NotModified
                }
                if (!response.isSuccessful) {
                    throw mapHttpError(response, hasToken = !token.isNullOrBlank())
                }
                val sha = response.body.string().trim()
                val newEtag = response.header("ETag")
                CommitCheckResult.HeadCommit(sha = sha, etag = newEtag)
            }
        } catch (e: AppErrorException) {
            throw e
        } catch (e: Throwable) {
            throw mapNetworkException(e)
        }
    }

    /**
     * Queries GitHub Compare Commits API for incremental diff between [baseSha] and [headSha].
     * Returns [CompareDiffResult.FallbackToFullTree] whenever the base commit is unreachable
     * (e.g. force-push/GC), history diverged, or the change set hits GitHub's 300-file cap.
     */
    suspend fun compareCommits(
        owner: String,
        repo: String,
        baseSha: String,
        headSha: String,
        token: String?
    ): CompareDiffResult = withContext(Dispatchers.IO) {
        val url = "$API_BASE/repos/$owner/$repo/compare/$baseSha...$headSha"
        val req = baseRequest(url, token)
            .header("Accept", ACCEPT_JSON)
            .build()
        val hasToken = !token.isNullOrBlank()
        try {
            client.newCall(req).execute().use { response ->
                if (response.code == 404 || response.code == 422) {
                    return@withContext CompareDiffResult.FallbackToFullTree
                }
                if (!response.isSuccessful) {
                    throw mapHttpError(response, hasToken = hasToken)
                }
                val body = response.body.string()
                val dto = json.decodeFromString(GitHubCompareResponse.serializer(), body)
                val files = dto.files ?: return@withContext CompareDiffResult.FallbackToFullTree
                if (dto.status !in setOf("ahead", "identical") || files.size >= COMPARE_MAX_FILES) {
                    return@withContext CompareDiffResult.FallbackToFullTree
                }
                CompareDiffResult.Incremental(files)
            }
        } catch (e: AppErrorException) {
            throw e
        } catch (e: Throwable) {
            throw mapNetworkException(e)
        }
    }

    /**
     * Fetches the full blob tree for [commitSha]. If GitHub marks the recursive response as
     * truncated, automatically falls back to level-by-level tree traversal (Spec Section 6.5).
     */
    suspend fun getFullTree(
        owner: String,
        repo: String,
        commitSha: String,
        token: String?
    ): List<GitHubTreeEntry> = withContext(Dispatchers.IO) {
        val recursive = fetchTree(owner, repo, commitSha, token, recursive = true)
        if (!recursive.truncated) {
            return@withContext recursive.tree
        }

        val collected = ArrayList<GitHubTreeEntry>()
        val queue = ArrayDeque<Pair<String, String>>() // (treeSha, prefix)
        queue.add(commitSha to "")
        var visitedTrees = 0

        while (queue.isNotEmpty()) {
            coroutineContext.ensureActive()
            visitedTrees++
            if (visitedTrees > MAX_FALLBACK_TREE_REQUESTS) {
                throw AppErrorException(AppError.RepoTooLarge)
            }
            val (sha, prefix) = queue.removeFirst()
            val level = fetchTree(owner, repo, sha, token, recursive = false)
            for (entry in level.tree) {
                val fullPath = if (prefix.isEmpty()) entry.path else "$prefix/${entry.path}"
                when (entry.type) {
                    "blob" -> collected.add(entry.copy(path = fullPath))
                    "tree" -> queue.add(entry.sha to fullPath)
                }
            }
        }
        collected
    }

    private suspend fun fetchTree(
        owner: String,
        repo: String,
        treeSha: String,
        token: String?,
        recursive: Boolean
    ): GitHubTreeResponse = withContext(Dispatchers.IO) {
        val suffix = if (recursive) "?recursive=1" else ""
        val url = "$API_BASE/repos/$owner/$repo/git/trees/$treeSha$suffix"
        val req = baseRequest(url, token)
            .header("Accept", ACCEPT_JSON)
            .build()
        executeChecked(req, hasToken = !token.isNullOrBlank()) { response ->
            val body = response.body.string()
            json.decodeFromString(GitHubTreeResponse.serializer(), body)
        }
    }

    /**
     * Downloads a blob by commit SHA to [targetFile].
     * Uses raw.githubusercontent.com first; if a token is present and raw returns 404,
     * falls back to the Git Blob API with Accept: application/vnd.github.raw.
     */
    suspend fun downloadFile(
        owner: String,
        repo: String,
        commitSha: String,
        remotePath: String,
        blobSha: String,
        token: String?,
        targetFile: File
    ): Long = withContext(Dispatchers.IO) {
        val encodedPath = encodePathSegments(remotePath)
        val rawUrl = "$RAW_BASE/$owner/$repo/$commitSha/$encodedPath"
        val rawReq = Request.Builder()
            .url(rawUrl)
            .header("User-Agent", USER_AGENT)
            .apply {
                if (!token.isNullOrBlank()) {
                    header("Authorization", "Bearer $token")
                }
            }
            .build()

        val hasToken = !token.isNullOrBlank()
        try {
            client.newCall(rawReq).execute().use { response ->
                if (response.isSuccessful) {
                    return@withContext streamToFileAndCheckLfs(response, targetFile)
                }
                if (response.code == 404 && hasToken && blobSha.isNotBlank()) {
                    // Fallback to Git Blob raw endpoint
                    return@withContext downloadBlobRaw(owner, repo, blobSha, token, targetFile)
                }
                throw mapHttpError(response, hasToken = hasToken)
            }
        } catch (e: AppErrorException) {
            throw e
        } catch (e: Throwable) {
            throw mapNetworkException(e)
        }
    }

    private suspend fun downloadBlobRaw(
        owner: String,
        repo: String,
        blobSha: String,
        token: String?,
        targetFile: File
    ): Long {
        val url = "$API_BASE/repos/$owner/$repo/git/blobs/$blobSha"
        val req = baseRequest(url, token)
            .header("Accept", ACCEPT_RAW)
            .build()
        return executeChecked(req, hasToken = !token.isNullOrBlank()) { response ->
            streamToFileAndCheckLfs(response, targetFile)
        }
    }

    private suspend fun streamToFileAndCheckLfs(response: Response, targetFile: File): Long {
        val body = response.body
        var totalBytes = 0L
        val headBuffer = ByteArray(LFS_SNIFF_BYTES)
        var headRead = 0
        try {
            body.byteStream().use { input ->
                FileOutputStream(targetFile).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buffer)
                        if (read == -1) break
                        if (headRead < LFS_SNIFF_BYTES) {
                            val toCopy = minOf(read, LFS_SNIFF_BYTES - headRead)
                            System.arraycopy(buffer, 0, headBuffer, headRead, toCopy)
                            headRead += toCopy
                        }
                        output.write(buffer, 0, read)
                        totalBytes += read
                    }
                    output.flush()
                }
            }
        } catch (e: IOException) {
            targetFile.delete()
            if (isNoSpaceException(e)) {
                throw AppErrorException(AppError.StorageFull, e)
            }
            throw AppErrorException(AppError.DiskWriteFailed, e)
        }

        if (totalBytes in 1..512 && headRead > 0) {
            val headText = String(headBuffer, 0, headRead, Charsets.UTF_8)
            if (headText.startsWith("version https://git-lfs.github.com/spec/")) {
                targetFile.delete()
                throw AppErrorException(AppError.LfsUnsupported)
            }
        }
        return totalBytes
    }

    private inline fun <T> executeChecked(
        request: Request,
        hasToken: Boolean,
        parser: (Response) -> T
    ): T {
        return try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw mapHttpError(response, hasToken)
                }
                parser(response)
            }
        } catch (e: AppErrorException) {
            throw e
        } catch (e: Throwable) {
            throw mapNetworkException(e)
        }
    }

    private fun baseRequest(url: String, token: String?): Request.Builder {
        return Request.Builder()
            .url(url)
            .header("X-GitHub-Api-Version", API_VERSION)
            .header("User-Agent", USER_AGENT)
            .apply {
                if (!token.isNullOrBlank()) {
                    header("Authorization", "Bearer $token")
                }
            }
    }

    private fun mapHttpError(response: Response, hasToken: Boolean): AppErrorException {
        val code = response.code
        val remaining = response.header("X-RateLimit-Remaining")?.toLongOrNull()
        val resetEpoch = response.header("X-RateLimit-Reset")?.toLongOrNull()
        val retryAfter = response.header("Retry-After")?.toLongOrNull()

        val error = when {
            code == 401 -> AppError.TokenInvalid
            code == 429 || (code == 403 && remaining == 0L) -> {
                val effectiveReset = resetEpoch
                    ?: retryAfter?.let { (System.currentTimeMillis() / 1000L) + it }
                AppError.RateLimited(effectiveReset)
            }
            code == 403 -> if (hasToken) AppError.RepoNotFoundWithToken else AppError.RepoNotFoundNoToken
            code == 404 -> if (hasToken) AppError.RepoNotFoundWithToken else AppError.RepoNotFoundNoToken
            else -> AppError.Unknown
        }
        return AppErrorException(error)
    }

    private fun mapNetworkException(e: Throwable): AppErrorException {
        val error = when (e) {
            is SocketTimeoutException -> AppError.Timeout
            is UnknownHostException -> AppError.NetworkUnavailable
            is IOException -> if (isNoSpaceException(e)) AppError.StorageFull else AppError.NetworkUnavailable
            else -> AppError.Unknown
        }
        return AppErrorException(error, e)
    }

    private fun isNoSpaceException(e: Throwable): Boolean {
        var cur: Throwable? = e
        while (cur != null) {
            val msg = cur.message?.lowercase() ?: ""
            if ("enospc" in msg || "no space left" in msg) return true
            cur = cur.cause
        }
        return false
    }

    companion object {
        private const val API_BASE = "https://api.github.com"
        private const val RAW_BASE = "https://raw.githubusercontent.com"
        private const val API_VERSION = "2022-11-28"
        private const val USER_AGENT = "StickerHub-Android/1.0"
        private const val ACCEPT_JSON = "application/vnd.github+json"
        private const val ACCEPT_SHA = "application/vnd.github.sha"
        private const val ACCEPT_RAW = "application/vnd.github.raw"
        private const val LFS_SNIFF_BYTES = 64
        private const val MAX_FALLBACK_TREE_REQUESTS = 500
        private const val COMPARE_MAX_FILES = 300

        /**
         * Percent-encodes each path segment using UTF-8, encoding space as %20 (never '+').
         */
        fun encodePathSegments(path: String): String {
            return path.split('/').joinToString("/") { segment ->
                percentEncodeUtf8Segment(segment)
            }
        }

        private fun percentEncodeUtf8Segment(segment: String): String {
            val bytes = segment.toByteArray(Charsets.UTF_8)
            val sb = StringBuilder(bytes.size * 2)
            for (b in bytes) {
                val unsigned = b.toInt() and 0xFF
                val isUnreserved =
                    (unsigned in 'A'.code..'Z'.code) ||
                        (unsigned in 'a'.code..'z'.code) ||
                        (unsigned in '0'.code..'9'.code) ||
                        unsigned == '-'.code ||
                        unsigned == '_'.code ||
                        unsigned == '.'.code ||
                        unsigned == '~'.code
                if (isUnreserved) {
                    sb.append(unsigned.toChar())
                } else {
                    sb.append('%')
                    sb.append(HEX_CHARS[unsigned ushr 4])
                    sb.append(HEX_CHARS[unsigned and 0x0F])
                }
            }
            return sb.toString()
        }

        private const val HEX_CHARS = "0123456789ABCDEF"
    }
}
