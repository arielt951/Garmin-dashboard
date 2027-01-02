package com.garmin.pixeldashboard.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.garmin.pixeldashboard.BuildConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.dashboardDataStore by preferencesDataStore(name = "garmin_dashboard_store")

data class DashboardConfig(
    val serverUrl: String = "",
    val apiKey: String = "",
    val sessionToken: String = "",
    val userEmail: String = "",
    val refreshMinutes: Int = 30,
    val weeklyRunsGoal: Int = 2,
    val weeklyStrengthGoal: Int = 3,
    val themeMode: String = "system", // "system" | "dark" | "light"
    val todayMetrics: List<String> = MetricCatalog.DEFAULT_TODAY_METRICS,
    val todayShowAiBrief: Boolean = true,
    val todayShowWeeklySplit: Boolean = true,
    val todayShowRecentSessions: Boolean = true,
    val widgetSizePreset: String = "auto",        // "auto" | "compact_2x1" | "strip_4x1" | "medium_4x2" | "large_4x3"
    val widgetMetrics: List<String> = MetricCatalog.DEFAULT_WIDGET_METRICS,
    val widgetShowLoadBar: Boolean = true,
    val widgetShowAiBrief: Boolean = true,
    val widgetShowRecentSessions: Boolean = true,
    val widgetShowExtraMetrics: Boolean = true
) {
    fun effectiveServerUrl(): String =
        serverUrl.trim().trimEnd('/').ifBlank { BuildConfig.DEFAULT_BACKEND_URL.trim().trimEnd('/') }

    fun isSignedIn(): Boolean = sessionToken.isNotBlank() || apiKey.isNotBlank()
}

data class StoredState(
    val config: DashboardConfig = DashboardConfig(),
    val snapshot: DashboardSnapshot? = null,
    val coachPlan: CoachPlan? = null,
    val trainingProfile: TrainingProfile? = null,
    val lastError: String? = null
)

object DashboardStore {
    private val KEY_SERVER_URL = stringPreferencesKey("server_url")
    private val KEY_API_KEY = stringPreferencesKey("api_key")
    private val KEY_SESSION_TOKEN = stringPreferencesKey("session_token")
    private val KEY_USER_EMAIL = stringPreferencesKey("user_email")
    private val KEY_REFRESH_MINUTES = intPreferencesKey("refresh_minutes")
    private val KEY_WEEKLY_RUNS_GOAL = intPreferencesKey("weekly_runs_goal")
    private val KEY_WEEKLY_STRENGTH_GOAL = intPreferencesKey("weekly_strength_goal")
    private val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
    private val KEY_TODAY_METRICS = stringPreferencesKey("today_metrics")
    private val KEY_TODAY_SHOW_AI_BRIEF = booleanPreferencesKey("today_show_ai_brief")
    private val KEY_TODAY_SHOW_WEEKLY_SPLIT = booleanPreferencesKey("today_show_weekly_split")
    private val KEY_TODAY_SHOW_RECENT_SESSIONS = booleanPreferencesKey("today_show_recent_sessions")
    private val KEY_WIDGET_SIZE_PRESET = stringPreferencesKey("widget_size_preset")
    private val KEY_WIDGET_METRICS = stringPreferencesKey("widget_metrics")
    private val KEY_WIDGET_SHOW_LOAD_BAR = booleanPreferencesKey("widget_show_load_bar")
    private val KEY_WIDGET_SHOW_AI_BRIEF = booleanPreferencesKey("widget_show_ai_brief")
    private val KEY_WIDGET_SHOW_RECENT_SESSIONS = booleanPreferencesKey("widget_show_recent_sessions")
    private val KEY_WIDGET_SHOW_EXTRA_METRICS = booleanPreferencesKey("widget_show_extra_metrics")
    private val KEY_SNAPSHOT_JSON = stringPreferencesKey("snapshot_json")
    private val KEY_COACH_PLAN_JSON = stringPreferencesKey("coach_plan_json")
    private val KEY_TRAINING_PROFILE_JSON = stringPreferencesKey("training_profile_json")
    private val KEY_LAST_ERROR = stringPreferencesKey("last_error")

    private val ALLOWED_WIDGET_PRESETS = setOf(
        "auto", "compact_2x1", "strip_4x1", "medium_4x2", "large_4x3"
    )

    private fun sanitizeMetrics(raw: List<String>, fallback: List<String>): List<String> =
        raw.map { it.trim().lowercase() }
            .filter { MetricCatalog.byId(it) != null }
            .distinct()
            .ifEmpty { fallback }

    private fun parseMetrics(csv: String?, fallback: List<String>): List<String> {
        if (csv.isNullOrBlank()) return fallback
        return sanitizeMetrics(csv.split(","), fallback)
    }

