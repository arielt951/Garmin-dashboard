package com.garmin.pixeldashboard.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.garmin.pixeldashboard.data.DashboardSnapshot
import com.garmin.pixeldashboard.data.LoadBand
import com.garmin.pixeldashboard.data.MetricCatalog
import com.garmin.pixeldashboard.widget.DeepLinks
import com.garmin.pixeldashboard.widget.LocalAppColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MetricDetailSheet(
    section: String,
    snapshot: DashboardSnapshot,
    weeklyRunsGoal: Int,
    weeklyStrengthGoal: Int,
    onDismiss: () -> Unit,
    onOpenGarminUrl: (String) -> Unit
) {
    val palette = LocalAppColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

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
            val isMetricDeepLink = section.startsWith("metric:")
            val effectiveSection = if (isMetricDeepLink) {
                val metricId = section.removePrefix("metric:")
                val reading = MetricCatalog.read(metricId, snapshot)
                val accent = MetricCatalog.resolveAccent(reading.accentKey, palette)
                MetricInsightHeroCard(
                    title = reading.def.title,
                    value = reading.primaryValue,
                    subtitle = reading.subtitle,
                    insight = reading.tapInsight,
                    progress = reading.progress,
                    accent = accent
                )
                HorizontalDivider(color = palette.trackBg)
                reading.def.detailSection
            } else {
                section
            }

            when (effectiveSection) {
                DeepLinks.SECTION_READINESS -> ReadinessDetailContent(snapshot)
                DeepLinks.SECTION_VO2MAX -> Vo2MaxDetailContent(snapshot)
                DeepLinks.SECTION_SENSORS -> SensorsDetailContent(snapshot)
                DeepLinks.SECTION_LOAD -> LoadDetailContent(snapshot, weeklyRunsGoal, weeklyStrengthGoal)
                DeepLinks.SECTION_RUN -> RunDetailContent(snapshot, onOpenGarminUrl)
                DeepLinks.SECTION_STRENGTH -> StrengthDetailContent(snapshot, onOpenGarminUrl)
                else -> ReadinessDetailContent(snapshot)
            }
        }
    }
}

@Composable
private fun ReadinessDetailContent(snapshot: DashboardSnapshot) {
    val palette = LocalAppColors.current
    val r = snapshot.readiness
    val rec = snapshot.recoveryDetails
    val accent = palette.readinessColor(r.score)

    SheetHeader("Readiness & Recovery", "${r.score ?: "--"} / 100 · ${r.level}", accent)

    val advice = snapshot.aiSummary?.summary?.takeIf { it.isNotBlank() } ?: when {
        r.recoveryHours != null && r.recoveryHours >= 36 ->
            "High accumulated fatigue (${r.recoveryHours}h recovery left). Prioritize sleep, light movement, or upper-body work instead of intense legs."
        r.recoveryHours != null && r.recoveryHours >= 12 ->
            "Still recovering (${r.recoveryHours}h left). Easy Zone 2 or moderate strength fits well today."
        else ->
            "Well recovered and ready for a quality workout."
    }
    InfoCallout(
        title = r.feedback?.replace("_", " ") ?: "Recovery Guidance",
        body = advice,
        accent = accent
    )

    SectionSubhead("CONTRIBUTING FACTORS")
    FactorRow("Recovery Time", r.recoveryFactorPercent, r.recoveryFactorFeedback)
    FactorRow("Training Load Ratio", r.acwrFactorPercent, r.acwrFactorFeedback)
    FactorRow("Sleep Score", r.sleepFactorPercent, r.sleepFactorFeedback)
    FactorRow("Sleep History", r.sleepHistoryFactorPercent, r.sleepHistoryFactorFeedback)
    FactorRow("Heart Rate Variability", r.hrvFactorPercent, r.hrvFactorFeedback)
    FactorRow("Stress History", r.stressHistoryFactorPercent, r.stressHistoryFactorFeedback)

    HorizontalDivider(color = palette.trackBg)
    SectionSubhead("OVERNIGHT SLEEP & VARIABILITY")
    KeyValueRow("Sleep Score", rec.sleepScore?.toString() ?: "No overnight data")
    KeyValueRow("Sleep Duration", rec.sleepDurationHours?.let { "${it} hrs (${rec.sleepQualifier ?: "--"})" } ?: "--")
    KeyValueRow("Heart Rate Variability Status", rec.hrvStatus ?: "No overnight data")
    KeyValueRow(
        "Variability (Night / 7-Day Avg)",
        if (rec.hrvLastNight != null || rec.hrvWeeklyAvg != null)
            "${rec.hrvLastNight ?: "--"} ms / ${rec.hrvWeeklyAvg ?: "--"} ms"
        else "--"
    )
    if (rec.hrvBaselineLow != null && rec.hrvBaselineHigh != null) {
        KeyValueRow("Balanced Variability Range", "${rec.hrvBaselineLow}–${rec.hrvBaselineHigh} ms")
    }
}

