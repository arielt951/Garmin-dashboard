package com.garmin.pixeldashboard.ui

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.QueryStats
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import android.app.Activity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.garmin.pixeldashboard.BuildConfig
import com.garmin.pixeldashboard.data.CoachPlan
import com.garmin.pixeldashboard.data.DashboardConfig
import com.garmin.pixeldashboard.data.DashboardRepository
import com.garmin.pixeldashboard.data.DashboardSnapshot
import com.garmin.pixeldashboard.data.DashboardStore
import com.garmin.pixeldashboard.data.LoadBand
import com.garmin.pixeldashboard.data.LoginOutcome
import com.garmin.pixeldashboard.data.MetricCatalog
import com.garmin.pixeldashboard.data.MetricCategory
import com.garmin.pixeldashboard.data.MetricReading
import com.garmin.pixeldashboard.data.PushWorkoutResponse
import com.garmin.pixeldashboard.data.StrengthProgressionReport
import com.garmin.pixeldashboard.data.StrengthSetEditItem
import com.garmin.pixeldashboard.data.SuggestedStrengthWorkout
import com.garmin.pixeldashboard.data.TrainingProfile
import com.garmin.pixeldashboard.data.TrainingProfileUpdateRequest
import com.garmin.pixeldashboard.data.TrendsReport
import com.garmin.pixeldashboard.widget.DarkAppColors
import com.garmin.pixeldashboard.widget.DeepLinks
import com.garmin.pixeldashboard.widget.GarminAppLauncher
import com.garmin.pixeldashboard.widget.GarminCompactWidgetReceiver
import com.garmin.pixeldashboard.widget.GarminFullWidgetReceiver
import com.garmin.pixeldashboard.widget.LightAppColors
import com.garmin.pixeldashboard.widget.LocalAppColors
import com.garmin.pixeldashboard.worker.DashboardSyncWorker
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val deepLinkSection = mutableStateOf<String?>(null)

    private fun handleGarminLaunchExtra(intent: Intent?) {
        val garminUrl = intent?.getStringExtra(GarminAppLauncher.EXTRA_OPEN_GARMIN_URL)
        if (!garminUrl.isNullOrBlank()) {
            intent.removeExtra(GarminAppLauncher.EXTRA_OPEN_GARMIN_URL)
            GarminAppLauncher.openInGarminConnect(this, garminUrl)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        deepLinkSection.value = intent?.getStringExtra(DeepLinks.EXTRA_SECTION)
        handleGarminLaunchExtra(intent)
        enableEdgeToEdge()
        setContent {
            val themeStored by DashboardStore.stateFlow(applicationContext).collectAsState(initial = null)
            val systemDark = isSystemInDarkTheme()
            val useDarkTheme = when (themeStored?.config?.themeMode) {
                "dark" -> true
                "light" -> false
                else -> systemDark
            }
            GarminTheme(darkTheme = useDarkTheme) {
                GarminDashboardApp(
                    activeSection = deepLinkSection.value,
                    onSelectSection = { deepLinkSection.value = it }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.getStringExtra(DeepLinks.EXTRA_SECTION)?.let { section ->
            deepLinkSection.value = section
        }
        handleGarminLaunchExtra(intent)
    }
}

@Composable
private fun GarminTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val palette = if (darkTheme) DarkAppColors else LightAppColors
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val insets = WindowCompat.getInsetsController(window, view)
            insets.isAppearanceLightStatusBars = !darkTheme
            insets.isAppearanceLightNavigationBars = !darkTheme
        }
    }
    val colorScheme = if (darkTheme) {
        darkColorScheme(
            primary = palette.cyan,
            secondary = palette.emerald,
            background = palette.bgCard,
            surface = palette.bgTile,
            onBackground = palette.textPrimary,
            onSurface = palette.textPrimary
        )
    } else {
        lightColorScheme(
            primary = palette.cyan,
            secondary = palette.emerald,
            background = palette.bgCard,
            surface = palette.bgTile,
            onBackground = palette.textPrimary,
            onSurface = palette.textPrimary
        )
    }
    CompositionLocalProvider(LocalAppColors provides palette) {
        MaterialTheme(colorScheme = colorScheme, content = content)
    }
}

