package com.garmin.pixeldashboard.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Serializable
data class DashboardSnapshot(
    @SerialName("synced_at") val syncedAt: String = "",
    val date: String = "",
    @SerialName("device_name") val deviceName: String = "Garmin",
    val readiness: ReadinessData = ReadinessData(),
    @SerialName("recovery_details") val recoveryDetails: RecoveryDetailsData = RecoveryDetailsData(),
    @SerialName("training_status") val trainingStatus: TrainingStatusData = TrainingStatusData(),
    @SerialName("load_focus") val loadFocus: LoadFocusData = LoadFocusData(),
    val fitness: FitnessData = FitnessData(),
    val sensors: SensorData = SensorData(),
    val weekly: WeeklyData = WeeklyData(),
    @SerialName("latest_activity") val latestActivity: LatestActivityData? = null,
    @SerialName("last_run") val lastRun: LatestActivityData? = null,
    @SerialName("last_strength") val lastStrength: LastStrengthData? = null,
    @SerialName("recent_extra_activities") val recentExtraActivities: List<ExtraSportActivityItem> = emptyList(),
    @SerialName("ai_summary") val aiSummary: AiSummaryData? = null,
    @SerialName("from_cache") val fromCache: Boolean = false,
    val stale: Boolean = false,
    val error: String? = null
) {
    fun shortSyncTime(): String {
        if (syncedAt.isBlank()) return "--:--"
        return runCatching {
            val odt = OffsetDateTime.parse(syncedAt)
            odt.atZoneSameInstant(ZoneId.systemDefault())
                .format(DateTimeFormatter.ofPattern("HH:mm"))
        }.getOrElse {
            val tIndex = syncedAt.indexOf('T')
            if (tIndex == -1 || syncedAt.length < tIndex + 6) "--:--"
            else syncedAt.substring(tIndex + 1, tIndex + 6)
        }
    }

    companion object {
        fun samplePlaceholder(): DashboardSnapshot = DashboardSnapshot(
            syncedAt = "2026-01-01T08:00:00+00:00",
            date = "2026-01-01",
            deviceName = "Garmin Watch · Demo",
            readiness = ReadinessData(
                score = 74,
                level = "HIGH",
                recoveryHours = 8.0,
                state = "recovering",
                feedback = "READY_TO_TRAIN",
                recoveryFactorPercent = 82,
                recoveryFactorFeedback = "GOOD",
                acwrFactorPercent = 86,
                acwrFactorFeedback = "GOOD",
                sleepFactorPercent = 79,
                sleepFactorFeedback = "GOOD"
            ),
            recoveryDetails = RecoveryDetailsData(
                sleepScore = 84,
                sleepDurationHours = 7.6,
                sleepQualifier = "GOOD",
                hrvStatus = "BALANCED",
                hrvWeeklyAvg = 62,
                hrvLastNight = 65,
                hrvBaselineLow = 54,
                hrvBaselineHigh = 74
            ),
            trainingStatus = TrainingStatusData(
                status = "Productive",
                acuteLoad = 320,
                chronicLoad = 280,
                loadRatio = 1.14,
                acwrStatus = "OPTIMAL",
                optimalMin = 220,
                optimalMax = 410
            ),
            loadFocus = LoadFocusData(
                feedback = "BALANCED",
                aerobicLow = LoadBand(280, 180, 420, "within"),
                aerobicHigh = LoadBand(360, 260, 520, "within"),
                anaerobic = LoadBand(140, 0, 240, "within")
            ),
            fitness = FitnessData(
                vo2Max = 52.0,
                vo2MaxDisplay = 52,
                vo2MaxTrend = "up",
                ltPaceSecPerKm = 285,
                ltPaceDisplay = "4:45 /km",
                ltHrBpm = 175,
                runningFtpWatts = 350,
                powerToWeight = 4.65,
                enduranceScore = 6200,
                enduranceClassification = "Trained",
                hillScore = 32,
                hillStrengthScore = 24,
                hillEnduranceScore = 8,
                fitnessAge = 26.0,
                chronologicalAge = 29,
                achievableFitnessAge = 21.0,
                racePredictions = RacePredictionsData(
                    time5k = "21:45",
                    time10k = "46:30",
                    timeHalfMarathon = "1:45:00",
                    timeMarathon = "3:52:00"
                )
            ),
            sensors = SensorData(
                bodyBattery = 82,
                bodyBatteryHigh = 95,
                bodyBatteryLow = 42,
                bodyBatteryCharged = 55,
                bodyBatteryDrained = 13,
                restingHr = 54,
                rhr7dAvg = 55,
                minHr = 48,
                maxHr = 168,
                stressAvg = 22,
                maxStress = 64,
                steps = 6400,
                stepGoal = 10000,
                activeCalories = 480,
                totalCalories = 1850
            ),
            weekly = WeeklyData(
                weekStart = "2026-01-01",
                intensityMinutes = 185,
                intensityGoal = 150,
                moderateMinutes = 45,
                vigorousMinutes = 70,
                runsCount = 1,
                strengthCount = 2,
                otherCount = 0
            ),
            latestActivity = LatestActivityData(
                name = "Running",
                type = "running",
                startTime = "2026-01-01 07:00:00",
                durationSeconds = 1800,
                distanceMeters = 6000.0,
                avgHrBpm = 158,
                maxHrBpm = 176,
                calories = 460,
                paceDisplay = "5:00 /km",
                elevationGainM = 48,
                elevationLossM = 46,
                avgCadence = 170,
                avgPowerWatts = 340,
                aerobicTe = 3.6,
                anaerobicTe = 0.2,
                trainingEffectLabel = "TEMPO",
                activityLoad = 115,
                splits = listOf(
                    ActivitySplit(1, 1000.0, 305, "5:05 /km", 148, 158, 8),
                    ActivitySplit(2, 1000.0, 298, "4:58 /km", 159, 166, 12),
                    ActivitySplit(3, 1000.0, 297, "4:57 /km", 164, 174, 6)
                )
            ),
            lastRun = LatestActivityData(
                name = "Running",
                type = "running",
                startTime = "2026-01-01 07:00:00",
                durationSeconds = 1800,
                distanceMeters = 6000.0,
                avgHrBpm = 158,
                maxHrBpm = 176,
                calories = 460,
                paceDisplay = "5:00 /km",
                elevationGainM = 48,
                elevationLossM = 46,
                avgCadence = 170,
                avgPowerWatts = 340,
                aerobicTe = 3.6,
                anaerobicTe = 0.2,
                trainingEffectLabel = "TEMPO",
                activityLoad = 115,
                splits = listOf(
                    ActivitySplit(1, 1000.0, 305, "5:05 /km", 148, 158, 8),
                    ActivitySplit(2, 1000.0, 298, "4:58 /km", 159, 166, 12),
                    ActivitySplit(3, 1000.0, 297, "4:57 /km", 164, 174, 6)
                )
            ),
            lastStrength = LastStrengthData(
                name = "Strength",
                startTime = "2025-12-31 18:00:00",
                durationSeconds = 2100,
                avgHrBpm = 128,
                maxHrBpm = 162,
                calories = 310,
                totalSets = 16,
                totalReps = 148,
                totalVolumeKg = 2240,
                summaryLine = "16 sets · 2,240 kg · Squat 70kg · Pull-Up 32r",
                exercises = listOf(
                    StrengthExerciseSummary("Squat", 4, 32, 70.0, 1920),
                    StrengthExerciseSummary("Pull-Up", 4, 32, 0.0, 0),
                    StrengthExerciseSummary("Push-Up", 4, 48, 0.0, 0),
                    StrengthExerciseSummary("Bench Press", 4, 36, 40.0, 320)
                ),
                setDetails = listOf(
                    StrengthSetDetail(1, "Squat", 10, 50.0, 34),
                    StrengthSetDetail(2, "Squat", 8, 60.0, 36),
                    StrengthSetDetail(3, "Squat", 7, 70.0, 38),
                    StrengthSetDetail(4, "Pull-Up", 10, 0.0, 25)
                )
            ),
            aiSummary = AiSummaryData(
                runStatus = "go",
                strengthStatus = "go",
                summary = "Running: Green light to run (readiness 74, ACWR 1.14 optimal). Strength: Ready for a full session with Body Battery at 82.",
                source = "coach_engine"
            )
        )
    }
}

