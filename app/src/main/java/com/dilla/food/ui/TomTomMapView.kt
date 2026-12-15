package com.dilla.food.ui

import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.dilla.food.BuildConfig
import com.dilla.food.data.*

/**
 * Interactive TomTom map with the rider, pickup and drop-off markers.
 *
 * The displayed distance/ETA come from a real TomTom Routing request. When no
 * API key is configured the map is not rendered and the card explains how to
 * configure it instead of silently showing demo numbers.
 */
@Composable
fun TomTomMapView(
    order: PlacedOrder,
    modifier: Modifier = Modifier,
    onRecenter: () -> Unit = {}
) {
    var isMapExpanded by remember { mutableStateOf(false) }
    val apiKey = BuildConfig.TOMTOM_API_KEY
    val configured = apiKey.isNotBlank()

    val pickupLat = order.deliveryAddress.latitude - 0.003
    val pickupLng = order.deliveryAddress.longitude - 0.004
    val riderLat = order.riderLat
    val riderLng = order.riderLng
    val destLat = order.deliveryAddress.latitude
    val destLng = order.deliveryAddress.longitude

    var route by remember(order.id) { mutableStateOf<TomTomRoute?>(null) }
    var routeError by remember(order.id) { mutableStateOf<String?>(null) }

    LaunchedEffect(order.id, riderLat, riderLng, destLat, destLng, configured) {
        if (!configured) return@LaunchedEffect
        route = null
        routeError = null
        TomTomMapService.calculateRoute(
            originLat = riderLat,
            originLng = riderLng,
            destLat = destLat,
            destLng = destLng,
            onResult = { route = it; routeError = null },
            onError = {
                route = null
                routeError = it.localizedMessage ?: "Route unavailable."
            }
        )
    }

    val htmlContent = remember(order.id, riderLat, riderLng, apiKey) {
        """
        <!DOCTYPE html>
        <html>
        <head>
          <meta name="viewport" content="initial-scale=1.0, width=device-width, user-scalable=no" />
          <link rel="stylesheet" type="text/css" href="https://api.tomtom.com/maps-sdk-for-web/cdn/6.x/6.25.0/maps/maps.css"/>
          <script src="https://api.tomtom.com/maps-sdk-for-web/cdn/6.x/6.25.0/maps/maps-web.min.js"></script>
          <script src="https://api.tomtom.com/maps-sdk-for-web/cdn/6.x/6.25.0/services/services-web.min.js"></script>
          <style>
            html, body, #map { width: 100%; height: 100%; margin: 0; padding: 0; background: #f0eded; }
            .tt-popup-content { font-family: sans-serif; font-size: 11px; padding: 6px; }
          </style>
        </head>
        <body>
          <div id="map"></div>
          <script>
            const apiKey = '${jsEscape(apiKey)}';
            const map = tt.map({
              key: apiKey,
              container: 'map',
              center: [$riderLng, $riderLat],
              zoom: 14.5
            });

            map.addControl(new tt.NavigationControl());

            new tt.Marker({ color: '#186A22' })
              .setLngLat([$pickupLng, $pickupLat])
              .setPopup(new tt.Popup({ offset: 25 }).setHTML('<b>Pickup: ${jsEscape(order.restaurant)}</b>'))
              .addTo(map);

            new tt.Marker({ color: '#AD292A' })
              .setLngLat([$riderLng, $riderLat])
              .setPopup(new tt.Popup({ offset: 25 }).setHTML('<b>Rider: ${jsEscape(order.riderName)}</b><br/>${jsEscape(order.vehiclePlate)}'))
              .addTo(map);

            new tt.Marker({ color: '#FEA53C' })
              .setLngLat([$destLng, $destLat])
              .setPopup(new tt.Popup({ offset: 25 }).setHTML('<b>Dropoff: ${jsEscape(order.deliveryAddress.label)}</b><br/>${jsEscape(order.deliveryAddress.addressText)}'))
              .addTo(map);

            tt.services.calculateRoute({
              key: apiKey,
              locations: '$riderLng,$riderLat:$destLng,$destLat'
            }).then(function(response) {
              if (response && response.toGeoJson) {
                const geojson = response.toGeoJson();
                map.addLayer({
                  'id': 'route',
                  'type': 'line',
                  'source': { 'type': 'geojson', 'data': geojson },
                  'paint': { 'line-color': '#AD292A', 'line-width': 5, 'line-opacity': 0.85 }
                });
              }
            }).catch(function(err) {
              console.log("TomTom route unavailable:", err);
            });
          </script>
        </body>
        </html>
        """.trimIndent()
    }

    val currentRoute = route
    val etaText = when {
        !configured ->
            "TomTom is not configured. Add tomtom.api.key to local.properties and rebuild."
        currentRoute != null ->
            "Your rider is approximately ${"%.1f".format(currentRoute.lengthKm)} km away. Estimated arrival: ${currentRoute.travelTimeMinutes} min."
        routeError != null -> "Live ETA unavailable: $routeError"
        else -> "Calculating live distance and arrival time..."
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(if (isMapExpanded) 300.dp else 220.dp),
        shape = RoundedCornerShape(18.dp),
        color = SurfaceContainer,
        shadowElevation = 3.dp
    ) {
        Box(Modifier.fillMaxSize()) {
            if (configured) {
                AndroidView(
                    factory = { context ->
                        WebView(context).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            webViewClient = WebViewClient()
                            loadDataWithBaseURL("https://api.tomtom.com", htmlContent, "text/html", "UTF-8", null)
                        }
                    },
                    update = { webView ->
                        webView.loadDataWithBaseURL("https://api.tomtom.com", htmlContent, "text/html", "UTF-8", null)
                    },
                    modifier = Modifier.fillMaxSize()
                )
            } else {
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
                        "Set tomtom.api.key in local.properties to enable the live map and routing.",
                        fontSize = 11.sp,
                        color = GrayColor,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
            }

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
                                    .background(if (configured) TertiaryColor else PrimaryColor)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "TomTom GPS Engine · ${order.riderLastUpdated}",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = InkColor
                            )
                        }
                    }

                    Surface(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .clickable { isMapExpanded = !isMapExpanded },
                        shape = CircleShape,
                        color = Color.White,
                        shadowElevation = 2.dp
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                if (isMapExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                contentDescription = "Expand Map",
                                tint = InkColor,
                                modifier = Modifier.size(18.dp)
                            )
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
                        Text(
                            etaText,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = InkColor
                        )
                    }
                }
            }
        }
    }
}

/** Escape text that is embedded in a single-quoted JavaScript string. */
private fun jsEscape(value: String): String = value
    .replace("\\", "\\\\")
    .replace("'", "\\'")
    .replace("\r", " ")
    .replace("\n", " ")
    .replace("<", "&lt;")
    .replace(">", "&gt;")
