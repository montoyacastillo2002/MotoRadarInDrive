package com.motoradar.indrive

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.util.concurrent.Executors

class InDriveAccessibilityService : AccessibilityService() {

    private lateinit var config: ConfigManager
    private val executor = Executors.newSingleThreadExecutor()
    private var lastSentKey: String = ""

    override fun onServiceConnected() {
        super.onServiceConnected()
        config = ConfigManager(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val root = rootInActiveWindow ?: return

        val texts = mutableListOf<String>()
        collectText(root, texts)
        if (texts.isEmpty()) return

        executor.execute {
            val evaluation = RideAnalyzer.analyzeScreenTexts(this, texts, config) ?: return@execute
            val key = "${evaluation.fareCop}-${evaluation.totalKm}-${evaluation.matchedHill}-${evaluation.targetMatchLabel}"
            if (key == lastSentKey) return@execute
            lastSentKey = key

            val intent = Intent(OverlayService.ACTION_RIDE_UPDATE).apply {
                setPackage(packageName)
                putExtra("fare", evaluation.fareCop)
                putExtra("pickupKm", evaluation.pickupKm)
                putExtra("tripKm", evaluation.tripKm)
                putExtra("totalKm", evaluation.totalKm)
                putExtra("pricePerKm", evaluation.pricePerKm)
                putExtra("meetsMin", evaluation.meetsMinPrice)
                putExtra("hill", evaluation.matchedHill)
                putExtra("targetLabel", evaluation.targetMatchLabel)
            }
            sendBroadcast(intent)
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
