package com.motoradar.indrive

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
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
    private val pointerViews = mutableListOf<View>()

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
            .setContentText("Calculando $/km en inDrive")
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
            x = 16
            y = 110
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
        clearPointers()

        val topRides = rides.take(3)
        header.text = "$/km (${topRides.size})"

        val inflater = LayoutInflater.from(this)
        topRides.forEachIndexed { index, ride ->
            val row = inflater.inflate(R.layout.overlay_ride_row, container, false)
            val tvTitle = row.findViewById<TextView>(R.id.tvRowTitle)
            tvTitle.text = String.format(
                Locale.US,
                "%d) $%s/km • %.1fkm",
                index + 1,
                copFormat.format(ride.pricePerKm),
                ride.totalKm
            )
            container.addView(row)

            if (ride.targetPointerText != null && ride.screenCenterY > 0) {
                showPointerAtY(ride.targetPointerText, ride.screenCenterY)
            }
        }
    }

    private fun showPointerAtY(text: String, centerY: Int) {
        val pointer = LayoutInflater.from(this).inflate(R.layout.overlay_pointer, null)
        pointer.findViewById<TextView>(R.id.tvPointerText).text = text

        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val pParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 12
            y = (centerY - 24).coerceAtLeast(60)
        }

        windowManager.addView(pointer, pParams)
        pointerViews.add(pointer)
    }

    private fun clearPointers() {
        pointerViews.forEach { view ->
            try {
                windowManager.removeView(view)
            } catch (_: Exception) {
            }
        }
        pointerViews.clear()
    }

    override fun onDestroy() {
        super.onDestroy()
        clearPointers()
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