@Composable
private fun Vo2MaxDetailContent(snapshot: DashboardSnapshot) {
    val palette = LocalAppColors.current
    val f = snapshot.fitness
    val trendLabel = when (f.vo2MaxTrend.lowercase()) {
        "up" -> "Improving ↑"
        "down" -> "Declining ↓"
        else -> "Steady →"
    }
    SheetHeader("Cardio Fitness Profile", "${f.vo2Max ?: "--"} · $trendLabel", palette.violet)

    SectionSubhead("THRESHOLD & RUNNING POWER")
    KeyValueRow("Threshold Pace", f.ltPaceDisplay ?: "--")
    KeyValueRow("Threshold Heart Rate", f.ltHrBpm?.let { "$it bpm" } ?: "--")
    KeyValueRow("Running Power", f.runningFtpWatts?.let { "$it W" } ?: "--")
    KeyValueRow("Power-to-Weight", f.powerToWeight?.let { "$it W/kg" } ?: "--")

    HorizontalDivider(color = palette.trackBg)
    SectionSubhead("LONGEVITY & SCORES")
    KeyValueRow(
        "Fitness Age",
        f.fitnessAge?.let { age ->
            val chrono = f.chronologicalAge?.let { " (actual $it)" } ?: ""
            "$age yrs$chrono"
        } ?: "--"
    )
    f.achievableFitnessAge?.let {
        KeyValueRow("Achievable Fitness Age", "$it yrs")
    }
    KeyValueRow(
        "Endurance Score",
        f.enduranceScore?.let { "$it (${f.enduranceClassification ?: "--"})" } ?: "--"
    )
    KeyValueRow(
        "Hill Score",
        f.hillScore?.let {
            val detail = if (f.hillStrengthScore != null || f.hillEnduranceScore != null)
                " (Strength ${f.hillStrengthScore ?: "--"} · Endurance ${f.hillEnduranceScore ?: "--"})"
            else ""
            "$it$detail"
        } ?: "--"
    )

    f.racePredictions?.let { rp ->
        HorizontalDivider(color = palette.trackBg)
        SectionSubhead("GARMIN RACE PREDICTIONS")
        KeyValueRow("5K", rp.time5k ?: "--")
        KeyValueRow("10K", rp.time10k ?: "--")
        KeyValueRow("Half Marathon", rp.timeHalfMarathon ?: "--")
        KeyValueRow("Marathon", rp.timeMarathon ?: "--")
    }
}