@Composable
private fun GarminDashboardApp(
    activeSection: String?,
    onSelectSection: (String?) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val stored by DashboardStore.stateFlow(context).collectAsState(initial = null)

    var serverUrl by remember { mutableStateOf("") }
    var apiKey by remember { mutableStateOf("") }
    var refreshMinutes by remember { mutableIntStateOf(30) }
    var weeklyRunsGoal by remember { mutableIntStateOf(2) }
    var weeklyStrengthGoal by remember { mutableIntStateOf(3) }
    var initializedFields by remember { mutableStateOf(false) }
    var isSyncing by remember { mutableStateOf(false) }
    var statusNote by remember { mutableStateOf<String?>(null) }
    var showSettingsSheet by remember { mutableStateOf(false) }
    var showCustomizeSheet by remember { mutableStateOf(false) }
    var customizeInitialTab by remember { mutableIntStateOf(0) } // 0=Today, 1=Widgets
    var selectedTab by remember { mutableIntStateOf(0) } // 0=Today, 1=Coach, 2=Routes, 3=Trends
    var trendsSubTab by remember { mutableIntStateOf(0) } // 0=Recovery & Load, 1=Strength & Workouts
    var isLoadingCoach by remember { mutableStateOf(false) }
    var isRefiningCoach by remember { mutableStateOf(false) }
    var coachError by remember { mutableStateOf<String?>(null) }
    var showGoalSheet by remember { mutableStateOf(false) }
    var isSavingGoal by remember { mutableStateOf(false) }
    var pushingType by remember { mutableStateOf<String?>(null) }
    var pushedRun by remember { mutableStateOf<PushWorkoutResponse?>(null) }
    var pushedStrength by remember { mutableStateOf<PushWorkoutResponse?>(null) }
    var liveStrengthWorkout by remember { mutableStateOf<SuggestedStrengthWorkout?>(null) }
    var routePlannerInitialKm by remember { mutableStateOf(8.0) }

    var selectedTrendsRange by remember { mutableStateOf("7d") }
    var trendsByRange by remember { mutableStateOf<Map<String, TrendsReport>>(emptyMap()) }
    var isLoadingTrends by remember { mutableStateOf(false) }
    var trendsError by remember { mutableStateOf<String?>(null) }

    var progressionRange by remember { mutableStateOf("12m") }
    var strengthProgression by remember { mutableStateOf<StrengthProgressionReport?>(null) }
    var isLoadingProgression by remember { mutableStateOf(false) }
    var showEditSetsSheet by remember { mutableStateOf(false) }
    var isSavingSets by remember { mutableStateOf(false) }
    var editSetsError by remember { mutableStateOf<String?>(null) }

    var loginLoading by remember { mutableStateOf(false) }
    var loginError by remember { mutableStateOf<String?>(null) }
    var inviteRequired by remember { mutableStateOf(false) }
    var pendingMfaTicket by remember { mutableStateOf<String?>(null) }
    var pendingEmail by remember { mutableStateOf("") }

    LaunchedEffect(stored) {
        val state = stored ?: return@LaunchedEffect
        if (!initializedFields) {
            serverUrl = state.config.serverUrl
            apiKey = state.config.apiKey
            refreshMinutes = state.config.refreshMinutes
            weeklyRunsGoal = state.config.weeklyRunsGoal
            weeklyStrengthGoal = state.config.weeklyStrengthGoal
            initializedFields = true
            if (state.config.isSignedIn() && state.config.effectiveServerUrl().isNotBlank()) {
                DashboardSyncWorker.schedulePeriodic(context, state.config.refreshMinutes)
            }
        }
    }

    val currentConfig = stored?.config
    if (stored == null) {
        Box(
            modifier = Modifier.fillMaxSize().background(LocalAppColors.current.bgCard),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator(color = LocalAppColors.current.cyan)
        }
        return
    }

    if (currentConfig != null && !currentConfig.isSignedIn()) {
        GarminLoginScreen(
            isLoading = loginLoading,
            errorMessage = loginError ?: stored?.lastError,
            mfaTicket = pendingMfaTicket,
            inviteRequired = inviteRequired,
            defaultServerUrl = BuildConfig.DEFAULT_BACKEND_URL,
            initialCustomUrl = serverUrl,
            onSubmitCredentials = { email, password, customUrl, inviteCode ->
                scope.launch {
                    loginLoading = true
                    loginError = null
                    pendingEmail = email
                    when (val outcome = DashboardRepository.loginWithGarmin(context, email, password, customUrl, inviteCode)) {
                        is LoginOutcome.Success -> {
                            pendingMfaTicket = null
                            inviteRequired = false
                            loginError = null
                        }
                        is LoginOutcome.MfaRequired -> {
                            pendingMfaTicket = outcome.mfaTicket
                        }
                        is LoginOutcome.InviteRequired -> {
                            inviteRequired = true
                            loginError = "This server requires an invite code from the owner."
                        }
                        is LoginOutcome.Error -> {
                            loginError = outcome.message
                        }
                    }
                    loginLoading = false
                }
            },
            onSubmitMfa = { code, customUrl ->
                val ticket = pendingMfaTicket ?: return@GarminLoginScreen
                scope.launch {
                    loginLoading = true
                    loginError = null
                    when (val outcome = DashboardRepository.verifyMfaCode(context, ticket, code, pendingEmail, customUrl)) {
                        is LoginOutcome.Success -> {
                            pendingMfaTicket = null
                            inviteRequired = false
                            loginError = null
                        }
                        is LoginOutcome.InviteRequired -> {
                            inviteRequired = true
                            loginError = "This server requires an invite code."
                        }
                        is LoginOutcome.Error -> {
                            loginError = outcome.message
                        }
                        is LoginOutcome.MfaRequired -> {
                            pendingMfaTicket = outcome.mfaTicket
                        }
                    }
                    loginLoading = false
                }
            },
            onCancelMfa = {
                pendingMfaTicket = null
                loginError = null
            },
            onUseLegacyApiKey = { url, key ->
                scope.launch {
                    loginLoading = true
                    loginError = null
                    DashboardStore.saveConfig(context, url, key, refreshMinutes, weeklyRunsGoal, weeklyStrengthGoal)
                    DashboardSyncWorker.schedulePeriodic(context, refreshMinutes)
                    val res = DashboardRepository.syncAndRefreshWidgets(context, forceLive = true)
                    if (res.isFailure) {
                        loginError = res.exceptionOrNull()?.message ?: "Connection failed"
                    }
                    loginLoading = false
                }
            }
        )
        return
    }

    val snapshot = stored?.snapshot ?: DashboardSnapshot.samplePlaceholder()
    val isLive = stored?.snapshot != null
    val activeConfig = stored?.config ?: DashboardConfig()

    val openGarminUrl: (String) -> Unit = { url ->
        statusNote = GarminAppLauncher.openInGarminConnect(context, url)
    }

    val openMapsUrl: (String) -> Unit = { url ->
        runCatching {
            val parsed = Uri.parse(url.trim())
            val validMapsHost = parsed.scheme.equals("https", ignoreCase = true) &&
                (parsed.host.equals("www.google.com", ignoreCase = true) ||
                    parsed.host.equals("maps.google.com", ignoreCase = true) ||
                    parsed.host.equals("google.com", ignoreCase = true))
            require(validMapsHost) { "Blocked non-Google Maps URL." }
            val viewIntent = Intent(Intent.ACTION_VIEW, parsed).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(viewIntent)
        }.onFailure {
            statusNote = "Could not open Google Maps: ${it.message}"
        }
    }

    val triggerManualRefresh: () -> Unit = {
        scope.launch {
            isSyncing = true
            statusNote = null
            val res = DashboardRepository.syncAndRefreshWidgets(context, forceLive = true)
            statusNote = res.fold(
                onSuccess = { "Synced live at ${it.shortSyncTime()}." },
                onFailure = { "Sync error: ${it.message}" }
            )
            isSyncing = false
        }
    }

    val triggerCoachRefresh: (Boolean) -> Unit = { force ->
        scope.launch {
            isLoadingCoach = true
            coachError = null
            val res = DashboardRepository.fetchCoachPlan(context, force = force)
            res.onSuccess {
                if (force) {
                    pushedRun = null
                    pushedStrength = null
                }
            }.onFailure { ex ->
                coachError = ex.message ?: "Could not load Coach plan"
            }
            isLoadingCoach = false
        }
    }

    val triggerCoachRefine: (String, String) -> Unit = { feedback, target ->
        scope.launch {
            isRefiningCoach = true
            coachError = null
            val res = DashboardRepository.refineCoachPlan(context, feedback = feedback, target = target)
            res.onSuccess {
                pushedRun = null
                pushedStrength = null
                statusNote = "Coach updated today's plan."
            }.onFailure { ex ->
                coachError = ex.message ?: "Could not refine plan"
            }
            isRefiningCoach = false
        }
    }

    val triggerToggleExtraSport: (String) -> Unit = { sportKey ->
        scope.launch {
            val cur = stored?.coachPlan?.trainingProfile ?: stored?.trainingProfile ?: TrainingProfile(
                weeklyRunsGoal = weeklyRunsGoal,
                weeklyStrengthGoal = weeklyStrengthGoal
            )
            val nextSports = cur.enabledSports.toMutableList().apply {
                if (contains(sportKey)) remove(sportKey) else add(sportKey)
            }
            isSavingGoal = true
            val req = TrainingProfileUpdateRequest(
                goalRace = cur.goalRace,
                goalWeeks = if (cur.goalRace != "hybrid_fitness") (cur.weeksToRace ?: cur.goalWeeks) else null,
                targetTime = cur.targetTime,
                strengthStyle = cur.strengthStyle,
                weeklyRunsGoal = cur.weeklyRunsGoal,
                weeklyStrengthGoal = cur.weeklyStrengthGoal,
                enabledSports = nextSports,
                notes = cur.notes
            )
            DashboardRepository.updateTrainingProfile(context, req).onSuccess {
                statusNote = "Updated extra sports."
                DashboardRepository.fetchCoachPlan(context, force = true)
            }.onFailure { ex ->
                statusNote = "Could not update sports: ${ex.message}"
            }
            isSavingGoal = false
        }
    }

    val triggerSaveGoal: (TrainingProfileUpdateRequest) -> Unit = { req ->
        scope.launch {
            isSavingGoal = true
            coachError = null
            val saveRes = DashboardRepository.updateTrainingProfile(context, req)
            saveRes.onSuccess { updated ->
                weeklyRunsGoal = updated.weeklyRunsGoal
                weeklyStrengthGoal = updated.weeklyStrengthGoal
                showGoalSheet = false
                pushedRun = null
                pushedStrength = null
                isLoadingCoach = true
                DashboardRepository.fetchCoachPlan(context, force = true).onFailure { ex ->
                    coachError = ex.message ?: "Saved goal, but plan refresh failed"
                }
                isLoadingCoach = false
            }.onFailure { ex ->
                coachError = ex.message ?: "Could not save training goal"
            }
            isSavingGoal = false
        }
    }

    val triggerPushWorkout: (String) -> Unit = { workoutType ->
        scope.launch {
            pushingType = workoutType
            coachError = null
            val res = DashboardRepository.pushWorkoutToGarmin(context, workoutType)
            res.onSuccess { response ->
                if (workoutType == "run") pushedRun = response else pushedStrength = response
                statusNote = if (response.scheduled)
                    "Sent '${response.workoutName}' to Garmin (${response.scheduledDate ?: "Today"})."
                else
                    "Uploaded '${response.workoutName}' to Garmin Connect."
            }.onFailure { ex ->
                coachError = ex.message ?: "Garmin upload failed"
            }
            pushingType = null
        }
    }

    val triggerTrendsRefresh: (String, Boolean) -> Unit = { range, force ->
        scope.launch {
            isLoadingTrends = true
            trendsError = null
            val res = DashboardRepository.fetchTrendsReport(context, range = range, force = force)
            res.onSuccess { rep ->
                trendsByRange = trendsByRange + (range to rep)
            }.onFailure { ex ->
                trendsError = ex.message ?: "Could not load trends"
            }
            isLoadingTrends = false
        }
    }

    val triggerProgressionRefresh: (String, Boolean) -> Unit = { range, force ->
        scope.launch {
            isLoadingProgression = true
            val res = DashboardRepository.fetchStrengthProgression(context, range = range, force = force)
            res.onSuccess { rep -> strengthProgression = rep }
            isLoadingProgression = false
        }
    }

    val triggerSaveEditedSets: (Long, List<StrengthSetEditItem>) -> Unit = { actId, edits ->
        scope.launch {
            isSavingSets = true
            editSetsError = null
            val res = DashboardRepository.updateStrengthSets(context, actId, edits)
            res.onSuccess { ok ->
                showEditSetsSheet = false
                statusNote = "Updated ${ok.updatedSetsCount} sets in Garmin Connect."
                triggerProgressionRefresh(progressionRange, true)
            }.onFailure { ex ->
                editSetsError = ex.message ?: "Failed to update sets"
            }
            isSavingSets = false
        }
    }

    LaunchedEffect(selectedTab, selectedTrendsRange, stored?.config?.sessionToken, stored?.coachPlan?.generatedAt) {
        if (stored?.config?.isSignedIn() != true) return@LaunchedEffect
        if (selectedTab == 1 && stored?.coachPlan == null && !isLoadingCoach) {
            triggerCoachRefresh(false)
        }
        if (selectedTab == 3) {
            if (!trendsByRange.containsKey(selectedTrendsRange) && !isLoadingTrends) {
                triggerTrendsRefresh(selectedTrendsRange, false)
            }
            if (strengthProgression == null && !isLoadingProgression) {
                triggerProgressionRefresh(progressionRange, false)
            }
        }
    }

    val triggerSaveAndSync: () -> Unit = {
        scope.launch {
            isSyncing = true
            statusNote = null
            DashboardStore.saveConfig(
                context = context,
                url = serverUrl,
                apiKey = apiKey,
                refreshMinutes = refreshMinutes,
                weeklyRunsGoal = weeklyRunsGoal,
                weeklyStrengthGoal = weeklyStrengthGoal
            )
            DashboardSyncWorker.schedulePeriodic(context, refreshMinutes)
            val res = DashboardRepository.syncAndRefreshWidgets(context, forceLive = true)
            statusNote = res.fold(
                onSuccess = {
                    showSettingsSheet = false
                    "Saved & synced (${it.shortSyncTime()})."
                },
                onFailure = { "Sync error: ${it.message}" }
            )
            isSyncing = false
        }
    }

    val triggerSignOut: () -> Unit = {
        scope.launch {
            showSettingsSheet = false
            pendingMfaTicket = null
            loginError = null
            DashboardRepository.logout(context)
        }
    }

    val pinWidget: (Class<*>) -> Unit = { receiverClass ->
        val appWidgetManager = AppWidgetManager.getInstance(context)
        val provider = ComponentName(context, receiverClass)
        if (appWidgetManager.isRequestPinAppWidgetSupported) {
            appWidgetManager.requestPinAppWidget(provider, null, null)
            statusNote = "Pin dialog requested — confirm on your Home Screen."
        } else {
            statusNote = "Add via long-press on Home Screen or Lock Screen -> Widgets -> Garmin Live."
        }
    }

    DashboardScaffold(
        snapshot = snapshot,
        config = activeConfig,
        coachPlan = stored?.coachPlan,
        trainingProfile = stored?.trainingProfile,
        selectedTrendsRange = selectedTrendsRange,
        trendsReport = trendsByRange[selectedTrendsRange],
        isLoadingTrends = isLoadingTrends,
        trendsError = trendsError,
        strengthProgression = strengthProgression,
        progressionRange = progressionRange,
        isLoadingProgression = isLoadingProgression,
        isLive = isLive,
        isSyncing = isSyncing,
        isLoadingCoach = isLoadingCoach,
        isRefiningCoach = isRefiningCoach,
        coachError = coachError,
        pushingType = pushingType,
        pushedRun = pushedRun,
        pushedStrength = pushedStrength,
        lastError = stored?.lastError,
        statusNote = statusNote,
        selectedTab = selectedTab,
        trendsSubTab = trendsSubTab,
        routePlannerInitialKm = routePlannerInitialKm,
        weeklyRunsGoal = weeklyRunsGoal,
        weeklyStrengthGoal = weeklyStrengthGoal,
        onSelectTab = { selectedTab = it },
        onSelectTrendsSubTab = { trendsSubTab = it },
        onSelectTrendsRange = { r ->
            selectedTrendsRange = r
            if (!trendsByRange.containsKey(r)) triggerTrendsRefresh(r, false)
        },
        onRefreshTrends = { force -> triggerTrendsRefresh(selectedTrendsRange, force) },
        onSelectProgressionRange = { r ->
            progressionRange = r
            triggerProgressionRefresh(r, false)
        },
        onRefreshProgression = { triggerProgressionRefresh(progressionRange, true) },
        onEditLastStrengthSets = {
            editSetsError = null
            showEditSetsSheet = true
        },
        onStartLiveStrength = { workout -> liveStrengthWorkout = workout },
        onOpenRoutePlanner = { km ->
            routePlannerInitialKm = km
            selectedTab = 2
        },
        onOpenSettings = { showSettingsSheet = true },
        onOpenCustomize = {
            customizeInitialTab = 0
            showCustomizeSheet = true
        },
        onManualRefresh = {
            when (selectedTab) {
                1 -> triggerCoachRefresh(true)
                3 -> if (trendsSubTab == 1) triggerProgressionRefresh(progressionRange, true) else triggerTrendsRefresh(selectedTrendsRange, true)
                else -> triggerManualRefresh()
            }
        },
        onRefreshCoach = triggerCoachRefresh,
        onRefineCoach = triggerCoachRefine,
        onEditGoal = { showGoalSheet = true },
        onPushWorkout = triggerPushWorkout,
        onOpenSection = { onSelectSection(it) },
        onOpenGarminUrl = openGarminUrl,
        onOpenMapsUrl = openMapsUrl,
        onPinWidget = pinWidget
    )

    liveStrengthWorkout?.let { activeStrength ->
        LiveStrengthWorkoutDialog(
            workout = activeStrength,
            onClose = { msg ->
                liveStrengthWorkout = null
                if (!msg.isNullOrBlank()) statusNote = msg
            }
        )
    }

    if (showEditSetsSheet && snapshot.lastStrength != null) {
        EditStrengthSetsSheet(
            strength = snapshot.lastStrength,
            isSaving = isSavingSets,
            errorMessage = editSetsError,
            onSave = triggerSaveEditedSets,
            onDismiss = { showEditSetsSheet = false }
        )
    }

    if (showGoalSheet) {
        TrainingGoalSheet(
            currentProfile = stored?.coachPlan?.trainingProfile ?: stored?.trainingProfile ?: TrainingProfile(
                weeklyRunsGoal = weeklyRunsGoal,
                weeklyStrengthGoal = weeklyStrengthGoal
            ),
            isSaving = isSavingGoal,
            onSave = triggerSaveGoal,
            onDismiss = { showGoalSheet = false }
        )
    }

    if (showSettingsSheet) {
        val activeSports = (stored?.coachPlan?.trainingProfile ?: stored?.trainingProfile)?.enabledSports ?: emptyList()
        SettingsBottomSheet(
            userEmail = stored?.config?.userEmail.orEmpty(),
            themeMode = stored?.config?.themeMode ?: "system",
            enabledSports = activeSports,
            isSavingSports = isSavingGoal,
            serverUrl = serverUrl,
            apiKey = apiKey,
            refreshMinutes = refreshMinutes,
            weeklyRunsGoal = weeklyRunsGoal,
            weeklyStrengthGoal = weeklyStrengthGoal,
            isSyncing = isSyncing,
            statusNote = statusNote,
            lastError = stored?.lastError,
            onThemeModeChange = { mode ->
                scope.launch { DashboardStore.saveThemeMode(context, mode) }
            },
            onToggleExtraSport = triggerToggleExtraSport,
            onServerUrlChange = { serverUrl = it },
            onApiKeyChange = { apiKey = it },
            onRefreshMinutesChange = { refreshMinutes = it },
            onWeeklyRunsGoalChange = { weeklyRunsGoal = it },
            onWeeklyStrengthGoalChange = { weeklyStrengthGoal = it },
            onSaveAndSync = triggerSaveAndSync,
            onPinWidget = pinWidget,
            onOpenCustomizeStudio = {
                customizeInitialTab = 1
                showSettingsSheet = false
                showCustomizeSheet = true
            },
            onSignOut = triggerSignOut,
            onDismiss = { showSettingsSheet = false }
        )
    }

    if (showCustomizeSheet) {
        CustomizeDashboardSheet(
            config = activeConfig,
            initialTab = customizeInitialTab,
            onSaveTodayLayout = { metrics, showAiBrief, showWeeklySplit, showRecentSessions ->
                scope.launch {
                    DashboardStore.saveTodayLayout(
                        context = context,
                        metrics = metrics,
                        showAiBrief = showAiBrief,
                        showWeeklySplit = showWeeklySplit,
                        showRecentSessions = showRecentSessions
                    )
                }
            },
            onSaveWidgetLayout = { sizePreset, metrics, showLoadBar, showAiBrief, showRecentSessions, showExtraMetrics ->
                scope.launch {
                    DashboardStore.saveWidgetLayout(
                        context = context,
                        sizePreset = sizePreset,
                        metrics = metrics,
                        showLoadBar = showLoadBar,
                        showAiBrief = showAiBrief,
                        showRecentSessions = showRecentSessions,
                        showExtraMetrics = showExtraMetrics
                    )
                    DashboardRepository.refreshAllWidgets(context)
                }
            },
            onPinWidget = pinWidget,
            onDismiss = { showCustomizeSheet = false }
        )
    }

    if (activeSection != null) {
        MetricDetailSheet(
            section = activeSection,
            snapshot = snapshot,
            weeklyRunsGoal = weeklyRunsGoal,
            weeklyStrengthGoal = weeklyStrengthGoal,
            onDismiss = { onSelectSection(null) },
            onOpenGarminUrl = openGarminUrl
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScaffold(
    snapshot: DashboardSnapshot,
    config: DashboardConfig = DashboardConfig(),
    coachPlan: CoachPlan?,
    trainingProfile: TrainingProfile?,
    selectedTrendsRange: String,
    trendsReport: TrendsReport?,
    isLoadingTrends: Boolean,
    trendsError: String?,
    strengthProgression: StrengthProgressionReport?,
    progressionRange: String,
    isLoadingProgression: Boolean,
    isLive: Boolean,
    isSyncing: Boolean,
    isLoadingCoach: Boolean,
    isRefiningCoach: Boolean,
    coachError: String?,
    pushingType: String?,
    pushedRun: PushWorkoutResponse?,
    pushedStrength: PushWorkoutResponse?,
    lastError: String?,
    statusNote: String?,
    selectedTab: Int,
    trendsSubTab: Int,
    routePlannerInitialKm: Double,
    weeklyRunsGoal: Int,
    weeklyStrengthGoal: Int,
    onSelectTab: (Int) -> Unit,
    onSelectTrendsSubTab: (Int) -> Unit,
    onSelectTrendsRange: (String) -> Unit,
    onRefreshTrends: (Boolean) -> Unit,
    onSelectProgressionRange: (String) -> Unit,
    onRefreshProgression: () -> Unit,
    onEditLastStrengthSets: () -> Unit,
    onStartLiveStrength: (SuggestedStrengthWorkout) -> Unit,
    onOpenRoutePlanner: (Double) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenCustomize: () -> Unit = {},
    onManualRefresh: () -> Unit,
    onRefreshCoach: (Boolean) -> Unit,
    onRefineCoach: (String, String) -> Unit,
    onEditGoal: () -> Unit,
    onPushWorkout: (String) -> Unit,
    onOpenSection: (String) -> Unit,
    onOpenGarminUrl: (String) -> Unit,
    onOpenMapsUrl: (String) -> Unit,
    onPinWidget: (Class<*>) -> Unit
) {
    val palette = LocalAppColors.current

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = palette.bgCard,
            topBar = {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(palette.bgCard)
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(if (isLive) palette.emerald else palette.amber)
                            )
                            Text(
                                text = "Garmin Live",
                                color = palette.textPrimary,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Text(
                            text = if (isLive) "${snapshot.deviceName} · Synced ${snapshot.shortSyncTime()}"
                            else "Preview mode · Tap Settings to connect",
                            color = palette.textMuted,
                            fontSize = 12.sp
                        )
                    }
                    val activeBusy = when (selectedTab) {
                        1 -> isLoadingCoach
                        3 -> if (trendsSubTab == 1) isLoadingProgression else isLoadingTrends
                        else -> isSyncing
                    }
                    IconButton(
                        onClick = onManualRefresh,
                        enabled = !activeBusy,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(palette.bgTile)
                    ) {
                        if (activeBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = palette.emerald
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Sync Live",
                                tint = palette.emerald,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    IconButton(
                        onClick = onOpenSettings,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(palette.bgTile)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = "Settings & Widgets",
                            tint = palette.textSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        ) { innerPadding ->
            if (selectedTab == 2) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    RoutePlannerContent(
                        initialDistanceKm = routePlannerInitialKm,
                        showCloseHeader = false,
                        bottomDockClearance = 96.dp,
                        onOpenGarminUrl = onOpenGarminUrl,
                        onOpenMapsUrl = onOpenMapsUrl
                    )
                }
            } else {
                PullToRefreshBox(
                    isRefreshing = when (selectedTab) {
                        1 -> isLoadingCoach
                        3 -> if (trendsSubTab == 1) isLoadingProgression else isLoadingTrends
                        else -> isSyncing
                    },
                    onRefresh = onManualRefresh,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (!isLive) {
                            Card(
                                modifier = Modifier.fillMaxWidth().clickable { onOpenSettings() },
                                colors = CardDefaults.cardColors(containerColor = palette.bentoBlueBg),
                                shape = RoundedCornerShape(20.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        "Connect your live Garmin backend to replace demo numbers.",
                                        color = palette.textPrimary,
                                        fontSize = 12.sp,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text("Setup ›", color = palette.cyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }

                        statusNote?.let {
                            Text(it, color = palette.emerald, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 4.dp))
                        }
                        if (!lastError.isNullOrBlank()) {
                            Text("Sync issue: $lastError", color = palette.coral, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 4.dp))
                        }

                        when (selectedTab) {
                            0 -> TodayTabContent(
                                snapshot = snapshot,
                                config = config,
                                enabledSports = (coachPlan?.trainingProfile ?: trainingProfile)?.enabledSports ?: emptyList(),
                                weeklyRunsGoal = weeklyRunsGoal,
                                weeklyStrengthGoal = weeklyStrengthGoal,
                                onOpenCustomize = onOpenCustomize,
                                onOpenSection = onOpenSection,
                                onOpenGarminUrl = onOpenGarminUrl
                            )
                            1 -> CoachTabContent(
                                coachPlan = coachPlan,
                                trainingProfile = trainingProfile,
                                isLoadingPlan = isLoadingCoach,
                                isRefiningPlan = isRefiningCoach,
                                coachError = coachError,
                                pushingType = pushingType,
                                pushedRun = pushedRun,
                                pushedStrength = pushedStrength,
                                onRefreshPlan = onRefreshCoach,
                                onRefinePlan = onRefineCoach,
                                onEditGoal = onEditGoal,
                                onPushWorkout = onPushWorkout,
                                onStartLiveStrength = onStartLiveStrength,
                                onOpenRoutePlanner = onOpenRoutePlanner,
                                onOpenGarminUrl = onOpenGarminUrl
                            )
                            else -> {
                                // Bento Pill Sub-Switcher inside Trends
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(18.dp))
                                        .background(palette.bgPill)
                                        .padding(4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    listOf(0 to "Recovery & Load", 1 to "Strength & Workouts").forEach { (idx, label) ->
                                        val selected = trendsSubTab == idx
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clip(RoundedCornerShape(14.dp))
                                                .background(if (selected) palette.bgTile else Color.Transparent)
                                                .clickable { onSelectTrendsSubTab(idx) }
                                                .padding(vertical = 9.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = label,
                                                color = if (selected) palette.emerald else palette.textMuted,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }

                                if (trendsSubTab == 0) {
                                    TrendsTabContent(
                                        selectedRange = selectedTrendsRange,
                                        report = trendsReport,
                                        isLoading = isLoadingTrends,
                                        error = trendsError,
                                        onSelectRange = onSelectTrendsRange,
                                        onRefresh = onRefreshTrends,
                                        onOpenGarminUrl = onOpenGarminUrl
                                    )
                                } else {
                                    WorkoutsTabContent(
                                        snapshot = snapshot,
                                        strengthProgression = strengthProgression,
                                        progressionRange = progressionRange,
                                        isLoadingProgression = isLoadingProgression,
                                        onSelectProgressionRange = onSelectProgressionRange,
                                        onRefreshProgression = onRefreshProgression,
                                        onEditLastStrengthSets = onEditLastStrengthSets,
                                        onOpenSection = onOpenSection,
                                        onOpenGarminUrl = onOpenGarminUrl
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(92.dp))
                    }
                }
            }
        }

        FloatingPillBottomBar(
            selectedTab = selectedTab,
            onSelectTab = onSelectTab,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp)
        )
    }
}

@Composable
private fun FloatingPillBottomBar(
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalAppColors.current
    val items = listOf(
        Triple(0, "Today", Icons.Rounded.Today),
        Triple(1, "Coach", Icons.Rounded.AutoAwesome),
        Triple(2, "Routes", Icons.Rounded.Route),
        Triple(3, "Trends", Icons.Rounded.QueryStats)
    )
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(999.dp),
        color = palette.dockBg,
        border = BorderStroke(1.dp, palette.dockBorder),
        shadowElevation = 10.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            items.forEach { (idx, label, icon) ->
                val active = selectedTab == idx
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (active) palette.bentoEmeraldBg else Color.Transparent)
                        .clickable { onSelectTab(idx) }
                        .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = label,
                        tint = if (active) palette.emerald else palette.textMuted,
                        modifier = Modifier.size(19.dp)
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = label,
                        color = if (active) palette.emerald else palette.textMuted,
                        fontSize = 11.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TodayTabContent(
    snapshot: DashboardSnapshot,
    config: DashboardConfig,
    enabledSports: List<String>,
    weeklyRunsGoal: Int,
    weeklyStrengthGoal: Int,
    onOpenCustomize: () -> Unit,
    onOpenSection: (String) -> Unit,
    onOpenGarminUrl: (String) -> Unit
) {
    val palette = LocalAppColors.current
    val metricIds = config.todayMetrics.ifEmpty { MetricCatalog.DEFAULT_TODAY_METRICS }
    val readings = remember(metricIds, snapshot) {
        metricIds.map { MetricCatalog.read(it, snapshot) }
    }
    var expandAiBrief by remember { mutableStateOf(false) }

    // Compact header row with Customize pill + active metric count badge
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = snapshot.date.ifBlank { "TODAY" }.uppercase(),
            color = palette.textMuted,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.8.sp
        )
        Surface(
            onClick = onOpenCustomize,
            shape = RoundedCornerShape(999.dp),
            color = palette.bgTile,
            border = BorderStroke(1.dp, palette.trackBg)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Tune,
                    contentDescription = "Customize Today",
                    tint = palette.cyan,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = "Customize",
                    color = palette.textPrimary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(palette.bentoBlueBg)
                        .padding(horizontal = 6.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = "${readings.size}",
                        color = palette.cyan,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }

    // 1. Collapsible AI Verdict Strip (verdict pills only; summary expands on tap)
    if (config.todayShowAiBrief) {
        snapshot.aiSummary?.takeIf { it.summary.isNotBlank() }?.let { ai ->
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expandAiBrief = !expandAiBrief },
                colors = CardDefaults.cardColors(containerColor = palette.bgTile),
                shape = RoundedCornerShape(22.dp)
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = palette.cyan,
                            modifier = Modifier.size(16.dp)
                        )
                        StatusPill(ai.runBadgeLabel(), palette.verdictColor(ai.runStatus), palette.bgPill)
                        StatusPill(ai.strengthBadgeLabel(), palette.verdictColor(ai.strengthStatus), palette.bgPill)
                        Spacer(modifier = Modifier.weight(1f))
                        Icon(
                            imageVector = if (expandAiBrief) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = if (expandAiBrief) "Collapse brief" else "Expand brief",
                            tint = palette.textMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    AnimatedVisibility(visible = expandAiBrief) {
                        Column(
                            modifier = Modifier.padding(top = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            HorizontalDivider(color = palette.trackBg)
                            Text(
                                text = ai.summary,
                                color = palette.textSecondary,
                                fontSize = 13.sp,
                                lineHeight = 19.sp
                            )
                            Text(
                                text = "Tap for recovery breakdown ›",
                                color = palette.cyan,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.clickable { onOpenSection(DeepLinks.SECTION_READINESS) }
                            )
                        }
                    }
                }
            }
        }
    }

    // 2. Dynamic Hero Bento Grid (First 2 metrics = Visual Gauge Cards)
    val heroReadings = readings.take(2)
    if (heroReadings.isNotEmpty()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            heroReadings.forEachIndexed { idx, reading ->
                val accent = MetricCatalog.resolveAccent(reading.accentKey, palette)
                val bg = when (reading.accentKey.lowercase()) {
                    "emerald" -> palette.bentoEmeraldBg
                    "amber" -> palette.bentoAmberBg
                    "cyan", "blue" -> palette.bentoBlueBg
                    else -> if (idx == 0) palette.bentoEmeraldBg else palette.bentoBlueBg
                }
                TodayHeroGaugeCard(
                    reading = reading,
                    accent = accent,
                    containerColor = bg,
                    onClick = { onOpenSection("metric:${reading.def.id}") },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                )
            }
        }
    }

    // 3. Remaining Metrics (3rd..Nth) in a clean 2-column Bento grid
    val gridReadings = readings.drop(2)
    gridReadings.chunked(2).forEach { pair ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            pair.forEach { reading ->
                val accent = MetricCatalog.resolveAccent(reading.accentKey, palette)
                TodayCompactMetricCard(
                    reading = reading,
                    accent = accent,
                    onClick = { onOpenSection("metric:${reading.def.id}") },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                )
            }
        }
    }

    // 4. Visual Weekly Split Card (dots + progress bar + active extra-sport badges)
    if (config.todayShowWeeklySplit) {
        val totalGoal = (weeklyRunsGoal + weeklyStrengthGoal).coerceAtLeast(1)
        val doneSessions = (snapshot.weekly.runsCount + snapshot.weekly.strengthCount).coerceAtMost(totalGoal)
        val pct = ((doneSessions.toFloat() / totalGoal.toFloat()) * 100f).toInt().coerceIn(0, 100)
        val activeExtraBadges = snapshot.recentExtraActivities
            .filter { it.sport in enabledSports }
            .map { it.sportLabel }
            .distinct()

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onOpenSection(DeepLinks.SECTION_LOAD) },
            colors = CardDefaults.cardColors(containerColor = palette.bgTile),
            shape = RoundedCornerShape(24.dp)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "WEEKLY SPLIT",
                        color = palette.textMuted,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.6.sp
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(palette.bentoEmeraldBg)
                            .padding(horizontal = 9.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = "$pct%",
                            color = palette.emerald,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                // Dot indicators row for Runs & Strength
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GoalDotsGroup(
                        label = "RUN",
                        done = snapshot.weekly.runsCount,
                        goal = weeklyRunsGoal,
                        activeColor = palette.cyan
                    )
                    GoalDotsGroup(
                        label = "LIFT",
                        done = snapshot.weekly.strengthCount,
                        goal = weeklyStrengthGoal,
                        activeColor = palette.amber
                    )
                }

                // Intensity minutes bar
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Intensity Mins",
                            color = palette.textSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "${snapshot.weekly.intensityMinutes} / ${snapshot.weekly.intensityGoal}",
                            color = palette.emerald,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    LinearProgressIndicator(
                        progress = { snapshot.weekly.progressFraction() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(7.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        color = palette.emerald,
                        trackColor = palette.trackBg
                    )
                }

                if (activeExtraBadges.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        activeExtraBadges.forEach { sportLabel ->
                            StatusPill(sportLabel.uppercase(), palette.emerald, palette.bentoEmeraldBg)
                        }
                    }
                }
            }
        }
    }

    // 5. Recent Sessions Visual Strip
    if (config.todayShowRecentSessions) {
        val lastRun = snapshot.lastRun ?: snapshot.latestActivity
        val lastStrength = snapshot.lastStrength
        val extraActs = snapshot.recentExtraActivities.filter { it.sport in enabledSports }

        if (lastRun != null || lastStrength != null || extraActs.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "RECENT SESSIONS",
                    color = palette.textMuted,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.6.sp,
                    modifier = Modifier.padding(horizontal = 2.dp)
                )
                if (lastRun != null || lastStrength != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        lastRun?.let { run ->
                            val primaryMetric = if (run.distanceMeters >= 100.0) {
                                String.format("%.1f km", run.distanceMeters / 1000.0)
                            } else {
                                run.durationDisplay()
                            }
                            val chipLabel = run.paceDisplay ?: run.durationDisplay()
                            RecentSessionTile(
                                tag = "RUN · ${run.shortDate()}",
                                bigValue = primaryMetric,
                                chipText = chipLabel,
                                accent = palette.cyan,
                                garminUrl = run.resolvedGarminUrl(),
                                onClick = { onOpenSection(DeepLinks.SECTION_RUN) },
                                onOpenGarmin = onOpenGarminUrl,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                            )
                        }
                        lastStrength?.let { lift ->
                            val chipLabel = if (lift.totalVolumeKg > 0) {
                                "${String.format("%,d", lift.totalVolumeKg)} kg"
                            } else {
                                "${lift.totalReps} reps"
                            }
                            RecentSessionTile(
                                tag = "LIFT · ${lift.shortDate()}",
                                bigValue = "${lift.totalSets} sets",
                                chipText = chipLabel,
                                accent = palette.amber,
                                garminUrl = lift.resolvedGarminUrl(),
                                onClick = { onOpenSection(DeepLinks.SECTION_STRENGTH) },
                                onOpenGarmin = onOpenGarminUrl,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                            )
                        }
                    }
                }
                if (extraActs.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        extraActs.forEach { ex ->
                            Surface(
                                onClick = { ex.resolvedGarminUrl()?.let(onOpenGarminUrl) },
                                shape = RoundedCornerShape(14.dp),
                                color = palette.bgTile
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Text(
                                        text = "${ex.sportLabel} · ${ex.shortDate()}",
                                        color = palette.emerald,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    if (ex.resolvedGarminUrl() != null) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                            contentDescription = "Open Garmin Connect App",
                                            tint = palette.emerald,
                                            modifier = Modifier.size(12.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TodayHeroGaugeCard(
    reading: MetricReading,
    accent: Color,
    containerColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalAppColors.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(26.dp))
            .background(containerColor)
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = reading.def.title,
                color = accent,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                lineHeight = 14.sp,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (reading.subtitle.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .padding(start = 4.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(accent.copy(alpha = 0.18f))
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = reading.subtitle,
                        color = accent,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = reading.primaryValue,
                color = palette.textPrimary,
                fontSize = if (reading.primaryValue.length >= 6) 24.sp else 32.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(6.dp))
            val progressValue = reading.progress
            if (progressValue != null) {
                CircularRingGauge(
                    progress = progressValue,
                    ringColor = accent,
                    valueText = "",
                    labelText = "",
                    size = 46.dp,
                    strokeWidth = 5.5.dp,
                    showCenterText = false
                )
            } else {
                // Sleek minimal accent ring emblem when metric has no bounded 0..1 progress
                Box(
                    modifier = Modifier.size(40.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.size(40.dp)) {
                        val strokePx = 4.dp.toPx()
                        val inset = strokePx / 2f
                        drawArc(
                            color = accent.copy(alpha = 0.25f),
                            startAngle = 0f,
                            sweepAngle = 360f,
                            useCenter = false,
                            topLeft = Offset(inset, inset),
                            size = Size(size.width - strokePx, size.height - strokePx),
                            style = Stroke(width = strokePx, cap = StrokeCap.Round)
                        )
                        drawCircle(
                            color = accent,
                            radius = 5.dp.toPx(),
                            center = center
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TodayCompactMetricCard(
    reading: MetricReading,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalAppColors.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(22.dp))
            .background(palette.bgTile)
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = reading.def.title,
                color = palette.textMuted,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                lineHeight = 13.sp,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (reading.subtitle.isNotBlank()) {
                Text(
                    text = reading.subtitle,
                    color = accent,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 4.dp)
                )
            }
        }
        Text(
            text = reading.primaryValue,
            color = palette.textPrimary,
            fontSize = if (reading.primaryValue.length >= 7) 18.sp else 22.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        LinearProgressIndicator(
            progress = { (reading.progress ?: 1f).coerceIn(0f, 1f) },
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(999.dp)),
            color = if (reading.progress != null) accent else accent.copy(alpha = 0.45f),
            trackColor = palette.trackBg
        )
    }
}

@Composable
private fun GoalDotsGroup(
    label: String,
    done: Int,
    goal: Int,
    activeColor: Color
) {
    val palette = LocalAppColors.current
    val count = goal.coerceAtLeast(1).coerceAtMost(7)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Text(
            text = label,
            color = palette.textSecondary,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold
        )
        repeat(count) { idx ->
            val filled = idx < done
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(if (filled) activeColor else palette.trackBg)
            )
        }
        Text(
            text = "$done/$goal",
            color = if (done >= goal && goal > 0) palette.emerald else palette.textMuted,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun RecentSessionTile(
    tag: String,
    bigValue: String,
    chipText: String,
    accent: Color,
    garminUrl: String?,
    onClick: () -> Unit,
    onOpenGarmin: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalAppColors.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(22.dp))
            .background(palette.bgTile)
            .clickable(onClick = onClick)
            .padding(13.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = tag,
                color = accent,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (garminUrl != null) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                    contentDescription = "Open Garmin Connect App",
                    tint = accent,
                    modifier = Modifier
                        .size(15.dp)
                        .clickable { onOpenGarmin(garminUrl) }
                )
            }
        }
        Text(
            text = bigValue,
            color = palette.textPrimary,
            fontSize = 21.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(palette.bgPill)
                .padding(horizontal = 8.dp, vertical = 3.dp)
        ) {
            Text(
                text = chipText,
                color = palette.textSecondary,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun BentoBiometricTile(
    label: String,
    value: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalAppColors.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(22.dp))
            .background(palette.bgTile)
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = label,
            color = palette.textMuted,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = value,
            color = palette.textPrimary,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

@Composable
private fun WorkoutsTabContent(
    snapshot: DashboardSnapshot,
    strengthProgression: StrengthProgressionReport?,
    progressionRange: String,
    isLoadingProgression: Boolean,
    onSelectProgressionRange: (String) -> Unit,
    onRefreshProgression: () -> Unit,
    onEditLastStrengthSets: () -> Unit,
    onOpenSection: (String) -> Unit,
    onOpenGarminUrl: (String) -> Unit
) {
    val palette = LocalAppColors.current

    // Strength Progression Line Chart (60D / 12M)
    StrengthProgressionCard(
        report = strengthProgression,
        selectedRange = progressionRange,
        isLoading = isLoadingProgression,
        onSelectRange = onSelectProgressionRange,
        onRefresh = onRefreshProgression
    )

    // Last Strength Session Breakdown + Quick Set Editor
    snapshot.lastStrength?.let { lift ->
        Card(
            modifier = Modifier.fillMaxWidth().clickable { onOpenSection(DeepLinks.SECTION_STRENGTH) },
            colors = CardDefaults.cardColors(containerColor = palette.bgTile),
            shape = RoundedCornerShape(22.dp)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "LAST STRENGTH · ${lift.shortDate()} ›",
                        color = palette.amber,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (lift.id != null && lift.setDetails.isNotEmpty()) {
                            TextButton(onClick = onEditLastStrengthSets) {
                                Icon(Icons.Rounded.Edit, contentDescription = null, tint = palette.amber, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(3.dp))
                                Text("Edit Sets", color = palette.amber, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        lift.resolvedGarminUrl()?.let { url ->
                            TextButton(onClick = { onOpenGarminUrl(url) }) {
                                Text("Garmin", color = palette.cyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.width(3.dp))
                                Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, tint = palette.cyan, modifier = Modifier.size(14.dp))
                            }
                        }
                    }
                }
                Text(
                    "${lift.totalSets} sets · ${lift.totalReps} reps · ${lift.durationMinutes()} min" +
                        if (lift.totalVolumeKg > 0) " · ${String.format("%,d", lift.totalVolumeKg)} kg" else "",
                    color = palette.textPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
                if (lift.exercises.isNotEmpty()) {
                    HorizontalDivider(color = palette.trackBg)
                    lift.exercises.forEach { ex ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(ex.name, color = palette.textPrimary, fontSize = 12.sp, modifier = Modifier.weight(1f))
                            Text(
                                "${ex.sets}× · ${ex.totalReps}r · ${ex.weightDisplay()}",
                                color = palette.textSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                    Text(
                        "Tap card for full ${lift.setDetails.size}-set chronological log",
                        color = palette.textMuted,
                        fontSize = 11.sp
                    )
                }
            }
        }
    }

    // Latest Run + Splits preview
    (snapshot.lastRun ?: snapshot.latestActivity)?.let { run ->
        Card(
            modifier = Modifier.fillMaxWidth().clickable { onOpenSection(DeepLinks.SECTION_RUN) },
            colors = CardDefaults.cardColors(containerColor = palette.bgTile),
            shape = RoundedCornerShape(22.dp)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "LATEST RUN · ${run.shortDate()} ›",
                        color = palette.cyan,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                    run.resolvedGarminUrl()?.let { url ->
                        TextButton(onClick = { onOpenGarminUrl(url) }) {
                            Text("Garmin Connect", color = palette.cyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.width(4.dp))
                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, tint = palette.cyan, modifier = Modifier.size(14.dp))
                        }
                    }
                }
                Text(run.summaryLine(), color = palette.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                if (run.aerobicTe != null) {
                    Text(
                        "Training Effect ${run.aerobicTe} (${run.trainingEffectLabel ?: "Aerobic"}) · Load ${run.activityLoad ?: "--"} · +${run.elevationGainM ?: 0}m",
                        color = palette.textSecondary,
                        fontSize = 12.sp
                    )
                }
                if (run.splits.isNotEmpty()) {
                    HorizontalDivider(color = palette.trackBg)
                    run.splits.take(5).forEach { sp ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("KM ${sp.lap}", color = palette.cyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            Text(sp.paceDisplay ?: "--", color = palette.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            Text("${sp.avgHrBpm ?: "--"} bpm", color = palette.textSecondary, fontSize = 12.sp)
                        }
                    }
                    if (run.splits.size > 5) {
                        Text("Tap card for all ${run.splits.size} splits", color = palette.textMuted, fontSize = 11.sp)
                    }
                }
            }
        }
    }

    // Fitness & Race Predictions
    Card(
        modifier = Modifier.fillMaxWidth().clickable { onOpenSection(DeepLinks.SECTION_VO2MAX) },
        colors = CardDefaults.cardColors(containerColor = palette.bgTile),
        shape = RoundedCornerShape(22.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("FITNESS & RACE PREDICTIONS ›", color = palette.textMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("LT: ${snapshot.fitness.ltPaceDisplay ?: "--"} @ ${snapshot.fitness.ltHrBpm ?: "--"} bpm", color = palette.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Text("FTP: ${snapshot.fitness.runningFtpWatts ?: "--"} W", color = palette.violet, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Endurance: ${snapshot.fitness.enduranceScore ?: "--"} (${snapshot.fitness.enduranceClassification ?: "--"})", color = palette.textSecondary, fontSize = 12.sp)
                Text("Hill: ${snapshot.fitness.hillScore ?: "--"}", color = palette.textSecondary, fontSize = 12.sp)
            }
            snapshot.fitness.racePredictions?.let { rp ->
                HorizontalDivider(color = palette.trackBg)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    RacePill("5K", rp.time5k, Modifier.weight(1f))
                    RacePill("10K", rp.time10k, Modifier.weight(1f))
                    RacePill("HALF", rp.timeHalfMarathon, Modifier.weight(1f))
                    RacePill("FULL", rp.timeMarathon, Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun WidgetsTabContent(
    onPinWidget: (Class<*>) -> Unit,
    onOpenSettings: () -> Unit
) {
    val palette = LocalAppColors.current

    Card(
        colors = CardDefaults.cardColors(containerColor = palette.bgTile),
        shape = RoundedCornerShape(22.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("PIXEL 11 HOME & LOCK SCREEN WIDGETS", color = palette.cyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Text(
                "Both widgets feature live circular ring gauges, an Optimal Load marker bar, your 2-sentence AI Coach summary, and automatic Light / Dark system theming.",
                color = palette.textSecondary,
                fontSize = 13.sp,
                lineHeight = 19.sp
            )
            Button(
                onClick = { onPinWidget(GarminFullWidgetReceiver::class.java) },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = palette.cyan, contentColor = palette.onAccentButton)
            ) {
                Icon(Icons.Rounded.Widgets, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Pin Full Dashboard Widget", fontWeight = FontWeight.Bold)
            }
            OutlinedButton(
                onClick = { onPinWidget(GarminCompactWidgetReceiver::class.java) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.Widgets, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Pin Lock / Compact Strip")
            }
        }
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = palette.bgTile),
        shape = RoundedCornerShape(22.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("TAP SHORTCUTS ON YOUR WIDGETS", color = palette.textMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            Text("• Tap Readiness ring or AI Coach → Readiness & Recovery sheet", color = palette.textPrimary, fontSize = 12.sp)
            Text("• Tap VO2 Max ring → Fitness, LT & Race Predictions sheet", color = palette.textPrimary, fontSize = 12.sp)
            Text("• Tap Body Battery ring → Sensors, Stress & Steps sheet", color = palette.textPrimary, fontSize = 12.sp)
            Text("• Tap Optimal Load bar → Training Status & Load Focus sheet", color = palette.textPrimary, fontSize = 12.sp)
            Text("• Tap RUN ↗ or LIFT ↗ → Opens that workout in Garmin Connect", color = palette.textPrimary, fontSize = 12.sp)
            HorizontalDivider(color = palette.trackBg, modifier = Modifier.padding(vertical = 4.dp))
            Text(
                "Lock Screen tip: Swipe on your Pixel Lock Screen (or Settings → Display → Lock screen → Widgets) to add the Compact Strip or Full Dashboard.",
                color = palette.textMuted,
                fontSize = 11.sp
            )
            OutlinedButton(onClick = onOpenSettings, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Open Backend & Weekly Goal Settings")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun CustomizeDashboardSheet(
    config: DashboardConfig,
    initialTab: Int,
    onSaveTodayLayout: (
        metrics: List<String>,
        showAiBrief: Boolean,
        showWeeklySplit: Boolean,
        showRecentSessions: Boolean
    ) -> Unit,
    onSaveWidgetLayout: (
        sizePreset: String,
        metrics: List<String>,
        showLoadBar: Boolean,
        showAiBrief: Boolean,
        showRecentSessions: Boolean,
        showExtraMetrics: Boolean
    ) -> Unit,
    onPinWidget: (Class<*>) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalAppColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var activeTab by remember(initialTab) { mutableIntStateOf(initialTab.coerceIn(0, 1)) }

    var todayMetrics by remember {
        mutableStateOf(config.todayMetrics.ifEmpty { MetricCatalog.DEFAULT_TODAY_METRICS })
    }
    var todayShowAiBrief by remember { mutableStateOf(config.todayShowAiBrief) }
    var todayShowWeeklySplit by remember { mutableStateOf(config.todayShowWeeklySplit) }
    var todayShowRecentSessions by remember { mutableStateOf(config.todayShowRecentSessions) }

    var widgetSizePreset by remember { mutableStateOf(config.widgetSizePreset.ifBlank { "auto" }) }
    var widgetMetrics by remember {
        mutableStateOf(config.widgetMetrics.ifEmpty { MetricCatalog.DEFAULT_WIDGET_METRICS })
    }
    var widgetShowLoadBar by remember { mutableStateOf(config.widgetShowLoadBar) }
    var widgetShowAiBrief by remember { mutableStateOf(config.widgetShowAiBrief) }
    var widgetShowRecentSessions by remember { mutableStateOf(config.widgetShowRecentSessions) }
    var widgetShowExtraMetrics by remember { mutableStateOf(config.widgetShowExtraMetrics) }

    val persistToday: () -> Unit = {
        onSaveTodayLayout(todayMetrics, todayShowAiBrief, todayShowWeeklySplit, todayShowRecentSessions)
    }
    val persistWidgets: () -> Unit = {
        onSaveWidgetLayout(
            widgetSizePreset,
            widgetMetrics,
            widgetShowLoadBar,
            widgetShowAiBrief,
            widgetShowRecentSessions,
            widgetShowExtraMetrics
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = palette.bgCard,
        contentColor = palette.textPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Customize Studio",
                        color = palette.textPrimary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (activeTab == 0) "Choose what appears on your Today screen"
                        else "Changes update Home & Lock Screen widgets live",
                        color = palette.textMuted,
                        fontSize = 11.sp
                    )
                }
            }

            // 2-Tab Pill Switcher (Today Tab | Home Widgets)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(palette.bgPill)
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                listOf(0 to "Today Tab", 1 to "Home Widgets").forEach { (idx, label) ->
                    val selected = activeTab == idx
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (selected) palette.bgTile else Color.Transparent)
                            .clickable { activeTab = idx }
                            .padding(vertical = 9.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            color = if (selected) palette.cyan else palette.textMuted,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            if (activeTab == 0) {
                // Today Tab Panel
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = palette.bgTile),
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "TODAY SECTIONS",
                            color = palette.textMuted,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(bottom = 4.dp)
                        )
                        StudioSwitchRow(
                            label = "AI Verdict Strip",
                            checked = todayShowAiBrief,
                            onCheckedChange = {
                                todayShowAiBrief = it
                                persistToday()
                            }
                        )
                        StudioSwitchRow(
                            label = "Weekly Split",
                            checked = todayShowWeeklySplit,
                            onCheckedChange = {
                                todayShowWeeklySplit = it
                                persistToday()
                            }
                        )
                        StudioSwitchRow(
                            label = "Recent Sessions",
                            checked = todayShowRecentSessions,
                            onCheckedChange = {
                                todayShowRecentSessions = it
                                persistToday()
                            }
                        )
                    }
                }

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = palette.bgTile),
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = "Metrics (${todayMetrics.size}/${MetricCatalog.ALL.size})",
                                    color = palette.textPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "First 2 become Hero Gauge Cards · Keep at least 1",
                                    color = palette.textMuted,
                                    fontSize = 10.sp
                                )
                            }
                            TextButton(
                                onClick = {
                                    todayMetrics = MetricCatalog.DEFAULT_TODAY_METRICS
                                    persistToday()
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.RestartAlt,
                                    contentDescription = null,
                                    tint = palette.cyan,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(Modifier.width(3.dp))
                                Text("Reset Default", color = palette.cyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }

                        // Live Active Selection Preview (unmistakable Hero 1/2 + Grid pills)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(palette.bgCard)
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "ACTIVE ON TODAY (${todayMetrics.size})",
                                color = palette.emerald,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                todayMetrics.take(2).forEachIndexed { idx, mId ->
                                    val def = MetricCatalog.byId(mId)
                                    ActiveSlotCard(
                                        slotNumber = idx + 1,
                                        slotLabel = "Hero ${idx + 1}",
                                        title = def?.title ?: mId,
                                        accent = palette.emerald,
                                        canRemove = todayMetrics.size > 1,
                                        onRemove = {
                                            val next = todayMetrics.toMutableList().apply { remove(mId) }
                                            if (next.isNotEmpty()) {
                                                todayMetrics = next
                                                persistToday()
                                            }
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                            val extraToday = todayMetrics.drop(2)
                            if (extraToday.isNotEmpty()) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    extraToday.forEach { mId ->
                                        val def = MetricCatalog.byId(mId)
                                        RemovableMetricPill(
                                            title = def?.title ?: mId,
                                            accent = palette.cyan,
                                            onRemove = {
                                                val next = todayMetrics.toMutableList().apply { remove(mId) }
                                                if (next.isNotEmpty()) {
                                                    todayMetrics = next
                                                    persistToday()
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        MetricCategory.values().forEach { category ->
                            val items = MetricCatalog.ALL.filter { it.category == category }
                            if (items.isNotEmpty()) {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = category.label.uppercase(),
                                        color = palette.textMuted,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                                        verticalArrangement = Arrangement.spacedBy(7.dp)
                                    ) {
                                        items.forEach { def ->
                                            val selIndex = todayMetrics.indexOf(def.id)
                                            val selected = selIndex >= 0
                                            val slotNum = if (selIndex in 0..1) selIndex + 1 else null
                                            val accent = if (slotNum != null) palette.emerald else palette.cyan
                                            SelectableMetricPill(
                                                title = def.title,
                                                selected = selected,
                                                slotNumber = slotNum,
                                                accentColor = accent,
                                                onClick = {
                                                    val next = todayMetrics.toMutableList()
                                                    if (selected) {
                                                        if (next.size > 1) next.remove(def.id)
                                                    } else {
                                                        next.add(def.id)
                                                    }
                                                    if (next != todayMetrics) {
                                                        todayMetrics = next
                                                        persistToday()
                                                    }
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                // Home Widgets Studio Panel
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = palette.bgTile),
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "WIDGET SIZE PRESET",
                            color = palette.textMuted,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                        val presets = listOf(
                            Triple("auto", "Auto", "Resize"),
                            Triple("compact_2x1", "Compact", "2×1"),
                            Triple("strip_4x1", "Strip", "4×1"),
                            Triple("medium_4x2", "Medium", "4×2"),
                            Triple("large_4x3", "Large", "4×3")
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            presets.forEach { (key, title, sizeTag) ->
                                val selected = widgetSizePreset == key
                                WidgetSizePresetCard(
                                    presetKey = key,
                                    title = title,
                                    sizeTag = sizeTag,
                                    selected = selected,
                                    onClick = {
                                        widgetSizePreset = key
                                        persistWidgets()
                                    }
                                )
                            }
                        }
                    }
                }

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = palette.bgTile),
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "MODULAR BLOCKS",
                            color = palette.textMuted,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(bottom = 4.dp)
                        )
                        StudioSwitchRow(
                            label = "Load Bar",
                            checked = widgetShowLoadBar,
                            onCheckedChange = {
                                widgetShowLoadBar = it
                                persistWidgets()
                            }
                        )
                        StudioSwitchRow(
                            label = "AI Verdict Brief",
                            checked = widgetShowAiBrief,
                            onCheckedChange = {
                                widgetShowAiBrief = it
                                persistWidgets()
                            }
                        )
                        StudioSwitchRow(
                            label = "Recent Run & Lift",
                            checked = widgetShowRecentSessions,
                            onCheckedChange = {
                                widgetShowRecentSessions = it
                                persistWidgets()
                            }
                        )
                        StudioSwitchRow(
                            label = "Extra Metrics Grid",
                            checked = widgetShowExtraMetrics,
                            onCheckedChange = {
                                widgetShowExtraMetrics = it
                                persistWidgets()
                            }
                        )
                    }
                }

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = palette.bgTile),
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = "Widget Metrics (${widgetMetrics.size}/${MetricCatalog.ALL.size})",
                                    color = palette.textPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "1–3 become Hero Rings · Rest fill the grid",
                                    color = palette.textMuted,
                                    fontSize = 10.sp
                                )
                            }
                            TextButton(
                                onClick = {
                                    widgetMetrics = MetricCatalog.DEFAULT_WIDGET_METRICS
                                    persistWidgets()
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.RestartAlt,
                                    contentDescription = null,
                                    tint = palette.cyan,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(Modifier.width(3.dp))
                                Text("Reset Default", color = palette.cyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }

                        // Live Widget Schematic Preview (Hero Rings 1-3 + Lower Grid 4-9)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(palette.bgCard)
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "TOP HERO RINGS (1–3)",
                                color = palette.emerald,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                widgetMetrics.take(3).forEachIndexed { idx, mId ->
                                    val def = MetricCatalog.byId(mId)
                                    ActiveSlotCard(
                                        slotNumber = idx + 1,
                                        slotLabel = "Ring ${idx + 1}",
                                        title = def?.title ?: mId,
                                        accent = palette.emerald,
                                        canRemove = widgetMetrics.size > 1,
                                        onRemove = {
                                            val next = widgetMetrics.toMutableList().apply { remove(mId) }
                                            if (next.isNotEmpty()) {
                                                widgetMetrics = next
                                                persistWidgets()
                                            }
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                            Text(
                                text = "LOWER GRID (4–9)",
                                color = palette.cyan,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                            val gridIds = widgetMetrics.drop(3).take(6)
                            if (!widgetShowExtraMetrics) {
                                Text(
                                    text = "Turn on 'Extra Metrics Grid' above to show these on your widget.",
                                    color = palette.textMuted,
                                    fontSize = 10.sp
                                )
                            } else if (gridIds.isEmpty()) {
                                Text(
                                    text = "Tap metrics below to add them to the lower grid.",
                                    color = palette.textMuted,
                                    fontSize = 10.sp
                                )
                            } else {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    gridIds.forEach { mId ->
                                        val def = MetricCatalog.byId(mId)
                                        RemovableMetricPill(
                                            title = def?.title ?: mId,
                                            accent = palette.cyan,
                                            onRemove = {
                                                val next = widgetMetrics.toMutableList().apply { remove(mId) }
                                                if (next.isNotEmpty()) {
                                                    widgetMetrics = next
                                                    persistWidgets()
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                            Text(
                                text = "Compact lock-screen widget shows Ring 1 + next 3 metrics.",
                                color = palette.textMuted,
                                fontSize = 10.sp
                            )
                        }

                        MetricCategory.values().forEach { category ->
                            val items = MetricCatalog.ALL.filter { it.category == category }
                            if (items.isNotEmpty()) {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = category.label.uppercase(),
                                        color = palette.textMuted,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                                        verticalArrangement = Arrangement.spacedBy(7.dp)
                                    ) {
                                        items.forEach { def ->
                                            val selIndex = widgetMetrics.indexOf(def.id)
                                            val selected = selIndex >= 0
                                            val slotNum = if (selIndex in 0..2) selIndex + 1 else null
                                            val accent = if (slotNum != null) palette.emerald else palette.cyan
                                            SelectableMetricPill(
                                                title = def.title,
                                                selected = selected,
                                                slotNumber = slotNum,
                                                accentColor = accent,
                                                onClick = {
                                                    val next = widgetMetrics.toMutableList()
                                                    if (selected) {
                                                        if (next.size > 1) next.remove(def.id)
                                                    } else {
                                                        next.add(def.id)
                                                    }
                                                    if (next != widgetMetrics) {
                                                        widgetMetrics = next
                                                        persistWidgets()
                                                    }
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Pin Buttons
                Button(
                    onClick = { onPinWidget(GarminFullWidgetReceiver::class.java) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = palette.cyan, contentColor = palette.onAccentButton)
                ) {
                    Icon(Icons.Rounded.Widgets, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Pin Full Modular Widget", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
                OutlinedButton(
                    onClick = { onPinWidget(GarminCompactWidgetReceiver::class.java) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Widgets, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Pin Compact Strip Widget", fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
private fun SelectableMetricPill(
    title: String,
    selected: Boolean,
    slotNumber: Int?,
    accentColor: Color,
    onClick: () -> Unit
) {
    val palette = LocalAppColors.current
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = if (selected) accentColor.copy(alpha = 0.22f) else palette.bgCard,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) accentColor else palette.trackBg
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (selected && slotNumber != null) {
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(accentColor),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = slotNumber.toString(),
                        color = palette.onAccentButton,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            } else if (selected) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = "Selected",
                    tint = accentColor,
                    modifier = Modifier.size(17.dp)
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.AddCircleOutline,
                    contentDescription = "Add",
                    tint = palette.textMuted.copy(alpha = 0.7f),
                    modifier = Modifier.size(16.dp)
                )
            }
            Text(
                text = title,
                color = if (selected) palette.textPrimary else palette.textMuted,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun ActiveSlotCard(
    slotNumber: Int,
    slotLabel: String,
    title: String,
    accent: Color,
    canRemove: Boolean,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalAppColors.current
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = accent.copy(alpha = 0.16f),
        border = BorderStroke(1.2.dp, accent.copy(alpha = 0.75f))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(15.dp)
                            .clip(CircleShape)
                            .background(accent),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = slotNumber.toString(),
                            color = palette.onAccentButton,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text(
                        text = slotLabel,
                        color = accent,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                if (canRemove) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Remove $title",
                        tint = palette.textMuted,
                        modifier = Modifier
                            .size(14.dp)
                            .clickable(onClick = onRemove)
                    )
                }
            }
            Text(
                text = title,
                color = palette.textPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                lineHeight = 13.sp,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun RemovableMetricPill(
    title: String,
    accent: Color,
    onRemove: () -> Unit
) {
    val palette = LocalAppColors.current
    Surface(
        onClick = onRemove,
        shape = RoundedCornerShape(999.dp),
        color = accent.copy(alpha = 0.16f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.6f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = title,
                color = palette.textPrimary,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "Remove $title",
                tint = accent,
                modifier = Modifier.size(12.dp)
            )
        }
    }
}

@Composable
private fun WidgetSizePresetCard(
    presetKey: String,
    title: String,
    sizeTag: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val palette = LocalAppColors.current
    val accent = palette.emerald
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = if (selected) accent.copy(alpha = 0.18f) else palette.bgCard,
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, if (selected) accent else palette.trackBg)
    ) {
        Column(
            modifier = Modifier
                .width(86.dp)
                .padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            // Mini grid preview representing widget shape
            val blockColor = if (selected) accent else palette.textMuted.copy(alpha = 0.45f)
            when (presetKey) {
                "compact_2x1" -> Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    Box(Modifier.size(width = 16.dp, height = 10.dp).clip(RoundedCornerShape(3.dp)).background(blockColor))
                    Box(Modifier.size(width = 16.dp, height = 10.dp).clip(RoundedCornerShape(3.dp)).background(blockColor.copy(alpha = 0.55f)))
                }
                "strip_4x1" -> Box(Modifier.size(width = 44.dp, height = 10.dp).clip(RoundedCornerShape(3.dp)).background(blockColor))
                "medium_4x2" -> Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        repeat(3) { Box(Modifier.size(width = 13.dp, height = 8.dp).clip(RoundedCornerShape(2.dp)).background(blockColor)) }
                    }
                    Box(Modifier.size(width = 43.dp, height = 6.dp).clip(RoundedCornerShape(2.dp)).background(blockColor.copy(alpha = 0.55f)))
                }
                "large_4x3" -> Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        repeat(3) { Box(Modifier.size(width = 13.dp, height = 7.dp).clip(RoundedCornerShape(2.dp)).background(blockColor)) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        repeat(3) { Box(Modifier.size(width = 13.dp, height = 6.dp).clip(RoundedCornerShape(2.dp)).background(blockColor.copy(alpha = 0.7f))) }
                    }
                    Box(Modifier.size(width = 43.dp, height = 5.dp).clip(RoundedCornerShape(2.dp)).background(blockColor.copy(alpha = 0.45f)))
                }
                else -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    Box(Modifier.size(width = 24.dp, height = 14.dp).clip(RoundedCornerShape(3.dp)).background(blockColor))
                    Box(Modifier.size(width = 10.dp, height = 14.dp).clip(RoundedCornerShape(3.dp)).background(blockColor.copy(alpha = 0.45f)))
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                if (selected) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = accent, modifier = Modifier.size(12.dp))
                }
                Text(
                    text = title,
                    color = if (selected) palette.textPrimary else palette.textSecondary,
                    fontSize = 11.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1
                )
            }
            Text(
                text = sizeTag,
                color = if (selected) accent else palette.textMuted,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun StudioSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val palette = LocalAppColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = palette.textPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = palette.onAccentButton,
                checkedTrackColor = palette.emerald
            )
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun SettingsBottomSheet(
    userEmail: String,
    themeMode: String,
    enabledSports: List<String>,
    isSavingSports: Boolean,
    serverUrl: String,
    apiKey: String,
    refreshMinutes: Int,
    weeklyRunsGoal: Int,
    weeklyStrengthGoal: Int,
    isSyncing: Boolean,
    statusNote: String?,
    lastError: String?,
    onThemeModeChange: (String) -> Unit,
    onToggleExtraSport: (String) -> Unit,
    onServerUrlChange: (String) -> Unit,
    onApiKeyChange: (String) -> Unit,
    onRefreshMinutesChange: (Int) -> Unit,
    onWeeklyRunsGoalChange: (Int) -> Unit,
    onWeeklyStrengthGoalChange: (Int) -> Unit,
    onSaveAndSync: () -> Unit,
    onPinWidget: (Class<*>) -> Unit,
    onOpenCustomizeStudio: () -> Unit,
    onSignOut: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalAppColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showAdvanced by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = palette.bgCard,
        contentColor = palette.textPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Settings & Weekly Goals", color = palette.textPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)

            if (userEmail.isNotBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(palette.bgTile)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("CONNECTED GARMIN ACCOUNT", color = palette.textMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                        Text(userEmail, color = palette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                    TextButton(onClick = onSignOut) {
                        Text("Sign Out", color = palette.coral, fontWeight = FontWeight.Bold)
                    }
                }
            } else {
                OutlinedButton(onClick = onSignOut, modifier = Modifier.fillMaxWidth()) {
                    Text("Sign Out / Switch Account", color = palette.coral)
                }
            }

            // Prominent Customize Today & Widgets Studio entry card
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenCustomizeStudio),
                colors = CardDefaults.cardColors(containerColor = palette.bentoBlueBg),
                shape = RoundedCornerShape(20.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 13.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(palette.cyan.copy(alpha = 0.2f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Tune,
                                contentDescription = null,
                                tint = palette.cyan,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Column {
                            Text(
                                text = "Customize Today & Widgets ›",
                                color = palette.textPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Pick from 18 metrics, widget size & modular blocks",
                                color = palette.textSecondary,
                                fontSize = 11.sp
                            )
                        }
                    }
                }
            }

            // Appearance Theme Selector (System / Dark / Light)
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = palette.bgTile),
                shape = RoundedCornerShape(20.dp)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Appearance",
                        color = palette.textPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(palette.bgPill)
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        listOf("system" to "System", "dark" to "Dark", "light" to "Light").forEach { (key, label) ->
                            val selected = themeMode == key
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(11.dp))
                                    .background(if (selected) palette.bgTile else Color.Transparent)
                                    .clickable { onThemeModeChange(key) }
                                    .padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    color = if (selected) palette.emerald else palette.textMuted,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }

            // Optional Extra Sports (30-Day AI Gate)
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = palette.bgTile),
                shape = RoundedCornerShape(20.dp)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Extra Sports",
                            color = palette.textPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                        if (isSavingSports) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = palette.emerald)
                        }
                    }
                    Text(
                        text = "AI Coach only suggests these if logged on Garmin in the last 30 days.",
                        color = palette.textMuted,
                        fontSize = 11.sp
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        listOf(
                            "bike" to "Bike",
                            "hike" to "Hike",
                            "swim" to "Swim",
                            "kitesurfing" to "Kitesurfing"
                        ).forEach { (key, label) ->
                            FilterChip(
                                selected = key in enabledSports,
                                onClick = { if (!isSavingSports) onToggleExtraSport(key) },
                                enabled = !isSavingSports,
                                label = { Text(label, fontSize = 12.sp) }
                            )
                        }
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Auto-sync:", color = palette.textSecondary, fontSize = 12.sp)
                listOf(15, 30, 60).forEach { mins ->
                    FilterChip(
                        selected = refreshMinutes == mins,
                        onClick = { onRefreshMinutesChange(mins) },
                        label = { Text("${mins}m") }
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Runs/wk:", color = palette.textSecondary, fontSize = 12.sp)
                listOf(1, 2, 3, 4).forEach { g ->
                    FilterChip(
                        selected = weeklyRunsGoal == g,
                        onClick = { onWeeklyRunsGoalChange(g) },
                        label = { Text("$g") }
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Strength/wk:", color = palette.textSecondary, fontSize = 12.sp)
                listOf(1, 2, 3, 4).forEach { g ->
                    FilterChip(
                        selected = weeklyStrengthGoal == g,
                        onClick = { onWeeklyStrengthGoalChange(g) },
                        label = { Text("$g") }
                    )
                }
            }

            TextButton(onClick = { showAdvanced = !showAdvanced }) {
                Text(
                    if (showAdvanced) "Hide advanced server override" else "Advanced server override",
                    color = palette.textMuted,
                    fontSize = 12.sp
                )
            }
            if (showAdvanced) {
                OutlinedTextField(
                    value = serverUrl,
                    onValueChange = onServerUrlChange,
                    label = { Text("Custom Backend URL (blank = default)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = onApiKeyChange,
                    label = { Text("Legacy API Key (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Button(
                onClick = onSaveAndSync,
                enabled = !isSyncing,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = palette.emerald, contentColor = palette.onAccentButton)
            ) {
                Text(if (isSyncing) "Syncing..." else "Save & Sync Now", fontWeight = FontWeight.Bold)
            }

            HorizontalDivider(color = palette.trackBg, modifier = Modifier.padding(vertical = 4.dp))

            // Home & Lock Screen Widgets Card (moved here from bottom nav)
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = palette.bgTile),
                shape = RoundedCornerShape(22.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Home & Lock Screen Widgets",
                        color = palette.textPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Pin live Bento-themed Garmin widgets with automatic Day/Night switching.",
                        color = palette.textSecondary,
                        fontSize = 12.sp
                    )
                    Button(
                        onClick = { onPinWidget(GarminFullWidgetReceiver::class.java) },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = palette.cyan, contentColor = palette.onAccentButton)
                    ) {
                        Icon(Icons.Rounded.Widgets, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Pin Full Dashboard Widget", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                    OutlinedButton(
                        onClick = { onPinWidget(GarminCompactWidgetReceiver::class.java) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.Widgets, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Pin Lock / Compact Strip", fontSize = 12.sp)
                    }
                }
            }
            statusNote?.let { Text(it, color = palette.emerald, fontSize = 12.sp) }
            if (!lastError.isNullOrBlank()) {
                Text("Last error: $lastError", color = palette.coral, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun RingMetricCard(
    progress: Float,
    ringColor: Color,
    valueText: String,
    labelText: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalAppColors.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(22.dp))
            .background(palette.bgTile)
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        CircularRingGauge(
            progress = progress,
            ringColor = ringColor,
            valueText = valueText,
            labelText = labelText
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = subtitle,
            color = palette.textSecondary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1
        )
    }
}

@Composable
private fun StatusPill(text: String, color: Color, bg: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(text = text, color = color, fontSize = 10.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun MiniStatChip(label: String, value: String, accent: Color, modifier: Modifier = Modifier) {
    val palette = LocalAppColors.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(palette.bgPill)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(value, color = accent, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        Text(label, color = palette.textMuted, fontSize = 9.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

@Composable
private fun SplitPill(
    label: String,
    done: Int,
    goal: Int,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val palette = LocalAppColors.current
    val met = goal > 0 && done >= goal
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(palette.bgPill)
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, color = palette.textMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            Text(
                text = "$done / $goal",
                color = if (met) palette.emerald else accent,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun RacePill(label: String, time: String?, modifier: Modifier = Modifier) {
    val palette = LocalAppColors.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(palette.bgPill)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(label, color = palette.textMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(2.dp))
        Text(time ?: "--", color = palette.textPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun LoadBandRow(label: String, band: LoadBand) {
    val palette = LocalAppColors.current
    val barColor = palette.bandColor(band.status)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = palette.textPrimary, fontSize = 12.sp)
            Text(
                "${band.load}  (target ${band.min}–${band.max})",
                color = barColor,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
        LinearProgressIndicator(
            progress = { band.progressFraction() },
            modifier = Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(4.dp)),
            color = barColor,
            trackColor = palette.trackBg
        )
    }
}

@Preview(name = "Light Mode", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_NO)
@Preview(name = "Dark Mode", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
fun DashboardScreenPreview() {
    GarminTheme {
        DashboardScaffold(
            snapshot = DashboardSnapshot.samplePlaceholder(),
            config = DashboardConfig(),
            coachPlan = null,
            trainingProfile = TrainingProfile(),
            selectedTrendsRange = "7d",
            trendsReport = null,
            isLoadingTrends = false,
            trendsError = null,
            strengthProgression = null,
            progressionRange = "12m",
            isLoadingProgression = false,
            isLive = true,
            isSyncing = false,
            isLoadingCoach = false,
            isRefiningCoach = false,
            coachError = null,
            pushingType = null,
            pushedRun = null,
            pushedStrength = null,
            lastError = null,
            statusNote = null,
            selectedTab = 0,
            trendsSubTab = 0,
            routePlannerInitialKm = 8.0,
            weeklyRunsGoal = 2,
            weeklyStrengthGoal = 3,
            onSelectTab = {},
            onSelectTrendsSubTab = {},
            onSelectTrendsRange = {},
            onRefreshTrends = {},
            onSelectProgressionRange = {},
            onRefreshProgression = {},
            onEditLastStrengthSets = {},
            onStartLiveStrength = {},
            onOpenRoutePlanner = {},
            onOpenSettings = {},
            onManualRefresh = {},
            onRefreshCoach = {},
            onRefineCoach = { _, _ -> },
            onEditGoal = {},
            onPushWorkout = {},
            onOpenSection = {},
            onOpenGarminUrl = {},
            onOpenMapsUrl = {},
            onPinWidget = {}
        )
    }
}
