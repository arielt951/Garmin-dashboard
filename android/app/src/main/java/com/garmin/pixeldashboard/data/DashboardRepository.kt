package com.garmin.pixeldashboard.data

import android.content.Context
import androidx.glance.appwidget.updateAll
import com.garmin.pixeldashboard.BuildConfig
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
    data object InviteRequired : LoginOutcome()
    data class Error(val message: String) : LoginOutcome()
}

object DashboardRepository {
    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

    private fun validateBackendUrl(url: String): String? {
        val clean = url.trim().trimEnd('/')
        if (clean.isBlank()) return "Backend URL is not configured."
        val isHttps = clean.startsWith("https://", ignoreCase = true)
        val isDebugLocal = BuildConfig.DEBUG && (
            clean.startsWith("http://localhost", ignoreCase = true) ||
                clean.startsWith("http://127.0.0.1", ignoreCase = true) ||
                clean.startsWith("http://10.0.2.2", ignoreCase = true)
            )
        if (!isHttps && !isDebugLocal) {
            return "Backend URL must use HTTPS to protect your Garmin credentials."
        }
        return null
    }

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
        customServerUrl: String = "",
        inviteCode: String = ""
    ): LoginOutcome = withContext(Dispatchers.IO) {
        val state = DashboardStore.getState(context)
        val baseUrl = customServerUrl.trim().trimEnd('/').ifBlank { state.config.effectiveServerUrl() }
        validateBackendUrl(baseUrl)?.let { err ->
            return@withContext LoginOutcome.Error(err)
        }

        val payload = DashboardStore.json.encodeToString(
            LoginRequest(
                email = email.trim(),
                password = password,
                tz = localTzId(),
                inviteCode = inviteCode.trim().ifBlank { null }
            )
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
                    if (resp.code == 403 && (parsed?.detail == "invite_code_required" || body.contains("invite_code_required"))) {
                        return@use LoginOutcome.InviteRequired
                    }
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
        validateBackendUrl(baseUrl)?.let { err ->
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

    private fun Request.Builder.withAuthHeaders(config: DashboardConfig): Request.Builder {
        addHeader("X-Timezone", localTzId())
        if (config.sessionToken.isNotBlank()) {
            addHeader("Authorization", "Bearer ${config.sessionToken}")
        } else if (config.apiKey.isNotBlank()) {
            addHeader("X-API-Key", config.apiKey)
        }
        return this
    }

    suspend fun fetchCoachPlan(
        context: Context,
        force: Boolean = false
    ): Result<CoachPlan> = withContext(Dispatchers.IO) {
        val state = DashboardStore.getState(context)
        val baseUrl = state.config.effectiveServerUrl()
        if (baseUrl.isBlank() || !state.config.isSignedIn()) {
            return@withContext Result.failure(IllegalStateException("Sign in with Garmin first."))
        }
        val url = if (force) "$baseUrl/api/coach/plan?force=true" else "$baseUrl/api/coach/plan"
        val req = Request.Builder()
            .url(url)
            .withAuthHeaders(state.config)
            .get()
            .build()

        runCatching {
            httpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (resp.code == 401 && body.contains("garmin_session_expired")) {
                    DashboardStore.clearSession(context, "Garmin session expired — please sign in again.")
                    error("Garmin session expired — please sign in again.")
                }
                if (!resp.isSuccessful) {
                    error("Coach API HTTP ${resp.code}: ${body.take(140)}")
                }
                DashboardStore.json.decodeFromString<CoachPlan>(body)
            }
        }.onSuccess { plan ->
            DashboardStore.saveCoachPlan(context, plan)
        }
    }

    suspend fun refineCoachPlan(
        context: Context,
        feedback: String,
        target: String = "both"
    ): Result<CoachPlan> = withContext(Dispatchers.IO) {
        val state = DashboardStore.getState(context)
        val baseUrl = state.config.effectiveServerUrl()
        if (baseUrl.isBlank() || !state.config.isSignedIn()) {
            return@withContext Result.failure(IllegalStateException("Sign in with Garmin first."))
        }
        val payload = DashboardStore.json.encodeToString(
            RefineCoachRequest(feedback = feedback.trim(), target = target)
        )
        val req = Request.Builder()
            .url("$baseUrl/api/coach/refine")
            .withAuthHeaders(state.config)
            .post(payload.toRequestBody(JSON_MEDIA))
            .build()

        runCatching {
            httpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (resp.code == 401 && body.contains("garmin_session_expired")) {
                    DashboardStore.clearSession(context, "Garmin session expired — please sign in again.")
                    error("Garmin session expired — please sign in again.")
                }
                if (!resp.isSuccessful) {
                    error("Refine failed (HTTP ${resp.code}): ${body.take(140)}")
                }
                DashboardStore.json.decodeFromString<CoachPlan>(body)
            }
        }.onSuccess { plan ->
            DashboardStore.saveCoachPlan(context, plan)
        }
    }

    suspend fun updateTrainingProfile(
        context: Context,
        update: TrainingProfileUpdateRequest
    ): Result<TrainingProfile> = withContext(Dispatchers.IO) {
        val state = DashboardStore.getState(context)
        val baseUrl = state.config.effectiveServerUrl()
        if (baseUrl.isBlank() || !state.config.isSignedIn()) {
            return@withContext Result.failure(IllegalStateException("Sign in with Garmin first."))
        }
        val payload = DashboardStore.json.encodeToString(update)
        val req = Request.Builder()
            .url("$baseUrl/api/training-profile")
            .withAuthHeaders(state.config)
            .put(payload.toRequestBody(JSON_MEDIA))
            .build()

        runCatching {
            httpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    error("Profile update failed (HTTP ${resp.code}): ${body.take(140)}")
                }
                DashboardStore.json.decodeFromString<TrainingProfile>(body)
            }
        }.onSuccess { profile ->
            DashboardStore.saveTrainingProfile(context, profile)
        }
    }

    suspend fun pushWorkoutToGarmin(
        context: Context,
        workoutType: String
    ): Result<PushWorkoutResponse> = withContext(Dispatchers.IO) {
        val state = DashboardStore.getState(context)
        val baseUrl = state.config.effectiveServerUrl()
        if (baseUrl.isBlank() || !state.config.isSignedIn()) {
            return@withContext Result.failure(IllegalStateException("Sign in with Garmin first."))
        }
        val payload = DashboardStore.json.encodeToString(
            PushWorkoutRequest(workoutType = workoutType)
        )
        val req = Request.Builder()
            .url("$baseUrl/api/coach/push-workout")
            .withAuthHeaders(state.config)
            .post(payload.toRequestBody(JSON_MEDIA))
            .build()

        runCatching {
            httpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                val parsed = runCatching {
                    DashboardStore.json.decodeFromString<PushWorkoutResponse>(body)
                }.getOrNull()
                if (!resp.isSuccessful) {
                    error(parsed?.detail ?: "Upload failed (HTTP ${resp.code}): ${body.take(140)}")
                }
                parsed ?: error("Unexpected Garmin upload response.")
            }
        }
    }

    suspend fun fetchTrendsReport(
        context: Context,
        range: String = "7d",
        force: Boolean = false
    ): Result<TrendsReport> = withContext(Dispatchers.IO) {
        val state = DashboardStore.getState(context)
        val baseUrl = state.config.effectiveServerUrl()
        if (baseUrl.isBlank() || !state.config.isSignedIn()) {
            return@withContext Result.failure(IllegalStateException("Sign in with Garmin first."))
        }
        val url = buildString {
            append(baseUrl)
            append("/api/trends?range=").append(range)
            if (force) append("&force=true")
        }
        val req = Request.Builder()
            .url(url)
            .withAuthHeaders(state.config)
            .get()
            .build()

        runCatching {
            httpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (resp.code == 401 && body.contains("garmin_session_expired")) {
                    DashboardStore.clearSession(context, "Garmin session expired — please sign in again.")
                    error("Garmin session expired — please sign in again.")
                }
                if (!resp.isSuccessful) {
                    error("Trends HTTP ${resp.code}: ${body.take(140)}")
                }
                DashboardStore.json.decodeFromString<TrendsReport>(body)
            }
        }
    }

    suspend fun fetchStrengthProgression(
        context: Context,
        range: String = "12m",
        force: Boolean = false
    ): Result<StrengthProgressionReport> = withContext(Dispatchers.IO) {
        val state = DashboardStore.getState(context)
        val baseUrl = state.config.effectiveServerUrl()
        if (baseUrl.isBlank() || !state.config.isSignedIn()) {
            return@withContext Result.failure(IllegalStateException("Sign in with Garmin first."))
        }
        val url = buildString {
            append(baseUrl)
            append("/api/strength/progression?range=").append(range)
            if (force) append("&force=true")
        }
        val req = Request.Builder()
            .url(url)
            .withAuthHeaders(state.config)
            .get()
            .build()

        runCatching {
            httpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    error("Progression HTTP ${resp.code}: ${body.take(140)}")
                }
                DashboardStore.json.decodeFromString<StrengthProgressionReport>(body)
            }
        }
    }

    suspend fun updateStrengthSets(
        context: Context,
        activityId: Long,
        edits: List<StrengthSetEditItem>
    ): Result<StrengthSetsUpdateResponse> = withContext(Dispatchers.IO) {
        val state = DashboardStore.getState(context)
        val baseUrl = state.config.effectiveServerUrl()
        if (baseUrl.isBlank() || !state.config.isSignedIn()) {
            return@withContext Result.failure(IllegalStateException("Sign in with Garmin first."))
        }
        val payload = DashboardStore.json.encodeToString(StrengthSetsUpdateRequest(sets = edits))
        val req = Request.Builder()
            .url("$baseUrl/api/strength/$activityId/sets")
            .withAuthHeaders(state.config)
            .post(payload.toRequestBody(JSON_MEDIA))
            .build()

        runCatching {
            httpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                val parsed = runCatching {
                    DashboardStore.json.decodeFromString<StrengthSetsUpdateResponse>(body)
                }.getOrNull()
                if (!resp.isSuccessful) {
                    error(parsed?.detail ?: "Set update failed (HTTP ${resp.code}): ${body.take(140)}")
                }
                val ok = parsed ?: error("Unexpected set update response.")
                val snap = state.snapshot
                if (snap != null && ok.lastStrength != null) {
                    DashboardStore.saveSnapshot(context, snap.copy(lastStrength = ok.lastStrength))
                    refreshAllWidgets(context)
                }
                ok
            }
        }
    }

    suspend fun searchPlaces(
        context: Context,
        query: String,
        biasLat: Double? = null,
        biasLon: Double? = null
    ): Result<List<PlaceSearchItem>> = withContext(Dispatchers.IO) {
        val state = DashboardStore.getState(context)
        val baseUrl = state.config.effectiveServerUrl()
        validateBackendUrl(baseUrl)?.let { return@withContext Result.failure(IllegalStateException(it)) }
        val encoded = java.net.URLEncoder.encode(query.trim(), "UTF-8")
        val biasQuery = if (biasLat != null && biasLon != null) "&lat=$biasLat&lon=$biasLon" else ""
        val req = Request.Builder()
            .url("$baseUrl/api/routes/search?q=$encoded$biasQuery")
            .withAuthHeaders(state.config)
            .get()
            .build()
        runCatching {
            httpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("Search failed (HTTP ${resp.code})")
                DashboardStore.json.decodeFromString<PlaceSearchResponse>(body).results
            }
        }
    }

    suspend fun planRunningRoutes(
        context: Context,
        planReq: RoutePlanRequest
    ): Result<RoutePlanResponse> = withContext(Dispatchers.IO) {
        val state = DashboardStore.getState(context)
        val baseUrl = state.config.effectiveServerUrl()
        validateBackendUrl(baseUrl)?.let { return@withContext Result.failure(IllegalStateException(it)) }
        val payload = DashboardStore.json.encodeToString(planReq)
        val req = Request.Builder()
            .url("$baseUrl/api/routes/plan")
            .withAuthHeaders(state.config)
            .post(payload.toRequestBody(JSON_MEDIA))
            .build()
        runCatching {
            httpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                val parsed = runCatching {
                    DashboardStore.json.decodeFromString<RoutePlanResponse>(body)
                }.getOrNull()
                if (!resp.isSuccessful) {
                    error(parsed?.detail ?: "Route optimization failed (HTTP ${resp.code}): ${body.take(140)}")
                }
                parsed ?: error("Unexpected route response.")
            }
        }
    }

    suspend fun fetchSavedRunRoutes(
        context: Context,
        refresh: Boolean = false
    ): Result<SavedRunRoutesResponse> = withContext(Dispatchers.IO) {
        val state = DashboardStore.getState(context)
        val baseUrl = state.config.effectiveServerUrl()
        validateBackendUrl(baseUrl)?.let { return@withContext Result.failure(IllegalStateException(it)) }
        val url = if (refresh) "$baseUrl/api/routes/saved?refresh=true" else "$baseUrl/api/routes/saved"
        val req = Request.Builder()
            .url(url)
            .withAuthHeaders(state.config)
            .get()
            .build()
        runCatching {
            httpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (resp.code == 401 && body.contains("garmin_session_expired")) {
                    DashboardStore.clearSession(context, "Garmin session expired — please sign in again.")
                    error("Garmin session expired — please sign in again.")
                }
                val parsed = runCatching {
                    DashboardStore.json.decodeFromString<SavedRunRoutesResponse>(body)
                }.getOrNull()
                if (!resp.isSuccessful) {
                    error(parsed?.detail ?: "Saved routes sync failed (HTTP ${resp.code}): ${body.take(140)}")
                }
                parsed ?: error("Unexpected saved routes response.")
            }
        }
    }

    suspend fun fetchGarminRunHistory(
        context: Context,
        offset: Int = 0,
        limit: Int = 40,
        query: String = ""
    ): Result<GarminRunHistoryResponse> = withContext(Dispatchers.IO) {
        val state = DashboardStore.getState(context)
        val baseUrl = state.config.effectiveServerUrl()
        validateBackendUrl(baseUrl)?.let { return@withContext Result.failure(IllegalStateException(it)) }
        val encodedQ = java.net.URLEncoder.encode(query.trim(), "UTF-8")
        val url = "$baseUrl/api/routes/garmin-history?offset=$offset&limit=$limit&q=$encodedQ"
        val req = Request.Builder()
            .url(url)
            .withAuthHeaders(state.config)
            .get()
            .build()
        runCatching {
            httpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (resp.code == 401 && body.contains("garmin_session_expired")) {
                    DashboardStore.clearSession(context, "Garmin session expired — please sign in again.")
                    error("Garmin session expired — please sign in again.")
                }
                val parsed = runCatching {
                    DashboardStore.json.decodeFromString<GarminRunHistoryResponse>(body)
                }.getOrNull()
                if (!resp.isSuccessful) {
                    error(parsed?.detail ?: "Run history failed (HTTP ${resp.code}): ${body.take(140)}")
                }
                parsed ?: error("Unexpected Garmin history response.")
            }
        }
    }

    suspend fun addSavedRunRoute(
        context: Context,
        activityId: Long,
        customName: String? = null
    ): Result<SavedRunRoutesResponse> = withContext(Dispatchers.IO) {
        val state = DashboardStore.getState(context)
        val baseUrl = state.config.effectiveServerUrl()
        validateBackendUrl(baseUrl)?.let { return@withContext Result.failure(IllegalStateException(it)) }
        val payload = DashboardStore.json.encodeToString(
            AddSavedRouteRequest(activityId = activityId, customName = customName)
        )
        val req = Request.Builder()
            .url("$baseUrl/api/routes/saved/add")
            .withAuthHeaders(state.config)
            .post(payload.toRequestBody(JSON_MEDIA))
            .build()
        runCatching {
            httpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (resp.code == 401 && body.contains("garmin_session_expired")) {
                    DashboardStore.clearSession(context, "Garmin session expired — please sign in again.")
                    error("Garmin session expired — please sign in again.")
                }
                val parsed = runCatching {
                    DashboardStore.json.decodeFromString<SavedRunRoutesResponse>(body)
                }.getOrNull()
                if (!resp.isSuccessful) {
                    error(parsed?.detail ?: "Add route failed (HTTP ${resp.code}): ${body.take(140)}")
                }
                parsed ?: error("Unexpected add route response.")
            }
        }
    }

    suspend fun deleteSavedRunRoute(
        context: Context,
        activityId: Long
    ): Result<SavedRunRoutesResponse> = withContext(Dispatchers.IO) {
        val state = DashboardStore.getState(context)
        val baseUrl = state.config.effectiveServerUrl()
        validateBackendUrl(baseUrl)?.let { return@withContext Result.failure(IllegalStateException(it)) }
        val req = Request.Builder()
            .url("$baseUrl/api/routes/saved/$activityId")
            .withAuthHeaders(state.config)
            .delete()
            .build()
        runCatching {
            httpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                val parsed = runCatching {
                    DashboardStore.json.decodeFromString<SavedRunRoutesResponse>(body)
                }.getOrNull()
                if (!resp.isSuccessful) {
                    error(parsed?.detail ?: "Remove route failed (HTTP ${resp.code}): ${body.take(140)}")
                }
                parsed ?: error("Unexpected remove route response.")
            }
        }
    }

    suspend fun pushRouteToGarmin(
        context: Context,
        routeName: String,
        points: List<List<Double>>,
        activityId: Long? = null
    ): Result<PushRouteGarminResponse> = withContext(Dispatchers.IO) {
        val state = DashboardStore.getState(context)
        val baseUrl = state.config.effectiveServerUrl()
        validateBackendUrl(baseUrl)?.let { return@withContext Result.failure(IllegalStateException(it)) }
        val payload = DashboardStore.json.encodeToString(
            PushRouteGarminRequest(routeName = routeName, points = points, activityId = activityId)
        )
        val req = Request.Builder()
            .url("$baseUrl/api/routes/push-garmin")
            .withAuthHeaders(state.config)
            .post(payload.toRequestBody(JSON_MEDIA))
            .build()
        runCatching {
            httpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                val parsed = runCatching {
                    DashboardStore.json.decodeFromString<PushRouteGarminResponse>(body)
                }.getOrNull()
                if (!resp.isSuccessful) {
                    error(parsed?.detail ?: "Course upload failed (HTTP ${resp.code}): ${body.take(140)}")
                }
                parsed ?: error("Unexpected Garmin course response.")
            }
        }
    }
}
