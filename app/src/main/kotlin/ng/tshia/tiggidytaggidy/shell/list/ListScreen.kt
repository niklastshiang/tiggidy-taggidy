package ng.tshia.tiggidytaggidy.shell.list

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.material3.pulltorefresh.pullToRefresh
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.library.Requirement
import ng.tshia.tiggidytaggidy.pipeline.RequestReach
import ng.tshia.tiggidytaggidy.shell.BarCounts
import ng.tshia.tiggidytaggidy.shell.BarRoom
import ng.tshia.tiggidytaggidy.shell.MarksSheet
import ng.tshia.tiggidytaggidy.shell.Place
import ng.tshia.tiggidytaggidy.shell.PlacesBar
import ng.tshia.tiggidytaggidy.shell.duplicates.DuplicatesCard
import ng.tshia.tiggidytaggidy.shell.duplicates.DuplicatesOffer
import ng.tshia.tiggidytaggidy.shell.egg.KNOCK_PAUSE_MS
import ng.tshia.tiggidytaggidy.shell.egg.Knocks
import ng.tshia.tiggidytaggidy.shell.egg.LocalEgg
import ng.tshia.tiggidytaggidy.shell.parts.HeroText
import ng.tshia.tiggidytaggidy.shell.parts.Record
import ng.tshia.tiggidytaggidy.shell.parts.TiggidyLoading
import ng.tshia.tiggidytaggidy.shell.parts.motionAllowed
import ng.tshia.tiggidytaggidy.shell.parts.segmentedCorners
import ng.tshia.tiggidytaggidy.shell.settings.ListOrder
import ng.tshia.tiggidytaggidy.shell.setup.StepStatus
import ng.tshia.tiggidytaggidy.shell.status.StatusCardState
import ng.tshia.tiggidytaggidy.shell.status.StatusSlot
import ng.tshia.tiggidytaggidy.shell.studio.StudioCard
import ng.tshia.tiggidytaggidy.shell.studio.StudioSheet
import ng.tshia.tiggidytaggidy.shell.studio.StudioTaps
import ng.tshia.tiggidytaggidy.shell.studio.StudioView
import ng.tshia.tiggidytaggidy.shell.update.UpdateOffer
import ng.tshia.tiggidytaggidy.shell.update.UpdateOfferCard
import ng.tshia.tiggidytaggidy.shell.wrapup.WrapUpCard
import ng.tshia.tiggidytaggidy.shell.wrapup.WrapUpOffer

