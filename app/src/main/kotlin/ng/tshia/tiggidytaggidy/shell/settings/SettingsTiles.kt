package ng.tshia.tiggidytaggidy.shell.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.shell.BarCounts
import ng.tshia.tiggidytaggidy.shell.BarRoom
import ng.tshia.tiggidytaggidy.shell.Place
import ng.tshia.tiggidytaggidy.shell.PlacesBar
import ng.tshia.tiggidytaggidy.shell.parts.HeroText
import ng.tshia.tiggidytaggidy.shell.status.StatusDetails

/**
 * The settings as tiles (SPEC-settings-tiles 1 and 2; `docs/drawings/release9/`): each shows with a
 * picture and one line how it is set, and [onOpen]s its page. [counts] are the numbers on the bar's
 * badges, [onPlace] a tap on another place of the bar.
 */
@Composable
fun SettingsTiles(
    state: SettingsState,
    onOpen: (SettingsPlace) -> Unit,
    modifier: Modifier = Modifier,
    details: StatusDetails? = null,
    counts: BarCounts = BarCounts(),
    onPlace: (Place) -> Unit = {},
    onTop: Boolean = true,
) {
    val large = LocalDensity.current.fontScale > LARGE
    val beats = rememberBeats(onTop)
    Box(modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = 12.dp, end = 12.dp, bottom = BarRoom),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            HeroText(
                stringResource(R.string.title_settings),
                Modifier.padding(start = 8.dp, end = 8.dp, top = 16.dp, bottom = 10.dp),
            )
            for (row in tileRows(state, large)) {
                Row(
                    Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for (place in row) {
                        Tile(
                            place,
                            state,
                            details,
                            beats,
                            beside = row.size == 1 && !large,
                            Modifier.weight(1f).fillMaxHeight(),
                        ) {
                            onOpen(place)
                        }
                    }
                }
            }
        }
        PlacesBar(Place.SETTINGS, counts, onPlace, onTop)
    }
}

/**
 * One tile, with its picture [beside] the text or above it. Tapped, it grows into the head of its
 * page (SPEC-lively-look 1).
 */
@Composable
private fun Tile(
    place: SettingsPlace,
    state: SettingsState,
    details: StatusDetails?,
    beats: Beats,
    beside: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val seen = rememberSeen(beats)
    val drawing = placeDrawing(place, state, details, seen.beat)
    val departure = rememberTileDeparture(place, drawing)
    val picture = seen.place.tilePicture(departure)
    val texts = Modifier.tileTexts(departure)
    val surface =
        modifier
            .tileStart(departure)
            .clip(RoundedCornerShape(TileCorner))
            .background(place.container(MaterialTheme.colorScheme))
            .clickable(role = Role.Button) {
                departure.depart()
                onClick()
            }
    when {
        place == SettingsPlace.BAR ->
            Column(surface.heightIn(min = 172.dp).padding(18.dp)) {
                TileText(place, state, details, 24.sp, texts)
                Spacer(Modifier.weight(1f).heightIn(min = 16.dp))
                Picture(drawing, picture.fillMaxWidth().height(44.dp))
            }
        beside ->
            Row(
                surface.heightIn(min = 126.dp).padding(horizontal = 18.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                TileText(place, state, details, 18.sp, Modifier.weight(1f).then(texts))
                Picture(drawing, picture.size(150.dp, 98.dp))
            }
        else ->
            Column(
                surface
                    .heightIn(min = 158.dp)
                    .padding(start = 18.dp, end = 12.dp, top = 12.dp, bottom = 13.dp),
            ) {
                Picture(
                    drawing,
                    Modifier.fillMaxWidth().padding(end = 6.dp).then(picture).height(88.dp),
                )
                Spacer(Modifier.weight(1f).heightIn(min = 6.dp))
                TileText(place, state, details, 18.sp, texts)
            }
    }
}

@Composable
private fun TileText(
    place: SettingsPlace,
    state: SettingsState,
    details: StatusDetails?,
    size: TextUnit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val on = place.onContainer(colors)
    val quiet = on == colors.onSurface
    Column(modifier) {
        Text(
            stringResource(place.title),
            color = on,
            fontSize = size,
            lineHeight = size * NAME_LINE,
            fontWeight = FontWeight.Bold,
        )
        Text(
            place.line(state, details),
            color = if (quiet) colors.onSurfaceVariant else on,
            fontSize = 13.sp,
            lineHeight = 17.sp,
        )
    }
}

private const val NAME_LINE = 1.2f

/** From this font scale on nothing shares its row. */
internal const val LARGE = 1.3f
