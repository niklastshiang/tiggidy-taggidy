package ng.tshia.tiggidytaggidy.shell.status

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import java.io.File
import ng.tshia.tiggidytaggidy.library.CheckInterval
import ng.tshia.tiggidytaggidy.library.JournalCounts
import ng.tshia.tiggidytaggidy.library.JournalFollowUp
import ng.tshia.tiggidytaggidy.library.JournalKind
import ng.tshia.tiggidytaggidy.library.JournalRow
import ng.tshia.tiggidytaggidy.library.JournalWhyNot
import ng.tshia.tiggidytaggidy.library.LibraryScheduler
import ng.tshia.tiggidytaggidy.shell.owner.PassState
import ng.tshia.tiggidytaggidy.shell.settings.ModelCondition
import ng.tshia.tiggidytaggidy.shell.settings.ModelGroup
import ng.tshia.tiggidytaggidy.shell.settings.ModelRow
import ng.tshia.tiggidytaggidy.shell.status.Known.Unknown
import ng.tshia.tiggidytaggidy.shell.status.Known.Value
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The section "What the app is doing" in native graphics, so that text has its real widths, in
 * English and German at font scale 1.0 and 2.0 (SPEC-status 14, 15): every text lays out whole and
 * inside the screen's width, with the fullest state (every job waiting, five rows, long names and
 * reasons) and with every fact unknown. The pictures go to `app/build/pictures/app-shell-82/`.
 */
abstract class StatusDetailsLayoutBase(private val lang: String) {
    @get:Rule val compose = createComposeRule()

    private val now = 5_000_000L

    private fun full() =
        StatusDetails(
            phone =
                PhoneDetails(
                    Value(false),
                    Value(18),
                    Value(false),
                    Value(NetworkKind.METERED),
                    Value(false),
                ),
            jobs =
                listOf(
                    JobDetail(
                        LibraryScheduler.TRIGGER_WORK,
                        Value(JobShown.ENQUEUED),
                        Value(emptyList()),
                    ),
                    JobDetail(
                        LibraryScheduler.PERIODIC_WORK,
                        Value(JobShown.ENQUEUED),
                        Value(emptyList()),
                        CheckInterval.HOUR_12,
                        now + 59 * 60_000L,
                    ),
                    JobDetail(
                        LibraryScheduler.FOLLOW_UP_WORK,
                        Value(JobShown.ENQUEUED),
                        Value(emptyList()),
                    ),
                    JobDetail(
                        LibraryScheduler.CHARGING_WORK,
                        Value(JobShown.ENQUEUED),
                        Value(listOf(JobWait.CHARGER)),
                    ),
                    JobDetail(
                        LibraryScheduler.LOOKUPS_WORK,
                        Value(JobShown.ENQUEUED),
                        Value(listOf(JobWait.CHARGER, JobWait.NETWORK)),
                    ),
                ),
            serviceAtWork = Value(true),
            journal =
                Value(
                    listOf(
                        // Started by the owner, nothing to do: its own heading, the cause on the
                        // last line.
                        JournalRow(
                            JournalKind.JOB,
                            1,
                            now - 500,
                            true,
                            "HandedOver",
                            "EMPTY",
                            0,
                            whyNot = JournalWhyNot.MANUAL,
                        ),
                        JournalRow(
                            JournalKind.JOB,
                            1,
                            now - 1_000,
                            true,
                            "HandedOver",
                            "BUDGET",
                            729,
                            JournalCounts(queued = 1_729),
                            JournalFollowUp.FOLLOW_UP,
                            null,
                            listOf("Cover Art Archive", "MusicBrainz genres"),
                        ),
                        JournalRow(
                            JournalKind.SERVICE,
                            1,
                            now - 2_000,
                            false,
                            "ended",
                            "BATTERY_LOW",
                        ),
                        JournalRow(JournalKind.SERVICE, 1, now - 3_000, false, "refused"),
                        JournalRow(
                            JournalKind.JOB,
                            1,
                            now - 4_000,
                            false,
                            "PermissionMissing",
                            whyNot = JournalWhyNot.PERMISSION_MISSING,
                        ),
                        JournalRow(
                            JournalKind.JOB,
                            1,
                            now - 5_000,
                            false,
                            "failed",
                            whyNot = JournalWhyNot.RUN_FAILED,
                        ),
                    ),
                ),
            workLeft = Value(729),
            left = Value(JournalCounts(729, 12, 3, 700, 650, 600, 5, 4)),
            waitingForApp = Value(4),
            pass = PassState.Ended(4),
            doors =
                Value(
                    listOf(
                        DoorDetail("MusicBrainz", DoorShown.OPEN),
                        DoorDetail("MusicBrainz genres", DoorShown.PROBING),
                        DoorDetail(
                            "AcoustID",
                            DoorShown.CLOSED,
                            "AcoustID: HTTP 429 (too many requests, try later)",
                        ),
                        DoorDetail("Cover Art Archive", DoorShown.CLOSED, null),
                        DoorDetail("LRCLIB", DoorShown.OPEN),
                    ),
                ),
        )