/**
 * The list as drawn in `docs/drawings/Main.dc.html` and `ListUnfolded.dc.html`: the title, the
 * order and the filter, then in one lazy column the notices, the progress card, the groups of new
 * songs and the existing songs (folded to one card, or unfolded); over it the bar at the bottom
 * with "Start now" beside it. The same screen is the place Suggestions while
 * [ListState.onlySuggestions] is on: only the songs that have one, without groups
 * (SPEC-settings-tiles 12). Stateless: [state] says what to draw, the callbacks say what the user
 * did; [thumbnails] loads a row's small cover (off the main thread). Only the rows on screen are
 * composed. As long as a word is typed in [search] the hits stand in place of the list, whose place
 * is kept. Pulling the songs down at their top is told to [onPulled] and starts the work, or asks
 * first where it costs battery (SPEC-pull-to-start).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ListScreen(
    state: ListState,
    thumbnails: ThumbnailLoader,
    onOpenSong: (Uri) -> Unit,
    onOpenSettings: () -> Unit,
    onToggleFilter: () -> Unit,
    onToggleExisting: () -> Unit,
    onFix: (StepStatus) -> Unit,
    onCancel: () -> Unit,
    onStartSync: () -> Unit,
    modifier: Modifier = Modifier,
    onPulled: () -> Unit = {},
    onAskTakeBackLastRun: () -> Unit = {},
    onTop: Boolean = true,
    search: ListSearch = remember { ListSearch() },
    onToggleGroup: (GroupId) -> Unit = {},
    onOrder: (ListOrder) -> Unit = {},
    onShowSongs: () -> Unit = {},
    onOpenLog: () -> Unit = {},
    onLookThrough: () -> Unit = {},
    onAcceptAll: () -> Unit = {},
    onConfirmAcceptAll: () -> Unit = {},
    onDismissQuestion: () -> Unit = {},
    onCancelAcceptAll: () -> Unit = {},
    onDismissAcceptAll: () -> Unit = {},
    onAskTakeBackRun: () -> Unit = {},
    onConfirmTakeBackRun: () -> Unit = {},
    onDismissTakeBackRun: () -> Unit = {},
    onNotNowGenreMood: () -> Unit = {},
    onDownloadGenreMood: () -> Unit = {},
    onTryGrantsAgain: () -> Unit = {},
    lowWithoutCharger: () -> Boolean = { false },
    pluggedIn: () -> Boolean = { false },
    requestReach: () -> RequestReach = { RequestReach.UNMETERED },
    statusCard: StatusCardState? = null,
    /** How many songs are there twice, a cover of one, and the way to them (SPEC-duplicates 12). */
    duplicates: DuplicatesOffer = DuplicatesOffer(),
    /** The view behind the status card (SPEC-studio-view); null: the card opens nothing. */
    studio: StudioView? = null,
    /** The card of the Wrap-Up, from 21 June to 5 July (SPEC-wrap-up 14). */
    wrapUp: WrapUpOffer? = null,
    /** The card that asks once whether the app updates itself; null: it was answered. */
    updateOffer: UpdateOffer? = null,
) {
    var explained by remember { mutableStateOf<SongRow?>(null) }
    // The dialog is open while there is a tap; five of them on its button wake the Easter egg.
    val knocks = remember { Knocks() }
    val button = remember { ButtonPlace() }
    val egg = LocalEgg.current
    if (knocks.count > 0) {
        SyncDialog(
            state,
            lowWithoutCharger = remember { lowWithoutCharger() },
            charging = remember { pluggedIn() },
            reach = remember { requestReach() },
            onStart = {
                knocks.forget()
                onStartSync()
            },
            onDismiss = knocks::forget,
            onBeside = { at ->
                if (egg == null || !button.has(at)) {
                    knocks.forget()
                } else if (knocks.again()) {
                    knocks.forget()
                    egg.start()
                }
            },
        )
    }
    LaunchedEffect(knocks.count) {
        if (knocks.count > 1) {
            delay(KNOCK_PAUSE_MS)
            knocks.forget()
        }
    }
    state.accept.takeBack?.let {
        LastRunDialog(
            it.songs,
            state.accept.takeBackList,
            onConfirm = onConfirmTakeBackRun,
            onDismiss = onDismissTakeBackRun,
        )
    }
    state.accept.question?.let { AcceptAllDialog(it, onConfirmAcceptAll, onDismissQuestion) }
    explained?.let { MarksSheet(it.title, it.marks) { explained = null } }
    if (studio?.open == true) {
        StudioSheet(
            StudioCard(statusCard, state.progress),
            studio.state,
            thumbnails,
            StudioTaps(
                onClosed = studio.onClosed,
                onSong = onOpenSong,
                onDetails = studio.onDetails,
                onWorkNow = knocks::first,
                onLookThrough = onLookThrough,
                onTryAgain = onTryGrantsAgain,
                onCancel = onCancel,
            ),
        )
    }
    val suggestions = state.onlySuggestions
    BackHandler(enabled = onTop && suggestions, onBack = onShowSongs)
    Box(modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            var opening by remember { mutableStateOf(false) }
            val field = search.input
            if (field == null) {
                TopBar(
                    stringResource(
                        if (suggestions) R.string.place_suggestions else R.string.list_title,
                    ),
                    canSearch = !suggestions,
                    lastRun = state.lastRunSongs > 0,
                    onTakeBack = onAskTakeBackLastRun,
                    onSearch = {
                        opening = true
                        search.open()
                    },
                )
            } else {
                SearchField(field, focused = opening, onClose = search::close)
                SideEffect { opening = false }
                BackHandler(enabled = onTop, onBack = search::close)
            }
            // Rows move to their new place only when the owner changed what is listed (14); a
            // rebuild from the background just places them (7). "Just places" is a snap and not "no
            // spec": an item that gets its spec in the frame in which it moves starts from a wrong
            // place.
            val context = LocalContext.current
            val scope = rememberCoroutineScope()
            var moving by remember { mutableStateOf<Job?>(null) }
            fun byOwner(action: () -> Unit): () -> Unit = {
                moving?.cancel()
                moving = scope.launch {
                    delay(MOVE_MS)
                    moving = null
                }
                action()
            }
            // The effects spring: quicker than the spatial one, and never beyond the place (14).
            val quick = MaterialTheme.motionScheme.defaultEffectsSpec<IntOffset>()
            val placement = if (moving != null && motionAllowed(context)) quick else snap()
            val justDone = rememberJustDone(state, onTop)
            if (suggestions) {
                // With only duplicates to decide on, "nothing" would be wrong; the space the line
                // keeps below it stays, or their card sticks to the title.
                if (state.suggestionSongs > 0 || duplicates.songs == 0)
                    SuggestionsLine(state.suggestionSongs)
                else Spacer(Modifier.size(14.dp))
            } else {
                OrderAndFilter(state.order, onOrder, state.onlyMissing, byOwner(onToggleFilter))
            }
            // What is above the songs: when it grows while the list stands at its top (a notice,
            // the progress card), the list goes to its start, so that it is seen. A lazy list keeps
            // the row it showed first in place, and the new part came in above it, out of sight
            // (found on the phone, 2026-12-03).
            // Each order has its own place, which begins at the top when the owner switches to it
            // (SPEC-long-list 14), and so does the place Suggestions.
            val list = key(state.order, suggestions) { rememberLazyListState() }
            val above =
                state.notices.size +
                    listOf(
                            state.genreMoodOffer != null,
                            updateOffer != null,
                            state.storageShort,
                            state.grantsLeft > 0,
                            state.lastRunResult != null,
                            state.ownersNote != null,
                            state.showsSuggestionsCard,
                            suggestions && duplicates.songs > 0,
                            !suggestions && wrapUp != null,
                            state.emptyReason != null,
                            state.progress != null,
                            statusCard != null && statusCard !is StatusCardState.Done,
                        )
                        .count { it }
            // What the owner meets first among the songs: when it changes (a song or a group
            // arrives above the rest), a list that stands at its top has to go to its start for the
            // same reason.
            val firstSong =
                if (suggestions) state.suggested.firstOrNull()?.let { Unit to it.uri }
                else
                    state.letters?.firstOrNull()?.let { it.letter to it.rows.firstOrNull()?.uri }
                        ?: state.newSongs.firstOrNull()?.let {
                            it.label to it.rows.firstOrNull()?.uri
                        }
            // Whether the list stands at its top is read here, while the content is composed and
            // before it is laid out anew: after that the list has kept its first item in place and
            // stands at index 2 or 3 (the head of the list has no height when nothing is above the
            // songs), and a list the owner left at its top could no more be told from one he
            // scrolled.
            val standsAtTop by
                remember(list) {
                    derivedStateOf {
                        list.firstVisibleItemIndex <= 1 && list.firstVisibleItemScrollOffset == 0
                    }
                }
            val goToStart = standsAtTop
            LaunchedEffect(above, firstSong, list) { if (goToStart) list.scrollToItem(0) }
            val typed = search.typed.orEmpty()
            val hits = remember(state.songs, typed) { state.songs.matching(typed) }
            if (hits != null) {
                val focus = LocalFocusManager.current
                SearchHits(
                    typed,
                    hits,
                    state.order,
                    state.onlyMissing,
                    thumbnails,
                    onOpenSong = {
                        // The keyboard goes with the search, not into the song's view.
                        focus.clearFocus()
                        onOpenSong(it)
                    },
                    onMarks = { explained = it },
                )
                return@Column
            }
            val pull = rememberPullToRefreshState()
            PullToStart(
                pull,
                enabled = !suggestions,
                onPull = {
                    onPulled()
                    val working = statusCard is StatusCardState.Working
                    if (pullAsksFirst(state, working, lowWithoutCharger(), pluggedIn())) {
                        scope.launch {
                            pull.atItsPlace()
                            knocks.first()
                        }
                    } else {
                        onStartSync()
                    }
                },
            ) {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    state = list,
                    // No row and no button lies under the bar of letters.
                    contentPadding =
                        PaddingValues(
                            end = if (state.letters == null || suggestions) 0.dp else BesideLetters,
                            // The last row can be read and tapped above the bar.
                            bottom = BarRoom,
                        ),
                ) {
                    item(key = "head") {
                        // Never without a height: a lazy list skips such a first item, takes itself
                        // for scrolled and keeps the pull at its top (SPEC-pull-to-start 7).
                        Column(Modifier.animateItem(null, placement, null).heightIn(min = 1.dp)) {
                            // What the app is doing and what it needs is said above the songs only.
                            if (!suggestions) {
                                StatusSlot(
                                    statusCard,
                                    onWorkNow = knocks::first,
                                    onLookThrough = onLookThrough,
                                    onTryAgain = onTryGrantsAgain,
                                    onOpen = studio?.onOpen,
                                ) {
                                    state.progress?.let { card ->
                                        ProgressCard(card, onCancel, studio?.onOpen)
                                    }
                                }
                                state.genreMoodOffer?.let {
                                    GenreMoodNotice(
                                        it,
                                        state.modelsMetered,
                                        onNotNowGenreMood,
                                        onDownloadGenreMood,
                                    )
                                }
                                updateOffer?.let { UpdateOfferCard(it) }
                                for (notice in state.notices) {
                                    key(notice.step) {
                                        Notice(notice, state.waitingForAlignment, onFix)
                                    }
                                }
                                if (state.storageShort) StorageShortNotice()
                                // The status card says it (state 13); the notice stays where none
                                // is wired.
                                if (state.grantsLeft > 0 && statusCard == null)
                                    GrantsLeftNotice(state.grantsLeft, onTryGrantsAgain)
                            }
                            if (suggestions && duplicates.songs > 0) {
                                DuplicatesCard(duplicates, thumbnails)
                            }
                            state.lastRunResult?.let { result -> LastRunLine(result) }
                            state.ownersNote?.let { note -> OwnersLine(note) }
                            if (state.showsSuggestionsCard) {
                                SuggestionsCard(
                                    state,
                                    canTakeBack = state.acceptRunTakeBack,
                                    onAcceptAll = onAcceptAll,
                                    onCancel = onCancelAcceptAll,
                                    onDismiss = onDismissAcceptAll,
                                    onTakeBack = onAskTakeBackRun,
                                )
                            }
                            if (!suggestions) {
                                wrapUp?.let { WrapUpCard(it) }
                                state.emptyReason?.let { EmptyText(it, state.emptyBlockedBy) }
                            }
                            // Without a status card the progress card keeps its old place.
                            if (statusCard == null && !suggestions) {
                                state.progress?.let { card -> ProgressCard(card, onCancel) }
                            }
                        }
                    }
                    val look = RowLook(placement, justDone)
                    if (suggestions) {
                        suggested(state.suggested, thumbnails, look, onOpenSong) { explained = it }
                        return@LazyColumn
                    }
                    if (state.letters != null) {
                        letters(state.letters, thumbnails, look, onOpenSong) { explained = it }
                        return@LazyColumn
                    }
                    val toggle = { id: GroupId -> byOwner { onToggleGroup(id) }() }
                    newSongs(state, thumbnails, look, onOpenSong, toggle) { explained = it }
                    existingSongs(
                        state.existing,
                        thumbnails,
                        look,
                        onOpenSong,
                        byOwner(onToggleExisting),
                        toggle,
                    ) {
                        explained = it
                    }
                }
                if (!suggestions) {
                    state.letters?.let { LetterBar(it, list, Modifier.padding(bottom = BarRoom)) }
                }
            }
        }
        if (search.input == null) {
            PlacesBar(
                if (suggestions) Place.SUGGESTIONS else Place.SONGS,
                BarCounts(state.arrived.size, state.suggestionSongs + duplicates.songs),
                onPlace = {
                    when (it) {
                        Place.SONGS -> onShowSongs()
                        Place.SUGGESTIONS -> onLookThrough()
                        Place.LOG -> onOpenLog()
                        Place.SETTINGS -> onOpenSettings()
                    }
                },
                onTop,
                onWork = knocks::first,
                taps = maxOf(0, knocks.count - 1),
                onWorkPlaced = { button.coordinates = it },
            )
        }
    }
}