@Composable
private fun SensorsDetailContent(snapshot: DashboardSnapshot) {
    val palette = LocalAppColors.current
    val s = snapshot.sensors
    SheetHeader("Daily Sensors & Health", "Body Battery ${s.bodyBattery ?: "--"}", palette.cyan)

    SectionSubhead("BODY BATTERY")
    KeyValueRow("Current / High / Low", "${s.bodyBattery ?: "--"} / ${s.bodyBatteryHigh ?: "--"} / ${s.bodyBatteryLow ?: "--"}")
    KeyValueRow("Charged / Drained Today", "+${s.bodyBatteryCharged ?: "--"} / -${s.bodyBatteryDrained ?: "--"}")

    HorizontalDivider(color = palette.trackBg)
    SectionSubhead("HEART RATE & STRESS")
    KeyValueRow("Resting Heart Rate (Today / 7-Day Avg)", "${s.restingHr ?: "--"} bpm / ${s.rhr7dAvg ?: "--"} bpm")
    KeyValueRow("Daily Heart Rate Range (Min / Max)", "${s.minHr ?: "--"} – ${s.maxHr ?: "--"} bpm")
    KeyValueRow("Stress (Avg / Peak)", "${s.stressAvg ?: "--"} / ${s.maxStress ?: "--"}")

    HorizontalDivider(color = palette.trackBg)
    SectionSubhead("MOVEMENT & ENERGY")
    val steps = s.steps ?: 0
    val goal = s.stepGoal ?: 10000
    KeyValueRow("Steps", "${String.format("%,d", steps)} / ${String.format("%,d", goal)}")
    if (goal > 0) {
        LinearProgressIndicator(
            progress = { (steps.toFloat() / goal.toFloat()).coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(4.dp)),
            color = palette.cyan,
            trackColor = palette.trackBg
        )
    }
    KeyValueRow("Active Calories", s.activeCalories?.let { "${String.format("%,d", it)} kcal" } ?: "--")
    KeyValueRow("Total Calories", s.totalCalories?.let { "${String.format("%,d", it)} kcal" } ?: "--")
}

@Composable
private fun LoadDetailContent(
    snapshot: DashboardSnapshot,
    weeklyRunsGoal: Int,
    weeklyStrengthGoal: Int
) {
    val palette = LocalAppColors.current
    val ts = snapshot.trainingStatus
    val lf = snapshot.loadFocus
    val wk = snapshot.weekly

    SheetHeader(
        "Training Status & Load",
        "${ts.status} · Load Ratio ${ts.loadRatio ?: "--"} (${ts.acwrStatus})",
        palette.statusColor(ts.status)
    )

    val loadHint = when (lf.feedback.uppercase()) {
        "BALANCED" -> "All three intensity bands are inside Garmin's target window — keep mixing easy aerobic, steady tempo, and strength."
        "AEROBIC_HIGH_SHORTAGE" -> "Short on High Aerobic load — one 20–30 min Zone 3–4 tempo or threshold run will rebalance it."
        "AEROBIC_LOW_SHORTAGE" -> "Short on Low Aerobic load — add an easy Zone 2 run or brisk aerobic walk."
        "ANAEROBIC_SHORTAGE" -> "Short on Anaerobic load — add short hill sprints, strides, or intervals."
        else -> "Keep steady consistency to maintain an optimal Acute-to-Chronic load ratio (0.8–1.5)."
    }
    InfoCallout(title = "Load Focus: ${lf.feedback.replace("_", " ")}", body = loadHint, accent = palette.emerald)

    SectionSubhead("ACUTE vs CHRONIC LOAD")
    KeyValueRow("Acute Load (7-Day)", ts.acuteLoad?.toString() ?: "--")
    KeyValueRow("Chronic Load (28-Day)", ts.chronicLoad?.toString() ?: "--")
    KeyValueRow("Optimal Chronic Window", "${ts.optimalMin ?: "--"} – ${ts.optimalMax ?: "--"}")

    HorizontalDivider(color = palette.trackBg)
    SectionSubhead("4-WEEK LOAD FOCUS BANDS")
    DetailBandBlock("Low Aerobic", lf.aerobicLow)
    DetailBandBlock("High Aerobic", lf.aerobicHigh)
    DetailBandBlock("Anaerobic", lf.anaerobic)

    HorizontalDivider(color = palette.trackBg)
    SectionSubhead("THIS WEEK PROGRESS")
    KeyValueRow("Week Starting", wk.weekStart.ifBlank { "--" })
    KeyValueRow("Runs / Strength", "${wk.runsCount} / $weeklyRunsGoal runs · ${wk.strengthCount} / $weeklyStrengthGoal strength")
    KeyValueRow("Intensity Minutes", "${wk.intensityMinutes} / ${wk.intensityGoal} min (${wk.moderateMinutes} mod + 2×${wk.vigorousMinutes} vig)")
}

