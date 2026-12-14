package com.motoradar.indrive

import android.content.Context
import java.io.Serializable
import java.util.Locale
import kotlin.math.roundToInt

data class TextWithY(
    val text: String,
    val centerY: Int
)

data class RideEvaluation(
    val fareCop: Int,
    val pickupKm: Double,
    val tripKm: Double,
    val totalKm: Double,
    val pricePerKm: Int,
    val targetPointerText: String?,
    val screenCenterY: Int
) : Serializable

object RideAnalyzer {

    private val fareRegex = Regex("(?:\\$|COP\\s*)?(\\d{1,3}(?:[.,]\\d{3})+|\\d{4,6})", RegexOption.IGNORE_CASE)
    private val kmRegex = Regex("(\\d+(?:[.,]\\d+)?)\\s*km\\b", RegexOption.IGNORE_CASE)
    private val metersRegex = Regex("(\\d+(?:[.,]\\d+)?)\\s*m\\b", RegexOption.IGNORE_CASE)

    fun hasFareAndDistance(texts: List<String>): Boolean {
        return extractFare(texts) != null && extractDistancesKm(texts).isNotEmpty()
    }

    fun splitFlatTextsIntoRideGroups(allItems: List<TextWithY>): List<Pair<List<String>, Int>> {
        val groups = mutableListOf<Pair<List<String>, Int>>()
        var currentTexts = mutableListOf<String>()
        var currentYs = mutableListOf<Int>()
        var hasFare = false
        var hasDist = false

        for (item in allItems) {
            val isFare = extractFare(listOf(item.text)) != null
            val isDist = extractDistancesKm(listOf(item.text)).isNotEmpty()

            if (isFare && hasFare && hasDist) {
                val avgY = currentYs.average().roundToInt()
                groups.add(Pair(currentTexts, avgY))
                currentTexts = mutableListOf()
                currentYs = mutableListOf()
                hasFare = false
                hasDist = false
            }

            currentTexts.add(item.text)
            if (item.centerY > 0) currentYs.add(item.centerY)
            if (isFare) hasFare = true
            if (isDist) hasDist = true
        }
        if (hasFare && hasDist && currentTexts.isNotEmpty()) {
            val avgY = if (currentYs.isNotEmpty()) currentYs.average().roundToInt() else 300
            groups.add(Pair(currentTexts, avgY))
        }
        return groups
    }

    fun analyzeCardTexts(
        context: Context,
        texts: List<String>,
        screenCenterY: Int,
        config: ConfigManager
    ): RideEvaluation? {
        val joined = texts.joinToString(" | ")
        if (joined.isBlank()) return null

        val fare = extractFare(texts) ?: return null
        val distancesKm = extractDistancesKm(texts)
        if (distancesKm.isEmpty()) return null

        val pickupKm: Double
        val tripKm: Double
        if (distancesKm.size >= 2) {
            pickupKm = distancesKm[0]
            tripKm = distancesKm[1]
        } else {
            pickupKm = 0.0
            tripKm = distancesKm[0]
        }

        val totalKm = (pickupKm + tripKm).coerceAtLeast(0.1)
        val pricePerKm = (fare / totalKm).roundToInt()
        val normalizedFull = ConfigManager.normalize(joined)

        val targetPointerText = evaluateTargetProximity(context, texts, normalizedFull, config)

        return RideEvaluation(
            fareCop = fare,
            pickupKm = pickupKm,
            tripKm = tripKm,
            totalKm = totalKm,
            pricePerKm = pricePerKm,
            targetPointerText = targetPointerText,
            screenCenterY = screenCenterY
        )
    }

    private fun evaluateTargetProximity(
        context: Context,
        texts: List<String>,
        normalizedFull: String,
        config: ConfigManager
    ): String? {
        if (!config.destinationFilterEnabled) return null

        if (config.targetPlace.isNotBlank() && !config.targetPlace.startsWith("http")) {
            val normalizedTarget = ConfigManager.normalize(config.targetPlace)
            if (normalizedTarget.length >= 4 && normalizedFull.contains(normalizedTarget)) {
                return "➜ DESTINO"
            }
        }

        if (!config.hasTargetCoordinates()) return null

        val candidateAddresses = texts.filter {
            it.length >= 8 &&
                !it.contains("km", ignoreCase = true) &&
                !it.trim().startsWith("$") &&
                !it.all { ch -> ch.isDigit() || ch == '.' || ch == ',' }
        }.takeLast(2)

        for (addr in candidateAddresses) {
            val coords = GeoHelper.geocodeAddress(context, addr, config.cityContext) ?: continue
            val distKm = GeoHelper.distanceKm(coords.first, coords.second, config.targetLat, config.targetLon)
            if (distKm in 0.05..config.targetRadiusKm) {
                return String.format(Locale.US, "➜ %.1f km", distKm)
            }
        }
        return null
    }

    private fun extractFare(texts: List<String>): Int? {
        for (item in texts) {
            val match = fareRegex.find(item) ?: continue
            val digitsOnly = match.groupValues[1].replace(".", "").replace(",", "")
            val value = digitsOnly.toIntOrNull() ?: continue
            if (value in 2000..500000) {
                return value
            }
        }
        return null
    }

    private fun extractDistancesKm(texts: List<String>): List<Double> {
        val results = mutableListOf<Double>()
        for (item in texts) {
            kmRegex.findAll(item).forEach { match ->
                val value = match.groupValues[1].replace(",", ".").toDoubleOrNull()
                if (value != null && value in 0.05..200.0) {
                    results.add(value)
                }
            }
            metersRegex.findAll(item).forEach { match ->
                val meters = match.groupValues[1].replace(",", ".").toDoubleOrNull()
                if (meters != null && meters in 10.0..5000.0) {
                    results.add(meters / 1000.0)
                }
            }
        }
        return results
    }
}
