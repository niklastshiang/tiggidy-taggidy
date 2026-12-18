package ng.tshia.tiggidytaggidy.pipeline

import android.content.Context
import java.io.File
import ng.tshia.tiggidytaggidy.core.Edition
import ng.tshia.tiggidytaggidy.core.Identity
import ng.tshia.tiggidytaggidy.core.Release
import ng.tshia.tiggidytaggidy.core.Via
import ng.tshia.tiggidytaggidy.identify.IdentityMemory
import ng.tshia.tiggidytaggidy.identify.Recalled
import ng.tshia.tiggidytaggidy.library.Declined
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.library.Suggestions
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.index.SongIndex
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** The names and the album, year and track number that differ are kept by one call. */
@RunWith(RobolectricTestRunner::class)
class DiffersTest {
    @get:Rule val folder = TemporaryFolder()

    private val context: Context = RuntimeEnvironment.getApplication()
    private val db = QueueDatabase(context, null)
    private val suggestions by lazy { Suggestions(db, File(folder.root, "suggestions")) }
    private val identities = IdentityMemory(db)
    private val index = SongIndex(db)

    private val differs by lazy {
        val declined = Declined(db)
        Differs(
            NameDiffers(identities, suggestions, declined, index::get) { index.all() },
            TagDiffers(identities, suggestions, declined, null, index::get) { index.all() },
        )
    }

    @After fun tearDown() = db.close()

    /** Recognised by its sound as "Other" by "Band", on the album of its file, in 2001. */
    private val heardWithAnotherYear =
        Recalled.Found(
            Identity(
                "r",
                "Other",
                "Band",
                Release("x", "g", "Album", 2001u, 7u),
                Via.FINGERPRINT,
                emptyList(),
                editions = listOf(Edition(2001u, 7u, false)),
            ),
        )

    private fun items(uri: android.net.Uri, stamp: ng.tshia.tiggidytaggidy.library.FileStamp) =
        suggestions.of(uri, stamp).map { it.item }.toSet()

    @Test
    fun oneSyncKeepsTheNameAndTheYearThatDiffer() {
        val row = TestRows.complete(1)
        index.put(row)
        identities.remember(row.uri, row.stamp, heardWithAnotherYear)
        assertTrue(differs.sync(row.uri))
        assertEquals(setOf(SuggestionItem.NAME, SuggestionItem.YEAR), items(row.uri, row.stamp))
        assertFalse(differs.sync(row.uri))
    }

    @Test
    fun theSyncOfTheStartTellsTheListOnceForBoth() {
        val rows = (1..2).map { TestRows.complete(it).also(index::put) }
        rows.forEach { identities.remember(it.uri, it.stamp, heardWithAnotherYear) }
        var told = 0
        differs.syncAll { told++ }
        assertEquals(1, told)
        rows.forEach {
            assertEquals(setOf(SuggestionItem.NAME, SuggestionItem.YEAR), items(it.uri, it.stamp))
        }
        differs.syncAll { told++ }
        assertEquals(1, told)
    }
}