/**
 * The songs, which can be pulled down at their top while [enabled]. The sign that it was felt stays
 * for [PULLED_MS] and says nothing about the work: that is the status card's.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PullToStart(
    pull: PullToRefreshState,
    enabled: Boolean,
    onPull: () -> Unit,
    content: @Composable BoxScope.() -> Unit,
) {
    var pulled by remember { mutableStateOf(false) }
    LaunchedEffect(pulled) {
        if (pulled) {
            delay(PULLED_MS)
            pulled = false
        }
    }
    Box(
        Modifier.fillMaxSize().pullToRefresh(pulled, pull, enabled) {
            pulled = true
            onPull()
        },
    ) {
        content()
        if (enabled) {
            PullSign(pull, pulled, Modifier.align(Alignment.TopCenter))
        }
    }
}

/**
 * Waits until the sign of a pull that counts is back at its place. A window that opens before costs
 * the phone the pictures of that way, and the sign jumps.
 */
@OptIn(ExperimentalMaterial3Api::class)
private suspend fun PullToRefreshState.atItsPlace() {
    snapshotFlow { distanceFraction }.first { it <= AT_ITS_PLACE }
}

/**
 * The record under the finger (SPEC-record 6): the pull turns it, one round up to where letting go
 * counts. Once [pulled] it goes on by itself from the angle it has, until the sign is out of sight:
 * the sign's own way back turns nothing.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PullSign(pull: PullToRefreshState, pulled: Boolean, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    // The rounds the record had when the finger let go; null while the finger turns it.
    var letGoAt by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(pulled) {
        if (pulled) {
            if (letGoAt == null) letGoAt = pull.distanceFraction
        } else {
            snapshotFlow { pull.distanceFraction }.first { it <= 0f }
            letGoAt = null
        }
    }
    PullToRefreshDefaults.IndicatorBox(
        state = pull,
        isRefreshing = pulled,
        modifier = modifier.size(56.dp),
        containerColor = colors.primaryContainer,
        elevation = 0.dp,
    ) {
        Box(
            Modifier.testTag(PULL_RECORD).graphicsLayer {
                rotationZ = (letGoAt ?: pull.distanceFraction) * 360
            },
        ) {
            if (letGoAt == null) Record({ 0f }, 40.dp, colors.onPrimaryContainer)
            else TiggidyLoading(null, size = 40.dp, color = colors.onPrimaryContainer)
        }
    }
}

/** The sign's place is 1; closer than this no eye sees it move. */
private const val AT_ITS_PLACE = 1.01f

