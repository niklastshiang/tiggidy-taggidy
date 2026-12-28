package ng.tshia.tiggidytaggidy.emulator

import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/**
 * What the owner does with the app, over a large library (SPEC-emulator-tests.md). The journeys run
 * in the order of their names in one install: the first one sets the app up, the others find it set
 * up, and after a failure the next one starts the app anew. Every wait for the list has a limit,
 * and the time it took is in the output.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class JourneyTest {
    private val app = App()

    @get:Rule val evidence = Evidence(app)

    /** How many songs scripts/emulator.sh has put on the emulator. */
    private val songs = InstrumentationRegistry.getArguments().getString("songs")!!.toInt()

    private val list = app.existingSongs(songs)

    @Before
    fun wake() {
        app.device.wakeUp()
    }

    @Test
    fun t1_the_first_start_ends_in_a_list_of_all_songs() {
        app.openByCommand()
        Setup(app).walk()
        app.waitFor(
            "the first reading of $songs songs",
            list,
            FIRST_READING,
            never = app.shown("list_empty_none"),
        )
    }

    @Test
    fun t2_the_list_is_there_again_after_the_home_screen_while_the_app_works() {
        app.open()
        // Started by a command first and by its icon now, it is the same one (SPEC-app-shell, F24).
        SystemClock.sleep(2_000)
        assertEquals("windows of the app on top of each other", 1, app.activities())
        app.tap(app.described("sync_button"))
        app.tap(app.shown("sync_start"))
        for (away in listOf(1_000L, 5_000L, 20_000L)) {
            app.leave(away)
            app.open()
            app.waitFor("back after ${away / 1_000} s", list, RETURN)
        }
    }

    @Test
    fun t3_the_list_is_there_after_android_ended_the_app() {
        app.end()
        app.open()
        app.waitFor("a cold start", list, COLD_START, never = app.shown("list_empty_none"))
    }

    @Test
    fun t4_a_song_is_found_opened_and_left() {
        app.open()
        app.tap(app.described("search_button"))
        val oneHit = By.pkg(App.PACKAGE).text(app.plural("group_count", 1))
        app.type(app.described("search_hint"), "Testsong 0421", result = oneHit)
        // The row, not the search field, which says the same.
        app.tap(By.pkg(App.PACKAGE).clazz("android.widget.TextView").text("Testsong 0421"))
        app.waitFor("the song", app.described("song_back"), SCREEN)
        app.tap(app.described("song_back"))
        app.tap(app.described("search_close"))
        app.waitFor("the list after the search", list, SCREEN)
    }

    @Test
    fun t5_a_new_song_is_listed_when_the_app_comes_back() {
        app.open()
        app.waitFor("the list before the new song", list, COLD_START)
        // Too short for the look through all songs that the list began: the return comes while it
        // still runs, and the song has to be found all the same (SPEC-app-shell, F25).
        app.leave(1_000)
        app.shell("cp $STAGED/new-song.mp3 $NEW_SONG")
        app.index(NEW_SONG)
        app.open()
        app.waitFor("the new song", By.pkg(App.PACKAGE).text("Brand new song"), NEWS)
        app.waitFor("the count beside the new song", list, SCREEN)
    }

    @Test
    fun t6_deleted_songs_leave_the_list_and_its_count() {
        app.open()
        app.leave(1_000)
        for (n in 1..DELETED) {
            val path = "/storage/emulated/0/Music/testsong-%04d.mp3".format(n)
            app.shell("rm $path")
            app.index(path)
        }
        app.open()
        app.waitFor("the count without them", app.existingSongs(songs - DELETED), NEWS)
    }

    @Test
    fun t7_the_bar_leads_to_every_place_and_back_leads_to_the_songs() {
        app.open()
        for ((place, sign) in
            listOf(
                "place_suggestions" to "place_suggestions",
                "place_log" to "log_sub",
                "title_settings" to "title_settings",
            )) {
            app.tap(app.described(place))
            app.waitFor("the place $place", app.shown(sign), SCREEN)
        }
        app.device.pressBack()
        app.waitFor("the list after the settings", app.shown("list_title"), SCREEN)
        SystemClock.sleep(500)
    }

    /**
     * Limits in milliseconds. An emulator on a shared machine says nothing about the phone's speed:
     * they are far above what it takes there and catch what takes minutes, not what takes longer.
     */
    private companion object {
        const val FIRST_READING = 300_000L
        const val RETURN = 10_000L
        const val COLD_START = 30_000L
        const val SCREEN = 10_000L
        const val NEWS = 45_000L

        const val DELETED = 5
        const val STAGED = "/data/local/tmp/tiggidy"
        const val NEW_SONG = "/storage/emulated/0/Download/brand-new-song.mp3"
    }
}
