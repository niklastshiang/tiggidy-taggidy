package ng.tshia.tiggidytaggidy.shell

import android.content.Context
import android.graphics.Bitmap
import android.provider.Settings
import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.toSize
import ng.tshia.tiggidytaggidy.shell.list.ListScreen
import ng.tshia.tiggidytaggidy.shell.list.ListState
import ng.tshia.tiggidytaggidy.shell.list.mainState
import ng.tshia.tiggidytaggidy.shell.parts.COVER_START
import ng.tshia.tiggidytaggidy.shell.parts.CoverFlight
import ng.tshia.tiggidytaggidy.shell.parts.CoverFrame
import ng.tshia.tiggidytaggidy.shell.parts.FlightPhase
import ng.tshia.tiggidytaggidy.shell.parts.LANDING_WAIT_MS
import ng.tshia.tiggidytaggidy.shell.parts.SETTLED
import ng.tshia.tiggidytaggidy.shell.parts.between
import ng.tshia.tiggidytaggidy.shell.parts.centreSquare
import ng.tshia.tiggidytaggidy.shell.parts.settling
import ng.tshia.tiggidytaggidy.shell.song.SONG_SCROLL
import ng.tshia.tiggidytaggidy.shell.song.SongScreen
import ng.tshia.tiggidytaggidy.shell.song.songState
import ng.tshia.tiggidytaggidy.shell.song.teardrop
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** A picture of one colour, [width] by [height]. */
internal fun picture(color: Int, width: Int = 8, height: Int = 8): ImageBitmap =
    Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        .apply { eraseColor(color) }
        .asImageBitmap()

/**
 * The shell with the real list (`mainState()`: "Blinding Lights" is a card with a cover, "Tilidin"
 * one without) and the real song view, which shows [cover]; [song] replaces the song view.
 */
@Composable
internal fun FlightShell(
    navigator: Navigator,
    flight: CoverFlight,
    cover: ImageBitmap?,
    thumbnail: ImageBitmap?,
    song: (@Composable () -> Unit)? = null,
    list: ListState = mainState(),
) {
    TiggidyTheme(darkTheme = false) {
        TiggidyShell(
            navigator,
            setup = {},
            list = { onTop ->
                ListScreen(
                    list,
                    { thumbnail },
                    onOpenSong = { navigator.open(Destination.Song(it)) },
                    onOpenSettings = {},
                    onToggleFilter = {},
                    onToggleExisting = {},
                    onFix = {},
                    onCancel = {},
                    onStartSync = {},
                    onTop = onTop,
                )
            },
            song = { destination, _ ->
                if (song != null) {
                    song()
                } else {
                    SongScreen(
                        songState(teardrop().copy(uri = destination.uri)),
                        cover,
                        onBack = {},
                        onRetry = {},
                    )
                }
            },
            settings = {},
            flight = flight,
        )
    }
}