@Serializable
data class LoginRequest(
    val email: String,
    val password: String,
    val tz: String? = null,
    @SerialName("invite_code") val inviteCode: String? = null
)

@Serializable
data class MfaRequest(
    @SerialName("mfa_ticket") val mfaTicket: String,
    val code: String,
    val tz: String? = null
)

@Serializable
data class AuthResponse(
    val status: String = "",
    @SerialName("session_token") val sessionToken: String? = null,
    @SerialName("mfa_ticket") val mfaTicket: String? = null,
    val email: String? = null,
    @SerialName("display_name") val displayName: String? = null,
    val dashboard: DashboardSnapshot? = null,
    val detail: String? = null
)

@Serializable
data class AiSummaryData(
    @SerialName("run_status") val runStatus: String = "easy",
    @SerialName("strength_status") val strengthStatus: String = "light",
    val summary: String = "",
    val source: String = "coach_engine"
) {
    fun runBadgeLabel(): String = when (runStatus.lowercase()) {
        "go" -> "RUN: GO"
        "easy" -> "RUN: EASY"
        else -> "RUN: REST"
    }

    fun strengthBadgeLabel(): String = when (strengthStatus.lowercase()) {
        "go" -> "LIFT: GO"
        "light" -> "LIFT: LIGHT"
        else -> "LIFT: REST"
    }
}

@Serializable
data class ReadinessData(
    val score: Int? = null,
    val level: String = "UNKNOWN",
    @SerialName("recovery_hours") val recoveryHours: Double? = null,
    val state: String = "unknown",
    val feedback: String? = null,
    @SerialName("recovery_factor_percent") val recoveryFactorPercent: Int? = null,
    @SerialName("recovery_factor_feedback") val recoveryFactorFeedback: String? = null,
    @SerialName("sleep_factor_percent") val sleepFactorPercent: Int? = null,
    @SerialName("sleep_factor_feedback") val sleepFactorFeedback: String? = null,
    @SerialName("sleep_history_factor_percent") val sleepHistoryFactorPercent: Int? = null,
    @SerialName("sleep_history_factor_feedback") val sleepHistoryFactorFeedback: String? = null,
    @SerialName("hrv_factor_percent") val hrvFactorPercent: Int? = null,
    @SerialName("hrv_factor_feedback") val hrvFactorFeedback: String? = null,
    @SerialName("stress_history_factor_percent") val stressHistoryFactorPercent: Int? = null,
    @SerialName("stress_history_factor_feedback") val stressHistoryFactorFeedback: String? = null,
    @SerialName("acwr_factor_percent") val acwrFactorPercent: Int? = null,
    @SerialName("acwr_factor_feedback") val acwrFactorFeedback: String? = null
)

