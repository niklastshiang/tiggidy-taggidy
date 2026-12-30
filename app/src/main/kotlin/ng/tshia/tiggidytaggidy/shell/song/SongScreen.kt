package ng.tshia.tiggidytaggidy.shell.song

import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.library.TakeBackResult
import ng.tshia.tiggidytaggidy.shell.MarkState
import ng.tshia.tiggidytaggidy.shell.MarksSheet
import ng.tshia.tiggidytaggidy.shell.allSettled
import ng.tshia.tiggidytaggidy.shell.cleanup.SongToClean
import ng.tshia.tiggidytaggidy.shell.list.Strip
import ng.tshia.tiggidytaggidy.shell.onlyMeasuringIsLeft
import ng.tshia.tiggidytaggidy.shell.owner.WayBack
import ng.tshia.tiggidytaggidy.shell.parts.CookieShape
import ng.tshia.tiggidytaggidy.shell.parts.DoneMark
import ng.tshia.tiggidytaggidy.shell.parts.HeroText
import ng.tshia.tiggidytaggidy.shell.parts.LocalCoverFlight
import ng.tshia.tiggidytaggidy.shell.parts.MeasuringMark
import ng.tshia.tiggidytaggidy.shell.parts.coverLanding
import ng.tshia.tiggidytaggidy.shell.parts.motionAllowed

/**
 * A song as drawn in `docs/drawings/Song.dc.html`: the cover as large as the width allows with the
 * back button on it, title and artist, the strip of the bar with its line, then the tags, the
 * lyrics and the quality as cards. Stateless apart from which parts are unfolded: [cover] is the
 * decoded cover (null: the plain tile), [onStartOver] is "Start over" of the menu, offered where
 * the app remembers a miss.
 */
