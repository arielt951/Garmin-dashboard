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

    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val state = DashboardStore.getState(context)
        val snapshot = state.snapshot ?: DashboardSnapshot.samplePlaceholder()
        val isDemo = state.snapshot == null
        val c = WidgetCanvasDrawables.resolvedColors(context)

        val rdyScore = snapshot.readiness.score
        val rdyRing = WidgetCanvasDrawables.renderRingBitmap(
            context = context,
            progressFraction = ((rdyScore ?: 0) / 100f).coerceIn(0f, 1f),
            ringColor = c.readinessColor(rdyScore),
            trackColor = c.trackBg,
            valueText = rdyScore?.toString() ?: "--",
            subText = "",
            sizeDp = 40f,
            strokeDp = 4.2f
        )

        provideContent {
            CompactWidgetContent(
                snapshot = snapshot,
                config = state.config,
                isDemo = isDemo,
                rdyRing = rdyRing
            )
        }
    }

    @Composable
    private fun CompactWidgetContent(
        snapshot: DashboardSnapshot,
        config: DashboardConfig,
        isDemo: Boolean,
        rdyRing: Bitmap
    ) {
        val size = LocalSize.current
        val ai = snapshot.aiSummary

        Box(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(WidgetPalette.BgCard)
                .cornerRadius(22.dp)
                .padding(horizontal = 12.dp, vertical = 9.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            if (size.width < 220.dp) {
                // Narrow Lock Screen 2x1 pill
                Row(
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .clickable(DeepLinks.openSection(DeepLinks.SECTION_READINESS)),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Image(
                        provider = ImageProvider(rdyRing),
                        contentDescription = "Readiness",
                        modifier = GlanceModifier.size(38.dp)
                    )
                    Spacer(modifier = GlanceModifier.width(8.dp))
                    Column(modifier = GlanceModifier.defaultWeight()) {
                        Text(
                            text = ai?.runBadgeLabel() ?: snapshot.trainingStatus.status,
                            style = TextStyle(
                                color = if (ai != null) WidgetPalette.verdictColor(ai.runStatus)
                                else WidgetPalette.statusColor(snapshot.trainingStatus.status),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            maxLines = 1
                        )
                        Text(
                            text = "BB ${snapshot.sensors.bodyBattery ?: "--"} · VO2 ${snapshot.fitness.vo2WithTrend()}",
                            style = TextStyle(
                                color = WidgetPalette.TextSecondary,
                                fontSize = 10.sp
                            ),
                            maxLines = 1
                        )
                    }
                }
            } else {
                // Wide 4x1 / 4x2 Lock & Home Strip with Material You Ring
                Column(
                    modifier = GlanceModifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = GlanceModifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Image(
                            provider = ImageProvider(rdyRing),
                            contentDescription = "Readiness score",
                            modifier = GlanceModifier
                                .size(42.dp)
                                .clickable(DeepLinks.openSection(DeepLinks.SECTION_READINESS))
                        )
                        Spacer(modifier = GlanceModifier.width(10.dp))
                        Column(
                            modifier = GlanceModifier
                                .defaultWeight()
                                .clickable(DeepLinks.openSection(DeepLinks.SECTION_READINESS))
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (ai != null) {
                                    Text(
                                        text = ai.runBadgeLabel(),
                                        style = TextStyle(
                                            color = WidgetPalette.verdictColor(ai.runStatus),
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    )
                                    Text(
                                        text = " · ",
                                        style = TextStyle(color = WidgetPalette.TextMuted, fontSize = 11.sp)
                                    )
                                    Text(
                                        text = ai.strengthBadgeLabel(),
                                        style = TextStyle(
                                            color = WidgetPalette.verdictColor(ai.strengthStatus),
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    )
                                } else {
                                    Text(
                                        text = snapshot.trainingStatus.status.uppercase(),
                                        style = TextStyle(
                                            color = WidgetPalette.statusColor(snapshot.trainingStatus.status),
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    )
                                }
                            }
                            Spacer(modifier = GlanceModifier.height(2.dp))
                            Text(
                                text = "VO2 ${snapshot.fitness.vo2WithTrend()} · BB ${snapshot.sensors.bodyBattery ?: "--"} · ${snapshot.readiness.recoveryHours?.let { "${it.toInt()}h" } ?: "--"} recov · R${snapshot.weekly.runsCount}/${config.weeklyRunsGoal}",
                                style = TextStyle(
                                    color = WidgetPalette.TextSecondary,
                                    fontSize = 10.sp
                                ),
                                maxLines = 1
                            )
                        }

                        Spacer(modifier = GlanceModifier.width(6.dp))
                        Box(
                            modifier = GlanceModifier
                                .size(30.dp)
                                .background(WidgetPalette.BgTile)
                                .cornerRadius(15.dp)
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

                    if (size.height >= 100.dp && ai != null && ai.summary.isNotBlank()) {
                        Spacer(modifier = GlanceModifier.height(6.dp))
                        Row(
                            modifier = GlanceModifier
                                .fillMaxWidth()
                                .clickable(DeepLinks.openSection(DeepLinks.SECTION_READINESS)),
                            verticalAlignment = Alignment.Bottom
                        ) {
                            Text(
                                text = ai.summary,
                                modifier = GlanceModifier.defaultWeight(),
                                style = TextStyle(
                                    color = WidgetPalette.TextPrimary,
                                    fontSize = 10.sp
                                ),
                                maxLines = 2
                            )
                            Spacer(modifier = GlanceModifier.width(6.dp))
                            Text(
                                text = if (isDemo) "Demo" else snapshot.shortSyncTime(),
                                style = TextStyle(
                                    color = WidgetPalette.TextMuted,
                                    fontSize = 9.sp
                                )
                            )
                        }
                    }
                }
            }
        }
    }
}

class GarminCompactWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = GarminCompactWidget()
}
