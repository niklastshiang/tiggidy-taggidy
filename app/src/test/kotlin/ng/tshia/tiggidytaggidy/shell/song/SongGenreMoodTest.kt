package ng.tshia.tiggidytaggidy.shell.song

import android.content.Context
import android.net.Uri
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.genremood.Field
import ng.tshia.tiggidytaggidy.genremood.FieldState
import ng.tshia.tiggidytaggidy.genremood.GenreMoodRecalled
import ng.tshia.tiggidytaggidy.genremood.GenreSource
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong
import ng.tshia.tiggidytaggidy.shell.settings.SettingsSnapshot
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The rows Genre and Mood: what the file says, where it came from, why there is none. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h2400dp-xhdpi")
class SongGenreMoodTest {
    @get:Rule val compose = createComposeRule()

    private fun row(genre: String?, mood: String?): IndexedSong =
        teardrop().copy(genre = genre, mood = mood)

    private fun build(
        row: IndexedSong,
        recalled: GenreMoodRecalled = GenreMoodRecalled(),
        ready: Boolean = true,
        settings: SettingsSnapshot = SettingsSnapshot(),
    ): SongState =
        SongStateBuilder(genreMood = { _, _ -> recalled }, moodModelsReady = { ready }) {
                _: Uri,
                _: FileStamp ->
                Memory.New
            }
            .build(
                row,
                Song(row.uri, "Music/", row.displayName, "audio/flac", 331_000L, 1L),
                false,
                settings,
            )

    private fun written(source: GenreSource, vararg genres: String) =
        GenreMoodRecalled(genre = Field(FieldState.Written, genres.toList(), source))

    private fun show(state: SongState) {
        compose.setContent { TiggidyTheme(darkTheme = false) { SongScreen(state, null, {}, {}) } }
        compose.waitForIdle()
    }

    // The state builder.

    @Test
    fun aGenreMusicBrainzGaveHasItsSource() {
        val state =
            build(
                row("Hardstyle; Frenchcore", null),
                written(GenreSource.MUSICBRAINZ, "Hardstyle", "Frenchcore"),
            )
        assertEquals(GenreSource.MUSICBRAINZ, state.genreMood.genreSource)
        assertEquals("Hardstyle; Frenchcore", state.tags.genre)
    }

    @Test
    fun aGenreHeardHasItsSource() {
        val state = build(row("Hardstyle", null), written(GenreSource.HEARD, "Hardstyle"))
        assertEquals(GenreSource.HEARD, state.genreMood.genreSource)
    }

    @Test
    fun aFoundGenreHasASourceOnlyWhileTheFileHoldsIt() {
        val found =
            GenreMoodRecalled(
                genre = Field.found(listOf("Hardstyle", "Frenchcore"), GenreSource.MUSICBRAINZ),
            )
        assertEquals(
            GenreSource.MUSICBRAINZ,
            build(row("Hardstyle; Frenchcore", null), found).genreMood.genreSource,
        )
        assertNull(build(row("Trip Hop", null), found).genreMood.genreSource)
        assertNull(build(row(null, null), found).genreMood.genreSource)
    }

    @Test
    fun aGenreTheAppDidNotWriteHasNoSource() {
        assertNull(build(row("Trip Hop", null)).genreMood.genreSource)
        val asked = GenreMoodRecalled(genre = Field.asked())
        assertNull(build(row("Trip Hop", null), asked).genreMood.genreSource)
        // Written, and the file has none now: nothing to say a source of.
        assertNull(
            build(row(null, null), written(GenreSource.HEARD, "Hardstyle")).genreMood.genreSource,
        )
    }

    @Test
    fun anEmptyFieldSaysWhyWhenTheMemoryKnows() {
        val opus = GenreMoodRecalled(Field.cannotBeHeard(), Field.cannotBeHeard())
        val damaged = GenreMoodRecalled(Field.nothingHeard(), Field.nothingHeard())
        val empty = row(null, null)
        assertEquals(NoneBecause.CANNOT_BE_HEARD, build(empty, opus).genreMood.genreWhy)
        assertEquals(NoneBecause.CANNOT_BE_HEARD, build(empty, opus).genreMood.moodWhy)
        assertEquals(NoneBecause.NOTHING_HEARD, build(empty, damaged).genreMood.genreWhy)
        assertEquals(NoneBecause.NOTHING_HEARD, build(empty, damaged).genreMood.moodWhy)
        assertNull(build(empty).genreMood.genreWhy)
        assertNull(build(empty).genreMood.moodWhy)
    }

