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

    private val copFormat: NumberFormat = NumberFormat.getIntegerInstance(Locale("es", "CO"))

    private val rideUpdateReceiver = object : BroadcastReceiver() {
        @Suppress("UNCHECKED_CAST", "DEPRECATION")
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != ACTION_RIDES_UPDATE) return
            val rides = intent.getSerializableExtra("rides") as? ArrayList<RideEvaluation> ?: return
            updateCards(rides)
        }
    }

    override fun onCreate() {
        super.onCreate()
        startForegroundNotification()
        setupOverlay()

        val filter = IntentFilter(ACTION_RIDES_UPDATE)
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
            .setContentText("Mostrando $/km de todos los viajes en inDrive")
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
            x = 24
            y = 140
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

    private fun updateCards(rides: List<RideEvaluation>) {
        val header = overlayView.findViewById<TextView>(R.id.tvOverlayHeader)
        val container = overlayView.findViewById<LinearLayout>(R.id.ridesContainer)
        container.removeAllViews()

        header.text = "MotoRadar • ${rides.size} viaje(s) en pantalla"

        val inflater = LayoutInflater.from(this)
        rides.take(8).forEachIndexed { index, ride ->
            val row = inflater.inflate(R.layout.overlay_ride_row, container, false)
            val rowRoot = row.findViewById<LinearLayout>(R.id.rowRoot)
            val tvTitle = row.findViewById<TextView>(R.id.tvRowTitle)
            val tvMeta = row.findViewById<TextView>(R.id.tvRowMeta)
            val tvAlert = row.findViewById<TextView>(R.id.tvRowAlert)

            val bg = if (ride.targetMatchLabel != null) "#CC1D4ED8" else "#CC1F2937"
            rowRoot.setBackgroundColor(Color.parseColor(bg))

            tvTitle.text = "${index + 1}) $${copFormat.format(ride.pricePerKm)}/km • $${copFormat.format(ride.fareCop)}"

            val distStr = if (ride.pickupKm > 0.0) {
                String.format(Locale.US, "Rec %.1f+%.1f=%.1fkm", ride.pickupKm, ride.tripKm, ride.totalKm)
            } else {
                String.format(Locale.US, "%.1fkm", ride.totalKm)
            }
            val destStr = if (ride.shortDestination.isNotBlank()) " • ${ride.shortDestination}" else ""
            tvMeta.text = "$distStr$destStr"

            if (ride.targetMatchLabel != null) {
                tvAlert.visibility = View.VISIBLE
                tvAlert.text = ride.targetMatchLabel
            } else {
                tvAlert.visibility = View.GONE
            }

            container.addView(row)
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
        const val ACTION_RIDES_UPDATE = "com.motoradar.indrive.RIDES_UPDATE"
    }
}