    private fun sanitizeWidgetPreset(raw: String?): String {
        val clean = raw?.trim()?.lowercase().orEmpty()
        return if (clean in ALLOWED_WIDGET_PRESETS) clean else "auto"
    }

    val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
        encodeDefaults = true
    }

    fun stateFlow(context: Context): Flow<StoredState> =
        context.applicationContext.dashboardDataStore.data.map { prefs ->
            val raw = prefs[KEY_SNAPSHOT_JSON]
            val parsed = raw?.let {
                runCatching { json.decodeFromString<DashboardSnapshot>(it) }.getOrNull()
            }
            val parsedCoach = prefs[KEY_COACH_PLAN_JSON]?.let {
                runCatching { json.decodeFromString<CoachPlan>(it) }.getOrNull()
            }
            val parsedProfile = prefs[KEY_TRAINING_PROFILE_JSON]?.let {
                runCatching { json.decodeFromString<TrainingProfile>(it) }.getOrNull()
            } ?: parsedCoach?.trainingProfile
            StoredState(
                config = DashboardConfig(
                    serverUrl = prefs[KEY_SERVER_URL].orEmpty(),
                    apiKey = TokenCrypto.decrypt(prefs[KEY_API_KEY]),
                    sessionToken = TokenCrypto.decrypt(prefs[KEY_SESSION_TOKEN]),
                    userEmail = prefs[KEY_USER_EMAIL].orEmpty(),
                    refreshMinutes = prefs[KEY_REFRESH_MINUTES] ?: 30,
                    weeklyRunsGoal = prefs[KEY_WEEKLY_RUNS_GOAL] ?: 2,
                    weeklyStrengthGoal = prefs[KEY_WEEKLY_STRENGTH_GOAL] ?: 3,
                    themeMode = prefs[KEY_THEME_MODE] ?: "system",
                    todayMetrics = parseMetrics(prefs[KEY_TODAY_METRICS], MetricCatalog.DEFAULT_TODAY_METRICS),
                    todayShowAiBrief = prefs[KEY_TODAY_SHOW_AI_BRIEF] ?: true,
                    todayShowWeeklySplit = prefs[KEY_TODAY_SHOW_WEEKLY_SPLIT] ?: true,
                    todayShowRecentSessions = prefs[KEY_TODAY_SHOW_RECENT_SESSIONS] ?: true,
                    widgetSizePreset = sanitizeWidgetPreset(prefs[KEY_WIDGET_SIZE_PRESET]),
                    widgetMetrics = parseMetrics(prefs[KEY_WIDGET_METRICS], MetricCatalog.DEFAULT_WIDGET_METRICS),
                    widgetShowLoadBar = prefs[KEY_WIDGET_SHOW_LOAD_BAR] ?: true,
                    widgetShowAiBrief = prefs[KEY_WIDGET_SHOW_AI_BRIEF] ?: true,
                    widgetShowRecentSessions = prefs[KEY_WIDGET_SHOW_RECENT_SESSIONS] ?: true,
                    widgetShowExtraMetrics = prefs[KEY_WIDGET_SHOW_EXTRA_METRICS] ?: true
                ),
                snapshot = parsed,
                coachPlan = parsedCoach,
                trainingProfile = parsedProfile,
                lastError = prefs[KEY_LAST_ERROR]
            )
        }

    suspend fun getState(context: Context): StoredState = stateFlow(context).first()

    suspend fun saveConfig(
        context: Context,
        url: String,
        apiKey: String,
        refreshMinutes: Int,
        weeklyRunsGoal: Int = 2,
        weeklyStrengthGoal: Int = 3
    ) {
        val cleanUrl = url.trim().trimEnd('/')
        context.applicationContext.dashboardDataStore.edit { prefs ->
            prefs[KEY_SERVER_URL] = cleanUrl
            prefs[KEY_API_KEY] = TokenCrypto.encrypt(apiKey.trim())
            prefs[KEY_REFRESH_MINUTES] = refreshMinutes.coerceIn(15, 180)
            prefs[KEY_WEEKLY_RUNS_GOAL] = weeklyRunsGoal.coerceIn(0, 14)
            prefs[KEY_WEEKLY_STRENGTH_GOAL] = weeklyStrengthGoal.coerceIn(0, 14)
        }
    }

    suspend fun saveAuthSession(
        context: Context,
        sessionToken: String,
        email: String,
        customServerUrl: String? = null,
        initialSnapshot: DashboardSnapshot? = null
    ) {
        context.applicationContext.dashboardDataStore.edit { prefs ->
            prefs[KEY_SESSION_TOKEN] = TokenCrypto.encrypt(sessionToken.trim())
            prefs[KEY_USER_EMAIL] = email.trim()
            if (customServerUrl != null) {
                prefs[KEY_SERVER_URL] = customServerUrl.trim().trimEnd('/')
            }
            if (initialSnapshot != null) {
                prefs[KEY_SNAPSHOT_JSON] = json.encodeToString(initialSnapshot)
            }
            prefs.remove(KEY_LAST_ERROR)
        }
    }

    suspend fun clearSession(context: Context, errorMessage: String? = null) {
        context.applicationContext.dashboardDataStore.edit { prefs ->
            prefs.remove(KEY_SESSION_TOKEN)
            prefs.remove(KEY_USER_EMAIL)
            prefs.remove(KEY_API_KEY)
            prefs.remove(KEY_SNAPSHOT_JSON)
            prefs.remove(KEY_COACH_PLAN_JSON)
            prefs.remove(KEY_TRAINING_PROFILE_JSON)
            if (errorMessage != null) {
                prefs[KEY_LAST_ERROR] = errorMessage
            } else {
                prefs.remove(KEY_LAST_ERROR)
            }
        }
    }

    suspend fun saveSnapshot(context: Context, snapshot: DashboardSnapshot) {
        val encoded = json.encodeToString(snapshot)
        context.applicationContext.dashboardDataStore.edit { prefs ->
            prefs[KEY_SNAPSHOT_JSON] = encoded
            prefs.remove(KEY_LAST_ERROR)
        }
    }

    suspend fun saveCoachPlan(context: Context, plan: CoachPlan) {
        val encodedPlan = json.encodeToString(plan)
        val encodedProfile = json.encodeToString(plan.trainingProfile)
        context.applicationContext.dashboardDataStore.edit { prefs ->
            prefs[KEY_COACH_PLAN_JSON] = encodedPlan
            prefs[KEY_TRAINING_PROFILE_JSON] = encodedProfile
        }
    }

    suspend fun saveTrainingProfile(context: Context, profile: TrainingProfile) {
        val encodedProfile = json.encodeToString(profile)
        context.applicationContext.dashboardDataStore.edit { prefs ->
            prefs[KEY_TRAINING_PROFILE_JSON] = encodedProfile
            prefs[KEY_WEEKLY_RUNS_GOAL] = profile.weeklyRunsGoal.coerceIn(1, 7)
            prefs[KEY_WEEKLY_STRENGTH_GOAL] = profile.weeklyStrengthGoal.coerceIn(1, 7)
        }
    }

    suspend fun saveThemeMode(context: Context, mode: String) {
        val clean = when (mode.trim().lowercase()) {
            "dark" -> "dark"
            "light" -> "light"
            else -> "system"
        }
        context.applicationContext.dashboardDataStore.edit { prefs ->
            prefs[KEY_THEME_MODE] = clean
        }
    }

    suspend fun saveTodayLayout(
        context: Context,
        metrics: List<String>,
        showAiBrief: Boolean,
        showWeeklySplit: Boolean,
        showRecentSessions: Boolean
    ) {
        val cleanMetrics = sanitizeMetrics(metrics, MetricCatalog.DEFAULT_TODAY_METRICS)
        context.applicationContext.dashboardDataStore.edit { prefs ->
            prefs[KEY_TODAY_METRICS] = cleanMetrics.joinToString(",")
            prefs[KEY_TODAY_SHOW_AI_BRIEF] = showAiBrief
            prefs[KEY_TODAY_SHOW_WEEKLY_SPLIT] = showWeeklySplit
            prefs[KEY_TODAY_SHOW_RECENT_SESSIONS] = showRecentSessions
        }
    }

    suspend fun saveWidgetLayout(
        context: Context,
        sizePreset: String,
        metrics: List<String>,
        showLoadBar: Boolean,
        showAiBrief: Boolean,
        showRecentSessions: Boolean,
        showExtraMetrics: Boolean
    ) {
        val cleanPreset = sanitizeWidgetPreset(sizePreset)
        val cleanMetrics = sanitizeMetrics(metrics, MetricCatalog.DEFAULT_WIDGET_METRICS)
        context.applicationContext.dashboardDataStore.edit { prefs ->
            prefs[KEY_WIDGET_SIZE_PRESET] = cleanPreset
            prefs[KEY_WIDGET_METRICS] = cleanMetrics.joinToString(",")
            prefs[KEY_WIDGET_SHOW_LOAD_BAR] = showLoadBar
            prefs[KEY_WIDGET_SHOW_AI_BRIEF] = showAiBrief
            prefs[KEY_WIDGET_SHOW_RECENT_SESSIONS] = showRecentSessions
            prefs[KEY_WIDGET_SHOW_EXTRA_METRICS] = showExtraMetrics
        }
    }

    suspend fun saveError(context: Context, message: String) {
        context.applicationContext.dashboardDataStore.edit { prefs ->
            prefs[KEY_LAST_ERROR] = message
        }
    }
}
