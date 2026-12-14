package com.motoradar.indrive

import android.content.Context
import java.text.Normalizer

class ConfigManager(context: Context) {

    private val prefs = context.getSharedPreferences("motoradar_prefs", Context.MODE_PRIVATE)

    var minPricePerKm: Int
        get() = prefs.getInt("min_price_per_km", 0)
        set(value) = prefs.edit().putInt("min_price_per_km", value).apply()

    var includePickupDistance: Boolean
        get() = prefs.getBoolean("include_pickup", true)
        set(value) = prefs.edit().putBoolean("include_pickup", value).apply()

    var filterOnlyAboveMin: Boolean
        get() = prefs.getBoolean("filter_only_above_min", false)
        set(value) = prefs.edit().putBoolean("filter_only_above_min", value).apply()

    var vibrateOnIdeal: Boolean
        get() = prefs.getBoolean("vibrate_on_ideal", true)
        set(value) = prefs.edit().putBoolean("vibrate_on_ideal", value).apply()

    var destinationFilterEnabled: Boolean
        get() = prefs.getBoolean("dest_filter_enabled", false)
        set(value) = prefs.edit().putBoolean("dest_filter_enabled", value).apply()

    var hillKeywordsRaw: String
        get() = prefs.getString("hill_keywords", "") ?: ""
        set(value) = prefs.edit().putString("hill_keywords", value).apply()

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

    fun hasTargetCoordinates(): Boolean = targetLat != 0.0 || targetLon != 0.0

    fun getHillKeywords(): List<String> {
        return hillKeywordsRaw.split(",")
            .map { normalize(it.trim()) }
            .filter { it.isNotEmpty() }
    }

    companion object {
        fun normalize(text: String): String {
            val decomposed = Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
            return decomposed.replace(Regex("[\\p{InCombiningDiacriticalMarks}]"), "")
        }
    }
}
