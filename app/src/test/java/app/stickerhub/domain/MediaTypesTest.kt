package app.stickerhub.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaTypesTest {

    @Test
    fun recognizesSupportedImagesGifsAndVideos() {
        assertEquals(MediaKind.IMAGE, MediaTypes.fromFileName("folder/Sticker.PNG")?.kind)
        assertEquals("image/png", MediaTypes.mimeForFileName("Sticker.PNG"))
        assertEquals(MediaKind.GIF, MediaTypes.fromFileName("dance.GIF")?.kind)
        assertEquals("image/gif", MediaTypes.mimeForFileName("dance.GIF"))
        assertEquals(MediaKind.VIDEO, MediaTypes.fromFileName("clip.mp4")?.kind)
        assertEquals("video/mp4", MediaTypes.mimeForFileName("clip.mp4"))
        assertNull(MediaTypes.fromFileName("README.md"))
        assertFalse(MediaTypes.isSupported("LICENSE"))
    }

    @Test
    fun checksApiLevelPreviewFallback() {
        assertFalse(MediaTypes.isPreviewSupported("photo.heic", 27))
        assertTrue(MediaTypes.isPreviewSupported("photo.heic", 28))
        assertFalse(MediaTypes.isPreviewSupported("photo.avif", 30))
        assertTrue(MediaTypes.isPreviewSupported("photo.avif", 31))
    }
}
