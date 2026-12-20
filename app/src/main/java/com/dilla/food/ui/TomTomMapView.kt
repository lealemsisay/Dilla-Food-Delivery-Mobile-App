package com.dilla.food.ui

import android.Manifest
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.webkit.JavascriptInterface
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import com.dilla.food.BuildConfig
import com.dilla.food.data.*
import kotlin.math.*

/**
 * Interactive TomTom map for an order.
 *
 * Everything shown comes from real data: the delivery destination from the
 * order's saved address, the rider marker from persisted rider coordinates and
 * the blue dot from the device's own location fix. Distance and ETA come from
 * a real TomTom Routing request. When the TomTom API key is missing or the map
 * fails to load, the card explains the problem instead of showing demo
 * numbers.
 *
 * Note: the installed SDK is the TomTom Maps SDK for Web (inside a WebView).
 * It renders maps, markers and routes but does not provide native
 * turn-by-turn voice guidance - that requires the TomTom Navigation SDK.
 */
@Composable
fun TomTomMapView(
    order: PlacedOrder,
    modifier: Modifier = Modifier,
    navigateToPickup: Boolean = false
) {
    val context = LocalContext.current
    val apiKey = BuildConfig.TOMTOM_API_KEY
    val configured = apiKey.isNotBlank()

    var isExpanded by remember { mutableStateOf(false) }
    var mapReady by remember { mutableStateOf(false) }
    var mapError by remember { mutableStateOf<String?>(null) }

    // ---- Device location (real fix, permission-aware) ----
    var userLocation by remember { mutableStateOf<Location?>(null) }
    var permissionRequested by rememberSaveable { mutableStateOf(false) }
    val hasLocationPermission = ContextCompat.checkSelfPermission(
        context, Manifest.permission.ACCESS_FINE_LOCATION
    ) == PackageManager.PERMISSION_GRANTED

    fun readCurrentLocation() {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION)
            != PackageManager.PERMISSION_GRANTED
        ) return
        val manager = context.getSystemService(LocationManager::class.java) ?: return
        val lastKnown = listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER
        ).firstNotNullOfOrNull { provider ->
            runCatching {
                if (manager.isProviderEnabled(provider)) manager.getLastKnownLocation(provider) else null
            }.getOrNull()
        }
        if (lastKnown != null) userLocation = lastKnown
        // Fresh single fix (backported by androidx.core on older API levels).
        val provider = when {
            manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
            manager.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
            else -> return
        }
        runCatching {
            LocationManagerCompat.getCurrentLocation(
                manager,
                provider,
                null as androidx.core.os.CancellationSignal?,
                ContextCompat.getMainExecutor(context),
                androidx.core.util.Consumer<Location?> { location ->
                    if (location != null) userLocation = location
                }
            )
        }
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { granted ->
        if (granted.values.any { it }) readCurrentLocation()
    }

    LaunchedEffect(Unit) {
        if (hasLocationPermission) {
            readCurrentLocation()
        } else if (!permissionRequested) {
            // Ask once per screen visit; Android itself stops re-showing the
            // dialog after repeated denials.
            permissionRequested = true
            locationPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }
    }

    // ---- Real coordinates only ----
    val destLat = order.deliveryAddress.latitude
    val destLng = order.deliveryAddress.longitude
    val hasDestination = destLat != 0.0 && destLng != 0.0
    val restaurantLat = order.restaurantLat
    val restaurantLng = order.restaurantLng
    val hasRestaurant = restaurantLat != 0.0 && restaurantLng != 0.0
    val riderLat = order.riderLat
    val riderLng = order.riderLng
    val hasRider = (order.riderUid.isNotBlank() || order.riderName.isNotBlank()) &&
        riderLat != 0.0 && riderLng != 0.0
    val hasUser = userLocation != null

    // Rider navigation targets the restaurant before pickup and the customer
    // after pickup; customer tracking always targets the customer address.
    val routeDestLat = if (navigateToPickup && hasRestaurant) restaurantLat else destLat
    val routeDestLng = if (navigateToPickup && hasRestaurant) restaurantLng else destLng
    val hasRouteDestination = routeDestLat != 0.0 && routeDestLng != 0.0

    val riderLocationText = remember(order.riderLocationUpdatedAt, order.riderLastUpdated) {
        val updatedAt = order.riderLocationUpdatedAt
        if (updatedAt <= 0L) order.riderLastUpdated.ifBlank { "No rider location yet" }
        else {
            val ageMs = System.currentTimeMillis() - updatedAt
            when {
                ageMs < 60_000L -> "Updated just now"
                ageMs < 3_600_000L -> "Updated ${ageMs / 60_000L} min ago"
                else -> "Stale location (${ageMs / 3_600_000L}h old)"
            }
        }
    }

    // ---- Real route (distance + ETA) with rerouting ----
    var route by remember(order.id) { mutableStateOf<TomTomRoute?>(null) }
    var routeError by remember(order.id) { mutableStateOf<String?>(null) }
    var lastRouteOrigin by remember(order.id) { mutableStateOf<Pair<Double, Double>?>(null) }
    var routeLoading by remember(order.id) { mutableStateOf(false) }

    // Rider navigation starts from the rider's own device fix; customer
    // tracking follows the rider coordinates published to Firestore.
    val originLat = when {
        navigateToPickup && userLocation != null -> userLocation!!.latitude
        hasRider -> riderLat
        else -> userLocation?.latitude
    }
    val originLng = when {
        navigateToPickup && userLocation != null -> userLocation!!.longitude
        hasRider -> riderLng
        else -> userLocation?.longitude
    }

    LaunchedEffect(order.id, originLat, originLng, routeDestLat, routeDestLng, configured) {
        if (!configured || originLat == null || originLng == null || !hasRouteDestination) return@LaunchedEffect
        // Reroute only after the rider actually moved (avoids request spam).
        val previous = lastRouteOrigin
        if (previous != null && haversineMeters(previous.first, previous.second, originLat, originLng) < 30) {
            return@LaunchedEffect
        }
        lastRouteOrigin = originLat to originLng
        routeLoading = true
        TomTomMapService.calculateRoute(
            originLat = originLat,
            originLng = originLng,
            destLat = routeDestLat,
            destLng = routeDestLng,
            onResult = {
                route = it
                routeError = null
                routeLoading = false
            },
            onError = {
                route = null
                routeError = it.localizedMessage ?: "Route unavailable."
                routeLoading = false
            }
        )
    }

    val centerLat = when {
        hasRider -> riderLat
        hasDestination -> destLat
        else -> TomTomMapService.DEFAULT_DILLA_LAT
    }
    val centerLng = when {
        hasRider -> riderLng
        hasDestination -> destLng
        else -> TomTomMapService.DEFAULT_DILLA_LNG
    }

    val htmlContent = remember(apiKey, order.id) { buildTomTomHtml(apiKey, centerLat, centerLng) }

    // The WebView is created once per map content and reused: markers and the
    // route are pushed in through JavaScript instead of reloading the page.
    val webView = remember(configured, htmlContent) {
        if (!configured) null
        else WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            setBackgroundColor(android.graphics.Color.TRANSPARENT)
            addJavascriptInterface(
                object {
                    @JavascriptInterface
                    fun onMapReady() {
                        post { mapReady = true; mapError = null }
                    }

                    @JavascriptInterface
                    fun onMapError(message: String) {
                        post { mapError = message }
                    }
                },
                "AndroidBridge"
            )
            webViewClient = object : WebViewClient() {
                override fun onReceivedError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    error: WebResourceError?
                ) {
                    super.onReceivedError(view, request, error)
                    if (request?.isForMainFrame == true) {
                        mapError = error?.description?.toString() ?: "Could not load the map page."
                    }
                }
            }
            loadDataWithBaseURL("https://localhost", htmlContent, "text/html", "UTF-8", null)
        }
    }

    // Push the freshly calculated route into the already loaded map.
    LaunchedEffect(route, mapReady) {
        val current = route ?: return@LaunchedEffect
        if (!mapReady || current.polylinePoints.isEmpty()) return@LaunchedEffect
        val coordinates = current.polylinePoints.joinToString(",") { (lat, lng) -> "[$lng,$lat]" }
        webView?.evaluateJavascript("window.setRoute([$coordinates]);", null)
    }

    // Live rider marker updates without reloading the map.
    LaunchedEffect(riderLat, riderLng, mapReady) {
        if (!mapReady || !hasRider) return@LaunchedEffect
        webView?.evaluateJavascript("window.setRider($riderLat, $riderLng);", null)
    }

    // Live device-location marker.
    LaunchedEffect(userLocation, mapReady) {
        val location = userLocation ?: return@LaunchedEffect
        if (!mapReady) return@LaunchedEffect
        webView?.evaluateJavascript("window.setUser(${location.latitude}, ${location.longitude});", null)
    }

    // Live destination marker.
    LaunchedEffect(destLat, destLng, mapReady) {
        if (!mapReady || !hasDestination) return@LaunchedEffect
        webView?.evaluateJavascript("window.setDestination($destLat, $destLng);", null)
    }

    // Restaurant (pickup) marker, only when the order recorded its coordinates.
    LaunchedEffect(restaurantLat, restaurantLng, mapReady) {
        if (!mapReady || !hasRestaurant) return@LaunchedEffect
        webView?.evaluateJavascript("window.setRestaurant($restaurantLat, $restaurantLng);", null)
    }

    // Release the WebView (and its renderer) when the map leaves the screen.
    DisposableEffect(webView) {
        val current = webView
        onDispose {
            current?.stopLoading()
            current?.destroy()
        }
    }

    val etaText = when {
        !configured -> "TomTom is not configured. Add tomtom.api.key to local.properties and rebuild."
        route != null ->
            "${if (navigateToPickup) "Rider to pickup" else "Rider to you"}: ${"%.1f".format(route!!.lengthKm)} km · ETA ${route!!.travelTimeMinutes} min"
        routeLoading -> "Calculating live distance and arrival time…"
        routeError != null -> "Live ETA unavailable: $routeError"
        !hasRouteDestination -> "Destination has no map coordinates yet."
        originLat == null -> "Waiting for rider or device location…"
        else -> "Waiting for route data…"
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(if (isExpanded) 320.dp else 230.dp),
        shape = RoundedCornerShape(18.dp),
        color = SurfaceContainer,
        shadowElevation = 3.dp
    ) {
        Box(Modifier.fillMaxSize()) {
            if (!configured) {
                Column(
                    Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(Icons.Default.Place, contentDescription = null, tint = PrimaryColor, modifier = Modifier.size(36.dp))
                    Spacer(Modifier.height(8.dp))
                    Text("Map unavailable", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = InkColor)
                    Text(
                        if (BuildConfig.DEBUG) {
                            "Missing TomTom API key.\nAdd tomtom.api.key=<your key> to local.properties and rebuild.\n" +
                                "The key needs the Maps SDK for Web, Routing and Search APIs enabled."
                        } else {
                            "The live map is temporarily unavailable. Please try again later."
                        },
                        fontSize = 11.sp,
                        color = GrayColor,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
            } else if (webView != null) {
                AndroidView(
                    factory = { webView },
                    modifier = Modifier.fillMaxSize()
                )

                if (!mapReady && mapError == null) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(SurfaceContainer.copy(alpha = 0.6f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(color = PrimaryColor, modifier = Modifier.size(28.dp))
                            Spacer(Modifier.height(8.dp))
                            Text("Loading TomTom map…", fontSize = 11.sp, color = GrayColor)
                        }
                    }
                }

                mapError?.let { message ->
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(SurfaceContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(Icons.Default.Warning, contentDescription = null, tint = PrimaryColor, modifier = Modifier.size(32.dp))
                            Spacer(Modifier.height(8.dp))
                            Text("Map could not load", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = InkColor)
                            Text(
                                if (BuildConfig.DEBUG) message else "Check your connection and try again.",
                                fontSize = 11.sp,
                                color = GrayColor,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                            )
                        }
                    }
                }
            }

            // ---- Overlay controls ----
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = Color.White.copy(alpha = 0.95f),
                        shadowElevation = 2.dp
                    ) {
                        Row(
                            Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(if (configured && mapReady) TertiaryColor else PrimaryColor)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                if (hasRider) "TomTom GPS · $riderLocationText"
                                else "TomTom GPS · Rider not located yet",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = InkColor
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        // Recenter on the rider (or the destination when no rider fix).
                        Surface(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .clickable {
                                    webView?.evaluateJavascript(
                                        "window.recenter($centerLat, $centerLng);",
                                        null
                                    )
                                },
                            shape = CircleShape,
                            color = Color.White,
                            shadowElevation = 2.dp
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.Place, contentDescription = "Recenter map", tint = PrimaryColor, modifier = Modifier.size(16.dp))
                            }
                        }
                        Surface(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .clickable { isExpanded = !isExpanded },
                            shape = CircleShape,
                            color = Color.White,
                            shadowElevation = 2.dp
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    if (isExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                    contentDescription = "Expand map",
                                    tint = InkColor,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color.White.copy(alpha = 0.95f),
                    shadowElevation = 3.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Place, contentDescription = null, tint = PrimaryColor, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(etaText, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = InkColor)
                    }
                }
            }
        }
    }
}

