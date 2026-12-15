package com.garmin.pixeldashboard.data

import android.content.Context
import androidx.glance.appwidget.updateAll
import com.garmin.pixeldashboard.widget.GarminCompactWidget
import com.garmin.pixeldashboard.widget.GarminFullWidget
import com.garmin.pixeldashboard.worker.DashboardSyncWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.time.ZoneId
import java.util.concurrent.TimeUnit

sealed class LoginOutcome {
    data class Success(val email: String, val snapshot: DashboardSnapshot?) : LoginOutcome()
    data class MfaRequired(val mfaTicket: String) : LoginOutcome()
    data class Error(val message: String) : LoginOutcome()
}

object DashboardRepository {
    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .build()
    }

    private fun localTzId(): String =
        runCatching { ZoneId.systemDefault().id }.getOrDefault("UTC")

    suspend fun loginWithGarmin(
        context: Context,
        email: String,
        password: String,
        customServerUrl: String = ""
    ): LoginOutcome = withContext(Dispatchers.IO) {
        val state = DashboardStore.getState(context)
        val baseUrl = customServerUrl.trim().trimEnd('/').ifBlank { state.config.effectiveServerUrl() }
        if (baseUrl.isBlank()) {
            return@withContext LoginOutcome.Error("Backend URL is not configured.")
        }

        val payload = DashboardStore.json.encodeToString(
            LoginRequest(email = email.trim(), password = password, tz = localTzId())
        )
        val request = Request.Builder()
            .url("$baseUrl/api/auth/login")
            .post(payload.toRequestBody(JSON_MEDIA))
            .build()

        runCatching {
            httpClient.newCall(request).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                val parsed = runCatching {
                    DashboardStore.json.decodeFromString<AuthResponse>(body)
                }.getOrNull()

                if (!resp.isSuccessful) {
                    val msg = parsed?.detail ?: "Login failed (HTTP ${resp.code})"
                    return@use LoginOutcome.Error(msg)
                }

                when (parsed?.status) {
                    "mfa_required" -> {
                        val ticket = parsed.mfaTicket.orEmpty()
                        if (ticket.isBlank()) LoginOutcome.Error("MFA requested but missing ticket.")
                        else LoginOutcome.MfaRequired(ticket)
                    }
                    "ok" -> {
                        val token = parsed.sessionToken.orEmpty()
                        if (token.isBlank()) return@use LoginOutcome.Error("Missing session token.")
                        DashboardStore.saveAuthSession(
                            context = context,
                            sessionToken = token,
                            email = parsed.email ?: email.trim(),
                            customServerUrl = customServerUrl.trim(),
                            initialSnapshot = parsed.dashboard
                        )
                        DashboardSyncWorker.schedulePeriodic(context, state.config.refreshMinutes)
                        refreshAllWidgets(context)
                        LoginOutcome.Success(parsed.email ?: email.trim(), parsed.dashboard)
                    }
                    else -> LoginOutcome.Error(parsed?.detail ?: "Unexpected login response.")
                }
            }
        }.getOrElse { ex ->
            LoginOutcome.Error(ex.message ?: "Network error while connecting to Garmin.")
        }
    }

    suspend fun verifyMfaCode(
        context: Context,
        mfaTicket: String,
        code: String,
        email: String,
        customServerUrl: String = ""
    ): LoginOutcome = withContext(Dispatchers.IO) {
        val state = DashboardStore.getState(context)
        val baseUrl = customServerUrl.trim().trimEnd('/').ifBlank { state.config.effectiveServerUrl() }

        val payload = DashboardStore.json.encodeToString(
            MfaRequest(mfaTicket = mfaTicket, code = code.trim(), tz = localTzId())
        )
        val request = Request.Builder()
            .url("$baseUrl/api/auth/mfa")
            .post(payload.toRequestBody(JSON_MEDIA))
            .build()

        runCatching {
            httpClient.newCall(request).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                val parsed = runCatching {
                    DashboardStore.json.decodeFromString<AuthResponse>(body)
                }.getOrNull()

                if (!resp.isSuccessful || parsed?.status != "ok") {
                    val msg = parsed?.detail ?: "Verification failed (HTTP ${resp.code})"
                    return@use LoginOutcome.Error(msg)
                }

                val token = parsed.sessionToken.orEmpty()
                if (token.isBlank()) return@use LoginOutcome.Error("Missing session token.")
                DashboardStore.saveAuthSession(
                    context = context,
                    sessionToken = token,
                    email = parsed.email ?: email.trim(),
                    customServerUrl = customServerUrl.trim(),
                    initialSnapshot = parsed.dashboard
                )
                DashboardSyncWorker.schedulePeriodic(context, state.config.refreshMinutes)
                refreshAllWidgets(context)
                LoginOutcome.Success(parsed.email ?: email.trim(), parsed.dashboard)
            }
        }.getOrElse { ex ->
            LoginOutcome.Error(ex.message ?: "Network error during verification.")
        }
    }

    suspend fun logout(context: Context) = withContext(Dispatchers.IO) {
        val state = DashboardStore.getState(context)
        val baseUrl = state.config.effectiveServerUrl()
        val token = state.config.sessionToken
        if (baseUrl.isNotBlank() && token.isNotBlank()) {
            runCatching {
                val req = Request.Builder()
                    .url("$baseUrl/api/auth/logout")
                    .addHeader("Authorization", "Bearer $token")
                    .post("{}".toRequestBody(JSON_MEDIA))
                    .build()
                httpClient.newCall(req).execute().close()
            }
        }
        DashboardStore.clearSession(context)
        refreshAllWidgets(context)
    }

    suspend fun syncAndRefreshWidgets(
        context: Context,
        forceLive: Boolean = false
    ): Result<DashboardSnapshot> = withContext(Dispatchers.IO) {
        val state = DashboardStore.getState(context)
        val baseUrl = state.config.effectiveServerUrl()
        if (baseUrl.isBlank()) {
            val err = "Backend URL is not configured."
            DashboardStore.saveError(context, err)
            refreshAllWidgets(context)
            return@withContext Result.failure(IllegalStateException(err))
        }

        if (!state.config.isSignedIn()) {
            val err = "Sign in with Garmin to sync live stats."
            DashboardStore.saveError(context, err)
            refreshAllWidgets(context)
            return@withContext Result.failure(IllegalStateException(err))
        }

        val endpoint = buildString {
            append(baseUrl)
            append("/api/dashboard")
            if (forceLive) append("?force=true")
        }

        val reqBuilder = Request.Builder()
            .url(endpoint)
            .addHeader("X-Timezone", localTzId())
            .get()

        if (state.config.sessionToken.isNotBlank()) {
            reqBuilder.addHeader("Authorization", "Bearer ${state.config.sessionToken}")
        } else if (state.config.apiKey.isNotBlank()) {
            reqBuilder.addHeader("X-API-Key", state.config.apiKey)
        }

        val result = runCatching {
            httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                val bodyStr = resp.body?.string().orEmpty()
                if (resp.code == 401 && bodyStr.contains("garmin_session_expired")) {
                    DashboardStore.clearSession(context, "Garmin session expired — please sign in again.")
                    error("Garmin session expired — please sign in again.")
                }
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