@Serializable
data class RecoveryDetailsData(
    @SerialName("sleep_score") val sleepScore: Int? = null,
    @SerialName("sleep_duration_hours") val sleepDurationHours: Double? = null,
    @SerialName("sleep_qualifier") val sleepQualifier: String? = null,
    @SerialName("hrv_status") val hrvStatus: String? = null,
    @SerialName("hrv_weekly_avg") val hrvWeeklyAvg: Int? = null,
    @SerialName("hrv_last_night") val hrvLastNight: Int? = null,
    @SerialName("hrv_baseline_low") val hrvBaselineLow: Int? = null,
    @SerialName("hrv_baseline_high") val hrvBaselineHigh: Int? = null
)

@Serializable
data class TrainingStatusData(
    val status: String = "No Status",
    @SerialName("status_raw") val statusRaw: String? = null,
    @SerialName("acute_load") val acuteLoad: Int? = null,
    @SerialName("chronic_load") val chronicLoad: Int? = null,
    @SerialName("load_ratio") val loadRatio: Double? = null,
    @SerialName("acwr_status") val acwrStatus: String = "UNKNOWN",
    @SerialName("optimal_min") val optimalMin: Int? = null,
    @SerialName("optimal_max") val optimalMax: Int? = null
) {
    fun acuteProgressFraction(): Float {
        val acute = acuteLoad ?: return 0f
        val maxRef = ((optimalMax ?: 400) * 1.4f).coerceAtLeast(acute.toFloat())
        return (acute.toFloat() / maxRef).coerceIn(0.05f, 1f)
    }
}

@Serializable
data class LoadFocusData(
    val feedback: String = "UNKNOWN",
    @SerialName("aerobic_low") val aerobicLow: LoadBand = LoadBand(),
    @SerialName("aerobic_high") val aerobicHigh: LoadBand = LoadBand(),
    val anaerobic: LoadBand = LoadBand()
)

@Serializable
data class LoadBand(
    val load: Int = 0,
    val min: Int = 0,
    val max: Int = 0,
    val status: String = "unknown"
) {
    fun progressFraction(): Float {
        if (max <= 0) return 0f
        return (load.toFloat() / max.toFloat()).coerceIn(0.05f, 1f)
    }
}

@Serializable
data class RacePredictionsData(
    @SerialName("5k") val time5k: String? = null,
    @SerialName("10k") val time10k: String? = null,
    @SerialName("half_marathon") val timeHalfMarathon: String? = null,
    @SerialName("marathon") val timeMarathon: String? = null
)

@Serializable
data class FitnessData(
    @SerialName("vo2_max") val vo2Max: Double? = null,
    @SerialName("vo2_max_display") val vo2MaxDisplay: Int? = null,
    @SerialName("vo2_max_trend") val vo2MaxTrend: String = "flat",
    @SerialName("lt_pace_sec_per_km") val ltPaceSecPerKm: Int? = null,
    @SerialName("lt_pace_display") val ltPaceDisplay: String? = null,
    @SerialName("lt_hr_bpm") val ltHrBpm: Int? = null,
    @SerialName("running_ftp_watts") val runningFtpWatts: Int? = null,
    @SerialName("power_to_weight") val powerToWeight: Double? = null,
    @SerialName("endurance_score") val enduranceScore: Int? = null,
    @SerialName("endurance_classification") val enduranceClassification: String? = null,
    @SerialName("hill_score") val hillScore: Int? = null,
    @SerialName("hill_strength_score") val hillStrengthScore: Int? = null,
    @SerialName("hill_endurance_score") val hillEnduranceScore: Int? = null,
    @SerialName("fitness_age") val fitnessAge: Double? = null,
    @SerialName("chronological_age") val chronologicalAge: Int? = null,
    @SerialName("achievable_fitness_age") val achievableFitnessAge: Double? = null,
    @SerialName("race_predictions") val racePredictions: RacePredictionsData? = null
) {
    fun vo2TrendSymbol(): String = when (vo2MaxTrend.lowercase()) {
        "up" -> "↑"
        "down" -> "↓"
        else -> "→"
    }

    fun vo2WithTrend(): String {
        val v = vo2Max?.toString() ?: return "--"
        return "$v${vo2TrendSymbol()}"
    }
}

@Serializable
data class SensorData(
    @SerialName("body_battery") val bodyBattery: Int? = null,
    @SerialName("body_battery_high") val bodyBatteryHigh: Int? = null,
    @SerialName("body_battery_low") val bodyBatteryLow: Int? = null,
    @SerialName("body_battery_charged") val bodyBatteryCharged: Int? = null,
    @SerialName("body_battery_drained") val bodyBatteryDrained: Int? = null,
    @SerialName("resting_hr") val restingHr: Int? = null,
    @SerialName("rhr_7d_avg") val rhr7dAvg: Int? = null,
    @SerialName("min_hr") val minHr: Int? = null,
    @SerialName("max_hr") val maxHr: Int? = null,
    @SerialName("stress_avg") val stressAvg: Int? = null,
    @SerialName("max_stress") val maxStress: Int? = null,
    val steps: Int? = null,
    @SerialName("step_goal") val stepGoal: Int? = null,
    @SerialName("active_calories") val activeCalories: Int? = null,
    @SerialName("total_calories") val totalCalories: Int? = null
)

