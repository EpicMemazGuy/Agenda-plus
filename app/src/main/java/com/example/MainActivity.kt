package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.model.AppThemeStyle
import com.example.model.HomeworkTask
import com.example.model.SubjectCustomizationCatalog
import com.example.model.SubjectCustomizationState
import com.example.model.cleanSchoolText
import com.example.notifications.UitvalNotificationHelper
import com.example.ui.AgendaViewModel
import com.example.ui.AppTab
import com.example.ui.MeerSection
import com.example.ui.components.AppBottomNavigationBar
import com.example.ui.components.AppTopBar
import com.example.ui.components.LocalHapticsEnabled
import com.example.ui.components.LocalOneUiBackdropState
import com.example.ui.components.LocalOneUiScreenInsets
import com.example.ui.components.LocalSubjectCustomizationState
import com.example.ui.components.OneUiBackdropState
import com.example.ui.components.agendaSpring
import com.example.ui.components.oneUiSpring
import com.example.ui.components.oneUiTween
import com.example.ui.dialogs.AddTaskDialog
import com.example.ui.dialogs.ClassmateGapFinderSheet
import com.example.ui.dialogs.CustomScheduleItemDialog
import com.example.ui.dialogs.GradeExportSheet
import com.example.ui.dialogs.GradeUnboxingDialog
import com.example.ui.dialogs.InAppWebViewDialog
import com.example.ui.dialogs.LoginDialog
import com.example.ui.dialogs.MagisterOAuthWebViewDialog
import com.example.ui.dialogs.NewYear2027Dialog
import com.example.ui.dialogs.OvergangsnormSimulatorSheet
import com.example.ui.dialogs.PomodoroTimerDialog
import com.example.ui.dialogs.TestPrepChecklistSheet
import com.example.ui.dialogs.TodayModifySheet
import com.example.ui.dialogs.TutorialDialog
import com.example.ui.dialogs.VakBewerkenBottomSheet
import com.example.ui.screens.*
import com.example.ui.theme.AgendaPlusTheme
import com.example.ui.theme.LocalMetroAccent
import com.example.widget.WidgetUpdater
import kotlin.math.round

class MainActivity : ComponentActivity() {

