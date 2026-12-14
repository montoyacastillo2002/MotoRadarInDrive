package com.motoradar.indrive

import android.annotation.SuppressLint
import android.content.Intent
import android.os.Bundle
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import java.util.Locale

class MapPickerActivity : AppCompatActivity() {

    private var selectedLat: Double = 0.0
    private var selectedLon: Double = 0.0
    private lateinit var tvInfo: TextView
    private lateinit var btnConfirm: Button

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_map_picker)

        tvInfo = findViewById(R.id.tvMapInfo)
        btnConfirm = findViewById(R.id.btnConfirmMapPoint)
        val webView = findViewById<WebView>(R.id.mapWebView)

        val initLat = intent.getDoubleExtra("lat", 3.4516).let { if (it == 0.0) 3.4516 else it }
        val initLon = intent.getDoubleExtra("lon", -76.5320).let { if (it == 0.0) -76.5320 else it }

        btnConfirm.setOnClickListener {
            val result = Intent().apply {
                putExtra("lat", selectedLat)
                putExtra("lon", selectedLon)
            }
            setResult(RESULT_OK, result)
            finish()
        }

        webView.settings.javaScriptEnabled = true
        webView.webViewClient = WebViewClient()
        webView.addJavascriptInterface(MapBridge(), "AndroidMap")

        val html = """
            <!DOCTYPE html>
            <html>
            <head>
              <meta name="viewport" content="width=device-width, initial-scale=1.0">
              <link rel="stylesheet" href="https://unpkg.com/leaflet@1.9.4/dist/leaflet.css"/>
              <script src="https://unpkg.com/leaflet@1.9.4/dist/leaflet.js"></script>
              <style>html, body, #map { height: 100%; margin: 0; padding: 0; }</style>
            </head>
            <body>
              <div id="map"></div>
              <script>
                var map = L.map('map').setView([$initLat, $initLon], 13);
                L.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png', {
                  maxZoom: 19
                }).addTo(map);
                var marker = null;
                map.on('click', function(e) {
                  if (marker) { map.removeLayer(marker); }
                  marker = L.marker(e.latlng).addTo(map);
                  AndroidMap.onPointSelected(e.latlng.lat, e.latlng.lng);
                });
              </script>
            </body>
            </html>
        """.trimIndent()

        webView.loadDataWithBaseURL("https://openstreetmap.org", html, "text/html", "UTF-8", null)
    }

    inner class MapBridge {
        @JavascriptInterface
        fun onPointSelected(lat: Double, lon: Double) {
            runOnUiThread {
                selectedLat = lat
                selectedLon = lon
                tvInfo.text = String.format(Locale.US, "Punto: %.5f, %.5f", lat, lon)
                btnConfirm.isEnabled = true
            }
        }
    }
}
