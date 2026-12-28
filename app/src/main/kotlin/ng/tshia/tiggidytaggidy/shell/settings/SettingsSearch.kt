package ng.tshia.tiggidytaggidy.shell.settings

import androidx.annotation.StringRes
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.shell.list.ListSearch
import ng.tshia.tiggidytaggidy.shell.list.NoHit
import ng.tshia.tiggidytaggidy.shell.parts.segmentedShape

/**
 * The settings' search (SPEC-settings-search 5): the [field], and the setting whose page was opened
 * from what it found. The settings' controller holds it, so it outlives the screen but not the
 * process.
 */
class SettingsSearch {
    val field = ListSearch()

    /** The name of the setting that gets the ring on its page; null once it had it. */
    @get:StringRes
    var ringed: Int? by mutableStateOf(null)
        private set

    /** A page is opened: for [setting], or as a whole. */
    fun opensPage(@StringRes setting: Int?) {
        ringed = setting
    }

    /** The ring was seen. */
    fun ringShown() {
        ringed = null
    }
}

/**
 * What the search finds for [words] (`docs/drawings/release12/settings-search.png`): under the name
 * of each page its settings, which work here as they do there. [onOpen] opens a page, for one
 * setting or as a whole.
 */
@Composable
internal fun SettingHits(
    typed: String,
    words: List<String>,
    scope: SettingScope,
    onOpen: (SettingsPlace, Int?) -> Unit,
) {
    val resources = LocalResources.current
    val all = remember(resources) { settingsList.map { it to it.texts(resources) } }
    val offered = all.filter { (setting, _) -> setting.offered(scope.state) }
    val pages = findSettings(words, offered) { it.place }
    if (pages.isEmpty()) {
        NoHit(
            stringResource(R.string.settings_search_none, typed.trim()),
            stringResource(R.string.settings_search_none_songs),
        )
        return
    }
    val focus = LocalFocusManager.current
    val open = { place: SettingsPlace, setting: Int? ->
        // The keyboard goes with the search, not onto the page.
        focus.clearFocus()
        onOpen(place, setting)
    }
    key(typed) {
        Column(
            Modifier.fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = 12.dp, end = 12.dp, bottom = 32.dp),
        ) {
            val count = pages.sumOf { it.found.size }
            Text(
                pluralStringResource(R.plurals.settings_search_count, count, count),
                Modifier.padding(start = 8.dp, end = 8.dp, top = 8.dp).semantics {
                    liveRegion = LiveRegionMode.Polite
                },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 14.sp,
                lineHeight = 20.sp,
            )
            for ((place, found) in pages) {
                PageName(place) { open(place, null) }
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    found.forEachIndexed { index, setting ->
                        key(setting.name) {
                            SettingHit(
                                setting,
                                words,
                                scope,
                                segmentedShape(index, found.size),
                            ) {
                                open(place, setting.name)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** The name of a page above what was found on it; a tap opens the page. */
@Composable
private fun PageName(place: SettingsPlace, onOpen: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.padding(top = 6.dp)
            .clip(RoundedCornerShape(24.dp))
            .clickable(role = Role.Button, onClick = onOpen)
            .heightIn(min = 48.dp)
            .padding(horizontal = 8.dp)
            .semantics { heading() },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            stringResource(place.title),
            Modifier.weight(1f, fill = false),
            color = colors.primary,
            fontSize = 20.sp,
            lineHeight = 26.sp,
            fontWeight = FontWeight(720),
        )
        Icon(
            painterResource(R.drawable.ic_chevron_right),
            contentDescription = null,
            Modifier.size(18.dp),
            tint = colors.primary,
        )
    }
}

/** The setting that was opened from the search and what to do when its ring was seen. */
internal class Ringed(@param:StringRes val setting: Int, val onShown: () -> Unit)

internal val LocalRinged = compositionLocalOf<Ringed?> { null }

/**
 * A ring for a moment around the setting [name] when the search led to it (SPEC-settings-search 3).
 * It is scrolled to and fades; when the system removes animations it goes at once after the same
 * time.
 */
@Composable
internal fun Modifier.ringedAs(@StringRes name: Int, shape: Shape): Modifier {
    val ringed = LocalRinged.current?.takeIf { it.setting == name } ?: return this
    val strength = remember(ringed.setting) { Animatable(1f) }
    val requester = remember(ringed.setting) { BringIntoViewRequester() }
    LaunchedEffect(ringed.setting) {
        // It is laid out first: before that there is no place to scroll to.
        val _ = withFrameNanos { it }
        requester.bringIntoView()
        delay(RING_MILLIS)
        val _ = strength.animateTo(0f)
        ringed.onShown()
    }
    return bringIntoViewRequester(requester)
        .border(
            3.dp,
            MaterialTheme.colorScheme.primary.copy(alpha = strength.value),
            shape,
        )
}

private const val RING_MILLIS = 1_400L
