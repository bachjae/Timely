package com.example

import android.Manifest
import android.os.Build
import android.content.Intent
import android.os.Bundle
import com.example.domain.companion.PairingLink
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import com.example.data.local.AppDatabase
import com.example.data.repository.PlannerRepository
import com.example.domain.notifications.BackgroundWork
import com.example.ui.components.AddEditTaskDialog
import com.example.ui.components.AddHabitDialog
import com.example.ui.components.CsvExportDialog
import com.example.ui.components.DayTemplateSheet
import com.example.ui.components.RunningLateSheet
import com.example.ui.components.CustomBottomNavDock
import com.example.ui.components.EveningWrapupDialog
import com.example.ui.screens.WeeklyReviewScreen
import com.example.ui.components.MorningKickoffDialog
import com.example.ui.components.SyncHubDialog
import com.example.ui.screens.AnalyticsScreen
import com.example.ui.screens.ExploreCategoriesScreen
import com.example.ui.screens.OnboardingScreen
import com.example.ui.screens.FocusPomodoroScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.TimeBlockedCalendarScreen
import com.example.ui.screens.TimmyScreen
import com.example.ui.screens.TodayScreen
import com.example.ui.theme.AutoPlanTheme
import com.example.ui.viewmodel.NavigationTab
import com.example.ui.viewmodel.PlannerViewModel
import com.example.ui.viewmodel.PlannerViewModelFactory
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val viewModel: PlannerViewModel by viewModels {
        val database = AppDatabase.getDatabase(applicationContext)
        val repository = PlannerRepository(database, applicationContext)
        PlannerViewModelFactory(application, repository)
    }

    private val requestNotificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* No-op either way -- TimmyMoodWorker checks the permission itself before posting. */ }

    /**
     * Read access to the phone's own calendars. On the way back we rescan regardless of the
     * answer: granted means we can list them, denied means the list is empty and the setup step
     * keeps offering the paste-a-link path instead.
     */
    private val requestCalendarPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { viewModel.scanDeviceCalendars() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Mood nudges, schedule reminders and calendar refresh. All fully local -- WorkManager
        // just wakes the app on a cadence; no server or push service is involved.
        BackgroundWork.schedule(applicationContext)

        joinFromLink(intent)

        setContent {
            AutoPlanTheme {
                // The permission prompt is no longer fired on launch: onboarding asks in the
                // app's own words first, and only then hands over to the OS dialog.
                AutoPlanRoot(
                    viewModel = viewModel,
                    onRequestNotificationPermission = {
                        if (Build.VERSION.SDK_INT >= 33) {
                            requestNotificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    },
                    onRequestCalendarPermission = {
                        requestCalendarPermission.launch(Manifest.permission.READ_CALENDAR)
                    }
                )
            }
        }
    }

    /**
     * A link arriving while the app is already open.
     *
     * Without this, tapping the same link twice in one session does nothing the second time --
     * Android delivers it here rather than through onCreate, and the pairing would silently not
     * happen.
     */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        joinFromLink(intent)
    }

    /**
     * Joins a shared companion from a tapped link or a scanned QR.
     *
     * Ignored when this phone is already sharing with someone: arriving at a link should never
     * quietly move a person from one pairing to another, because the pet, the streak and the jar
     * they had are all on the first one.
     */
    private fun joinFromLink(intent: Intent?) {
        val code = intent?.data?.toString()?.let { PairingLink.decode(it) } ?: return
        if (viewModel.uiState.value.pairingCode.isNotBlank()) return
        viewModel.pairCompanion(code, "You")
    }
}

/**
 * Chooses between first-run setup and the app proper.
 *
 * Nothing is shown until the settings row has actually been read: assuming defaults would flash
 * onboarding at someone who finished it months ago, because the default for the flag is false.
 */
@Composable
fun AutoPlanRoot(
    viewModel: PlannerViewModel,
    onRequestNotificationPermission: () -> Unit,
    onRequestCalendarPermission: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsState()

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        when {
            !uiState.settingsLoaded -> Box(modifier = Modifier.fillMaxSize())
            !uiState.settings.onboardingCompleted -> OnboardingScreen(
                uiState = uiState,
                viewModel = viewModel,
                onRequestNotificationPermission = onRequestNotificationPermission,
                onRequestCalendarPermission = onRequestCalendarPermission
            )
            else -> AutoPlanApp(
                viewModel = viewModel,
                onRequestCalendarPermission = onRequestCalendarPermission
            )
        }
    }
}