@Composable
fun SongScreen(
    state: SongState,
    cover: ImageBitmap?,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onStartOver: (() -> Unit)? = null,
    startOverNote: StartedOver? = null,
    startingOver: Boolean = false,
    undoResult: TakeBackResult? = null,
    undoneStepAt: Long? = null,
    onTakeBack: () -> Unit = {},
    topInset: Dp = 0.dp,
    bottomInset: Dp = 0.dp,
    beingAligned: Boolean = false,
    swipe: SwipeView? = null,
    swipeActions: SwipeActions = SwipeActions(),
    covOpened: Boolean = false,
    explicitChoice: Boolean? = null,
    onExplicit: (Boolean) -> Unit = {},
    tempoChoice: TempoChoice? = null,
    onTempo: (TempoChoice) -> Unit = {},
    cleanedUp: CleanedUp? = null,
    onCleanUp: (SongToClean) -> Unit = {},
    suggestions: SuggestionCard? = null,
    onTick: (SuggestionItem, Boolean) -> Unit = { _, _ -> },
    onAccept: () -> Unit = {},
    onDeclineAll: () -> Unit = {},
    onAllow: () -> Unit = {},
    wayBackNote: WayBack? = null,
    wayBackWorking: Boolean = false,
    onWayBack: (DeclinedItem) -> Unit = {},
    look: LookState = LookState.Idle,
    onLook: (() -> Unit)? = null,
    quietSign: Boolean = false,
    onLeaveOut: (() -> Unit)? = null,
    onAssign: (() -> Unit)? = null,
    /** The owner's own text for the song (SPEC-own-lyrics); null: not offered. */
    ownText: OwnTextOffer? = null,
) {
    val colors = MaterialTheme.colorScheme
    var explaining by remember { mutableStateOf(false) }
    var confirmingStartOver by rememberSaveable { mutableStateOf(false) }
    val startOver = onStartOver.takeIf { state.rememberedMisses }
    if (confirmingStartOver && startOver != null) {
        StartOverDialog(
            onConfirm = {
                confirmingStartOver = false
                startOver()
            },
            onDismiss = { confirmingStartOver = false },
        )
    }
    if (explaining) MarksSheet(state.heading, state.marks) { explaining = false }
    val scroll = rememberScrollState()
    // The screen paints its own ground: in a cover's colours it is not the shell's.
    Box(modifier.fillMaxSize().background(colors.background)) {
        // The ground goes on behind the navigation bar ([bottomInset] high), the content ends
        // above.
        Column(
            Modifier.fillMaxSize()
                .padding(bottom = bottomInset)
                .testTag(SONG_SCROLL)
                .verticalScroll(scroll),
        ) {
            // The cover starts at the very top, under the status bar ([topInset] high); only the
            // back button keeps clear of it (owner, 2026-12-03).
            // Opened from the list, the row's cover grows into this one and back (21): until this
            // one is decoded, the row's small one stands in for it, but not once the file has none.
            val standIn = LocalCoverFlight.current?.standIn(state.uri)
            val shown = cover ?: standIn.takeIf { state.hasCover }
            // A swipe goes through the cover's candidates (SPEC-cover 12); the first page is the
            // file's cover.
            val pager = rememberCoverPager(swipe)
            // After the owner's cover was written with an accepted write, the swipe starts over and
            // the file's cover, now the owner's, is the page shown.
            LaunchedEffect(swipe == null) {
                if (swipe == null && pager.currentPage != 0) pager.scrollToPage(0)
            }
            val offered = rememberSaveable { mutableStateOf(true) }
            val searching = rememberSaveable { mutableStateOf(false) }
            SwipeEffects(pager, swipe, swipeActions, offered, searching)
            Box(Modifier.fillMaxWidth().aspectRatio(1f).testTag("cover")) {
                val end = swipe.end
                HorizontalPager(
                    pager,
                    Modifier.fillMaxSize(),
                    // At the end a part of the cover before it stays in view.
                    beyondViewportPageCount = if (pager.currentPage == end) 1 else 0,
                    key = { swipe.keyOf(it) },
                ) { index ->
                    Box(Modifier.peeking(pager, index, end)) {
                        when (index) {
                            end -> EndSheet(state.tags, swipeActions, topInset)
                            0 -> FileCover(state, shown)
                            else -> {
                                val choosable =
                                    swipe != null && index == LOADING_PAGE && offered.value
                                SwipeSheet(
                                    swipe?.pages?.getOrNull(index),
                                    { offered.value = false }.takeIf { choosable },
                                )
                            }
                        }
                    }
                }
                IconButton(
                    onClick = onBack,
                    Modifier.align(Alignment.TopStart)
                        .padding(start = 12.dp, top = 8.dp + topInset)
                        .size(56.dp),
                    colors =
                        IconButtonDefaults.iconButtonColors(containerColor = colors.background),
                ) {
                    Icon(
                        painterResource(R.drawable.ic_back),
                        contentDescription = stringResource(R.string.song_back),
                        tint = colors.onBackground,
                    )
                }
                // The song view's menu lies opposite the back button (SPEC-suggestions 17).
                val replaceText = ownText?.open.takeIf { state.offersReplacing }
                val entries = listOf(onLook, startOver, replaceText, onLeaveOut)
                if (entries.any { it != null }) {
                    SongMenu(
                        look,
                        onLook,
                        startOver?.let { { confirmingStartOver = true } },
                        startingOver,
                        Modifier.align(Alignment.TopEnd)
                            .padding(end = 12.dp, top = 8.dp + topInset),
                        onLeaveOut,
                        replaceText,
                    )
                }
            }
            SwipeLabel(state, swipe, pager.currentPage, searching.value)
            SwipeLines(swipe, pager.currentPage, offered.value, covOpened)
            Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp)) {
                HeroText(
                    state.heading,
                    steps = SongTitleSteps,
                    weight = 820,
                    explicit = state.explicit,
                )
                Text(
                    state.tags.artist?.takeIf { it.isNotBlank() }
                        ?: stringResource(R.string.row_unknown_artist),
                    Modifier.padding(top = 2.dp),
                    fontSize = 22.sp,
                    lineHeight = 30.sp,
                    fontWeight = FontWeight(550),
                )
            }
            // What waits for the owner's answer is not met yet (SPEC-suggestions 15).
            val waiting = suggestions.waitingMarks(state.marks).map { it.item }.toSet()
            val barMarks =
                state.marks.map {
                    if (it.item in waiting) it.copy(state = MarkState.MISSING_FILLABLE) else it
                }
            val summary = barSummary(barMarks, waiting.size)
            // Opening the view is the owner's event: the segments met at that moment fill one after
            // the other (SPEC-expressive-look, 17). Remembered, so that a later rebuild of the
            // state
            // does not start them again.
            val context = LocalContext.current
            val opening =
                remember(state.uri) {
                    if (motionAllowed(context)) {
                        barMarks.indices.filter { barMarks[it].state == MarkState.MET }.toSet()
                    } else {
                        emptySet()
                    }
                }
            Column(
                Modifier.padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 4.dp)
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(
                        onClickLabel = stringResource(R.string.marks_title),
                        role = Role.Button,
                    ) {
                        explaining = true
                    }
                    .padding(horizontal = 8.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                Strip(
                    barMarks,
                    height = 14.dp,
                    gap = 5.dp,
                    description = summary,
                    filling = opening,
                )
                // The strip above says the summary to a screen reader, "meets the bar" included; on
                // the screen the mark says that (SPEC-song-status 3).
                Row(
                    Modifier.padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (barMarks.allSettled()) DoneMark(description = null)
                    else if (barMarks.onlyMeasuringIsLeft()) MeasuringMark()
                    Text(
                        barSummary(barMarks, waiting.size, spoken = false),
                        color = colors.onSurfaceVariant,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                    )
                }
            }
            LookNote(look)
            StartOverNote(startOverNote)
            suggestions?.let {
                SuggestionsCard(
                    it,
                    cover,
                    undoOffered = state.undoWrittenAt != null,
                    onTick,
                    onAccept,
                    onDeclineAll,
                    onAllow,
                    quietSign = quietSign,
                )
            }
            DeclinedCard(state.declined, wayBackNote, wayBackWorking, onWayBack)
            if (state.facts.isNotEmpty()) {
                FactsCard(state.facts, onAssign.takeIf { state.writable })
            }
            LyricsCard(state, beingAligned, cleanedUp, onCleanUp, ownText)
            TagsCard(state, explicitChoice, onExplicit, tempoChoice, onTempo)
            UndoCard(state.undoWrittenAt, state.undoCard, undoResult, undoneStepAt, onTakeBack)
            QualityCard(state.quality)
            Spacer(Modifier.height(16.dp))
        }
        StatusScrim(topInset, scroll)
    }
}