/** Great-circle distance in meters, used to decide whether a reroute is needed. */
private fun haversineMeters(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
    val r = 6371000.0
    val dLat = Math.toRadians(lat2 - lat1)
    val dLng = Math.toRadians(lng2 - lng1)
    val a = sin(dLat / 2).pow(2) +
        cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLng / 2).pow(2)
    return 2 * r * atan2(sqrt(a), sqrt(1 - a))
}

/** Escape text embedded in a single-quoted JavaScript string. */
private fun jsEscape(value: String): String = value
    .replace("\\", "\\\\")
    .replace("'", "\\'")
    .replace("\r", " ")
    .replace("\n", " ")
    .replace("<", "&lt;")
    .replace(">", "&gt;")

/**
 * Map page. The map is created once; markers and the route are updated from
 * Kotlin through window.setRider / setUser / setRoute / recenter so updates
 * never reload the page.
 */
private fun buildTomTomHtml(apiKey: String, centerLat: Double, centerLng: Double): String = """
<!DOCTYPE html>
<html>
<head>
  <meta name="viewport" content="initial-scale=1.0, width=device-width, user-scalable=no" />
  <link rel="stylesheet" type="text/css" href="https://api.tomtom.com/maps-sdk-for-web/cdn/6.x/6.25.0/maps/maps.css"/>
  <script src="https://api.tomtom.com/maps-sdk-for-web/cdn/6.x/6.25.0/maps/maps-web.min.js"></script>
  <style>
    html, body, #map { width: 100%; height: 100%; margin: 0; padding: 0; background: #f0eded; }
    .tt-popup-content { font-family: sans-serif; font-size: 11px; padding: 6px; }
  </style>
</head>
<body>
  <div id="map"></div>
  <script>
    var apiKey = '${jsEscape(apiKey)}';
    var map = tt.map({
      key: apiKey,
      container: 'map',
      center: [$centerLng, $centerLat],
      zoom: 14.5
    });
    map.addControl(new tt.NavigationControl());

    var riderMarker = null, userMarker = null, destMarker = null, restaurantMarker = null;

    function reportError(message) {
      try { if (window.AndroidBridge) AndroidBridge.onMapError(String(message)); } catch (e) {}
    }

    map.on('load', function () {
      try { if (window.AndroidBridge) AndroidBridge.onMapReady(); } catch (e) {}
    });
    map.on('error', function (event) {
      reportError((event && event.error && event.error.message) || 'TomTom map error');
    });

    window.setRider = function (lat, lng) {
      if (!riderMarker) {
        riderMarker = new tt.Marker({ color: '#AD292A' }).setLngLat([lng, lat])
          .setPopup(new tt.Popup({ offset: 25 }).setHTML('<b>Rider</b>')).addTo(map);
      } else {
        riderMarker.setLngLat([lng, lat]);
      }
    };

    window.setUser = function (lat, lng) {
      if (!userMarker) {
        userMarker = new tt.Marker({ color: '#1A73E8' }).setLngLat([lng, lat])
          .setPopup(new tt.Popup({ offset: 25 }).setHTML('<b>You are here</b>')).addTo(map);
      } else {
        userMarker.setLngLat([lng, lat]);
      }
    };

    window.setDestination = function (lat, lng) {
      if (!destMarker) {
        destMarker = new tt.Marker({ color: '#FEA53C' }).setLngLat([lng, lat])
          .setPopup(new tt.Popup({ offset: 25 }).setHTML('<b>Delivery destination</b>')).addTo(map);
      } else {
        destMarker.setLngLat([lng, lat]);
      }
    };

    window.setRestaurant = function (lat, lng) {
      if (!restaurantMarker) {
        restaurantMarker = new tt.Marker({ color: '#186A22' }).setLngLat([lng, lat])
          .setPopup(new tt.Popup({ offset: 25 }).setHTML('<b>Restaurant pickup</b>')).addTo(map);
      } else {
        restaurantMarker.setLngLat([lng, lat]);
      }
    };

    window.setRoute = function (coordinates) {
      if (!coordinates || coordinates.length < 2) return;
      var data = {
        type: 'Feature',
        properties: {},
        geometry: { type: 'LineString', coordinates: coordinates }
      };
      if (map.getSource('route')) {
        map.getSource('route').setData(data);
      } else {
        map.addLayer({
          id: 'route',
          type: 'line',
          source: { type: 'geojson', data: data },
          paint: { 'line-color': '#AD292A', 'line-width': 5, 'line-opacity': 0.85 }
        });
      }
    };

    window.recenter = function (lat, lng) {
      map.easeTo({ center: [lng, lat], zoom: 15 });
    };
  </script>
</body>
</html>
""".trimIndent()
