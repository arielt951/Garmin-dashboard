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
import com.garmin.pixeldashboard.data.MetricCatalog
import com.garmin.pixeldashboard.data.MetricReading

class GarminFullWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Exact

    private data class RenderedRing(
        val reading: MetricReading,
        val bitmap: Bitmap
    )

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
        val ringReadings = readings.take(3)
        val extraReadings = readings.drop(3).take(6)

        val heroCompactRing = readings.first().let { hero ->
            WidgetCanvasDrawables.renderRingBitmap(
                context = context,
                progressFraction = (hero.progress ?: 0.7f).coerceIn(0f, 1f),
                ringColor = MetricCatalog.resolveAccent(hero.accentKey, c),
                trackColor = c.trackBg,
                valueText = hero.compactValue,
                subText = "",
                sizeDp = 40f,
                strokeDp = 4.2f
            )
        }

        val topRings = ringReadings.map { reading ->
            RenderedRing(
                reading = reading,
                bitmap = WidgetCanvasDrawables.renderRingBitmap(
                    context = context,
                    progressFraction = (reading.progress ?: 0.7f).coerceIn(0f, 1f),
                    ringColor = MetricCatalog.resolveAccent(reading.accentKey, c),
                    trackColor = c.trackBg,
                    valueText = reading.compactValue,
                    subText = reading.def.shortLabel,
                    sizeDp = 52f,
                    strokeDp = 5.2f
                )
            )
        }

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
                config = config,
                isDemo = isDemo,
                lastError = state.lastError,
                heroCompactRing = heroCompactRing,
                topRings = topRings,
                extraReadings = extraReadings,
                loadBar = loadBar
            )
        }
    }

    private fun resolvePreset(preset: String, widthDp: Float, heightDp: Float): String {
        if (preset in setOf("compact_2x1", "strip_4x1", "medium_4x2", "large_4x3")) {
            return preset
        }
        return when {
            heightDp < 95f && widthDp < 220f -> "compact_2x1"
            heightDp < 120f -> "strip_4x1"
            heightDp < 225f -> "medium_4x2"
            else -> "large_4x3"
        }
    }

    @Composable
    private fun FullDashboardWidgetContent(
        snapshot: DashboardSnapshot,
        config: DashboardConfig,
        isDemo: Boolean,
        lastError: String?,
        heroCompactRing: Bitmap,
        topRings: List<RenderedRing>,
        extraReadings: List<MetricReading>,
        loadBar: Bitmap
    ) {
        val size = LocalSize.current
        val activePreset = resolvePreset(
            preset = config.widgetSizePreset,
            widthDp = size.width.value,
            heightDp = size.height.value
        )

        when (activePreset) {
            "compact_2x1" -> CompactTwoByOneContent(
                snapshot = snapshot,
                heroCompactRing = heroCompactRing,
                topReadings = topRings.map { it.reading },
                extraReadings = extraReadings
            )

            "strip_4x1" -> StripFourByOneContent(
                snapshot = snapshot,
                config = config,
                isDemo = isDemo,
                heroCompactRing = heroCompactRing,
                topReadings = topRings.map { it.reading },
                extraReadings = extraReadings
            )

            else -> FullCardContent(
                snapshot = snapshot,
                config = config,
                isDemo = isDemo,
                lastError = lastError,
                topRings = topRings,
                extraReadings = extraReadings,
                loadBar = loadBar,
                isLargePreset = activePreset == "large_4x3",
                heightDp = size.height.value
            )
        }
    }

    @Composable
    private fun CompactTwoByOneContent(
        snapshot: DashboardSnapshot,
        heroCompactRing: Bitmap,
        topReadings: List<MetricReading>,
        extraReadings: List<MetricReading>
    ) {
        val hero = topReadings.firstOrNull() ?: return
        val secondary = (topReadings.drop(1) + extraReadings).take(2)
        Box(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(WidgetPalette.BgCard)
                .cornerRadius(22.dp)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Image(
                    provider = ImageProvider(heroCompactRing),
                    contentDescription = hero.def.title,
                    modifier = GlanceModifier
                        .size(38.dp)
                        .clickable(DeepLinks.openSection("metric:${hero.def.id}"))
                )
                Spacer(modifier = GlanceModifier.width(8.dp))
                Column(
                    modifier = GlanceModifier
                        .defaultWeight()
                        .clickable(DeepLinks.openSection("metric:${hero.def.id}"))
                ) {
                    Text(
                        text = hero.def.shortLabel + " · " + snapshot.trainingStatus.status.uppercase(),
                        style = TextStyle(
                            color = WidgetPalette.resolveAccent(hero.accentKey),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        maxLines = 1
                    )
                    if (secondary.isNotEmpty()) {
                        Spacer(modifier = GlanceModifier.height(2.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            secondary.forEachIndexed { idx, r ->
                                if (idx > 0) Spacer(modifier = GlanceModifier.width(6.dp))
                                Text(
                                    text = "${r.def.shortLabel} ${r.compactValue}",
                                    style = TextStyle(
                                        color = WidgetPalette.resolveAccent(r.accentKey),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Medium
                                    ),
                                    maxLines = 1,
                                    modifier = GlanceModifier.clickable(
                                        DeepLinks.openSection("metric:${r.def.id}")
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
    private fun StripFourByOneContent(
        snapshot: DashboardSnapshot,
        config: DashboardConfig,
        isDemo: Boolean,
        heroCompactRing: Bitmap,
        topReadings: List<MetricReading>,
        extraReadings: List<MetricReading>
    ) {
        val hero = topReadings.firstOrNull() ?: return
        val stripMetrics = (topReadings.drop(1) + extraReadings).take(4)
        val ai = snapshot.aiSummary

        Box(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(WidgetPalette.BgCard)
                .cornerRadius(22.dp)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Image(
                    provider = ImageProvider(heroCompactRing),
                    contentDescription = hero.def.title,
                    modifier = GlanceModifier
                        .size(40.dp)
                        .clickable(DeepLinks.openSection("metric:${hero.def.id}"))
                )
                Spacer(modifier = GlanceModifier.width(9.dp))
                Column(modifier = GlanceModifier.defaultWeight()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = if (ai != null) ai.runBadgeLabel() else snapshot.trainingStatus.status.uppercase(),
                            style = TextStyle(
                                color = if (ai != null) WidgetPalette.verdictColor(ai.runStatus)
                                else WidgetPalette.statusColor(snapshot.trainingStatus.status),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            maxLines = 1,
                            modifier = GlanceModifier.clickable(DeepLinks.openSection(DeepLinks.SECTION_READINESS))
                        )
                        if (ai != null) {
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
                                modifier = GlanceModifier.clickable(DeepLinks.openSection(DeepLinks.SECTION_STRENGTH))
                            )
                        }
                        Spacer(modifier = GlanceModifier.defaultWeight())
                        Text(
                            text = if (isDemo) "Demo" else snapshot.shortSyncTime(),
                            style = TextStyle(color = WidgetPalette.TextMuted, fontSize = 9.sp),
                            maxLines = 1
                        )
                    }
                    Spacer(modifier = GlanceModifier.height(3.dp))
                    Row(
                        modifier = GlanceModifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        stripMetrics.forEachIndexed { idx, r ->
                            if (idx > 0) Spacer(modifier = GlanceModifier.width(4.dp))
                            Box(
                                modifier = GlanceModifier
                                    .background(WidgetPalette.BgTile)
                                    .cornerRadius(9.dp)
                                    .clickable(DeepLinks.openSection("metric:${r.def.id}"))
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = "${r.def.shortLabel} ${r.compactValue}",
                                    style = TextStyle(
                                        color = WidgetPalette.resolveAccent(r.accentKey),
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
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
        }
    }

    @Composable
    private fun FullCardContent(
        snapshot: DashboardSnapshot,
        config: DashboardConfig,
        isDemo: Boolean,
        lastError: String?,
        topRings: List<RenderedRing>,
        extraReadings: List<MetricReading>,
        loadBar: Bitmap,
        isLargePreset: Boolean,
        heightDp: Float
    ) {
        val showExtraGrid = config.widgetShowExtraMetrics && extraReadings.isNotEmpty() &&
            (isLargePreset || heightDp >= 185f)
        val extraRows = if (showExtraGrid) {
            (if (isLargePreset) extraReadings.take(6) else extraReadings.take(3)).chunked(3)
        } else emptyList()

        val canFitLoadCard = (config.widgetShowLoadBar || config.widgetShowRecentSessions) &&
            (isLargePreset || heightDp >= 175f)
        val showLoadBarSection = config.widgetShowLoadBar && canFitLoadCard
        val showSessionsSection = config.widgetShowRecentSessions &&
            (isLargePreset || heightDp >= 245f)

        val showAiSection = config.widgetShowAiBrief &&
            snapshot.aiSummary?.summary?.isNotBlank() == true &&
            (isLargePreset || heightDp >= 165f)

        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(WidgetPalette.BgCard)
                .cornerRadius(26.dp)
                .padding(12.dp)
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

            Spacer(modifier = GlanceModifier.height(8.dp))

            // Top Modular Ring Row (first 3 selected metrics)
            Row(modifier = GlanceModifier.fillMaxWidth()) {
                topRings.forEachIndexed { idx, rendered ->
                    if (idx > 0) Spacer(modifier = GlanceModifier.width(7.dp))
                    RingKpiTile(
                        bitmap = rendered.bitmap,
                        contentDesc = rendered.reading.def.title,
                        subtitle = rendered.reading.subtitle,
                        onClick = DeepLinks.openSection("metric:${rendered.reading.def.id}"),
                        modifier = GlanceModifier.defaultWeight()
                    )
                }
            }

            // Extra Selected Metrics Grid (4th–9th, 3 columns)
            if (extraRows.isNotEmpty()) {
                extraRows.forEach { rowItems ->
                    Spacer(modifier = GlanceModifier.height(6.dp))
                    Row(modifier = GlanceModifier.fillMaxWidth()) {
                        rowItems.forEachIndexed { idx, reading ->
                            if (idx > 0) Spacer(modifier = GlanceModifier.width(6.dp))
                            MiniMetricTile(
                                reading = reading,
                                modifier = GlanceModifier.defaultWeight()
                            )
                        }
                        repeat(3 - rowItems.size) {
                            Spacer(modifier = GlanceModifier.width(6.dp))
                            Spacer(modifier = GlanceModifier.defaultWeight())
                        }
                    }
                }
            }

            // Optional Optimal Load Bar + Recent Sessions Card
            if (showLoadBarSection || showSessionsSection) {
                val run = snapshot.lastRun ?: snapshot.latestActivity
                val lift = snapshot.lastStrength
                val hasAnySession = showSessionsSection && (run != null || lift != null)
                if (showLoadBarSection || hasAnySession) {
                    Spacer(modifier = GlanceModifier.height(7.dp))
                    Column(
                        modifier = GlanceModifier
                            .fillMaxWidth()
                            .background(WidgetPalette.BgTile)
                            .cornerRadius(16.dp)
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        if (showLoadBarSection) {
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
                                    .height(14.dp)
                                    .clickable(DeepLinks.openSection(DeepLinks.SECTION_LOAD))
                            )
                        }

                        if (hasAnySession) {
                            if (run != null) {
                                if (showLoadBarSection) Spacer(modifier = GlanceModifier.height(6.dp))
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
                                Spacer(modifier = GlanceModifier.height(3.dp))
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
            }

            // Optional Compact AI Brief Footer Card
            val ai = snapshot.aiSummary
            if (showAiSection && ai != null) {
                Spacer(modifier = GlanceModifier.height(7.dp))
                Column(
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .defaultWeight()
                        .background(WidgetPalette.BgAi)
                        .cornerRadius(16.dp)
                        .clickable(DeepLinks.openSection(DeepLinks.SECTION_READINESS))
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = GlanceModifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "✦ AI",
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
                                .padding(horizontal = 6.dp, vertical = 1.dp)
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
                                .padding(horizontal = 6.dp, vertical = 1.dp)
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
                    Spacer(modifier = GlanceModifier.height(3.dp))
                    Text(
                        text = ai.summary,
                        style = TextStyle(
                            color = WidgetPalette.TextPrimary,
                            fontSize = 10.sp
                        ),
                        maxLines = if (isLargePreset) 3 else 2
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
                .cornerRadius(18.dp)
                .clickable(onClick)
                .padding(horizontal = 5.dp, vertical = 7.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Image(
                provider = ImageProvider(bitmap),
                contentDescription = contentDesc,
                modifier = GlanceModifier.size(50.dp)
            )
            Spacer(modifier = GlanceModifier.height(3.dp))
            Text(
                text = subtitle,
                style = TextStyle(
                    color = WidgetPalette.TextSecondary,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Medium
                ),
                maxLines = 1
            )
        }
    }

    @Composable
    private fun MiniMetricTile(
        reading: MetricReading,
        modifier: GlanceModifier
    ) {
        Row(
            modifier = modifier
                .background(WidgetPalette.BgTile)
                .cornerRadius(12.dp)
                .clickable(DeepLinks.openSection("metric:${reading.def.id}"))
                .padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = reading.def.shortLabel,
                style = TextStyle(
                    color = WidgetPalette.TextMuted,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold
                ),
                maxLines = 1
            )
            Spacer(modifier = GlanceModifier.defaultWeight())
            Text(
                text = reading.compactValue,
                style = TextStyle(
                    color = WidgetPalette.resolveAccent(reading.accentKey),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                ),
                maxLines = 1
            )
        }
    }
}

class GarminFullWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = GarminFullWidget()
}
