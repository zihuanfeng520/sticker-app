package app.stickerhub.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RepoUrlParserTest {

    @Test
    fun parsesStandardHttpsAndGitSuffixAndTreeBranch() {
        val r1 = RepoUrlParser.parse("https://github.com/octocat/stickers") as RepoUrlParseResult.Valid
        assertEquals("octocat", r1.owner)
        assertEquals("stickers", r1.repo)
        assertEquals(null, r1.branch)

        val r2 = RepoUrlParser.parse("https://github.com/octocat/stickers.git") as RepoUrlParseResult.Valid
        assertEquals("octocat", r2.owner)
        assertEquals("stickers", r2.repo)

        val r3 = RepoUrlParser.parse("https://github.com/octocat/stickers/tree/pack/v2") as RepoUrlParseResult.Valid
        assertEquals("pack/v2", r3.branch)

        val r4 = RepoUrlParser.parse("git@github.com:octocat/stickers.git") as RepoUrlParseResult.Valid
        assertEquals("octocat", r4.owner)
        assertEquals("stickers", r4.repo)
    }

    @Test
    fun rejectsInvalidUrls() {
        assertTrue(RepoUrlParser.parse("") is RepoUrlParseResult.Invalid)
        assertTrue(RepoUrlParser.parse("https://gitlab.com/a/b") is RepoUrlParseResult.Invalid)
        assertTrue(RepoUrlParser.parse("https://github.com/onlyowner") is RepoUrlParseResult.Invalid)
    }
}
