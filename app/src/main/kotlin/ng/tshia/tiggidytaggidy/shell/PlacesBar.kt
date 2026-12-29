package ng.tshia.tiggidytaggidy.shell

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.roundToInt
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.shell.parts.motionAllowed

/** The places the bar at the bottom leads to, in its order (SPEC-settings-tiles 6). */
enum class Place(@param:StringRes val label: Int, @param:DrawableRes val icon: Int) {
    SONGS(R.string.place_songs, R.drawable.ic_setup_music),
    SUGGESTIONS(R.string.place_suggestions, R.drawable.ic_suggest),
    LOG(R.string.place_log, R.drawable.ic_place_log),
    SETTINGS(R.string.title_settings, R.drawable.ic_settings),
}

/** Where the bar's pill is: the index of a [Place], or between two while it moves. */
class BarGlide {
    /** Null until a first bar was shown, which has nowhere to come from. */
    internal var position: Animatable<Float, AnimationVector1D>? = null
        private set

    internal fun at(place: Place): Animatable<Float, AnimationVector1D> =
        position ?: Animatable(place.ordinal.toFloat()).also { position = it }
}

/** The pill's place, shared by the bars of all screens. */
val LocalBarGlide = staticCompositionLocalOf { BarGlide() }

/** The room a screen's last row leaves for the bar: its height, its distances and a gap. */
val BarRoom = 88.dp

/** The tag of the bar, for tests. */
const val PLACES_BAR_TAG = "places-bar"

/**
 * The numbers on the bar's badges: [newSongs] the owner has not seen yet (SPEC-new-songs-badge) and
 * the songs with [suggestions] (SPEC-settings-tiles 7).
 */
data class BarCounts(val newSongs: Int = 0, val suggestions: Int = 0) {
    internal fun of(place: Place): Int =
        when (place) {
            Place.SONGS -> newSongs
            Place.SUGGESTIONS -> suggestions
            Place.LOG,
            Place.SETTINGS -> 0
        }
}

/** The badge's text for [count] songs; null: no badge (SPEC-settings-tiles 7). */
@Composable
internal fun badgeText(count: Int): String? =
    when {
        count <= 0 -> null
        count > BADGE_MOST -> stringResource(R.string.place_badge_many, BADGE_MOST)
        else -> count.toString()
    }

/**
 * The bar at the bottom of the screens it leads to, drawn over their content (SPEC-settings-tiles 6
 * to 11): [selected] is the place shown, [counts] the numbers on the badges, [onPlace] a tap on
 * another place. [onWork], where given, is the button "Work on songs now" beside it. Only the bar
 * of the screen [onTop] moves the shared pill.
 */
@Composable
fun BoxScope.PlacesBar(
    selected: Place,
    counts: BarCounts,
    onPlace: (Place) -> Unit,
    onTop: Boolean = true,
    onWork: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val background = colors.background
    Box(
        Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(FADE_HEIGHT).drawBehind {
            drawRect(
                Brush.verticalGradient(
                    0f to background.copy(alpha = 0f),
                    FADE_END to background,
                ),
            )
        },
    )
    Row(
        Modifier.align(Alignment.BottomCenter)
            .padding(start = 12.dp, end = 12.dp, bottom = 8.dp)
            .widthIn(max = 480.dp)
            .fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Surface(
            Modifier.weight(1f).height(BAR_HEIGHT).testTag(PLACES_BAR_TAG),
            shape = RoundedCornerShape(32.dp),
            color = colors.surfaceContainerHigh,
            shadowElevation = 3.dp,
        ) {
            Places(selected, counts, onPlace, onTop)
        }
        if (onWork != null) {
            Surface(
                onClick = onWork,
                Modifier.size(BAR_HEIGHT),
                shape = RoundedCornerShape(22.dp),
                color = colors.primaryContainer,
                contentColor = colors.onPrimaryContainer,
                shadowElevation = 3.dp,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painterResource(R.drawable.ic_sync),
                        contentDescription = stringResource(R.string.sync_button),
                        Modifier.size(26.dp),
                    )
                }
            }
        }
    }
}