@Serializable
data class WeeklyData(
    @SerialName("week_start") val weekStart: String = "",
    @SerialName("intensity_minutes") val intensityMinutes: Int = 0,
    @SerialName("intensity_goal") val intensityGoal: Int = 150,
    @SerialName("moderate_minutes") val moderateMinutes: Int = 0,
    @SerialName("vigorous_minutes") val vigorousMinutes: Int = 0,
    @SerialName("runs_count") val runsCount: Int = 0,
    @SerialName("strength_count") val strengthCount: Int = 0,
    @SerialName("other_count") val otherCount: Int = 0
) {
    fun progressFraction(): Float {
        if (intensityGoal <= 0) return 0f
        return (intensityMinutes.toFloat() / intensityGoal.toFloat()).coerceIn(0f, 1f)
    }
}

@Serializable
data class ActivitySplit(
    val lap: Int = 0,
    @SerialName("distance_meters") val distanceMeters: Double = 0.0,
    @SerialName("duration_seconds") val durationSeconds: Int = 0,
    @SerialName("pace_display") val paceDisplay: String? = null,
    @SerialName("avg_hr_bpm") val avgHrBpm: Int? = null,
    @SerialName("max_hr_bpm") val maxHrBpm: Int? = null,
    @SerialName("elevation_gain_m") val elevationGainM: Int? = null
)

@Serializable
data class LatestActivityData(
    val id: Long? = null,
    @SerialName("garmin_url") val garminUrl: String? = null,
    val name: String = "Workout",
    val type: String = "other",
    @SerialName("start_time") val startTime: String? = null,
    @SerialName("duration_seconds") val durationSeconds: Int = 0,
    @SerialName("distance_meters") val distanceMeters: Double = 0.0,
    @SerialName("avg_hr_bpm") val avgHrBpm: Int? = null,
    @SerialName("max_hr_bpm") val maxHrBpm: Int? = null,
    val calories: Int? = null,
    @SerialName("pace_display") val paceDisplay: String? = null,
    @SerialName("elevation_gain_m") val elevationGainM: Int? = null,
    @SerialName("elevation_loss_m") val elevationLossM: Int? = null,
    @SerialName("avg_cadence") val avgCadence: Int? = null,
    @SerialName("avg_power_watts") val avgPowerWatts: Int? = null,
    @SerialName("aerobic_te") val aerobicTe: Double? = null,
    @SerialName("anaerobic_te") val anaerobicTe: Double? = null,
    @SerialName("training_effect_label") val trainingEffectLabel: String? = null,
    @SerialName("activity_load") val activityLoad: Int? = null,
    val splits: List<ActivitySplit> = emptyList()
) {
    fun resolvedGarminUrl(): String? =
        garminUrl ?: id?.let { "https://connect.garmin.com/modern/activity/$it" }

    fun durationDisplay(): String {
        val totalMin = durationSeconds / 60
        val hrs = totalMin / 60
        val mins = totalMin % 60
        val secs = durationSeconds % 60
        return if (hrs > 0) "${hrs}h ${mins}m" else "${mins}:${secs.toString().padStart(2, '0')}"
    }

    fun shortDate(): String = startTime?.take(10)?.drop(5) ?: ""

    fun summaryLine(): String {
        val parts = mutableListOf<String>()
        if (distanceMeters >= 100.0) {
            parts.add(String.format("%.2f km", distanceMeters / 1000.0))
        }
        parts.add(durationDisplay())
        paceDisplay?.let { parts.add(it) }
        avgHrBpm?.let { parts.add("$it bpm") }
        return parts.joinToString(" · ")
    }
}

@Serializable
data class StrengthExerciseSummary(
    val name: String = "Exercise",
    val sets: Int = 0,
    @SerialName("total_reps") val totalReps: Int = 0,
    @SerialName("max_weight_kg") val maxWeightKg: Double = 0.0,
    @SerialName("volume_kg") val volumeKg: Int = 0
) {
    fun weightDisplay(): String {
        if (maxWeightKg <= 0.0) return "BW"
        return if (maxWeightKg % 1.0 == 0.0) "${maxWeightKg.toInt()} kg" else "$maxWeightKg kg"
    }
}

@Serializable
data class StrengthSetDetail(
    @SerialName("set_number") val setNumber: Int = 0,
    val exercise: String = "Exercise",
    val reps: Int = 0,
    @SerialName("weight_kg") val weightKg: Double = 0.0,
    @SerialName("duration_seconds") val durationSeconds: Int = 0
) {
    fun weightDisplay(): String {
        if (weightKg <= 0.0) return "BW"
        return if (weightKg % 1.0 == 0.0) "${weightKg.toInt()} kg" else "$weightKg kg"
    }
}

