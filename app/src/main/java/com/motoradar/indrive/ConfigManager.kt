package com.motoradar.indrive

import android.content.Context
import java.text.Normalizer
import kotlin.math.abs

class ConfigManager(context: Context) {

    private val prefs = context.getSharedPreferences("motoradar_prefs", Context.MODE_PRIVATE)

    var destinationFilterEnabled: Boolean
        get() = prefs.getBoolean("dest_filter_enabled", false)
        set(value) = prefs.edit().putBoolean("dest_filter_enabled", value).apply()

    var targetPlace: String
        get() = prefs.getString("target_place", "") ?: ""
        set(value) = prefs.edit().putString("target_place", value).apply()

    var cityContext: String
        get() = prefs.getString("city_context", "") ?: ""
        set(value) = prefs.edit().putString("city_context", value).apply()

    var targetRadiusKm: Double
        get() = prefs.getFloat("target_radius_km", 2.5f).toDouble()
        set(value) = prefs.edit().putFloat("target_radius_km", value.toFloat()).apply()

    var targetLat: Double
        get() = java.lang.Double.longBitsToDouble(prefs.getLong("target_lat", java.lang.Double.doubleToRawLongBits(0.0)))
        set(value) = prefs.edit().putLong("target_lat", java.lang.Double.doubleToRawLongBits(value)).apply()

    var targetLon: Double
        get() = java.lang.Double.longBitsToDouble(prefs.getLong("target_lon", java.lang.Double.doubleToRawLongBits(0.0)))
        set(value) = prefs.edit().putLong("target_lon", java.lang.Double.doubleToRawLongBits(value)).apply()

    fun hasTargetCoordinates(): Boolean = abs(targetLat) > 0.01 && abs(targetLon) > 0.01

    companion object {
        fun normalize(text: String): String {
            val decomposed = Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
            return decomposed.replace(Regex("[\\p{InCombiningDiacriticalMarks}]"), "")
        }
    }
}