    private fun unknown() =
        StatusDetails(
            PhoneDetails(Unknown, Unknown, Unknown, Unknown, Unknown),
            listOf(
                    LibraryScheduler.TRIGGER_WORK,
                    LibraryScheduler.PERIODIC_WORK,
                    LibraryScheduler.FOLLOW_UP_WORK,
                    LibraryScheduler.CHARGING_WORK,
                    LibraryScheduler.LOOKUPS_WORK,
                )
                .map { JobDetail(it, Unknown, Unknown) },
            Unknown,
            Unknown,
            Unknown,
            Unknown,
            Unknown,
            PassState.NoneYet,
            Unknown,
        )

    private val models =
        listOf(
            ModelRow(ModelGroup.ALIGNER, 356_000_000, ModelCondition.Ready),
            ModelRow(
                ModelGroup.SEPARATION,
                85_000_000,
                ModelCondition.Partial(40_000_000, 85_000_000),
            ),
            ModelRow(ModelGroup.MOOD, 20_000_000, ModelCondition.Waiting),
            ModelRow(ModelGroup.GENRE, 300_000_000, ModelCondition.Missing),
        )

    private fun texts(
        node: SemanticsNode,
        into: MutableList<SemanticsNode> = mutableListOf(),
    ): List<SemanticsNode> {
        if (SemanticsActions.GetTextLayoutResult in node.config) into += node
        node.children.forEach { texts(it, into) }
        return into
    }

    private fun check(name: String, details: StatusDetails, scale: Float) {
        RuntimeEnvironment.setFontScale(scale)
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, scale)) {
                TiggidyTheme(darkTheme = false) {
                    Box(
                        Modifier.fillMaxWidth()
                            .padding(horizontal = 12.dp)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        StatusDetailsSection(details, models, now = now)
                    }
                }
            }
        }
        compose.waitForIdle()
        val nodes = texts(compose.onRoot(useUnmergedTree = true).fetchSemanticsNode())
        assertTrue("no texts in $name", nodes.size > 10)
        for (node in nodes) {
            val results = mutableListOf<TextLayoutResult>()
            assertTrue(node.config[SemanticsActions.GetTextLayoutResult].action!!(results))
            val layout = results.single()
            val text = layout.layoutInput.text.text
            assertFalse("\"$text\" is cut off", layout.didOverflowHeight)
            assertFalse("\"$text\" is ellipsized", layout.isLineEllipsized(layout.lineCount - 1))
            assertTrue(
                "\"$text\" is wider than the screen",
                node.boundsInRoot.right <= with(compose.density) { 412.dp.toPx() },
            )
            assertTrue("\"$text\" starts left of the screen", node.boundsInRoot.left >= 0f)
        }
        val image = compose.onRoot().captureToImage().asAndroidBitmap()
        val dir = File("build/pictures/app-shell-82").apply { mkdirs() }
        File(dir, "$lang-$name-scale${scale.toInt()}.png").outputStream().use {
            image.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        assertEquals(name, true, image.height > 40)
    }

    @Test fun theFullestStateIsWholeAtFontScaleOne() = check("full", full(), 1f)

    @Test fun theFullestStateIsWholeAtFontScaleTwo() = check("full", full(), 2f)

    @Test fun everyFactUnknownIsWholeAtFontScaleOne() = check("unknown", unknown(), 1f)

    @Test fun everyFactUnknownIsWholeAtFontScaleTwo() = check("unknown", unknown(), 2f)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h3200dp-xxhdpi")
class StatusDetailsLayoutEnglishTest : StatusDetailsLayoutBase("en")

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "de-w412dp-h3200dp-xxhdpi")
class StatusDetailsLayoutGermanTest : StatusDetailsLayoutBase("de")
