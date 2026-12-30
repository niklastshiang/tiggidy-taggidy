package ng.tshia.tiggidytaggidy.shell.egg

import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.shell.parts.motionAllowed
import ng.tshia.tiggidytaggidy.shell.settings.signDrawing
import ng.tshia.tiggidytaggidy.shell.theme.TextThickness

/**
 * The Easter egg (SPEC-lively-look 12 to 18): whether it runs. Only the five taps on "Work on songs
 * now" [start] it; it changes nothing but this.
 */
@Stable
class Egg {
    /** True from the fifth tap to the end of the joke. */
    var runs by mutableStateOf(false)
        private set

    fun start() {
        runs = true
    }

    fun end() {
        runs = false
    }
}

/** The shell's egg; null outside the shell, where nothing can wake it. */
val LocalEgg = staticCompositionLocalOf<Egg?> { null }

/** The tag of the running egg, for tests. */
const val EGG_TAG = "egg"

/** The app's screens ([content]), and over all of them [egg] while it runs. */
@Composable
internal fun EggHost(egg: Egg, content: @Composable () -> Unit) {
    val whole = rememberGraphicsLayer()
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier.fillMaxSize().drawWithContent {
                if (egg.runs) {
                    // Drawn into the picture that the egg tears; it lies over all of this.
                    whole.record { this@drawWithContent.drawContent() }
                    drawLayer(whole)
                } else {
                    drawContent()
                }
            },
        ) {
            content()
        }
        if (egg.runs) {
            val red = rememberGraphicsLayer()
            val rest = rememberGraphicsLayer()
            RunningEgg(egg, remember(whole, red, rest) { Torn(whole, red, rest) })
        }
    }
}

/** The egg from its start to its end; a tap or back ends it early. */
@Composable
private fun RunningEgg(egg: Egg, torn: Torn) {
    val context = LocalContext.current
    val moves = remember { motionAllowed(context) }
    val ms = remember { mutableIntStateOf(0) }
    LaunchedEffect(egg) {
        val last = if (moves) EggTimes.END else EggTimes.STILL_END
        val start = withFrameMillis { it }
        while (ms.intValue < last) ms.intValue = withFrameMillis { (it - start).toInt() }
        egg.end()
    }
    val endEarly = {
        egg.end()
        sayItWasAJoke(context)
    }
    BackHandler(onBack = endEarly)
    val said = stringResource(R.string.egg_ended)
    BoxWithConstraints(
        Modifier.fillMaxSize()
            .testTag(EGG_TAG)
            .semantics {
                contentDescription = said
                liveRegion = LiveRegionMode.Polite
            }
            .pointerInput(egg) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        event.changes.forEach { it.consume() }
                        val tapped = event.type == PointerEventType.Press
                        if (tapped && ms.intValue >= EggTimes.TAP_ENDS) endEarly()
                    }
                }
            },
    ) {
        val texts = rememberEggTexts(constraints.maxWidth)
        val sign = signDrawing()
        val scheme = MaterialTheme.colorScheme
        val colours = EggColours(scheme.background, scheme.primary, scheme.onBackground)
        Canvas(Modifier.fillMaxSize()) {
            if (!moves) {
                stillEgg(ms.intValue, texts, sign, colours)
                return@Canvas
            }
            if (ms.intValue < EggTimes.CRASH) {
                torn.red.record { drawLayer(torn.whole) }
                torn.rest.record { drawLayer(torn.whole) }
            }
            egg(ms.intValue, torn, texts, sign, colours)
        }
    }
}

private fun sayItWasAJoke(context: Context) =
    Toast.makeText(context, R.string.egg_ended, Toast.LENGTH_SHORT).show()

/** The texts for a screen [width] px wide, in the size of a phone's own letters: a picture. */
@Composable
private fun rememberEggTexts(width: Int): EggTexts {
    val measurer = rememberTextMeasurer(cacheSize = 0)
    val log = stringArrayResource(R.array.egg_log)
    val hack = stringArrayResource(R.array.egg_hack)
    val title = stringResource(R.string.egg_title)
    val fooled = stringResource(R.string.egg_fooled)
    val line = stringResource(R.string.egg_fooled_line)
    val density = Density(LocalDensity.current.density)
    return remember(width, density, title) {
        fun measured(text: String, style: TextStyle, margin: Int) =
            measurer.fit(text, style, width - with(density) { margin.dp.roundToPx() }, density)
        EggTexts(
            log.map { measured(it, Mono, 36) },
            measured(title, Title, 40),
            hack.map { measured(it, Mono, 68) },
            NOTES.map { measured(it.toString(), Note, 0) },
            measured(fooled, Fooled, 48),
            measured(line, Line, 48),
        )
    }
}

private fun TextMeasurer.fit(text: String, style: TextStyle, width: Int, density: Density) =
    measure(
        text,
        style,
        constraints = Constraints(maxWidth = maxOf(0, width)),
        density = density,
    )

private const val NOTES = "♪♫♩♬#01♭♯TAG"

private val Mono =
    TextStyle(fontSize = 13.sp, lineHeight = 21.sp, fontFamily = FontFamily.Monospace)
private val Note = TextStyle(fontSize = 18.sp, fontFamily = FontFamily.Monospace)
private val Title =
    TextStyle(
        fontSize = 50.sp,
        lineHeight = 52.sp,
        fontWeight = FontWeight(850),
        fontFamily = TextThickness.MEDIUM.family,
        textAlign = TextAlign.Center,
    )
private val Fooled =
    TextStyle(
        fontSize = 40.sp,
        lineHeight = 46.sp,
        fontWeight = FontWeight.ExtraBold,
        fontFamily = TextThickness.MEDIUM.family,
        textAlign = TextAlign.Center,
    )
private val Line =
    TextStyle(
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontFamily = TextThickness.MEDIUM.family,
        textAlign = TextAlign.Center,
    )
