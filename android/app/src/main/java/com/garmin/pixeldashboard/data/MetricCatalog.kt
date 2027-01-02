package com.garmin.pixeldashboard.data

import androidx.compose.ui.graphics.Color
import com.garmin.pixeldashboard.widget.AppColors
import com.garmin.pixeldashboard.widget.DeepLinks
import java.util.Locale

enum class MetricCategory(val label: String) {
    RECOVERY("Recovery"),
    FITNESS("Fitness"),
    SENSORS("Sensors"),
    LOAD("Load & Weekly")
}

data class MetricDef(
    val id: String,
    val title: String,
    val shortLabel: String,
    val category: MetricCategory,
    val detailSection: String,
    val unit: String = ""
)

data class MetricReading(
    val def: MetricDef,
    val primaryValue: String,
    val compactValue: String,
    val subtitle: String,
    val tapInsight: String,
    val progress: Float?,
    val accentKey: String // "emerald" | "cyan" | "amber" | "coral" | "violet" | "muted"
)

object MetricCatalog {

    val ALL: List<MetricDef> = listOf(
        MetricDef("readiness", "Training Readiness", "Readiness", MetricCategory.RECOVERY, DeepLinks.SECTION_READINESS, "/100"),
        MetricDef("body_battery", "Body Battery", "Battery", MetricCategory.SENSORS, DeepLinks.SECTION_SENSORS, "/100"),
        MetricDef("vo2_max", "Cardio Fitness", "Fitness", MetricCategory.FITNESS, DeepLinks.SECTION_VO2MAX, "ml/kg"),
        MetricDef("load_ratio", "Training Load Ratio", "Load Ratio", MetricCategory.LOAD, DeepLinks.SECTION_LOAD),
        MetricDef("hrv", "Heart Rate Variability", "Variability", MetricCategory.RECOVERY, DeepLinks.SECTION_READINESS, "ms"),
        MetricDef("sleep_score", "Sleep Score", "Sleep", MetricCategory.RECOVERY, DeepLinks.SECTION_READINESS, "/100"),
        MetricDef("resting_hr", "Resting Heart Rate", "Resting", MetricCategory.SENSORS, DeepLinks.SECTION_SENSORS, "bpm"),
        MetricDef("stress", "Daily Stress", "Stress", MetricCategory.SENSORS, DeepLinks.SECTION_SENSORS, "/100"),
        MetricDef("endurance_score", "Endurance Score", "Endurance", MetricCategory.FITNESS, DeepLinks.SECTION_VO2MAX),
        MetricDef("hill_score", "Hill Score", "Hills", MetricCategory.FITNESS, DeepLinks.SECTION_VO2MAX, "/100"),
        MetricDef("steps", "Daily Steps", "Steps", MetricCategory.SENSORS, DeepLinks.SECTION_SENSORS),
        MetricDef("recovery_hours", "Recovery Time", "Recovery", MetricCategory.RECOVERY, DeepLinks.SECTION_READINESS, "h"),
        MetricDef("lt_pace", "Threshold Pace", "Threshold", MetricCategory.FITNESS, DeepLinks.SECTION_VO2MAX, "/km"),
        MetricDef("running_ftp", "Running Power", "Power", MetricCategory.FITNESS, DeepLinks.SECTION_VO2MAX, "W"),
        MetricDef("fitness_age", "Fitness Age", "Fit Age", MetricCategory.FITNESS, DeepLinks.SECTION_VO2MAX, "yrs"),
        MetricDef("training_status", "Training Status", "Status", MetricCategory.LOAD, DeepLinks.SECTION_LOAD),
        MetricDef("intensity_mins", "Intensity Minutes", "Minutes", MetricCategory.LOAD, DeepLinks.SECTION_LOAD, "m"),
        MetricDef("active_calories", "Active Calories", "Calories", MetricCategory.LOAD, DeepLinks.SECTION_SENSORS, "kcal")
    )

    private val BY_ID: Map<String, MetricDef> = ALL.associateBy { it.id }

    val DEFAULT_TODAY_METRICS: List<String> = listOf(
        "readiness", "body_battery", "load_ratio", "vo2_max",
        "hrv", "sleep_score", "resting_hr", "stress"
    )

    val DEFAULT_WIDGET_METRICS: List<String> = listOf(
        "readiness", "vo2_max", "body_battery", "hrv", "resting_hr", "endurance_score"
    )