@Composable
fun AutoPlanApp(
    viewModel: PlannerViewModel,
    onRequestCalendarPermission: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    // Observe snackbar messages.
    //
    // A message raised alongside a deletion carries an Undo action. The snapshot is dropped when
    // the snackbar goes, which is the honest lifetime for it: an undo that outlives the offer is
    // a bin, and a bin is a different feature.
    LaunchedEffect(uiState.userMessage) {
        uiState.userMessage?.let { msg ->
            val undoable = uiState.undoableDelete != null
            val result = snackbarHostState.showSnackbar(
                message = msg,
                actionLabel = if (undoable) "Undo" else null,
                withDismissAction = false,
                duration = if (undoable) SnackbarDuration.Long else SnackbarDuration.Short
            )
            viewModel.clearUserMessage()
            if (undoable) {
                if (result == SnackbarResult.ActionPerformed) viewModel.undoDelete() else viewModel.clearUndo()
            }
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                CustomBottomNavDock(
                    currentTab = uiState.activeTab,
                    onTabSelected = { viewModel.setActiveTab(it) },
                    companionName = uiState.mascotProfile.name
                )
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = innerPadding.calculateBottomPadding())
            ) {
                // Swipeable pages.
                //
                // A Crossfade could only be driven by the nav bar, so the five tabs were
                // unreachable by the gesture every other app on the phone supports. A pager keeps
                // the dock working exactly as before and adds the swipe -- the two stay in step
                // because each drives the other rather than each keeping its own idea of the tab.
                val tabs = NavigationTab.entries
                val pagerState = rememberPagerState(
                    initialPage = tabs.indexOf(uiState.activeTab).coerceAtLeast(0),
                    pageCount = { tabs.size }
                )

                // Dock tap -> page. Animated so a tap reads as movement between pages, not a cut.
                LaunchedEffect(uiState.activeTab) {
                    val target = tabs.indexOf(uiState.activeTab)
                    if (target >= 0 && target != pagerState.currentPage) {
                        pagerState.animateScrollToPage(target)
                    }
                }

                // Swipe -> dock. Only once the gesture has settled, so the highlighted tab does
                // not flicker through every page the finger passes over.
                LaunchedEffect(pagerState.settledPage) {
                    tabs.getOrNull(pagerState.settledPage)?.let { settled ->
                        if (settled != uiState.activeTab) viewModel.setActiveTab(settled)
                    }
                }

                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize(),
                    // The task editor and focus session sit above this; a swipe underneath them
                    // would move the page out from under an open form.
                    userScrollEnabled = !uiState.isAddTaskDialogOpen && !uiState.isFocusSessionVisible,
                    beyondViewportPageCount = 1
                ) { page ->
                    when (tabs[page]) {
                        NavigationTab.TODAY -> TodayScreen(
                            uiState = uiState,
                            viewModel = viewModel
                        )
                        NavigationTab.CALENDAR -> TimeBlockedCalendarScreen(
                            uiState = uiState,
                            viewModel = viewModel
                        )
                        NavigationTab.TIMMY -> TimmyScreen(
                            uiState = uiState,
                            viewModel = viewModel
                        )
                        NavigationTab.EXPLORE -> ExploreCategoriesScreen(
                            uiState = uiState,
                            viewModel = viewModel
                        )
                        NavigationTab.ANALYTICS -> AnalyticsScreen(
                            uiState = uiState,
                            viewModel = viewModel
                        )
                        NavigationTab.SETTINGS -> SettingsScreen(
                            uiState = uiState,
                            viewModel = viewModel
                        )
                    }
                }
            }
        }

        // Focus session: contextual full-screen overlay, launched from a task's play button --
        // not a bottom-nav destination (Focus/Pomodoro is a secondary feature, not core nav).
        if (uiState.isFocusSessionVisible) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background
            ) {
                FocusPomodoroScreen(
                    uiState = uiState,
                    viewModel = viewModel,
                    onClose = { viewModel.closeFocusSession() }
                )
            }
        }

        // Modals & Dialogs
        if (uiState.isAddTaskDialogOpen) {
            AddEditTaskDialog(
                taskToEdit = uiState.taskToEdit,
                currentDateString = uiState.selectedDate,
                onDismiss = { viewModel.closeAddTaskDialog() },
                onSave = { task, items -> viewModel.saveTask(task, blockItems = items) },
                savedPlaces = uiState.savedPlaces,
                dayBlocks = uiState.scheduledTasks,
                existingItems = uiState.taskToEdit?.let { uiState.blockItems[it.id] }.orEmpty(),
                partnerName = uiState.partnerName
            )
        }

        if (uiState.isAddHabitDialogOpen) {
            AddHabitDialog(
                onDismiss = { viewModel.setAddHabitVisible(false) },
                onSaveHabit = { habit -> viewModel.saveHabit(habit) }
            )
        }

        if (uiState.isMorningKickoffOpen) {
            MorningKickoffDialog(
                tasks = uiState.scheduledTasks,
                onDismiss = { viewModel.setMorningKickoffVisible(false) },
                onApproveSchedule = { intention ->
                    viewModel.approveMorningKickoff(intention)
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar("Morning plan locked in! Let's conquer the day. ⚡")
                    }
                }
            )
        }

        if (uiState.isEveningWrapupOpen) {
            EveningWrapupDialog(
                tasks = uiState.scheduledTasks,
                onDismiss = { viewModel.setEveningWrapupVisible(false) },
                onCompleteWrapup = { notes ->
                    viewModel.completeEveningWrapup(notes)
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar("Evening wrap-up complete! Rest well. 🌙")
                    }
                }
            )
        }

        if (uiState.isSyncHubOpen) {
            SyncHubDialog(
                subscriptions = uiState.calendarSubscriptions,
                deviceCalendars = uiState.deviceCalendars,
                hasCalendarPermission = viewModel.hasDeviceCalendarPermission(),
                isSyncing = uiState.isSyncing,
                privacyMaskingEnabled = uiState.settings.privacyMaskingEnabled,
                autoSyncEnabled = uiState.settings.autoSyncCalendarsEnabled,
                onRequestCalendarPermission = onRequestCalendarPermission,
                onConnectDeviceCalendar = { viewModel.connectDeviceCalendar(it) },
                onConnectCalendar = { url -> viewModel.connectCalendar(url) },
                onSyncAll = { viewModel.syncAllCalendars() },
                onDisconnect = { id -> viewModel.disconnectCalendar(id) },
                onToggleCalendar = { sub, enabled -> viewModel.setCalendarEnabled(sub, enabled) },
                onTogglePrivacyMasking = { viewModel.setPrivacyMaskingEnabled(it) },
                onToggleAutoSync = { viewModel.setAutoSyncCalendarsEnabled(it) },
                onDismiss = { viewModel.setSyncHubVisible(false) }
            )
        }

        if (uiState.isRunningLateOpen) {
            RunningLateSheet(
                remainingBlocks = uiState.scheduledTasks.count {
                    !it.isCompleted && it.startTimeMinutes >= uiState.currentMinuteOfDay
                },
                onPush = { minutes -> viewModel.pushDayBack(minutes) },
                onDismiss = { viewModel.setRunningLateOpen(false) }
            )
        }

        if (uiState.isDayTemplateSheetOpen) {
            DayTemplateSheet(
                templates = uiState.dayTemplates,
                selectedDayLabel = friendlyDayLabel(uiState.selectedDate, uiState.todayDateString),
                suggestedName = viewModel.suggestedTemplateName(),
                canSaveCurrentDay = uiState.scheduledTasks.isNotEmpty(),
                onSave = { name, from, to -> viewModel.saveCurrentDayAsTemplate(name, from, to) },
                onApply = { id, anchor -> viewModel.applyDayTemplate(id, anchor) },
                onDelete = { id -> viewModel.deleteDayTemplate(id) },
                onDismiss = { viewModel.setDayTemplateSheetOpen(false) }
            )
        }

        uiState.weeklyReview?.let { review ->
            WeeklyReviewScreen(
                review = review,
                insights = uiState.durationInsights,
                onClose = { viewModel.closeWeeklyReview() }
            )
        }

        if (uiState.isCsvExportOpen) {
            CsvExportDialog(
                csvContent = uiState.generatedCsvContent,
                onDismiss = { viewModel.setCsvExportVisible(false) },
                onShowSnackbar = { msg ->
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar(msg)
                    }
                }
            )
        }
    }
}


/**
 * A day as a person would say it.
 *
 * The sheet was showing the stored form -- "Save 2026-09-08" -- which is a date only a database
 * writes.
 */
private fun friendlyDayLabel(dateString: String, todayDateString: String): String {
    if (dateString == todayDateString) return "today"
    return runCatching {
        val parsed = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).parse(dateString)!!
        java.text.SimpleDateFormat("EEEE d MMM", java.util.Locale.getDefault()).format(parsed)
    }.getOrDefault(dateString)
}
