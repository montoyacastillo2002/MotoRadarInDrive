package com.motoradar.indrive

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import android.widget.Button
import android.widget.EditText
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private lateinit var config: ConfigManager
    private lateinit var tvStatus: TextView
    private lateinit var etMinPrice: EditText
    private lateinit var swIncludePickup: Switch
    private lateinit var swFilterOnlyAboveMin: Switch
    private lateinit var swVibrateGood: Switch
    private lateinit var etHillKeywords: EditText
    private lateinit var swDestinationFilter: Switch
    private lateinit var etTargetPlace: EditText
    private lateinit var etCityContext: EditText
    private lateinit var etTargetRadiusKm: EditText
    private lateinit var tvTargetGeoStatus: TextView

    private val geoExecutor = Executors.newSingleThreadExecutor()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        config = ConfigManager(this)

        tvStatus = findViewById(R.id.tvPermissionStatus)
        etMinPrice = findViewById(R.id.etMinPricePerKm)
        swIncludePickup = findViewById(R.id.swIncludePickup)
        swFilterOnlyAboveMin = findViewById(R.id.swFilterOnlyAboveMin)
        swVibrateGood = findViewById(R.id.swVibrateGood)
        etHillKeywords = findViewById(R.id.etHillKeywords)
        swDestinationFilter = findViewById(R.id.swDestinationFilter)
        etTargetPlace = findViewById(R.id.etTargetPlace)
        etCityContext = findViewById(R.id.etCityContext)
        etTargetRadiusKm = findViewById(R.id.etTargetRadiusKm)
        tvTargetGeoStatus = findViewById(R.id.tvTargetGeoStatus)

        loadSettings()

        findViewById<Button>(R.id.btnOverlayPermission).setOnClickListener {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            startActivity(intent)
        }

        findViewById<Button>(R.id.btnAccessibilityPermission).setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        findViewById<Button>(R.id.btnStartOverlay).setOnClickListener {
            if (!Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "Primero autoriza Mostrar sobre otras apps", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            saveSettingsAndGeocode()
            val intent = Intent(this, OverlayService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(intent)
            } else {
                startService(intent)
            }
        }

        findViewById<Button>(R.id.btnStopOverlay).setOnClickListener {
            stopService(Intent(this, OverlayService::class.java))
        }

        findViewById<Button>(R.id.btnTestOverlay).setOnClickListener {
            if (!Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "Primero autoriza Mostrar sobre otras apps", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            saveSettingsAndGeocode()
            val sample = listOf("$6.000", "1.2 km", "3.8 km", config.targetPlace.ifBlank { "Destino de prueba" })
            geoExecutor.execute {
                val eval = RideAnalyzer.analyzeScreenTexts(this, sample, config) ?: return@execute
                val intent = Intent(OverlayService.ACTION_RIDE_UPDATE).apply {
                    setPackage(packageName)
                    putExtra("fare", eval.fareCop)
                    putExtra("pickupKm", eval.pickupKm)
                    putExtra("tripKm", eval.tripKm)
                    putExtra("totalKm", eval.totalKm)
                    putExtra("pricePerKm", eval.pricePerKm)
                    putExtra("meetsMin", eval.meetsMinPrice)
                    putExtra("hill", eval.matchedHill)
                    putExtra("targetLabel", eval.targetMatchLabel)
                }
                sendBroadcast(intent)
            }
            Toast.makeText(this, "Prueba enviada a la burbuja flotante", Toast.LENGTH_SHORT).show()
        }

        findViewById<Button>(R.id.btnSaveSettings).setOnClickListener {
            saveSettingsAndGeocode()
            Toast.makeText(this, "Configuración guardada", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onResume() {
        super.onResume()
        updatePermissionStatus()
    }

    private fun loadSettings() {
        etMinPrice.setText(if (config.minPricePerKm > 0) config.minPricePerKm.toString() else "")
        swIncludePickup.isChecked = config.includePickupDistance
        swFilterOnlyAboveMin.isChecked = config.filterOnlyAboveMin
        swVibrateGood.isChecked = config.vibrateOnIdeal
        etHillKeywords.setText(config.hillKeywordsRaw)
        swDestinationFilter.isChecked = config.destinationFilterEnabled
        etTargetPlace.setText(config.targetPlace)
        etCityContext.setText(config.cityContext)
        etTargetRadiusKm.setText(config.targetRadiusKm.toString())
        updateGeoStatusLabel()
    }

    private fun saveSettingsAndGeocode() {
        config.minPricePerKm = etMinPrice.text.toString().toIntOrNull() ?: 0
        config.includePickupDistance = swIncludePickup.isChecked
        config.filterOnlyAboveMin = swFilterOnlyAboveMin.isChecked
        config.vibrateOnIdeal = swVibrateGood.isChecked
        config.hillKeywordsRaw = etHillKeywords.text.toString()
        config.destinationFilterEnabled = swDestinationFilter.isChecked
        config.targetPlace = etTargetPlace.text.toString().trim()
        config.cityContext = etCityContext.text.toString().trim()
        config.targetRadiusKm = etTargetRadiusKm.text.toString().replace(",", ".").toDoubleOrNull() ?: 2.5

        if (config.destinationFilterEnabled && config.targetPlace.isNotBlank()) {
            tvTargetGeoStatus.text = "Ubicando destino en el mapa..."
            geoExecutor.execute {
                val coords = GeoHelper.geocodeAddress(this, config.targetPlace, config.cityContext)
                if (coords != null) {
                    config.targetLat = coords.first
                    config.targetLon = coords.second
                } else {
                    config.targetLat = 0.0
                    config.targetLon = 0.0
                }
                runOnUiThread { updateGeoStatusLabel() }
            }
        } else {
            config.targetLat = 0.0
            config.targetLon = 0.0
            updateGeoStatusLabel()
        }
    }

    private fun updateGeoStatusLabel() {
        tvTargetGeoStatus.text = when {
            !config.destinationFilterEnabled || config.targetPlace.isBlank() -> "Sin destino activo"
            config.hasTargetCoordinates() -> "✓ Destino ubicado (radio ${config.targetRadiusKm} km)"
            else -> "Usando coincidencia por nombre (no se halló coordenada exacta)"
        }
    }

    private fun updatePermissionStatus() {
        val overlayOk = Settings.canDrawOverlays(this)
        val accessOk = isAccessibilityEnabled()
        val overlayTxt = if (overlayOk) "✓ Superposición OK" else "✕ Falta Superposición"
        val accessTxt = if (accessOk) "✓ Accesibilidad OK" else "✕ Falta Accesibilidad"
        tvStatus.text = "Estado: $overlayTxt  |  $accessTxt"
    }

    private fun isAccessibilityEnabled(): Boolean {
        val am = getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
        val enabledServices = am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_GENERIC)
        return enabledServices.any { it.resolveInfo.serviceInfo.packageName == packageName }
    }

    override fun onDestroy() {
        super.onDestroy()
        geoExecutor.shutdown()
    }
}
