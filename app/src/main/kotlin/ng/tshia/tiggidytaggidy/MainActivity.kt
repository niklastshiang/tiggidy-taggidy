package ng.tshia.tiggidytaggidy

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.map
import ng.tshia.tiggidytaggidy.shell.BarCounts
import ng.tshia.tiggidytaggidy.shell.ComesToFrontEffect
import ng.tshia.tiggidytaggidy.shell.Destination
import ng.tshia.tiggidytaggidy.shell.Place
import ng.tshia.tiggidytaggidy.shell.TiggidyShell
import ng.tshia.tiggidytaggidy.shell.assign.AssignRoute
import ng.tshia.tiggidytaggidy.shell.assign.AssignViewModel
import ng.tshia.tiggidytaggidy.shell.backup.BackupViewModel
import ng.tshia.tiggidytaggidy.shell.cleanup.CleanUpRoute
import ng.tshia.tiggidytaggidy.shell.cleanup.CleanUpViewModel
import ng.tshia.tiggidytaggidy.shell.duplicates.DuplicatesNote
import ng.tshia.tiggidytaggidy.shell.duplicates.DuplicatesRoute
import ng.tshia.tiggidytaggidy.shell.duplicates.DuplicatesUpToDate
import ng.tshia.tiggidytaggidy.shell.duplicates.DuplicatesViewModel
import ng.tshia.tiggidytaggidy.shell.duplicates.TrashRequests
import ng.tshia.tiggidytaggidy.shell.duplicates.WhichStaysRoute
import ng.tshia.tiggidytaggidy.shell.duplicates.duplicatesOffer
import ng.tshia.tiggidytaggidy.shell.licences.LicenceRoute
import ng.tshia.tiggidytaggidy.shell.licences.LicencesRoute
import ng.tshia.tiggidytaggidy.shell.licences.licenceSource
import ng.tshia.tiggidytaggidy.shell.list.ListRoute
import ng.tshia.tiggidytaggidy.shell.list.ListViewModel
import ng.tshia.tiggidytaggidy.shell.list.thumbnailLoader
import ng.tshia.tiggidytaggidy.shell.log.LogRoute
import ng.tshia.tiggidytaggidy.shell.log.LogViewModel
import ng.tshia.tiggidytaggidy.shell.news.NewsRoute
import ng.tshia.tiggidytaggidy.shell.news.NewsViewModel
import ng.tshia.tiggidytaggidy.shell.owner.AppOpen
import ng.tshia.tiggidytaggidy.shell.owner.GrantPassOutcome
import ng.tshia.tiggidytaggidy.shell.owner.GrantWorks
import ng.tshia.tiggidytaggidy.shell.owner.NoticeWork
import ng.tshia.tiggidytaggidy.shell.owner.PlatformSuggestionNotifier
import ng.tshia.tiggidytaggidy.shell.owner.showSuggestionsList
import ng.tshia.tiggidytaggidy.shell.owntext.OwnTextRoute
import ng.tshia.tiggidytaggidy.shell.owntext.OwnTextViewModel
import ng.tshia.tiggidytaggidy.shell.rememberNavigator
import ng.tshia.tiggidytaggidy.shell.settings.SettingsPlace
import ng.tshia.tiggidytaggidy.shell.settings.SettingsRoute
import ng.tshia.tiggidytaggidy.shell.settings.SettingsViewModel
import ng.tshia.tiggidytaggidy.shell.setup.SetupRoute
import ng.tshia.tiggidytaggidy.shell.setup.SetupViewModel
import ng.tshia.tiggidytaggidy.shell.setup.consentToModels
import ng.tshia.tiggidytaggidy.shell.setup.setupStore
import ng.tshia.tiggidytaggidy.shell.song.SongRoute
import ng.tshia.tiggidytaggidy.shell.song.SongViewModel
import ng.tshia.tiggidytaggidy.shell.startDestination
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import ng.tshia.tiggidytaggidy.shell.update.UpdateRoute
import ng.tshia.tiggidytaggidy.shell.update.UpdateViewModel
import ng.tshia.tiggidytaggidy.shell.wrapup.WrapUpNotifier
import ng.tshia.tiggidytaggidy.shell.wrapup.WrapUpOffer
import ng.tshia.tiggidytaggidy.shell.wrapup.WrapUpRoute
import ng.tshia.tiggidytaggidy.shell.wrapup.WrapUpViewModel
import ng.tshia.tiggidytaggidy.shell.wrapup.showWrapUp

/** The one activity: the theme, edge to edge, and the shell with its destinations. */
class MainActivity : ComponentActivity() {
    private val setup: SetupViewModel by viewModels()
    private val list: ListViewModel by viewModels()
    private val songs: SongViewModel by viewModels()
    private val assigning: AssignViewModel by viewModels()
    private val pasting: OwnTextViewModel by viewModels()
    private val settings: SettingsViewModel by viewModels()
    private val backup: BackupViewModel by viewModels()
    private val cleanUp: CleanUpViewModel by viewModels()
    private val news: NewsViewModel by viewModels()
    private val log: LogViewModel by viewModels()
    private val updates: UpdateViewModel by viewModels()
    private val duplicates: DuplicatesViewModel by viewModels()
    private val wrapUp: WrapUpViewModel by viewModels()

