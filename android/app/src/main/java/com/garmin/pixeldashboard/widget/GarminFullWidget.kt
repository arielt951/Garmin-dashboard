package com.garmin.pixeldashboard.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.garmin.pixeldashboard.R
import com.garmin.pixeldashboard.data.DashboardConfig
import com.garmin.pixeldashboard.data.DashboardSnapshot
import com.garmin.pixeldashboard.data.DashboardStore
import com.garmin.pixeldashboard.data.LoadBand

class GarminFullWidget : GlanceAppWidget() {

    // Exact sizing adapts cleanly to Pixel Launcher's real resized dimensions (no dead bottom gap)
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val state = DashboardStore.getState(context)
        val snapshot = state.snapshot ?: DashboardSnapshot.samplePlaceholder()
        val isDemo = state.snapshot == null

        provideContent {
            FullDashboardWidgetContent(
                snapshot = snapshot,
                config = state.config,
                isDemo = isDemo,
                lastError = state.lastError
            )
        }
    }

    @Composable
    private fun FullDashboardWidgetContent(
        snapshot: DashboardSnapshot,
        config: DashboardConfig,
        isDemo: Boolean,
        lastError: String?
    ) {
        val size = LocalSize.current
        val showLoadFocus = size.height >= 185.dp
        val showWorkouts = size.height >= 245.dp
        val showRaceStrip = size.height >= 365.dp

        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(WidgetPalette.cp(WidgetPalette.BgCard))
                .cornerRadius(24.dp)
                .padding(12.dp)
        ) {
            // Header: Status Pill + ACWR + Weekly Split (tap -> Load Detail) + Refresh
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = GlanceModifier
                        .defaultWeight()
                        .clickable(DeepLinks.openSection(DeepLinks.SECTION_LOAD))
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = GlanceModifier
                                .background(WidgetPalette.cp(WidgetPalette.BgPill))
                                .cornerRadius(8.dp)
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = snapshot.trainingStatus.status.uppercase(),
                                style = TextStyle(
                                    color = WidgetPalette.cp(
                                        WidgetPalette.statusColor(snapshot.trainingStatus.status)
                                    ),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            )
                        }
                        Spacer(modifier = GlanceModifier.width(5.dp))
                        Text(
                            text = "ACWR ${snapshot.trainingStatus.loadRatio ?: "--"}",
                            style = TextStyle(
                                color = WidgetPalette.cp(
                                    WidgetPalette.acwrColor(snapshot.trainingStatus.acwrStatus)
                                ),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            maxLines = 1
                        )
                        Spacer(modifier = GlanceModifier.width(6.dp))
                        Box(
                            modifier = GlanceModifier
                                .background(WidgetPalette.cp(WidgetPalette.BgTile))
                                .cornerRadius(7.dp)
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "R ${snapshot.weekly.runsCount}/${config.weeklyRunsGoal} · S ${snapshot.weekly.strengthCount}/${config.weeklyStrengthGoal}",
                                style = TextStyle(
                                    color = WidgetPalette.cp(WidgetPalette.Cyan),
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                maxLines = 1
                            )
                        }
                    }
                    Spacer(modifier = GlanceModifier.height(2.dp))
                    val sleepHrvSnippet = buildString {
                        snapshot.recoveryDetails.sleepScore?.let { append("Slp $it · ") }
                        snapshot.recoveryDetails.hrvStatus?.let { append("HRV ${it.take(3)} · ") }
                    }
                    Text(
                        text = if (isDemo) "Tap any stat to inspect"
                        else "${sleepHrvSnippet}Synced ${snapshot.shortSyncTime()}",
                        style = TextStyle(
                            color = WidgetPalette.cp(
                                if (lastError != null && !isDemo) WidgetPalette.Amber else WidgetPalette.TextMuted
                            ),
                            fontSize = 10.sp
                        ),
                        maxLines = 1
                    )
                }

                Box(
                    modifier = GlanceModifier
                        .size(30.dp)
                        .background(WidgetPalette.cp(WidgetPalette.BgTile))
                        .cornerRadius(15.dp)
                        .clickable(actionRunCallback<RefreshActionCallback>()),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        provider = ImageProvider(R.drawable.ic_refresh),
                        contentDescription = "Refresh Garmin live dashboard",
                        modifier = GlanceModifier.size(16.dp)
                    )
                }
            }

            Spacer(modifier = GlanceModifier.height(8.dp))

            // Primary 3-tile row: each tile deep-links to its own detail sheet
            Row(modifier = GlanceModifier.fillMaxWidth()) {
                KpiTile(
                    title = "READINESS",
                    value = snapshot.readiness.score?.toString() ?: "--",
                    subtitle = snapshot.readiness.recoveryHours?.let { "Recov ${it}h" }
                        ?: snapshot.readiness.level,
                    accent = WidgetPalette.readinessColor(snapshot.readiness.score),
                    onClick = DeepLinks.openSection(DeepLinks.SECTION_READINESS),
                    modifier = GlanceModifier.defaultWeight()
                )
                Spacer(modifier = GlanceModifier.width(7.dp))
                KpiTile(
                    title = "VO2 MAX",
                    value = snapshot.fitness.vo2WithTrend(),
                    subtitle = snapshot.fitness.ltPaceDisplay?.let {
                        val hr = snapshot.fitness.ltHrBpm?.let { h -> "@$h" } ?: ""
                        "LT $it $hr".trim()
                    } ?: "Endur ${snapshot.fitness.enduranceScore ?: "--"}",
                    accent = WidgetPalette.Violet,
                    onClick = DeepLinks.openSection(DeepLinks.SECTION_VO2MAX),
                    modifier = GlanceModifier.defaultWeight()
                )
                Spacer(modifier = GlanceModifier.width(7.dp))
                KpiTile(
                    title = "SENSORS",
                    value = "BB ${snapshot.sensors.bodyBattery ?: "--"}",
                    subtitle = "RHR ${snapshot.sensors.restingHr ?: "--"} · Str ${snapshot.sensors.stressAvg ?: "--"}",
                    accent = WidgetPalette.Cyan,
                    onClick = DeepLinks.openSection(DeepLinks.SECTION_SENSORS),
                    modifier = GlanceModifier.defaultWeight()
                )
            }

            if (showLoadFocus) {
                Spacer(modifier = GlanceModifier.height(7.dp))

                // Load Focus + Acute Optimal Load card (tap -> Load Detail)
                Column(
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .background(WidgetPalette.cp(WidgetPalette.BgTile))
                        .cornerRadius(14.dp)
                        .clickable(DeepLinks.openSection(DeepLinks.SECTION_LOAD))
                        .padding(horizontal = 10.dp, vertical = 7.dp)
                ) {
                    Row(
                        modifier = GlanceModifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "LOAD ${snapshot.trainingStatus.acuteLoad ?: "--"} (OPT ${snapshot.trainingStatus.optimalMin ?: "--"}–${snapshot.trainingStatus.optimalMax ?: "--"})",
                            style = TextStyle(
                                color = WidgetPalette.cp(WidgetPalette.TextSecondary),
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            maxLines = 1
                        )
                        Spacer(modifier = GlanceModifier.defaultWeight())
                        Text(
                            text = snapshot.loadFocus.feedback.replace("_", " "),
                            style = TextStyle(
                                color = WidgetPalette.cp(
                                    if (snapshot.loadFocus.feedback.equals("BALANCED", true))
                                        WidgetPalette.Emerald else WidgetPalette.Amber
                                ),
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold
                            )
                        )
                    }
                    Spacer(modifier = GlanceModifier.height(5.dp))
                    Row(modifier = GlanceModifier.fillMaxWidth()) {
                        LoadBarColumn("LOW", snapshot.loadFocus.aerobicLow, GlanceModifier.defaultWeight())
                        Spacer(modifier = GlanceModifier.width(8.dp))
                        LoadBarColumn("HIGH", snapshot.loadFocus.aerobicHigh, GlanceModifier.defaultWeight())
                        Spacer(modifier = GlanceModifier.width(8.dp))
                        LoadBarColumn("ANAER", snapshot.loadFocus.anaerobic, GlanceModifier.defaultWeight())
                    }
                }
            }

            if (showWorkouts) {
                Spacer(modifier = GlanceModifier.height(7.dp))

                // Weekly Intensity + Latest Run / Last Strength (tap workout -> Garmin Connect!)
                Column(
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .background(WidgetPalette.cp(WidgetPalette.BgTile))
                        .cornerRadius(14.dp)
                        .padding(horizontal = 10.dp, vertical = 7.dp)
                ) {
                    Row(
                        modifier = GlanceModifier
                            .fillMaxWidth()
                            .clickable(DeepLinks.openSection(DeepLinks.SECTION_LOAD)),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "WEEKLY INTENSITY",
                            style = TextStyle(
                                color = WidgetPalette.cp(WidgetPalette.TextSecondary),
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold
                            )
                        )
                        Spacer(modifier = GlanceModifier.defaultWeight())
                        Text(
                            text = "${snapshot.weekly.intensityMinutes} / ${snapshot.weekly.intensityGoal} min",
                            style = TextStyle(
                                color = WidgetPalette.cp(WidgetPalette.Emerald),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                        )
                    }
                    Spacer(modifier = GlanceModifier.height(4.dp))
                    LinearProgressIndicator(
                        progress = snapshot.weekly.progressFraction(),
                        modifier = GlanceModifier.fillMaxWidth().height(5.dp),
                        color = WidgetPalette.cp(WidgetPalette.Emerald),
                        backgroundColor = WidgetPalette.cp(WidgetPalette.TrackBg)
                    )

                    val run = snapshot.lastRun ?: snapshot.latestActivity
                    val lift = snapshot.lastStrength
                    if (run != null) {
                        Spacer(modifier = GlanceModifier.height(6.dp))
                        Row(
                            modifier = GlanceModifier
                                .fillMaxWidth()
                                .clickable(DeepLinks.openGarminActivity(run.id, DeepLinks.SECTION_RUN)),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "RUN (${run.shortDate()}) · ${run.summaryLine()}",
                                modifier = GlanceModifier.defaultWeight(),
                                style = TextStyle(
                                    color = WidgetPalette.cp(WidgetPalette.TextPrimary),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Medium
                                ),
                                maxLines = 1
                            )
                            Text(
                                text = " ↗",
                                style = TextStyle(
                                    color = WidgetPalette.cp(WidgetPalette.Cyan),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            )
                        }
                    }
                    if (lift != null) {
                        Spacer(modifier = GlanceModifier.height(4.dp))
                        Row(
                            modifier = GlanceModifier
                                .fillMaxWidth()
                                .clickable(DeepLinks.openGarminActivity(lift.id, DeepLinks.SECTION_STRENGTH)),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "LIFT (${lift.shortDate()}) · ${lift.summaryLine}",
                                modifier = GlanceModifier.defaultWeight(),
                                style = TextStyle(
                                    color = WidgetPalette.cp(WidgetPalette.Amber),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Medium
                                ),
                                maxLines = 1
                            )
                            Text(
                                text = " ↗",
                                style = TextStyle(
                                    color = WidgetPalette.cp(WidgetPalette.Amber),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            )
                        }
                    }
                }
            }

            if (showRaceStrip && snapshot.fitness.racePredictions != null) {
                val rp = snapshot.fitness.racePredictions
                Spacer(modifier = GlanceModifier.height(7.dp))
                Row(
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .background(WidgetPalette.cp(WidgetPalette.BgTile))
                        .cornerRadius(14.dp)
                        .clickable(DeepLinks.openSection(DeepLinks.SECTION_VO2MAX))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "5K ${rp.time5k ?: "--"} · 10K ${rp.time10k ?: "--"} · HM ${rp.timeHalfMarathon ?: "--"}",
                        modifier = GlanceModifier.defaultWeight(),
                        style = TextStyle(
                            color = WidgetPalette.cp(WidgetPalette.TextSecondary),
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        maxLines = 1
                    )
                    Text(
                        text = "End ${snapshot.fitness.enduranceScore ?: "--"}",
                        style = TextStyle(
                            color = WidgetPalette.cp(WidgetPalette.Violet),
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        maxLines = 1
                    )
                }
            }

            // Bottom AI Coach Summary Card: fills the remaining bottom space cleanly!
            snapshot.aiSummary?.takeIf { it.summary.isNotBlank() }?.let { ai ->
                Spacer(modifier = GlanceModifier.height(7.dp))
                Column(
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .defaultWeight()
                        .background(WidgetPalette.cp(WidgetPalette.BgTile))
                        .cornerRadius(14.dp)
                        .clickable(DeepLinks.openSection(DeepLinks.SECTION_READINESS))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = GlanceModifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "AI COACH",
                            style = TextStyle(
                                color = WidgetPalette.cp(WidgetPalette.Cyan),
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold
                            )
                        )
                        Spacer(modifier = GlanceModifier.width(6.dp))
                        Box(
                            modifier = GlanceModifier
                                .background(WidgetPalette.cp(WidgetPalette.BgPill))
                                .cornerRadius(6.dp)
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = ai.runBadgeLabel(),
                                style = TextStyle(
                                    color = WidgetPalette.cp(WidgetPalette.verdictColor(ai.runStatus)),
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            )
                        }
                        Spacer(modifier = GlanceModifier.width(5.dp))
                        Box(
                            modifier = GlanceModifier
                                .background(WidgetPalette.cp(WidgetPalette.BgPill))
                                .cornerRadius(6.dp)
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = ai.strengthBadgeLabel(),
                                style = TextStyle(
                                    color = WidgetPalette.cp(WidgetPalette.verdictColor(ai.strengthStatus)),
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            )
                        }
                    }
                    Spacer(modifier = GlanceModifier.height(4.dp))
                    Text(
                        text = ai.summary,
                        style = TextStyle(
                            color = WidgetPalette.cp(WidgetPalette.TextPrimary),
                            fontSize = 11.sp
                        ),
                        maxLines = 4
                    )
                }
            }
        }
    }

    @Composable
    private fun KpiTile(
        title: String,
        value: String,
        subtitle: String,
        accent: Color,
        onClick: Action,
        modifier: GlanceModifier
    ) {
        Column(
            modifier = modifier
                .background(WidgetPalette.cp(WidgetPalette.BgTile))
                .cornerRadius(14.dp)
                .clickable(onClick)
                .padding(horizontal = 8.dp, vertical = 7.dp)
        ) {
            Text(
                text = title,
                style = TextStyle(
                    color = WidgetPalette.cp(WidgetPalette.TextMuted),
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold
                ),
                maxLines = 1
            )
            Spacer(modifier = GlanceModifier.height(2.dp))
            Text(
                text = value,
                style = TextStyle(
                    color = WidgetPalette.cp(accent),
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold
                ),
                maxLines = 1
            )
            Spacer(modifier = GlanceModifier.height(2.dp))
            Text(
                text = subtitle,
                style = TextStyle(
                    color = WidgetPalette.cp(WidgetPalette.TextSecondary),
                    fontSize = 9.sp
                ),
                maxLines = 1
            )
        }
    }

    @Composable
    private fun LoadBarColumn(label: String, band: LoadBand, modifier: GlanceModifier) {
        val barColor = WidgetPalette.bandColor(band.status)
        Column(modifier = modifier) {
            Row(modifier = GlanceModifier.fillMaxWidth()) {
                Text(
                    text = label,
                    style = TextStyle(
                        color = WidgetPalette.cp(WidgetPalette.TextMuted),
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold
                    )
                )
                Spacer(modifier = GlanceModifier.defaultWeight())
                Text(
                    text = band.load.toString(),
                    style = TextStyle(
                        color = WidgetPalette.cp(barColor),
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold
                    )
                )
            }
            Spacer(modifier = GlanceModifier.height(3.dp))
            LinearProgressIndicator(
                progress = band.progressFraction(),
                modifier = GlanceModifier.fillMaxWidth().height(5.dp),
                color = WidgetPalette.cp(barColor),
                backgroundColor = WidgetPalette.cp(WidgetPalette.TrackBg)
            )
        }
    }
}

class GarminFullWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = GarminFullWidget()
}