    private var pendingOAuthCode: String? = null
    private var pendingIdToken: String? = null
    private var deepLinkTriggered by mutableStateOf(0)
    private var pendingWidgetTab by mutableStateOf<AppTab?>(null)
    private var pendingWidgetMeerSection by mutableStateOf<MeerSection?>(null)
    private var pendingGapShareUri by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleOAuthIntent(intent)
        setContent {
            val viewModel: AgendaViewModel = viewModel()
            val appThemeStyle by viewModel.appThemeStyle.collectAsStateWithLifecycle()
            val darkModePreference by viewModel.darkModePreference.collectAsStateWithLifecycle()
            val metroAccent by viewModel.metroAccent.collectAsStateWithLifecycle()
            val axolaCustomTheme by viewModel.axolaCustomTheme.collectAsStateWithLifecycle()

            AgendaPlusTheme(
                appThemeStyle = appThemeStyle,
                darkModePreference = darkModePreference,
                metroAccent = metroAccent,
                axolaCustomTheme = axolaCustomTheme
            ) {
                LaunchedEffect(pendingWidgetTab, pendingWidgetMeerSection) {
                    val requestedSection = pendingWidgetMeerSection
                    val requestedTab = pendingWidgetTab
                    if (requestedSection != null) {
                        viewModel.skipMagisterLogin()
                        viewModel.selectMeerSection(requestedSection)
                        viewModel.selectTab(AppTab.MEER)
                        pendingWidgetMeerSection = null
                        pendingWidgetTab = null
                    } else if (requestedTab != null) {
                        viewModel.selectTab(requestedTab)
                        pendingWidgetTab = null
                    }
                }

                LaunchedEffect(deepLinkTriggered) {
                    val code = pendingOAuthCode
                    if (!code.isNullOrBlank()) {
                        viewModel.onOAuthCodeCaptured(code, pendingIdToken)
                        pendingOAuthCode = null
                        pendingIdToken = null
                    }
                }

                AgendaPlusApp(
                    viewModel = viewModel,
                    initialGapShareUri = pendingGapShareUri,
                    onClearGapShareUri = { pendingGapShareUri = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleOAuthIntent(intent)
    }

    private fun handleOAuthIntent(intent: Intent?) {
        val requestedTabName = intent?.getStringExtra(WidgetUpdater.EXTRA_OPEN_TAB)
        if (!requestedTabName.isNullOrBlank()) {
            pendingWidgetTab = runCatching { AppTab.valueOf(requestedTabName) }.getOrNull()
        }
        val requestedMeerSectionName = intent?.getStringExtra(WidgetUpdater.EXTRA_OPEN_MEER_SECTION)
        if (!requestedMeerSectionName.isNullOrBlank()) {
            pendingWidgetMeerSection = runCatching { MeerSection.valueOf(requestedMeerSectionName) }.getOrNull()
        }
        val uri: Uri = intent?.data ?: return
        val scheme = uri.scheme
        val host = uri.host
        if (scheme == "m6loapp" && host == "oauth2redirect") {
            val normalized = uri.toString().replace("#", "?")
            val parsed = Uri.parse(normalized)
            val code = parsed.getQueryParameter("code")
            val idToken = parsed.getQueryParameter("id_token")
            val accessToken = parsed.getQueryParameter("access_token")

            val tokenOrCode = code?.takeIf { it.isNotBlank() }
                ?: accessToken?.takeIf { it.isNotBlank() }
                ?: idToken

            if (!tokenOrCode.isNullOrBlank()) {
                pendingOAuthCode = tokenOrCode
                pendingIdToken = idToken
                deepLinkTriggered++
            }
        } else if (scheme == "agendaplus" && host == "tussenuur") {
            pendingGapShareUri = uri.toString()
        }
    }
}

@Composable
fun AgendaPlusApp(
    viewModel: AgendaViewModel = viewModel(),
    initialGapShareUri: String? = null,
    onClearGapShareUri: () -> Unit = {}
) {
    val session by viewModel.currentSession.collectAsStateWithLifecycle()
    val hasCompletedOnboarding by viewModel.hasCompletedOnboarding.collectAsStateWithLifecycle()
    val hasSkippedLogin by viewModel.hasSkippedLogin.collectAsStateWithLifecycle()
    val hapticsEnabled by viewModel.hapticsEnabled.collectAsStateWithLifecycle()
    val agendaStyle by viewModel.agendaStyle.collectAsStateWithLifecycle()
    val uiScale by viewModel.uiScale.collectAsStateWithLifecycle()
    val appThemeStyle by viewModel.appThemeStyle.collectAsStateWithLifecycle()
    val darkModePreference by viewModel.darkModePreference.collectAsStateWithLifecycle()
    val metroAccent by viewModel.metroAccent.collectAsStateWithLifecycle()
    val axolaCustomTheme by viewModel.axolaCustomTheme.collectAsStateWithLifecycle()
    val calendarBridgeConfig by viewModel.calendarBridgeConfig.collectAsStateWithLifecycle()
    val lessonDndConfig by viewModel.lessonDndConfig.collectAsStateWithLifecycle()
    val calendarSyncStatusMessage by viewModel.calendarSyncStatusMessage.collectAsStateWithLifecycle()
    val jumboCardConfig by viewModel.jumboCardConfig.collectAsStateWithLifecycle()
    val subjectCustomizations by viewModel.subjectCustomizations.collectAsStateWithLifecycle()
    val smartDefaultNamesEnabled by viewModel.smartDefaultNamesEnabled.collectAsStateWithLifecycle()
    val useSubjectColorsForMetroTiles by viewModel.useSubjectColorsForMetroTiles.collectAsStateWithLifecycle()
    val editingSubjectTarget by viewModel.editingSubjectTarget.collectAsStateWithLifecycle()
    val eloUrl by viewModel.eloUrl.collectAsStateWithLifecycle()
    val studySites by viewModel.studySites.collectAsStateWithLifecycle()
    val weatherInfo by viewModel.weatherInfo.collectAsStateWithLifecycle()
    val isWeatherLoading by viewModel.isWeatherLoading.collectAsStateWithLifecycle()
    val inAppBrowserTarget by viewModel.inAppBrowserTarget.collectAsStateWithLifecycle()

    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val messageFolders by viewModel.messageFolders.collectAsStateWithLifecycle()
    val studyGuides by viewModel.studyGuides.collectAsStateWithLifecycle()
    val kwtSlots by viewModel.kwtSlots.collectAsStateWithLifecycle()
    val absences by viewModel.absences.collectAsStateWithLifecycle()
    val customScheduleItems by viewModel.customScheduleItems.collectAsStateWithLifecycle()
    val testPrepChecklists by viewModel.testPrepChecklists.collectAsStateWithLifecycle()
    val quietHoursConfig by viewModel.quietHoursConfig.collectAsStateWithLifecycle()
    val mutedSubjects by viewModel.mutedSubjects.collectAsStateWithLifecycle()
    val smartBusAlertsEnabled by viewModel.smartBusAlertsEnabled.collectAsStateWithLifecycle()
    val busWalkMinutes by viewModel.busWalkMinutes.collectAsStateWithLifecycle()
    val busArrivalBufferMinutes by viewModel.busArrivalBufferMinutes.collectAsStateWithLifecycle()
    val smartBusAdvice by viewModel.smartBusAdvice.collectAsStateWithLifecycle()
    val commuteModes by viewModel.commuteModes.collectAsStateWithLifecycle()
    val activeCommuteModeId by viewModel.activeCommuteModeId.collectAsStateWithLifecycle()
    val morningLockNotificationEnabled by viewModel.morningLockNotificationEnabled.collectAsStateWithLifecycle()
    val morningNotificationLeadMinutes by viewModel.morningNotificationLeadMinutes.collectAsStateWithLifecycle()
    val subjectTargetGrades by viewModel.subjectTargetGrades.collectAsStateWithLifecycle()
    val lessonNotes by viewModel.lessonNotes.collectAsStateWithLifecycle()
    val weeklyFocusMinutes by viewModel.weeklyFocusMinutes.collectAsStateWithLifecycle()
    val changedLessonDiffs by viewModel.changedLessonDiffs.collectAsStateWithLifecycle()
    val offlineModeEnabled by viewModel.offlineModeEnabled.collectAsStateWithLifecycle()
    val isDeviceOnline by viewModel.isDeviceOnline.collectAsStateWithLifecycle()
    val isEffectivelyOffline = offlineModeEnabled || !isDeviceOnline
    val navPromptDismissed by viewModel.navPromptDismissed.collectAsStateWithLifecycle()
    val todayBlocks by viewModel.todayBlocks.collectAsStateWithLifecycle()
    val schoolAddress by viewModel.schoolAddress.collectAsStateWithLifecycle()
    val savedBusLine by viewModel.savedBusLine.collectAsStateWithLifecycle()
    val busTrackingState by viewModel.busTrackingState.collectAsStateWithLifecycle()
    val currentMeerSection by viewModel.currentMeerSection.collectAsStateWithLifecycle()
    val showTutorialDialog by viewModel.showTutorialDialog.collectAsStateWithLifecycle()
    val showNewYear2027Dialog by viewModel.showNewYear2027Dialog.collectAsStateWithLifecycle()
    val showTodayModifySheet by viewModel.showTodayModifySheet.collectAsStateWithLifecycle()
    val activeKwtSlotForSheet by viewModel.activeKwtSlotForSheet.collectAsStateWithLifecycle()
    val isKwtSheetLoading by viewModel.isKwtSheetLoading.collectAsStateWithLifecycle()
    val activeChecklistKey by viewModel.activeChecklistKey.collectAsStateWithLifecycle()
    val showCustomScheduleDialog by viewModel.showCustomScheduleDialog.collectAsStateWithLifecycle()
    val editingCustomScheduleItem by viewModel.editingCustomScheduleItem.collectAsStateWithLifecycle()
    val updateInfo by viewModel.updateInfo.collectAsStateWithLifecycle()
    val isCheckingUpdate by viewModel.isCheckingUpdate.collectAsStateWithLifecycle()
    val manualUpdateMessage by viewModel.manualUpdateMessage.collectAsStateWithLifecycle()

    val currentTab by viewModel.currentTab.collectAsStateWithLifecycle()
    val appointments by viewModel.appointments.collectAsStateWithLifecycle()
    val tasks by viewModel.tasks.collectAsStateWithLifecycle()
    val uitvalNotificationsEnabled by viewModel.uitvalNotificationsEnabled.collectAsStateWithLifecycle()
    val gradeNotificationsEnabled by viewModel.gradeNotificationsEnabled.collectAsStateWithLifecycle()
    val testNotificationsEnabled by viewModel.testNotificationsEnabled.collectAsStateWithLifecycle()
    val gradeUnboxingEnabled by viewModel.gradeUnboxingEnabled.collectAsStateWithLifecycle()
    val gradeUnboxingMode by viewModel.gradeUnboxingMode.collectAsStateWithLifecycle()
    val unboxedGradeIds by viewModel.unboxedGradeIds.collectAsStateWithLifecycle()
    val gradeSummaries by viewModel.gradeSummaries.collectAsStateWithLifecycle()
    val selectedDay by viewModel.selectedDay.collectAsStateWithLifecycle()
    val roosterViewMode by viewModel.roosterViewMode.collectAsStateWithLifecycle()
    val taskFilter by viewModel.taskFilter.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val lastSyncTime by viewModel.lastSyncTime.collectAsStateWithLifecycle()

    val selectedProviderForLogin by viewModel.selectedProviderForLogin.collectAsStateWithLifecycle()
    val showLoginDialog by viewModel.showLoginDialog.collectAsStateWithLifecycle()
    val showOAuthWebView by viewModel.showOAuthWebView.collectAsStateWithLifecycle()
    val oAuthTargetTenant by viewModel.oAuthTargetTenant.collectAsStateWithLifecycle()
    val oAuthUrl by viewModel.oAuthUrl.collectAsStateWithLifecycle()
    val showRawConsole by viewModel.showRawConsole.collectAsStateWithLifecycle()

    val showAddTaskDialog by viewModel.showAddTaskDialog.collectAsStateWithLifecycle()
    val selectedSubjectForWhatIf by viewModel.selectedSubjectForWhatIf.collectAsStateWithLifecycle()
    val showGradeExportSheet by viewModel.showGradeExportSheet.collectAsStateWithLifecycle()
    val unboxingTargetGrade by viewModel.unboxingTargetGrade.collectAsStateWithLifecycle()
    val isAuthenticating by viewModel.isAuthenticating.collectAsStateWithLifecycle()
    val authError by viewModel.authError.collectAsStateWithLifecycle()
    val webSyncState by viewModel.webSyncState.collectAsStateWithLifecycle()

    var isHeaderCollapsed by remember(currentTab, currentMeerSection, roosterViewMode) { mutableStateOf(false) }
    var customDialogDateIso by remember {
        mutableStateOf(java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date()))
    }
    var customDialogDayOfWeek by remember { mutableIntStateOf(1) }
    var activeFocusTask by remember { mutableStateOf<HomeworkTask?>(null) }
    var showOvergangsnormSheet by remember { mutableStateOf(false) }
    var showClassmateGapFinder by remember { mutableStateOf(false) }
    var activeGapShareUri by remember { mutableStateOf<String?>(null) }
    var activeChecklistTargetDateIso by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(initialGapShareUri, session.isAuthenticated) {
        if (!initialGapShareUri.isNullOrBlank() && session.isAuthenticated) {
            activeGapShareUri = initialGapShareUri
            showClassmateGapFinder = true
            onClearGapShareUri()
        }
    }

    val availableSubjects = remember(appointments, gradeSummaries) {
        (appointments.mapNotNull { it.subjectName.cleanSchoolText() } +
            gradeSummaries.mapNotNull { it.subjectName.cleanSchoolText() })
            .distinct()
            .sorted()
    }

    val baseDensity = LocalDensity.current
    val scaledDensity = remember(baseDensity, uiScale) {
        Density(
            density = baseDensity.density,
            fontScale = baseDensity.fontScale * uiScale
        )
    }

    val detectedSubjects = remember(appointments, gradeSummaries, tasks) {
        SubjectCustomizationCatalog.collectDetectedSubjects(
            appointments = appointments,
            gradeSummaries = gradeSummaries,
            tasks = tasks
        )
    }

    val subjectCustomizationUiState = remember(
        subjectCustomizations,
        smartDefaultNamesEnabled,
        useSubjectColorsForMetroTiles
    ) {
        SubjectCustomizationState(
            customizations = subjectCustomizations,
            smartDefaultNamesEnabled = smartDefaultNamesEnabled,
            useSubjectColorsForMetroTiles = useSubjectColorsForMetroTiles
        )
    }

    val rootContext = LocalContext.current
    val rootNotificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { /* User response handled gracefully by UitvalNotificationHelper */ }

    CompositionLocalProvider(
        LocalDensity provides scaledDensity,
        LocalMetroAccent provides metroAccent,
        LocalSubjectCustomizationState provides subjectCustomizationUiState,
        LocalHapticsEnabled provides hapticsEnabled
    ) {
        // 1. First-download onboarding setup wizard (only on initial install or if reopened in settings)
        if (!hasCompletedOnboarding) {
            SetupWizardScreen(
                initialStyle = agendaStyle,
                initialScale = uiScale,
                initialThemeStyle = appThemeStyle,
                initialDarkModePref = darkModePreference,
                initialDndEnabled = lessonDndConfig.enabled,
                initialCalendarBridgeEnabled = calendarBridgeConfig.enabled,
                onPreviewTheme = { style, darkPref ->
                    viewModel.setAppThemeStyle(style)
                    viewModel.setDarkModePreference(darkPref)
                },
                onComplete = { style, scale, themeStyle, darkPref, dndEnabled, calendarEnabled ->
                    viewModel.completeOnboarding(
                        style = style,
                        scale = scale,
                        themeStyle = themeStyle,
                        darkModePref = darkPref,
                        dndEnabled = dndEnabled,
                        calendarBridgeEnabled = calendarEnabled
                    )
                }
            )
        } else if (!session.isAuthenticated && !hasSkippedLogin) {
            // 2. Login landing screen (skipped automatically once authenticated or if user chooses guest mode)
            WelcomeScreen(
                onSelectProvider = { provider ->
                    viewModel.selectProviderAndOpenLogin(provider)
                },
                onOpenRawConsole = { viewModel.openRawConsole() },
                onSkipLogin = { viewModel.skipMagisterLogin() }
            )
        } else {
            // 3. Main Authenticated School Dashboard
            val context = LocalContext.current
            var requestedNotificationPermission by rememberSaveable { mutableStateOf(false) }
            val notificationPermissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission()
            ) { /* User response handled gracefully by UitvalNotificationHelper */ }

            val anyNotificationEnabled = uitvalNotificationsEnabled || gradeNotificationsEnabled || testNotificationsEnabled

            fun requestNotifPermissionIfNeeded() {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.POST_NOTIFICATIONS
                    ) != PackageManager.PERMISSION_GRANTED
                ) {
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }

            LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
                viewModel.onAppResumed()
            }

            LaunchedEffect(session.isAuthenticated, anyNotificationEnabled) {
                UitvalNotificationHelper.ensureChannel(context)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    anyNotificationEnabled &&
                    !requestedNotificationPermission &&
                    ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.POST_NOTIFICATIONS
                    ) != PackageManager.PERMISSION_GRANTED
                ) {
                    requestedNotificationPermission = true
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }

