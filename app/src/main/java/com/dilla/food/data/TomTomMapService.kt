package com.dilla.food.data

import com.dilla.food.BuildConfig
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class TomTomPlace(
    val title: String,
    val address: String,
    val latitude: Double,
    val longitude: Double
)

data class TomTomRoute(
    val lengthMeters: Int,
    val travelTimeSeconds: Int,
    val polylinePoints: List<Pair<Double, Double>>
) {
    val lengthKm: Double get() = lengthMeters / 1000.0
    val travelTimeMinutes: Int get() = ((travelTimeSeconds + 59) / 60)
}

/**
 * Small client for the TomTom Search and Routing REST APIs.
 *
 * The API key comes from `local.properties` (`tomtom.api.key`) through
 * [BuildConfig.TOMTOM_API_KEY]. No key is embedded in source code: when it is
 * missing, callers receive a configuration error instead of demo data.
 */
object TomTomMapService {

    val apiKey: String
        get() = BuildConfig.TOMTOM_API_KEY

    val isConfigured: Boolean
        get() = apiKey.isNotBlank()

    /** Dilla Town center reference coordinates. */
    const val DEFAULT_DILLA_LAT = 6.4083
    const val DEFAULT_DILLA_LNG = 38.3102

    private const val CONNECT_TIMEOUT_MS = 8_000
    private const val READ_TIMEOUT_MS = 8_000

    /** Search for addresses / landmarks around Dilla using the Fuzzy Search API. */
    fun searchPlace(
        query: String,
        onResult: (List<TomTomPlace>) -> Unit,
        onError: (Exception) -> Unit = {}
    ) {
        if (query.isBlank()) {
            onResult(emptyList())
            return
        }
        if (!isConfigured) {
            onError(IllegalStateException(
                "TomTom API key is not configured. Add tomtom.api.key to local.properties and rebuild."
            ))
            return
        }
        Thread {
            try {
                val encodedQuery = URLEncoder.encode(query, "UTF-8")
                val url = "https://api.tomtom.com/search/2/search/$encodedQuery.json" +
                    "?key=$apiKey&lat=$DEFAULT_DILLA_LAT&lon=$DEFAULT_DILLA_LNG&radius=15000&limit=5"
                val json = JSONObject(httpGet(url))
                val results = json.optJSONArray("results")
                val places = buildList {
                    if (results != null) {
                        for (index in 0 until results.length()) {
                            val result = results.optJSONObject(index) ?: continue
                            val position = result.optJSONObject("position") ?: continue
                            if (!position.has("lat") || !position.has("lon")) continue

                            val address = result.optJSONObject("address")
                            val freeform = address?.optString("freeformAddress").orEmpty()
                            val poiName = result.optJSONObject("poi")?.optString("name").orEmpty()
                            val title = poiName.ifBlank { freeform }.ifBlank { query }

                            add(
                                TomTomPlace(
                                    title = title,
                                    address = freeform.ifBlank { "Dilla Town, Ethiopia" },
                                    latitude = position.optDouble("lat"),
                                    longitude = position.optDouble("lon")
                                )
                            )
                        }
                    }
                }
                onResult(places)
            } catch (exception: Exception) {
                onError(exception)
            }
        }.start()
    }

    /** Calculate real road distance, travel time and geometry between two coordinates. */
    fun calculateRoute(
        originLat: Double,
        originLng: Double,
        destLat: Double,
        destLng: Double,
        onResult: (TomTomRoute) -> Unit,
        onError: (Exception) -> Unit = {}
    ) {
        if (!isConfigured) {
            onError(IllegalStateException(
                "TomTom API key is not configured. Add tomtom.api.key to local.properties and rebuild."
            ))
            return
        }
        Thread {
            try {
                val url = "https://api.tomtom.com/routing/1/calculateRoute/" +
                    "$originLat,$originLng:$destLat,$destLng/json?key=$apiKey&traffic=true"
                val json = JSONObject(httpGet(url))
                val route = json.optJSONArray("routes")?.optJSONObject(0)
                    ?: throw IllegalStateException("TomTom returned no route for these coordinates.")

                val summary = route.optJSONObject("summary")
                val points = mutableListOf<Pair<Double, Double>>()
                val legs = route.optJSONArray("legs")
                if (legs != null) {
                    for (legIndex in 0 until legs.length()) {
                        val legPoints = legs.optJSONObject(legIndex)?.optJSONArray("points") ?: continue
                        for (pointIndex in 0 until legPoints.length()) {
                            val point = legPoints.optJSONObject(pointIndex) ?: continue
                            if (point.has("latitude") && point.has("longitude")) {
                                points.add(
                                    Pair(point.optDouble("latitude"), point.optDouble("longitude"))
                                )
                            }
                        }
                    }
                }
                if (points.isEmpty()) {
                    points.add(Pair(originLat, originLng))
                    points.add(Pair(destLat, destLng))
                }

                onResult(
                    TomTomRoute(
                        lengthMeters = summary?.optInt("lengthInMeters") ?: 0,
                        travelTimeSeconds = summary?.optInt("travelTimeInSeconds") ?: 0,
                        polylinePoints = points
                    )
                )
            } catch (exception: Exception) {
                onError(exception)
            }
        }.start()
    }

    private fun httpGet(urlString: String): String {
        val connection = URL(urlString).openConnection() as HttpURLConnection
        connection.requestMethod = "GET"
        connection.connectTimeout = CONNECT_TIMEOUT_MS
        connection.readTimeout = READ_TIMEOUT_MS
        try {
            val responseCode = connection.responseCode
            if (responseCode != HttpURLConnection.HTTP_OK) {
                val errorBody = connection.errorStream?.let { stream ->
                    BufferedReader(InputStreamReader(stream)).use { it.readText() }
                }.orEmpty()
                throw IllegalStateException(
                    "TomTom request failed with HTTP $responseCode" +
                        if (errorBody.isNotBlank()) ": ${errorBody.take(200)}" else "."
                )
            }
            return BufferedReader(InputStreamReader(connection.inputStream)).use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }
}