@Serializable
data class LastStrengthData(
    val id: Long? = null,
    @SerialName("garmin_url") val garminUrl: String? = null,
    val name: String = "Strength",
    @SerialName("start_time") val startTime: String? = null,
    @SerialName("duration_seconds") val durationSeconds: Int = 0,
    @SerialName("avg_hr_bpm") val avgHrBpm: Int? = null,
    @SerialName("max_hr_bpm") val maxHrBpm: Int? = null,
    val calories: Int? = null,
    @SerialName("total_sets") val totalSets: Int = 0,
    @SerialName("total_reps") val totalReps: Int = 0,
    @SerialName("total_volume_kg") val totalVolumeKg: Int = 0,
    @SerialName("summary_line") val summaryLine: String = "",
    val exercises: List<StrengthExerciseSummary> = emptyList(),
    @SerialName("set_details") val setDetails: List<StrengthSetDetail> = emptyList()
) {
    fun resolvedGarminUrl(): String? =
        garminUrl ?: id?.let { "https://connect.garmin.com/modern/activity/$it" }

    fun durationMinutes(): Int = (durationSeconds + 30) / 60
    fun shortDate(): String = startTime?.take(10)?.drop(5) ?: ""
}

// ---------------------------------------------------------------------------
// AI Workout Coach & Training Profile Models
// ---------------------------------------------------------------------------

@Serializable
data class ExtraSportActivityItem(
    val id: Long? = null,
    val sport: String = "",
    @SerialName("sport_label") val sportLabel: String = "",
    val name: String = "",
    @SerialName("start_time") val startTime: String? = null,
    @SerialName("duration_seconds") val durationSeconds: Int = 0,
    @SerialName("distance_meters") val distanceMeters: Double = 0.0,
    @SerialName("avg_hr_bpm") val avgHrBpm: Int? = null,
    val calories: Int? = null,
    @SerialName("elevation_gain_m") val elevationGainM: Int? = null,
    @SerialName("garmin_url") val garminUrl: String? = null
) {
    fun resolvedGarminUrl(): String? =
        garminUrl ?: id?.let { "https://connect.garmin.com/modern/activity/$it" }

    fun shortDate(): String = startTime?.take(10)?.drop(5) ?: ""

    fun summaryLine(): String {
        val mins = (durationSeconds + 30) / 60
        val parts = mutableListOf<String>()
        if (distanceMeters >= 200.0) {
            parts.add(String.format("%.1f km", distanceMeters / 1000.0))
        }
        if (mins > 0) parts.add("${mins} min")
        if (avgHrBpm != null && avgHrBpm > 0) parts.add("$avgHrBpm bpm")
        return parts.joinToString(" · ").ifBlank { name.ifBlank { sportLabel } }
    }
}

@Serializable
data class TrainingProfile(
    @SerialName("goal_race") val goalRace: String = "half_marathon",
    @SerialName("goal_label") val goalLabel: String = "Half Marathon",
    @SerialName("race_date") val raceDate: String? = null,
    @SerialName("goal_weeks") val goalWeeks: Int = 10,
    @SerialName("weeks_to_race") val weeksToRace: Int? = 10,
    val phase: String = "base",
    @SerialName("phase_label") val phaseLabel: String = "Half Marathon · Base (10w out)",
    @SerialName("target_time") val targetTime: String = "",
    @SerialName("strength_style") val strengthStyle: String = "functional_blocks",
    @SerialName("strength_style_label") val strengthStyleLabel: String = "Functional Strength (A–E)",
    @SerialName("weekly_runs_goal") val weeklyRunsGoal: Int = 2,
    @SerialName("weekly_strength_goal") val weeklyStrengthGoal: Int = 3,
    @SerialName("enabled_sports") val enabledSports: List<String> = emptyList(),
    val notes: String = ""
)

@Serializable
data class TrainingProfileUpdateRequest(
    @SerialName("goal_race") val goalRace: String,
    @SerialName("goal_weeks") val goalWeeks: Int? = null,
    @SerialName("race_date") val raceDate: String? = null,
    @SerialName("target_time") val targetTime: String = "",
    @SerialName("strength_style") val strengthStyle: String = "functional_blocks",
    @SerialName("weekly_runs_goal") val weeklyRunsGoal: Int = 2,
    @SerialName("weekly_strength_goal") val weeklyStrengthGoal: Int = 3,
    @SerialName("enabled_sports") val enabledSports: List<String> = emptyList(),
    val notes: String = ""
)

@Serializable
data class ExtraSportStatus(
    val sport: String = "",
    val label: String = "",
    @SerialName("sessions_30d") val sessions30d: Int = 0,
    @SerialName("last_date") val lastDate: String? = null,
    @SerialName("active_for_ai") val activeForAi: Boolean = false
)

@Serializable
data class SuggestedExtraSportWorkout(
    val sport: String = "",
    @SerialName("sport_label") val sportLabel: String = "",
    val title: String = "",
    @SerialName("duration_minutes") val durationMinutes: Int = 45,
    val intensity: String = "",
    val rationale: String = "",
    @SerialName("coach_tip") val coachTip: String = "",
    val segments: List<String> = emptyList()
)