            if (currentTab != AppTab.TODAY && !(currentTab == AppTab.MEER && currentMeerSection != MeerSection.HOME)) {
                BackHandler {
                    viewModel.selectTab(AppTab.TODAY)
                }
            }

            val collapsedTitle = if ((appThemeStyle == AppThemeStyle.ONE_UI || appThemeStyle == AppThemeStyle.IOS_LIQUID_GLASS) && isHeaderCollapsed) {
                when {
                    currentTab == AppTab.MEER && currentMeerSection == MeerSection.INSTELLINGEN -> "Instellingen"
                    currentTab == AppTab.MEER && currentMeerSection == MeerSection.VAKKEN -> "Vakken"
                    currentTab == AppTab.MEER && currentMeerSection == MeerSection.JUMBO_KAART -> "Jumbo Plus kaart"
                    currentTab == AppTab.ROOSTER && roosterViewMode == 3 -> "Toetsen"
                    else -> currentTab.title
                }
            } else null

            val topBarComposable: @Composable (Modifier) -> Unit = { barMod ->
                AppTopBar(
                    session = session,
                    lastSyncTime = lastSyncTime,
                    isRefreshing = isRefreshing,
                    agendaStyle = agendaStyle,
                    uiScale = uiScale,
                    appThemeStyle = appThemeStyle,
                    darkModePreference = darkModePreference,
                    collapsedTitle = collapsedTitle,
                    uitvalNotificationsEnabled = uitvalNotificationsEnabled,
                    gradeNotificationsEnabled = gradeNotificationsEnabled,
                    testNotificationsEnabled = testNotificationsEnabled,
                    gradeUnboxingEnabled = gradeUnboxingEnabled,
                    gradeUnboxingMode = gradeUnboxingMode,
                    isOffline = isEffectivelyOffline,
                    onRefreshClick = { viewModel.refreshAll() },
                    onOpenRawConsole = { viewModel.openRawConsole() },
                    onSetAgendaStyle = { viewModel.setAgendaStyle(it) },
                    onSetUiScale = { viewModel.setUiScale(it) },
                    onSetAppThemeStyle = { viewModel.setAppThemeStyle(it) },
                    onSetDarkModePreference = { viewModel.setDarkModePreference(it) },
                    onSetUitvalNotifications = { enabled ->
                        viewModel.setUitvalNotificationsEnabled(enabled)
                        if (enabled) requestNotifPermissionIfNeeded()
                    },
                    onSetGradeNotifications = { enabled ->
                        viewModel.setGradeNotificationsEnabled(enabled)
                        if (enabled) requestNotifPermissionIfNeeded()
                    },
                    onSetTestNotifications = { enabled ->
                        viewModel.setTestNotificationsEnabled(enabled)
                        if (enabled) requestNotifPermissionIfNeeded()
                    },
                    onSetGradeUnboxingEnabled = { viewModel.setGradeUnboxingEnabled(it) },
                    onSetGradeUnboxingMode = { viewModel.setGradeUnboxingMode(it) },
                    onTestUitvalNotification = { viewModel.sendTestUitvalNotification() },
                    onOpenSetupWizard = { viewModel.reopenOnboarding() },
                    onResetAndLogout = { viewModel.resetAppAndLogout() },
                    webSyncState = webSyncState,
                    onPairUri = { uri -> viewModel.pairWithWebUri(uri) },
                    onSyncNow = { viewModel.syncWithWebNow() },
                    onPullLatest = { viewModel.pullFromWebNow() },
                    onUnpair = { viewModel.unpairFromWeb() },
                    modifier = barMod
                )
            }

