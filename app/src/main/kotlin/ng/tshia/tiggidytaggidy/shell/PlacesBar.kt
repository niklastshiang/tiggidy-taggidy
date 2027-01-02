package ng.tshia.tiggidytaggidy.shell

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.AnimationVector4D
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.TwoWayConverter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.layout.onPlaced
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
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.shell.parts.motionAllowed
import ng.tshia.tiggidytaggidy.shell.theme.LocalNunito

/** The places the bar at the bottom leads to, in its order (SPEC-settings-tiles 6). */
enum class Place(@param:StringRes val label: Int, @param:DrawableRes val icon: Int) {
    SONGS(R.string.place_songs, R.drawable.ic_setup_music),
    SUGGESTIONS(R.string.place_suggestions, R.drawable.ic_suggest),
    LOG(R.string.place_log, R.drawable.ic_place_log),
    SETTINGS(R.string.title_settings, R.drawable.ic_settings),
}

/** What the bars of all screens share, so that a movement goes on from one screen to the next. */
class BarGlide {
    /** The one movement of each place's icon, 0 to 1; 1 at rest (SPEC-lively-look 6). */
    internal val nods = Place.entries.map { Animatable(1f) }

    private var pill: PillGlide? = null

    /** The first bar shows the pill at [place]: it has nowhere to come from. */
    internal fun pill(place: Place): PillGlide = pill ?: PillGlide(place).also { pill = it }

    private var work: Animatable<Float, AnimationVector1D>? = null

    /** The button beside the bar: 1 there, 0 gone; the first bar shows it as it is. */
    internal fun work(there: Boolean): Animatable<Float, AnimationVector1D> =
        work ?: Animatable(if (there) 1f else 0f).also { work = it }
}

/**
 * Where the pill is on its way to the place [shown]. Each part of the movement has a share for
 * every place, together 1, and goes straight from the shares it has to the place chosen: the places
 * passed on the way get none, and a tap in the middle of a movement turns it round without a jump
 * (SPEC-lively-look 5).
 */
internal class PillGlide(var shown: Place) {
    /** How far each place is open, with its name and its colour. */
    val places = Animatable(sharesOf(shown), SharesToVector)
    private val start = Animatable(sharesOf(shown), SharesToVector)
    private val end = Animatable(sharesOf(shown), SharesToVector)

    /** The pill's start, of what [startOf] says for the pill resting at a place. */
    fun start(startOf: (Int) -> Float): Float = start.value.mix(startOf)

    /** The pill's end, of what [endOf] says for the pill resting at a place. */
    fun end(endOf: (Int) -> Float): Float = end.value.mix(endOf)

    /** The pill goes to [place]; the edge that shows the way is ahead, the other one follows. */
    suspend fun glideTo(place: Place) = coroutineScope {
        val target = sharesOf(place)
        val forward = place.ordinal > start.value.mix { it.toFloat() }
        launch { places.animateTo(target, sharesSpec(OPENING)) }
        launch { start.animateTo(target, sharesSpec(if (forward) BEHIND else AHEAD)) }
        launch { end.animateTo(target, sharesSpec(if (forward) AHEAD else BEHIND)) }
    }

    suspend fun jumpTo(place: Place) {
        for (part in listOf(places, start, end)) part.snapTo(sharesOf(place))
    }
}

private fun sharesOf(place: Place): List<Float> = Place.entries.map { if (it == place) 1f else 0f }

private fun List<Float>.mix(of: (Int) -> Float): Float =
    foldIndexed(0f) { index, sum, share -> sum + share * of(index) }

/** The four places' shares move as one. */
private val SharesToVector =
    TwoWayConverter<List<Float>, AnimationVector4D>(
        { (songs, suggestions, log, settings) ->
            AnimationVector4D(songs, suggestions, log, settings)
        },
        { listOf(it.v1, it.v2, it.v3, it.v4) },
    )

/** A spring that never passes its target. */
private fun sharesSpec(stiffness: Float) =
    spring(Spring.DampingRatioNoBouncy, stiffness, Place.entries.map { SETTLED })

/** The pill's place, shared by the bars of all screens. */
val LocalBarGlide = staticCompositionLocalOf { BarGlide() }

/** The room a screen's last row leaves for the bar: its height, its distances and a gap. */
val BarRoom = 88.dp