    fun byId(id: String): MetricDef? = BY_ID[id.trim().lowercase()]

    fun resolveAccent(accentKey: String, palette: AppColors): Color = when (accentKey.lowercase()) {
        "emerald" -> palette.emerald
        "cyan" -> palette.cyan
        "amber" -> palette.amber
        "coral" -> palette.coral
        "violet" -> palette.violet
        else -> palette.textSecondary
    }

    fun read(id: String, snapshot: DashboardSnapshot): MetricReading {
        val def = byId(id) ?: ALL.first()
        return when (def.id) {
            "readiness" -> readReadiness(def, snapshot)
            "body_battery" -> readBodyBattery(def, snapshot)
            "vo2_max" -> readVo2Max(def, snapshot)
            "load_ratio" -> readLoadRatio(def, snapshot)
            "hrv" -> readHrv(def, snapshot)
            "sleep_score" -> readSleepScore(def, snapshot)
            "resting_hr" -> readRestingHr(def, snapshot)
            "stress" -> readStress(def, snapshot)
            "endurance_score" -> readEnduranceScore(def, snapshot)
            "hill_score" -> readHillScore(def, snapshot)
            "steps" -> readSteps(def, snapshot)
            "recovery_hours" -> readRecoveryHours(def, snapshot)
            "lt_pace" -> readLtPace(def, snapshot)
            "running_ftp" -> readRunningFtp(def, snapshot)
            "fitness_age" -> readFitnessAge(def, snapshot)
            "training_status" -> readTrainingStatus(def, snapshot)
            "intensity_mins" -> readIntensityMins(def, snapshot)
            "active_calories" -> readActiveCalories(def, snapshot)
            else -> readReadiness(def, snapshot)
        }
    }

