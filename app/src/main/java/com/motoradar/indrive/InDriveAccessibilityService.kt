package com.motoradar.indrive

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.graphics.Rect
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

        val cardGroups = mutableListOf<Pair<List<String>, Int>>()
        extractRideCards(root, cardGroups)

        if (cardGroups.size <= 1) {
            val allItems = mutableListOf<TextWithY>()
            collectTextsWithY(root, allItems)
            if (allItems.isNotEmpty()) {
                val flatGroups = RideAnalyzer.splitFlatTextsIntoRideGroups(allItems)
                if (flatGroups.size > cardGroups.size) {
                    cardGroups.clear()
                    cardGroups.addAll(flatGroups)
                } else if (cardGroups.isEmpty()) {
                    cardGroups.add(Pair(allItems.map { it.text }, 350))
                }
            }
        }

        if (cardGroups.isEmpty()) return

        executor.execute {
            val evaluations = ArrayList<RideEvaluation>()
            val seen = HashSet<String>()

            for ((texts, centerY) in cardGroups) {
                val eval = RideAnalyzer.analyzeCardTexts(this, texts, centerY, config) ?: continue
                val dedupKey = "${eval.fareCop}-${eval.totalKm}-${eval.screenCenterY}"
                if (seen.add(dedupKey)) {
                    evaluations.add(eval)
                }
                if (evaluations.size >= 3) break
            }

            if (evaluations.isEmpty()) return@execute

            val signature = evaluations.joinToString("|") {
                "${it.fareCop}-${it.totalKm}-${it.targetPointerText}-${it.screenCenterY}"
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

    private fun extractRideCards(
        node: AccessibilityNodeInfo?,
        outCards: MutableList<Pair<List<String>, Int>>
    ) {
        if (node == null) return

        val myTexts = mutableListOf<String>()
        collectPlainText(node, myTexts)
        if (!RideAnalyzer.hasFareAndDistance(myTexts)) return

        var childHasRide = false
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val childTexts = mutableListOf<String>()
            collectPlainText(child, childTexts)
            if (RideAnalyzer.hasFareAndDistance(childTexts)) {
                childHasRide = true
                extractRideCards(child, outCards)
            }
        }

        if (!childHasRide) {
            val rect = Rect()
            node.getBoundsInScreen(rect)
            outCards.add(Pair(myTexts, rect.centerY()))
        }
    }

    private fun collectPlainText(node: AccessibilityNodeInfo?, out: MutableList<String>) {
        if (node == null) return
        val text = node.text?.toString()?.trim()
        if (!text.isNullOrEmpty()) {
            out.add(text)
        }
        for (i in 0 until node.childCount) {
            collectPlainText(node.getChild(i), out)
        }
    }

    private fun collectTextsWithY(node: AccessibilityNodeInfo?, out: MutableList<TextWithY>) {
        if (node == null) return
        val text = node.text?.toString()?.trim()
        if (!text.isNullOrEmpty()) {
            val rect = Rect()
            node.getBoundsInScreen(rect)
            out.add(TextWithY(text, rect.centerY()))
        }
        for (i in 0 until node.childCount) {
            collectTextsWithY(node.getChild(i), out)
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