/** The tag of the bar, for tests. */
const val PLACES_BAR_TAG = "places-bar"

/** The tag of the pill in it, for tests. */
const val BAR_PILL_TAG = "bar-pill"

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
 * another place. [onWork], where given, is the button "Start now" beside it; with [workToCome] it
 * is only a picture in its place as long as there is no [onWork]. Only the bar of the screen
 * [onTop] moves the shared pill. [taps] turns the button's arrows on by a step for each tap that is
 * counted, [onWorkPlaced] says where it lies (SPEC-lively-look 12).
 */
@Composable
fun BoxScope.PlacesBar(
    selected: Place,
    counts: BarCounts,
    onPlace: (Place) -> Unit,
    onTop: Boolean = true,
    onWork: (() -> Unit)? = null,
    taps: Int = 0,
    onWorkPlaced: (LayoutCoordinates) -> Unit = {},
    workToCome: Boolean = false,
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
    val glide = LocalBarGlide.current
    val works = onWork != null || workToCome
    val button = remember(glide) { glide.work(works) }
    val motion = motionAllowed(LocalContext.current)
    LaunchedEffect(works, onTop, motion) {
        val target = if (works) 1f else 0f
        if (!onTop) return@LaunchedEffect
        // With the pill, and like it without passing the target: the bar's end does not swing.
        if (motion)
            button.animateTo(target, spring(stiffness = OPENING, visibilityThreshold = SETTLED))
        else button.snapTo(target)
    }
    val there = {
        if (motion) button.value.coerceIn(0f, 1f) else if (works) 1f else 0f
    }
    // On a place without the button it is still seen while it goes.
    val seen by remember(button) { derivedStateOf { button.value > 0f } }
    Layout(
        content = {
            Surface(
                Modifier.testTag(PLACES_BAR_TAG),
                shape = RoundedCornerShape(32.dp),
                color = colors.surfaceContainerHigh,
                shadowElevation = 3.dp,
            ) {
                Places(selected, counts, onPlace, onTop, works, there)
            }
            if (works || motion && seen) WorkButton(onWork, taps, onWorkPlaced, there)
        },
        Modifier.align(Alignment.BottomCenter)
            .padding(start = 12.dp, end = 12.dp, bottom = 8.dp)
            .widthIn(max = 480.dp)
            .fillMaxWidth(),
    ) { parts, constraints ->
        val height = BAR_HEIGHT.roundToPx()
        val width = constraints.maxWidth - workRoom(there())
        val bar = parts.first().measure(Constraints.fixed(width, height))
        val beside = parts.getOrNull(1)?.measure(Constraints.fixed(height, height))
        layout(constraints.maxWidth, height) {
            bar.placeRelative(0, 0)
            beside?.placeRelative(width + WORK_GAP.roundToPx(), 0)
        }
    }
}

/** What the bar leaves for the button and the gap before it when [there] of it is there. */
private fun Density.workRoom(there: Float): Int =
    ((BAR_HEIGHT + WORK_GAP).toPx() * there).roundToInt()

/**
 * The button "Start now". It grows out of the bar's end and goes back there, as far as [there] says
 * (SPEC-lively-look 7a); while it goes, on a place without it, [onWork] is null and it is only a
 * picture.
 */
@Composable
private fun WorkButton(
    onWork: (() -> Unit)?,
    taps: Int,
    onPlaced: (LayoutCoordinates) -> Unit,
    there: () -> Float,
) {
    val colors = MaterialTheme.colorScheme
    val turned by
        animateFloatAsState(
            TAP_TURN * taps,
            MaterialTheme.motionScheme.fastSpatialSpec(),
            label = "taps",
        )
    Surface(
        onClick = { onWork?.invoke() },
        Modifier.onPlaced(onPlaced)
            .graphicsLayer {
                transformOrigin = TransformOrigin(0f, HALF)
                scaleX = there()
                scaleY = there()
                alpha = there()
            }
            .then(if (onWork == null) Modifier.clearAndSetSemantics {} else Modifier),
        enabled = onWork != null,
        shape = RoundedCornerShape(22.dp),
        color = colors.primaryContainer,
        contentColor = colors.onPrimaryContainer,
        shadowElevation = 3.dp,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                painterResource(R.drawable.ic_sync),
                contentDescription = stringResource(R.string.sync_button),
                Modifier.size(26.dp).graphicsLayer { rotationZ = turned },
            )
        }
    }
}

