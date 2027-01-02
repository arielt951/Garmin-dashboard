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
import com.garmin.pixeldashboard.data.MetricCatalog
import com.garmin.pixeldashboard.data.MetricReading

class GarminCompactWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val state = DashboardStore.getState(context)
        val snapshot = state.snapshot ?: DashboardSnapshot.samplePlaceholder()
        val config = state.config
        val isDemo = state.snapshot == null
        val c = WidgetCanvasDrawables.resolvedColors(context)

        val selectedIds = config.widgetMetrics
            .filter { MetricCatalog.byId(it) != null }
            .distinct()
            .ifEmpty { MetricCatalog.DEFAULT_WIDGET_METRICS }

        val readings = selectedIds.map { MetricCatalog.read(it, snapshot) }
        val heroReading = readings.first()
        val pillReadings = readings.drop(1).take(4)

        val heroRing = WidgetCanvasDrawables.renderRingBitmap(
            context = context,
            progressFraction = (heroReading.progress ?: 0.7f).coerceIn(0f, 1f),
            ringColor = MetricCatalog.resolveAccent(heroReading.accentKey, c),
            trackColor = c.trackBg,
            valueText = heroReading.compactValue,
            subText = "",
            sizeDp = 40f,
            strokeDp = 4.2f
        )

        provideContent {
            CompactWidgetContent(
                snapshot = snapshot,
                config = config,
                isDemo = isDemo,
                heroReading = heroReading,
                pillReadings = pillReadings,
                heroRing = heroRing
            )
        }
    }

    @Composable
    private fun CompactWidgetContent(
        snapshot: DashboardSnapshot,
        config: DashboardConfig,
        isDemo: Boolean,
        heroReading: MetricReading,
        pillReadings: List<MetricReading>,
        heroRing: Bitmap
    ) {
        val size = LocalSize.current
        val ai = snapshot.aiSummary

        Box(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(WidgetPalette.BgCard)
                .cornerRadius(22.dp)
                .padding(horizontal = 11.dp, vertical = 8.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            if (size.width < 220.dp) {
                // Narrow 2x1 pill: hero ring + next 2 selected metrics
                val narrowMetrics = pillReadings.take(2)
                Row(
                    modifier = GlanceModifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Image(
                        provider = ImageProvider(heroRing),
                        contentDescription = heroReading.def.title,
                        modifier = GlanceModifier
                            .size(38.dp)
                            .clickable(DeepLinks.openSection("metric:${heroReading.def.id}"))
                    )
                    Spacer(modifier = GlanceModifier.width(8.dp))
                    Column(
                        modifier = GlanceModifier
                            .defaultWeight()
                            .clickable(DeepLinks.openSection("metric:${heroReading.def.id}"))
                    ) {
                        Text(
                            text = "${heroReading.def.shortLabel} · ${ai?.runBadgeLabel() ?: snapshot.trainingStatus.status.uppercase()}",
                            style = TextStyle(
                                color = WidgetPalette.resolveAccent(heroReading.accentKey),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            maxLines = 1
                        )
                        if (narrowMetrics.isNotEmpty()) {
                            Spacer(modifier = GlanceModifier.height(2.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                narrowMetrics.forEachIndexed { idx, reading ->
                                    if (idx > 0) Spacer(modifier = GlanceModifier.width(6.dp))
                                    Text(
                                        text = "${reading.def.shortLabel} ${reading.compactValue}",
                                        style = TextStyle(
                                            color = WidgetPalette.resolveAccent(reading.accentKey),
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Medium
                                        ),
                                        maxLines = 1,
                                        modifier = GlanceModifier.clickable(
                                            DeepLinks.openSection("metric:${reading.def.id}")
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                // Wide 4x1 / 4x2 strip: hero ring + next 3-4 selected metrics as colored pills
                val shownPills = if (size.width >= 300.dp) pillReadings.take(4) else pillReadings.take(3)
                Column(
                    modifier = GlanceModifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = GlanceModifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Image(
                            provider = ImageProvider(heroRing),
                            contentDescription = heroReading.def.title,
                            modifier = GlanceModifier
                                .size(42.dp)
                                .clickable(DeepLinks.openSection("metric:${heroReading.def.id}"))
                        )
                        Spacer(modifier = GlanceModifier.width(9.dp))
                        Column(modifier = GlanceModifier.defaultWeight()) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = heroReading.def.shortLabel,
                                    style = TextStyle(
                                        color = WidgetPalette.resolveAccent(heroReading.accentKey),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    modifier = GlanceModifier.clickable(
                                        DeepLinks.openSection("metric:${heroReading.def.id}")
                                    )
                                )
                                Text(
                                    text = " · ",
                                    style = TextStyle(color = WidgetPalette.TextMuted, fontSize = 10.sp)
                                )
                                if (ai != null) {
                                    Text(
                                        text = ai.runBadgeLabel(),
                                        style = TextStyle(
                                            color = WidgetPalette.verdictColor(ai.runStatus),
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        maxLines = 1,
                                        modifier = GlanceModifier.clickable(
                                            DeepLinks.openSection(DeepLinks.SECTION_READINESS)
                                        )
                                    )
                                    Text(
                                        text = " · ",
                                        style = TextStyle(color = WidgetPalette.TextMuted, fontSize = 10.sp)
                                    )
                                    Text(
                                        text = ai.strengthBadgeLabel(),
                                        style = TextStyle(
                                            color = WidgetPalette.verdictColor(ai.strengthStatus),
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        maxLines = 1,
                                        modifier = GlanceModifier.clickable(
                                            DeepLinks.openSection(DeepLinks.SECTION_STRENGTH)
                                        )
                                    )
                                } else {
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
                            }
                            if (shownPills.isNotEmpty()) {
                                Spacer(modifier = GlanceModifier.height(3.dp))
                                Row(
                                    modifier = GlanceModifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    shownPills.forEachIndexed { idx, reading ->
                                        if (idx > 0) Spacer(modifier = GlanceModifier.width(4.dp))
                                        Box(
                                            modifier = GlanceModifier
                                                .background(WidgetPalette.BgTile)
                                                .cornerRadius(9.dp)
                                                .clickable(DeepLinks.openSection("metric:${reading.def.id}"))
                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                        ) {
                                            Text(
                                                text = "${reading.def.shortLabel} ${reading.compactValue}",
                                                style = TextStyle(
                                                    color = WidgetPalette.resolveAccent(reading.accentKey),
                                                    fontSize = 9.sp,
                                                    fontWeight = FontWeight.Bold
                                                ),
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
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

                    if (size.height >= 100.dp && config.widgetShowAiBrief && ai != null && ai.summary.isNotBlank()) {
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
