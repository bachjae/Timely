package com.example

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import com.example.data.local.AppDatabase
import com.example.data.repository.PlannerRepository
import com.example.domain.alarm.Alarms
import com.example.domain.notifications.AppNotifications
import com.example.domain.notifications.BackgroundWork
import com.example.domain.notifications.LeaveAlertWorker
import com.example.ui.components.BottomDock
import com.example.ui.components.LocalBackdrop
import com.example.ui.components.ToastBar
import com.example.ui.components.backdropSource
import com.example.ui.components.rememberBackdrop
import com.example.ui.map.MapScreen
import com.example.ui.screens.AlarmSheet
import com.example.ui.screens.AutoSchedulePreviewSheet
import com.example.ui.screens.CalendarScreen
import com.example.ui.screens.FocusScreen
import com.example.ui.screens.KickoffDialog
import com.example.ui.screens.OnboardingScreen
import com.example.ui.screens.ProfileSheet
import com.example.ui.screens.ReminderEditorSheet
import com.example.ui.screens.TaskEditorSheet
import com.example.ui.screens.TodayScreen
import com.example.ui.screens.WrapupDialog
import com.example.ui.theme.TimelyColors
import com.example.ui.theme.TimelyTheme
import com.example.ui.viewmodel.FocusViewModel
import com.example.ui.viewmodel.ProfilePage
import com.example.ui.viewmodel.MapViewModel
import com.example.ui.viewmodel.NavigateRequest
import com.example.ui.viewmodel.PlannerViewModel
import com.example.ui.viewmodel.PlannerViewModelFactory
import com.example.ui.viewmodel.Tab

/** Runtime permission prompts, asked in context when a feature first needs them. */
class Permissions(
    val notifications: () -> Unit,
    val calendar: () -> Unit,
    val location: () -> Unit,
    val backgroundLocation: () -> Unit
)

val LocalPermissions = staticCompositionLocalOf { Permissions({}, {}, {}, {}) }

class MainActivity : ComponentActivity() {

    private val factory by lazy {
        val repository = PlannerRepository(AppDatabase.getDatabase(applicationContext), applicationContext)
        PlannerViewModelFactory(application, repository)
    }
    private val planner: PlannerViewModel by viewModels { factory }
    private val focus: FocusViewModel by viewModels { factory }
    private val map: MapViewModel by viewModels { factory }