    @Test
    fun aFieldWithAValueOrOffTheBarSaysNoReason() {
        val opus = GenreMoodRecalled(Field.cannotBeHeard(), Field.cannotBeHeard())
        assertEquals(GenreMoodView(), build(row("Trip Hop", "Calm"), opus, false).genreMood)
        val off = SettingsSnapshot(barItems = BarItem.entries - BarItem.SUBGENRE - BarItem.MOOD)
        assertEquals(GenreMoodView(), build(row(null, null), opus, false, off).genreMood)
    }

    @Test
    fun withoutTheModelsTheMoodSaysSo() {
        assertEquals(
            NoneBecause.NEEDS_MODELS,
            build(row(null, null), ready = false).genreMood.moodWhy,
        )
        // The genre does not need them: MusicBrainz can still give it.
        assertNull(build(row(null, null), ready = false).genreMood.genreWhy)
        // What the memory knows of the song comes first.
        val damaged = GenreMoodRecalled(mood = Field.nothingHeard())
        assertEquals(
            NoneBecause.NOTHING_HEARD,
            build(row(null, null), damaged, ready = false).genreMood.moodWhy,
        )
    }

    // The words of the moods.

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun theThirtyMoodsHaveAnEnglishWord() {
        assertEquals(30, MOOD_WORDS.size)
        for ((word, id) in MOOD_WORDS) assertEquals(word, context.getString(id))
    }

    @Test
    @Config(qualifiers = "de-w412dp-h2400dp-xhdpi")
    fun theThirtyMoodsHaveAGermanWord() {
        for ((word, id) in MOOD_WORDS) assertTrue(word, context.getString(id).isNotBlank())
        val shown = moodsShown("Energetic; Happy; Uplifting") { context.getString(it) }
        assertEquals(listOf("Energisch", "Fröhlich", "Erhebend"), shown)
        assertNotEquals("Dark", context.getString(MOOD_WORDS.getValue("Dark")))
    }

    @Test
    fun anUnknownWordPassesAndEveryJoinedValueIsTranslated() {
        val german = { id: Int -> "de:" + context.getString(id) }
        assertEquals(
            listOf("de:Energetic", "Brooding", "de:Dark", "aggressive"),
            moodsShown("Energetic; Brooding; Dark; aggressive", german),
        )
        assertEquals(emptyList<String>(), moodsShown(null, german))
        assertEquals(emptyList<String>(), moodsShown("", german))
    }

    // The screen.

    @Test
    fun theGenreShowsWhatTheFileSaysWithItsSourceLine() {
        show(
            build(
                row("Hardstyle; Frenchcore", "Happy; Party"),
                written(GenreSource.MUSICBRAINZ, "Hardstyle", "Frenchcore"),
            ),
        )
        compose.onNodeWithText("Hardstyle; Frenchcore").assertExists()
        compose.onNodeWithText("From MusicBrainz").assertExists()
        compose.onNodeWithText("Heard on this phone").assertDoesNotExist()
        compose.onNodeWithText("Happy").assertExists()
        compose.onNodeWithText("Party").assertExists()
    }

    @Test
    fun aHeardGenreSaysSo() {
        show(build(row("Hardstyle", "Aggressive"), written(GenreSource.HEARD, "Hardstyle")))
        compose.onNodeWithText("Heard on this phone").assertExists()
        compose.onNodeWithText("From MusicBrainz").assertDoesNotExist()
    }