@Serializable
data class RunWorkoutStep(
    val type: String = "interval",
    val label: String = "",
    @SerialName("duration_minutes") val durationMinutes: Double? = null,
    @SerialName("distance_meters") val distanceMeters: Int? = null,
    val repeats: Int = 1,
    @SerialName("rest_seconds") val restSeconds: Int = 0,
    @SerialName("target_pace_min_per_km") val targetPaceMinPerKm: String? = null,
    @SerialName("target_hr_zone") val targetHrZone: Int? = null,
    val notes: String = ""
) {
    fun prescriptionBadge(): String {
        val base = when {
            distanceMeters != null && distanceMeters >= 1000 ->
                if (distanceMeters % 1000 == 0) "${distanceMeters / 1000} km"
                else String.format("%.1f km", distanceMeters / 1000.0)
            distanceMeters != null -> "${distanceMeters}m"
            durationMinutes != null ->
                if (durationMinutes % 1.0 == 0.0) "${durationMinutes.toInt()} min"
                else String.format("%.1f min", durationMinutes)
            else -> ""
        }
        val withRepeats = if (repeats > 1 && base.isNotBlank()) "${repeats}×$base" else base
        val restTxt = if (repeats > 1 && restSeconds > 0) {
            if (restSeconds >= 60 && restSeconds % 60 == 0) " (${restSeconds / 60}m rest)"
            else " (${restSeconds}s rest)"
        } else ""
        return (withRepeats + restTxt).ifBlank { type.uppercase() }
    }
}

@Serializable
data class SuggestedRunWorkout(
    val title: String = "Aerobic Base Run",
    val category: String = "easy_z2",
    @SerialName("phase_label") val phaseLabel: String = "",
    @SerialName("next_run_time") val nextRunTime: String = "",
    @SerialName("next_run_date") val nextRunDate: String? = null,
    @SerialName("duration_minutes") val durationMinutes: Int = 40,
    @SerialName("estimated_distance_km") val estimatedDistanceKm: Double = 7.0,
    @SerialName("target_pace") val targetPace: String = "",
    @SerialName("target_hr_zone") val targetHrZone: String = "Zone 2",
    val rationale: String = "",
    @SerialName("coach_tip") val coachTip: String = "",
    val steps: List<RunWorkoutStep> = emptyList()
)

@Serializable
data class StrengthBlockExercise(
    val name: String = "",
    val sets: Int = 3,
    val reps: Int? = null,
    @SerialName("duration_seconds") val durationSeconds: Int? = null,
    @SerialName("rest_seconds") val restSeconds: Int = 60,
    val rpe: String = "",
    val notes: String = "",
    @SerialName("garmin_query") val garminQuery: String = ""
) {
    fun prescriptionText(): String {
        val work = when {
            reps != null && reps > 0 -> "${sets}×${reps}"
            durationSeconds != null && durationSeconds > 0 -> "${sets}×${durationSeconds}s"
            else -> "${sets} sets"
        }
        val rest = if (restSeconds >= 60 && restSeconds % 60 == 0) "${restSeconds / 60}m"
        else "${restSeconds}s"
        return "$work · rest $rest"
    }
}

@Serializable
data class StrengthBlock(
    val label: String = "",
    val subtitle: String = "",
    val exercises: List<StrengthBlockExercise> = emptyList()
)

@Serializable
data class SuggestedStrengthWorkout(
    val title: String = "Functional Strength",
    val style: String = "functional_blocks",
    @SerialName("style_label") val styleLabel: String = "Functional Strength (A–E)",
    val focus: String = "Hybrid Strength",
    @SerialName("duration_minutes") val durationMinutes: Int = 50,
    @SerialName("rpe_target") val rpeTarget: String = "RPE 7.5–8.5",
    val rationale: String = "",
    @SerialName("coach_tip") val coachTip: String = "",
    val blocks: List<StrengthBlock> = emptyList()
)

@Serializable
data class CoachPlan(
    @SerialName("generated_at") val generatedAt: String = "",
    val date: String = "",
    val source: String = "coach_engine",
    @SerialName("from_cache") val fromCache: Boolean = false,
    @SerialName("recommended_today") val recommendedToday: String = "run",
    @SerialName("coach_overview") val coachOverview: String = "",
    @SerialName("last_refinement") val lastRefinement: String? = null,
    @SerialName("training_profile") val trainingProfile: TrainingProfile = TrainingProfile(),
    @SerialName("enabled_sports_status") val enabledSportsStatus: List<ExtraSportStatus> = emptyList(),
    @SerialName("run_workout") val runWorkout: SuggestedRunWorkout = SuggestedRunWorkout(),
    @SerialName("strength_workout") val strengthWorkout: SuggestedStrengthWorkout = SuggestedStrengthWorkout(),
    @SerialName("extra_sport_workout") val extraSportWorkout: SuggestedExtraSportWorkout? = null
) {
    fun sourceBadge(): String = when (source.lowercase()) {
        "vertex_gemini", "gemini_api", "gemini" -> "Gemini AI"
        else -> "Hybrid Engine"
    }
}

@Serializable
data class RefineCoachRequest(
    val feedback: String,
    val target: String = "both"
)

@Serializable
data class PushWorkoutRequest(
    @SerialName("workout_type") val workoutType: String,
    @SerialName("schedule_date") val scheduleDate: String? = null
)

@Serializable
data class PushWorkoutResponse(
    val status: String = "",
    @SerialName("workout_type") val workoutType: String = "",
    @SerialName("workout_id") val workoutId: Long? = null,
    @SerialName("workout_name") val workoutName: String = "",
    val scheduled: Boolean = false,
    @SerialName("scheduled_date") val scheduledDate: String? = null,
    @SerialName("garmin_url") val garminUrl: String? = null,
    val detail: String? = null
)

// ---------------------------------------------------------------------------
// Trends & Performance Dashboard (7D / 30D / 12M), PRs & Strength Progression
// ---------------------------------------------------------------------------

