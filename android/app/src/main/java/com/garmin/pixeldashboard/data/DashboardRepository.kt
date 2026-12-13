package com.garmin.pixeldashboard.data

import android.content.Context
import androidx.glance.appwidget.updateAll
import com.garmin.pixeldashboard.widget.GarminCompactWidget
import com.garmin.pixeldashboard.widget.GarminFullWidget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

object DashboardRepository {
    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(35, TimeUnit.SECONDS)
            .build()
    }

    suspend fun syncAndRefreshWidgets(
        context: Context,
        forceLive: Boolean = false
    ): Result<DashboardSnapshot> = withContext(Dispatchers.IO) {
        val state = DashboardStore.getState(context)
        val baseUrl = state.config.serverUrl.trim().trimEnd('/')
        if (baseUrl.isBlank()) {
            val err = "Set your Garmin backend URL in the app first."
            DashboardStore.saveError(context, err)
            refreshAllWidgets(context)
            return@withContext Result.failure(IllegalStateException(err))
        }

        val endpoint = buildString {
            append(baseUrl)
            append("/api/dashboard")
            if (forceLive) append("?force=true")
        }

        val reqBuilder = Request.Builder().url(endpoint).get()
        if (state.config.apiKey.isNotBlank()) {
            reqBuilder.addHeader("X-API-Key", state.config.apiKey)
        }

        val result = runCatching {
            httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                val bodyStr = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    error("HTTP ${resp.code}: ${bodyStr.take(140)}")
                }
                DashboardStore.json.decodeFromString<DashboardSnapshot>(bodyStr)
            }
        }

        result.fold(
            onSuccess = { snapshot ->
                DashboardStore.saveSnapshot(context, snapshot)
                refreshAllWidgets(context)
                Result.success(snapshot)
            },
            onFailure = { ex ->
                DashboardStore.saveError(context, ex.message ?: "Sync failed")
                refreshAllWidgets(context)
                Result.failure(ex)
            }
        )
    }

    suspend fun refreshAllWidgets(context: Context) {
        runCatching { GarminFullWidget().updateAll(context) }
        runCatching { GarminCompactWidget().updateAll(context) }
    }
}
