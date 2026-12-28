package ng.tshia.tiggidytaggidy.library

import android.Manifest
import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/**
 * The number of songs the app would work on, read from the media index (SPEC-says-what-it-does 3):
 * a number only when the index answered; no answer is "unknown", never a guess and never zero.
 */
@RunWith(RobolectricTestRunner::class)
class MediaCountTest {
    private lateinit var provider: FakeMediaProvider
    private lateinit var source: MediaStoreSource
    private lateinit var context: Context

    @Before
    fun register() {
        provider = Robolectric.setupContentProvider(FakeMediaProvider::class.java, "media")
        context = ApplicationProvider.getApplicationContext()
        addPrimaryVolume(context)
        shadowOf(context as android.app.Application)
            .grantPermissions(Manifest.permission.READ_MEDIA_AUDIO)
        source = MediaStoreSource(context)
    }

    private fun row(id: Long, path: String?, mime: String?, pending: Int = 0) =
        arrayOf<Any?>(id, path, "s$id", mime, 1_000L, 1L, pending, 10L, 20L, 30L)

    @Test
    fun countsOnlyInScopeRows() {
        provider.cursorRows =
            listOf(
                row(1, "Music/", "audio/mpeg"),
                row(2, "Download/Albums/", "audio/flac"),
                row(3, "Music/Sub/", "audio/mp4"),
            )
        assertEquals(3, source.countInScope())
    }

    @Test
    fun pendingAndOutOfScopeRowsAreNotCounted() {
        provider.cursorRows =
            listOf(
                row(1, "Music/", "audio/mpeg"),
                // Pending: a file that is still being written.
                row(2, "Music/", "audio/mpeg", pending = 1),
                // Another folder, a ringtone, a podcast, a type the app does not write.
                row(3, "Ringtones/", "audio/mpeg"),
                row(4, "Podcasts/", "audio/mpeg"),
                row(5, "Music/", "audio/x-ms-wma"),
                row(6, "Music/", "video/mp4"),
                // Null columns read as empty: not in scope.
                row(7, null, null),
            )
        assertEquals(1, source.countInScope())
    }

    @Test
    fun anIndexWithNoSongsIsZeroAndNotUnknown() {
        provider.cursorRows = emptyList()
        assertEquals(0, source.countInScope())
    }

    @Test
    fun aNullCursorIsUnknownNotAnEmptyLibrary() {
        provider.cursorRows = listOf(row(1, "Music/", "audio/mpeg"))
        provider.answersWithoutCursor = true
        assertNull(source.countInScope())
    }

    @Test
    fun aMissingPermissionIsUnknownAndTheIndexIsNotAsked() {
        provider.cursorRows = listOf(row(1, "Music/", "audio/mpeg"))
        shadowOf(context as android.app.Application)
            .denyPermissions(Manifest.permission.READ_MEDIA_AUDIO)
        assertNull(source.countInScope())
        assertNull(provider.queryUri)
    }

    @Test
    fun readableIsThePermission() {
        assertTrue(source.readable())
        shadowOf(context as android.app.Application)
            .denyPermissions(Manifest.permission.READ_MEDIA_AUDIO)
        assertFalse(source.readable())
    }

    @Test
    fun oneSongIsReadByItsUriAndNoRowOrNoCursorIsNone() {
        val uri = Uri.parse("content://media/external_primary/audio/media/1")
        provider.cursorRows = listOf(row(1, "Music/", "audio/mpeg"))
        assertEquals(Song(uri, "Music/", "s1", "audio/mpeg", 1_000L, 1L), source.song(uri))
        assertEquals(uri, provider.queryUri)
        provider.cursorRows = emptyList()
        assertNull(source.song(uri))
        provider.answersWithoutCursor = true
        assertNull(source.song(uri))
    }

    @Test
    fun anExceptionOfTheProviderIsUnknown() {
        provider.cursorRows = listOf(row(1, "Music/", "audio/mpeg"))
        // A row that cannot be read (the id column holds text) ends the read with an exception.
        provider.cursorRows =
            listOf(
                arrayOf<Any?>("not a number", "Music/", "a", "audio/mpeg", 1L, 1L, 0, 1L, 1L, 1L),
            )
        assertNull(source.countInScope())
    }

    @Test
    fun theCountIsAskedOfAllRowsNotOnlyTheOnesChangedSince() {
        provider.cursorRows = listOf(row(1, "Music/", "audio/mpeg"))
        source.countInScope()
        assertNull(
            provider.queryArgs!!.getString(android.content.ContentResolver.QUERY_ARG_SQL_SELECTION),
        )
    }

    @Test
    fun theFoldersAreThoseOfTheSongsInScopeEachWithItsOwn() {
        provider.cursorRows =
            listOf(
                row(1, "Music/", "audio/mpeg"),
                row(2, "Music/Books/", "audio/mpeg"),
                row(3, "Music/Books/", "audio/flac"),
                row(4, "Podcasts/", "audio/mpeg"),
                row(5, "Download/", "audio/mpeg", pending = 1),
            )
        assertEquals(mapOf("Music/" to 1, "Music/Books/" to 2), source.folders())
        provider.cursorRows = emptyList()
        assertEquals(emptyMap<String, Int>(), source.folders())
        provider.answersWithoutCursor = true
        assertNull(source.folders())
    }
}
