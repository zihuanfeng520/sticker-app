package app.stickerhub.data.github

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateCheckerTest {

    @Test
    fun detectsNewerSemverTags() {
        assertTrue(AppUpdateChecker.isNewerVersion("v1.3.0", "1.2.0"))
        assertTrue(AppUpdateChecker.isNewerVersion("v2.0.0", "1.9.9"))
        assertTrue(AppUpdateChecker.isNewerVersion("1.2.1", "1.2.0"))
        assertFalse(AppUpdateChecker.isNewerVersion("v1.3.0", "1.3.0"))
        assertFalse(AppUpdateChecker.isNewerVersion("v1.2.9", "1.3.0"))
    }
}