@Serializable
data class TrendsKpis(
    @SerialName("total_run_km") val totalRunKm: Double = 0.0,
    @SerialName("total_runs") val totalRuns: Int = 0,
    @SerialName("total_strength_sessions") val totalStrengthSessions: Int = 0,
    @SerialName("total_activity_load") val totalActivityLoad: Int = 0,
    @SerialName("active_days") val activeDays: Int = 0,
    @SerialName("best_run_pace") val bestRunPace: String? = null,
    @SerialName("avg_hrv") val avgHrv: Double? = null,
    @SerialName("avg_sleep_score") val avgSleepScore: Double? = null,
    @SerialName("avg_stress") val avgStress: Double? = null,
    @SerialName("avg_body_battery_high") val avgBodyBatteryHigh: Double? = null
)

@Serializable
data class RecoveryPoint(
    val label: String = "",
    val date: String = "",
    val hrv: Double? = null,
    @SerialName("sleep_score") val sleepScore: Int? = null,
    @SerialName("body_battery_high") val bodyBatteryHigh: Int? = null,
    @SerialName("stress_avg") val stressAvg: Int? = null
)

@Serializable
data class TrainingBucket(
    val label: String = "",
    val date: String = "",
    @SerialName("run_km") val runKm: Double = 0.0,
    @SerialName("run_count") val runCount: Int = 0,
    @SerialName("strength_count") val strengthCount: Int = 0,
    @SerialName("total_load") val totalLoad: Int = 0
)

@Serializable
data class RunningToleranceData(
    @SerialName("weekly_impact_load") val weeklyImpactLoad: Int? = null,
    @SerialName("weekly_tolerance") val weeklyTolerance: Int? = null,
    val ratio: Double? = null,
    val status: String = "optimal"
)

@Serializable
data class AcclimationData(
    @SerialName("heat_pct") val heatPct: Int? = null,
    @SerialName("altitude_m") val altitudeM: Int? = null,
    val trend: String? = null
)

@Serializable
data class PersonalRecordItem(
    @SerialName("type_id") val typeId: Int = 0,
    val label: String = "",
    @SerialName("value_display") val valueDisplay: String = "",
    val date: String? = null,
    @SerialName("activity_id") val activityId: Long? = null,
    @SerialName("activity_name") val activityName: String = ""
)

@Serializable
data class TrendInsight(
    val title: String = "",
    val detail: String = "",
    val tag: String = "info" // positive | caution | info
)

@Serializable
data class TrendsReport(
    @SerialName("generated_at") val generatedAt: String = "",
    val range: String = "7d",
    @SerialName("start_date") val startDate: String = "",
    @SerialName("end_date") val endDate: String = "",
    val source: String = "analytics_engine",
    @SerialName("from_cache") val fromCache: Boolean = false,
    val kpis: TrendsKpis = TrendsKpis(),
    @SerialName("recovery_series") val recoverySeries: List<RecoveryPoint> = emptyList(),
    @SerialName("training_series") val trainingSeries: List<TrainingBucket> = emptyList(),
    @SerialName("running_tolerance") val runningTolerance: RunningToleranceData? = null,
    val acclimation: AcclimationData? = null,
    @SerialName("personal_records") val personalRecords: List<PersonalRecordItem> = emptyList(),
    val insights: List<TrendInsight> = emptyList()
) {
    fun sourceBadge(): String = when (source.lowercase()) {
        "vertex_gemini", "gemini_api", "gemini" -> "Gemini AI"
        else -> "Analytics Engine"
    }
}

@Serializable
data class ExerciseProgressPoint(
    val date: String = "",
    val label: String = "",
    @SerialName("max_weight_kg") val maxWeightKg: Double = 0.0,
    @SerialName("volume_kg") val volumeKg: Int = 0,
    val sets: Int = 0,
    val reps: Int = 0
)

@Serializable
data class ExerciseProgression(
    val name: String = "",
    val category: String = "",
    @SerialName("total_sets") val totalSets: Int = 0,
    @SerialName("total_reps") val totalReps: Int = 0,
    @SerialName("total_volume_kg") val totalVolumeKg: Int = 0,
    @SerialName("pr_weight_kg") val prWeightKg: Double = 0.0,
    @SerialName("latest_weight_kg") val latestWeightKg: Double = 0.0,
    @SerialName("weight_delta_kg") val weightDeltaKg: Double = 0.0,
    @SerialName("sessions_count") val sessionsCount: Int = 0,
    val points: List<ExerciseProgressPoint> = emptyList()
)

@Serializable
data class StrengthProgressionReport(
    @SerialName("generated_at") val generatedAt: String = "",
    val range: String = "12m",
    val exercises: List<ExerciseProgression> = emptyList()
)

@Serializable
data class StrengthSetEditItem(
    @SerialName("set_number") val setNumber: Int,
    val exercise: String,
    val reps: Int,
    @SerialName("weight_kg") val weightKg: Double = 0.0
)

@Serializable
data class StrengthSetsUpdateRequest(
    val sets: List<StrengthSetEditItem>
)

@Serializable
data class StrengthSetsUpdateResponse(
    val status: String = "",
    @SerialName("activity_id") val activityId: Long? = null,
    @SerialName("updated_sets_count") val updatedSetsCount: Int = 0,
    @SerialName("last_strength") val lastStrength: LastStrengthData? = null,
    val detail: String? = null
)

// ---------------------------------------------------------------------------
// Running Route Planner Models
// ---------------------------------------------------------------------------