@Composable
private fun RunDetailContent(
    snapshot: DashboardSnapshot,
    onOpenGarminUrl: (String) -> Unit
) {
    val palette = LocalAppColors.current
    val run = snapshot.lastRun ?: snapshot.latestActivity
    if (run == null) {
        SheetHeader("Latest Run", "No recent run found", palette.cyan)
        return
    }

    SheetHeader("Latest Run · ${run.shortDate()}", run.summaryLine(), palette.cyan)

    run.resolvedGarminUrl()?.let { url ->
        OpenGarminButton(label = "Open Garmin Connect App", onClick = { onOpenGarminUrl(url) })
    }

    SectionSubhead("PERFORMANCE & TRAINING EFFECT")
    KeyValueRow("Training Effect", run.aerobicTe?.let { "Aerobic $it · Anaerobic ${run.anaerobicTe ?: 0.0} (${run.trainingEffectLabel ?: "--"})" } ?: "--")
    KeyValueRow("Exercise Load", run.activityLoad?.toString() ?: "--")
    KeyValueRow("Heart Rate (Avg / Max)", "${run.avgHrBpm ?: "--"} / ${run.maxHrBpm ?: "--"} bpm")
    KeyValueRow("Elevation (Gain / Loss)", "+${run.elevationGainM ?: "--"} m / -${run.elevationLossM ?: "--"} m")
    KeyValueRow("Cadence / Power", "${run.avgCadence ?: "--"} spm · ${run.avgPowerWatts ?: "--"} W")
    KeyValueRow("Calories", run.calories?.let { "$it kcal" } ?: "--")

    if (run.splits.isNotEmpty()) {
        HorizontalDivider(color = palette.trackBg)
        SectionSubhead("KILOMETER SPLITS")
        run.splits.forEach { split ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.bgTile)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val distLabel = if (split.distanceMeters >= 950.0) "KM ${split.lap}" else "${split.distanceMeters.toInt()}m"
                Text(distLabel, color = palette.cyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Text(split.paceDisplay ?: "--", color = palette.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Text("${split.avgHrBpm ?: "--"} bpm", color = palette.textSecondary, fontSize = 12.sp)
                Text("+${split.elevationGainM ?: 0}m", color = palette.textMuted, fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun StrengthDetailContent(
    snapshot: DashboardSnapshot,
    onOpenGarminUrl: (String) -> Unit
) {
    val palette = LocalAppColors.current
    val lift = snapshot.lastStrength
    if (lift == null) {
        SheetHeader("Last Strength Session", "No recent strength workout found", palette.amber)
        return
    }

    SheetHeader(
        "Last Strength · ${lift.shortDate()}",
        "${lift.totalSets} sets · ${lift.totalReps} reps · ${String.format("%,d", lift.totalVolumeKg)} kg",
        palette.amber
    )

    lift.resolvedGarminUrl()?.let { url ->
        OpenGarminButton(label = "Open Garmin Connect App", onClick = { onOpenGarminUrl(url) })
    }

    SectionSubhead("SESSION SUMMARY")
    KeyValueRow("Duration", "${lift.durationMinutes()} min")
    KeyValueRow("Heart Rate (Avg / Max)", "${lift.avgHrBpm ?: "--"} / ${lift.maxHrBpm ?: "--"} bpm")
    KeyValueRow("Calories", lift.calories?.let { "$it kcal" } ?: "--")

    if (lift.exercises.isNotEmpty()) {
        HorizontalDivider(color = palette.trackBg)
        SectionSubhead("EXERCISES BY GROUP")
        lift.exercises.forEach { ex ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.bgTile)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(ex.name, color = palette.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Text("${ex.sets} sets · ${ex.totalReps}r · max ${ex.weightDisplay()}", color = palette.textSecondary, fontSize = 12.sp)
            }
        }
    }

    if (lift.setDetails.isNotEmpty()) {
        HorizontalDivider(color = palette.trackBg)
        SectionSubhead("SET-BY-SET LOG (${lift.setDetails.size} SETS)")
        lift.setDetails.forEach { s ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("#${s.setNumber}  ${s.exercise}", color = palette.textPrimary, fontSize = 12.sp, modifier = Modifier.weight(1f))
                Text("${s.reps}r · ${s.weightDisplay()} · ${s.durationSeconds}s", color = palette.textSecondary, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun MetricInsightHeroCard(
    title: String,
    value: String,
    subtitle: String,
    insight: String,
    progress: Float?,
    accent: Color
) {
    val palette = LocalAppColors.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(palette.bgTile)
            .padding(14.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = title.uppercase(),
                        color = accent,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                    if (subtitle.isNotBlank()) {
                        Text(
                            text = subtitle,
                            color = palette.textSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
                Text(
                    text = value,
                    color = palette.textPrimary,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            if (progress != null) {
                LinearProgressIndicator(
                    progress = { progress.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(7.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    color = accent,
                    trackColor = palette.trackBg
                )
            }
            if (insight.isNotBlank()) {
                Text(
                    text = insight,
                    color = palette.textSecondary,
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp
                )
            }
        }
    }
}

@Composable
private fun SheetHeader(title: String, subtitle: String, accent: Color) {
    val palette = LocalAppColors.current
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, color = palette.textPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text(subtitle, color = accent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun SectionSubhead(text: String) {
    val palette = LocalAppColors.current
    Text(text, color = palette.textMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
}

@Composable
private fun InfoCallout(title: String, body: String, accent: Color) {
    val palette = LocalAppColors.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(palette.bgTile)
            .padding(12.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, color = accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Text(body, color = palette.textSecondary, fontSize = 12.sp)
        }
    }
}

@Composable
private fun KeyValueRow(label: String, value: String) {
    val palette = LocalAppColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = palette.textSecondary, fontSize = 13.sp)
        Text(value, color = palette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun FactorRow(label: String, percent: Int?, feedback: String?) {
    val palette = LocalAppColors.current
    val pct = percent ?: 0
    val barColor = when ((feedback ?: "").uppercase()) {
        "GOOD", "VERY_GOOD" -> palette.emerald
        "MODERATE" -> palette.amber
        "POOR", "LOW" -> palette.coral
        else -> palette.textMuted
    }
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = palette.textPrimary, fontSize = 12.sp)
            Text(
                if (feedback == null || feedback == "NONE") "Not scored" else "$pct% · $feedback",
                color = barColor,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
        LinearProgressIndicator(
            progress = { (pct / 100f).coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
            color = barColor,
            trackColor = palette.trackBg
        )
    }
}

@Composable
private fun DetailBandBlock(label: String, band: LoadBand) {
    val palette = LocalAppColors.current
    val color = palette.bandColor(band.status)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = palette.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Text("${band.load} (target ${band.min}–${band.max} · ${band.status})", color = color, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
        LinearProgressIndicator(
            progress = { band.progressFraction() },
            modifier = Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(4.dp)),
            color = color,
            trackColor = palette.trackBg
        )
    }
}

@Composable
private fun OpenGarminButton(label: String, onClick: () -> Unit) {
    val palette = LocalAppColors.current
    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = ButtonDefaults.buttonColors(containerColor = palette.cyan, contentColor = palette.onAccentButton)
    ) {
        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, fontWeight = FontWeight.Bold)
    }
}
