package ng.tshia.tiggidytaggidy.shell.song

import android.net.Uri
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import ng.tshia.tiggidytaggidy.core.Identity
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.core.Release
import ng.tshia.tiggidytaggidy.core.Via
import ng.tshia.tiggidytaggidy.cover.CoverRecalled
import ng.tshia.tiggidytaggidy.identify.Recalled
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong
import ng.tshia.tiggidytaggidy.shell.settings.SettingsSnapshot
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The song view's card of how the song was recognised and what happened to its cover (app-shell-39;
 * SPEC-identify, app-shell; SPEC-cover rule 5; drawing `release3/Song.dc.html`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h3200dp-xhdpi")
class SongFactsTest {
    @get:Rule val compose = createComposeRule()

    private var identity: Recalled = Recalled.New
    private var cover: CoverRecalled = CoverRecalled.New
    private val asked = mutableListOf<FileStamp>()

    private val builder =
        SongStateBuilder(
            identity = { _, stamp ->
                asked += stamp
                identity
            },
            cover = { _, _ -> cover },
        ) { _: Uri, _: FileStamp ->
            Memory.New
        }

    private fun state(row: IndexedSong = teardrop()) =
        builder.build(
            row,
            Song(row.uri, "Music/", row.displayName, "audio/flac", 331_000L, 1L),
            false,
            SettingsSnapshot(),
        )

    private val gravity =
        Identity(
            "rec",
            "Gravity",
            "Josh Woodward",
            Release("rel", "group", "Dirty Wings", 2007u, 4u),
            Via.TEXT,
            emptyList(),
        )

    @Test
    fun aSongNotAskedAboutYetHasNoFacts() {
        assertEquals(emptyList<SongFact>(), state().facts)
    }

    @Test
    fun theMemoriesAreAskedForTheFileAsItIs() {
        val row = teardrop()
        state(row)
        assertEquals(listOf(row.stamp), asked)
    }

    @Test
    fun aRecognisedSongNamesHowAndWhat() {
        identity = Recalled.Found(gravity)
        assertEquals(
            listOf(SongFact.Recognised(Via.TEXT, "Gravity · Josh Woodward · Dirty Wings (2007)")),
            state().facts,
        )
    }

    @Test
    fun aSongRecognisedOnlyOnSamplersHasNoAlbumInItsLine() {
        identity = Recalled.Found(gravity.copy(release = null, via = Via.BOTH))
        assertEquals(
            listOf(SongFact.Recognised(Via.BOTH, "Gravity · Josh Woodward")),
            state().facts,
        )
    }

    @Test
    fun aSongRecognisedByItsSoundSaysWhatItsTitleTagSaid() {
        identity = Recalled.Found(gravity.copy(via = Via.FINGERPRINT))
        val row = teardrop().copy(title = "Track 04")
        assertEquals(
            listOf(
                SongFact.Recognised(
                    Via.FINGERPRINT,
                    "Gravity · Josh Woodward · Dirty Wings (2007)",
                    tagSaid = "Track 04",
                ),
            ),
            state(row).facts,
        )
        // The same title, or none, is not worth a sentence.
        assertEquals(
            null,
            (state(row.copy(title = "gravity")).facts[0] as SongFact.Recognised).tagSaid,
        )
        assertEquals(null, (state(row.copy(title = null)).facts[0] as SongFact.Recognised).tagSaid)
    }

    @Test
    fun aSongNotFoundOrUnsureSaysSo() {
        identity = Recalled.NotFound(1u, 20_000)
        assertEquals(listOf(SongFact.NotRecognised), state().facts)
        identity = Recalled.Unsure("the sound and the tags name different recordings")
        assertEquals(listOf(SongFact.Unsure(UnsureWhy.SOUND_AND_TAGS_DIFFER)), state().facts)
        identity = Recalled.Unsure("a recording matches only without the version in brackets")
        assertEquals(listOf(SongFact.Unsure(UnsureWhy.ONLY_WITHOUT_VERSION)), state().facts)
        identity = Recalled.Unsure("something new")
        assertEquals(listOf(SongFact.Unsure(UnsureWhy.OTHER)), state().facts)
    }

    @Test
    fun aReplacedCoverAndAWrongOneThatStaysAreNamed() {
        identity = Recalled.Found(gravity)
        cover = CoverRecalled.Done("Free Music Sampler Vol. 2 (2011)")
        assertEquals(
            SongFact.CoverReplaced("Free Music Sampler Vol. 2 (2011)"),
            state().facts.last(),
        )
        cover = CoverRecalled.FromAnotherRelease("Free Music Sampler Vol. 2 (2011)")
        assertEquals(
            SongFact.CoverFromAnother("Free Music Sampler Vol. 2 (2011)"),
            state().facts.last(),
        )
        cover = CoverRecalled.StandIn("Dirty Wings (2007)")
        assertEquals(SongFact.CoverStandIn("Dirty Wings (2007)"), state().facts.last())
        // A cover found where there was none, or kept by the owner, needs no line.
        for (quiet in listOf(CoverRecalled.Done(null), CoverRecalled.KeptByOwner)) {
            cover = quiet
            assertEquals(1, state().facts.size)
        }
    }