            val bottomBarComposable: @Composable (Modifier) -> Unit = { navMod ->
                AppBottomNavigationBar(
                    currentTab = currentTab,
                    onTabSelected = { viewModel.selectTab(it) },
                    modifier = navMod
                )
            }

            val renderTabContent: @Composable (AppTab, Modifier) -> Unit = { tab, contentModifier ->
                when (tab) {
                    AppTab.TODAY -> {
                        TodayFeedScreen(
                            appointments = appointments,
                            tasks = tasks,
                            kwtSlots = kwtSlots,
                            weatherInfo = weatherInfo,
                            isWeatherLoading = isWeatherLoading,
                            agendaStyle = agendaStyle,
                            isRefreshing = isRefreshing,
                            isOffline = isEffectivelyOffline,
                            navPromptDismissed = navPromptDismissed,
                            todayBlocks = todayBlocks,
                            schoolAddress = schoolAddress,
                            savedBusLine = savedBusLine,
                            busTrackingState = busTrackingState,
                            smartBusAdvice = smartBusAdvice,
                            commuteModes = commuteModes,
                            activeCommuteModeId = activeCommuteModeId,
                            changedLessonDiffs = changedLessonDiffs,
                            customScheduleItems = customScheduleItems,
                            onNavigateToRooster = { viewModel.selectTab(AppTab.ROOSTER) },
                            onNavigateToTasks = { viewModel.selectTab(AppTab.HUISWERK) },
                            onNavigateToKwt = {
                                viewModel.selectMeerSection(MeerSection.KWT)
                                viewModel.selectTab(AppTab.MEER)
                            },
                            onOpenElo = { viewModel.openEloInApp() },
                            onRefreshWeather = { viewModel.refreshWeather() },
                            onSearchCities = { query -> viewModel.searchCities(query) },
                            onSelectWeatherCity = { name, lat, lon ->
                                viewModel.selectWeatherCity(name, lat, lon)
                            },
                            onToggleTask = { viewModel.toggleTask(it) },
                            onDismissNavPrompt = { viewModel.dismissNavPrompt() },
                            onOpenTodayModifySheet = { viewModel.openTodayModifySheet() },
                            onSetBusLine = { line, lat, lon -> viewModel.setBusLineAndTrack(line, lat, lon) },
                            onRefreshBusTracking = { lat, lon -> viewModel.refreshBusTracking(lat, lon) },
                            onSelectCommuteMode = { modeId, lat, lon -> viewModel.selectCommuteMode(modeId, lat, lon) },
                            onSaveCommuteModes = { modes -> viewModel.saveCommuteModes(modes) },
                            onAddCustomScheduleItem = {
                                val cal = java.util.Calendar.getInstance()
                                customDialogDateIso = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(cal.time)
                                customDialogDayOfWeek = when (cal.get(java.util.Calendar.DAY_OF_WEEK)) {
                                    java.util.Calendar.MONDAY -> 1
                                    java.util.Calendar.TUESDAY -> 2
                                    java.util.Calendar.WEDNESDAY -> 3
                                    java.util.Calendar.THURSDAY -> 4
                                    java.util.Calendar.FRIDAY -> 5
                                    java.util.Calendar.SATURDAY -> 6
                                    else -> 7
                                }
                                viewModel.openCustomScheduleDialog(null)
                            },
                            onEditCustomScheduleItem = { viewModel.openCustomScheduleDialog(it) },
                            onToggleCustomScheduleItem = { id, done -> viewModel.toggleCustomScheduleItem(id, done) },
                            onDeleteCustomScheduleItem = { id -> viewModel.deleteCustomScheduleItem(id) },
                            onOpenKwtSlot = { appt -> viewModel.openKwtSlotSheet(appt) },
                            onOpenTestPrep = { key, subj, title, stof, targetDateIso ->
                                activeChecklistTargetDateIso = targetDateIso
                                viewModel.openTestPrepChecklist(key, subj, title, stof)
                            },
                            onEditSubject = { code, detectedName ->
                                viewModel.openSubjectEditor(code, detectedName)
                            },
                            onPlanStudyBlockForDate = { dateIso, dow ->
                                customDialogDateIso = dateIso
                                customDialogDayOfWeek = dow
                                viewModel.openCustomScheduleDialog(null)
                            },
                            onHeaderCollapsedChange = { isHeaderCollapsed = it },
                            studentName = session.studentName,
                            lessonNotes = lessonNotes,
                            onAddLessonTextNote = { appt, text ->
                                viewModel.addLessonTextNote(appt, text)
                            },
                            onAddLessonPhotoNote = { appt, uri, caption ->
                                viewModel.addLessonPhotoNote(appt, uri, caption)
                            },
                            onDeleteLessonNote = { noteId ->
                                viewModel.deleteLessonNote(noteId)
                            },
                            modifier = contentModifier
                        )
                    }
                    AppTab.ROOSTER -> {
                        RoosterScreen(
                            appointments = appointments,
                            tasks = tasks,
                            selectedDay = selectedDay,
                            viewMode = roosterViewMode,
                            agendaStyle = agendaStyle,
                            isRefreshing = isRefreshing,
                            kwtSlots = kwtSlots,
                            customScheduleItems = customScheduleItems,
                            testPrepChecklists = testPrepChecklists,
                            changedLessonDiffs = changedLessonDiffs,
                            onSelectDay = { viewModel.selectDay(it) },
                            onSelectViewMode = { viewModel.setRoosterViewMode(it) },
                            onOpenKwtSlot = { appt -> viewModel.openKwtSlotSheet(appt) },
                            onAddCustomScheduleItem = { dateIso, dow ->
                                customDialogDateIso = dateIso
                                customDialogDayOfWeek = dow
                                viewModel.openCustomScheduleDialog(null)
                            },
                            onEditCustomScheduleItem = { viewModel.openCustomScheduleDialog(it) },
                            onToggleCustomScheduleItem = { id, done -> viewModel.toggleCustomScheduleItem(id, done) },
                            onDeleteCustomScheduleItem = { id -> viewModel.deleteCustomScheduleItem(id) },
                            onOpenTestPrep = { key, subj, title, stof, targetDateIso ->
                                activeChecklistTargetDateIso = targetDateIso
                                viewModel.openTestPrepChecklist(key, subj, title, stof)
                            },
                            onEditSubject = { code, detectedName ->
                                viewModel.openSubjectEditor(code, detectedName)
                            },
                            onHeaderCollapsedChange = { isHeaderCollapsed = it },
                            studentName = session.studentName,
                            onExportIcs = { scope, rawTitle -> viewModel.exportIcsFile(scope, rawTitle) },
                            lessonNotes = lessonNotes,
                            onAddLessonTextNote = { appt, text ->
                                viewModel.addLessonTextNote(appt, text)
                            },
                            onAddLessonPhotoNote = { appt, uri, caption ->
                                viewModel.addLessonPhotoNote(appt, uri, caption)
                            },
                            onDeleteLessonNote = { noteId ->
                                viewModel.deleteLessonNote(noteId)
                            },
                            modifier = contentModifier
                        )
                    }
                    AppTab.HUISWERK -> {
                        HuiswerkScreen(
                            tasks = tasks,
                            appointments = appointments,
                            isRefreshing = isRefreshing,
                            selectedCategory = taskFilter,
                            testPrepChecklists = testPrepChecklists,
                            studyGuides = studyGuides,
                            eloUrl = eloUrl,
                            onSelectCategory = { viewModel.setTaskFilter(it) },
                            onToggleTask = { viewModel.toggleTask(it) },
                            onAddTaskClick = { viewModel.openAddTaskDialog() },
                            onOpenTestPrep = { key, subj, title, stof, targetDateIso ->
                                activeChecklistTargetDateIso = targetDateIso
                                viewModel.openTestPrepChecklist(key, subj, title, stof)
                            },
                            onOpenResourceUrl = { title, url -> viewModel.openInAppBrowser(title, url) },
                            onStartFocusSession = { task -> activeFocusTask = task },
                            onHeaderCollapsedChange = { isHeaderCollapsed = it },
                            modifier = contentModifier
                        )
                    }
                    AppTab.CIJFERS -> {
                        CijfersScreen(
                            summaries = gradeSummaries,
                            isRefreshing = isRefreshing,
                            gradeUnboxingEnabled = gradeUnboxingEnabled,
                            unboxedGradeIds = unboxedGradeIds,
                            subjectTargetGrades = subjectTargetGrades,
                            onSetSubjectTargetGrade = { key, target ->
                                viewModel.setSubjectTargetGrade(key, target)
                            },
                            onOpenWhatIf = { viewModel.openWhatIf(it) },
                            onOpenExportSheet = { viewModel.openGradeExportSheet() },
                            onOpenOvergangsSimulator = { showOvergangsnormSheet = true },
                            onPlayGradeUnboxing = { grade -> viewModel.openGradeUnboxing(grade) },
                            onEditSubject = { code, detectedName ->
                                viewModel.openSubjectEditor(code, detectedName)
                            },
                            onHeaderCollapsedChange = { isHeaderCollapsed = it },
                            modifier = contentModifier
                        )
                    }
                    AppTab.MEER -> {
                        MeerScreen(
                            currentSection = currentMeerSection,
                            session = session,
                            offlineModeEnabled = offlineModeEnabled,
                            isEffectivelyOffline = isEffectivelyOffline,
                            appointmentsCount = appointments.size,
                            gradesCount = gradeSummaries.size,
                            messages = messages,
                            messageFolders = messageFolders,
                            studyGuides = studyGuides,
                            kwtSlots = kwtSlots,
                            absences = absences,
                            eloUrl = eloUrl,
                            studySites = studySites,
                            agendaStyle = agendaStyle,
                            uiScale = uiScale,
                            appThemeStyle = appThemeStyle,
                            darkModePreference = darkModePreference,
                            metroAccent = metroAccent,
                            subjectCustomizations = subjectCustomizations,
                            detectedSubjects = detectedSubjects,
                            smartDefaultNamesEnabled = smartDefaultNamesEnabled,
                            useSubjectColorsForMetroTiles = useSubjectColorsForMetroTiles,
                            uitvalNotificationsEnabled = uitvalNotificationsEnabled,
                            gradeNotificationsEnabled = gradeNotificationsEnabled,
                            testNotificationsEnabled = testNotificationsEnabled,
                            quietHoursConfig = quietHoursConfig,
                            mutedSubjects = mutedSubjects,
                            availableSubjects = availableSubjects,
                            smartBusAlertsEnabled = smartBusAlertsEnabled,
                            busWalkMinutes = busWalkMinutes,
                            busArrivalBufferMinutes = busArrivalBufferMinutes,
                            morningLockNotificationEnabled = morningLockNotificationEnabled,
                            morningNotificationLeadMinutes = morningNotificationLeadMinutes,
                            gradeUnboxingEnabled = gradeUnboxingEnabled,
                            gradeUnboxingMode = gradeUnboxingMode,
                            onSelectSection = { viewModel.selectMeerSection(it) },
                            onSetOfflineMode = { viewModel.setOfflineModeEnabled(it) },
                            onOpenTodayModifySheet = { viewModel.openTodayModifySheet() },
                            onOpenTutorial = { viewModel.openTutorial() },
                            onOpenNewYear2027 = { viewModel.openNewYear2027() },
                            onOpenRawConsole = { viewModel.openRawConsole() },
                            onOpenSetupWizard = { viewModel.reopenOnboarding() },
                            onSetAgendaStyle = { viewModel.setAgendaStyle(it) },
                            onSetUiScale = { viewModel.setUiScale(it) },
                            onSetAppThemeStyle = { viewModel.setAppThemeStyle(it) },
                            onSetDarkModePreference = { viewModel.setDarkModePreference(it) },
                            onSetMetroAccent = { viewModel.setMetroAccent(it) },
                            onSetSmartDefaultNamesEnabled = { viewModel.setSmartDefaultNamesEnabled(it) },
                            onSetUseSubjectColorsForMetroTiles = { viewModel.setUseSubjectColorsForMetroTiles(it) },
                            onOpenSubjectEditor = { code, name -> viewModel.openSubjectEditor(code, name) },
                            onResetAllSubjectCustomizations = { viewModel.resetAllSubjectCustomizations() },
                            onSetUitvalNotifications = { enabled ->
                                viewModel.setUitvalNotificationsEnabled(enabled)
                                if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                    ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.POST_NOTIFICATIONS
                                    ) != PackageManager.PERMISSION_GRANTED
                                ) {
                                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            },
                            onSetGradeNotifications = { enabled ->
                                viewModel.setGradeNotificationsEnabled(enabled)
                                if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                    ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.POST_NOTIFICATIONS
                                    ) != PackageManager.PERMISSION_GRANTED
                                ) {
                                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            },
                            onSetTestNotifications = { enabled ->
                                viewModel.setTestNotificationsEnabled(enabled)
                                if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                    ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.POST_NOTIFICATIONS
                                    ) != PackageManager.PERMISSION_GRANTED
                                ) {
                                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            },
                            onSetQuietHoursEnabled = { viewModel.setQuietHoursEnabled(it) },
                            onSetQuietHoursStartMinutes = { viewModel.setQuietHoursStartMinutes(it) },
                            onSetQuietHoursEndMinutes = { viewModel.setQuietHoursEndMinutes(it) },
                            onToggleMutedSubject = { viewModel.toggleMutedSubject(it) },
                            onSetSmartBusAlertsEnabled = { viewModel.setSmartBusAlertsEnabled(it) },
                            onSetBusWalkMinutes = { viewModel.setBusWalkMinutes(it) },
                            onSetBusArrivalBufferMinutes = { viewModel.setBusArrivalBufferMinutes(it) },
                            onSetMorningLockNotificationEnabled = { enabled ->
                                viewModel.setMorningLockNotificationEnabled(enabled)
                                if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                    ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.POST_NOTIFICATIONS
                                    ) != PackageManager.PERMISSION_GRANTED
                                ) {
                                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            },
                            onSetMorningNotificationLeadMinutes = { viewModel.setMorningNotificationLeadMinutes(it) },
                            onPreviewMorningNotification = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                    ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.POST_NOTIFICATIONS
                                    ) != PackageManager.PERMISSION_GRANTED
                                ) {
                                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    false
                                } else {
                                    viewModel.previewMorningNotificationNow()
                                }
                            },
                            onSetGradeUnboxingEnabled = { viewModel.setGradeUnboxingEnabled(it) },
                            onSetGradeUnboxingMode = { viewModel.setGradeUnboxingMode(it) },
                            onTestUitvalNotification = { viewModel.sendTestUitvalNotification() },
                            onResetAndLogout = { viewModel.resetAppAndLogout() },
                            onLoadMessageDetail = { id -> viewModel.loadMessageDetail(id) },
                            onMarkMessageRead = { id -> viewModel.markMessageRead(id) },
                            onOpenInAppBrowser = { title, url -> viewModel.openInAppBrowser(title, url) },
                            onUpdateEloUrl = { viewModel.setEloUrl(it) },
                            onAddStudySite = { name, url, cat -> viewModel.addStudySite(name, url, cat) },
                            onRemoveStudySite = { viewModel.removeStudySite(it) },
                            onEnrollKwtOption = { apptId, optId -> viewModel.enrollKwtOption(apptId, optId) },
                            isCheckingUpdate = isCheckingUpdate,
                            manualUpdateMessage = manualUpdateMessage,
                            onCheckForUpdate = { viewModel.checkForUpdateManually() },
                            onExportBackupJson = { viewModel.exportChoicesBackupJson() },
                            onImportBackupJson = { raw -> viewModel.importChoicesBackupJson(raw) },
                            webSyncState = webSyncState,
                            weeklyFocusMinutes = weeklyFocusMinutes,
                            onOpenClassmateGapFinder = { showClassmateGapFinder = true },
                            onPairUri = { uri -> viewModel.pairWithWebUri(uri) },
                            onSyncNow = { viewModel.syncWithWebNow() },
                            onPullLatest = { viewModel.pullFromWebNow() },
                            onUnpair = { viewModel.unpairFromWeb() },
                            appointments = appointments,
                            axolaCustomTheme = axolaCustomTheme,
                            calendarBridgeConfig = calendarBridgeConfig,
                            lessonDndConfig = lessonDndConfig,
                            calendarSyncStatusMessage = calendarSyncStatusMessage,
                            onApplyAxolaCustomTheme = { viewModel.setAxolaCustomTheme(it) },
                            onImportAxolaThemeCode = { viewModel.importAxolaThemeCode(it) },
                            onSetCalendarBridgeEnabled = { viewModel.setCalendarBridgeEnabled(it) },
                            onSetCalendarHideCanceled = { viewModel.setCalendarHideCanceled(it) },
                            onSyncCalendarNow = { viewModel.syncCalendarNow() },
                            onExportIcsFile = { scope -> viewModel.exportIcsFile(scope) },
                            onSetLessonDndConfig = { viewModel.setLessonDndConfig(it) },
                            hapticsEnabled = hapticsEnabled,
                            onSetHapticsEnabled = { viewModel.setHapticsEnabled(it) },
                            jumboCardConfig = jumboCardConfig,
                            onImportJumboCardScreenshot = { uri -> viewModel.importJumboCardScreenshot(uri) },
                            onSaveJumboCardCrop = { l, t, r, b, title -> viewModel.saveJumboCardCrop(l, t, r, b, title) },
                            onDeleteJumboCard = { viewModel.deleteJumboCard() },
                            onLoginRequested = {
                                viewModel.selectProviderAndOpenLogin(com.example.model.SchoolProvider.MAGISTER)
                            },
                            onHeaderCollapsedChange = { isHeaderCollapsed = it },
                            modifier = contentModifier
                        )
                    }
                }
            }

            if (appThemeStyle == AppThemeStyle.ONE_UI || appThemeStyle == AppThemeStyle.IOS_LIQUID_GLASS) {
                val densityNow = LocalDensity.current
                val backdropLayer = rememberGraphicsLayer()
                var contentOriginInRoot by remember { mutableStateOf(Offset.Zero) }
                var topBarHeightDp by remember { mutableStateOf(96.dp) }
                var bottomBarHeightDp by remember { mutableStateOf(88.dp) }

                CompositionLocalProvider(
                    LocalOneUiBackdropState provides OneUiBackdropState(
                        graphicsLayer = backdropLayer,
                        contentOriginInRoot = contentOriginInRoot
                    ),
                    LocalOneUiScreenInsets provides PaddingValues(
                        top = topBarHeightDp,
                        bottom = bottomBarHeightDp
                    )
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.background)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .onGloballyPositioned { coords ->
                                    contentOriginInRoot = coords.positionInRoot()
                                }
                                .drawWithContent {
                                    backdropLayer.record {
                                        this@drawWithContent.drawContent()
                                    }
                                    drawLayer(backdropLayer)
                                }
                        ) {
                            AnimatedContent(
                                targetState = currentTab,
                                transitionSpec = {
                                    (fadeIn(oneUiTween(280)) + scaleIn(
                                        initialScale = 0.985f,
                                        animationSpec = oneUiSpring()
                                    )) togetherWith fadeOut(oneUiTween(180))
                                },
                                label = "oneui_tab_transition"
                            ) { activeTab ->
                                renderTabContent(activeTab, Modifier.fillMaxSize())
                            }
                        }

                        topBarComposable(
                            Modifier
                                .align(Alignment.TopCenter)
                                .onSizeChanged { size ->
                                    topBarHeightDp = with(densityNow) { size.height.toDp() }
                                }
                        )

                        bottomBarComposable(
                            Modifier
                                .align(Alignment.BottomCenter)
                                .onSizeChanged { size ->
                                    bottomBarHeightDp = with(densityNow) { size.height.toDp() }
                                }
                        )
                    }
                }
            } else {
                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    topBar = { topBarComposable(Modifier) },
                    bottomBar = { bottomBarComposable(Modifier) }
                ) { innerPadding ->
                    AnimatedContent(
                        targetState = currentTab,
                        transitionSpec = {
                            (fadeIn(oneUiTween(220)) + scaleIn(
                                initialScale = 0.985f,
                                animationSpec = agendaSpring()
                            )) togetherWith fadeOut(oneUiTween(160))
                        },
                        label = "standard_tab_transition"
                    ) { activeTab ->
                        renderTabContent(activeTab, Modifier.padding(innerPadding))
                    }
                }
            }
        }

        // Modal Dialogs & WebViews
        if (showLoginDialog) {
            val tenants = viewModel.getTenantsForProvider(selectedProviderForLogin)
            LoginDialog(
                provider = selectedProviderForLogin,
                availableTenants = tenants,
                currentTenant = session.school,
                activeVerifier = viewModel.activeVerifier,
                isAuthenticating = isAuthenticating,
                authError = authError,
                onDismiss = { viewModel.closeLoginDialog() },
                onLogin = { tenant, code -> viewModel.performSchoolAuth(tenant, code) },
                onOpenWebViewLogin = { tenant -> viewModel.openOAuthWebView(tenant) },
                onClearError = { viewModel.clearAuthError() }
            )
        }

        if (showOAuthWebView) {
            MagisterOAuthWebViewDialog(
                authUrl = oAuthUrl,
                tenant = oAuthTargetTenant,
                onCodeReceived = { code, idToken -> viewModel.onOAuthCodeCaptured(code, idToken) },
                onOpenRawConsole = { viewModel.openRawConsole() },
                onDismiss = { viewModel.closeOAuthWebView() }
            )
        }

        inAppBrowserTarget?.let { target ->
            InAppWebViewDialog(
                title = target.title,
                initialUrl = target.url,
                onDismiss = { viewModel.closeInAppBrowser() }
            )
        }

        if (showRawConsole) {
            com.example.ui.dialogs.RawConsoleDialog(
                onDismiss = { viewModel.closeRawConsole() }
            )
        }

        if (showAddTaskDialog) {
            AddTaskDialog(
                onDismiss = { viewModel.closeAddTaskDialog() },
                onAdd = { subject, title, desc, dueDate, category, priority ->
                    viewModel.addTask(subject, title, desc, dueDate, category, priority)
                }
            )
        }

        selectedSubjectForWhatIf?.let { subject ->
            WhatIfBottomSheet(
                subjectSummary = subject,
                allSubjects = gradeSummaries,
                subjectTargetGrades = subjectTargetGrades,
                onSaveSubjectTargetGrade = { key, target ->
                    viewModel.setSubjectTargetGrade(key, target)
                },
                onDismiss = { viewModel.closeWhatIf() }
            )
        }

        if (showGradeExportSheet) {
            val overallAvg = remember(gradeSummaries) {
                if (gradeSummaries.isNotEmpty()) {
                    round((gradeSummaries.sumOf { it.weightedAverage } / gradeSummaries.size) * 10) / 10.0
                } else 0.0
            }
            GradeExportSheet(
                summaries = gradeSummaries,
                overallAverage = overallAvg,
                studentName = session.studentName,
                appThemeStyle = appThemeStyle,
                axolaCustomTheme = axolaCustomTheme,
                metroAccent = metroAccent,
                onDismiss = { viewModel.closeGradeExportSheet() }
            )
        }

        unboxingTargetGrade?.let { targetGrade ->
            GradeUnboxingDialog(
                grade = targetGrade,
                initialMode = gradeUnboxingMode,
                appThemeStyle = appThemeStyle,
                studentName = session.studentName,
                onChangeMode = { viewModel.setGradeUnboxingMode(it) },
                onRevealComplete = { viewModel.closeGradeUnboxing(markUnboxed = true) },
                onDismiss = { viewModel.closeGradeUnboxing(markUnboxed = true) }
            )
        }

        if (showNewYear2027Dialog && hasCompletedOnboarding) {
            NewYear2027Dialog(
                onDismiss = { viewModel.closeAndMarkNewYear2027Seen() }
            )
        } else if (showTutorialDialog) {
            TutorialDialog(
                onDismissAndComplete = { viewModel.closeAndMarkTutorialSeen() }
            )
        }

        if (showTodayModifySheet) {
            TodayModifySheet(
                todayBlocks = todayBlocks,
                schoolAddress = schoolAddress,
                savedBusLine = savedBusLine,
                isOffline = isEffectivelyOffline,
                commuteModes = commuteModes,
                morningLockNotificationEnabled = morningLockNotificationEnabled,
                morningNotificationLeadMinutes = morningNotificationLeadMinutes,
                onToggleBlock = { type, enabled -> viewModel.toggleTodayBlock(type, enabled) },
                onMoveBlock = { type, delta -> viewModel.moveTodayBlock(type, delta) },
                onSearchSchoolAddress = { query -> viewModel.searchSchoolAddresses(query) },
                onSaveSchoolAddress = { addr -> viewModel.saveSchoolAddress(addr) },
                onSetBusLine = { line -> viewModel.setBusLineAndTrack(line) },
                onSaveCommuteModes = { modes -> viewModel.saveCommuteModes(modes) },
                onSetMorningLockNotificationEnabled = { enabled ->
                    viewModel.setMorningLockNotificationEnabled(enabled)
                    if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        ContextCompat.checkSelfPermission(
                            rootContext,
                            Manifest.permission.POST_NOTIFICATIONS
                        ) != PackageManager.PERMISSION_GRANTED
                    ) {
                        rootNotificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                },
                onSetMorningNotificationLeadMinutes = { mins -> viewModel.setMorningNotificationLeadMinutes(mins) },
                onPreviewMorningNotification = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        ContextCompat.checkSelfPermission(
                            rootContext,
                            Manifest.permission.POST_NOTIFICATIONS
                        ) != PackageManager.PERMISSION_GRANTED
                    ) {
                        rootNotificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        false
                    } else {
                        viewModel.previewMorningNotificationNow()
                    }
                },
                onDismiss = { viewModel.closeTodayModifySheet() }
            )
        }

        activeKwtSlotForSheet?.let { slot ->
            KwtPickerBottomSheet(
                slot = slot,
                isOffline = isEffectivelyOffline,
                isLoading = isKwtSheetLoading,
                onEnrollOption = { apptId, optId -> viewModel.enrollKwtOption(apptId, optId) },
                onDismiss = { viewModel.closeKwtSlotSheet() }
            )
        }

        activeChecklistKey?.let { key ->
            val checklist = testPrepChecklists[key]
            if (checklist != null) {
                TestPrepChecklistSheet(
                    checklist = checklist,
                    targetDateIso = activeChecklistTargetDateIso,
                    onToggleTopic = { topicId -> viewModel.toggleTestPrepTopic(key, topicId) },
                    onAddTopic = { label -> viewModel.addTestPrepTopic(key, label) },
                    onRemoveTopic = { topicId -> viewModel.removeTestPrepTopic(key, topicId) },
                    onAutoSplitToDate = { targetIso -> viewModel.autoSplitTestPrepChecklist(key, targetIso) },
                    onDismiss = {
                        activeChecklistTargetDateIso = null
                        viewModel.closeTestPrepChecklist()
                    }
                )
            }
        }

        activeFocusTask?.let { focusTask ->
            PomodoroTimerDialog(
                task = focusTask,
                onCompleteSession = { minutesFocused, markDone ->
                    viewModel.recordFocusMinutesCompleted(
                        minutes = minutesFocused,
                        completedTaskId = if (markDone) focusTask.id else null
                    )
                },
                onDismiss = { activeFocusTask = null }
            )
        }

        if (showOvergangsnormSheet) {
            OvergangsnormSimulatorSheet(
                summaries = gradeSummaries,
                onDismiss = { showOvergangsnormSheet = false }
            )
        }

        if (showClassmateGapFinder) {
            ClassmateGapFinderSheet(
                appointments = appointments,
                initialClassmateUri = activeGapShareUri,
                onDismiss = {
                    showClassmateGapFinder = false
                    activeGapShareUri = null
                }
            )
        }

        if (showCustomScheduleDialog) {
            CustomScheduleItemDialog(
                existingItem = editingCustomScheduleItem,
                initialDateIso = customDialogDateIso,
                initialDayOfWeek = customDialogDayOfWeek,
                onSave = { item -> viewModel.saveCustomScheduleItem(item) },
                onDelete = { id -> viewModel.deleteCustomScheduleItem(id) },
                onDismiss = { viewModel.closeCustomScheduleDialog() }
            )
        }

        updateInfo?.let { info ->
            com.example.ui.dialogs.UpdateDialog(
                updateInfo = info,
                appThemeStyle = appThemeStyle,
                onDismiss = { viewModel.dismissUpdateDialog() }
            )
        }

        editingSubjectTarget?.let { target ->
            val normCode = SubjectCustomizationCatalog.normalizeCode(target.code)
            val existing = subjectCustomizations[normCode]
            VakBewerkenBottomSheet(
                subjectCode = normCode,
                detectedLabel = target.detectedName,
                existingCustomization = existing,
                smartDefaultNamesEnabled = smartDefaultNamesEnabled,
                onSave = { saved ->
                    viewModel.saveSubjectCustomization(saved)
                    viewModel.closeSubjectEditor()
                },
                onReset = { codeToReset ->
                    viewModel.resetSubjectCustomization(codeToReset)
                    viewModel.closeSubjectEditor()
                },
                onDismiss = { viewModel.closeSubjectEditor() }
            )
        }
    }
}