    // Android shows one permission dialog at a time and drops a second request made while one is
    // up, so prompts asked together (location, then notifications on Save) run one after another.
    // The queue is kept by name across rotation; the system re-delivers the open dialog's answer
    // to the new activity, which then asks the next one.
    private enum class Ask { NOTIFICATIONS, CALENDAR, LOCATION, BACKGROUND_LOCATION }
    private val queued = ArrayDeque<Ask>()
    private var asking: Ask? = null
    private fun ask(request: Ask) {
        if (asking != null || !lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) {
            if (request != asking && request !in queued) queued.addLast(request)
            return
        }
        asking = request
        val launched = runCatching {
            when (request) {
                Ask.NOTIFICATIONS -> notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                Ask.CALENDAR -> calendarPermission.launch(Manifest.permission.READ_CALENDAR)
                Ask.LOCATION -> locationPermission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                Ask.BACKGROUND_LOCATION -> backgroundLocationPermission.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
            }
        }.isSuccess
        if (!launched) answered(request)
    }
    /**
     * Only the answer to the prompt actually showing moves the queue on. Answers normally arrive
     * just before onResume; the next prompt then waits for onResume, so its own launch is never
     * mistaken for the one that just answered.
     */
    private fun answered(request: Ask) {
        if (asking != request) return
        asking = null
        if (lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) askNext()
    }
    private fun askNext() {
        if (asking == null) queued.removeFirstOrNull()?.let(::ask)
    }


    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(KEY_ASKING, asking?.name)
        outState.putStringArrayList(KEY_QUEUED, ArrayList(queued.map { it.name }))
    }
    private fun granted(permission: String) =
        androidx.core.content.ContextCompat.checkSelfPermission(this, permission) == android.content.pm.PackageManager.PERMISSION_GRANTED

    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { answered(Ask.NOTIFICATIONS) }
    private val calendarPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        planner.scanDeviceCalendars()
        answered(Ask.CALENDAR)
    }
    private val locationPermission = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        map.onLocationPermission()
        planner.refreshDeparturesNow()
        LeaveAlertWorker.enqueue(applicationContext, 0)
        answered(Ask.LOCATION)
    }
    private val backgroundLocationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        answered(Ask.BACKGROUND_LOCATION)
        planner.viewModelScopeRearm()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        savedInstanceState?.let { saved ->
            asking = saved.getString(KEY_ASKING)?.let { runCatching { Ask.valueOf(it) }.getOrNull() }
            saved.getStringArrayList(KEY_QUEUED)?.mapNotNullTo(queued) { runCatching { Ask.valueOf(it) }.getOrNull() }
        }
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        AppNotifications.ensureChannels(applicationContext)
        BackgroundWork.schedule(applicationContext)
        LeaveAlertWorker.enqueue(applicationContext, 0)
        handleIntent(intent)

        val permissions = Permissions(
            notifications = {
                if (Build.VERSION.SDK_INT >= 33 && !granted(Manifest.permission.POST_NOTIFICATIONS)) ask(Ask.NOTIFICATIONS)
            },
            calendar = { ask(Ask.CALENDAR) },
            location = { ask(Ask.LOCATION) },
            backgroundLocation = {
                if (Build.VERSION.SDK_INT >= 29) ask(Ask.BACKGROUND_LOCATION)
            }
        )

        setContent {
            TimelyTheme {
                CompositionLocalProvider(LocalPermissions provides permissions) {
                    TimelyRoot(planner, focus, map)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        // Answers arrive before onResume (a re-created activity gets them at onStart). A prompt
        // still marked open here never answered, so drop it rather than block later prompts;
        // tapping the feature again asks afresh.
        asking = null
        askNext()
        com.example.domain.focus.FocusRules.revalidate(applicationContext)
        focus.onResume()
        planner.refreshDeparturesNow()
    }

    /** "Navigate" from a leave alert opens the map on that destination. */
    private fun handleIntent(intent: Intent?) {
        if (intent?.action == Alarms.OPEN) {
            planner.showAlarms(true)
            intent.action = null
        }
        if (intent?.getStringExtra(AppNotifications.EXTRA_ACTION) == AppNotifications.ACTION_NAVIGATE) {
            planner.requestNavigate(
                NavigateRequest(
                    latitude = intent.getDoubleExtra(AppNotifications.EXTRA_LAT, 0.0),
                    longitude = intent.getDoubleExtra(AppNotifications.EXTRA_LON, 0.0),
                    name = intent.getStringExtra(AppNotifications.EXTRA_NAME).orEmpty(),
                    mode = intent.getStringExtra(AppNotifications.EXTRA_MODE) ?: "DRIVING",
                    startNow = intent.getBooleanExtra(AppNotifications.EXTRA_START_NOW, false),
                    targetKey = intent.getStringExtra(AppNotifications.EXTRA_TARGET_KEY)
                )
            )
            intent.removeExtra(AppNotifications.EXTRA_ACTION)
        }
    }

    private companion object {
        const val KEY_ASKING = "permission_asking"
        const val KEY_QUEUED = "permission_queued"
    }
}

@Composable
fun TimelyRoot(planner: PlannerViewModel, focus: FocusViewModel, map: MapViewModel) {
    val settings by planner.settings.collectAsState()
    Box(Modifier.fillMaxSize().background(TimelyColors.Canvas)) {
        val s = settings
        when {
            s == null -> Unit
            !s.onboardingCompleted -> OnboardingScreen(planner)
            else -> TimelyApp(planner, focus, map)
        }
    }
}

@Composable
fun TimelyApp(planner: PlannerViewModel, focus: FocusViewModel, map: MapViewModel) {
    val chrome by planner.chrome.collectAsState()
    val mapUi by map.ui.collectAsState()
    val backdrop = rememberBackdrop()
    val navigating = mapUi.guidance != null && !mapUi.minimized

    // Keep the screen on while guiding.
    val view = LocalView.current
    DisposableEffect(navigating) {
        view.keepScreenOn = navigating
        onDispose { view.keepScreenOn = false }
    }

    LaunchedEffect(chrome.navigate?.id) {
        chrome.navigate?.let { req ->
            map.preview(
                com.example.ui.viewmodel.Place(req.name, req.name, com.example.data.remote.LatLng(req.latitude, req.longitude)),
                com.example.domain.travel.TravelMode.from(req.mode),
                targetKey = req.targetKey,
                startWhenReady = req.startNow
            )
            planner.consumeNavigate()
        }
    }

    BackHandler(enabled = chrome.tab != Tab.TODAY && !navigating && mapUi.preview == null) { planner.setTab(Tab.TODAY) }

    CompositionLocalProvider(LocalBackdrop provides backdrop) {
        // Measure system bars, cutouts and IME once. Each tab gets only the space
        // left above the actual dock, including on three-button navigation devices.
        val keyboardOpen = WindowInsets.ime.getBottom(LocalDensity.current) > 0
        // Each tab keeps its own view choices (Week, Reminders…) while another tab is shown.
        val tabState = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
        Column(Modifier.fillMaxSize().background(TimelyColors.Canvas).safeDrawingPadding()) {
            Box(Modifier.fillMaxWidth().weight(1f).backdropSource(backdrop)) {
                AnimatedContent(
                    targetState = chrome.tab,
                    transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(160)) },
                    label = "tabs"
                ) { tab ->
                    tabState.SaveableStateProvider(tab.name) {
                        when (tab) {
                            Tab.TODAY -> TodayScreen(planner, focus)
                            Tab.CALENDAR -> CalendarScreen(planner)
                            Tab.MAP -> MapScreen(planner, map)
                            Tab.FOCUS -> FocusScreen(planner, focus)
                        }
                    }
                }
            }

            // The Calendars page shows its own sync messages above the modal sheet.
            if (!(chrome.profileOpen && chrome.profilePage == ProfilePage.SYNC)) ToastBar(chrome.toast, planner::clearToast)
            if (!keyboardOpen && !navigating && mapUi.preview == null) {
                BottomDock(chrome.tab, planner::setTab)
            }
        }

        if (chrome.alarmsOpen) AlarmSheet { planner.showAlarms(false) }
        if (chrome.profileOpen) ProfileSheet(planner)
        chrome.editingTask?.let { TaskEditorSheet(planner, it) }
        chrome.editingReminder?.let { ReminderEditorSheet(planner, it, chrome.reminderShortcut) }
        chrome.autoPreview?.let { AutoSchedulePreviewSheet(planner, it) }
        if (chrome.kickoffOpen) KickoffDialog(planner)
        if (chrome.wrapupOpen) WrapupDialog(planner)
    }
}