    @Test
    fun theOwnersGenreHasNoSourceLine() {
        show(build(row("Trip Hop", "Brooding")))
        compose.onNodeWithText("Trip Hop").assertExists()
        compose.onNodeWithText("Brooding").assertExists()
        compose.onNodeWithText("From MusicBrainz").assertDoesNotExist()
        compose.onNodeWithText("Heard on this phone").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "de-w412dp-h2400dp-xhdpi")
    fun theGermanScreenTranslatesTheMoodsAndTheSource() {
        show(
            build(
                row("Hardstyle", "Happy; Energetic; Aggressive"),
                written(GenreSource.HEARD, "Hardstyle"),
            ),
        )
        compose.onNodeWithText("Auf diesem Telefon gehört").assertExists()
        compose.onNodeWithText("Fröhlich").assertExists()
        compose.onNodeWithText("Energisch").assertExists()
        compose.onNodeWithText("Aggressive").assertExists()
        compose.onNodeWithText("Happy").assertDoesNotExist()
    }

    @Test
    fun anOpusSongSaysItCannotBeHeard() {
        val opus = GenreMoodRecalled(Field.cannotBeHeard(), Field.cannotBeHeard())
        show(build(row(null, null), opus))
        compose.onNodeWithText("No genre").assertExists()
        compose
            .onNodeWithText("Opus files can’t be heard on the phone, and MusicBrainz knows none.")
            .assertExists()
        compose.onNodeWithText("No mood").assertExists()
        compose.onNodeWithText("Opus files can’t be heard on the phone.").assertExists()
        // The app cannot fill them: the pills are the outlined ones (the BPM's is still open).
        compose
            .onAllNodesWithContentDescription("Missing, cannot be filled in this version")
            .assertCountEquals(2)
    }

    @Test
    fun aDamagedSongSaysNothingWasHeard() {
        val damaged = GenreMoodRecalled(Field.nothingHeard(), Field.nothingHeard())
        show(build(row(null, null), damaged))
        compose
            .onNodeWithText("Nothing could be heard in this song, and MusicBrainz knows none.")
            .assertExists()
        compose.onNodeWithText("Nothing could be heard in this song.").assertExists()
    }

    @Test
    fun withoutTheModelsTheMoodSaysWhatItNeeds() {
        show(build(row("Trip Hop", null), ready = false))
        compose.onNodeWithText("None yet").assertExists()
        compose.onNodeWithText("Needs the genre and mood models").assertExists()
        compose.onNodeWithText("No genre").assertDoesNotExist()
    }

    @Test
    fun anEmptyFieldWithoutAReasonStaysMissing() {
        show(build(row("Trip Hop", null)))
        compose.onNodeWithText("None yet").assertDoesNotExist()
        compose.onNodeWithText("Needs the genre and mood models").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "de-w412dp-h2400dp-xhdpi")
    fun theGermanReasonsAreSaid() {
        val opus = GenreMoodRecalled(Field.cannotBeHeard(), Field.cannotBeHeard())
        show(build(row(null, null), opus))
        compose.onNodeWithText("Kein Genre").assertExists()
        compose
            .onNodeWithText(
                "Opus-Dateien kann das Telefon nicht anhören, und MusicBrainz kennt keins.",
            )
            .assertExists()
        compose.onNodeWithText("Keine Stimmung").assertExists()
    }

    @Test
    @Config(qualifiers = "de-w360dp-h2400dp-xhdpi")
    fun theLongestGermanMoodsWrapInsideTheRow() {
        show(build(row("Trip Hop", "Hoffnungsvoll; Inspirierend; Melancholisch")))
        for (word in listOf("Hoffnungsvoll", "Inspirierend", "Melancholisch")) {
            val bounds = compose.onNodeWithText(word).getBoundsInRoot()
            assertTrue(word, bounds.right <= 360.dp - 12.dp)
            assertTrue(word, bounds.left >= 12.dp)
        }
        compose.onAllNodesWithText("Hoffnungsvoll").assertCountEquals(1)
    }

    @Test
    @Config(qualifiers = "de-w360dp-h2400dp-xhdpi")
    fun theLongestGermanReasonFitsItsRow() {
        val reasons = GenreMoodRecalled(Field.nothingHeard(), Field.cannotBeHeard())
        show(build(row(null, null), reasons))
        val why = "In diesem Song war nichts zu hören, und MusicBrainz kennt kein Genre."
        val bounds = compose.onNodeWithText(why).getBoundsInRoot()
        assertTrue(bounds.right <= 360.dp - 12.dp)
        assertTrue(bounds.bottom - bounds.top >= 18.dp)
    }
}
