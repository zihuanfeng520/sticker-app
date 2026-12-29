package app.stickerhub.domain

sealed interface RepoUrlParseResult {
    data class Valid(
        val owner: String,
        val repo: String,
        val branch: String?,
        val canonicalUrl: String
    ) : RepoUrlParseResult

    data object Invalid : RepoUrlParseResult
}

object RepoUrlParser {

    private val OWNER_REGEX = Regex("^[A-Za-z0-9](?:[A-Za-z0-9-]{0,37}[A-Za-z0-9])?$")
    private val REPO_REGEX = Regex("^[A-Za-z0-9._-]{1,100}$")
    private val SSH_REGEX = Regex("^git@github\\.com:([^/]+)/([^/]+?)(?:\\.git)?/?$", RegexOption.IGNORE_CASE)
    private val HTTPS_REGEX = Regex(
        "^(?:https?://)?(?:www\\.)?github\\.com/([^/]+)/([^/?#]+?)(?:\\.git)?(?:/tree/([^?#]+))?/?(?:[?#].*)?$",
        RegexOption.IGNORE_CASE
    )

    fun parse(rawInput: String): RepoUrlParseResult {
        val input = rawInput.trim()
        if (input.isEmpty()) return RepoUrlParseResult.Invalid

        SSH_REGEX.matchEntire(input)?.let { match ->
            val owner = match.groupValues[1]
            val repo = match.groupValues[2]
            return buildValid(owner, repo, null)
        }

        HTTPS_REGEX.matchEntire(input)?.let { match ->
            val owner = match.groupValues[1]
            val repo = match.groupValues[2]
            val branch = match.groupValues[3].trim().trimEnd('/').ifEmpty { null }
            return buildValid(owner, repo, branch)
        }

        return RepoUrlParseResult.Invalid
    }

    private fun buildValid(owner: String, repo: String, branch: String?): RepoUrlParseResult {
        if (!OWNER_REGEX.matches(owner)) return RepoUrlParseResult.Invalid
        if (!REPO_REGEX.matches(repo) || repo == "." || repo == "..") return RepoUrlParseResult.Invalid
        val canonical = "https://github.com/$owner/$repo"
        return RepoUrlParseResult.Valid(
            owner = owner,
            repo = repo,
            branch = branch,
            canonicalUrl = canonical
        )
    }
}
