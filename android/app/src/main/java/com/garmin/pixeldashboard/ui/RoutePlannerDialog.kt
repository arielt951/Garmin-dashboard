package com.garmin.pixeldashboard.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddLocationAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.garmin.pixeldashboard.data.DashboardRepository
import com.garmin.pixeldashboard.data.GarminRunHistoryItem
import com.garmin.pixeldashboard.data.PlaceSearchItem
import com.garmin.pixeldashboard.data.PlannedRoute
import com.garmin.pixeldashboard.data.PushRouteGarminResponse
import com.garmin.pixeldashboard.data.RoutePlanRequest
import com.garmin.pixeldashboard.data.SavedRunRoute
import com.garmin.pixeldashboard.widget.LocalAppColors
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private class MapJsBridge(
    private val onTap: (Double, Double) -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun onMapTap(lat: Double, lon: Double) {
        mainHandler.post { onTap(lat, lon) }
    }
}

private fun hasLocationPermission(context: Context): Boolean {
    val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
    return fine || coarse
}

@SuppressLint("MissingPermission")
private fun getBestLastKnownLocation(context: Context): Location? {
    if (!hasLocationPermission(context)) return null
    val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
    val providers = mutableListOf(
        LocationManager.GPS_PROVIDER,
        LocationManager.NETWORK_PROVIDER,
        LocationManager.PASSIVE_PROVIDER
    )
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        providers.add(0, LocationManager.FUSED_PROVIDER)
    }
    var best: Location? = null
    for (p in providers) {
        val loc = runCatching { lm.getLastKnownLocation(p) }.getOrNull() ?: continue
        if (best == null || loc.time > best.time) {
            best = loc
        }
    }
    return best
}

@SuppressLint("MissingPermission")
private fun fetchLiveLocation(
    context: Context,
    onResult: (Location?) -> Unit
) {
    if (!hasLocationPermission(context)) {
        onResult(null)
        return
    }
    val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
    if (lm == null) {
        onResult(null)
        return
    }
    val provider = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && runCatching { lm.isProviderEnabled(LocationManager.FUSED_PROVIDER) }.getOrDefault(false) ->
            LocationManager.FUSED_PROVIDER
        runCatching { lm.isProviderEnabled(LocationManager.GPS_PROVIDER) }.getOrDefault(false) ->
            LocationManager.GPS_PROVIDER
        runCatching { lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) }.getOrDefault(false) ->
            LocationManager.NETWORK_PROVIDER
        else -> null
    }
    if (provider == null) {
        onResult(getBestLastKnownLocation(context))
        return
    }

    val cancel = CancellationSignal()
    val handler = Handler(Looper.getMainLooper())
    var delivered = false
    val finish: (Location?) -> Unit = { loc ->
        if (!delivered) {
            delivered = true
            onResult(loc ?: getBestLastKnownLocation(context))
        }
    }

    handler.postDelayed({
        cancel.cancel()
        finish(getBestLastKnownLocation(context))
    }, 6000L)

    runCatching {
        lm.getCurrentLocation(provider, cancel, ContextCompat.getMainExecutor(context)) { loc ->
            finish(loc)
        }
    }.onFailure {
        finish(getBestLastKnownLocation(context))
    }
}

private fun buildBundledLeafletHtml(
    context: Context,
    isDark: Boolean,
    initLat: Double,
    initLon: Double
): String {
    val leafletCss = runCatching {
        context.assets.open("leaflet/leaflet.css").bufferedReader().use { it.readText() }
    }.getOrDefault("")
    val leafletJs = runCatching {
        context.assets.open("leaflet/leaflet.js").bufferedReader().use { it.readText() }
    }.getOrDefault("")

    val primaryTileUrl = "https://tile.openstreetmap.org/{z}/{x}/{y}.png"
    val fallbackTileUrl = "https://server.arcgisonline.com/ArcGIS/rest/services/World_Street_Map/MapServer/tile/{z}/{y}/{x}"
    val bgHex = if (isDark) "#0E1624" else "#EDF2FA"
    val darkTileCss = if (isDark) {
        ".leaflet-tile-pane { filter: invert(100%) hue-rotate(180deg) brightness(95%) contrast(90%); }"
    } else {
        ""
    }

    return """
        <!doctype html>
        <html>
        <head>
          <meta charset="utf-8" />
          <meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no" />
          <style>$leafletCss</style>
          <style>
            html, body, #map { margin: 0; padding: 0; width: 100%; height: 100%; background: $bgHex; overflow: hidden; }
            $darkTileCss
            .leaflet-control-attribution { font-size: 9px !important; opacity: 0.7; }
          </style>
          <script>$leafletJs</script>
        </head>
        <body>
          <div id="map"></div>
          <script>
            var map = L.map('map', { zoomControl: true }).setView([$initLat, $initLon], 14);
            var primaryLayer = L.tileLayer('$primaryTileUrl', {
              maxZoom: 19,
              attribution: '&copy; OpenStreetMap contributors'
            }).addTo(map);

            var fallbackAdded = false;
            var tileErrors = 0;
            primaryLayer.on('tileerror', function() {
              tileErrors++;
              if (tileErrors >= 4 && !fallbackAdded) {
                fallbackAdded = true;
                map.removeLayer(primaryLayer);
                L.tileLayer('$fallbackTileUrl', {
                  maxZoom: 19,
                  attribution: 'Tiles &copy; Esri'
                }).addTo(map);
              }
            });

            var startMarker = null;
            var viaMarker = null;
            var endMarker = null;
            var routeLine = null;
            var crossingLayer = L.layerGroup().addTo(map);

            window.setStartPin = function(lat, lon, pan) {
              if (startMarker) map.removeLayer(startMarker);
              startMarker = L.circleMarker([lat, lon], {
                radius: 9, fillColor: '#10B981', color: '#ffffff', weight: 3, opacity: 1, fillOpacity: 0.98
              }).addTo(map);
              if (pan) map.setView([lat, lon], Math.max(map.getZoom(), 14));
            };

            window.setViaPin = function(lat, lon, pan) {
              if (viaMarker) { map.removeLayer(viaMarker); viaMarker = null; }
              if (lat !== null && lon !== null) {
                viaMarker = L.circleMarker([lat, lon], {
                  radius: 9, fillColor: '#A855F7', color: '#ffffff', weight: 3, opacity: 1, fillOpacity: 0.98
                }).addTo(map);
                if (pan) map.setView([lat, lon], Math.max(map.getZoom(), 14));
              }
            };

            window.setEndPin = function(lat, lon, pan) {
              if (endMarker) { map.removeLayer(endMarker); endMarker = null; }
              if (lat !== null && lon !== null) {
                endMarker = L.circleMarker([lat, lon], {
                  radius: 9, fillColor: '#F43F5E', color: '#ffffff', weight: 3, opacity: 1, fillOpacity: 0.98
                }).addTo(map);
                if (pan) map.setView([lat, lon], Math.max(map.getZoom(), 14));
              }
            };

            window.drawRoute = function(pts, crossings) {
              if (routeLine) { map.removeLayer(routeLine); routeLine = null; }
              crossingLayer.clearLayers();
              if (!pts || pts.length < 2) return;
              routeLine = L.polyline(pts, {
                color: '#06B6D4', weight: 5, opacity: 0.94, lineJoin: 'round'
              }).addTo(map);
              if (crossings && crossings.length) {
                for (var i = 0; i < crossings.length; i++) {
                  L.circleMarker(crossings[i], {
                    radius: 4.5, fillColor: '#F59E0B', color: '#0B101B', weight: 1.5, fillOpacity: 0.95
                  }).addTo(crossingLayer);
                }
              }
              map.fitBounds(routeLine.getBounds(), { padding: [24, 24] });
            };

            window.setStartPin($initLat, $initLon, false);
            setTimeout(function() { map.invalidateSize(true); }, 150);
            setTimeout(function() { map.invalidateSize(true); }, 600);

            map.on('click', function(e) {
              if (window.AndroidMap && window.AndroidMap.onMapTap) {
                window.AndroidMap.onMapTap(e.latlng.lat, e.latlng.lng);
              }
            });
          </script>
        </body>
        </html>
    """.trimIndent()
}

