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
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import java.util.Locale
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private lateinit var config: ConfigManager
    private lateinit var tvStatus: TextView
    private lateinit var swDestinationFilter: Switch
    private lateinit var etTargetPlace: EditText
    private lateinit var etCityContext: EditText
    private lateinit var etTargetRadiusKm: EditText
    private lateinit var tvTargetGeoStatus: TextView

    private val geoExecutor = Executors.newSingleThreadExecutor()

    private val mapPickerLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK && result.data != null) {
            val lat = result.data!!.getDoubleExtra("lat", 0.0)
            val lon = result.data!!.getDoubleExtra("lon", 0.0)
            if (lat != 0.0 || lon != 0.0) {
                config.targetLat = lat
                config.targetLon = lon
                config.destinationFilterEnabled = true
                swDestinationFilter.isChecked = true
                if (etTargetPlace.text.isNullOrBlank()) {
                    val label = String.format(Locale.US, "%.4f, %.4f", lat, lon)
                    etTargetPlace.setText(label)
                    config.targetPlace = "Punto en mapa"
                }
                updateGeoStatusLabel()
                Toast.makeText(this, "Ubicación exacta fijada desde el mapa", Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        config = ConfigManager(this)

        tvStatus = findViewById(R.id.tvPermissionStatus)
        swDestinationFilter = findViewById(R.id.swDestinationFilter)
        etTargetPlace = findViewById(R.id.etTargetPlace)
        etCityContext = findViewById(R.id.etCityContext)
        etTargetRadiusKm = findViewById(R.id.etTargetRadiusKm)
        tvTargetGeoStatus = findViewById(R.id.tvTargetGeoStatus)

        loadSettings()
        handleIncomingShare(intent)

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

        findViewById<Button>(R.id.btnPickOnMap).setOnClickListener {
            val i = Intent(this, MapPickerActivity::class.java).apply {
                putExtra("lat", config.targetLat)
                putExtra("lon", config.targetLon)
            }
            mapPickerLauncher.launch(i)
        }

        findViewById<Button>(R.id.btnOpenMaps).setOnClickListener {
            val uri = Uri.parse("geo:0,0?q=" + Uri.encode(etTargetPlace.text.toString()))
            val mapIntent = Intent(Intent.ACTION_VIEW, uri)
            startActivity(mapIntent)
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
            geoExecutor.execute {
                val sample1 = listOf("$6.000", "1.2 km", "3.8 km", config.targetPlace.ifBlank { "Destino cercano" })
                val sample2 = listOf("$9.500", "0.8 km", "4.2 km", "Otro sector")
                val sample3 = listOf("$5.000", "1.5 km", "3.5 km", "Zona ejemplo")
                val sample4 = listOf("$11.000", "1.0 km", "4.5 km", "Centro")
                val evals = ArrayList<RideEvaluation>()
                listOf(sample1, sample2, sample3, sample4).forEach { s ->
                    RideAnalyzer.analyzeCardTexts(this, s, config)?.let { evals.add(it) }
                }
                val intent = Intent(OverlayService.ACTION_RIDES_UPDATE).apply {
                    setPackage(packageName)
                    putExtra("rides", evals)
                }
                sendBroadcast(intent)
            }
            Toast.makeText(this, "Lista de prueba enviada a la burbuja", Toast.LENGTH_SHORT).show()
        }

        findViewById<Button>(R.id.btnSaveSettings).setOnClickListener {
            saveSettingsAndGeocode()
            Toast.makeText(this, "Configuración guardada", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingShare(intent)
    }

    private fun handleIncomingShare(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND) return
        val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim() ?: return
        etTargetPlace.setText(sharedText)
        swDestinationFilter.isChecked = true
        config.destinationFilterEnabled = true
        config.targetPlace = sharedText
        tvTargetGeoStatus.text = "Leyendo ubicación compartida..."
        geoExecutor.execute {
            val coords = GeoHelper.parseCoordinatesFromText(sharedText)
                ?: GeoHelper.geocodeAddress(this, sharedText, config.cityContext)
            if (coords != null) {
                config.targetLat = coords.first
                config.targetLon = coords.second
            }
            runOnUiThread {
                updateGeoStatusLabel()
                Toast.makeText(this, "Destino recibido desde Maps/Waze", Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        updatePermissionStatus()
    }

    private fun loadSettings() {
        swDestinationFilter.isChecked = config.destinationFilterEnabled
        etTargetPlace.setText(config.targetPlace)
        etCityContext.setText(config.cityContext)
        etTargetRadiusKm.setText(config.targetRadiusKm.toString())
        updateGeoStatusLabel()
    }

    private fun saveSettingsAndGeocode() {
        config.destinationFilterEnabled = swDestinationFilter.isChecked
        config.targetPlace = etTargetPlace.text.toString().trim()
        config.cityContext = etCityContext.text.toString().trim()
        config.targetRadiusKm = etTargetRadiusKm.text.toString().replace(",", ".").toDoubleOrNull() ?: 2.5

        if (config.destinationFilterEnabled && config.targetPlace.isNotBlank()) {
            tvTargetGeoStatus.text = "Ubicando destino..."
            geoExecutor.execute {
                val coords = GeoHelper.geocodeAddress(this, config.targetPlace, config.cityContext)
                if (coords != null) {
                    config.targetLat = coords.first
                    config.targetLon = coords.second
                }
                runOnUiThread { updateGeoStatusLabel() }
            }
        } else {
            updateGeoStatusLabel()
        }
    }

    private fun updateGeoStatusLabel() {
        tvTargetGeoStatus.text = when {
            !config.destinationFilterEnabled -> "Filtro de destino desactivado"
            config.hasTargetCoordinates() -> String.format(
                Locale.US,
                "✓ Ubicación exacta (%.4f, %.4f) • Radio %.1f km",
                config.targetLat,
                config.targetLon,
                config.targetRadiusKm
            )
            config.targetPlace.isNotBlank() -> "Usando coincidencia por nombre"
            else -> "Sin destino activo"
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
