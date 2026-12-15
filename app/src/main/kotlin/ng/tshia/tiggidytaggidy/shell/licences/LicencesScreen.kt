package ng.tshia.tiggidytaggidy.shell.licences

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.shell.parts.LinkRow
import ng.tshia.tiggidytaggidy.shell.parts.NameAndLine
import ng.tshia.tiggidytaggidy.shell.parts.ScreenTop
import ng.tshia.tiggidytaggidy.shell.parts.Section
import ng.tshia.tiggidytaggidy.shell.parts.SectionHint
import ng.tshia.tiggidytaggidy.shell.parts.segmentedShape

private val ScreenPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 32.dp)

/**
 * The licences as drawn in `docs/drawings/release3/licences/`: the app's own, the lyrics models',
 * the genre and mood models' (release 5), and every library in [libraries]. [onApp] opens the app's
 * licence, [onLibrary] a library's.
 */
@Composable
fun LicencesScreen(
    libraries: List<Library>,
    onBack: () -> Unit,
    onApp: () -> Unit,
    onLibrary: (Library) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(modifier.fillMaxSize(), contentPadding = ScreenPadding) {
        item { ScreenTop(stringResource(R.string.licences_title), onBack) }
        item {
            Section(R.string.licences_app, Modifier.padding(top = 12.dp, bottom = 8.dp))
            LinkRow(
                stringResource(R.string.app_name),
                stringResource(R.string.licences_app_sub),
                segmentedShape(0, 1),
                onApp,
            )
        }
        item {
            Section(R.string.settings_models_title, Modifier.padding(top = 24.dp, bottom = 8.dp))
            SectionHint(R.string.licences_models_hint)
            Models()
        }
        item {
            Section(
                R.string.settings_genre_mood_title,
                Modifier.padding(top = 24.dp, bottom = 8.dp),
            )
            SectionHint(R.string.licences_gm_hint)
            GenreMoodModels()
        }
        item {
            Section(R.string.licences_libraries, Modifier.padding(top = 24.dp, bottom = 8.dp))
            SectionHint(R.string.licences_libraries_hint)
        }
        itemsIndexed(libraries, key = { _, library -> library.id }) { index, library ->
            LinkRow(
                library.name,
                library.line(),
                segmentedShape(index, libraries.size),
                onClick = { onLibrary(library) },
                Modifier.padding(bottom = 3.dp),
            )
        }
    }
}

/** The lyrics' two models and their licences (ADR 0004). */
@Composable
private fun Models() {
    Column(
        Modifier.fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(28.dp))
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        NameAndLine("MMS", stringResource(R.string.licences_model_mms))
        NameAndLine("htdemucs", stringResource(R.string.licences_model_htdemucs))
    }
}

/**
 * The three genre-and-mood model files, their authors, licences and sources (SPEC-genre-mood,
 * decision 1): EffNet and the mood head under CC BY-NC-ND 4.0, MAEST under CC BY-NC-SA 4.0 and
 * converted by another hand, which the line names.
 */
@Composable
private fun GenreMoodModels() {
    Column(
        Modifier.fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(28.dp))
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        NameAndLine("EffNet", stringResource(R.string.licences_model_effnet))
        NameAndLine("MTG-Jamendo mood head", stringResource(R.string.licences_model_mood))
        NameAndLine("MAEST", stringResource(R.string.licences_model_maest))
    }
}

/**
 * One licence: [title], the line [sub] below it, the project's page when there is one ([onPage]),
 * and the text's [paragraphs], each drawn when it comes into view (ONNX Runtime's notices have more
 * than 6000 lines).
 */
@Composable
fun LicenceScreen(
    title: String,
    sub: String,
    paragraphs: List<String>,
    onBack: () -> Unit,
    onPage: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    LazyColumn(modifier.fillMaxSize(), contentPadding = ScreenPadding) {
        item { ScreenTop(breakable(title), onBack, titleSteps(title)) }
        item {
            Text(
                sub,
                Modifier.padding(start = 8.dp, end = 8.dp, top = 4.dp, bottom = 8.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 14.sp,
                lineHeight = 20.sp,
            )
            if (onPage != null) PageButton(onPage)
        }
        itemsIndexed(paragraphs) { index, paragraph ->
            Text(
                paragraph,
                Modifier.fillMaxWidth()
                    .background(
                        MaterialTheme.colorScheme.surfaceContainer,
                        cardPart(index, paragraphs.size),
                    )
                    .padding(
                        start = 20.dp,
                        end = 20.dp,
                        top = if (index == 0) 20.dp else 7.dp,
                        bottom = if (index == paragraphs.lastIndex) 20.dp else 7.dp,
                    ),
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 14.sp,
                lineHeight = 21.sp,
            )
        }
    }
}

/** Version and licence in one line; a library without a text has only declared its licence. */
@Composable
internal fun Library.line(): String {
    val language = LocalConfiguration.current.locales[0].language
    return stringResource(
        if (texts.isEmpty()) R.string.licences_library_declared else R.string.licences_library_sub,
        takenIn(language) ?: version,
        licence,
    )
}

/** [name] with a place to break after each of its parts: `androidx.compose.` / `foundation`. */
private fun breakable(name: String): String = name.replace(PartEnd) { it.value + ZERO_WIDTH_SPACE }

/** A name whose longest part would not fit a line is smaller, so that no part is broken. */
private fun titleSteps(name: String): List<TextUnit> =
    listOf(if (name.split(' ', '-', '.', '_').any { it.length > LONGEST_PART }) 28.sp else 36.sp)

private val PartEnd = Regex("[-._]")
private const val ZERO_WIDTH_SPACE = '\u200B'
private const val LONGEST_PART = 14

/** The paragraphs stand on one card: only the first and the last one have its corners. */
private fun cardPart(index: Int, count: Int): Shape {
    val top = if (index == 0) 28.dp else 0.dp
    val bottom = if (index == count - 1) 28.dp else 0.dp
    return RoundedCornerShape(top, top, bottom, bottom)
}

@Composable
private fun PageButton(onClick: () -> Unit) {
    Button(
        onClick = onClick,
        Modifier.padding(top = 4.dp, bottom = 8.dp).heightIn(min = 48.dp),
        colors =
            ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            ),
        contentPadding = PaddingValues(horizontal = 20.dp),
    ) {
        Text(
            stringResource(R.string.licences_page),
            fontSize = 15.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight(650),
        )
        Spacer(Modifier.width(8.dp))
        Icon(
            painterResource(R.drawable.ic_open_page),
            contentDescription = null,
            Modifier.size(18.dp),
        )
    }
}
