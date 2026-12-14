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
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.garmin.pixeldashboard.data.DashboardRepository
import com.garmin.pixeldashboard.data.DashboardSnapshot
import com.garmin.pixeldashboard.data.DashboardStore
import com.garmin.pixeldashboard.data.LoadBand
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
            GarminTheme {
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

    LaunchedEffect(stored) {
        val state = stored ?: return@LaunchedEffect
        if (!initializedFields) {
            serverUrl = state.config.serverUrl
            apiKey = state.config.apiKey
            refreshMinutes = state.config.refreshMinutes
            weeklyRunsGoal = state.config.weeklyRunsGoal
            weeklyStrengthGoal = state.config.weeklyStrengthGoal
            initializedFields = true
            if (state.config.serverUrl.isNotBlank()) {
                DashboardSyncWorker.schedulePeriodic(context, state.config.refreshMinutes)
            }
        }
    }

    val snapshot = stored?.snapshot ?: DashboardSnapshot.samplePlaceholder()
    val isLive = stored?.snapshot != null

    val openGarminUrl: (String) -> Unit = { url ->
        runCatching {
            val viewIntent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(viewIntent)
        }.onFailure {
            statusNote = "Could not open Garmin Connect: ${it.message}"
        }
    }

    DashboardScreen(
        snapshot = snapshot,
        isLive = isLive,
        isSyncing = isSyncing,
        lastError = stored?.lastError,
        statusNote = statusNote,
        serverUrl = serverUrl,
        apiKey = apiKey,
        refreshMinutes = refreshMinutes,
        weeklyRunsGoal = weeklyRunsGoal,
        weeklyStrengthGoal = weeklyStrengthGoal,
        onServerUrlChange = { serverUrl = it },
        onApiKeyChange = { apiKey = it },
        onRefreshMinutesChange = { refreshMinutes = it },
        onWeeklyRunsGoalChange = { weeklyRunsGoal = it },
        onWeeklyStrengthGoalChange = { weeklyStrengthGoal = it },
        onOpenSection = { onSelectSection(it) },
        onOpenGarminUrl = openGarminUrl,
        onSaveAndSync = {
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
                    onSuccess = { "Live sync succeeded & widgets updated (${it.shortSyncTime()})." },
                    onFailure = { "Sync error: ${it.message}" }
                )
                isSyncing = false
            }
        },
        onManualRefresh = {
            scope.launch {
                isSyncing = true
                statusNote = null
                if (serverUrl.isNotBlank()) {
                    DashboardStore.saveConfig(
                        context = context,
                        url = serverUrl,
                        apiKey = apiKey,
                        refreshMinutes = refreshMinutes,
                        weeklyRunsGoal = weeklyRunsGoal,
                        weeklyStrengthGoal = weeklyStrengthGoal
                    )
                }
                val res = DashboardRepository.syncAndRefreshWidgets(context, forceLive = true)
                statusNote = res.fold(
                    onSuccess = { "Updated live at ${it.shortSyncTime()}." },
                    onFailure = { "Sync error: ${it.message}" }
                )
                isSyncing = false
            }
        },
        onPinWidget = { receiverClass ->
            val appWidgetManager = AppWidgetManager.getInstance(context)
            val provider = ComponentName(context, receiverClass)
            if (appWidgetManager.isRequestPinAppWidgetSupported) {
                appWidgetManager.requestPinAppWidget(provider, null, null)
                statusNote = "Pin dialog requested — confirm on your Home Screen."
            } else {
                statusNote = "Add via long-press on Home Screen or Lock Screen -> Widgets -> Garmin Live."
            }
        }
    )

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

