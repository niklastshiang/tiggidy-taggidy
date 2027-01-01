package ng.tshia.tiggidytaggidy.shell.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createComposeRule
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.backup.HEAD
import ng.tshia.tiggidytaggidy.backup.RestoreLeft
import ng.tshia.tiggidytaggidy.identify.KeyStanding
import ng.tshia.tiggidytaggidy.shell.backup.BackupActions
import ng.tshia.tiggidytaggidy.shell.backup.BackupPage
import ng.tshia.tiggidytaggidy.shell.backup.BackupState
import ng.tshia.tiggidytaggidy.shell.setup.Fix
import ng.tshia.tiggidytaggidy.shell.setup.SetupStep
import ng.tshia.tiggidytaggidy.shell.setup.StepStatus
import ng.tshia.tiggidytaggidy.shell.theme.ColourSource
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import ng.tshia.tiggidytaggidy.shell.update.UpdateState
import ng.tshia.tiggidytaggidy.update.releaseOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * What can be tapped on a page of the settings is found by the search on that page
 * (SPEC-settings-search 11). When this fails for a new setting, it belongs into `SettingsList.kt`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h4000dp-xhdpi")
class SettingsListTest {
    @get:Rule val compose = createComposeRule()

    private var place by mutableStateOf(SettingsPlace.BAR)
    private var state by mutableStateOf(everySetting())

    private fun restored() =
        BackupState(
            keyThere = true,
            left = RestoreLeft(HEAD, emptyList(), emptyList(), connect = false),
        )

    private fun texts(node: SemanticsNode) =
        node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }

    /** The first text of everything on the page that takes a tap. */
    private fun tappable(): List<String> =
        compose
            .onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick))
            .fetchSemanticsNodes()
            .mapNotNull { texts(it).firstOrNull() }

    private fun everythingIsFound() {
        var resources = RuntimeEnvironment.getApplication().resources
        compose.setContent {
            resources = LocalResources.current
            TiggidyTheme(darkTheme = false) {
                Column {
                    // The backup has a page of its own: with a key to save, a restore to undo.
                    if (place == SettingsPlace.BACKUP) {
                        BackupPage(restored(), BackupActions(), onBack = {})
                    } else {
                        PlaceContent(place, state, PageActions(), details = doing())
                    }
                }
            }
        }
        // Each state offers buttons the other hides: a key to connect or to remove, models to
        // download or to delete.
        val open =
            everySetting()
                .copy(
                    models = lyricsModels(ModelCondition.Missing),
                    genreMood = ModelSection(rows = lyricsModels(ModelCondition.Missing)),
                    acoustId = AcoustIdView(KeyStanding.Connected("Q2f")),
                    colours = ColourSource.OWN,
                    updates = UpdateState(wanted = true, allowed = false),
                    requirements = SetupStep.entries.map { StepStatus(it, false, Fix.AppSettings) },
                )
        var seen = 0
        val found = UpdateState(found = releaseOf("15.1"))
        val states =
            listOf(everySetting(), open) +
                listOf(found, found.copy(allowed = false)).map { everySetting().copy(updates = it) }
        for (shown in states) {
            state = shown
            // "Folders" is a page of folders, whose names are not searched (10).
            for (page in SettingsPlace.entries - SettingsPlace.LEAVE_OUT) {
                place = page
                compose.waitForIdle()
                val all =
                    settingsList.filter { it.offered(shown) }.map { it to it.texts(resources) }
                for (text in tappable()) {
                    val pages = findSettings(typedWords(text), all) { it.place }.map { it.place }
                    assertTrue("\"$text\" on $page is found only on $pages", page in pages)
                    seen++
                }
            }
        }
        assertTrue("only $seen things to tap", seen > 60)
    }

    @Test fun everythingThatTakesATapIsFoundInEnglish() = everythingIsFound()

    @Test
    @Config(qualifiers = "de-w412dp-h4000dp-xhdpi")
    fun everythingThatTakesATapIsFoundInGerman() = everythingIsFound()

    @Test
    @Config(qualifiers = "es-w412dp-h4000dp-xhdpi")
    fun everythingThatTakesATapIsFoundInSpanish() = everythingIsFound()

    @Test
    @Config(qualifiers = "fr-w412dp-h4000dp-xhdpi")
    fun everythingThatTakesATapIsFoundInFrench() = everythingIsFound()

    @Test
    @Config(qualifiers = "it-w412dp-h4000dp-xhdpi")
    fun everythingThatTakesATapIsFoundInItalian() = everythingIsFound()

    @Test
    @Config(qualifiers = "nl-w412dp-h4000dp-xhdpi")
    fun everythingThatTakesATapIsFoundInDutch() = everythingIsFound()

    @Test
    @Config(qualifiers = "pl-w412dp-h4000dp-xhdpi")
    fun everythingThatTakesATapIsFoundInPolish() = everythingIsFound()

    @Test
    @Config(qualifiers = "pt-w412dp-h4000dp-xhdpi")
    fun everythingThatTakesATapIsFoundInPortuguese() = everythingIsFound()

    @Test
    @Config(qualifiers = "ro-w412dp-h4000dp-xhdpi")
    fun everythingThatTakesATapIsFoundInRomanian() = everythingIsFound()

    @Test
    @Config(qualifiers = "tr-w412dp-h4000dp-xhdpi")
    fun everythingThatTakesATapIsFoundInTurkish() = everythingIsFound()

    @Test
    @Config(qualifiers = "uk-w412dp-h4000dp-xhdpi")
    fun everythingThatTakesATapIsFoundInUkrainian() = everythingIsFound()

    @Test
    fun noSettingIsThereTwiceAndEveryPageHasOne() {
        assertEquals(settingsList.size, settingsList.map { it.place to it.name }.toSet().size)
        assertEquals(SettingsPlace.entries.toList(), settingsList.map { it.place }.distinct())
    }

    @Test
    fun aBuildForAStoreOffersNoUpdates() {
        val names = listOf(R.string.updates_switch, R.string.updates_look)
        val updates = settingsOn(SettingsPlace.ABOUT).filter { it.name in names }
        assertEquals(2, updates.size)
        assertEquals(0, updates.count { it.offered(everySetting()) })
        assertEquals(2, updates.count { it.offered(everySetting().copy(updates = UpdateState())) })
    }

    @Test
    fun withoutTheAppsKeyAcoustIdIsNotOffered() {
        val acoustId = settingsOn(SettingsPlace.ACOUSTID).single()
        assertEquals(true, acoustId.offered(everySetting()))
        assertEquals(false, acoustId.offered(everySetting().copy(acoustId = null)))
    }
}
