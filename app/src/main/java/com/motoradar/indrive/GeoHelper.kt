package com.motoradar.indrive

import android.content.Context
import android.location.Geocoder
import android.location.Location
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

object GeoHelper {

    private val cache = ConcurrentHashMap<String, Pair<Double, Double>?>()
    private val coordRegex = Regex("(-?\\d{1,2}\\.\\d{4,})[,\\s]+(-?\\d{1,3}\\.\\d{4,})")
    private val urlRegex = Regex("https?://\\S+")

    fun parseCoordinatesFromText(input: String): Pair<Double, Double>? {
        val direct = coordRegex.find(input)
        if (direct != null) {
            val lat = direct.groupValues[1].toDoubleOrNull()
            val lon = direct.groupValues[2].toDoubleOrNull()
            if (lat != null && lon != null && abs(lat) > 0.01 && abs(lon) > 0.01 &&
                lat in -90.0..90.0 && lon in -180.0..180.0
            ) {
                return Pair(lat, lon)
            }
        }
        val urlMatch = urlRegex.find(input)?.value ?: return null
        return resolveMapUrlCoordinates(urlMatch)
    }

    private fun resolveMapUrlCoordinates(rawUrl: String): Pair<Double, Double>? {
        return try {
            var currentUrl = rawUrl
            repeat(4) {
                val conn = URL(currentUrl).openConnection() as HttpURLConnection
                conn.instanceFollowRedirects = false
                conn.connectTimeout = 4000
                conn.readTimeout = 4000
                val code = conn.responseCode
                val loc = conn.getHeaderField("Location")
                conn.disconnect()
                if (loc != null) {
                    val found = coordRegex.find(loc)
                    if (found != null) {
                        val lat = found.groupValues[1].toDoubleOrNull()
                        val lon = found.groupValues[2].toDoubleOrNull()
                        if (lat != null && lon != null && abs(lat) > 0.01 && abs(lon) > 0.01) {
                            return Pair(lat, lon)
                        }
                    }
                    currentUrl = loc
                } else {
                    return null
                }
                if (code !in 300..399) return null
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    @Suppress("DEPRECATION")
    fun geocodeAddress(context: Context, rawAddress: String, cityContext: String): Pair<Double, Double>? {
        parseCoordinatesFromText(rawAddress)?.let { return it }

        val cleaned = rawAddress.trim()
        if (cleaned.length < 6) return null

        val query = if (cityContext.isNotBlank() && !cleaned.contains(cityContext, ignoreCase = true)) {
            "$cleaned, $cityContext"
        } else {
            cleaned
        }

        if (cache.containsKey(query)) return cache[query]

        return try {
            val geocoder = Geocoder(context, Locale("es", "CO"))
            val results = geocoder.getFromLocationName(query, 1)
            val coords = if (!results.isNullOrEmpty()) {
                val r = results[0]
                if (abs(r.latitude) > 0.01 && abs(r.longitude) > 0.01) {
                    Pair(r.latitude, r.longitude)
                } else {
                    null
                }
            } else {
                null
            }
            cache[query] = coords
            coords
        } catch (_: Exception) {
            null
        }
    }

    fun distanceKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val out = FloatArray(1)
        Location.distanceBetween(lat1, lon1, lat2, lon2, out)
        return out[0] / 1000.0
    }
}
