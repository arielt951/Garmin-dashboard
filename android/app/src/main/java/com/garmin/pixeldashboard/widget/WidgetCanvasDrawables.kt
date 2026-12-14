package com.garmin.pixeldashboard.widget

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb

object WidgetCanvasDrawables {

    fun isDarkTheme(context: Context): Boolean {
        val mode = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return mode == Configuration.UI_MODE_NIGHT_YES
    }

    fun resolvedColors(context: Context): AppColors =
        if (isDarkTheme(context)) DarkAppColors else LightAppColors

    fun renderRingBitmap(
        context: Context,
        progressFraction: Float,
        ringColor: Color,
        trackColor: Color,
        valueText: String,
        subText: String = "",
        sizeDp: Float = 56f,
        strokeDp: Float = 5.5f
    ): Bitmap {
        val density = context.resources.displayMetrics.density.coerceAtLeast(2f)
        val sizePx = (sizeDp * density).toInt().coerceAtLeast(80)
        val strokePx = strokeDp * density
        val pad = strokePx / 2f + density

        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val rect = RectF(pad, pad, sizePx - pad, sizePx - pad)

        val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = strokePx
            color = trackColor.toArgb()
            strokeCap = Paint.Cap.ROUND
        }
        canvas.drawOval(rect, trackPaint)

        val sweep = (progressFraction.coerceIn(0f, 1f)) * 360f
        if (sweep > 0.5f) {
            val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = strokePx
                color = ringColor.toArgb()
                strokeCap = Paint.Cap.ROUND
            }
            canvas.drawArc(rect, -90f, sweep, false, arcPaint)
        }

        val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ringColor.toArgb()
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = (if (valueText.length >= 4) sizeDp * 0.25f else sizeDp * 0.30f) * density
        }

        val cx = sizePx / 2f
        if (subText.isBlank()) {
            val fm = valuePaint.fontMetrics
            val cy = sizePx / 2f - (fm.ascent + fm.descent) / 2f
            canvas.drawText(valueText, cx, cy, valuePaint)
        } else {
            val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = resolvedColors(context).textMuted.toArgb()
                textAlign = Paint.Align.CENTER
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textSize = (sizeDp * 0.145f) * density
            }
            val valY = sizePx * 0.52f
            val subY = sizePx * 0.72f
            canvas.drawText(valueText, cx, valY, valuePaint)
            canvas.drawText(subText, cx, subY, subPaint)
        }

        return bitmap
    }

    fun renderOptimalLoadBarBitmap(
        context: Context,
        acuteLoad: Int?,
        optMin: Int?,
        optMax: Int?,
        markerColor: Color,
        optimalColor: Color,
        highColor: Color,
        trackColor: Color,
        tileBgColor: Color,
        widthDp: Float = 260f,
        heightDp: Float = 16f
    ): Bitmap {
        val density = context.resources.displayMetrics.density.coerceAtLeast(2f)
        val w = (widthDp * density).toInt().coerceAtLeast(200)
        val h = (heightDp * density).toInt().coerceAtLeast(24)

        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val barH = 7f * density
        val cy = h / 2f
        val leftPad = 6f * density
        val rightPad = 6f * density
        val barW = w - leftPad - rightPad
        val barTop = cy - barH / 2f
        val barBottom = cy + barH / 2f
        val radius = barH / 2f

        val minVal = (optMin ?: 180).toFloat()
        val maxVal = (optMax ?: 380).toFloat().coerceAtLeast(minVal + 50f)
        val acute = (acuteLoad ?: 0).toFloat()
        val scaleMax = maxOf(maxVal * 1.45f, acute * 1.12f, 450f)

        // Base track
        val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = trackColor.toArgb() }
        canvas.drawRoundRect(RectF(leftPad, barTop, leftPad + barW, barBottom), radius, radius, trackPaint)

        // Optimal green zone
        val optStart = leftPad + (minVal / scaleMax).coerceIn(0f, 1f) * barW
        val optEnd = leftPad + (maxVal / scaleMax).coerceIn(0f, 1f) * barW
        val optPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = optimalColor.copy(alpha = 0.48f).toArgb()
        }
        canvas.drawRoundRect(RectF(optStart, barTop, optEnd, barBottom), radius, radius, optPaint)

        // High zone highlight
        val highPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = highColor.copy(alpha = 0.25f).toArgb()
        }
        canvas.drawRoundRect(RectF(optEnd, barTop, leftPad + barW, barBottom), radius, radius, highPaint)

        // Glowing live marker pin
        if (acuteLoad != null) {
            val markerX = leftPad + (acute / scaleMax).coerceIn(0.02f, 0.98f) * barW
            val outerR = 6.2f * density
            val innerR = 4.4f * density

            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = tileBgColor.toArgb() }
            val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = markerColor.toArgb() }
            canvas.drawCircle(markerX, cy, outerR, borderPaint)
            canvas.drawCircle(markerX, cy, innerR, dotPaint)
        }

        return bitmap
    }
}
