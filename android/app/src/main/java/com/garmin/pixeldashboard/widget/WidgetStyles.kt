package com.garmin.pixeldashboard.widget

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.graphics.Color
import androidx.glance.GlanceId
import androidx.glance.action.Action
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionStartActivity as actionStartIntent
import androidx.glance.unit.ColorProvider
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

object WidgetPalette {
    val BgCard = Color(0xFF0B1120)
    val BgTile = Color(0xFF141E33)
    val BgPill = Color(0xFF1E293B)
    val TrackBg = Color(0xFF24324A)

    val TextPrimary = Color(0xFFF8FAFC)
    val TextSecondary = Color(0xFF94A3B8)
    val TextMuted = Color(0xFF64748B)

    val Cyan = Color(0xFF38BDF8)
    val Emerald = Color(0xFF34D399)
    val Amber = Color(0xFFFBBF24)
    val Coral = Color(0xFFFB7185)
    val Violet = Color(0xFFA78BFA)

    fun readinessColor(score: Int?): Color = when {
        score == null -> TextSecondary
        score >= 75 -> Emerald
        score >= 50 -> Cyan
        score >= 25 -> Amber
        else -> Coral
    }

    fun statusColor(status: String): Color = when (status.lowercase()) {
        "productive", "peaking" -> Emerald
        "maintaining", "recovery" -> Cyan
        "unproductive", "detraining" -> Amber
        "overreaching", "strained" -> Coral
        else -> TextSecondary
    }

    fun acwrColor(acwrStatus: String): Color = when (acwrStatus.uppercase()) {
        "OPTIMAL" -> Emerald
        "LOW" -> Cyan
        "HIGH" -> Amber
        "VERY_HIGH" -> Coral
        else -> TextSecondary
    }

    fun bandColor(status: String): Color = when (status.lowercase()) {
        "within" -> Emerald
        "below" -> Amber
        "above" -> Coral
        else -> Cyan
    }

    fun verdictColor(verdict: String): Color = when (verdict.lowercase()) {
        "go" -> Emerald
        "easy", "light" -> Amber
        else -> Coral
    }

    fun cp(color: Color): ColorProvider = ColorProvider(color)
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
