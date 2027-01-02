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
import androidx.glance.color.ColorProvider
import androidx.glance.unit.ColorProvider as GlanceColorProvider
import com.garmin.pixeldashboard.data.DashboardRepository
import com.garmin.pixeldashboard.ui.MainActivity

object GarminAppLauncher {
    const val GARMIN_CONNECT_PACKAGE = "com.garmin.android.apps.connectmobile"
    const val EXTRA_OPEN_GARMIN_URL = "extra_open_garmin_url"

    private val ACTIVITY_PATH_REGEX = Regex("/activity/\\d+")

    fun openInGarminConnect(context: Context, url: String? = null, forceWeb: Boolean = false): String {
        val trimmedUrl = url?.trim()?.takeIf { it.isNotEmpty() }
        val safeUrl = if (trimmedUrl != null) {
            val parsed = runCatching { Uri.parse(trimmedUrl) }.getOrNull()
            val scheme = parsed?.scheme?.lowercase()
            val host = parsed?.host?.lowercase()
            val isGarminHttps = scheme == "https" && host != null &&
                (host == "connect.garmin.com" || host.endsWith(".garmin.com"))
            if (!isGarminHttps) {
                return "Blocked non-Garmin URL."
            }
            trimmedUrl
        } else {
            null
        }

        val pm = context.packageManager
        if (!forceWeb) {
            if (safeUrl != null && ACTIVITY_PATH_REGEX.containsMatchIn(safeUrl)) {
                val activityIntent = Intent(Intent.ACTION_VIEW, Uri.parse(safeUrl)).apply {
                    setPackage(GARMIN_CONNECT_PACKAGE)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                if (activityIntent.resolveActivity(pm) != null) {
                    return runCatching {
                        context.startActivity(activityIntent)
                        "Opened activity in Garmin Connect app."
                    }.getOrElse { "Could not open Garmin Connect activity." }
                }
            }

            val launchIntent = pm.getLaunchIntentForPackage(GARMIN_CONNECT_PACKAGE)
            if (launchIntent != null) {
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                return runCatching {
                    context.startActivity(launchIntent)
                    "Opened Garmin Connect app — watch sync starting."
                }.getOrElse { "Could not launch Garmin Connect app." }
            }
        }

        if (safeUrl != null) {
            val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse(safeUrl)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            return runCatching {
                context.startActivity(webIntent)
                "Opened Garmin Connect in browser."
            }.getOrElse { "Could not open Garmin Connect link." }
        }

        return "Garmin Connect app is not installed on this device."
    }
}

object DeepLinks {
    const val EXTRA_SECTION = "extra_detail_section"
    const val SECTION_READINESS = "readiness"
    const val SECTION_VO2MAX = "vo2max"
    const val SECTION_SENSORS = "sensors"
    const val SECTION_LOAD = "load"
    const val SECTION_RUN = "run"
    const val SECTION_STRENGTH = "strength"

    val KEY_SECTION = ActionParameters.Key<String>(EXTRA_SECTION)
    val KEY_OPEN_GARMIN_URL = ActionParameters.Key<String>(GarminAppLauncher.EXTRA_OPEN_GARMIN_URL)

    fun openSection(section: String): Action =
        actionStartActivity<MainActivity>(actionParametersOf(KEY_SECTION to section))

    fun openGarminActivity(activityId: Long?, fallbackSection: String): Action {
        if (activityId == null) return openSection(fallbackSection)
        return actionStartActivity<MainActivity>(
            actionParametersOf(KEY_OPEN_GARMIN_URL to "https://connect.garmin.com/modern/activity/$activityId")
        )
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
    val onAccentButton: Color,
    val bentoEmeraldBg: Color,
    val bentoBlueBg: Color,
    val bentoAmberBg: Color,
    val dockBg: Color,
    val dockBorder: Color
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
    bgCard = Color(0xFF0D0F12),
    bgTile = Color(0xFF181C22),
    bgPill = Color(0xFF20262F),
    trackBg = Color(0xFF262E3A),
    textPrimary = Color(0xFFF3F6FA),
    textSecondary = Color(0xFFA4B0C0),
    textMuted = Color(0xFF7C8797),
    cyan = Color(0xFF60A5FA),
    emerald = Color(0xFF34D399),
    amber = Color(0xFFFBBF24),
    coral = Color(0xFFFB7185),
    violet = Color(0xFFA78BFA),
    aiBg = Color(0xFF172336),
    onAccentButton = Color(0xFF061510),
    bentoEmeraldBg = Color(0xFF132622),
    bentoBlueBg = Color(0xFF172336),
    bentoAmberBg = Color(0xFF292214),
    dockBg = Color(0xFF1C222B),
    dockBorder = Color(0xFF2A3342)
)

val LightAppColors = AppColors(
    isDark = false,
    bgCard = Color(0xFFF8FAFC),
    bgTile = Color(0xFFFFFFFF),
    bgPill = Color(0xFFEEF2F7),
    trackBg = Color(0xFFE2E8F0),
    textPrimary = Color(0xFF0F172A),
    textSecondary = Color(0xFF475569),
    textMuted = Color(0xFF64748B),
    cyan = Color(0xFF2563EB),
    emerald = Color(0xFF059669),
    amber = Color(0xFFD97706),
    coral = Color(0xFFE11D48),
    violet = Color(0xFF7C3AED),
    aiBg = Color(0xFFEFF6FF),
    onAccentButton = Color(0xFFFFFFFF),
    bentoEmeraldBg = Color(0xFFECFDF5),
    bentoBlueBg = Color(0xFFEFF6FF),
    bentoAmberBg = Color(0xFFFFF7ED),
    dockBg = Color(0xFFFFFFFF),
    dockBorder = Color(0xFFE2E8F0)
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

    fun resolveAccent(accentKey: String): GlanceColorProvider = when (accentKey.lowercase()) {
        "emerald" -> Emerald
        "cyan" -> Cyan
        "amber" -> Amber
        "coral" -> Coral
        "violet" -> Violet
        else -> TextSecondary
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