    private fun readReadiness(def: MetricDef, s: DashboardSnapshot): MetricReading {
        val r = s.readiness
        val score = r.score
        val accent = when {
            score == null -> "muted"
            score >= 75 -> "emerald"
            score >= 50 -> "cyan"
            score >= 25 -> "amber"
            else -> "coral"
        }
        val recPart = r.recoveryHours?.let { "${it.toInt()}h recovery" }
        val sleepPart = r.sleepFactorPercent?.let { "sleep factor $it%" }
        val acwrPart = r.acwrFactorPercent?.let { "load ratio factor $it%" }
        val details = listOfNotNull(recPart, sleepPart, acwrPart).joinToString(" · ")
        val insight = if (score != null) {
            "Readiness $score (${r.level.replace('_', ' ')}). " +
                (if (details.isNotBlank()) "Driven by $details." else "Sync for full factor breakdown.")
        } else {
            "Training readiness score is unavailable until the watch syncs recovery metrics."
        }
        return MetricReading(
            def = def,
            primaryValue = score?.toString() ?: "--",
            compactValue = score?.toString() ?: "--",
            subtitle = r.recoveryHours?.let { "${it.toInt()}h recovery" }
                ?: r.level.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() },
            tapInsight = insight,
            progress = score?.let { (it / 100f).coerceIn(0f, 1f) },
            accentKey = accent
        )
    }

    private fun readBodyBattery(def: MetricDef, s: DashboardSnapshot): MetricReading {
        val sen = s.sensors
        val bb = sen.bodyBattery
        val accent = when {
            bb == null -> "muted"
            bb >= 70 -> "emerald"
            bb >= 40 -> "cyan"
            bb >= 20 -> "amber"
            else -> "coral"
        }
        val range = if (sen.bodyBatteryLow != null && sen.bodyBatteryHigh != null) {
            "Range ${sen.bodyBatteryLow}–${sen.bodyBatteryHigh}"
        } else ""
        val delta = listOfNotNull(
            sen.bodyBatteryCharged?.let { "+$it charged" },
            sen.bodyBatteryDrained?.let { "-$it drained" }
        ).joinToString(" / ")
        val insight = if (bb != null) {
            "Body Battery is at $bb/100." +
                (if (range.isNotBlank()) " $range today" else "") +
                (if (delta.isNotBlank()) " ($delta)." else ".")
        } else {
            "Body Battery reading unavailable. Wear your watch continuously to track energy reserves."
        }
        return MetricReading(
            def = def,
            primaryValue = bb?.toString() ?: "--",
            compactValue = bb?.toString() ?: "--",
            subtitle = sen.bodyBatteryCharged?.let { "+$it charged" } ?: "Energy reserve",
            tapInsight = insight,
            progress = bb?.let { (it / 100f).coerceIn(0f, 1f) },
            accentKey = accent
        )
    }

    private fun readVo2Max(def: MetricDef, s: DashboardSnapshot): MetricReading {
        val f = s.fitness
        val vo2 = f.vo2Max
        val trend = f.vo2TrendSymbol()
        val display = vo2?.let {
            if (it % 1.0 == 0.0) it.toInt().toString() else String.format(Locale.US, "%.1f", it)
        } ?: "--"
        val compact = vo2?.let { "${it.toInt()}$trend" } ?: "--"
        val trendWord = when (f.vo2MaxTrend.lowercase()) {
            "up" -> "trending up"
            "down" -> "trending down"
            else -> "holding steady"
        }
        val race5k = f.racePredictions?.time5k?.let { " Projected 5K: $it." } ?: ""
        val insight = if (vo2 != null) {
            "Cardio Fitness is $display ml/kg/min, $trendWord.$race5k"
        } else {
            "Run outdoors with GPS and heart rate to generate a Cardio Fitness estimate."
        }
        return MetricReading(
            def = def,
            primaryValue = if (vo2 != null) "$display $trend" else "--",
            compactValue = compact,
            subtitle = "Aerobic capacity · $trend",
            tapInsight = insight,
            progress = vo2?.let { ((it.toFloat() - 25f) / 45f).coerceIn(0.1f, 1f) },
            accentKey = if (vo2 != null) "violet" else "muted"
        )
    }

    private fun readLoadRatio(def: MetricDef, s: DashboardSnapshot): MetricReading {
        val ts = s.trainingStatus
        val ratio = ts.loadRatio
        val formatted = ratio?.let { String.format(Locale.US, "%.2f", it) } ?: "--"
        val accent = when (ts.acwrStatus.uppercase()) {
            "OPTIMAL" -> "emerald"
            "LOW" -> "cyan"
            "HIGH" -> "amber"
            "VERY_HIGH" -> "coral"
            else -> "muted"
        }
        val loadDetail = if (ts.acuteLoad != null && ts.chronicLoad != null) {
            " Acute ${ts.acuteLoad} vs chronic ${ts.chronicLoad}."
        } else ""
        val optDetail = if (ts.optimalMin != null && ts.optimalMax != null) {
            " Optimal band: ${ts.optimalMin}–${ts.optimalMax}."
        } else ""
        val insight = if (ratio != null) {
            "Load Ratio is $formatted (${ts.acwrStatus.replace('_', ' ')}).$loadDetail$optDetail"
        } else {
            "Training Load Ratio updates once Garmin records recent training load."
        }
        return MetricReading(
            def = def,
            primaryValue = formatted,
            compactValue = formatted,
            subtitle = ts.acwrStatus.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() },
            tapInsight = insight,
            progress = ratio?.let { (it.toFloat() / 2.0f).coerceIn(0.05f, 1f) },
            accentKey = accent
        )
    }

    private fun readHrv(def: MetricDef, s: DashboardSnapshot): MetricReading {
        val rd = s.recoveryDetails
        val last = rd.hrvLastNight
        val avg = rd.hrvWeeklyAvg
        val value = last ?: avg
        val status = rd.hrvStatus?.uppercase().orEmpty()
        val accent = when (status) {
            "BALANCED" -> "emerald"
            "UNBALANCED", "LOW" -> "amber"
            "POOR" -> "coral"
            else -> if (value != null) "cyan" else "muted"
        }
        val baseline = if (rd.hrvBaselineLow != null && rd.hrvBaselineHigh != null) {
            " Baseline ${rd.hrvBaselineLow}–${rd.hrvBaselineHigh} ms."
        } else ""
        val wkPart = avg?.let { " 7-day avg $it ms." } ?: ""
        val insight = if (value != null) {
            val label = if (last != null) "Last night Heart Rate Variability $last ms" else "Weekly average Heart Rate Variability $avg ms"
            val stTxt = if (status.isNotBlank()) " ($status)" else ""
            "$label$stTxt.$wkPart$baseline"
        } else {
            "Overnight Heart Rate Variability is unavailable. Wear your watch to sleep for baseline tracking."
        }
        val progress = if (value != null && rd.hrvBaselineLow != null && rd.hrvBaselineHigh != null && rd.hrvBaselineHigh > rd.hrvBaselineLow) {
            ((value - rd.hrvBaselineLow).toFloat() / (rd.hrvBaselineHigh - rd.hrvBaselineLow).toFloat()).coerceIn(0.08f, 1f)
        } else {
            value?.let { (it / 100f).coerceIn(0.1f, 1f) }
        }
        return MetricReading(
            def = def,
            primaryValue = value?.let { "$it ms" } ?: "--",
            compactValue = value?.toString() ?: "--",
            subtitle = if (status.isNotBlank()) status.lowercase().replaceFirstChar { it.uppercase() } else avg?.let { "Avg $it" } ?: "Overnight",
            tapInsight = insight,
            progress = progress,
            accentKey = accent
        )
    }

    private fun readSleepScore(def: MetricDef, s: DashboardSnapshot): MetricReading {
        val rd = s.recoveryDetails
        val score = rd.sleepScore
        val accent = when {
            score == null -> "muted"
            score >= 80 -> "emerald"
            score >= 65 -> "cyan"
            score >= 50 -> "amber"
            else -> "coral"
        }
        val dur = rd.sleepDurationHours?.let { String.format(Locale.US, "%.1fh", it) }
        val qual = rd.sleepQualifier?.replace('_', ' ')?.lowercase()?.replaceFirstChar { it.uppercase() }
        val insight = if (score != null) {
            val parts = listOfNotNull(dur?.let { "$it slept" }, qual?.let { "quality: $it" }).joinToString(", ")
            "Sleep score $score/100" + (if (parts.isNotBlank()) " ($parts)." else ".")
        } else {
            "No sleep score synced for today yet."
        }
        return MetricReading(
            def = def,
            primaryValue = score?.toString() ?: "--",
            compactValue = score?.toString() ?: "--",
            subtitle = dur ?: qual ?: "Last night",
            tapInsight = insight,
            progress = score?.let { (it / 100f).coerceIn(0f, 1f) },
            accentKey = accent
        )
    }

    private fun readRestingHr(def: MetricDef, s: DashboardSnapshot): MetricReading {
        val sen = s.sensors
        val rhr = sen.restingHr
        val avg7 = sen.rhr7dAvg
        val accent = when {
            rhr == null -> "muted"
            avg7 != null && rhr >= avg7 + 4 -> "coral"
            avg7 != null && rhr >= avg7 + 2 -> "amber"
            rhr <= 55 -> "emerald"
            else -> "cyan"
        }
        val cmp = if (rhr != null && avg7 != null) {
            val diff = rhr - avg7
            when {
                diff == 0 -> "Matching 7-day average ($avg7 bpm)."
                diff > 0 -> "+$diff bpm above 7-day average ($avg7 bpm) — monitor fatigue."
                else -> "${diff} bpm below 7-day average ($avg7 bpm) — well recovered."
            }
        } else ""
        val minPart = sen.minHr?.let { " Overnight low: $it bpm." } ?: ""
        val insight = if (rhr != null) {
            "Resting Heart Rate $rhr bpm. $cmp$minPart".trim()
        } else {
            "Resting heart rate unavailable until daily watch sync completes."
        }
        return MetricReading(
            def = def,
            primaryValue = rhr?.let { "$it bpm" } ?: "--",
            compactValue = rhr?.toString() ?: "--",
            subtitle = avg7?.let { "7-day $it" } ?: "Daily low",
            tapInsight = insight,
            progress = rhr?.let { (1f - ((it - 38f) / 48f)).coerceIn(0.1f, 1f) },
            accentKey = accent
        )
    }

    private fun readStress(def: MetricDef, s: DashboardSnapshot): MetricReading {
        val sen = s.sensors
        val stress = sen.stressAvg
        val accent = when {
            stress == null -> "muted"
            stress <= 25 -> "emerald"
            stress <= 50 -> "cyan"
            stress <= 75 -> "amber"
            else -> "coral"
        }
        val peak = sen.maxStress?.let { " Peak stress hit $it today." } ?: ""
        val insight = if (stress != null) {
            val band = when {
                stress <= 25 -> "restful"
                stress <= 50 -> "balanced"
                stress <= 75 -> "elevated"
                else -> "high"
            }
            "Average stress is $stress/100 ($band).$peak"
        } else {
            "All-day stress average is not yet available."
        }
        return MetricReading(
            def = def,
            primaryValue = stress?.toString() ?: "--",
            compactValue = stress?.toString() ?: "--",
            subtitle = sen.maxStress?.let { "Peak $it" } ?: "Avg today",
            tapInsight = insight,
            progress = stress?.let { (it / 100f).coerceIn(0.05f, 1f) },
            accentKey = accent
        )
    }

    private fun readEnduranceScore(def: MetricDef, s: DashboardSnapshot): MetricReading {
        val f = s.fitness
        val score = f.enduranceScore
        val compact = when {
            score == null -> "--"
            score >= 1000 -> String.format(Locale.US, "%.1fk", score / 1000f)
            else -> score.toString()
        }
        val cls = f.enduranceClassification?.takeIf { it.isNotBlank() } ?: "Endurance"
        val insight = if (score != null) {
            "Endurance score $score ($cls), reflecting sustained aerobic capacity across weeks."
        } else {
            "Endurance score builds after consistent aerobic runs and longer sessions."
        }
        return MetricReading(
            def = def,
            primaryValue = score?.toString() ?: "--",
            compactValue = compact,
            subtitle = cls,
            tapInsight = insight,
            progress = score?.let { (it / 9000f).coerceIn(0.1f, 1f) },
            accentKey = if (score != null) "violet" else "muted"
        )
    }

    private fun readHillScore(def: MetricDef, s: DashboardSnapshot): MetricReading {
        val f = s.fitness
        val score = f.hillScore
        val accent = when {
            score == null -> "muted"
            score >= 60 -> "emerald"
            score >= 35 -> "cyan"
            else -> "amber"
        }
        val split = listOfNotNull(
            f.hillStrengthScore?.let { "strength $it" },
            f.hillEnduranceScore?.let { "endurance $it" }
        ).joinToString(" · ")
        val insight = if (score != null) {
            "Hill score $score/100" + (if (split.isNotBlank()) " ($split)." else ".")
        } else {
            "Log hilly runs or climbs to unlock Garmin hill score breakdowns."
        }
        return MetricReading(
            def = def,
            primaryValue = score?.toString() ?: "--",
            compactValue = score?.toString() ?: "--",
            subtitle = if (f.hillStrengthScore != null && f.hillEnduranceScore != null) {
                "Power ${f.hillStrengthScore} · Stay ${f.hillEnduranceScore}"
            } else "Climb index",
            tapInsight = insight,
            progress = score?.let { (it / 100f).coerceIn(0.08f, 1f) },
            accentKey = accent
        )
    }

    private fun readSteps(def: MetricDef, s: DashboardSnapshot): MetricReading {
        val sen = s.sensors
        val steps = sen.steps
        val goal = (sen.stepGoal ?: 10000).coerceAtLeast(1)
        val compact = when {
            steps == null -> "--"
            steps >= 1000 -> String.format(Locale.US, "%.1fk", steps / 1000f)
            else -> steps.toString()
        }
        val primary = steps?.let { String.format(Locale.US, "%,d", it) } ?: "--"
        val pct = steps?.let { ((it * 100) / goal) }
        val accent = when {
            pct == null -> "muted"
            pct >= 100 -> "emerald"
            pct >= 60 -> "cyan"
            else -> "amber"
        }
        val insight = if (steps != null) {
            "$primary of ${String.format(Locale.US, "%,d", goal)} daily steps ($pct% of goal)."
        } else {
            "Daily step count unavailable until next watch sync."
        }
        return MetricReading(
            def = def,
            primaryValue = primary,
            compactValue = compact,
            subtitle = pct?.let { "$it% of goal" } ?: "Daily goal",
            tapInsight = insight,
            progress = steps?.let { (it.toFloat() / goal.toFloat()).coerceIn(0f, 1f) },
            accentKey = accent
        )
    }

    private fun readRecoveryHours(def: MetricDef, s: DashboardSnapshot): MetricReading {
        val hrs = s.readiness.recoveryHours
        val hInt = hrs?.toInt()
        val accent = when {
            hrs == null -> "muted"
            hrs <= 12 -> "emerald"
            hrs <= 24 -> "cyan"
            hrs <= 40 -> "amber"
            else -> "coral"
        }
        val stateTxt = s.readiness.state.replace('_', ' ').takeIf { it.isNotBlank() && it != "unknown" }
        val insight = if (hrs != null) {
            "Estimated ${hInt}h until full recovery" +
                (if (stateTxt != null) " (state: $stateTxt)." else ".") +
                " Easy aerobic movement is usually fine as hours tick down."
        } else {
            "Recovery time estimate is unavailable."
        }
        return MetricReading(
            def = def,
            primaryValue = hInt?.let { "${it}h" } ?: "--",
            compactValue = hInt?.let { "${it}h" } ?: "--",
            subtitle = stateTxt?.replaceFirstChar { it.uppercase() } ?: "To full recovery",
            tapInsight = insight,
            progress = hrs?.let { (1f - (it.toFloat() / 72f)).coerceIn(0.08f, 1f) },
            accentKey = accent
        )
    }

    private fun readLtPace(def: MetricDef, s: DashboardSnapshot): MetricReading {
        val f = s.fitness
        val raw = f.ltPaceDisplay?.takeIf { it.isNotBlank() }
            ?: f.ltPaceSecPerKm?.let { sec ->
                val m = sec / 60
                val rem = sec % 60
                String.format(Locale.US, "%d:%02d /km", m, rem)
            }
        val compact = raw?.replace(" /km", "")?.replace("/km", "") ?: "--"
        val hrPart = f.ltHrBpm?.let { " at $it bpm threshold heart rate." } ?: "."
        val insight = if (raw != null) {
            "Threshold pace is $raw$hrPart Sustainable for roughly an hour of hard racing."
        } else {
            "Run a threshold effort with heart rate tracking to detect threshold pace."
        }
        val progress = f.ltPaceSecPerKm?.let { sec ->
            // 3:00 (180s) -> 1.0, 7:00 (420s) -> 0.1
            (1f - ((sec - 180f) / 240f)).coerceIn(0.1f, 1f)
        }
        return MetricReading(
            def = def,
            primaryValue = raw ?: "--",
            compactValue = compact,
            subtitle = f.ltHrBpm?.let { "$it bpm" } ?: "Threshold pace",
            tapInsight = insight,
            progress = progress,
            accentKey = if (raw != null) "amber" else "muted"
        )
    }

    private fun readRunningFtp(def: MetricDef, s: DashboardSnapshot): MetricReading {
        val f = s.fitness
        val ftp = f.runningFtpWatts
        val p2w = f.powerToWeight?.let { String.format(Locale.US, "%.2f W/kg", it) }
        val insight = if (ftp != null) {
            "Running Power is $ftp W" + (if (p2w != null) " ($p2w power-to-weight)." else ".")
        } else {
            "Running Power requires compatible watch power tracking during outdoor runs."
        }
        return MetricReading(
            def = def,
            primaryValue = ftp?.let { "$it W" } ?: "--",
            compactValue = ftp?.let { "${it}w" } ?: "--",
            subtitle = p2w ?: "Threshold power",
            tapInsight = insight,
            progress = ftp?.let { ((it - 150f) / 300f).coerceIn(0.1f, 1f) },
            accentKey = if (ftp != null) "amber" else "muted"
        )
    }

    private fun readFitnessAge(def: MetricDef, s: DashboardSnapshot): MetricReading {
        val f = s.fitness
        val fitAge = f.fitnessAge
        val chrono = f.chronologicalAge
        val fitText = fitAge?.let {
            if (it % 1.0 == 0.0) it.toInt().toString() else String.format(Locale.US, "%.1f", it)
        }
        val accent = when {
            fitAge == null -> "muted"
            chrono != null && fitAge <= chrono - 2 -> "emerald"
            chrono != null && fitAge <= chrono -> "cyan"
            else -> "amber"
        }
        val delta = if (fitAge != null && chrono != null) {
            val diff = chrono - fitAge
            when {
                diff >= 0.5 -> String.format(Locale.US, "%.1f yrs younger than age %d.", diff, chrono)
                diff <= -0.5 -> String.format(Locale.US, "%.1f yrs above age %d.", -diff, chrono)
                else -> "Right at chronological age $chrono."
            }
        } else ""
        val ach = f.achievableFitnessAge?.let {
            val a = if (it % 1.0 == 0.0) it.toInt().toString() else String.format(Locale.US, "%.1f", it)
            " Achievable target: $a."
        } ?: ""
        val insight = if (fitText != null) {
            "Fitness age is $fitText. $delta$ach".trim()
        } else {
            "Fitness age updates once Garmin has Cardio Fitness, Resting Heart Rate, and vigorous activity data."
        }
        return MetricReading(
            def = def,
            primaryValue = fitText ?: "--",
            compactValue = fitAge?.toInt()?.toString() ?: "--",
            subtitle = chrono?.let { "vs age $it" } ?: "Bio age",
            tapInsight = insight,
            progress = if (fitAge != null && chrono != null && chrono > 0) {
                (1f - ((fitAge.toFloat() - (chrono - 10f)) / 20f)).coerceIn(0.1f, 1f)
            } else null,
            accentKey = accent
        )
    }

    private fun readTrainingStatus(def: MetricDef, s: DashboardSnapshot): MetricReading {
        val ts = s.trainingStatus
        val raw = ts.status.ifBlank { "No Status" }
        val accent = when (raw.lowercase()) {
            "productive", "peaking" -> "emerald"
            "maintaining", "recovery" -> "cyan"
            "unproductive", "detraining" -> "amber"
            "overreaching", "strained" -> "coral"
            else -> "muted"
        }
        val compact = when (raw.lowercase()) {
            "productive" -> "PROD"
            "peaking" -> "PEAK"
            "maintaining" -> "MAIN"
            "recovery" -> "RECO"
            "unproductive" -> "UNPR"
            "detraining" -> "DETR"
            "overreaching" -> "OVER"
            "strained" -> "STRN"
            else -> raw.take(4).uppercase()
        }
        val loadPart = ts.acuteLoad?.let { " Acute load $it" } ?: ""
        val acwrPart = ts.loadRatio?.let { String.format(Locale.US, " (load ratio %.2f)", it) } ?: ""
        val insight = "Training status: $raw.$loadPart$acwrPart."
        return MetricReading(
            def = def,
            primaryValue = raw,
            compactValue = compact,
            subtitle = ts.acuteLoad?.let { "Load $it" } ?: "Current trend",
            tapInsight = insight,
            progress = ts.acuteProgressFraction().takeIf { ts.acuteLoad != null },
            accentKey = accent
        )
    }

    private fun readIntensityMins(def: MetricDef, s: DashboardSnapshot): MetricReading {
        val w = s.weekly
        val mins = w.intensityMinutes
        val goal = w.intensityGoal.coerceAtLeast(1)
        val pct = (mins * 100) / goal
        val accent = when {
            pct >= 100 -> "emerald"
            pct >= 60 -> "cyan"
            else -> "amber"
        }
        val insight = "$mins of $goal weekly intensity minutes ($pct%): " +
            "${w.moderateMinutes} moderate + ${w.vigorousMinutes}×2 vigorous."
        return MetricReading(
            def = def,
            primaryValue = "$mins m",
            compactValue = mins.toString(),
            subtitle = "Goal $goal m",
            tapInsight = insight,
            progress = w.progressFraction(),
            accentKey = accent
        )
    }

    private fun readActiveCalories(def: MetricDef, s: DashboardSnapshot): MetricReading {
        val sen = s.sensors
        val active = sen.activeCalories
        val compact = when {
            active == null -> "--"
            active >= 1000 -> String.format(Locale.US, "%.1fk", active / 1000f)
            else -> active.toString()
        }
        val totalPart = sen.totalCalories?.let { " Total burn: ${String.format(Locale.US, "%,d", it)} kcal." } ?: ""
        val insight = if (active != null) {
            "Active calories burned today: ${String.format(Locale.US, "%,d", active)} kcal.$totalPart"
        } else {
            "Active calorie count unavailable until next watch sync."
        }
        return MetricReading(
            def = def,
            primaryValue = active?.let { "${String.format(Locale.US, "%,d", it)}" } ?: "--",
            compactValue = compact,
            subtitle = sen.totalCalories?.let { "Total ${String.format(Locale.US, "%,d", it)}" } ?: "Active kcal",
            tapInsight = insight,
            progress = active?.let { (it / 1000f).coerceIn(0.05f, 1f) },
            accentKey = if (active != null) "coral" else "muted"
        )
    }
}
