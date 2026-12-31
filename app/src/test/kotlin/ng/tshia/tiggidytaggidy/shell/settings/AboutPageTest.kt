package ng.tshia.tiggidytaggidy.shell.settings

import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import java.io.File
import java.time.LocalDate
import ng.tshia.tiggidytaggidy.BuildConfig
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowBuild

/** The page "About" (SPEC-lively-look 8 to 11). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h3200dp-xhdpi")
class AboutPageTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun show(actions: PageActions = PageActions()) = compose.setContent {
        TiggidyTheme(darkTheme = false) {
            SettingsPage(SettingsPlace.ABOUT, everySetting(), actions, onBack = {})
        }
    }

    private fun opened(row: String): Uri? {
        compose.onNodeWithText(row).performScrollTo().performClick()
        return shadowOf(compose.activity).nextStartedActivity?.data
    }

    @Test
    fun theHeadNamesTheAppAndItsVersion() {
        show()
        compose.onNodeWithText("Tiggidy Taggidy").assertExists()
        compose.onNodeWithText("Version ${BuildConfig.VERSION_NAME}").assertExists()
    }

    @Test
    fun everyRowOpensItsPage() {
        show()
        val pages =
            mapOf(
                "Source code on GitHub" to "https://github.com/niklastshiang/tiggidy-taggidy",
                "Telegram channel" to "https://t.me/tshia_ng",
                "MusicBrainz" to "https://musicbrainz.org",
                "Cover Art Archive" to "https://coverartarchive.org",
                "LRCLIB" to "https://lrclib.net",
                "AcoustID" to "https://acoustid.org",
            )
        for ((row, page) in pages) assertEquals(page, opened(row).toString())
    }

    @Test
    fun aReportHasTheVersionAndThePhoneAndNothingElse() {
        ShadowBuild.setManufacturer("Google")
        ShadowBuild.setModel("Pixel 9 & more")
        ShadowBuild.setVersionRelease("17")
        show()
        val form = opened("Report a bug")!!
        assertEquals("/niklastshiang/tiggidy-taggidy/issues/new", form.path)
        assertEquals(setOf("body"), form.queryParameterNames)
        val facts =
            "Version: ${BuildConfig.VERSION_NAME}\nPhone: Google Pixel 9 & more\nAndroid: 17"
        assertEquals("---\n$facts", form.getQueryParameter("body")!!.trim())
    }

    @Test
    fun theNewsAndTheLicencesAreOpenedAndTheSwitchReports() {
        val done = mutableListOf<String>()
        show(
            PageActions(
                licences = { done += "licences" },
                whatIsNew = { done += "news" },
                newsWanted = { done += "wanted $it" },
            ),
        )
        for (row in listOf("Licences", "What is new", "News after an update")) {
            compose.onNodeWithText(row).performScrollTo().performClick()
        }
        assertEquals("licences news wanted ${!everySetting().newsWanted}", done.joinToString(" "))
    }

    @Test
    fun theTokensAreShownWithTheirDayAndWhatIsMissing() {
        show()
        compose.onNodeWithText("4.16 billion tokens").assertExists()
        compose.onNode(hasText("versions 1 to 15", true) and hasText("97 %", true)).assertExists()
        compose.onNode(hasText("December 31, 2026", true)).assertExists()
    }

    /** The figure is what the records say: never more, and as good as all of it (11). */
    @Test
    fun theTokensAreTheSumOfTheRecords() {
        var tokens = 0L
        var cached = 0L
        val files = File("../docs/usage").listFiles { file -> file.extension == "json" }
        for (file in files.orEmpty()) {
            val days = JSONObject(file.readText()).getJSONObject("days")
            for (day in days.keys()) {
                if (LocalDate.parse(day) > AiUsage.UNTIL) continue
                val models = days.getJSONObject(day).getJSONObject("models")
                for (model in models.keys()) {
                    val counts = models.getJSONObject(model)
                    for (kind in listOf("input", "output", "cache_read", "cache_write")) {
                        tokens += counts.optLong(kind)
                    }
                    cached += counts.optLong("cache_read")
                }
            }
        }
        // A record of an old day may still grow when a device's logs are read again.
        assertTrue("$tokens recorded", AiUsage.TOKENS in tokens * 95 / 100..tokens)
        assertTrue("$cached recorded", AiUsage.FROM_CACHE in cached * 95 / 100..cached)
    }
}
