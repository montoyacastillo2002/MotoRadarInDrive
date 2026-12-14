package com.motoradar.indrive

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.util.concurrent.Executors

class InDriveAccessibilityService : AccessibilityService() {

    private lateinit var config: ConfigManager
    private val executor = Executors.newSingleThreadExecutor()
    private var lastSentSignature: String = ""

    override fun onServiceConnected() {
        super.onServiceConnected()
        config = ConfigManager(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val root = rootInActiveWindow ?: return

        val cardTextGroups = mutableListOf<List<String>>()
        extractRideCards(root, cardTextGroups)

        if (cardTextGroups.size <= 1) {
            val allTexts = mutableListOf<String>()
            collectText(root, allTexts)
            if (allTexts.isNotEmpty()) {
                val flatGroups = RideAnalyzer.splitFlatTextsIntoRideGroups(allTexts)
                if (flatGroups.size > cardTextGroups.size) {
                    cardTextGroups.clear()
                    cardTextGroups.addAll(flatGroups)
                } else if (cardTextGroups.isEmpty()) {
                    cardTextGroups.add(allTexts)
                }
            }
        }

        if (cardTextGroups.isEmpty()) return

        executor.execute {
            val evaluations = ArrayList<RideEvaluation>()
            val seen = HashSet<String>()

            for (group in cardTextGroups) {
                val eval = RideAnalyzer.analyzeCardTexts(this, group, config) ?: continue
                val dedupKey = "${eval.fareCop}-${eval.totalKm}-${eval.shortDestination}"
                if (seen.add(dedupKey)) {
                    evaluations.add(eval)
                }
            }

            if (evaluations.isEmpty()) return@execute

            val signature = evaluations.joinToString("|") {
                "${it.fareCop}-${it.totalKm}-${it.targetMatchLabel}"
            }
            if (signature == lastSentSignature) return@execute
            lastSentSignature = signature

            val intent = Intent(OverlayService.ACTION_RIDES_UPDATE).apply {
                setPackage(packageName)
                putExtra("rides", evaluations)
            }
            sendBroadcast(intent)
        }
    }

    private fun extractRideCards(node: AccessibilityNodeInfo?, outCards: MutableList<List<String>>) {
        if (node == null) return

        val myTexts = mutableListOf<String>()
        collectText(node, myTexts)
        if (!RideAnalyzer.hasFareAndDistance(myTexts)) return

        var childHasRide = false
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val childTexts = mutableListOf<String>()
            collectText(child, childTexts)
            if (RideAnalyzer.hasFareAndDistance(childTexts)) {
                childHasRide = true
                extractRideCards(child, outCards)
            }
        }

        if (!childHasRide) {
            outCards.add(myTexts)
        }
    }

    private fun collectText(node: AccessibilityNodeInfo?, out: MutableList<String>) {
        if (node == null) return
        val text = node.text?.toString()?.trim()
        if (!text.isNullOrEmpty()) {
            out.add(text)
        }
        for (i in 0 until node.childCount) {
            collectText(node.getChild(i), out)
        }
    }

    override fun onInterrupt() {
        // No action required
    }

    override fun onDestroy() {
        super.onDestroy()
        executor.shutdown()
    }
}