/**
 * A veil over the status bar's place, so that the clock and the icons stay readable: thin over the
 * cover, and the screen's background once the cover has scrolled away under it.
 */
@Composable
private fun StatusScrim(height: Dp, scroll: ScrollState) {
    val background = MaterialTheme.colorScheme.background
    Box(
        Modifier.fillMaxWidth().height(height).testTag("status-scrim").drawBehind {
            val away = if (size.width > 0f) (scroll.value / size.width).coerceIn(0f, 1f) else 0f
            val top = SCRIM_OVER_COVER + (1f - SCRIM_OVER_COVER) * away
            drawRect(
                Brush.verticalGradient(
                    listOf(background.copy(alpha = top), background.copy(alpha = away)),
                ),
            )
        },
    )
}

private const val SCRIM_OVER_COVER = 0.45f

/** The test tag of the song view's scrolling column. */
const val SONG_SCROLL = "song-scroll"

/** The cover's bottom corners (SPEC-expressive-look, 16). */
internal val CoverCorner = 44.dp

/** The song's title: 52 sp, shrinking like the other hero titles (SPEC-expressive-look, 1). */
private val SongTitleSteps = listOf(52.sp, 45.sp, 40.sp, 34.sp)

/** The place of a cover the song does not have: the cookie with the note, and the words. */
/** The swipe's first page: the file's cover, as the list's row grows into it. */
@Composable
private fun FileCover(state: SongState, shown: ImageBitmap?) {
    Box(
        Modifier.fillMaxSize()
            .coverLanding(state.uri, shown, CoverCorner)
            .clip(RoundedCornerShape(bottomStart = CoverCorner, bottomEnd = CoverCorner))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center,
    ) {
        when {
            shown != null ->
                Image(
                    shown,
                    contentDescription = null,
                    Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            // Not while a cover is still being loaded: only a song that has none.
            !state.hasCover -> NoCover()
        }
    }
}

@Composable
private fun NoCover() {
    val colors = MaterialTheme.colorScheme
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            Modifier.size(200.dp).background(colors.primaryContainer, CookieShape()),
            Alignment.Center,
        ) {
            Icon(
                painterResource(R.drawable.ic_setup_music),
                contentDescription = null,
                Modifier.size(80.dp),
                tint = colors.onPrimaryContainer,
            )
        }
        Text(
            stringResource(R.string.song_no_cover),
            color = colors.onSurfaceVariant,
            fontSize = 15.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight(650),
        )
    }
}
