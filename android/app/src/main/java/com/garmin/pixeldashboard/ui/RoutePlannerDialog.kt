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
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MyLocation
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.garmin.pixeldashboard.data.DashboardRepository
import com.garmin.pixeldashboard.data.PlaceSearchItem
import com.garmin.pixeldashboard.data.PlannedRoute
import com.garmin.pixeldashboard.data.PushRouteGarminResponse
import com.garmin.pixeldashboard.data.RoutePlanRequest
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

            window.setEndPin = function(lat, lon) {
              if (endMarker) { map.removeLayer(endMarker); endMarker = null; }
              if (lat !== null && lon !== null) {
                endMarker = L.circleMarker([lat, lon], {
                  radius: 9, fillColor: '#F43F5E', color: '#ffffff', weight: 3, opacity: 1, fillOpacity: 0.98
                }).addTo(map);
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

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun RoutePlannerDialog(
    initialDistanceKm: Double = 8.0,
    onOpenGarminUrl: (String) -> Unit,
    onOpenMapsUrl: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalAppColors.current
    val isDark = isSystemInDarkTheme()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val initialLoc = remember { getBestLastKnownLocation(context) }
    var startLat by remember { mutableDoubleStateOf(initialLoc?.latitude ?: 32.0835) }
    var startLon by remember { mutableDoubleStateOf(initialLoc?.longitude ?: 34.7692) }
    var startLabel by remember {
        mutableStateOf(if (initialLoc != null) "Current GPS Location" else "Tap map, use GPS, or search start")
    }
    var isLocating by remember { mutableStateOf(false) }

    var mode by remember { mutableStateOf("round_trip") } // round_trip | one_way
    var pickingEnd by remember { mutableStateOf(false) }
    var endLat by remember { mutableStateOf<Double?>(null) }
    var endLon by remember { mutableStateOf<Double?>(null) }

    var distanceKm by remember { mutableFloatStateOf(initialDistanceKm.toFloat().coerceIn(2f, 25f)) }
    var preferBeach by remember { mutableStateOf(true) }
    var avoidCrossings by remember { mutableStateOf(true) }

    var searchQuery by remember { mutableStateOf("") }
    var isSearching by remember { mutableStateOf(false) }
    var searchResults by remember { mutableStateOf<List<PlaceSearchItem>>(emptyList()) }

    var isPlanning by remember { mutableStateOf(false) }
    var planError by remember { mutableStateOf<String?>(null) }
    var routes by remember { mutableStateOf<List<PlannedRoute>>(emptyList()) }
    var selectedRouteIdx by remember { mutableIntStateOf(0) }

    var isPushingCourse by remember { mutableStateOf(false) }
    var pushedCourse by remember { mutableStateOf<PushRouteGarminResponse?>(null) }

    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var mapReady by remember { mutableStateOf(false) }

    val applyLocationToStart: (Location) -> Unit = { loc ->
        startLat = loc.latitude
        startLon = loc.longitude
        startLabel = "My Location (${String.format("%.4f", loc.latitude)}, ${String.format("%.4f", loc.longitude)})"
        pickingEnd = false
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

    LaunchedEffect(activeRoute?.id, mapReady) {
        val wv = webViewRef ?: return@LaunchedEffect
        if (!mapReady) return@LaunchedEffect
        if (activeRoute != null && activeRoute.points.size >= 2) {
            val ptsJson = activeRoute.points.joinToString(",", "[", "]") { p -> "[${p[0]},${p[1]}]" }
            val crossJson = activeRoute.crossingPoints.joinToString(",", "[", "]") { p -> "[${p[0]},${p[1]}]" }
            wv.evaluateJavascript("window.drawRoute($ptsJson, $crossJson);", null)
        }
    }

    val runSearch: () -> Unit = {
        val q = searchQuery.trim()
        if (q.length >= 2 && !isSearching) {
            scope.launch {
                isSearching = true
                planError = null
                DashboardRepository.searchPlaces(context, q).onSuccess {
                    searchResults = it
                    if (it.isEmpty()) planError = "No places found for '$q'."
                }.onFailure { ex ->
                    planError = ex.message ?: "Search failed"
                }
                isSearching = false
            }
        }
    }

    val runPlan: () -> Unit = {
        scope.launch {
            isPlanning = true
            planError = null
            pushedCourse = null
            val req = RoutePlanRequest(
                startLat = startLat,
                startLon = startLon,
                distanceKm = ((distanceKm * 2f).roundToInt() / 2.0),
                mode = mode,
                preferBeach = preferBeach,
                avoidCrossings = avoidCrossings,
                endLat = if (mode == "one_way") endLat else null,
                endLon = if (mode == "one_way") endLon else null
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

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(palette.bgCard)
                .statusBarsPadding()
        ) {
            // Top bar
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
                        text = if (pickingEnd) "Tap map to place Finish pin" else startLabel,
                        color = if (pickingEnd) palette.coral else palette.cyan,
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

            // Interactive Bundled Leaflet OpenStreetMap
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(265.dp)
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
                            settings.userAgentString = "GarminLiveDashboard/2.3.2 (Android)"
                            webViewClient = object : WebViewClient() {
                                override fun onPageFinished(view: WebView?, url: String?) {
                                    mapReady = true
                                    view?.evaluateJavascript("if (window.map) { map.invalidateSize(true); }", null)
                                }
                            }
                            addJavascriptInterface(
                                MapJsBridge { lat, lon ->
                                    if (pickingEnd && mode == "one_way") {
                                        endLat = lat
                                        endLon = lon
                                        pickingEnd = false
                                        evaluateJavascript("window.setEndPin($lat, $lon);", null)
                                    } else {
                                        startLat = lat
                                        startLon = lon
                                        startLabel = "Pinned (${String.format("%.4f", lat)}, ${String.format("%.4f", lon)})"
                                        evaluateJavascript("window.setStartPin($lat, $lon, false);", null)
                                    }
                                },
                                "AndroidMap"
                            )
                            loadDataWithBaseURL(
                                "https://garmin-live-dashboard.app/",
                                buildBundledLeafletHtml(ctx, isDark, startLat, startLon),
                                "text/html",
                                "UTF-8",
                                null
                            )
                            webViewRef = this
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
                        text = "● Start  ● Crossing  Tap map to move pin",
                        color = palette.textSecondary,
                        fontSize = 10.sp
                    )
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
                        Text("Start From My Current Location", color = palette.cyan, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                }

                // Or Search Any Start Location
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Or search start (e.g. Gordon Beach, Park)", fontSize = 12.sp) },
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
                            .size(46.dp)
                            .clip(CircleShape)
                            .background(palette.bgTile)
                    ) {
                        if (isSearching) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = palette.cyan)
                        } else {
                            Icon(Icons.Rounded.Search, contentDescription = "Search place", tint = palette.cyan)
                        }
                    }
                }

                if (searchResults.isNotEmpty()) {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = palette.bgTile),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            searchResults.forEach { item ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable {
                                            if (pickingEnd && mode == "one_way") {
                                                endLat = item.lat
                                                endLon = item.lon
                                                pickingEnd = false
                                                webViewRef?.evaluateJavascript("window.setEndPin(${item.lat}, ${item.lon});", null)
                                            } else {
                                                startLat = item.lat
                                                startLon = item.lon
                                                startLabel = item.name
                                                webViewRef?.evaluateJavascript("window.setStartPin(${item.lat}, ${item.lon}, true);", null)
                                            }
                                            searchResults = emptyList()
                                            searchQuery = ""
                                        }
                                        .padding(horizontal = 8.dp, vertical = 6.dp)
                                ) {
                                    Text(item.name, color = palette.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                    Text(item.fullName, color = palette.textMuted, fontSize = 10.sp, maxLines = 1)
                                }
                            }
                        }
                    }
                }

                // Distance + Trip Type + Clear Box Prioritization Card
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = palette.bgTile),
                    shape = RoundedCornerShape(18.dp)
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("TARGET DISTANCE", color = palette.textMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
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
                                                pickingEnd = false
                                                endLat = null
                                                endLon = null
                                                webViewRef?.evaluateJavascript("window.setEndPin(null, null);", null)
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

                        if (mode == "one_way") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (endLat != null) "Finish pinned on map" else "Finish: Auto best beach/scenic direction",
                                    color = palette.textSecondary,
                                    fontSize = 11.sp,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    onClick = {
                                        if (endLat != null) {
                                            endLat = null
                                            endLon = null
                                            pickingEnd = false
                                            webViewRef?.evaluateJavascript("window.setEndPin(null, null);", null)
                                        } else {
                                            pickingEnd = !pickingEnd
                                        }
                                    }
                                ) {
                                    Text(
                                        text = when {
                                            endLat != null -> "Clear End"
                                            pickingEnd -> "Cancel Tap"
                                            else -> "Pick End on Map"
                                        },
                                        color = palette.cyan,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }

                        // Clear Box Selection for Route Priorities
                        Text("ROUTE PRIORITIES", color = palette.textMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        PriorityCheckboxBox(
                            title = "Beach & Waterfront Priority",
                            subtitle = "Strongly prefer coastal promenades, beaches & parks",
                            checked = preferBeach,
                            accent = palette.cyan,
                            onToggle = { preferBeach = !preferBeach }
                        )
                        PriorityCheckboxBox(
                            title = "Least Road Crossings",
                            subtitle = "Avoid traffic signals, intersections & busy roads",
                            checked = avoidCrossings,
                            accent = palette.emerald,
                            onToggle = { avoidCrossings = !avoidCrossings }
                        )

                        Button(
                            onClick = runPlan,
                            enabled = !isPlanning,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = palette.cyan)
                        ) {
                            if (isPlanning) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color(0xFF06101B))
                                Spacer(Modifier.width(8.dp))
                                Text("Optimizing beach & crossing-free paths...", color = Color(0xFF06101B), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            } else {
                                Icon(Icons.Rounded.Route, contentDescription = null, tint = Color(0xFF06101B), modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Find Best Running Route", color = Color(0xFF06101B), fontWeight = FontWeight.Bold, fontSize = 13.sp)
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
                        shape = RoundedCornerShape(20.dp)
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
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(palette.emerald.copy(alpha = 0.15f))
                                        .clickable { pushedCourse?.garminUrl?.let { onOpenGarminUrl(it) } }
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = palette.emerald, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = "Course uploaded to Garmin Connect — sync your watch! (Open ↗)",
                                        color = palette.emerald,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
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
                                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color(0xFF06101B))
                                        Spacer(Modifier.width(8.dp))
                                        Text("Uploading GPX Course to Garmin...", color = Color(0xFF06101B), fontWeight = FontWeight.Bold)
                                    } else {
                                        Icon(Icons.Rounded.Watch, contentDescription = null, tint = Color(0xFF06101B), modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Send Route to Garmin Watch (Course)", color = Color(0xFF06101B), fontWeight = FontWeight.Bold)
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

                Spacer(Modifier.height(18.dp))
            }
        }
    }
}

@Composable
private fun PriorityCheckboxBox(
    title: String,
    subtitle: String,
    checked: Boolean,
    accent: Color,
    onToggle: () -> Unit
) {
    val palette = LocalAppColors.current
    Card(
        modifier = Modifier
            .fillMaxWidth()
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
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(
                checked = checked,
                onCheckedChange = { onToggle() },
                colors = CheckboxDefaults.colors(
                    checkedColor = accent,
                    checkmarkColor = Color(0xFF06101B)
                )
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = if (checked) palette.textPrimary else palette.textSecondary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = subtitle,
                    color = palette.textMuted,
                    fontSize = 11.sp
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