/** The four places in a row; the one the pill is at is as wide as its name needs. */
@Composable
private fun Places(selected: Place, counts: BarCounts, onPlace: (Place) -> Unit, onTop: Boolean) {
    val glide = LocalBarGlide.current
    val position = remember(glide) { glide.at(selected) }
    val motion = motionAllowed(LocalContext.current)
    val spec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    LaunchedEffect(selected, onTop, motion) {
        val target = selected.ordinal.toFloat()
        if (!onTop) return@LaunchedEffect
        if (motion) position.animateTo(target, spec) else position.snapTo(target)
    }
    val measurer = rememberTextMeasurer()
    val names = Place.entries.map { stringResource(it.label) }
    val badges = Place.entries.map { badgeText(counts.of(it)) }
    val widths = names.map { measurer.measure(it, NameStyle, maxLines = 1).size.width }
    // Only Songs keeps its number in the pill (SPEC-new-songs-badge 2).
    val badgeWidths = badges.mapIndexed { index, badge ->
        if (badge == null || index != Place.SONGS.ordinal) 0
        else measurer.measure(badge, BadgeStyle, maxLines = 1).size.width
    }
    Layout(
        content = {
            for (place in Place.entries) {
                PlaceItem(
                    place,
                    names[place.ordinal],
                    place == selected,
                    { (1f - abs(position.value - place.ordinal)).coerceIn(0f, 1f) },
                    counts.of(place),
                    badges[place.ordinal],
                ) {
                    onPlace(place)
                }
            }
        },
        Modifier.padding(8.dp).selectableGroup(),
    ) { items, constraints ->
        val side = ITEM.roundToPx()
        val room = constraints.maxWidth - side * items.size
        // Beside the icon's own square: the name, the gap before it and the pill's ends.
        val extras = widths.mapIndexed { index, width ->
            val badge = badgeWidths[index]
            val beside = if (badge == 0) 0 else badge + (BADGE_ENDS * 2 + BADGE_GAP).roundToPx()
            width + NAME_EXTRA.roundToPx() + beside
        }
        val placed = items.mapIndexed { index, item ->
            val near = (1f - abs(position.value - index)).coerceIn(0f, 1f)
            // A name that does not fit, with its number, is left out, never cut (6).
            val extra = if (extras[index] <= room) (extras[index] * near).roundToInt() else 0
            item.measure(Constraints.fixed(side + extra, side))
        }
        val free = constraints.maxWidth - placed.sumOf { it.width }
        layout(constraints.maxWidth, side) {
            var x = 0
            placed.forEachIndexed { index, item ->
                item.placeRelative(x + free * index / (placed.size - 1), 0)
                x += item.width
            }
        }
    }
}

/**
 * One place: its icon, behind it the pill as far as it is [near], and beside it its name. The
 * [badge] is at the icon's corner; in the pill of Songs it follows the name.
 */