    /**
     * Counts the taps on the notification about suggestions that were not handled yet
     * (SPEC-app-shell, "The notification"): the first from the intent that started the activity,
     * later ones from [onNewIntent]. The composition opens the place Suggestions for each.
     */
    private val taps = mutableIntStateOf(0)

    /** The same for the notification of the Wrap-Up (SPEC-wrap-up 15). */
    private val wrapUpTaps = mutableIntStateOf(0)

    /**
     * A tap on the notification reaches the activity that is already there (it is single top).
     * Public so that a test delivers the intent as the system does.
     */
    public override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (PlatformSuggestionNotifier.opens(intent)) taps.intValue++
        if (WrapUpNotifier.opens(intent)) wrapUpTaps.intValue++
    }

    /**
     * The numbers for the bar under the settings and the log. Asked for only where the bar is
     * drawn: the list's state holder must not start working during the setup.
     */
    @Composable
    private fun barCounts(): BarCounts {
        val controller = list.controller
        val counts by
            remember(controller) {
                    controller.state.map { list ->
                        list?.let { BarCounts(it.arrived.size, it.suggestionSongs) } ?: BarCounts()
                    }
                }
                .collectAsState(BarCounts())
        val twice by duplicates.controller.state.collectAsState()
        return counts.copy(suggestions = counts.suggestions + (twice?.sets?.size ?: 0))
    }

    override fun onStart() {
        super.onStart()
        AppOpen.started()
        // What an earlier pass said is not said again (SPEC-status 2g).
        GrantPassOutcome.reset()
        NoticeWork.seen(this)
        // A window is visible: the grants of the songs are taken now (SPEC-write-grants 1).
        GrantWorks.of(this).visible()
    }

    override fun onStop() {
        GrantWorks.of(this).stopped()
        AppOpen.stopped()
        // Songs that still wait for the app are told to the owner now (SPEC-write-grants 7).
        // A turn of the screen stops the activity for a moment: nobody has left then.
        NoticeWork.stopped(this, isChangingConfigurations)
        super.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val thumbnails = thumbnailLoader(this)
        val texts = licenceSource(this)
        val backs = onBackPressedDispatcher
        val start = startDestination(setupStore(this).finished)
        // Built here, at the start, which is when the news window is decided (SPEC-whats-new 1).
        val newsController = news.controller
        // A recreated activity has been told already; its intent is the one that started it.
        if (savedInstanceState == null && PlatformSuggestionNotifier.opens(intent)) {
            taps.intValue = 1
        }
        if (savedInstanceState == null && WrapUpNotifier.opens(intent)) wrapUpTaps.intValue = 1
        setContent {
            val colours by settings.controller.colours.collectAsState()
            val thickness by settings.controller.textThickness.collectAsState()
            TiggidyTheme(colours = colours, thickness = thickness) {
                val navigator = rememberNavigator(start)
                val tapped = taps.intValue
                LaunchedEffect(tapped) {
                    if (tapped > 0) {
                        showSuggestionsList(
                            setupFinished = setupStore(this@MainActivity).finished,
                            navigator = navigator,
                            leaveSong = songs::leave,
                            lookThrough = list.controller::lookThrough,
                        )
                    }
                }
                val wrapUpTapped = wrapUpTaps.intValue
                LaunchedEffect(wrapUpTapped) {
                    if (wrapUpTapped > 0) {
                        showWrapUp(
                            setupFinished = setupStore(this@MainActivity).finished,
                            navigator = navigator,
                            leaveSong = songs::leave,
                        )
                    }
                }
                val yearly by wrapUp.controller.state.collectAsState()
                val openWrapUp = { navigator.open(Destination.WrapUp) }
                val showPlace = { place: Place ->
                    if (place == Place.SUGGESTIONS) list.controller.lookThrough()
                    // Also under the log and the settings, so that back leads to the songs.
                    else list.controller.showSongs()
                    navigator.showPlace(
                        when (place) {
                            Place.SONGS,
                            Place.SUGGESTIONS -> Destination.List
                            Place.LOG -> Destination.Log
                            Place.SETTINGS -> Destination.Settings
                        },
                    )
                }
                TiggidyShell(
                    navigator,
                    setup = { onTop ->
                        SetupRoute(
                            setup.flow,
                            setup.viewModelScope,
                            onDone = { navigator.reset(Destination.List) },
                            onTop = onTop,
                            backup = backup.controller,
                            onRestored = settings.controller::reload,
                        )
                    },
                    list = { onTop ->
                        DuplicatesUpToDate(duplicates.controller, onTop)
                        ComesToFrontEffect(onTop) { wrapUp.controller.reload() }
                        val twice by duplicates.controller.state.collectAsState()
                        ListRoute(
                            list.controller,
                            thumbnails,
                            consent = { consentToModels(this) },
                            onOpenSong = { navigator.open(Destination.Song(it)) },
                            onOpenSettings = { showPlace(Place.SETTINGS) },
                            onTop = onTop,
                            onOpenLog = { showPlace(Place.LOG) },
                            duplicates =
                                duplicatesOffer(twice) { navigator.open(Destination.Duplicates) },
                            studio = list.studio,
                            onOpenRunning = {
                                navigator.open(Destination.SettingsPage(SettingsPlace.RUNNING))
                            },
                            wrapUp =
                                yearly
                                    ?.takeIf { it.aboveSongs }
                                    ?.let {
                                        WrapUpOffer(it.wrapUp, openWrapUp, wrapUp.controller::later)
                                    },
                            updates = updates.controller,
                        )
                    },
                    song = { destination, onTop ->
                        SongRoute(
                            songs.controller(destination.uri),
                            onBack = backs::onBackPressed,
                            onTop = onTop,
                            onAssign = { navigator.open(Destination.Assign(destination.uri)) },
                            onOwnText = { navigator.open(Destination.OwnText(destination.uri)) },
                        )
                    },
                    assign = { destination ->
                        AssignRoute(
                            assigning.controller(destination.uri),
                            onBack = backs::onBackPressed,
                            onUsed = {
                                navigator.back()
                                assigning.leave()
                            },
                        )
                    },
                    onLeaveAssign = assigning::leave,
                    ownText = { destination ->
                        OwnTextRoute(
                            pasting.controller(destination.uri),
                            onBack = backs::onBackPressed,
                            onSaved = {
                                navigator.back()
                                pasting.leave()
                            },
                        )
                    },
                    onLeaveOwnText = pasting::leave,
                    onLeave = { songs.leave(it.uri) },
                    settings = { onTop ->
                        SettingsRoute(
                            settings.controller,
                            onBack = backs::onBackPressed,
                            onTop = onTop,
                            details = settings.details,
                            onOpen = { navigator.open(Destination.SettingsPage(it)) },
                            counts = barCounts(),
                            onPlace = showPlace,
                            updates = updates.controller,
                        )
                    },
                    settingsPage = { page, onTop ->
                        SettingsRoute(
                            settings.controller,
                            onBack = backs::onBackPressed,
                            onTop = onTop,
                            onLicences = { navigator.open(Destination.Licences) },
                            onCleanUp = {
                                cleanUp.controller.open()
                                navigator.open(Destination.CleanUp)
                            },
                            onWhatIsNew = newsController::openAll,
                            details = settings.details,
                            place = page.place,
                            onOpen = { navigator.open(Destination.SettingsPage(it)) },
                            leaveOut = settings.leaveOut,
                            backup = backup.controller,
                            updates = updates.controller,
                        )
                    },
                    duplicates = { onTop ->
                        DuplicatesRoute(
                            duplicates.controller,
                            thumbnails,
                            onBack = backs::onBackPressed,
                            onOpen = { navigator.open(Destination.WhichStays(it)) },
                            onTop = onTop,
                        )
                    },
                    whichStays = { destination, onTop ->
                        WhichStaysRoute(
                            duplicates.controller,
                            destination.uri,
                            thumbnails,
                            onBack = backs::onBackPressed,
                            onDone = { navigator.back() },
                            onTop = onTop,
                        )
                    },
                    log = { onTop ->
                        DuplicatesUpToDate(duplicates.controller, onTop)
                        ComesToFrontEffect(onTop) { wrapUp.controller.reload() }
                        val twice by duplicates.controller.state.collectAsState()
                        LogRoute(
                            log.controller,
                            thumbnails,
                            onOpenSong = { navigator.open(Destination.Song(it)) },
                            onTop = onTop,
                            counts = barCounts(),
                            onPlace = showPlace,
                            onBringBack = duplicates.controller::bringBack,
                            bringBackFailed = twice?.note == DuplicatesNote.FAILED,
                            wrapUp =
                                yearly
                                    ?.takeIf { it.inLog }
                                    ?.let { WrapUpOffer(it.wrapUp, openWrapUp) },
                        )
                    },
                    wrapUp = { onTop ->
                        val news by newsController.shown.collectAsState()
                        WrapUpRoute(
                            wrapUp.controller,
                            onClose = backs::onBackPressed,
                            onTop = onTop,
                            covered = news != null,
                            onRelease = newsController::open,
                        )
                    },
                    cleanUp = { onTop ->
                        CleanUpRoute(cleanUp.controller, onBack = backs::onBackPressed, onTop)
                    },
                    licences = {
                        LicencesRoute(
                            texts,
                            onBack = backs::onBackPressed,
                            onOpen = { navigator.open(Destination.Licence(it)) },
                        )
                    },
                    licence = { LicenceRoute(texts, it.id, onBack = backs::onBackPressed) },
                )
                // Above the screens: the answer comes whichever of them is there by then.
                if (navigator.current != Destination.Setup) {
                    TrashRequests(duplicates.controller)
                }
                NewsRoute(newsController)
                // Its state holder is not built during the setup either.
                if (navigator.current != Destination.Setup) {
                    val newsOpen by newsController.shown.collectAsState()
                    UpdateRoute(updates.controller, covered = newsOpen != null)
                }
            }
        }
    }
}
