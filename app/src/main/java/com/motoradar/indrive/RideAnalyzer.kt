package com.motoradar.indrive

import android.content.Context
import java.io.Serializable
import kotlin.math.roundToInt

data class RideEvaluation(
    val fareCop: Int,
    val pickupKm: Double,
    val tripKm: Double,
    val totalKm: Double,
    val pricePerKm: Int,
    val targetMatchLabel: String?,
    val shortDestination: String
) : Serializable

object RideAnalyzer {

    private val fareRegex = Regex("(?:\\$|COP\\s*)?(\\d{1,3}(?:[.,]\\d{3})+|\\d{4,6})", RegexOption.IGNORE_CASE)
    private val kmRegex = Regex("(\\d+(?:[.,]\\d+)?)\\s*km\\b", RegexOption.IGNORE_CASE)
    private val metersRegex = Regex("(\\d+(?:[.,]\\d+)?)\\s*m\\b", RegexOption.IGNORE_CASE)

    fun hasFareAndDistance(texts: List<String>): Boolean {
        return extractFare(texts) != null && extractDistancesKm(texts).isNotEmpty()
    }

    /**
     * Fallback: if the accessibility tree is flat, split a linear list of screen texts
     * into individual ride groups whenever a new fare appears after a completed ride.
     */
    fun splitFlatTextsIntoRideGroups(allTexts: List<String>): List<List<String>> {
        val groups = mutableListOf<List<String>>()
        var current = mutableListOf<String>()
        var hasFare = false
        var hasDist = false

        for (item in allTexts) {
            val isFare = extractFare(listOf(item)) != null
            val isDist = extractDistancesKm(listOf(item)).isNotEmpty()

            if (isFare && hasFare && hasDist) {
                groups.add(current)
                current = mutableListOf()
                hasFare = false
                hasDist = false
            }

            current.add(item)
            if (isFare) hasFare = true
            if (isDist) hasDist = true
        }
        if (hasFare && hasDist && current.isNotEmpty()) {
            groups.add(current)
        }
        return groups
    }

    fun analyzeCardTexts(context: Context, texts: List<String>, config: ConfigManager): RideEvaluation? {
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

        val targetMatchLabel = evaluateTargetProximity(context, texts, normalizedFull, config)

        val candidateAddresses = texts.filter {
            it.length >= 5 &&
                !it.contains("km", ignoreCase = true) &&
                !it.trim().startsWith("$") &&
                !it.all { ch -> ch.isDigit() || ch == '.' || ch == ',' }
        }
        val shortDest = candidateAddresses.lastOrNull()?.take(28) ?: ""

        return RideEvaluation(
            fareCop = fare,
            pickupKm = pickupKm,
            tripKm = tripKm,
            totalKm = totalKm,
            pricePerKm = pricePerKm,
            targetMatchLabel = targetMatchLabel,
            shortDestination = shortDest
        )
    }

    private fun evaluateTargetProximity(
        context: Context,
        texts: List<String>,
        normalizedFull: String,
        config: ConfigManager
    ): String? {
        if (!config.destinationFilterEnabled) return null

        if (config.targetPlace.isNotBlank()) {
            val normalizedTarget = ConfigManager.normalize(config.targetPlace)
            if (normalizedTarget.length >= 4 && normalizedFull.contains(normalizedTarget)) {
                return "★ COINCIDE: ${config.targetPlace.uppercase()}"
            }
        }

        if (!config.hasTargetCoordinates()) return null

        val candidateAddresses = texts.filter {
            it.length >= 6 &&
                !it.contains("km", ignoreCase = true) &&
                !it.trim().startsWith("$") &&
                !it.all { ch -> ch.isDigit() || ch == '.' || ch == ',' }
        }.takeLast(3)

        for (addr in candidateAddresses) {
            val coords = GeoHelper.geocodeAddress(context, addr, config.cityContext) ?: continue
            val distKm = GeoHelper.distanceKm(coords.first, coords.second, config.targetLat, config.targetLon)
            if (distKm <= config.targetRadiusKm) {
                val label = config.targetPlace.ifBlank { "TU PUNTO" }.uppercase()
                return String.format("★ A %.1f KM DE %s", distKm, label)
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