/**
 * The four places in a row; the one the pill is at is as wide as its name needs. The pill lies
 * under them, in one piece, and glides from one to the next (SPEC-lively-look 5). [works]: this
 * place has the button beside the bar, of which [there] is there now.
 */
@Composable
private fun Places(
    selected: Place,
    counts: BarCounts,
    onPlace: (Place) -> Unit,
    onTop: Boolean,
    works: Boolean,
    there: () -> Float,
) {
    val glide = LocalBarGlide.current
    val pill = remember(glide) { glide.pill(selected) }
    val motion = motionAllowed(LocalContext.current)
    LaunchedEffect(selected, onTop, motion) {
        if (!onTop) return@LaunchedEffect
        val chosen = pill.shown != selected
        pill.shown = selected
        if (!motion) {
            pill.jumpTo(selected)
            for (nod in glide.nods) nod.snapTo(1f)
            return@LaunchedEffect
        }
        launch { pill.glideTo(selected) }
        // An icon still moving comes to rest, also the one just left: none jumps.
        glide.nods.forEachIndexed { index, nod ->
            launch {
                if (chosen && index == selected.ordinal && nod.value == 1f) nod.snapTo(0f)
                if (nod.value < 1f) nod.animateTo(1f, tween(NOD_MS, easing = LinearEasing))
            }
        }
    }
    val pillColor = MaterialTheme.colorScheme.primary
    val measurer = rememberTextMeasurer()
    val names = Place.entries.map { stringResource(it.label) }
    val badges = Place.entries.map { badgeText(counts.of(it)) }
    val inBar = nameStyle()
    val widths = names.map { measurer.measure(it, inBar, maxLines = 1).size.width }
    // Only Songs keeps its number in the pill (SPEC-new-songs-badge 2).
    val badgeWidths = badges.mapIndexed { index, badge ->
        if (badge == null || index != Place.SONGS.ordinal) 0
        else measurer.measure(badge, BadgeStyle, maxLines = 1).size.width
    }
    Layout(
        content = {
            Box(Modifier.testTag(BAR_PILL_TAG).background(pillColor, RoundedCornerShape(ITEM / 2)))
            for (place in Place.entries) {
                PlaceItem(
                    place,
                    names[place.ordinal],
                    place == selected,
                    { pill.places.value[place.ordinal].coerceIn(0f, 1f) },
                    counts.of(place),
                    badges[place.ordinal],
                    { glide.nods[place.ordinal].value },
                ) {
                    onPlace(place)
                }
            }
        },
        Modifier.padding(8.dp).selectableGroup(),
    ) { parts, constraints ->
        val items = parts.drop(1)
        val side = ITEM.roundToPx()
        // Whether a name fits is told by the bar's width at rest, not by the one on the way: a
        // name does not come or go in the middle of the movement.
        val widest = constraints.maxWidth + workRoom(there()) - side * items.size
        val rest = widest - if (works) workRoom(1f) else 0
        // Beside the icon's own square: the name, the gap before it and the pill's ends.
        val extras = widths.mapIndexed { index, width ->
            val badge = badgeWidths[index]
            val beside = if (badge == 0) 0 else badge + (BADGE_ENDS * 2 + BADGE_GAP).roundToPx()
            width + NAME_EXTRA.roundToPx() + beside
        }
        // A name that does not fit, with its number, is left out, never cut (6).
        val opened = extras.mapIndexed { index, extra ->
            if (extra <= if (index == selected.ordinal) rest else widest) extra else 0
        }
        val placed = items.mapIndexed { index, item ->
            val near = pill.places.value[index].coerceIn(0f, 1f)
            item.measure(Constraints.fixed(side + (opened[index] * near).roundToInt(), side))
        }
        val free = constraints.maxWidth - placed.sumOf { it.width }
        var x = 0
        val lefts = placed.mapIndexed { index, item ->
            (x + free * index / (placed.size - 1)).also { x += item.width }
        }
        // The pill as it lies when it rests at a place, around the middle that place has now.
        val middle = { index: Int -> lefts[index] + placed[index].width / 2f }
        val half = { index: Int -> (side + opened[index]) / 2f }
        val start = pill.start { middle(it) - half(it) }.coerceAtLeast(0f).roundToInt()
        val end = pill.end { middle(it) + half(it) }.roundToInt().coerceAtMost(constraints.maxWidth)
        val glider = parts.first().measure(Constraints.fixed(maxOf(end - start, side), side))
        layout(constraints.maxWidth, side) {
            glider.placeRelative(minOf(start, constraints.maxWidth - glider.width), 0)
            placed.forEachIndexed { index, item -> item.placeRelative(lefts[index], 0) }
        }
    }
}

