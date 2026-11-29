package ng.tshia.tiggidytaggidy.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScopeTest {
    @Test
    fun supportedMimeTypesAreExactlyTheSevenFromTheSpec() {
        assertEquals(
            setOf(
                "audio/mpeg",
                "audio/flac",
                "audio/ogg",
                "audio/opus",
                "audio/mp4",
                "audio/x-m4a",
                "audio/aac",
            ),
            SUPPORTED_MIME_TYPES,
        )
    }

    @Test
    fun everySupportedMimeTypeIsAccepted() {
        for (mime in SUPPORTED_MIME_TYPES) {
            assertTrue(mime, inScope("Music/", mime, isPending = false))
        }
    }

    @Test
    fun mimeTypeCaseDoesNotMatter() {
        assertTrue(inScope("Music/", "AUDIO/MPEG", isPending = false))
        assertTrue(inScope("Music/", "Audio/X-M4A", isPending = false))
    }

    @Test
    fun otherMimeTypesAreRejected() {
        for (mime in listOf("audio/wav", "video/mp4", "application/lrc", "")) {
            assertFalse(mime, inScope("Music/", mime, isPending = false))
        }
    }

    @Test
    fun pendingRowsAreRejectedEvenInScope() {
        assertFalse(inScope("Music/", "audio/mpeg", isPending = true))
        assertFalse(inScope("Download/", "audio/flac", isPending = true))
    }

    @Test
    fun musicAndDownloadFoldersAreAccepted() {
        for (path in
            listOf("Music/", "Music/Album/", "Music/A/B/C/", "Download/", "Download/sub/")) {
            assertTrue(path, inScope(path, "audio/mpeg", isPending = false))
        }
    }

    @Test
    fun otherFoldersAreRejected() {
        for (path in
            listOf("Musicals/", "Downloads/", "Podcasts/", "Documents/Music/", "", "music/")) {
            assertFalse(path, inScope(path, "audio/mpeg", isPending = false))
        }
    }

    @Test
    fun theVolumeDoesNotMatterBecauseInScopeTakesNoVolumeArgument() {
        // The same relative path on the internal volume and on an SD card is the same call.
        assertTrue(inScope("Music/Album/", "audio/mpeg", isPending = false))
    }
}
