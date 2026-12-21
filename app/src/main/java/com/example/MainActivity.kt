package com.example

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import com.example.data.local.AppDatabase
import com.example.data.repository.PlannerRepository
import com.example.domain.notifications.AppNotifications
import com.example.domain.notifications.BackgroundWork
import com.example.domain.notifications.LeaveAlertWorker
import com.example.ui.components.BottomDock
import com.example.ui.components.LocalBackdrop
import com.example.ui.components.ToastBar
import com.example.ui.components.backdropSource
import com.example.ui.components.rememberBackdrop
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
import com.example.ui.map.MapScreen
import com.example.ui.theme.TimelyColors
import com.example.ui.theme.TimelyTheme
import com.example.ui.viewmodel.FocusViewModel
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
    val backgroundLocation: () -> Unit,
    /** Timely's own page in system settings, for a permission that was permanently denied. */
    val openAppSettings: () -> Unit = {},
    /** The system Location switch. */
    val openLocationSettings: () -> Unit = {}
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

    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}
    private val calendarPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        planner.scanDeviceCalendars()
    }
    private val locationPermission = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        // An empty result means the request was interrupted, not answered.
        if (result.isNotEmpty()) {
            map.onPermissionResult(
                granted = result.values.any { it },
                canAskAgain = shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_FINE_LOCATION) ||
                    shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_COARSE_LOCATION)
            )
        }
        planner.refreshDeparturesNow()
        LeaveAlertWorker.enqueue(applicationContext, 0)
    }
    private val backgroundLocationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        planner.viewModelScopeRearm()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        AppNotifications.ensureChannels(applicationContext)
        BackgroundWork.schedule(applicationContext)
        LeaveAlertWorker.enqueue(applicationContext, 0)
        // A recreated activity, or one reopened from Recents, carries an intent already acted on.
        val replayed = savedInstanceState != null || intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        if (!replayed) handleIntent(intent)

        val permissions = Permissions(
            notifications = {
                if (Build.VERSION.SDK_INT >= 33) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            },
            calendar = { calendarPermission.launch(Manifest.permission.READ_CALENDAR) },
            location = {
                locationPermission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            },
            backgroundLocation = {
                if (Build.VERSION.SDK_INT >= 29) backgroundLocationPermission.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
            },
            openAppSettings = { runCatching { startActivity(appSettingsIntent(this)) } },
            openLocationSettings = { runCatching { startActivity(locationSettingsIntent()) } }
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
        focus.onResume()
        planner.refreshDeparturesNow()
    }

    /** "Navigate" from a leave alert opens the map on that destination. */
    private fun handleIntent(intent: Intent?) {
        if (intent?.getStringExtra(AppNotifications.EXTRA_ACTION) == AppNotifications.ACTION_NAVIGATE) {
            navigateRequestFrom(intent)?.let(planner::requestNavigate)
            intent.removeExtra(AppNotifications.EXTRA_ACTION)
        }
    }
}

fun appSettingsIntent(context: Context): Intent =
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))

fun locationSettingsIntent(): Intent = Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)

/** The directions a notification asks for, or null when it carries no usable destination. */
fun navigateRequestFrom(intent: Intent): NavigateRequest? {
    if (intent.getStringExtra(AppNotifications.EXTRA_ACTION) != AppNotifications.ACTION_NAVIGATE) return null
    val latitude = intent.getDoubleExtra(AppNotifications.EXTRA_LAT, 0.0)
    val longitude = intent.getDoubleExtra(AppNotifications.EXTRA_LON, 0.0)
    if (latitude == 0.0 && longitude == 0.0) return null
    if (latitude !in -90.0..90.0 || longitude !in -180.0..180.0) return null
    return NavigateRequest(
        latitude = latitude,
        longitude = longitude,
        name = intent.getStringExtra(AppNotifications.EXTRA_NAME).orEmpty(),
        mode = intent.getStringExtra(AppNotifications.EXTRA_MODE) ?: "DRIVING",
        startNow = intent.getBooleanExtra(AppNotifications.EXTRA_START_NOW, false),
        targetKey = intent.getStringExtra(AppNotifications.EXTRA_TARGET_KEY)
    )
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

    // A minimised trip leaves the Map tab; opening the Map again brings guidance back.
    LaunchedEffect(chrome.tab) { if (chrome.tab == Tab.MAP) map.minimize(false) }

    // Back steps out of guidance, then out of a route preview, then back to Today. It never
    // drops a trip in progress.
    val previewOpen = chrome.tab == Tab.MAP && mapUi.preview != null && mapUi.guidance == null
    BackHandler(enabled = chrome.tab != Tab.TODAY && !navigating && !previewOpen) { planner.setTab(Tab.TODAY) }
    BackHandler(enabled = previewOpen) { map.closePreview() }
    BackHandler(enabled = navigating) {
        map.minimize(true)
        planner.setTab(Tab.TODAY)
    }

    CompositionLocalProvider(LocalBackdrop provides backdrop) {
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().backdropSource(backdrop)) {
                AnimatedContent(
                    targetState = chrome.tab,
                    transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(160)) },
                    label = "tabs"
                ) { tab ->
                    when (tab) {
                        Tab.TODAY -> TodayScreen(planner, focus)
                        Tab.CALENDAR -> CalendarScreen(planner)
                        Tab.MAP -> MapScreen(planner, map)
                        Tab.FOCUS -> FocusScreen(planner, focus)
                    }
                }
            }

            // The dock stays away from a preview and full-screen guidance, not from a minimised trip.
            if (!navigating && (mapUi.preview == null || mapUi.guidance != null)) {
                Column(Modifier.align(Alignment.BottomCenter)) {
                    ToastBar(chrome.toast, planner::clearToast)
                    BottomDock(chrome.tab, planner::setTab)
                }
            } else if (chrome.tab != Tab.MAP) {
                ToastBar(chrome.toast, planner::clearToast, Modifier.align(Alignment.BottomCenter))
            }
        }

        if (chrome.profileOpen) ProfileSheet(planner)
        chrome.editingTask?.let { TaskEditorSheet(planner, it) }
        chrome.editingReminder?.let { ReminderEditorSheet(planner, it) }
        chrome.autoPreview?.let { AutoSchedulePreviewSheet(planner, it) }
        if (chrome.kickoffOpen) KickoffDialog(planner)
        if (chrome.wrapupOpen) WrapupDialog(planner)
    }
}
