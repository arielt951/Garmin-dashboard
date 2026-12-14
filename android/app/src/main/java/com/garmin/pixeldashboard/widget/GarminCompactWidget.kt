package com.garmin.pixeldashboard.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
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

class GarminCompactWidget : GlanceAppWidget() {

    companion object {
        private val COMPACT = DpSize(140.dp, 56.dp)
        private val WIDE_STRIP = DpSize(270.dp, 64.dp)
        private val TALL_COMPACT = DpSize(270.dp, 120.dp)
    }

    override val sizeMode: SizeMode = SizeMode.Responsive(
        setOf(COMPACT, WIDE_STRIP, TALL_COMPACT)
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val state = DashboardStore.getState(context)
        val snapshot = state.snapshot ?: DashboardSnapshot.samplePlaceholder()
        val isDemo = state.snapshot == null

        provideContent {
            CompactWidgetContent(
                snapshot = snapshot,
                config = state.config,
                isDemo = isDemo
            )
        }
    }

    @Composable
    private fun CompactWidgetContent(
        snapshot: DashboardSnapshot,
        config: DashboardConfig,
        isDemo: Boolean
    ) {
        val size = LocalSize.current
        val readinessColor = WidgetPalette.readinessColor(snapshot.readiness.score)
        val statusColor = WidgetPalette.statusColor(snapshot.trainingStatus.status)

        Box(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(WidgetPalette.cp(WidgetPalette.BgCard))
                .cornerRadius(20.dp)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            if (size.width < 220.dp) {
                Column(modifier = GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        modifier = GlanceModifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "RDY ${snapshot.readiness.score ?: "--"}",
                            modifier = GlanceModifier.clickable(DeepLinks.openSection(DeepLinks.SECTION_READINESS)),
                            style = TextStyle(
                                color = WidgetPalette.cp(readinessColor),
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                        )
                        Spacer(modifier = GlanceModifier.defaultWeight())
                        Text(
                            text = "BB ${snapshot.sensors.bodyBattery ?: "--"}",
                            modifier = GlanceModifier.clickable(DeepLinks.openSection(DeepLinks.SECTION_SENSORS)),
                            style = TextStyle(
                                color = WidgetPalette.cp(WidgetPalette.Cyan),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium
                            )
                        )
                    }
                    Spacer(modifier = GlanceModifier.height(3.dp))
                    Row(
                        modifier = GlanceModifier
                            .fillMaxWidth()
                            .clickable(DeepLinks.openSection(DeepLinks.SECTION_LOAD)),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = snapshot.trainingStatus.status,
                            style = TextStyle(
                                color = WidgetPalette.cp(statusColor),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            maxLines = 1
                        )
                        Spacer(modifier = GlanceModifier.defaultWeight())
                        Text(
                            text = "R${snapshot.weekly.runsCount}/${config.weeklyRunsGoal} S${snapshot.weekly.strengthCount}/${config.weeklyStrengthGoal}",
                            style = TextStyle(
                                color = WidgetPalette.cp(WidgetPalette.TextSecondary),
                                fontSize = 10.sp
                            ),
                            maxLines = 1
                        )
                    }
                }
            } else {
                Column(modifier = GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        modifier = GlanceModifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CompactMetric(
                            label = "RDY",
                            value = snapshot.readiness.score?.toString() ?: "--",
                            accent = readinessColor,
                            onClick = DeepLinks.openSection(DeepLinks.SECTION_READINESS),
                            modifier = GlanceModifier.defaultWeight()
                        )
                        CompactMetric(
                            label = "RECOV",
                            value = snapshot.readiness.recoveryHours?.let { "${it.toInt()}h" } ?: "--",
                            accent = WidgetPalette.Amber,
                            onClick = DeepLinks.openSection(DeepLinks.SECTION_READINESS),
                            modifier = GlanceModifier.defaultWeight()
                        )
                        CompactMetric(
                            label = "VO2",
                            value = snapshot.fitness.vo2WithTrend(),
                            accent = WidgetPalette.Violet,
                            onClick = DeepLinks.openSection(DeepLinks.SECTION_VO2MAX),
                            modifier = GlanceModifier.defaultWeight()
                        )
                        CompactMetric(
                            label = "BB",
                            value = snapshot.sensors.bodyBattery?.toString() ?: "--",
                            accent = WidgetPalette.Cyan,
                            onClick = DeepLinks.openSection(DeepLinks.SECTION_SENSORS),
                            modifier = GlanceModifier.defaultWeight()
                        )
                        CompactMetric(
                            label = "RHR",
                            value = snapshot.sensors.restingHr?.toString() ?: "--",
                            accent = WidgetPalette.Coral,
                            onClick = DeepLinks.openSection(DeepLinks.SECTION_SENSORS),
                            modifier = GlanceModifier.defaultWeight()
                        )
                        Box(
                            modifier = GlanceModifier
                                .size(28.dp)
                                .background(WidgetPalette.cp(WidgetPalette.BgTile))
                                .cornerRadius(14.dp)
                                .clickable(actionRunCallback<RefreshActionCallback>()),
                            contentAlignment = Alignment.Center
                        ) {
                            Image(
                                provider = ImageProvider(R.drawable.ic_refresh),
                                contentDescription = "Refresh Garmin stats",
                                modifier = GlanceModifier.size(16.dp)
                            )
                        }
                    }

                    if (size.height >= 100.dp) {
                        Spacer(modifier = GlanceModifier.height(6.dp))
                        val ai = snapshot.aiSummary
                        if (ai != null && ai.summary.isNotBlank()) {
                            Column(
                                modifier = GlanceModifier
                                    .fillMaxWidth()
                                    .clickable(DeepLinks.openSection(DeepLinks.SECTION_READINESS))
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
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
                                    Spacer(modifier = GlanceModifier.defaultWeight())
                                    Text(
                                        text = if (isDemo) "Demo" else snapshot.shortSyncTime(),
                                        style = TextStyle(
                                            color = WidgetPalette.cp(WidgetPalette.TextMuted),
                                            fontSize = 9.sp
                                        )
                                    )
                                }
                                Spacer(modifier = GlanceModifier.height(3.dp))
                                Text(
                                    text = ai.summary,
                                    style = TextStyle(
                                        color = WidgetPalette.cp(WidgetPalette.TextSecondary),
                                        fontSize = 9.sp
                                    ),
                                    maxLines = 2
                                )
                            }
                        } else {
                            Row(
                                modifier = GlanceModifier
                                    .fillMaxWidth()
                                    .clickable(DeepLinks.openSection(DeepLinks.SECTION_LOAD)),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = GlanceModifier
                                        .background(WidgetPalette.cp(WidgetPalette.BgPill))
                                        .cornerRadius(8.dp)
                                        .padding(horizontal = 8.dp, vertical = 3.dp)
                                ) {
                                    Text(
                                        text = snapshot.trainingStatus.status.uppercase(),
                                        style = TextStyle(
                                            color = WidgetPalette.cp(statusColor),
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    )
                                }
                                Spacer(modifier = GlanceModifier.width(6.dp))
                                Text(
                                    text = "R ${snapshot.weekly.runsCount}/${config.weeklyRunsGoal} · S ${snapshot.weekly.strengthCount}/${config.weeklyStrengthGoal} · ACWR ${snapshot.trainingStatus.loadRatio ?: "--"}",
                                    style = TextStyle(
                                        color = WidgetPalette.cp(WidgetPalette.TextSecondary),
                                        fontSize = 10.sp
                                    ),
                                    maxLines = 1
                                )
                                Spacer(modifier = GlanceModifier.defaultWeight())
                                Text(
                                    text = if (isDemo) "Demo" else snapshot.shortSyncTime(),
                                    style = TextStyle(
                                        color = WidgetPalette.cp(WidgetPalette.TextMuted),
                                        fontSize = 10.sp
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun CompactMetric(
        label: String,
        value: String,
        accent: androidx.compose.ui.graphics.Color,
        onClick: Action,
        modifier: GlanceModifier
    ) {
        Column(
            modifier = modifier.clickable(onClick),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                style = TextStyle(
                    color = WidgetPalette.cp(accent),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                ),
                maxLines = 1
            )
            Text(
                text = label,
                style = TextStyle(
                    color = WidgetPalette.cp(WidgetPalette.TextMuted),
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Medium
                ),
                maxLines = 1
            )
        }
    }
}

class GarminCompactWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = GarminCompactWidget()
}
