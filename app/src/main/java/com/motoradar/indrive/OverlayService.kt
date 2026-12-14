package com.motoradar.indrive

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import java.text.NumberFormat
import java.util.Locale

class OverlayService : Service() {

    private lateinit var windowManager: WindowManager
    private lateinit var overlayView: View
    private lateinit var params: WindowManager.LayoutParams
    private lateinit var config: ConfigManager

    private val copFormat: NumberFormat = NumberFormat.getIntegerInstance(Locale("es", "CO"))
    private var lastVibratedSignature: String = ""

    private val rideUpdateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != ACTION_RIDE_UPDATE) return
            val fare = intent.getIntExtra("fare", 0)
            val pickupKm = intent.getDoubleExtra("pickupKm", 0.0)
            val tripKm = intent.getDoubleExtra("tripKm", 0.0)
            val totalKm = intent.getDoubleExtra("totalKm", 0.0)
            val pricePerKm = intent.getIntExtra("pricePerKm", 0)
            val meetsMin = intent.getBooleanExtra("meetsMin", false)
            val hill = intent.getStringExtra("hill")
            val targetLabel = intent.getStringExtra("targetLabel")

            updateCard(fare, pickupKm, tripKm, totalKm, pricePerKm, meetsMin, hill, targetLabel)
        }
    }

    override fun onCreate() {
        super.onCreate()
        config = ConfigManager(this)
        startForegroundNotification()
        setupOverlay()

        val filter = IntentFilter(ACTION_RIDE_UPDATE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(rideUpdateReceiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(rideUpdateReceiver, filter)
        }
    }

    private fun startForegroundNotification() {
        val channelId = "motoradar_overlay_channel"
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "MotoRadar Flotante",
                NotificationManager.IMPORTANCE_LOW
            )
            nm.createNotificationChannel(channel)
        }
        val notification: Notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle("MotoRadar activo")
            .setContentText("Calculando $/km encima de inDrive")
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .build()
        startForeground(101, notification)
    }

    private fun setupOverlay() {
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        overlayView = LayoutInflater.from(this).inflate(R.layout.overlay_card, null)

        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 40
            y = 180
        }

        overlayView.findViewById<TextView>(R.id.tvCloseOverlay).setOnClickListener {
            stopSelf()
        }

        enableDragging()
        windowManager.addView(overlayView, params)
    }

    private fun enableDragging() {
        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f

        overlayView.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = initialX + (event.rawX - initialTouchX).toInt()
                    params.y = initialY + (event.rawY - initialTouchY).toInt()
                    windowManager.updateViewLayout(overlayView, params)
                    true
                }
                else -> false
            }
        }
    }

    private fun updateCard(
        fare: Int,
        pickupKm: Double,
        tripKm: Double,
        totalKm: Double,
        pricePerKm: Int,
        meetsMin: Boolean,
        hill: String?,
        targetLabel: String?
    ) {
        val root = overlayView.findViewById<LinearLayout>(R.id.overlayRoot)
        val tvPrice = overlayView.findViewById<TextView>(R.id.tvPricePerKm)
        val tvBreakdown = overlayView.findViewById<TextView>(R.id.tvBreakdown)
        val tvHill = overlayView.findViewById<TextView>(R.id.tvHillWarning)
        val tvTarget = overlayView.findViewById<TextView>(R.id.tvTargetMatch)

        if (config.filterOnlyAboveMin && !meetsMin) {
            root.setBackgroundColor(Color.parseColor("#CC7F1D1D"))
            tvPrice.text = "✕ $${copFormat.format(pricePerKm)} / km (Bajo)"
            tvBreakdown.text = "Mínimo: $${copFormat.format(config.minPricePerKm)}/km"
            tvHill.visibility = View.GONE
            tvTarget.visibility = View.GONE
            return
        }

        val bgColor = when {
            hill != null -> "#E67F1D1D"
            meetsMin -> "#E6065F46"
            else -> "#E692400E"
        }
        root.setBackgroundColor(Color.parseColor(bgColor))

        val badge = if (meetsMin) "✓" else "!"
        tvPrice.text = "$badge $${copFormat.format(pricePerKm)} / km"

        val distText = if (pickupKm > 0.0) {
            String.format(Locale.US, "Rec %.1f + Viaje %.1f = %.1f km", pickupKm, tripKm, totalKm)
        } else {
            String.format(Locale.US, "Total: %.1f km", totalKm)
        }
        tvBreakdown.text = "$${copFormat.format(fare)} • $distText"

        if (hill != null) {
            tvHill.visibility = View.VISIBLE
            tvHill.text = "✕ SUBIDA / LOMA: ${hill.uppercase()}"
        } else {
            tvHill.visibility = View.GONE
        }

        if (targetLabel != null) {
            tvTarget.visibility = View.VISIBLE
            tvTarget.text = targetLabel
        } else {
            tvTarget.visibility = View.GONE
        }

        val isIdeal = meetsMin && hill == null && (!config.destinationFilterEnabled || targetLabel != null)
        val signature = "$fare-$totalKm"
        if (isIdeal && config.vibrateOnIdeal && signature != lastVibratedSignature) {
            lastVibratedSignature = signature
            vibrateBrief()
        }
    }

    private fun vibrateBrief() {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = getSystemService(VibratorManager::class.java)
            vm.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(VIBRATOR_SERVICE) as Vibrator
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vibrator.vibrate(VibrationEffect.createOneShot(180, VibrationEffect.DEFAULT_AMPLITUDE))
        } else {
            @Suppress("DEPRECATION")
            vibrator.vibrate(180)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        unregisterReceiver(rideUpdateReceiver)
        if (::overlayView.isInitialized) {
            windowManager.removeView(overlayView)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_RIDE_UPDATE = "com.motoradar.indrive.RIDE_UPDATE"
    }
}
