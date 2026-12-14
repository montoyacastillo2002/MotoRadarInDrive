package com.motoradar.indrive

import android.content.Context
import android.location.Geocoder
import android.location.Location
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

object GeoHelper {

    private val cache = ConcurrentHashMap<String, Pair<Double, Double>?>()

    @Suppress("DEPRECATION")
    fun geocodeAddress(context: Context, rawAddress: String, cityContext: String): Pair<Double, Double>? {
        val query = if (cityContext.isNotBlank() && !rawAddress.contains(cityContext, ignoreCase = true)) {
            "$rawAddress, $cityContext"
        } else {
            rawAddress
        }.trim()

        if (query.isBlank()) return null
        if (cache.containsKey(query)) return cache[query]

        return try {
            val geocoder = Geocoder(context, Locale("es", "CO"))
            val results = geocoder.getFromLocationName(query, 1)
            val coords = if (!results.isNullOrEmpty()) {
                Pair(results[0].latitude, results[0].longitude)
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