@Composable
fun RoutePlannerDialog(
    initialDistanceKm: Double = 8.0,
    onOpenGarminUrl: (String) -> Unit,
    onOpenMapsUrl: (String) -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        RoutePlannerContent(
            initialDistanceKm = initialDistanceKm,
            showCloseHeader = true,
            bottomDockClearance = 20.dp,
            onOpenGarminUrl = onOpenGarminUrl,
            onOpenMapsUrl = onOpenMapsUrl,
            onDismiss = onDismiss
        )
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun RoutePlannerContent(
    initialDistanceKm: Double = 8.0,
    showCloseHeader: Boolean = false,
    bottomDockClearance: Dp = 96.dp,
    onOpenGarminUrl: (String) -> Unit,
    onOpenMapsUrl: (String) -> Unit,
    onDismiss: () -> Unit = {}
) {
    val palette = LocalAppColors.current
    val isDark = palette.isDark
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current

    val initialLoc = remember { getBestLastKnownLocation(context) }
    var startLat by remember { mutableDoubleStateOf(initialLoc?.latitude ?: 32.0835) }
    var startLon by remember { mutableDoubleStateOf(initialLoc?.longitude ?: 34.7692) }
    var startLabel by remember {
        mutableStateOf(if (initialLoc != null) "Current GPS Location" else "Tap map, use GPS, or search")
    }
    var isLocating by remember { mutableStateOf(false) }

    var mode by remember { mutableStateOf("round_trip") } // round_trip | one_way
    var activePoint by remember { mutableStateOf("start") } // "start" | "via" | "end"

    var viaLat by remember { mutableStateOf<Double?>(null) }
    var viaLon by remember { mutableStateOf<Double?>(null) }
    var viaLabel by remember { mutableStateOf<String?>(null) }

    var endLat by remember { mutableStateOf<Double?>(null) }
    var endLon by remember { mutableStateOf<Double?>(null) }
    var endLabel by remember { mutableStateOf<String?>(null) }

    var distanceKm by remember { mutableFloatStateOf(initialDistanceKm.toFloat().coerceIn(2f, 25f)) }
    LaunchedEffect(initialDistanceKm) {
        distanceKm = initialDistanceKm.toFloat().coerceIn(2f, 25f)
    }
    var preferBeach by remember { mutableStateOf(true) }
    var avoidCrossings by remember { mutableStateOf(true) }

    var searchQuery by remember { mutableStateOf("") }
    var isSearching by remember { mutableStateOf(false) }
    var searchResults by remember { mutableStateOf<List<PlaceSearchItem>>(emptyList()) }
    var searchError by remember { mutableStateOf<String?>(null) }

    var isPlanning by remember { mutableStateOf(false) }
    var planError by remember { mutableStateOf<String?>(null) }
    var routes by remember { mutableStateOf<List<PlannedRoute>>(emptyList()) }
    var selectedRouteIdx by remember { mutableIntStateOf(0) }

    var isPushingCourse by remember { mutableStateOf(false) }
    var pushedCourse by remember { mutableStateOf<PushRouteGarminResponse?>(null) }

    // Saved Past Garmin Runs tab state (last 5 auto-synced + manually added older runs)
    var plannerTab by remember { mutableStateOf("plan") } // "plan" | "saved"
    var savedRoutes by remember { mutableStateOf<List<SavedRunRoute>>(emptyList()) }
    var selectedSavedIdx by remember { mutableIntStateOf(0) }
    var isLoadingSaved by remember { mutableStateOf(false) }
    var savedLoadedOnce by remember { mutableStateOf(false) }
    var savedError by remember { mutableStateOf<String?>(null) }
    var isPushingSaved by remember { mutableStateOf(false) }
    var pushedSavedCourse by remember { mutableStateOf<PushRouteGarminResponse?>(null) }

    // Older Garmin Runs picker state
    var showHistoryPicker by remember { mutableStateOf(false) }
    var historyRuns by remember { mutableStateOf<List<GarminRunHistoryItem>>(emptyList()) }
    var historyNextOffset by remember { mutableIntStateOf(0) }
    var historyHasMore by remember { mutableStateOf(false) }
    var historyQuery by remember { mutableStateOf("") }
    var isLoadingHistory by remember { mutableStateOf(false) }
    var historyError by remember { mutableStateOf<String?>(null) }
    var addingActivityId by remember { mutableStateOf<Long?>(null) }
    var deletingActivityId by remember { mutableStateOf<Long?>(null) }

    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var mapReady by remember { mutableStateOf(false) }
    var showMapTips by remember { mutableStateOf(false) }

    val loadSavedRoutes: (Boolean) -> Unit = { forceRefresh ->
        if (!isLoadingSaved) {
            scope.launch {
                isLoadingSaved = true
                savedError = null
                DashboardRepository.fetchSavedRunRoutes(context, refresh = forceRefresh).onSuccess { resp ->
                    savedRoutes = resp.routes
                    savedLoadedOnce = true
                    if (selectedSavedIdx >= resp.routes.size) selectedSavedIdx = 0
                    if (resp.routes.isEmpty()) {
                        savedError = "No outdoor GPS running activities found in your Garmin Connect history yet."
                    }
                }.onFailure { ex ->
                    savedError = ex.message ?: "Failed to load saved Garmin routes."
                }
                isLoadingSaved = false
            }
        }
    }

    val loadOlderHistory: (Boolean) -> Unit = { reset ->
        if (!isLoadingHistory) {
            keyboardController?.hide()
            focusManager.clearFocus()
            scope.launch {
                isLoadingHistory = true
                historyError = null
                val off = if (reset) 0 else historyNextOffset
                DashboardRepository.fetchGarminRunHistory(
                    context = context,
                    offset = off,
                    limit = 40,
                    query = historyQuery
                ).onSuccess { resp ->
                    val savedIdSet = savedRoutes.map { it.activityId }.toSet()
                    val annotated = resp.runs.map { it.copy(alreadySaved = it.alreadySaved || it.activityId in savedIdSet) }
                    historyRuns = if (reset) annotated else (historyRuns + annotated).distinctBy { it.activityId }
                    historyNextOffset = resp.nextOffset
                    historyHasMore = resp.hasMore
                    if (historyRuns.isEmpty()) {
                        historyError = if (historyQuery.isNotBlank()) {
                            "No outdoor runs matched '${historyQuery.trim()}' in this batch — try Load Older Runs or clear the filter."
                        } else {
                            "No outdoor GPS runs found in this Garmin history page."
                        }
                    }
                }.onFailure { ex ->
                    historyError = ex.message ?: "Could not load Garmin run history."
                }
                isLoadingHistory = false
            }
        }
    }

    LaunchedEffect(plannerTab) {
        if (plannerTab == "saved" && !savedLoadedOnce && !isLoadingSaved) {
            loadSavedRoutes(false)
        }
    }

    val applyLocationToStart: (Location) -> Unit = { loc ->
        startLat = loc.latitude
        startLon = loc.longitude
        startLabel = "My Location (${String.format("%.4f", loc.latitude)}, ${String.format("%.4f", loc.longitude)})"
        activePoint = "start"
        searchError = null
        planError = null
        webViewRef?.evaluateJavascript("window.setStartPin($startLat, $startLon, true);", null)
    }

    val requestLiveGps: () -> Unit = {
        isLocating = true
        planError = null
        fetchLiveLocation(context) { loc ->
            isLocating = false
            if (loc != null) {
                applyLocationToStart(loc)
            } else {
                planError = "Couldn't get GPS fix — make sure Location is ON, or tap the map / search an address."
            }
        }
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { granted ->
        if (granted.values.any { it }) {
            requestLiveGps()
        } else {
            isLocating = false
            planError = "Location permission denied — tap anywhere on the map or search a start place."
        }
    }

    val triggerUseMyLocation: () -> Unit = {
        if (hasLocationPermission(context)) {
            requestLiveGps()
        } else {
            locationPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }
    }

    val activeRoute = routes.getOrNull(selectedRouteIdx)
    val activeSavedRoute = savedRoutes.getOrNull(selectedSavedIdx)

    LaunchedEffect(plannerTab, activeRoute?.id, activeSavedRoute?.activityId, mapReady) {
        val wv = webViewRef ?: return@LaunchedEffect
        if (!mapReady) return@LaunchedEffect
        if (plannerTab == "saved") {
            if (activeSavedRoute != null && activeSavedRoute.points.size >= 2) {
                val first = activeSavedRoute.points.first()
                val last = activeSavedRoute.points.last()
                val ptsJson = activeSavedRoute.points.joinToString(",", "[", "]") { p -> "[${p[0]},${p[1]}]" }
                wv.evaluateJavascript(
                    "window.setStartPin(${first[0]}, ${first[1]}, false);" +
                        "window.setViaPin(null, null, false);" +
                        "window.setEndPin(${last[0]}, ${last[1]}, false);" +
                        "window.drawRoute($ptsJson, []);",
                    null
                )
            }
        } else {
            wv.evaluateJavascript("window.setStartPin($startLat, $startLon, false);", null)
            if (viaLat != null && viaLon != null) {
                wv.evaluateJavascript("window.setViaPin($viaLat, $viaLon, false);", null)
            } else {
                wv.evaluateJavascript("window.setViaPin(null, null, false);", null)
            }
            if (endLat != null && endLon != null) {
                wv.evaluateJavascript("window.setEndPin($endLat, $endLon, false);", null)
            } else {
                wv.evaluateJavascript("window.setEndPin(null, null, false);", null)
            }
            if (activeRoute != null && activeRoute.points.size >= 2) {
                val ptsJson = activeRoute.points.joinToString(",", "[", "]") { p -> "[${p[0]},${p[1]}]" }
                val crossJson = activeRoute.crossingPoints.joinToString(",", "[", "]") { p -> "[${p[0]},${p[1]}]" }
                wv.evaluateJavascript("window.drawRoute($ptsJson, $crossJson);", null)
            } else {
                wv.evaluateJavascript("window.drawRoute([], []);", null)
            }
        }
    }

    val runSearch: () -> Unit = {
        val q = searchQuery.trim()
        if (q.length < 2) {
            searchError = "Type at least 2 characters to search."
        } else if (!isSearching) {
            keyboardController?.hide()
            focusManager.clearFocus()
            scope.launch {
                isSearching = true
                searchError = null
                searchResults = emptyList()
                DashboardRepository.searchPlaces(context, q, biasLat = startLat, biasLon = startLon).onSuccess {
                    searchResults = it
                    if (it.isEmpty()) {
                        searchError = "No places found for '$q'. Try a street + city or nearby landmark."
                    }
                }.onFailure { ex ->
                    searchError = ex.message ?: "Search failed — check connection and try again."
                }
                isSearching = false
            }
        }
    }

    val runPlan: () -> Unit = {
        keyboardController?.hide()
        focusManager.clearFocus()
        scope.launch {
            isPlanning = true
            planError = null
            pushedCourse = null
            val effectiveMode = if (endLat != null && endLon != null) "one_way" else mode
            val req = RoutePlanRequest(
                startLat = startLat,
                startLon = startLon,
                distanceKm = ((distanceKm * 2f).roundToInt() / 2.0),
                mode = effectiveMode,
                preferBeach = preferBeach,
                avoidCrossings = avoidCrossings,
                endLat = if (effectiveMode == "one_way") endLat else null,
                endLon = if (effectiveMode == "one_way") endLon else null,
                viaLat = viaLat,
                viaLon = viaLon
            )
            DashboardRepository.planRunningRoutes(context, req).onSuccess { resp ->
                routes = resp.routes
                selectedRouteIdx = 0
                if (resp.routes.isEmpty()) {
                    planError = "No suitable running routes found here."
                }
            }.onFailure { ex ->
                planError = ex.message ?: "Could not optimize route"
            }
            isPlanning = false
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.bgCard)
            .let { if (showCloseHeader) it.statusBarsPadding() else it }
    ) {
        if (showCloseHeader) {
            // Modal Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(palette.bgTile)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close route planner", tint = palette.textSecondary)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Running Route Planner",
                        color = palette.textPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = when (activePoint) {
                            "via" -> "Middle point"
                            "end" -> "Finish point"
                            else -> startLabel
                        },
                        color = when (activePoint) {
                            "via" -> Color(0xFFA855F7)
                            "end" -> palette.coral
                            else -> palette.cyan
                        },
                        fontSize = 11.sp,
                        maxLines = 1
                    )
                }
                IconButton(
                    onClick = triggerUseMyLocation,
                    enabled = !isLocating,
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(palette.aiBg)
                ) {
                    if (isLocating) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = palette.cyan)
                    } else {
                        Icon(Icons.Rounded.MyLocation, contentDescription = "Use my GPS location", tint = palette.cyan, modifier = Modifier.size(19.dp))
                    }
                }
            }
        }

        // Bento Pill Switcher: Plan New vs Saved Runs (5)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(palette.bgPill)
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            listOf(
                "plan" to "Plan New",
                "saved" to if (savedRoutes.isNotEmpty()) "Saved Runs (${savedRoutes.size})" else "Saved Runs (5)"
            ).forEach { (tabKey, label) ->
                val selected = plannerTab == tabKey
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (selected) palette.bgTile else Color.Transparent)
                        .clickable { plannerTab = tabKey }
                        .padding(vertical = 8.dp, horizontal = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (tabKey == "plan") Icons.Rounded.Route else Icons.Rounded.History,
                            contentDescription = null,
                            tint = if (selected) palette.emerald else palette.textMuted,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = label,
                            color = if (selected) palette.emerald else palette.textMuted,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        // Interactive Bundled Leaflet OpenStreetMap (Rounded Bento Frame)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp)
                .height(245.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(palette.bgTile)
        ) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            settings.userAgentString = "GarminLiveDashboard/2.4 (Android)"
                            webViewClient = object : WebViewClient() {
                                override fun onPageFinished(view: WebView?, url: String?) {
                                    mapReady = true
                                    view?.evaluateJavascript("if (window.map) { map.invalidateSize(true); }", null)
                                }
                            }
                            addJavascriptInterface(
                                MapJsBridge { lat, lon ->
                                    if (plannerTab != "plan") return@MapJsBridge
                                    val coordStr = "Pinned (${String.format("%.4f", lat)}, ${String.format("%.4f", lon)})"
                                    when (activePoint) {
                                        "via" -> {
                                            viaLat = lat
                                            viaLon = lon
                                            viaLabel = coordStr
                                            activePoint = "start"
                                            evaluateJavascript("window.setViaPin($lat, $lon, false);", null)
                                        }
                                        "end" -> {
                                            endLat = lat
                                            endLon = lon
                                            endLabel = coordStr
                                            mode = "one_way"
                                            activePoint = "start"
                                            evaluateJavascript("window.setEndPin($lat, $lon, false);", null)
                                        }
                                        else -> {
                                            startLat = lat
                                            startLon = lon
                                            startLabel = coordStr
                                            evaluateJavascript("window.setStartPin($lat, $lon, false);", null)
                                        }
                                    }
                                },
                                "AndroidMap"
                            )
                            tag = isDark
                            loadDataWithBaseURL(
                                "https://garmin-live-dashboard.app/",
                                buildBundledLeafletHtml(ctx, isDark, startLat, startLon),
                                "text/html",
                                "UTF-8",
                                null
                            )
                            webViewRef = this
                        }
                    },
                    update = { wv ->
                        val prevDark = wv.tag as? Boolean
                        if (prevDark != isDark) {
                            wv.tag = isDark
                            mapReady = false
                            wv.loadDataWithBaseURL(
                                "https://garmin-live-dashboard.app/",
                                buildBundledLeafletHtml(wv.context, isDark, startLat, startLon),
                                "text/html",
                                "UTF-8",
                                null
                            )
                        }
                    }
                )

                // Floating map legend pill
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.bgCard.copy(alpha = 0.88f))
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "● Start  ● Mid  ● Stop  ● Crossing",
                        color = palette.textSecondary,
                        fontSize = 10.sp
                    )
                }

                // Compact '?' help toggle button near the map
                IconButton(
                    onClick = { showMapTips = !showMapTips },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(palette.bgCard.copy(alpha = 0.9f))
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = "Map tips",
                        tint = if (showMapTips) palette.cyan else palette.textSecondary,
                        modifier = Modifier.size(17.dp)
                    )
                }

                // Collapsible map-pinning tips overlay
                androidx.compose.animation.AnimatedVisibility(
                    visible = showMapTips,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically(),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 44.dp, start = 10.dp, end = 10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.bgCard.copy(alpha = 0.95f))
                            .clickable { showMapTips = false }
                            .padding(horizontal = 10.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = "Select Start, Mid, or Stop below, then tap map or search to pin.",
                            color = palette.textPrimary,
                            fontSize = 11.sp
                        )
                    }
                }
            }

            // Scrollable Controls & Results
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (plannerTab == "saved") {
                    // Header + Action Buttons (+ Add Older Run & Sync)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = {
                                showHistoryPicker = !showHistoryPicker
                                if (showHistoryPicker && historyRuns.isEmpty() && !isLoadingHistory) {
                                    loadOlderHistory(true)
                                }
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (showHistoryPicker) palette.aiBg else palette.cyan
                            )
                        ) {
                            Icon(
                                imageVector = if (showHistoryPicker) Icons.Rounded.Close else Icons.Rounded.Add,
                                contentDescription = null,
                                tint = if (showHistoryPicker) palette.cyan else palette.onAccentButton,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = if (showHistoryPicker) "Close Browser" else "Add Older Run",
                                color = if (showHistoryPicker) palette.cyan else palette.onAccentButton,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        OutlinedButton(
                            onClick = { loadSavedRoutes(true) },
                            enabled = !isLoadingSaved,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, palette.cyan)
                        ) {
                            if (isLoadingSaved) {
                                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = palette.cyan)
                            } else {
                                Icon(Icons.Rounded.Refresh, contentDescription = "Sync past runs", tint = palette.cyan, modifier = Modifier.size(16.dp))
                            }
                            Spacer(Modifier.width(4.dp))
                            Text("Sync", color = palette.cyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    // Inline Older Garmin Runs Browser & Picker
                    if (showHistoryPicker) {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = palette.bgTile),
                            border = BorderStroke(1.2.dp, palette.cyan.copy(alpha = 0.65f)),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Browse older Garmin runs",
                                    color = palette.cyan,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    OutlinedTextField(
                                        value = historyQuery,
                                        onValueChange = { historyQuery = it },
                                        placeholder = { Text("Filter name, city, or YYYY-MM", fontSize = 11.sp) },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                        keyboardActions = KeyboardActions(onSearch = { loadOlderHistory(true) }),
                                        modifier = Modifier.weight(1f),
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    IconButton(
                                        onClick = { loadOlderHistory(true) },
                                        enabled = !isLoadingHistory,
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(CircleShape)
                                            .background(palette.cyan)
                                    ) {
                                        if (isLoadingHistory && historyRuns.isEmpty()) {
                                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = palette.onAccentButton)
                                        } else {
                                            Icon(Icons.Rounded.Search, contentDescription = "Filter runs", tint = palette.onAccentButton, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }

                                if (!historyError.isNullOrBlank()) {
                                    Text(historyError!!, color = palette.coral, fontSize = 11.sp)
                                }

                                if (isLoadingHistory && historyRuns.isEmpty()) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 10.dp),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = palette.cyan)
                                        Spacer(Modifier.width(8.dp))
                                        Text("Loading your Garmin running history...", color = palette.textSecondary, fontSize = 11.sp)
                                    }
                                }

                                historyRuns.forEach { hist ->
                                    val isAddingThis = addingActivityId == hist.activityId
                                    val alreadyInSaved = hist.alreadySaved || savedRoutes.any { it.activityId == hist.activityId }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(palette.bgCard)
                                            .padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = hist.name,
                                                color = palette.textPrimary,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1
                                            )
                                            Text(
                                                text = listOfNotNull(
                                                    hist.date.takeIf { it.isNotBlank() },
                                                    "${hist.distanceKm} km",
                                                    hist.avgPaceDisplay,
                                                    if (hist.elevationGainM > 0) "+${hist.elevationGainM}m" else null
                                                ).joinToString(" · "),
                                                color = palette.textMuted,
                                                fontSize = 10.sp,
                                                maxLines = 1
                                            )
                                        }
                                        Spacer(Modifier.width(6.dp))
                                        if (alreadyInSaved) {
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(palette.emerald.copy(alpha = 0.16f))
                                                    .padding(horizontal = 8.dp, vertical = 5.dp)
                                            ) {
                                                Text("Saved ✓", color = palette.emerald, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                            }
                                        } else {
                                            Button(
                                                onClick = {
                                                    scope.launch {
                                                        addingActivityId = hist.activityId
                                                        historyError = null
                                                        DashboardRepository.addSavedRunRoute(context, hist.activityId)
                                                            .onSuccess { resp ->
                                                                savedRoutes = resp.routes
                                                                val newIdx = resp.routes.indexOfFirst { it.activityId == hist.activityId }
                                                                selectedSavedIdx = if (newIdx >= 0) newIdx else 0
                                                                pushedSavedCourse = null
                                                                historyRuns = historyRuns.map {
                                                                    if (it.activityId == hist.activityId) it.copy(alreadySaved = true) else it
                                                                }
                                                            }
                                                            .onFailure { ex ->
                                                                historyError = ex.message ?: "Could not add this run."
                                                            }
                                                        addingActivityId = null
                                                    }
                                                },
                                                enabled = addingActivityId == null,
                                                shape = RoundedCornerShape(10.dp),
                                                colors = ButtonDefaults.buttonColors(containerColor = palette.cyan)
                                            ) {
                                                if (isAddingThis) {
                                                    CircularProgressIndicator(modifier = Modifier.size(13.dp), strokeWidth = 2.dp, color = palette.onAccentButton)
                                                } else {
                                                    Text("+ Add", color = palette.onAccentButton, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                                }
                                            }
                                        }
                                    }
                                }

                                if (historyHasMore) {
                                    OutlinedButton(
                                        onClick = { loadOlderHistory(false) },
                                        enabled = !isLoadingHistory,
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(1.dp, palette.cyan.copy(alpha = 0.6f))
                                    ) {
                                        if (isLoadingHistory) {
                                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = palette.cyan)
                                            Spacer(Modifier.width(6.dp))
                                            Text("Loading older runs...", color = palette.cyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                        } else {
                                            Text("Load Older Runs", color = palette.cyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (isLoadingSaved && savedRoutes.isEmpty()) {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = palette.bgTile),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(18.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = palette.cyan)
                                Spacer(Modifier.width(10.dp))
                                Text("Syncing your last 5 GPS runs from Garmin Connect...", color = palette.textSecondary, fontSize = 12.sp)
                            }
                        }
                    }

                    if (!savedError.isNullOrBlank()) {
                        Text(savedError!!, color = palette.coral, fontSize = 12.sp)
                    }

                    if (savedRoutes.isNotEmpty()) {
                        // Selectable list of the 5 saved past runs
                        savedRoutes.forEachIndexed { idx, item ->
                            val isSelected = idx == selectedSavedIdx
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        selectedSavedIdx = idx
                                        pushedSavedCourse = null
                                        savedError = null
                                    },
                                colors = CardDefaults.cardColors(
                                    containerColor = if (isSelected) palette.aiBg else palette.bgTile
                                ),
                                border = BorderStroke(
                                    width = if (isSelected) 1.5.dp else 1.dp,
                                    color = if (isSelected) palette.cyan else palette.trackBg
                                ),
                                shape = RoundedCornerShape(16.dp)
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                Text(
                                                    text = item.name,
                                                    color = palette.textPrimary,
                                                    fontSize = 14.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                    modifier = Modifier.weight(1f, fill = false)
                                                )
                                                if (item.pinned) {
                                                    Box(
                                                        modifier = Modifier
                                                            .clip(RoundedCornerShape(6.dp))
                                                            .background(Color(0xFFA855F7).copy(alpha = 0.2f))
                                                            .padding(horizontal = 5.dp, vertical = 2.dp)
                                                    ) {
                                                        Text("ADDED", color = Color(0xFFA855F7), fontSize = 8.sp, fontWeight = FontWeight.Bold)
                                                    }
                                                }
                                            }
                                            Text(
                                                text = listOfNotNull(
                                                    item.date.takeIf { it.isNotBlank() },
                                                    item.locationName.takeIf { it.isNotBlank() }
                                                ).joinToString(" · "),
                                                color = palette.textMuted,
                                                fontSize = 11.sp,
                                                maxLines = 1
                                            )
                                        }
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(if (isSelected) palette.cyan.copy(alpha = 0.2f) else palette.bgPill)
                                                    .padding(horizontal = 9.dp, vertical = 4.dp)
                                            ) {
                                                Text(
                                                    text = "${item.distanceKm} km",
                                                    color = if (isSelected) palette.cyan else palette.textPrimary,
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                            if (item.pinned) {
                                                IconButton(
                                                    onClick = {
                                                        scope.launch {
                                                            deletingActivityId = item.activityId
                                                            DashboardRepository.deleteSavedRunRoute(context, item.activityId)
                                                                .onSuccess { resp ->
                                                                    savedRoutes = resp.routes
                                                                    if (selectedSavedIdx >= resp.routes.size) {
                                                                        selectedSavedIdx = (resp.routes.size - 1).coerceAtLeast(0)
                                                                    }
                                                                    pushedSavedCourse = null
                                                                    historyRuns = historyRuns.map {
                                                                        if (it.activityId == item.activityId) it.copy(alreadySaved = false) else it
                                                                    }
                                                                }
                                                                .onFailure { ex ->
                                                                    savedError = ex.message ?: "Failed to remove saved route."
                                                                }
                                                            deletingActivityId = null
                                                        }
                                                    },
                                                    enabled = deletingActivityId == null,
                                                    modifier = Modifier.size(28.dp)
                                                ) {
                                                    if (deletingActivityId == item.activityId) {
                                                        CircularProgressIndicator(modifier = Modifier.size(13.dp), strokeWidth = 2.dp, color = palette.coral)
                                                    } else {
                                                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove route", tint = palette.textMuted, modifier = Modifier.size(16.dp))
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        RouteStatChip("TIME", "${item.durationMin}m", palette.cyan, Modifier.weight(1f))
                                        RouteStatChip("PACE", item.avgPaceDisplay ?: "--", palette.emerald, Modifier.weight(1f))
                                        RouteStatChip("ELEV", "+${item.elevationGainM}m", palette.amber, Modifier.weight(1f))
                                        RouteStatChip("AVG HR", item.avgHr?.toString() ?: "--", palette.coral, Modifier.weight(1f))
                                    }

                                    if (isSelected) {
                                        HorizontalDivider(color = palette.trackBg)
                                        if (pushedSavedCourse != null && pushedSavedCourse?.status == "ok") {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .background(palette.emerald.copy(alpha = 0.14f))
                                                    .padding(11.dp),
                                                verticalArrangement = Arrangement.spacedBy(7.dp)
                                            ) {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = palette.emerald, modifier = Modifier.size(17.dp))
                                                    Spacer(Modifier.width(7.dp))
                                                    Text(
                                                        text = if (pushedSavedCourse?.queuedToWatch == true) {
                                                            "Queued · ${pushedSavedCourse?.deviceName ?: "Watch"}"
                                                        } else {
                                                            "Saved to Courses"
                                                        },
                                                        color = palette.emerald,
                                                        fontSize = 12.sp,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                }
                                                pushedSavedCourse?.garminUrl?.let { url ->
                                                    OutlinedButton(
                                                        onClick = { onOpenGarminUrl(url) },
                                                        modifier = Modifier.fillMaxWidth(),
                                                        shape = RoundedCornerShape(10.dp),
                                                        border = BorderStroke(1.dp, palette.emerald)
                                                    ) {
                                                        Text("Open Garmin Connect App", color = palette.emerald, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                                        Spacer(Modifier.width(5.dp))
                                                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, tint = palette.emerald, modifier = Modifier.size(14.dp))
                                                    }
                                                }
                                            }
                                        } else {
                                            Button(
                                                onClick = {
                                                    scope.launch {
                                                        isPushingSaved = true
                                                        savedError = null
                                                        val cname = "${item.name} (${item.distanceKm}km)"
                                                        DashboardRepository.pushRouteToGarmin(
                                                            context = context,
                                                            routeName = cname,
                                                            points = item.points,
                                                            activityId = item.activityId
                                                        )
                                                            .onSuccess { pushedSavedCourse = it }
                                                            .onFailure { savedError = it.message ?: "Failed sending route to Garmin watch" }
                                                        isPushingSaved = false
                                                    }
                                                },
                                                enabled = !isPushingSaved,
                                                modifier = Modifier.fillMaxWidth(),
                                                shape = RoundedCornerShape(14.dp),
                                                colors = ButtonDefaults.buttonColors(containerColor = palette.emerald)
                                            ) {
                                                if (isPushingSaved) {
                                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = palette.onAccentButton)
                                                    Spacer(Modifier.width(8.dp))
                                                    Text("Sending Route to Garmin Watch...", color = palette.onAccentButton, fontWeight = FontWeight.Bold)
                                                } else {
                                                    Icon(Icons.Rounded.Watch, contentDescription = null, tint = palette.onAccentButton, modifier = Modifier.size(18.dp))
                                                    Spacer(Modifier.width(6.dp))
                                                    Text("Send Route to Garmin Watch", color = palette.onAccentButton, fontWeight = FontWeight.Bold)
                                                }
                                            }
                                        }

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            OutlinedButton(
                                                onClick = { onOpenMapsUrl(item.googleMapsUrl) },
                                                modifier = Modifier.weight(1f),
                                                shape = RoundedCornerShape(12.dp)
                                            ) {
                                                Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, tint = palette.cyan, modifier = Modifier.size(14.dp))
                                                Spacer(Modifier.width(4.dp))
                                                Text("Google Maps", color = palette.cyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                            }
                                            if (item.garminActivityUrl.isNotBlank()) {
                                                OutlinedButton(
                                                    onClick = { onOpenGarminUrl(item.garminActivityUrl) },
                                                    modifier = Modifier.weight(1f),
                                                    shape = RoundedCornerShape(12.dp)
                                                ) {
                                                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, tint = palette.textSecondary, modifier = Modifier.size(14.dp))
                                                    Spacer(Modifier.width(4.dp))
                                                    Text("Garmin Run", color = palette.textSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(bottomDockClearance))
                } else {
                // Dedicated Start From My Location Button
                OutlinedButton(
                    onClick = triggerUseMyLocation,
                    enabled = !isLocating,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.5.dp, palette.cyan)
                ) {
                    if (isLocating) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = palette.cyan)
                        Spacer(Modifier.width(8.dp))
                        Text("Getting your GPS location...", color = palette.cyan, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    } else {
                        Icon(Icons.Rounded.MyLocation, contentDescription = null, tint = palette.cyan, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Start From My Location", color = palette.cyan, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                }

                // Route Waypoints Card: Start + Optional Middle Pass-Through + Optional Stop Point
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = palette.bgTile),
                    shape = RoundedCornerShape(24.dp)
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Route points",
                            color = palette.textPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                        WaypointSelectorRow(
                            roleLabel = "Start",
                            valueText = startLabel,
                            dotColor = palette.emerald,
                            isSelected = activePoint == "start",
                            canClear = false,
                            onSelect = {
                                activePoint = "start"
                                searchError = null
                            },
                            onClear = {}
                        )
                        WaypointSelectorRow(
                            roleLabel = "Middle",
                            valueText = viaLabel ?: "Optional pass-through",
                            dotColor = Color(0xFFA855F7),
                            isSelected = activePoint == "via",
                            canClear = viaLat != null,
                            onSelect = {
                                activePoint = "via"
                                searchError = null
                            },
                            onClear = {
                                viaLat = null
                                viaLon = null
                                viaLabel = null
                                if (activePoint == "via") activePoint = "start"
                                webViewRef?.evaluateJavascript("window.setViaPin(null, null, false);", null)
                            }
                        )
                        WaypointSelectorRow(
                            roleLabel = "Stop",
                            valueText = endLabel ?: if (mode == "one_way") "Auto finish" else "Optional one-way end",
                            dotColor = palette.coral,
                            isSelected = activePoint == "end",
                            canClear = endLat != null,
                            onSelect = {
                                activePoint = "end"
                                searchError = null
                            },
                            onClear = {
                                endLat = null
                                endLon = null
                                endLabel = null
                                if (activePoint == "end") activePoint = "start"
                                webViewRef?.evaluateJavascript("window.setEndPin(null, null, false);", null)
                            }
                        )
                    }
                }

                // Search Bar targeting the currently selected waypoint (Start / Middle / Stop)
                val targetTitle = when (activePoint) {
                    "via" -> "Middle point"
                    "end" -> "Stop point"
                    else -> "Start point"
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = {
                            searchQuery = it
                            if (searchError != null) searchError = null
                        },
                        placeholder = { Text("Search $targetTitle (street, beach, park)", fontSize = 12.sp) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { runSearch() }),
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp)
                    )
                    IconButton(
                        onClick = runSearch,
                        enabled = !isSearching && searchQuery.trim().length >= 2,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(if (searchQuery.trim().length >= 2) palette.cyan else palette.bgTile)
                    ) {
                        if (isSearching) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = palette.onAccentButton)
                        } else {
                            Icon(
                                Icons.Rounded.Search,
                                contentDescription = "Search place",
                                tint = if (searchQuery.trim().length >= 2) palette.onAccentButton else palette.textMuted
                            )
                        }
                    }
                }

                if (!searchError.isNullOrBlank()) {
                    Text(
                        text = searchError!!,
                        color = palette.coral,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                if (searchResults.isNotEmpty()) {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = palette.bgTile),
                        border = BorderStroke(1.2.dp, palette.cyan.copy(alpha = 0.65f)),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "Tap a place to set $targetTitle",
                                color = palette.cyan,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                            searchResults.forEach { item ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(palette.bgCard.copy(alpha = 0.55f))
                                        .clickable {
                                            when (activePoint) {
                                                "via" -> {
                                                    viaLat = item.lat
                                                    viaLon = item.lon
                                                    viaLabel = item.name
                                                    webViewRef?.evaluateJavascript("window.setViaPin(${item.lat}, ${item.lon}, true);", null)
                                                }
                                                "end" -> {
                                                    endLat = item.lat
                                                    endLon = item.lon
                                                    endLabel = item.name
                                                    mode = "one_way"
                                                    webViewRef?.evaluateJavascript("window.setEndPin(${item.lat}, ${item.lon}, true);", null)
                                                }
                                                else -> {
                                                    startLat = item.lat
                                                    startLon = item.lon
                                                    startLabel = item.name
                                                    webViewRef?.evaluateJavascript("window.setStartPin(${item.lat}, ${item.lon}, true);", null)
                                                }
                                            }
                                            activePoint = "start"
                                            searchResults = emptyList()
                                            searchQuery = ""
                                            searchError = null
                                        }
                                        .padding(horizontal = 8.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        Icons.Rounded.LocationOn,
                                        contentDescription = null,
                                        tint = palette.cyan,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(item.name, color = palette.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                        Text(item.fullName, color = palette.textMuted, fontSize = 10.sp, maxLines = 1)
                                    }
                                }
                            }
                        }
                    }
                }

                // Distance + Trip Type + Clear Box Prioritization Card
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = palette.bgTile),
                    shape = RoundedCornerShape(24.dp)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Target distance", color = palette.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            val roundedKm = ((distanceKm * 2f).roundToInt() / 2.0)
                            Text("$roundedKm km", color = palette.cyan, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(3f, 5f, 8f, 10f, 15f, 21f).forEach { km ->
                                FilterChip(
                                    selected = kotlin.math.abs(distanceKm - km) < 0.3f,
                                    onClick = { distanceKm = km },
                                    label = { Text("${km.toInt()}K", fontSize = 11.sp) }
                                )
                            }
                        }

                        Slider(
                            value = distanceKm,
                            onValueChange = { distanceKm = it },
                            valueRange = 2f..25f
                        )

                        // Round Trip vs One-Way
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("round_trip" to "Round Trip", "one_way" to "One-Way").forEach { (key, label) ->
                                val selected = mode == key
                                Card(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable {
                                            mode = key
                                            if (key == "round_trip") {
                                                if (activePoint == "end") activePoint = "start"
                                                endLat = null
                                                endLon = null
                                                endLabel = null
                                                webViewRef?.evaluateJavascript("window.setEndPin(null, null, false);", null)
                                            }
                                        },
                                    colors = CardDefaults.cardColors(containerColor = if (selected) palette.aiBg else palette.bgCard),
                                    border = BorderStroke(if (selected) 1.5.dp else 1.dp, if (selected) palette.cyan else palette.trackBg),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Box(modifier = Modifier.fillMaxWidth().padding(vertical = 9.dp), contentAlignment = Alignment.Center) {
                                        Text(label, color = if (selected) palette.cyan else palette.textSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }

                        // Compact Route Priorities
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PriorityCheckboxBox(
                                title = "Beach & Waterfront",
                                subtitle = "Coastal & parks",
                                checked = preferBeach,
                                accent = palette.cyan,
                                modifier = Modifier.weight(1f),
                                onToggle = { preferBeach = !preferBeach }
                            )
                            PriorityCheckboxBox(
                                title = "Few Crossings",
                                subtitle = "Avoid lights",
                                checked = avoidCrossings,
                                accent = palette.emerald,
                                modifier = Modifier.weight(1f),
                                onToggle = { avoidCrossings = !avoidCrossings }
                            )
                        }

                        Button(
                            onClick = runPlan,
                            enabled = !isPlanning,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = palette.cyan)
                        ) {
                            if (isPlanning) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = palette.onAccentButton)
                                Spacer(Modifier.width(8.dp))
                                Text("Optimizing beach & crossing-free paths...", color = palette.onAccentButton, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            } else {
                                Icon(Icons.Rounded.Route, contentDescription = null, tint = palette.onAccentButton, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Find Best Running Route", color = palette.onAccentButton, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            }
                        }
                    }
                }

                if (!planError.isNullOrBlank()) {
                    Text(planError!!, color = palette.coral, fontSize = 12.sp)
                }

                // Route Options & Results Card
                if (routes.isNotEmpty() && activeRoute != null) {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = palette.bgTile),
                        shape = RoundedCornerShape(24.dp)
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                routes.forEachIndexed { idx, r ->
                                    FilterChip(
                                        selected = selectedRouteIdx == idx,
                                        onClick = {
                                            selectedRouteIdx = idx
                                            pushedCourse = null
                                        },
                                        label = { Text("#${idx + 1} ${r.name} (${r.score})", fontSize = 11.sp) }
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(activeRoute.name, color = palette.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                                    Text("${activeRoute.kind} · ~${activeRoute.estimatedDurationMin} min", color = palette.textSecondary, fontSize = 11.sp)
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(palette.emerald.copy(alpha = 0.16f))
                                        .padding(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Text("Score ${activeRoute.score}/100", color = palette.emerald, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }

                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                RouteStatChip("DISTANCE", "${activeRoute.distanceKm} km", palette.cyan, Modifier.weight(1f))
                                RouteStatChip(
                                    "CROSSINGS",
                                    "${activeRoute.roadCrossings}",
                                    if (activeRoute.roadCrossings <= 3) palette.emerald else palette.amber,
                                    Modifier.weight(1f)
                                )
                                RouteStatChip("BEACH", "${activeRoute.beachPercent}%", palette.cyan, Modifier.weight(1f))
                                RouteStatChip("CAR-FREE", "${activeRoute.carFreePercent}%", palette.emerald, Modifier.weight(1f))
                            }

                            HorizontalDivider(color = palette.trackBg)

                            if (pushedCourse != null && pushedCourse?.status == "ok") {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(palette.emerald.copy(alpha = 0.14f))
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = palette.emerald, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = if (pushedCourse?.queuedToWatch == true) {
                                                "Queued · ${pushedCourse?.deviceName ?: "Watch"}"
                                            } else {
                                                "Saved to Courses"
                                            },
                                            color = palette.emerald,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    pushedCourse?.garminUrl?.let { url ->
                                        OutlinedButton(
                                            onClick = { onOpenGarminUrl(url) },
                                            modifier = Modifier.fillMaxWidth(),
                                            shape = RoundedCornerShape(10.dp),
                                            border = BorderStroke(1.dp, palette.emerald)
                                        ) {
                                            Text("Open Garmin Connect App", color = palette.emerald, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                            Spacer(Modifier.width(6.dp))
                                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, tint = palette.emerald, modifier = Modifier.size(14.dp))
                                        }
                                    }
                                }
                            } else {
                                Button(
                                    onClick = {
                                        scope.launch {
                                            isPushingCourse = true
                                            planError = null
                                            val cname = "${activeRoute.name} (${activeRoute.distanceKm}km)"
                                            DashboardRepository.pushRouteToGarmin(context, cname, activeRoute.points)
                                                .onSuccess { pushedCourse = it }
                                                .onFailure { planError = it.message ?: "Garmin course upload failed" }
                                            isPushingCourse = false
                                        }
                                    },
                                    enabled = !isPushingCourse,
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = palette.emerald)
                                ) {
                                    if (isPushingCourse) {
                                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = palette.onAccentButton)
                                        Spacer(Modifier.width(8.dp))
                                        Text("Uploading GPX Course to Garmin...", color = palette.onAccentButton, fontWeight = FontWeight.Bold)
                                    } else {
                                        Icon(Icons.Rounded.Watch, contentDescription = null, tint = palette.onAccentButton, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Send Route to Garmin Watch (Course)", color = palette.onAccentButton, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }

                            OutlinedButton(
                                onClick = { onOpenMapsUrl(activeRoute.googleMapsUrl) },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, tint = palette.cyan, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Open in Google Maps", color = palette.cyan, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                Spacer(Modifier.height(bottomDockClearance))
                }
            }
        }
    }

@Composable
private fun WaypointSelectorRow(
    roleLabel: String,
    valueText: String,
    dotColor: Color,
    isSelected: Boolean,
    canClear: Boolean,
    onSelect: () -> Unit,
    onClear: () -> Unit
) {
    val palette = LocalAppColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (isSelected) palette.aiBg else palette.bgCard)
            .clickable { onSelect() }
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(dotColor)
        )
        Spacer(Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = if (isSelected) "$roleLabel · Active" else roleLabel,
                color = if (isSelected) dotColor else palette.textMuted,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = valueText,
                color = if (canClear || roleLabel == "Start") palette.textPrimary else palette.textSecondary,
                fontSize = 12.sp,
                fontWeight = if (canClear || roleLabel == "Start") FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1
            )
        }
        if (canClear) {
            IconButton(onClick = onClear, modifier = Modifier.size(28.dp)) {
                Icon(Icons.Rounded.Close, contentDescription = "Clear $roleLabel", tint = palette.textMuted, modifier = Modifier.size(16.dp))
            }
        } else if (!isSelected) {
            Icon(Icons.Rounded.AddLocationAlt, contentDescription = "Set $roleLabel", tint = dotColor.copy(alpha = 0.85f), modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun PriorityCheckboxBox(
    title: String,
    subtitle: String,
    checked: Boolean,
    accent: Color,
    modifier: Modifier = Modifier,
    onToggle: () -> Unit
) {
    val palette = LocalAppColors.current
    Card(
        modifier = modifier
            .clickable { onToggle() },
        colors = CardDefaults.cardColors(
            containerColor = if (checked) palette.aiBg else palette.bgCard
        ),
        border = BorderStroke(
            width = if (checked) 1.5.dp else 1.dp,
            color = if (checked) accent else palette.trackBg
        ),
        shape = RoundedCornerShape(14.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(
                checked = checked,
                onCheckedChange = { onToggle() },
                colors = CheckboxDefaults.colors(
                    checkedColor = accent,
                    checkmarkColor = palette.onAccentButton
                ),
                modifier = Modifier.size(34.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = if (checked) palette.textPrimary else palette.textSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                Text(
                    text = subtitle,
                    color = palette.textMuted,
                    fontSize = 9.sp,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun RouteStatChip(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    val palette = LocalAppColors.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(palette.bgPill)
            .padding(vertical = 7.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(label, color = palette.textMuted, fontSize = 8.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        Spacer(Modifier.height(2.dp))
        Text(value, color = color, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}
