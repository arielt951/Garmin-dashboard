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
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.QueryStats
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.graphics.Color
import android.app.Activity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.garmin.pixeldashboard.BuildConfig
import com.garmin.pixeldashboard.data.CoachPlan
import com.garmin.pixeldashboard.data.DashboardRepository
import com.garmin.pixeldashboard.data.DashboardSnapshot
import com.garmin.pixeldashboard.data.DashboardStore
import com.garmin.pixeldashboard.data.LoadBand
import com.garmin.pixeldashboard.data.LoginOutcome
import com.garmin.pixeldashboard.data.PushWorkoutResponse
import com.garmin.pixeldashboard.data.StrengthProgressionReport
import com.garmin.pixeldashboard.data.StrengthSetEditItem
import com.garmin.pixeldashboard.data.SuggestedStrengthWorkout
import com.garmin.pixeldashboard.data.TrainingProfile
import com.garmin.pixeldashboard.data.TrainingProfileUpdateRequest
import com.garmin.pixeldashboard.data.TrendsReport
import com.garmin.pixeldashboard.widget.DarkAppColors
import com.garmin.pixeldashboard.widget.DeepLinks
import com.garmin.pixeldashboard.widget.GarminCompactWidgetReceiver
import com.garmin.pixeldashboard.widget.GarminFullWidgetReceiver
import com.garmin.pixeldashboard.widget.LightAppColors
import com.garmin.pixeldashboard.widget.LocalAppColors
import com.garmin.pixeldashboard.worker.DashboardSyncWorker
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val deepLinkSection = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        deepLinkSection.value = intent?.getStringExtra(DeepLinks.EXTRA_SECTION)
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

    val openGarminUrl: (String) -> Unit = { url ->
        runCatching {
            val parsed = Uri.parse(url.trim())
            val validGarminHost = parsed.scheme.equals("https", ignoreCase = true) &&
                (parsed.host.equals("connect.garmin.com", ignoreCase = true) ||
                    parsed.host?.endsWith(".garmin.com", ignoreCase = true) == true)
            require(validGarminHost) { "Blocked non-Garmin URL." }
            val viewIntent = Intent(Intent.ACTION_VIEW, parsed).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(viewIntent)
        }.onFailure {
            statusNote = "Could not open Garmin Connect: ${it.message}"
        }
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
            onSignOut = triggerSignOut,
            onDismiss = { showSettingsSheet = false }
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
                                enabledSports = (coachPlan?.trainingProfile ?: trainingProfile)?.enabledSports ?: emptyList(),
                                weeklyRunsGoal = weeklyRunsGoal,
                                weeklyStrengthGoal = weeklyStrengthGoal,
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

@Composable
private fun TodayTabContent(
    snapshot: DashboardSnapshot,
    enabledSports: List<String>,
    weeklyRunsGoal: Int,
    weeklyStrengthGoal: Int,
    onOpenSection: (String) -> Unit,
    onOpenGarminUrl: (String) -> Unit
) {
    val palette = LocalAppColors.current
    val rdy = snapshot.readiness.score
    val bb = snapshot.sensors.bodyBattery
    val rdyAccent = palette.readinessColor(rdy)

    // 1. Asymmetric Pixel Expressive Bento Hero Grid
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Left Tall Readiness Tile (3 cols)
        Column(
            modifier = Modifier
                .weight(3f)
                .fillMaxHeight()
                .clip(RoundedCornerShape(26.dp))
                .background(palette.bentoEmeraldBg)
                .clickable { onOpenSection(DeepLinks.SECTION_READINESS) }
                .padding(16.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Readiness",
                    color = rdyAccent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(rdyAccent)
                        .padding(horizontal = 9.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = snapshot.readiness.level.lowercase().replaceFirstChar { it.uppercase() },
                        color = palette.onAccentButton,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = rdy?.toString() ?: "--",
                    color = palette.textPrimary,
                    fontSize = 40.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                CircularRingGauge(
                    progress = ((rdy ?: 0) / 100f).coerceIn(0f, 1f),
                    ringColor = rdyAccent,
                    valueText = "",
                    labelText = "",
                    size = 56.dp,
                    strokeWidth = 6.dp,
                    showCenterText = false
                )
            }
            Text(
                text = snapshot.readiness.recoveryHours?.let {
                    "${it.toInt()}h recovery · Tap for breakdown"
                } ?: "Tap for recovery breakdown",
                color = palette.textSecondary,
                fontSize = 11.sp,
                maxLines = 2
            )
        }

        // Right Stacked Tiles (2 cols)
        Column(
            modifier = Modifier
                .weight(2f)
                .fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(24.dp))
                    .background(palette.bentoBlueBg)
                    .clickable { onOpenSection(DeepLinks.SECTION_SENSORS) }
                    .padding(14.dp),
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = "Body Battery",
                    color = palette.cyan,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                Text(
                    text = bb?.toString() ?: "--",
                    color = palette.textPrimary,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                Text(
                    text = "RHR ${snapshot.sensors.restingHr ?: "--"} bpm",
                    color = palette.textSecondary,
                    fontSize = 11.sp,
                    maxLines = 1
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(24.dp))
                    .background(palette.bentoAmberBg)
                    .clickable { onOpenSection(DeepLinks.SECTION_LOAD) }
                    .padding(14.dp),
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = "Load Ratio",
                    color = palette.amber,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                Text(
                    text = snapshot.trainingStatus.loadRatio?.toString() ?: "--",
                    color = palette.textPrimary,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                Text(
                    text = snapshot.trainingStatus.acwrStatus
                        .lowercase()
                        .replace("_", " ")
                        .replaceFirstChar { it.uppercase() },
                    color = palette.textSecondary,
                    fontSize = 11.sp,
                    maxLines = 1
                )
            }
        }
    }

    // 2. Compact 3-Tile Tonal Biometric Strip
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        val hrvDisplay = snapshot.recoveryDetails.hrvWeeklyAvg?.let { "$it ms" }
            ?: snapshot.recoveryDetails.hrvStatus?.lowercase()?.replaceFirstChar { it.uppercase() }
            ?: "--"
        BentoBiometricTile(
            label = "HRV",
            value = hrvDisplay,
            onClick = { onOpenSection(DeepLinks.SECTION_READINESS) },
            modifier = Modifier.weight(1f)
        )
        BentoBiometricTile(
            label = "VO2 Max",
            value = snapshot.fitness.vo2WithTrend(),
            onClick = { onOpenSection(DeepLinks.SECTION_VO2MAX) },
            modifier = Modifier.weight(1f)
        )
        BentoBiometricTile(
            label = "Sleep",
            value = snapshot.recoveryDetails.sleepScore?.let { "Score $it" } ?: "--",
            onClick = { onOpenSection(DeepLinks.SECTION_SENSORS) },
            modifier = Modifier.weight(1f)
        )
    }

    // 3. Coach Morning Brief Bento Card
    snapshot.aiSummary?.takeIf { it.summary.isNotBlank() }?.let { ai ->
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onOpenSection(DeepLinks.SECTION_READINESS) },
            colors = CardDefaults.cardColors(containerColor = palette.bgTile),
            shape = RoundedCornerShape(24.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = palette.cyan,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Coach Morning Brief",
                        color = palette.cyan,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    StatusPill(ai.runBadgeLabel(), palette.verdictColor(ai.runStatus), palette.bgPill)
                    StatusPill(ai.strengthBadgeLabel(), palette.verdictColor(ai.strengthStatus), palette.bgPill)
                }
                Text(
                    text = ai.summary,
                    color = palette.textSecondary,
                    fontSize = 13.5.sp,
                    lineHeight = 20.sp
                )
            }
        }
    }

    // 4. Weekly Consistency Pill Card
    val totalGoal = (weeklyRunsGoal + weeklyStrengthGoal).coerceAtLeast(1)
    val doneSessions = (snapshot.weekly.runsCount + snapshot.weekly.strengthCount).coerceAtMost(totalGoal)
    val pct = ((doneSessions.toFloat() / totalGoal.toFloat()) * 100f).toInt().coerceIn(0, 100)
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onOpenSection(DeepLinks.SECTION_LOAD) },
        colors = CardDefaults.cardColors(containerColor = palette.bgPill),
        shape = RoundedCornerShape(24.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Weekly Consistency",
                        color = palette.textPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Runs ${snapshot.weekly.runsCount}/$weeklyRunsGoal · Strength ${snapshot.weekly.strengthCount}/$weeklyStrengthGoal · ${snapshot.weekly.intensityMinutes}/${snapshot.weekly.intensityGoal} min",
                        color = palette.textSecondary,
                        fontSize = 12.sp
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(palette.bentoEmeraldBg)
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "$pct%",
                        color = palette.emerald,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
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
    }

    // 5. Training Status & Load Focus Bento Card
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onOpenSection(DeepLinks.SECTION_LOAD) },
        colors = CardDefaults.cardColors(containerColor = palette.bgTile),
        shape = RoundedCornerShape(24.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text("Training Status", color = palette.textMuted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = snapshot.trainingStatus.status,
                        color = palette.statusColor(snapshot.trainingStatus.status),
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                StatusPill(
                    text = snapshot.loadFocus.feedback.replace("_", " ").lowercase().replaceFirstChar { it.uppercase() },
                    color = if (snapshot.loadFocus.feedback.equals("BALANCED", true)) palette.emerald else palette.amber,
                    bg = palette.bgPill
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        "Acute ${snapshot.trainingStatus.acuteLoad ?: "--"} · Chronic ${snapshot.trainingStatus.chronicLoad ?: "--"}",
                        color = palette.textSecondary,
                        fontSize = 11.sp
                    )
                    Text(
                        "Optimal ${snapshot.trainingStatus.optimalMin ?: "--"}–${snapshot.trainingStatus.optimalMax ?: "--"}",
                        color = palette.acwrColor(snapshot.trainingStatus.acwrStatus),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                OptimalLoadZoneBar(
                    acuteLoad = snapshot.trainingStatus.acuteLoad,
                    optimalMin = snapshot.trainingStatus.optimalMin,
                    optimalMax = snapshot.trainingStatus.optimalMax,
                    markerColor = palette.acwrColor(snapshot.trainingStatus.acwrStatus)
                )
            }

            HorizontalDivider(color = palette.trackBg)
            LoadBandRow("Low Aerobic", snapshot.loadFocus.aerobicLow)
            LoadBandRow("High Aerobic", snapshot.loadFocus.aerobicHigh)
            LoadBandRow("Anaerobic", snapshot.loadFocus.anaerobic)
        }
    }

    // 6. Recent Sessions Bento Card
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = palette.bgTile),
        shape = RoundedCornerShape(24.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Recent Sessions", color = palette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            (snapshot.lastRun ?: snapshot.latestActivity)?.let { run ->
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { onOpenSection(DeepLinks.SECTION_RUN) },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Latest Run · ${run.shortDate()}", color = palette.cyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        Text(run.summaryLine(), color = palette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                    run.resolvedGarminUrl()?.let { url ->
                        TextButton(onClick = { onOpenGarminUrl(url) }) {
                            Text("Garmin", color = palette.cyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.width(3.dp))
                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, tint = palette.cyan, modifier = Modifier.size(13.dp))
                        }
                    }
                }
            }
            snapshot.lastStrength?.let { lift ->
                HorizontalDivider(color = palette.trackBg)
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { onOpenSection(DeepLinks.SECTION_STRENGTH) },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Last Strength · ${lift.shortDate()}", color = palette.amber, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        Text(lift.summaryLine, color = palette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                    lift.resolvedGarminUrl()?.let { url ->
                        TextButton(onClick = { onOpenGarminUrl(url) }) {
                            Text("Garmin", color = palette.amber, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.width(3.dp))
                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, tint = palette.amber, modifier = Modifier.size(13.dp))
                        }
                    }
                }
            }
            val extraActs = snapshot.recentExtraActivities.filter { it.sport in enabledSports }
            extraActs.forEach { ex ->
                HorizontalDivider(color = palette.trackBg)
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { ex.resolvedGarminUrl()?.let { onOpenGarminUrl(it) } },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("${ex.sportLabel} · ${ex.shortDate()}", color = palette.emerald, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        Text(ex.summaryLine(), color = palette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                    ex.resolvedGarminUrl()?.let { url ->
                        TextButton(onClick = { onOpenGarminUrl(url) }) {
                            Text("Garmin", color = palette.emerald, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.width(3.dp))
                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, tint = palette.emerald, modifier = Modifier.size(13.dp))
                        }
                    }
                }
            }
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
