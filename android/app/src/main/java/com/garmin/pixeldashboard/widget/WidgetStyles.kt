package com.garmin.pixeldashboard.widget

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.glance.GlanceId
import androidx.glance.action.Action
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionStartActivity as actionStartIntent
import androidx.glance.color.ColorProvider
import androidx.glance.unit.ColorProvider as GlanceColorProvider
import com.garmin.pixeldashboard.data.DashboardRepository
import com.garmin.pixeldashboard.ui.MainActivity

object DeepLinks {
    const val EXTRA_SECTION = "extra_detail_section"
    const val SECTION_READINESS = "readiness"
    const val SECTION_VO2MAX = "vo2max"
    const val SECTION_SENSORS = "sensors"
    const val SECTION_LOAD = "load"
    const val SECTION_RUN = "run"
    const val SECTION_STRENGTH = "strength"

    val KEY_SECTION = ActionParameters.Key<String>(EXTRA_SECTION)

    fun openSection(section: String): Action =
        actionStartActivity<MainActivity>(actionParametersOf(KEY_SECTION to section))

    fun openGarminActivity(activityId: Long?, fallbackSection: String): Action {
        if (activityId == null) return openSection(fallbackSection)
        val intent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("https://connect.garmin.com/modern/activity/$activityId")
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return actionStartIntent(intent)
    }
}

/**
 * Adaptive Light/Dark palette for the Compose companion app.
 */
data class AppColors(
    val isDark: Boolean,
    val bgCard: Color,
    val bgTile: Color,
    val bgPill: Color,
    val trackBg: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val cyan: Color,
    val emerald: Color,
    val amber: Color,
    val coral: Color,
    val violet: Color,
    val aiBg: Color,
    val onAccentButton: Color
) {
    fun readinessColor(score: Int?): Color = when {
        score == null -> textSecondary
        score >= 75 -> emerald
        score >= 50 -> cyan
        score >= 25 -> amber
        else -> coral
    }

    fun statusColor(status: String): Color = when (status.lowercase()) {
        "productive", "peaking" -> emerald
        "maintaining", "recovery" -> cyan
        "unproductive", "detraining" -> amber
        "overreaching", "strained" -> coral
        else -> textSecondary
    }

    fun acwrColor(acwrStatus: String): Color = when (acwrStatus.uppercase()) {
        "OPTIMAL" -> emerald
        "LOW" -> cyan
        "HIGH" -> amber
        "VERY_HIGH" -> coral
        else -> textSecondary
    }

    fun bandColor(status: String): Color = when (status.lowercase()) {
        "within" -> emerald
        "below" -> amber
        "above" -> coral
        else -> cyan
    }

    fun verdictColor(verdict: String): Color = when (verdict.lowercase()) {
        "go" -> emerald
        "easy", "light" -> amber
        else -> coral
    }
}

val DarkAppColors = AppColors(
    isDark = true,
    bgCard = Color(0xFF0B1120),
    bgTile = Color(0xFF141E33),
    bgPill = Color(0xFF1E293B),
    trackBg = Color(0xFF24324A),
    textPrimary = Color(0xFFF8FAFC),
    textSecondary = Color(0xFF94A3B8),
    textMuted = Color(0xFF64748B),
    cyan = Color(0xFF38BDF8),
    emerald = Color(0xFF34D399),
    amber = Color(0xFFFBBF24),
    coral = Color(0xFFFB7185),
    violet = Color(0xFFA78BFA),
    aiBg = Color(0xFF172642),
    onAccentButton = Color(0xFF0B1120)
)

val LightAppColors = AppColors(
    isDark = false,
    bgCard = Color(0xFFF2F6FC),
    bgTile = Color(0xFFFFFFFF),
    bgPill = Color(0xFFE6EEF8),
    trackBg = Color(0xFFDCE5F2),
    textPrimary = Color(0xFF0F172A),
    textSecondary = Color(0xFF475569),
    textMuted = Color(0xFF64748B),
    cyan = Color(0xFF0284C7),
    emerald = Color(0xFF059669),
    amber = Color(0xFFD97706),
    coral = Color(0xFFE11D48),
    violet = Color(0xFF7C3AED),
    aiBg = Color(0xFFE5F2FE),
    onAccentButton = Color(0xFFFFFFFF)
)

val LocalAppColors = staticCompositionLocalOf { DarkAppColors }

/**
 * Automatic Day/Night ColorProviders for Jetpack Glance Home & Lock Screen widgets.
 * Android switches between day and night automatically when the Pixel theme changes.
 */
object WidgetPalette {
    val BgCard: GlanceColorProvider = ColorProvider(day = LightAppColors.bgCard, night = DarkAppColors.bgCard)
    val BgTile: GlanceColorProvider = ColorProvider(day = LightAppColors.bgTile, night = DarkAppColors.bgTile)
    val BgAi: GlanceColorProvider = ColorProvider(day = LightAppColors.aiBg, night = DarkAppColors.aiBg)
    val BgPill: GlanceColorProvider = ColorProvider(day = LightAppColors.bgPill, night = DarkAppColors.bgPill)
    val TrackBg: GlanceColorProvider = ColorProvider(day = LightAppColors.trackBg, night = DarkAppColors.trackBg)

    val TextPrimary: GlanceColorProvider = ColorProvider(day = LightAppColors.textPrimary, night = DarkAppColors.textPrimary)
    val TextSecondary: GlanceColorProvider = ColorProvider(day = LightAppColors.textSecondary, night = DarkAppColors.textSecondary)
    val TextMuted: GlanceColorProvider = ColorProvider(day = LightAppColors.textMuted, night = DarkAppColors.textMuted)

    val Cyan: GlanceColorProvider = ColorProvider(day = LightAppColors.cyan, night = DarkAppColors.cyan)
    val Emerald: GlanceColorProvider = ColorProvider(day = LightAppColors.emerald, night = DarkAppColors.emerald)
    val Amber: GlanceColorProvider = ColorProvider(day = LightAppColors.amber, night = DarkAppColors.amber)
    val Coral: GlanceColorProvider = ColorProvider(day = LightAppColors.coral, night = DarkAppColors.coral)
    val Violet: GlanceColorProvider = ColorProvider(day = LightAppColors.violet, night = DarkAppColors.violet)

    fun readinessColor(score: Int?): GlanceColorProvider = when {
        score == null -> TextSecondary
        score >= 75 -> Emerald
        score >= 50 -> Cyan
        score >= 25 -> Amber
        else -> Coral
    }

    fun statusColor(status: String): GlanceColorProvider = when (status.lowercase()) {
        "productive", "peaking" -> Emerald
        "maintaining", "recovery" -> Cyan
        "unproductive", "detraining" -> Amber
        "overreaching", "strained" -> Coral
        else -> TextSecondary
    }

    fun acwrColor(acwrStatus: String): GlanceColorProvider = when (acwrStatus.uppercase()) {
        "OPTIMAL" -> Emerald
        "LOW" -> Cyan
        "HIGH" -> Amber
        "VERY_HIGH" -> Coral
        else -> TextSecondary
    }

    fun bandColor(status: String): GlanceColorProvider = when (status.lowercase()) {
        "within" -> Emerald
        "below" -> Amber
        "above" -> Coral
        else -> Cyan
    }

    fun verdictColor(verdict: String): GlanceColorProvider = when (verdict.lowercase()) {
        "go" -> Emerald
        "easy", "light" -> Amber
        else -> Coral
    }
}

class RefreshActionCallback : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        DashboardRepository.syncAndRefreshWidgets(context, forceLive = true)
    }
}