    private var shown: MutableState<List<SongFact>>? = null

    /** Shows the song with [facts]; a second call changes the facts of the screen shown. */
    private fun show(vararg facts: SongFact) {
        shown?.let {
            it.value = facts.toList()
            return
        }
        val facts = mutableStateOf(facts.toList()).also { shown = it }
        val song = songState(teardrop())
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                SongScreen(song.copy(facts = facts.value), null, {})
            }
        }
    }

    @Test
    fun theCardSaysHowTheSongWasRecognisedAndWhatHappenedToItsCover() {
        show(
            SongFact.Recognised(Via.TEXT, "Gravity · Josh Woodward · Dirty Wings (2007)"),
            SongFact.CoverReplaced("Free Music Sampler Vol. 2 (2011)"),
        )
        compose.onNodeWithText("Recognised by its tags").assertExists()
        compose
            .onNodeWithText("MusicBrainz: Gravity · Josh Woodward · Dirty Wings (2007)")
            .assertExists()
        compose.onNodeWithText("Cover replaced").assertExists()
        compose.onNodeWithText("It was the one of Free Music Sampler Vol. 2 (2011).").assertExists()
    }

    @Test
    fun theSoundAndBothHaveTheirOwnWords() {
        show(
            SongFact.Recognised(Via.FINGERPRINT, "Gravity · Josh Woodward", tagSaid = "Track 04"),
            SongFact.CoverFromAnother("Free Music Sampler Vol. 2 (2011)"),
        )
        compose.onNodeWithText("Recognised by its sound").assertExists()
        compose
            .onNodeWithText("AcoustID: Gravity · Josh Woodward. The title tag said “Track 04”.")
            .assertExists()
        compose.onNodeWithText("Cover from Free Music Sampler Vol. 2 (2011)").assertExists()
        compose
            .onNodeWithText("The archive has no cover for this song’s release, so this one stays.")
            .assertExists()
        show(
            SongFact.Recognised(Via.BOTH, "Gravity · Josh Woodward"),
            SongFact.CoverStandIn("Dirty Wings (2007)"),
        )
        compose.onNodeWithText("Cover from Dirty Wings (2007)").assertExists()
        compose
            .onNodeWithText(
                "There was no cover for this song’s own album, so the app took this one.",
            )
            .assertExists()
        compose.onNodeWithText("Recognised by its sound and its tags").assertExists()
    }

    @Test
    @Config(qualifiers = "de")
    fun notRecognisedSaysInGermanWhereStartOverIs() {
        show(SongFact.NotRecognised)
        compose
            .onNodeWithText(
                "Keine Aufnahme bei MusicBrainz passt zu Titel, Interpret und Länge. „Neu beginnen“ im Menü fragt erneut.",
            )
            .assertExists()
    }

    @Test
    fun notRecognisedAndUnsureSayWhy() {
        show(SongFact.NotRecognised)
        compose.onNodeWithText("Not recognised").assertExists()
        compose
            .onNodeWithText(
                "No recording at MusicBrainz matches the title, artist and length. “Start over” in the menu asks again.",
            )
            .assertExists()
        show(SongFact.Unsure(UnsureWhy.SOUND_AND_TAGS_DIFFER))
        compose.onNodeWithText("Not recognised for sure").assertExists()
        compose
            .onNodeWithText("The sound and the tags name different songs. Nothing was written.")
            .assertExists()
        show(SongFact.Unsure(UnsureWhy.ONLY_WITHOUT_VERSION))
        compose
            .onNodeWithText(
                "A recording matches only without the version in brackets. Nothing was written.",
            )
            .assertExists()
    }

    @Test
    fun onlyASongThatIsNotSurelyRecognisedCanBeAssigned() {
        val facts = mutableStateOf(listOf<SongFact>(SongFact.NotRecognised))
        val offered = mutableStateOf(true)
        var assigned = 0
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                FactsCard(facts.value, if (offered.value) ({ assigned++ }) else null)
            }
        }
        compose.onNodeWithText("Assign song").performClick()
        facts.value = listOf(SongFact.Unsure(UnsureWhy.OTHER), SongFact.CoverReplaced("LP"))
        compose.onNodeWithText("Assign song").performClick()
        assertEquals(2, assigned)
        offered.value = false
        compose.onNodeWithText("Assign song").assertDoesNotExist()
        offered.value = true
        facts.value = listOf(SongFact.Recognised(Via.TEXT, "A · B"))
        compose.onNodeWithText("Assign song").assertDoesNotExist()
    }
}
