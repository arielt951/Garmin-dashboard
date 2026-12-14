package com.garmin.pixeldashboard.widget

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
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
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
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

class GarminFullWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val state = DashboardStore.getState(context)
        val snapshot = state.snapshot ?: DashboardSnapshot.samplePlaceholder()
        val isDemo = state.snapshot == null
        val c = WidgetCanvasDrawables.resolvedColors(context)

        // Pre-render crisp high-DPI Material You ring gauges & optimal load bar
        val rdyScore = snapshot.readiness.score
        val rdyRing = WidgetCanvasDrawables.renderRingBitmap(
            context = context,
            progressFraction = ((rdyScore ?: 0) / 100f).coerceIn(0f, 1f),
            ringColor = c.readinessColor(rdyScore),
            trackColor = c.trackBg,
            valueText = rdyScore?.toString() ?: "--",
            subText = "RDY",
            sizeDp = 54f,
            strokeDp = 5.5f
        )

        val vo2Val = snapshot.fitness.vo2Max
        val vo2Fraction = if (vo2Val != null) ((vo2Val.toFloat() - 25f) / 45f).coerceIn(0.15f, 1f) else 0f
        val vo2Ring = WidgetCanvasDrawables.renderRingBitmap(
            context = context,
            progressFraction = vo2Fraction,
            ringColor = c.violet,
            trackColor = c.trackBg,
            valueText = vo2Val?.toString() ?: "--",
            subText = "VO2 ${snapshot.fitness.vo2TrendSymbol()}",
            sizeDp = 54f,
            strokeDp = 5.5f
        )

        val bbVal = snapshot.sensors.bodyBattery
        val bbRing = WidgetCanvasDrawables.renderRingBitmap(
            context = context,
            progressFraction = ((bbVal ?: 0) / 100f).coerceIn(0f, 1f),
            ringColor = c.cyan,
            trackColor = c.trackBg,
            valueText = bbVal?.toString() ?: "--",
            subText = "BB",
            sizeDp = 54f,
            strokeDp = 5.5f
        )

        val loadBar = WidgetCanvasDrawables.renderOptimalLoadBarBitmap(
            context = context,
            acuteLoad = snapshot.trainingStatus.acuteLoad,
            optMin = snapshot.trainingStatus.optimalMin,
            optMax = snapshot.trainingStatus.optimalMax,
            markerColor = c.acwrColor(snapshot.trainingStatus.acwrStatus),
            optimalColor = c.emerald,
            highColor = c.amber,
            trackColor = c.trackBg,
            tileBgColor = c.bgTile
        )

        provideContent {
            FullDashboardWidgetContent(
                snapshot = snapshot,
                config = state.config,
                isDemo = isDemo,
                lastError = state.lastError,
                rdyRing = rdyRing,
                vo2Ring = vo2Ring,
                bbRing = bbRing,
                loadBar = loadBar
            )
        }
    }

    @Composable
    private fun FullDashboardWidgetContent(
        snapshot: DashboardSnapshot,
        config: DashboardConfig,
        isDemo: Boolean,
        lastError: String?,
        rdyRing: Bitmap,
        vo2Ring: Bitmap,
        bbRing: Bitmap,
        loadBar: Bitmap
    ) {
        val size = LocalSize.current
        val showLoadAndWorkouts = size.height >= 210.dp
        val showExtraWorkouts = size.height >= 265.dp

        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(WidgetPalette.BgCard)
                .cornerRadius(26.dp)
                .padding(13.dp)
        ) {
            // Top Bar: Status Pill + Weekly Split Pill + Sync Clock + Refresh
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = GlanceModifier
                        .defaultWeight()
                        .clickable(DeepLinks.openSection(DeepLinks.SECTION_LOAD)),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = GlanceModifier
                            .background(WidgetPalette.BgPill)
                            .cornerRadius(12.dp)
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = snapshot.trainingStatus.status.uppercase(),
                            style = TextStyle(
                                color = WidgetPalette.statusColor(snapshot.trainingStatus.status),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            maxLines = 1
                        )
                    }
                    Spacer(modifier = GlanceModifier.width(6.dp))
                    Box(
                        modifier = GlanceModifier
                            .background(WidgetPalette.BgPill)
                            .cornerRadius(12.dp)
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = "R ${snapshot.weekly.runsCount}/${config.weeklyRunsGoal} · S ${snapshot.weekly.strengthCount}/${config.weeklyStrengthGoal}",
                            style = TextStyle(
                                color = WidgetPalette.Cyan,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            maxLines = 1
                        )
                    }
                }

                Text(
                    text = if (isDemo) "Demo" else snapshot.shortSyncTime(),
                    style = TextStyle(
                        color = if (lastError != null && !isDemo) WidgetPalette.Amber else WidgetPalette.TextMuted,
                        fontSize = 10.sp
                    )
                )
                Spacer(modifier = GlanceModifier.width(6.dp))
                Box(
                    modifier = GlanceModifier
                        .size(28.dp)
                        .background(WidgetPalette.BgTile)
                        .cornerRadius(14.dp)
                        .clickable(actionRunCallback<RefreshActionCallback>()),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        provider = ImageProvider(R.drawable.ic_refresh),
                        contentDescription = "Refresh Garmin stats",
                        modifier = GlanceModifier.size(15.dp)
                    )
                }
            }

            Spacer(modifier = GlanceModifier.height(9.dp))

            // Hero 3-Ring Row (Material You Expressive)
            Row(modifier = GlanceModifier.fillMaxWidth()) {
                RingKpiTile(
                    bitmap = rdyRing,
                    contentDesc = "Readiness",
                    subtitle = snapshot.readiness.recoveryHours?.let { "${it.toInt()}h recov" }
                        ?: snapshot.readiness.level,
                    onClick = DeepLinks.openSection(DeepLinks.SECTION_READINESS),
                    modifier = GlanceModifier.defaultWeight()
                )
                Spacer(modifier = GlanceModifier.width(8.dp))
                RingKpiTile(
                    bitmap = vo2Ring,
                    contentDesc = "VO2 Max",
                    subtitle = snapshot.fitness.ltPaceDisplay?.let { "LT ${it.replace(" /km", "")}" }
                        ?: "End ${snapshot.fitness.enduranceScore ?: "--"}",
                    onClick = DeepLinks.openSection(DeepLinks.SECTION_VO2MAX),
                    modifier = GlanceModifier.defaultWeight()
                )
                Spacer(modifier = GlanceModifier.width(8.dp))
                RingKpiTile(
                    bitmap = bbRing,
                    contentDesc = "Body Battery",
                    subtitle = "RHR ${snapshot.sensors.restingHr ?: "--"}",
                    onClick = DeepLinks.openSection(DeepLinks.SECTION_SENSORS),
                    modifier = GlanceModifier.defaultWeight()
                )
            }

            if (showLoadAndWorkouts) {
                Spacer(modifier = GlanceModifier.height(8.dp))

                // Optimal Load Range Bar + Direct Garmin Connect Workout Rows
                Column(
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .background(WidgetPalette.BgTile)
                        .cornerRadius(18.dp)
                        .padding(horizontal = 11.dp, vertical = 9.dp)
                ) {
                    Row(
                        modifier = GlanceModifier
                            .fillMaxWidth()
                            .clickable(DeepLinks.openSection(DeepLinks.SECTION_LOAD)),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Acute ${snapshot.trainingStatus.acuteLoad ?: "--"}",
                            style = TextStyle(
                                color = WidgetPalette.TextPrimary,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                        )
                        Spacer(modifier = GlanceModifier.defaultWeight())
                        Text(
                            text = "Opt ${snapshot.trainingStatus.optimalMin ?: "--"}–${snapshot.trainingStatus.optimalMax ?: "--"} · ACWR ${snapshot.trainingStatus.loadRatio ?: "--"}",
                            style = TextStyle(
                                color = WidgetPalette.acwrColor(snapshot.trainingStatus.acwrStatus),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            maxLines = 1
                        )
                    }
                    Spacer(modifier = GlanceModifier.height(4.dp))
                    Image(
                        provider = ImageProvider(loadBar),
                        contentDescription = "Optimal acute load gauge",
                        contentScale = ContentScale.FillBounds,
                        modifier = GlanceModifier
                            .fillMaxWidth()
                            .height(15.dp)
                            .clickable(DeepLinks.openSection(DeepLinks.SECTION_LOAD))
                    )

                    if (showExtraWorkouts) {
                        val run = snapshot.lastRun ?: snapshot.latestActivity
                        val lift = snapshot.lastStrength
                        if (run != null) {
                            Spacer(modifier = GlanceModifier.height(7.dp))
                            Row(
                                modifier = GlanceModifier
                                    .fillMaxWidth()
                                    .clickable(DeepLinks.openGarminActivity(run.id, DeepLinks.SECTION_RUN)),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "RUN · ${run.summaryLine()}",
                                    modifier = GlanceModifier.defaultWeight(),
                                    style = TextStyle(
                                        color = WidgetPalette.TextPrimary,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Medium
                                    ),
                                    maxLines = 1
                                )
                                Text(
                                    text = "Garmin ↗",
                                    style = TextStyle(
                                        color = WidgetPalette.Cyan,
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
                                    text = "LIFT · ${lift.summaryLine}",
                                    modifier = GlanceModifier.defaultWeight(),
                                    style = TextStyle(
                                        color = WidgetPalette.Amber,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Medium
                                    ),
                                    maxLines = 1
                                )
                                Text(
                                    text = "Garmin ↗",
                                    style = TextStyle(
                                        color = WidgetPalette.Amber,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                )
                            }
                        }
                    }
                }
            }

            // Highlighted AI Coach Footer Card (fills bottom space cleanly!)
            snapshot.aiSummary?.takeIf { it.summary.isNotBlank() }?.let { ai ->
                Spacer(modifier = GlanceModifier.height(8.dp))
                Column(
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .defaultWeight()
                        .background(WidgetPalette.BgAi)
                        .cornerRadius(18.dp)
                        .clickable(DeepLinks.openSection(DeepLinks.SECTION_READINESS))
                        .padding(horizontal = 11.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = GlanceModifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "✦ AI COACH",
                            style = TextStyle(
                                color = WidgetPalette.Cyan,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold
                            )
                        )
                        Spacer(modifier = GlanceModifier.width(6.dp))
                        Box(
                            modifier = GlanceModifier
                                .background(WidgetPalette.BgTile)
                                .cornerRadius(8.dp)
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = ai.runBadgeLabel(),
                                style = TextStyle(
                                    color = WidgetPalette.verdictColor(ai.runStatus),
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            )
                        }
                        Spacer(modifier = GlanceModifier.width(5.dp))
                        Box(
                            modifier = GlanceModifier
                                .background(WidgetPalette.BgTile)
                                .cornerRadius(8.dp)
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = ai.strengthBadgeLabel(),
                                style = TextStyle(
                                    color = WidgetPalette.verdictColor(ai.strengthStatus),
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
                            color = WidgetPalette.TextPrimary,
                            fontSize = 11.sp
                        ),
                        maxLines = 4
                    )
                }
            }
        }
    }

    @Composable
    private fun RingKpiTile(
        bitmap: Bitmap,
        contentDesc: String,
        subtitle: String,
        onClick: Action,
        modifier: GlanceModifier
    ) {
        Column(
            modifier = modifier
                .background(WidgetPalette.BgTile)
                .cornerRadius(20.dp)
                .clickable(onClick)
                .padding(horizontal = 6.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Image(
                provider = ImageProvider(bitmap),
                contentDescription = contentDesc,
                modifier = GlanceModifier.size(54.dp)
            )
            Spacer(modifier = GlanceModifier.height(4.dp))
            Text(
                text = subtitle,
                style = TextStyle(
                    color = WidgetPalette.TextSecondary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium
                ),
                maxLines = 1
            )
        }
    }
}

class GarminFullWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = GarminFullWidget()
}