/** The record of a pull, turning or not, for the tests. */
internal const val PULL_RECORD = "pull_record"

/** How long the sign of a pull stays once the owner has let go. */
internal const val PULLED_MS = 1_000L

/** Where the button "Start now" is; not a state, since only a tap asks for it. */
private class ButtonPlace {
    var coordinates: LayoutCoordinates? = null

    /** True when [at], a place on the screen, is on the button or hardly beside it. */
    fun has(at: Offset): Boolean {
        val of = coordinates?.takeIf { it.isAttached } ?: return false
        val start = of.positionOnScreen()
        val near = of.size.width * NEAR
        return Rect(start, of.size.toSize()).inflate(near).contains(at)
    }
}

/** How far beside the button a tap still counts, as a share of its width. */
private const val NEAR = 0.2f

/** The [title] and the buttons; [lastRun] says whether there is a run to take back. */
@Composable
private fun TopBar(
    title: String,
    canSearch: Boolean,
    lastRun: Boolean,
    onTakeBack: () -> Unit,
    onSearch: () -> Unit,
) {
    Row(
        Modifier.padding(start = 20.dp, end = 8.dp, top = 16.dp),
        verticalAlignment = Alignment.Top,
    ) {
        HeroText(title, Modifier.weight(1f))
        if (lastRun) {
            IconButton(onClick = onTakeBack) {
                Icon(
                    painterResource(R.drawable.ic_undo),
                    contentDescription = stringResource(R.string.last_run_button),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            // The button's place is kept, so that the title does not break differently
            // when the button comes and goes.
            Spacer(Modifier.size(48.dp))
        }
        if (canSearch) {
            IconButton(onClick = onSearch) {
                Icon(
                    painterResource(R.drawable.ic_search),
                    contentDescription = stringResource(R.string.search_button),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** How many songs wait, under the title of the place Suggestions; that none does, in full. */
@Composable
private fun SuggestionsLine(songs: Int) {
    Text(
        if (songs == 0) stringResource(R.string.suggestions_none)
        else pluralStringResource(R.plurals.suggestions_waiting, songs, songs),
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 14.dp),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontSize = 15.sp,
        lineHeight = 21.sp,
    )
}

/** The switch between the two orders and the filter, in one row as long as both fit. */
@Composable
private fun OrderAndFilter(
    order: ListOrder,
    onOrder: (ListOrder) -> Unit,
    onlyMissing: Boolean,
    onToggleFilter: () -> Unit,
) {
    FlowRow(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OrderSwitch(order, onOrder)
        FilterToggle(onlyMissing, onToggleFilter)
    }
}

@Composable
private fun OrderSwitch(order: ListOrder, onOrder: (ListOrder) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val description = stringResource(R.string.list_order)
    Row(
        Modifier.semantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        for (option in ListOrder.entries) {
            ToggleButton(
                checked = option == order,
                onCheckedChange = { if (it) onOrder(option) },
                Modifier.heightIn(min = 48.dp),
                shapes =
                    if (option == ListOrder.TIME) ButtonGroupDefaults.connectedLeadingButtonShapes()
                    else ButtonGroupDefaults.connectedTrailingButtonShapes(),
                colors =
                    ToggleButtonDefaults.colors(
                        containerColor = colors.surfaceContainerHigh,
                        contentColor = colors.onSurface,
                        checkedContainerColor = colors.primary,
                        checkedContentColor = colors.onPrimary,
                    ),
                contentPadding = PaddingValues(horizontal = 20.dp),
            ) {
                Text(
                    stringResource(
                        when (option) {
                            ListOrder.TIME -> R.string.list_order_time
                            ListOrder.NAME -> R.string.list_order_name
                        },
                    ),
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight(650),
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun FilterToggle(selected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val description = stringResource(R.string.list_filter)
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = {
            Text(
                stringResource(R.string.list_filter_short),
                // The short name shares the row with the switch; a screen reader hears the whole.
                Modifier.clearAndSetSemantics { contentDescription = description },
                fontSize = 15.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight(650),
            )
        },
        modifier = Modifier.heightIn(min = 48.dp),
        leadingIcon = {
            Icon(
                painterResource(if (selected) R.drawable.ic_check else R.drawable.ic_filter),
                contentDescription = null,
            )
        },
        shape = RoundedCornerShape(24.dp),
        // Filled either way (SPEC-expressive-look, 8); switched on, it takes the stronger colour.
        colors =
            FilterChipDefaults.filterChipColors(
                containerColor = colors.secondaryContainer,
                labelColor = colors.onSecondaryContainer,
                iconColor = colors.onSecondaryContainer,
                selectedContainerColor = colors.primary,
                selectedLabelColor = colors.onPrimary,
                selectedLeadingIconColor = colors.onPrimary,
            ),
        border = null,
    )
}

private fun LazyListScope.newSongs(
    state: ListState,
    thumbnails: ThumbnailLoader,
    look: RowLook,
    onOpenSong: (Uri) -> Unit,
    onToggleGroup: (GroupId) -> Unit,
    onMarks: (SongRow) -> Unit,
) {
    for (group in state.newSongs) {
        item(key = "new:${group.label}") {
            Box(Modifier.animateItem(null, look.placement, null)) {
                GroupHeader(group, start = 20.dp, end = 20.dp, onToggleGroup)
            }
        }
        if (group.large) {
            items(group.rows, key = { it.uri.toString() }) {
                Box(Modifier.animateItem(null, look.placement, null)) {
                    SongCardView(it, thumbnails, onOpenSong, onMarks, look.justDone[it.uri])
                }
            }
        } else {
            val count = group.rows.size
            itemsIndexed(group.rows, key = { _, row -> row.uri.toString() }) { index, row ->
                Box(Modifier.animateItem(null, look.placement, null)) {
                    SongRowView(
                        row,
                        thumbnails,
                        onOpenSong,
                        onMarks,
                        segmentedCorners(index, count, outer = 20.dp),
                        justDone = look.justDone[row.uri],
                    )
                }
            }
        }
    }
}

/** The list in A–Z: a header per letter, then its songs (SPEC-long-list 11). */
private fun LazyListScope.letters(
    letters: List<LetterGroup>,
    thumbnails: ThumbnailLoader,
    look: RowLook,
    onOpenSong: (Uri) -> Unit,
    onMarks: (SongRow) -> Unit,
) {
    for (group in letters) {
        item(key = "letter:${group.letter}") {
            Box(Modifier.animateItem(null, look.placement, null)) { LetterHeader(group.letter) }
        }
        val count = group.rows.size
        itemsIndexed(group.rows, key = { _, row -> row.uri.toString() }) { index, row ->
            Box(Modifier.animateItem(null, look.placement, null)) {
                SongRowView(
                    row,
                    thumbnails,
                    onOpenSong,
                    onMarks,
                    segmentedCorners(index, count, outer = 20.dp),
                    justDone = look.justDone[row.uri],
                )
            }
        }
    }
}

/** The songs of the place Suggestions, one list without groups. */
private fun LazyListScope.suggested(
    rows: List<SongRow>,
    thumbnails: ThumbnailLoader,
    look: RowLook,
    onOpenSong: (Uri) -> Unit,
    onMarks: (SongRow) -> Unit,
) {
    itemsIndexed(rows, key = { _, row -> row.uri.toString() }) { index, row ->
        Box(Modifier.animateItem(null, look.placement, null)) {
            SongRowView(
                row,
                thumbnails,
                onOpenSong,
                onMarks,
                segmentedCorners(index, rows.size, outer = 20.dp),
                justDone = look.justDone[row.uri],
            )
        }
    }
}

/** How the rows move: where they are placed with animation, and which just became done. */
private class RowLook(
    val placement: FiniteAnimationSpec<IntOffset>,
    val justDone: Map<Uri, Set<Int>>,
)

/** What the rows leave free for the bar of letters; their own margin of 12 dp comes on top. */
private val BesideLetters = LetterBarWidth + 4.dp - 12.dp

/** How long after the owner's tap rows may still move to a new place. */
private const val MOVE_MS = 700L

/** The existing songs: one card, folded to its summary or unfolded into its groups. */
private fun LazyListScope.existingSongs(
    existing: ExistingPart,
    thumbnails: ThumbnailLoader,
    look: RowLook,
    onOpenSong: (Uri) -> Unit,
    onToggle: () -> Unit,
    onToggleGroup: (GroupId) -> Unit,
    onMarks: (SongRow) -> Unit,
) {
    if (existing.summary.songs == 0) return
    // The card ends with the last row, or with the header of a last group that is folded.
    val lastGroup = existing.groups.lastOrNull()
    val lastUri = lastGroup?.rows?.lastOrNull()?.uri
    item(key = "existing") {
        Box(Modifier.animateItem(null, look.placement, null).padding(top = 10.dp)) {
            ExistingCard(existing, onToggle, closed = existing.folded || existing.groups.isEmpty())
        }
    }
    for (group in existing.groups) {
        item(key = "old:${group.label}") {
            Box(Modifier.animateItem(null, look.placement, null)) {
                CardBody(last = group == lastGroup && group.rows.isEmpty()) {
                    GroupHeader(group, start = 18.dp, end = 18.dp, onToggleGroup)
                }
            }
        }
        val count = group.rows.size
        itemsIndexed(group.rows, key = { _, row -> row.uri.toString() }) { index, row ->
            Box(Modifier.animateItem(null, look.placement, null)) {
                CardBody(last = row.uri == lastUri) {
                    // Inside the card the rows take the next higher surface, so each still reads
                    // as its own.
                    SongRowView(
                        row,
                        thumbnails,
                        onOpenSong,
                        onMarks,
                        segmentedCorners(index, count, outer = 20.dp),
                        MaterialTheme.colorScheme.surfaceContainerHigh,
                        look.justDone[row.uri],
                    )
                }
            }
        }
    }
}

/** The tonal body of the existing songs' card around one lazy item; [last] rounds its bottom. */
@Composable
internal fun CardBody(last: Boolean, content: @Composable () -> Unit) {
    val shape =
        if (last) RoundedCornerShape(bottomStart = 24.dp, bottomEnd = 24.dp)
        else RoundedCornerShape(0.dp)
    Box(
        Modifier.padding(horizontal = 12.dp)
            .background(MaterialTheme.colorScheme.surfaceContainer, shape)
            .padding(bottom = if (last) 8.dp else 0.dp),
    ) {
        content()
    }
}

/** The sentence of a list without songs, under the notices. */
@Composable
private fun EmptyText(reason: EmptyReason, blockedBy: List<Requirement>) {
    Text(
        when (reason) {
            EmptyReason.WAITING_FOR_PERMISSIONS -> {
                val names = blockedBy.map { stringResource(it.label) }
                val joined =
                    if (names.size < 2) names.joinToString("")
                    else
                        stringResource(
                            R.string.list_empty_names_and,
                            names.dropLast(1).joinToString(", "),
                            names.last(),
                        )
                stringResource(R.string.list_empty_waiting, joined)
            }
            EmptyReason.READING -> stringResource(R.string.list_empty_reading)
            EmptyReason.NO_SONGS -> stringResource(R.string.list_empty_none)
        },
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 24.dp),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontSize = 16.sp,
        lineHeight = 24.sp,
    )
}
