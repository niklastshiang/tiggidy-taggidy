package ng.tshia.tiggidytaggidy.emulator

import android.content.res.Resources
import android.os.Bundle
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import java.util.regex.Pattern

/** The app as its owner meets it: through the screen, and through the shell only from outside. */
class App {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val resources: Resources =
        instrumentation.context.packageManager.getResourcesForApplication(PACKAGE)

    val device: UiDevice = UiDevice.getInstance(instrumentation)

    init {
        // The app's progress bars never rest: a wait for an idle screen would hide how long the app
        // takes, or never end.
        Configurator.getInstance().waitForIdleTimeout = 0
    }

    /** The app's own text [name], in the language of the emulator. */
    fun text(name: String, vararg args: Any): String {
        val id = resources.getIdentifier(name, "string", PACKAGE)
        check(id != 0) { "the app has no text named $name" }
        return resources.getString(id, *args)
    }

    /** The app's own text [name] for [count] things. */
    fun plural(name: String, count: Int): String {
        val id = resources.getIdentifier(name, "plurals", PACKAGE)
        check(id != 0) { "the app has no plural named $name" }
        return resources.getQuantityString(id, count, count)
    }

    /** What shows the text [name]. */
    fun shown(name: String): BySelector = By.pkg(PACKAGE).text(text(name))

    /** What a screen reader calls [name], such as a button with an icon only. */
    fun described(name: String): BySelector = By.pkg(PACKAGE).desc(text(name))

    /** The card of the existing songs while it counts [songs] of them. */
    fun existingSongs(songs: Int): BySelector =
        By.pkg(PACKAGE)
            .text(Pattern.compile("^" + Pattern.quote(plural("existing_songs", songs)) + " .*"))

    fun sees(what: BySelector): Boolean = device.hasObject(what)

    /** Opens the app as a tap on its icon does: it comes back where it was, or starts. */
    fun open() {
        shell(
            "am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER " +
                "-f 0x10200000 -n $PACKAGE/.MainActivity",
        )
    }

    /** Starts the app by its name alone, as scripts/run.sh does: not the intent of its icon. */
    fun openByCommand() {
        shell("am start -n $PACKAGE/.MainActivity")
    }

    /** How many of the app's windows Android keeps on top of each other. */
    fun activities(): Int =
        Regex("\\* Hist +#\\d+: ActivityRecord\\{[^}]*$PACKAGE/\\.MainActivity")
            .findAll(shell("dumpsys activity activities"))
            .count()

    /** Leaves the app for the home screen and stays there for [millis]. */
    fun leave(millis: Long) {
        device.pressHome()
        check(device.wait(Until.gone(By.pkg(PACKAGE)), 10_000)) { "the app did not leave" }
        SystemClock.sleep(millis)
    }

    /** Runs [command] as adb's shell does; without quotes and pipes. */
    fun shell(command: String): String = device.executeShellCommand(command)

    /** Has the media index read [path] again: a file that came, or one that is gone. */
    fun index(path: String) {
        shell("content call --uri content://media --method scan_file --arg $path")
    }

    /**
     * Waits until [what] is on the screen and returns how long that took; fails after [limit]
     * milliseconds. [never] is looked for all the while and fails the test at once.
     */
    fun waitFor(why: String, what: BySelector, limit: Long, never: BySelector? = null): Long {
        val start = SystemClock.elapsedRealtime()
        while (true) {
            if (never != null && sees(never)) {
                throw AssertionError("$why: $never was shown")
            }
            val found = sees(what)
            val took = SystemClock.elapsedRealtime() - start
            if (took > limit) throw AssertionError("$why: not there after $limit ms: $what")
            if (found) {
                tell("$why: $took ms (limit $limit ms)")
                return took
            }
            SystemClock.sleep(50)
        }
    }

    /** Taps [what] as soon as it is there and rests. */
    fun tap(what: BySelector, limit: Long = PATIENCE) {
        with(what, limit) {
            rest(it)
            it.click()
        }
    }

    /**
     * Waits until [found] has kept its place for [STILL] milliseconds. A click goes to where the
     * thing was when it was looked up, and the bar grows for a moment after a change of place: a
     * tap meant for Settings led nowhere (CI, 2026-12-29). What never rests is tapped all the same
     * after [RESTLESS] milliseconds, and the output says so.
     */
    private fun rest(found: UiObject2) {
        val start = SystemClock.elapsedRealtime()
        var place = found.visibleBounds
        var since = start
        while (SystemClock.elapsedRealtime() - since < STILL) {
            if (SystemClock.elapsedRealtime() - start > RESTLESS) {
                tell("tapped while it moved, at $place")
                return
            }
            SystemClock.sleep(50)
            val now = found.visibleBounds
            if (now != place) {
                place = now
                since = SystemClock.elapsedRealtime()
            }
        }
    }

    /**
     * Types [text], letters, digits and spaces only, into the field [what], which has the focus,
     * and waits for [result]. Keys can be lost, for one when Android shows its own window while the
     * app gets write access to the songs: without the result the text is deleted and typed anew,
     * and the output says so.
     */
    fun type(what: BySelector, text: String, result: BySelector) {
        waitFor("the field", what, PATIENCE)
        val end = SystemClock.elapsedRealtime() + PATIENCE
        while (true) {
            shell("input text ${text.replace(" ", "%s")}")
            if (device.wait(Until.hasObject(result), 5_000)) return
            tell("typed '$text' without $result; windows on the screen: ${windows()}")
            if (SystemClock.elapsedRealtime() > end) {
                throw AssertionError("typed '$text' and never saw $result")
            }
            // To the end of the field, then as many deletions as it can need.
            shell("input keyevent 123" + " 67".repeat(text.length))
        }
    }

    /** Which programs have a window on the screen. */
    private fun windows(): String =
        instrumentation.uiAutomation.windows.mapNotNull { it.root?.packageName }.joinToString()

    /** Ends the app's process as Android's settings do. */
    fun end() {
        shell("am force-stop $PACKAGE")
    }

    /** Does [work] with [what]; once more when the screen was drawn anew in between. */
    private fun with(what: BySelector, limit: Long, work: (UiObject2) -> Unit) {
        val end = SystemClock.elapsedRealtime() + limit
        while (true) {
            val left = end - SystemClock.elapsedRealtime()
            val found =
                device.wait(Until.findObject(what), maxOf(left, 1))
                    ?: throw AssertionError("not there after $limit ms: $what")
            try {
                work(found)
                return
            } catch (e: StaleObjectException) {
                if (left <= 0) throw e
            }
        }
    }

    /** A line in the output of the run. */
    fun tell(line: String) {
        val status = Bundle()
        status.putString("stream", "\n  $line")
        instrumentation.sendStatus(0, status)
    }

    companion object {
        const val PACKAGE = "ng.tshia.tiggidytaggidy"

        /** How long a button or a field may be covered by Android's own window (see [type]). */
        private const val PATIENCE = 30_000L

        /** How long a thing keeps its place before a tap, and how long that is waited for. */
        private const val STILL = 300L
        private const val RESTLESS = 5_000L
    }
}