/**
 * Opening a song (SPEC-expressive-look, 21): the cover's way from its row into the song view and
 * back, with the test clock; who starts it and who does not.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-xhdpi")
class CoverFlightTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val context: Context = RuntimeEnvironment.getApplication()
    private val flight = CoverFlight()
    private val navigator = Navigator(listOf(Destination.List))
    private val song = Destination.Song(TestRows.uri(2))

    private fun show(song: (@Composable () -> Unit)? = null, list: ListState = mainState()) =
        compose.setContent {
            FlightShell(navigator, flight, picture(BLUE, 40, 30), picture(RED), song, list)
        }

    private fun removeAnimations() =
        Settings.Global.putFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            0f,
        )

    /** The cover of row [index] in the list ("Blinding Lights" is the second card), uncut. */
    private fun rowCover(index: Int): Rect {
        val node =
            compose
                .onAllNodesWithTag(COVER_START, useUnmergedTree = true)
                .fetchSemanticsNodes()[index]
        return Rect(node.positionInRoot, node.size.toSize())
    }

    private fun viewCover(): Rect = compose.onNodeWithTag("cover").fetchSemanticsNode().boundsInRoot

    private fun frames(n: Int) = repeat(n) { compose.mainClock.advanceTimeByFrame() }

    /** Taps the row and goes on until the cover is on its way; says where the row's cover was. */
    private fun tapAndFly(title: String = "Blinding Lights", index: Int = 1): Rect {
        val from = rowCover(index)
        compose.mainClock.autoAdvance = false
        compose.onNodeWithText(title).clickTopLeft()
        var waited = 0
        while (flight.frame(0f) == null && waited++ < 10) frames(1)
        return from
    }

    private fun assertNear(expected: Rect, actual: Rect, by: Float = 2f) {
        val off =
            listOf(
                expected.left - actual.left,
                expected.top - actual.top,
                expected.right - actual.right,
                expected.bottom - actual.bottom,
            )
        assertTrue("expected $expected, was $actual", off.all { it in -by..by })
    }

    private fun back() = compose.runOnUiThread {
        compose.activity.onBackPressedDispatcher.onBackPressed()
    }

    @Test
    fun aFrameFollowsTheSpringPastTheEndAndItsCornersStopAtZero() {
        val from = CoverFrame(Rect(100f, 400f, 200f, 500f), 20f, 20f)
        val to = CoverFrame(Rect(0f, 0f, 800f, 800f), 0f, 80f)
        assertEquals(CoverFrame(Rect(50f, 200f, 500f, 650f), 10f, 50f), between(from, to, 0.5f))
        val past = between(from, to, 1.1f)
        assertNear(Rect(-10f, -40f, 860f, 830f), past.rect, by = 0.01f)
        assertEquals(0f, past.top)
        assertEquals(86f, past.bottom, 0.01f)
    }

    @Test
    fun theSpringComesToRestWithinAThousandthOfTheWay() {
        // Material's springs end a hundredth before the target: some 10 px of a cover's way.
        val fine = settling(spring<Float>(0.8f, 200f))
        assertEquals(spring(0.8f, 200f, SETTLED), fine)
        val other = tween<Float>(100)
        assertSame(other, settling(other))
    }

    @Test
    fun aPictureIsCutToTheSquareInItsMiddle() {
        assertEquals(IntRect(IntOffset(5, 0), IntSize(30, 30)), centreSquare(40, 30))
        assertEquals(IntRect(IntOffset(0, 10), IntSize(30, 30)), centreSquare(30, 50))
    }

    @Test
    fun aTapSendsTheCoverFromItsRowIntoTheSongView() {
        show()
        val from = tapAndFly()
        assertEquals(FlightPhase.OPENING, flight.phase)
        val first = flight.frame(0f)
        assertNotNull(first)
        assertNear(from, first!!.rect)
        // The card's cover has 26 dp corners, at 2 px a dp.
        assertEquals(52f, first.top)
        assertEquals(52f, first.bottom)
        // Neither the row nor the view draws the cover while it is on its way.
        assertTrue(flight.hides(song.uri))
        assertFalse(flight.hides(TestRows.uri(1)))
        frames(6)
        val later = flight.frame(0f)!!
        assertTrue("grew: $later", later.rect.width > first.rect.width)
        assertTrue("rose: $later", later.rect.top < first.rect.top)
        assertTrue("its top corners shrink: $later", later.top < first.top)
        var last = later
        var waited = 0
        while (flight.phase == FlightPhase.OPENING && waited++ < 300) {
            flight.frame(0f)?.let { last = it }
            frames(1)
        }
        assertEquals(FlightPhase.REST, flight.phase)
        assertNull(flight.frame(0f))
        assertFalse(flight.hides(song.uri))
        assertNear(viewCover(), last.rect)
        // The view's cover: square corners at the top, 44 dp at the bottom.
        assertEquals(0f, last.top, 1f)
        assertEquals(88f, last.bottom, 1f)
    }

    @Test
    fun theSongViewComesInOverTheListWhileTheCoverIsOnItsWay() {
        show()
        tapAndFly()
        assertTrue(flight.opening)
        assertTrue("alpha ${flight.screenAlpha}", flight.screenAlpha < 0.5f)
        compose.mainClock.advanceTimeBy(3_000)
        assertFalse(flight.opening)
        assertEquals(1f, flight.screenAlpha)
    }

    @Test
    fun withAnimationsRemovedTheSongIsSimplyThere() {
        removeAnimations()
        show()
        compose.mainClock.autoAdvance = false
        compose.onNodeWithText("Blinding Lights").clickTopLeft()
        frames(2)
        assertEquals(FlightPhase.IDLE, flight.phase)
        assertNull(flight.frame(0f))
        assertEquals(1f, flight.screenAlpha)
        compose.onNodeWithTag("cover").assertExists()
    }

    @Test
    fun aSongThatIsOpenedWithoutATapStartsNothing() {
        // Who can start a flight: the owner's tap on a row. The app opening a song does not.
        show()
        compose.mainClock.autoAdvance = false
        compose.runOnUiThread { navigator.open(song) }
        frames(3)
        assertEquals(FlightPhase.IDLE, flight.phase)
        assertNull(flight.frame(0f))
        back()
        frames(3)
        assertEquals(FlightPhase.IDLE, flight.phase)
        assertNull(flight.frame(0f))
    }

    @Test
    fun aBackSendsTheCoverBackIntoItsRow() {
        show()
        val row = tapAndFly()
        compose.mainClock.advanceTimeBy(3_000)
        val view = viewCover()
        back()
        frames(2)
        assertEquals(FlightPhase.RETURNING, flight.phase)
        assertTrue(flight.hides(song.uri))
        // The back's exit drives it: at its start the cover is the view's, at its end the row's.
        val start = flight.frame(0f)!!
        assertNear(view, start.rect)
        assertEquals(88f, start.bottom)
        assertEquals(52f, flight.frame(1f)!!.top)
        // The list under the song comes to rest during the exit; the cover lands on its row.
        var end = start
        var waited = 0
        while (flight.phase == FlightPhase.RETURNING && waited++ < 100) {
            end = flight.frame(1f)!!
            frames(1)
        }
        assertNear(row, end.rect, by = 12f)
        assertEquals(FlightPhase.IDLE, flight.phase)
        assertNull(flight.frame(0.5f))
        assertFalse(flight.hides(song.uri))
        assertEquals(listOf<Destination>(Destination.List), navigator.entries)
    }

    @Test
    fun aBackGestureSendsTheCoverBackFromWhereTheShrunkenScreenShowsIt() {
        show()
        tapAndFly()
        compose.mainClock.advanceTimeBy(3_000)
        val view = viewCover()
        val dispatcher = compose.activity.onBackPressedDispatcher
        compose.runOnUiThread {
            dispatcher.dispatchOnBackStarted(BackEventCompat(0.1f, 0.5f, 0f, 0))
            dispatcher.dispatchOnBackProgressed(BackEventCompat(0.1f, 0.5f, 1f, 0))
        }
        frames(2)
        // During the gesture the cover stays in its screen.
        assertEquals(FlightPhase.REST, flight.phase)
        compose.runOnUiThread { dispatcher.onBackPressed() }
        frames(2)
        assertEquals(FlightPhase.RETURNING, flight.phase)
        assertEquals(view.width * (1f - SHRINK), flight.frame(0f)!!.rect.width, 2f)
        compose.mainClock.advanceTimeBy(1_000)
        assertEquals(FlightPhase.IDLE, flight.phase)
    }

    @Test
    fun theCoverLandsWhereItsRowIsWhenTheListHasComeToRest() {
        // Seen on the Pixel 6, 2026-12-04: during a back the list under the song is itself moved
        // to the left and comes back; the cover flew to where the row was at the start of the
        // exit, a fifth of the width beside its place, and jumped at the end.
        show()
        val row = tapAndFly()
        compose.mainClock.advanceTimeBy(3_000)
        val dispatcher = compose.activity.onBackPressedDispatcher
        compose.runOnUiThread {
            dispatcher.dispatchOnBackStarted(BackEventCompat(0.1f, 0.5f, 0f, 0))
            dispatcher.dispatchOnBackProgressed(BackEventCompat(0.1f, 0.5f, 0.02f, 0))
        }
        frames(2)
        compose.runOnUiThread { dispatcher.onBackPressed() }
        frames(1)
        var landing: Rect? = null
        var waited = 0
        while (flight.phase == FlightPhase.RETURNING && waited++ < 100) {
            landing = flight.frame(1f)!!.rect
            frames(1)
        }
        assertNotNull(landing)
        assertNear(row, landing!!, by = 12f)
    }

    @Test
    fun withAnimationsRemovedTheBackSendsNothing() {
        show()
        tapAndFly()
        compose.mainClock.advanceTimeBy(3_000)
        removeAnimations()
        back()
        frames(2)
        assertEquals(FlightPhase.REST, flight.phase)
        assertNull(flight.frame(0f))
        compose.mainClock.advanceTimeBy(1_000)
        assertEquals(FlightPhase.IDLE, flight.phase)
    }

    @Test
    @Config(qualifiers = "w412dp-h400dp-xhdpi")
    fun aCoverThatWasScrolledAwayDoesNotFlyBack() {
        // A short screen without the progress card: the first card is on it, and the song view
        // is long enough to scroll its cover away.
        show(list = mainState().copy(progress = null))
        tapAndFly("Teardrop", index = 0)
        compose.mainClock.advanceTimeBy(3_000)
        compose.onNodeWithTag(SONG_SCROLL).performSemanticsAction(SemanticsActions.ScrollBy) {
            val _ = it(0f, 5_000f)
        }
        compose.mainClock.advanceTimeBy(2_000)
        assertTrue("bottom ${viewCover().bottom}", viewCover().bottom <= 0f)
        back()
        frames(2)
        assertEquals(FlightPhase.REST, flight.phase)
        assertNull(flight.frame(0f))
    }

    @Test
    fun aBackOnTheWayInEndsTheWayInAtOnce() {
        show()
        tapAndFly()
        frames(3)
        back()
        frames(1)
        // The way in is over: the view is there, and the cover flies back from where it is.
        assertEquals(1f, flight.screenAlpha)
        assertFalse(flight.opening)
        compose.mainClock.advanceTimeBy(3_000)
        assertEquals(FlightPhase.IDLE, flight.phase)
        assertEquals(1f, flight.screenAlpha)
        assertEquals(listOf<Destination>(Destination.List), navigator.entries)
    }

    @Test
    fun aViewThatDoesNotSayWhereItsCoverIsIsThereAfterTheWait() {
        show(song = { Text("a song") })
        compose.mainClock.autoAdvance = false
        compose.onNodeWithText("Blinding Lights").clickTopLeft()
        frames(3)
        assertEquals(FlightPhase.OPENING, flight.phase)
        assertNull(flight.frame(0f))
        assertFalse(flight.hides(song.uri))
        compose.mainClock.advanceTimeBy(LANDING_WAIT_MS + 50)
        assertEquals(FlightPhase.REST, flight.phase)
        assertEquals(1f, flight.screenAlpha)
        compose.onNodeWithText("a song").assertExists()
        // Nothing to fly back to either.
        back()
        frames(2)
        assertNull(flight.frame(0f))
    }

    private companion object {
        const val RED = 0xFFFF0000.toInt()
        const val BLUE = 0xFF0000FF.toInt()
    }
}