@Composable
fun DashboardScreen(
    snapshot: DashboardSnapshot,
    isLive: Boolean,
    isSyncing: Boolean,
    lastError: String?,
    statusNote: String?,
    serverUrl: String,
    apiKey: String,
    refreshMinutes: Int,
    weeklyRunsGoal: Int,
    weeklyStrengthGoal: Int,
    onServerUrlChange: (String) -> Unit,
    onApiKeyChange: (String) -> Unit,
    onRefreshMinutesChange: (Int) -> Unit,
    onWeeklyRunsGoalChange: (Int) -> Unit,
    onWeeklyStrengthGoalChange: (Int) -> Unit,
    onOpenSection: (String) -> Unit,
    onOpenGarminUrl: (String) -> Unit,
    onSaveAndSync: () -> Unit,
    onManualRefresh: () -> Unit,
    onPinWidget: (Class<*>) -> Unit
) {
    val palette = LocalAppColors.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.bgCard)
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Garmin Live Dashboard",
                    color = palette.textPrimary,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (isLive) "${snapshot.deviceName} · Synced ${snapshot.shortSyncTime()} · Tap any card"
                    else "Preview mode · Connect backend below",
                    color = palette.textSecondary,
                    fontSize = 12.sp
                )
            }
            IconButton(onClick = onManualRefresh, enabled = !isSyncing) {
                if (isSyncing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        strokeWidth = 2.dp,
                        color = palette.cyan
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Sync Live",
                        tint = palette.cyan
                    )
                }
            }
        }

        // Top AI Coach Summary Card
        snapshot.aiSummary?.takeIf { it.summary.isNotBlank() }?.let { ai ->
            Card(
                modifier = Modifier.fillMaxWidth().clickable { onOpenSection(DeepLinks.SECTION_READINESS) },
                colors = CardDefaults.cardColors(containerColor = palette.bgTile),
                shape = RoundedCornerShape(18.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "AI COACH SUMMARY",
                            color = palette.cyan,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.weight(1f))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(palette.bgPill)
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = ai.runBadgeLabel(),
                                color = palette.verdictColor(ai.runStatus),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(palette.bgPill)
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = ai.strengthBadgeLabel(),
                                color = palette.verdictColor(ai.strengthStatus),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    Text(
                        text = ai.summary,
                        color = palette.textPrimary,
                        fontSize = 13.sp,
                        lineHeight = 19.sp
                    )
                }
            }
        }

        // Training Status + Acute vs Optimal Load Gauge
        Card(
            modifier = Modifier.fillMaxWidth().clickable { onOpenSection(DeepLinks.SECTION_LOAD) },
            colors = CardDefaults.cardColors(containerColor = palette.bgTile),
            shape = RoundedCornerShape(18.dp)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text("TRAINING STATUS", color = palette.textMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        Text(
                            text = snapshot.trainingStatus.status,
                            color = palette.statusColor(snapshot.trainingStatus.status),
                            fontSize = 21.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("ACWR RATIO", color = palette.textMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        Text(
                            text = "${snapshot.trainingStatus.loadRatio ?: "--"} · ${snapshot.trainingStatus.acwrStatus}",
                            color = palette.acwrColor(snapshot.trainingStatus.acwrStatus),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            "Acute Load: ${snapshot.trainingStatus.acuteLoad ?: "--"} (Chronic ${snapshot.trainingStatus.chronicLoad ?: "--"})",
                            color = palette.textSecondary,
                            fontSize = 11.sp
                        )
                        Text(
                            "Optimal ${snapshot.trainingStatus.optimalMin ?: "--"}–${snapshot.trainingStatus.optimalMax ?: "--"}",
                            color = palette.textMuted,
                            fontSize = 11.sp
                        )
                    }
                    LinearProgressIndicator(
                        progress = { snapshot.trainingStatus.acuteProgressFraction() },
                        modifier = Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(4.dp)),
                        color = palette.acwrColor(snapshot.trainingStatus.acwrStatus),
                        trackColor = palette.trackBg
                    )
                }
            }
        }

        // Weekly Hybrid Split Tracker + Intensity Minutes
        Card(
            modifier = Modifier.fillMaxWidth().clickable { onOpenSection(DeepLinks.SECTION_LOAD) },
            colors = CardDefaults.cardColors(containerColor = palette.bgTile),
            shape = RoundedCornerShape(18.dp)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("THIS WEEK SPLIT", color = palette.textSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    if (snapshot.weekly.weekStart.isNotBlank()) {
                        Text("Since ${snapshot.weekly.weekStart}", color = palette.textMuted, fontSize = 11.sp)
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SplitPill(
                        label = "RUNS",
                        done = snapshot.weekly.runsCount,
                        goal = weeklyRunsGoal,
                        accent = palette.cyan,
                        modifier = Modifier.weight(1f)
                    )
                    SplitPill(
                        label = "STRENGTH",
                        done = snapshot.weekly.strengthCount,
                        goal = weeklyStrengthGoal,
                        accent = palette.amber,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Intensity Minutes", color = palette.textSecondary, fontSize = 11.sp)
                    Text(
                        "${snapshot.weekly.intensityMinutes} / ${snapshot.weekly.intensityGoal} min",
                        color = palette.emerald,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                }
                LinearProgressIndicator(
                    progress = { snapshot.weekly.progressFraction() },
                    modifier = Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(4.dp)),
                    color = palette.emerald,
                    trackColor = palette.trackBg
                )
            }
        }

        // Core KPI Grid
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MetricCard(
                title = "READINESS ›",
                value = snapshot.readiness.score?.toString() ?: "--",
                sub = snapshot.readiness.recoveryHours?.let { "Recovery ${it}h" } ?: snapshot.readiness.level,
                accent = palette.readinessColor(snapshot.readiness.score),
                onClick = { onOpenSection(DeepLinks.SECTION_READINESS) },
                modifier = Modifier.weight(1f)
            )
            MetricCard(
                title = "VO2 MAX ›",
                value = snapshot.fitness.vo2WithTrend(),
                sub = snapshot.fitness.ltPaceDisplay?.let { "LT $it · ${snapshot.fitness.ltHrBpm ?: "--"} bpm" } ?: "Endurance ${snapshot.fitness.enduranceScore ?: "--"}",
                accent = palette.violet,
                onClick = { onOpenSection(DeepLinks.SECTION_VO2MAX) },
                modifier = Modifier.weight(1f)
            )
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MetricCard(
                title = "BODY BATTERY ›",
                value = snapshot.sensors.bodyBattery?.toString() ?: "--",
                sub = "High ${snapshot.sensors.bodyBatteryHigh ?: "--"} · Stress ${snapshot.sensors.stressAvg ?: "--"}",
                accent = palette.cyan,
                onClick = { onOpenSection(DeepLinks.SECTION_SENSORS) },
                modifier = Modifier.weight(1f)
            )
            MetricCard(
                title = "RESTING HR ›",
                value = "${snapshot.sensors.restingHr ?: "--"} bpm",
                sub = "7d avg ${snapshot.sensors.rhr7dAvg ?: "--"} · Age ${snapshot.fitness.fitnessAge ?: "--"}",
                accent = palette.coral,
                onClick = { onOpenSection(DeepLinks.SECTION_SENSORS) },
                modifier = Modifier.weight(1f)
            )
        }

        // Sleep & Overnight HRV Card
        Card(
            modifier = Modifier.fillMaxWidth().clickable { onOpenSection(DeepLinks.SECTION_READINESS) },
            colors = CardDefaults.cardColors(containerColor = palette.bgTile),
            shape = RoundedCornerShape(18.dp)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("SLEEP & OVERNIGHT HRV ›", color = palette.textSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                val sleep = snapshot.recoveryDetails
                if (sleep.sleepScore == null && sleep.hrvStatus == null) {
                    Text(
                        "No overnight sleep or HRV recorded today — tap for full Readiness factors.",
                        color = palette.textMuted,
                        fontSize = 12.sp
                    )
                } else {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("SLEEP SCORE", color = palette.textMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            Text(
                                text = sleep.sleepScore?.toString() ?: "--",
                                color = palette.cyan,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = sleep.sleepDurationHours?.let { "${it}h · ${sleep.sleepQualifier ?: ""}".trim() } ?: "No sleep log",
                                color = palette.textSecondary,
                                fontSize = 11.sp
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("HRV STATUS", color = palette.textMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            Text(
                                text = sleep.hrvStatus ?: "--",
                                color = if (sleep.hrvStatus.equals("BALANCED", true)) palette.emerald else palette.amber,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold
                            )
                            val hrvSub = buildString {
                                sleep.hrvLastNight?.let { append("Night ${it}ms") }
                                sleep.hrvWeeklyAvg?.let {
                                    if (isNotEmpty()) append(" · ")
                                    append("7d ${it}ms")
                                }
                            }.ifBlank { "No HRV log" }
                            Text(hrvSub, color = palette.textSecondary, fontSize = 11.sp)
                        }
                    }
                }
            }
        }

        // Load Focus Card
        Card(
            modifier = Modifier.fillMaxWidth().clickable { onOpenSection(DeepLinks.SECTION_LOAD) },
            colors = CardDefaults.cardColors(containerColor = palette.bgTile),
            shape = RoundedCornerShape(18.dp)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("LOAD FOCUS (4-WEEK) ›", color = palette.textSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Text(
                        snapshot.loadFocus.feedback.replace("_", " "),
                        color = if (snapshot.loadFocus.feedback.equals("BALANCED", true)) palette.emerald else palette.amber,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                LoadBandRow("Low Aerobic", snapshot.loadFocus.aerobicLow)
                LoadBandRow("High Aerobic", snapshot.loadFocus.aerobicHigh)
                LoadBandRow("Anaerobic", snapshot.loadFocus.anaerobic)
            }
        }

        // Last Strength Session Card
        snapshot.lastStrength?.let { lift ->
            Card(
                modifier = Modifier.fillMaxWidth().clickable { onOpenSection(DeepLinks.SECTION_STRENGTH) },
                colors = CardDefaults.cardColors(containerColor = palette.bgTile),
                shape = RoundedCornerShape(18.dp)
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
                        lift.resolvedGarminUrl()?.let { url ->
                            TextButton(onClick = { onOpenGarminUrl(url) }) {
                                Text("Garmin Connect", color = palette.cyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.width(4.dp))
                                Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, tint = palette.cyan, modifier = Modifier.size(14.dp))
                            }
                        }
                    }
                    Text(
                        "${lift.totalSets} sets · ${lift.totalReps} reps · ${lift.durationMinutes()} min" +
                            if (lift.totalVolumeKg > 0) " · ${String.format("%,d", lift.totalVolumeKg)} kg" else "",
                        color = palette.textPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (lift.exercises.isNotEmpty()) {
                        HorizontalDivider(color = palette.trackBg)
                        lift.exercises.take(6).forEach { ex ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = ex.name,
                                    color = palette.textPrimary,
                                    fontSize = 12.sp,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "${ex.sets}× · ${ex.totalReps}r · ${ex.weightDisplay()}",
                                    color = palette.textSecondary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                        if (lift.exercises.size > 6) {
                            Text(
                                "+ ${lift.exercises.size - 6} more exercises · Tap for full set-by-set log",
                                color = palette.textMuted,
                                fontSize = 11.sp
                            )
                        }
                    }
                }
            }
        }

        // Latest Run + Endurance / Hill / Race Predictions
        Card(
            modifier = Modifier.fillMaxWidth().clickable { onOpenSection(DeepLinks.SECTION_RUN) },
            colors = CardDefaults.cardColors(containerColor = palette.bgTile),
            shape = RoundedCornerShape(18.dp)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                (snapshot.lastRun ?: snapshot.latestActivity)?.let { run ->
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
                    Text(run.summaryLine(), color = palette.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    if (run.aerobicTe != null) {
                        Text(
                            "TE ${run.aerobicTe} (${run.trainingEffectLabel ?: "Aerobic"}) · Load ${run.activityLoad ?: "--"} · Tap for km splits",
                            color = palette.textSecondary,
                            fontSize = 11.sp
                        )
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        "Endurance: ${snapshot.fitness.enduranceScore ?: "--"} (${snapshot.fitness.enduranceClassification ?: "--"})",
                        color = palette.textSecondary,
                        fontSize = 12.sp
                    )
                    Text(
                        "Hill Score: ${snapshot.fitness.hillScore ?: "--"}",
                        color = palette.textSecondary,
                        fontSize = 12.sp
                    )
                }

                snapshot.fitness.racePredictions?.let { rp ->
                    HorizontalDivider(color = palette.trackBg)
                    Text("RACE PREDICTIONS", color = palette.textMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        RacePill("5K", rp.time5k, Modifier.weight(1f))
                        RacePill("10K", rp.time10k, Modifier.weight(1f))
                        RacePill("HALF", rp.timeHalfMarathon, Modifier.weight(1f))
                        RacePill("FULL", rp.timeMarathon, Modifier.weight(1f))
                    }
                }
            }
        }

        // Quick Pin Widgets Card
        Card(
            colors = CardDefaults.cardColors(containerColor = palette.bgTile),
            shape = RoundedCornerShape(18.dp)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("PIXEL WIDGETS (HOME & LOCK SCREEN)", color = palette.textSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { onPinWidget(GarminFullWidgetReceiver::class.java) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Widgets, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Pin Full", fontSize = 12.sp)
                    }
                    OutlinedButton(
                        onClick = { onPinWidget(GarminCompactWidgetReceiver::class.java) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Widgets, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Pin Compact", fontSize = 12.sp)
                    }
                }
                Text(
                    "Adapts automatically to your Pixel's Light & Dark system theme. Tap any stat tile for details, or RUN / LIFT to open Garmin Connect.",
                    color = palette.textMuted,
                    fontSize = 11.sp
                )
            }
        }

        // Backend Connection & Goals Settings
        Card(
            colors = CardDefaults.cardColors(containerColor = palette.bgTile),
            shape = RoundedCornerShape(18.dp)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("LIVE BACKEND & WEEKLY GOALS", color = palette.textSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                OutlinedTextField(
                    value = serverUrl,
                    onValueChange = onServerUrlChange,
                    label = { Text("Backend URL (e.g. https://your-app.fly.dev)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = onApiKeyChange,
                    label = { Text("API Key (X-API-Key)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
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
                Button(
                    onClick = onSaveAndSync,
                    enabled = !isSyncing && serverUrl.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = palette.cyan, contentColor = palette.onAccentButton)
                ) {
                    Text(if (isSyncing) "Syncing..." else "Save & Sync Live Now", fontWeight = FontWeight.Bold)
                }
                statusNote?.let {
                    Text(it, color = palette.emerald, fontSize = 12.sp)
                }
                if (!lastError.isNullOrBlank()) {
                    Text("Last error: $lastError", color = palette.coral, fontSize = 12.sp)
                }
            }
        }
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
            .clip(RoundedCornerShape(12.dp))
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
            .clip(RoundedCornerShape(10.dp))
            .background(palette.bgPill)
            .padding(vertical = 7.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(label, color = palette.textMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(2.dp))
        Text(time ?: "--", color = palette.textPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun MetricCard(
    title: String,
    value: String,
    sub: String,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalAppColors.current
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(palette.bgTile)
            .clickable(onClick = onClick)
            .padding(14.dp)
    ) {
        Column {
            Text(title, color = palette.textMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(value, color = accent, fontSize = 25.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(2.dp))
            Text(sub, color = palette.textSecondary, fontSize = 11.sp, maxLines = 1)
        }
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
        DashboardScreen(
            snapshot = DashboardSnapshot.samplePlaceholder(),
            isLive = true,
            isSyncing = false,
            lastError = null,
            statusNote = null,
            serverUrl = "https://your-garmin-dashboard-app.fly.dev",
            apiKey = "",
            refreshMinutes = 30,
            weeklyRunsGoal = 2,
            weeklyStrengthGoal = 3,
            onServerUrlChange = {},
            onApiKeyChange = {},
            onRefreshMinutesChange = {},
            onWeeklyRunsGoalChange = {},
            onWeeklyStrengthGoalChange = {},
            onOpenSection = {},
            onOpenGarminUrl = {},
            onSaveAndSync = {},
            onManualRefresh = {},
            onPinWidget = {}
        )
    }
}