@Composable
private fun PlaceItem(
    place: Place,
    name: String,
    selected: Boolean,
    near: () -> Float,
    count: Int,
    badge: String?,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val on by remember(near) { derivedStateOf { near() > HALF } }
    val said = if (place == Place.SONGS) R.plurals.place_songs_new else R.plurals.group_count
    val counted = if (count > 0) pluralStringResource(said, count, count) else null
    val pill = colors.primary
    val touches = remember { MutableInteractionSource() }
    Layout(
        content = {
            // Only the touch is cut to the round shape: the badge lies in the item's corner, and a
            // clip of the whole item cut it (SPEC-new-songs-badge 5).
            Box(
                Modifier.layoutId(Part.TOUCH)
                    .clip(RoundedCornerShape(24.dp))
                    .indication(touches, LocalIndication.current),
            )
            Icon(
                painterResource(place.icon),
                contentDescription = null,
                Modifier.layoutId(Part.ICON).size(24.dp),
                tint = if (on) colors.onPrimary else colors.onSurfaceVariant,
            )
            // Not composed at all where the pill is not: an unseen name is no name on screen.
            if (on) {
                Text(
                    name,
                    Modifier.layoutId(Part.NAME).graphicsLayer { alpha = near() },
                    color = colors.onPrimary,
                    style = NameStyle,
                    maxLines = 1,
                    softWrap = false,
                )
            }
            if (badge != null && (!on || place == Place.SONGS)) {
                Badge(badge, onPill = on, Modifier.layoutId(Part.BADGE))
            }
        },
        Modifier.drawBehind {
                drawRoundRect(pill, cornerRadius = CornerRadius(24.dp.toPx()), alpha = near())
            }
            .selectable(
                selected,
                interactionSource = touches,
                indication = null,
                role = Role.Tab,
                onClick = onClick,
            )
            .clearAndSetSemantics {
                contentDescription = name
                counted?.let { stateDescription = it }
            },
    ) { parts, constraints ->
        val whole = Constraints.fixed(constraints.maxWidth, constraints.maxHeight)
        val placed = parts.associate {
            it.layoutId to it.measure(if (it.layoutId == Part.TOUCH) whole else Constraints())
        }
        val icon = placed.getValue(Part.ICON)
        val name = placed[Part.NAME]
        val number = placed[Part.BADGE]
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val inset = (height - icon.width) / 2
        val iconX = inset + minOf(6.dp.roundToPx(), width - height)
        layout(width, height) {
            placed.getValue(Part.TOUCH).placeRelative(0, 0)
            icon.placeRelative(iconX, (height - icon.height) / 2)
            // Without room for the name the item is the icon's square, and it stays out.
            if (name != null && width > height) {
                val nameX = iconX + icon.width + 8.dp.roundToPx()
                name.placeRelative(nameX, (height - name.height) / 2)
                number?.placeRelative(
                    nameX + name.width + BADGE_GAP.roundToPx(),
                    (height - number.height) / 2,
                )
            } else {
                val edge = 2.dp.roundToPx()
                // In large type "99+" is wider than the item, and any number would hide the icon:
                // it gets smaller, and stays whole.
                number?.placeRelativeWithLayer(width - number.width - edge, edge) {
                    val fit =
                        minOf(
                            1f,
                            (width - 2f * edge) / number.width,
                            BADGE_AT_CORNER.toPx() / number.height,
                        )
                    scaleX = fit
                    scaleY = fit
                    transformOrigin = TransformOrigin(1f, 0f)
                }
            }
        }
    }
}

/** What a place's item is made of, for its layout. */
private enum class Part {
    TOUCH,
    ICON,
    NAME,
    BADGE,
}

/** The number [text]; [onPill]: in the colours that stand out from the pill. */
@Composable
private fun Badge(text: String, onPill: Boolean, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Text(
        text,
        modifier
            .background(
                if (onPill) colors.onPrimary else colors.primary,
                RoundedCornerShape(9.dp),
            )
            .padding(horizontal = BADGE_ENDS),
        color = if (onPill) colors.primary else colors.onPrimary,
        style = BadgeStyle,
        maxLines = 1,
        softWrap = false,
    )
}

private val BadgeStyle =
    TextStyle(fontSize = 11.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold)
private val BADGE_ENDS = 6.dp
private val BADGE_GAP = 6.dp

/** The most a badge at the corner is high: the lower half of the icon stays in sight. */
private val BADGE_AT_CORNER = 20.dp

private val NameStyle =
    TextStyle(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight(650))

private val BAR_HEIGHT = 64.dp
private val FADE_HEIGHT = 110.dp
private const val FADE_END = 0.6f
private val ITEM = 48.dp

/** What the pill is wider than the icon's square by, besides the name: 6 + 8 + 18 - 12 dp. */
private val NAME_EXTRA = 20.dp
private const val HALF = 0.5f
private const val BADGE_MOST = 99