@Serializable
data class PlaceSearchItem(
    val name: String = "",
    @SerialName("full_name") val fullName: String = "",
    val lat: Double = 0.0,
    val lon: Double = 0.0
)

@Serializable
data class PlaceSearchResponse(
    val results: List<PlaceSearchItem> = emptyList()
)

@Serializable
data class RoutePlanRequest(
    @SerialName("start_lat") val startLat: Double,
    @SerialName("start_lon") val startLon: Double,
    @SerialName("distance_km") val distanceKm: Double = 8.0,
    val mode: String = "round_trip",
    @SerialName("prefer_beach") val preferBeach: Boolean = true,
    @SerialName("avoid_crossings") val avoidCrossings: Boolean = true,
    @SerialName("end_lat") val endLat: Double? = null,
    @SerialName("end_lon") val endLon: Double? = null,
    @SerialName("via_lat") val viaLat: Double? = null,
    @SerialName("via_lon") val viaLon: Double? = null
)

@Serializable
data class RouteStartCoord(
    val lat: Double = 0.0,
    val lon: Double = 0.0
)

@Serializable
data class PlannedRoute(
    val id: String = "",
    val name: String = "Running Route",
    val kind: String = "Loop",
    @SerialName("distance_km") val distanceKm: Double = 0.0,
    @SerialName("estimated_duration_min") val estimatedDurationMin: Int = 0,
    @SerialName("road_crossings") val roadCrossings: Int = 0,
    @SerialName("major_crossings") val majorCrossings: Int = 0,
    @SerialName("minor_crossings") val minorCrossings: Int = 0,
    @SerialName("beach_percent") val beachPercent: Int = 0,
    @SerialName("car_free_percent") val carFreePercent: Int = 0,
    val score: Int = 0,
    val summary: String = "",
    val points: List<List<Double>> = emptyList(),
    @SerialName("crossing_points") val crossingPoints: List<List<Double>> = emptyList(),
    @SerialName("google_maps_url") val googleMapsUrl: String = ""
)

@Serializable
data class RoutePlanResponse(
    val mode: String = "round_trip",
    @SerialName("target_distance_km") val targetDistanceKm: Double = 8.0,
    val start: RouteStartCoord = RouteStartCoord(),
    @SerialName("has_beach_nearby") val hasBeachNearby: Boolean = false,
    val routes: List<PlannedRoute> = emptyList(),
    val detail: String? = null
)

@Serializable
data class PushRouteGarminRequest(
    @SerialName("route_name") val routeName: String,
    val points: List<List<Double>>,
    @SerialName("activity_id") val activityId: Long? = null
)

@Serializable
data class PushRouteGarminResponse(
    val status: String = "",
    @SerialName("course_id") val courseId: Long? = null,
    @SerialName("course_name") val courseName: String = "",
    @SerialName("queued_to_watch") val queuedToWatch: Boolean = false,
    @SerialName("device_name") val deviceName: String? = null,
    @SerialName("garmin_url") val garminUrl: String? = null,
    val detail: String? = null
)

@Serializable
data class SavedRunRoute(
    @SerialName("activity_id") val activityId: Long = 0L,
    val name: String = "Past Run",
    val date: String = "",
    @SerialName("distance_km") val distanceKm: Double = 0.0,
    @SerialName("duration_min") val durationMin: Int = 0,
    @SerialName("avg_pace_display") val avgPaceDisplay: String? = null,
    @SerialName("elevation_gain_m") val elevationGainM: Int = 0,
    @SerialName("avg_hr") val avgHr: Int? = null,
    @SerialName("location_name") val locationName: String = "",
    val pinned: Boolean = false,
    val points: List<List<Double>> = emptyList(),
    @SerialName("google_maps_url") val googleMapsUrl: String = "",
    @SerialName("garmin_activity_url") val garminActivityUrl: String = ""
)

@Serializable
data class SavedRunRoutesResponse(
    val routes: List<SavedRunRoute> = emptyList(),
    @SerialName("synced_at") val syncedAt: String? = null,
    @SerialName("max_saved") val maxSaved: Int = 25,
    @SerialName("from_cache") val fromCache: Boolean = false,
    @SerialName("added_activity_id") val addedActivityId: Long? = null,
    val detail: String? = null
)

@Serializable
data class GarminRunHistoryItem(
    @SerialName("activity_id") val activityId: Long = 0L,
    val name: String = "Run",
    val date: String = "",
    @SerialName("distance_km") val distanceKm: Double = 0.0,
    @SerialName("duration_min") val durationMin: Int = 0,
    @SerialName("avg_pace_display") val avgPaceDisplay: String? = null,
    @SerialName("elevation_gain_m") val elevationGainM: Int = 0,
    @SerialName("avg_hr") val avgHr: Int? = null,
    @SerialName("location_name") val locationName: String = "",
    @SerialName("already_saved") val alreadySaved: Boolean = false
)

@Serializable
data class GarminRunHistoryResponse(
    val runs: List<GarminRunHistoryItem> = emptyList(),
    val offset: Int = 0,
    @SerialName("next_offset") val nextOffset: Int = 0,
    @SerialName("has_more") val hasMore: Boolean = false,
    val detail: String? = null
)

@Serializable
data class AddSavedRouteRequest(
    @SerialName("activity_id") val activityId: Long,
    @SerialName("custom_name") val customName: String? = null
)
