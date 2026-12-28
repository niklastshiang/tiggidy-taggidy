package ng.tshia.tiggidytaggidy.shell.song

import android.content.Context
import android.net.Uri
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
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
        compose.setContent { TiggidyTheme(darkTheme = false) { SongScreen(state, null, {}) } }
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
        // The same genres in another order are not what the app wrote.
        assertNull(build(row("Frenchcore; Hardstyle", null), found).genreMood.genreSource)
        // Spaces around the separator do not matter.
        assertEquals(
            GenreSource.MUSICBRAINZ,
            build(row("Hardstyle;Frenchcore", null), found).genreMood.genreSource,
        )
    }

    @Test
    fun aWrittenGenreHasASourceOnlyWhileTheFileHoldsIt() {
        val memory = written(GenreSource.MUSICBRAINZ, "Hardstyle", "Frenchcore")
        assertEquals(
            GenreSource.MUSICBRAINZ,
            build(row("Hardstyle; Frenchcore", null), memory).genreMood.genreSource,
        )
        // After an undo back to the owner's own text, or any other change of the file.
        assertNull(build(row("Electronic", null), memory).genreMood.genreSource)
        assertNull(build(row("Trip Hop", null), memory).genreMood.genreSource)
        assertNull(build(row("Frenchcore; Hardstyle", null), memory).genreMood.genreSource)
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
    fun aTopCategoryAloneIsAnEmptyGenreByTheBarsReading() {
        val opus = GenreMoodRecalled(Field.cannotBeHeard(), Field.cannotBeHeard())
        val damaged = GenreMoodRecalled(Field.nothingHeard(), Field.nothingHeard())
        assertEquals(
            NoneBecause.CANNOT_BE_HEARD,
            build(row("Electronic", null), opus).genreMood.genreWhy,
        )
        assertEquals(
            NoneBecause.NOTHING_HEARD,
            build(row("Electronic", null), damaged).genreMood.genreWhy,
        )
        assertNull(build(row("Electronic", null)).genreMood.genreWhy)
        // A precise genre is not empty, whatever the memory says.
        assertNull(build(row("Hardstyle", null), opus).genreMood.genreWhy)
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
    fun theThirtyTwoMoodsHaveAnEnglishWord() {
        assertEquals(32, MOOD_WORDS.size)
        for ((word, id) in MOOD_WORDS) assertEquals(word, context.getString(id))
    }

    @Test
    @Config(qualifiers = "de-w412dp-h2400dp-xhdpi")
    fun theThirtyTwoMoodsHaveTheGermanWordOfTheSpike() {
        // spikes/genre-mood/jamendo.py GERMAN: the 30 and the two older ones, "Aggressive" and
        // "Relaxed".
        val german =
            mapOf(
                "Calm" to "Ruhig",
                "Cool" to "Cool",
                "Dark" to "Düster",
                "Deep" to "Tief",
                "Dramatic" to "Dramatisch",
                "Dream" to "Verträumt",
                "Emotional" to "Emotional",
                "Energetic" to "Energisch",
                "Epic" to "Episch",
                "Fun" to "Spaßig",
                "Funny" to "Witzig",
                "Groovy" to "Groovig",
                "Happy" to "Fröhlich",
                "Heavy" to "Schwer",
                "Hopeful" to "Hoffnungsvoll",
                "Inspiring" to "Inspirierend",
                "Love" to "Liebe",
                "Meditative" to "Meditativ",
                "Melancholic" to "Melancholisch",
                "Motivational" to "Motivierend",
                "Party" to "Party",
                "Positive" to "Positiv",
                "Powerful" to "Kraftvoll",
                "Relaxing" to "Entspannend",
                "Romantic" to "Romantisch",
                "Sad" to "Traurig",
                "Sexy" to "Sexy",
                "Soft" to "Sanft",
                "Upbeat" to "Beschwingt",
                "Uplifting" to "Erhebend",
                "Aggressive" to "Aggressiv",
                "Relaxed" to "Entspannt",
            )
        assertEquals(german, MOOD_WORDS.mapValues { context.getString(it.value) })
        val shown = moodsShown("Energetic; Happy; Uplifting") { context.getString(it) }
        assertEquals(listOf("Energisch", "Fröhlich", "Erhebend"), shown)
        assertNotEquals("Dark", context.getString(MOOD_WORDS.getValue("Dark")))
    }

    @Test
    fun anUnknownWordPassesAndEveryJoinedValueIsTranslated() {
        val german = { id: Int -> "de:" + context.getString(id) }
        assertEquals(
            listOf("de:Energetic", "Brooding", "de:Dark", "de:Aggressive"),
            moodsShown("Energetic; Brooding; Dark; Aggressive", german),
        )
        assertEquals(emptyList<String>(), moodsShown(null, german))
        assertEquals(emptyList<String>(), moodsShown(" ; ;", german))
        assertEquals(emptyList<String>(), moodsShown("", german))
    }

    @Test
    fun moodsAreReadWithOrWithoutSpacesAndInAnyCase() {
        val german = { id: Int -> "de:" + context.getString(id) }
        assertEquals(listOf("de:Happy", "de:Party"), moodsShown("happy;Party", german))
        assertEquals(listOf("de:Calm", "de:Dark"), moodsShown("  CALM  ;   dark ", german))
        assertEquals(listOf("Brooding", "de:Sad"), moodsShown("Brooding;sad", german))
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
        show(build(row("Hardstyle", "Brooding"), written(GenreSource.HEARD, "Hardstyle")))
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
                row("Hardstyle", "Happy; Energetic; Aggressive;relaxed"),
                written(GenreSource.HEARD, "Hardstyle"),
            ),
        )
        compose.onNodeWithText("Auf diesem Handy gehört").assertExists()
        compose.onNodeWithText("Fröhlich").assertExists()
        compose.onNodeWithText("Energisch").assertExists()
        compose.onNodeWithText("Aggressiv").assertExists()
        compose.onNodeWithText("Entspannt").assertExists()
        compose.onNodeWithText("Aggressive").assertDoesNotExist()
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
            .onAllNodesWithContentDescription(
                "Missing. The app tried and cannot add it for this file.",
            )
            .assertCountEquals(2)
    }

    @Test
    fun aDamagedSongSaysNothingWasHeard() {
        val damaged = GenreMoodRecalled(Field.nothingHeard(), Field.nothingHeard())
        show(build(row(null, null), damaged))
        compose
            .onNodeWithText("Too short or damaged to be heard, and MusicBrainz knows none.")
            .assertExists()
        compose.onNodeWithText("Too short or damaged to be heard.").assertExists()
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
                "Opus-Dateien kann das Handy nicht anhören, und MusicBrainz kennt kein Genre.",
            )
            .assertExists()
        compose.onNodeWithText("Keine Stimmung").assertExists()
    }

    @Test
    @Config(qualifiers = "de-w412dp-h2400dp-xhdpi")
    fun theGermanNothingHeardLinesSayWhatTheStateIs() {
        val damaged = GenreMoodRecalled(Field.nothingHeard(), Field.nothingHeard())
        show(build(row(null, null), damaged))
        compose
            .onNodeWithText(
                "Zu kurz oder beschädigt, um gehört zu werden, und MusicBrainz kennt kein Genre.",
            )
            .assertExists()
        compose.onNodeWithText("Zu kurz oder beschädigt, um gehört zu werden.").assertExists()
    }

    @Test
    fun aTopCategoryAloneKeepsItsValueAndSaysWhyTheGenreIsEmpty() {
        val opus = GenreMoodRecalled(genre = Field.cannotBeHeard())
        show(build(row("Electronic", null), opus))
        compose.onNodeWithText("Electronic").assertExists()
        compose.onNodeWithText("No genre").assertDoesNotExist()
        compose
            .onNodeWithText("Opus files can’t be heard on the phone, and MusicBrainz knows none.")
            .assertExists()
        // A settled reason: the pill is the outlined one (the mood's, with no models, is filled).
        compose
            .onAllNodesWithContentDescription(
                "Missing. The app tried and cannot add it for this file.",
            )
            .assertCountEquals(1)
    }

    @Test
    fun aTopCategoryAloneWithNoReasonKnownIsFillableAndSaysNothing() {
        show(build(row("Electronic", "Calm")))
        compose.onNodeWithText("Electronic").assertExists()
        // The genre's pill and the BPM's, which is still open.
        compose.onAllNodesWithContentDescription("Missing").assertCountEquals(2)
        compose
            .onAllNodesWithContentDescription(
                "Missing. The app tried and cannot add it for this file.",
            )
            .assertCountEquals(0)
    }

    @Test
    fun theMoodThatNeedsTheModelsKeepsTheFilledPill() {
        show(build(row("Trip Hop", null), ready = false))
        compose.onNodeWithText("Needs the genre and mood models").assertExists()
        // The mood's pill and the BPM's, which is still open.
        compose.onAllNodesWithContentDescription("Missing").assertCountEquals(2)
        compose
            .onAllNodesWithContentDescription(
                "Missing. The app tried and cannot add it for this file.",
            )
            .assertCountEquals(0)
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
        // They do not fit on one line: the chips wrap.
        val tops =
            listOf("Hoffnungsvoll", "Inspirierend", "Melancholisch").map {
                compose.onNodeWithText(it).getBoundsInRoot().top
            }
        assertTrue("$tops", tops.distinct().size > 1)
    }

    @Test
    @Config(qualifiers = "de-w360dp-h2400dp-xhdpi")
    fun theLongestGermanReasonFitsItsRow() {
        val reasons = GenreMoodRecalled(Field.nothingHeard(), Field.cannotBeHeard())
        show(build(row(null, null), reasons))
        val why = "Zu kurz oder beschädigt, um gehört zu werden, und MusicBrainz kennt kein Genre."
        val bounds = compose.onNodeWithText(why).getBoundsInRoot()
        assertTrue(bounds.right <= 360.dp - 12.dp)
        assertTrue(bounds.bottom - bounds.top >= 18.dp)
    }
}