/**
 * One place: its icon, and beside it its name as far as the pill is [near]. The [badge] is at the
 * icon's corner; in the pill of Songs it follows the name. [nod] is how far the icon has moved.
 */
@Composable
private fun PlaceItem(
    place: Place,
    name: String,
    selected: Boolean,
    near: () -> Float,
    count: Int,
    badge: String?,
    nod: () -> Float,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val on by remember(near) { derivedStateOf { near() > HALF } }
    val said = if (place == Place.SONGS) R.plurals.place_songs_new else R.plurals.group_count
    val counted = if (count > 0) pluralStringResource(said, count, count) else null
    val pop = rememberPop(count)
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
            PlaceIcon(
                place,
                if (on) colors.onPrimary else colors.onSurfaceVariant,
                nod,
                Modifier.layoutId(Part.ICON),
            )
            // Not composed at all where the pill is not: an unseen name is no name on screen.
            if (on) {
                Text(
                    name,
                    // From nothing, when it is composed, to whole at rest.
                    Modifier.layoutId(Part.NAME).graphicsLayer {
                        alpha = ((near() - NAME_FROM) / (1f - NAME_FROM)).coerceIn(0f, 1f)
                    },
                    color = colors.onPrimary,
                    style = nameStyle(),
                    maxLines = 1,
                    softWrap = false,
                )
            }
            if (badge != null && (!on || place == Place.SONGS)) {
                Badge(
                    badge,
                    onPill = on,
                    Modifier.layoutId(Part.BADGE).graphicsLayer {
                        scaleX = pop()
                        scaleY = pop()
                    },
                )
            }
        },
        Modifier.selectable(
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

/**
 * The size of a badge with [count], which pops when the number changes (SPEC-lively-look 7); the
 * first number just stands there.
 */
@Composable
private fun rememberPop(count: Int): () -> Float {
    val size = remember { Animatable(1f) }
    val shown = remember { mutableIntStateOf(count) }
    val motion = motionAllowed(LocalContext.current)
    val spec = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    LaunchedEffect(count) {
        if (shown.intValue == count) return@LaunchedEffect
        shown.intValue = count
        if (!motion) return@LaunchedEffect
        size.snapTo(0f)
        size.animateTo(POP, spec)
        size.animateTo(1f, spec)
    }
    return { size.value }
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
private val WORK_GAP = 8.dp
private val BADGE_ENDS = 6.dp
private val BADGE_GAP = 6.dp

/** The most a badge at the corner is high: the lower half of the icon stays in sight. */
private val BADGE_AT_CORNER = 20.dp

@Composable
private fun nameStyle() =
    TextStyle(
        fontSize = 15.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight(650),
        fontFamily = LocalNunito.current,
    )

private val BAR_HEIGHT = 64.dp
private val FADE_HEIGHT = 110.dp
private const val FADE_END = 0.6f
private val ITEM = 48.dp

/** What the pill is wider than the icon's square by, besides the name: 6 + 8 + 18 - 12 dp. */
private val NAME_EXTRA = 20.dp
private const val HALF = 0.5f
private const val BADGE_MOST = 99

/** How large a badge gets for a moment when its number changes. */
private const val POP = 1.3f
private const val NOD_MS = 450

/** How far a place is open when its name begins to show: the pill is under it by then. */
private const val NAME_FROM = 0.65f

/** The springs' stiffness: of the pill's edge that shows the way. */
private const val AHEAD = 1200f

/** Of the places, their names, the bar's width and the button beside it. */
private const val OPENING = 700f

/** Of the pill's other edge, which comes after. */
private const val BEHIND = 420f

/** What is left of a movement when it counts as done; less than half a pixel of the bar. */
private const val SETTLED = 0.0005f

/** How far a tap turns the arrows of the button "Start now", in degrees. */
private const val TAP_TURN = 72f
