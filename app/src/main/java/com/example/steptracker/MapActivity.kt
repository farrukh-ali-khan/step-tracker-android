package com.example.steptracker

import android.graphics.Color
import android.os.Bundle
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline

class MapActivity : AppCompatActivity() {

    private lateinit var map: MapView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // OSMDroid setup
        Configuration.getInstance().load(
            this, getSharedPreferences("osmdroid", MODE_PRIVATE)
        )
        Configuration.getInstance().userAgentValue = packageName

        setContentView(R.layout.activity_map)
        map = findViewById(R.id.map)

        map.setTileSource(TileSourceFactory.MAPNIK)
        map.setMultiTouchControls(true)
        map.controller.setZoom(17.0)

        loadRoute()
    }

    private fun loadRoute() {
        val sessionId = intent.getLongExtra("session_id", -1L)
        val sessions  = SessionManager.getAll(this)

        val session = if (sessionId > 0) sessions.find { it.id == sessionId }
                      else sessions.firstOrNull()

        val tvTitle = findViewById<TextView>(R.id.tvMapTitle)
        val tvInfo  = findViewById<TextView>(R.id.tvMapInfo)

        if (session == null) {
            Toast.makeText(this, "No session data found", Toast.LENGTH_SHORT).show()
            return
        }

        tvTitle.text = "Route — ${session.date}"

        val route = session.route
        if (route.isEmpty()) {
            tvInfo.text = "No GPS route recorded (GPS was off or indoor walk)"
            return
        }

        tvInfo.text = "👟 ${session.steps} steps  •  " +
                      "📍 ${"%.2f".format(session.distanceKm)} km  •  " +
                      "${route.size} GPS points"

        val geoPoints = route.map { GeoPoint(it.lat, it.lon) }

        // Draw route line
        val polyline = Polyline(map).apply {
            setPoints(geoPoints)
            outlinePaint.color = Color.parseColor("#00E5FF")
            outlinePaint.strokeWidth = 10f
        }
        map.overlays.add(polyline)

        // Start marker
        val startMarker = Marker(map).apply {
            position = geoPoints.first()
            title    = "Start 🟢"
            snippet  = "Walk started here"
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
        }
        map.overlays.add(startMarker)

        // End marker
        if (geoPoints.size > 1) {
            val endMarker = Marker(map).apply {
                position = geoPoints.last()
                title    = "End 🔴"
                snippet  = "${session.steps} steps completed"
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
            }
            map.overlays.add(endMarker)
        }

        // Center on route
        map.controller.setCenter(geoPoints.first())
        map.invalidate()
    }

    override fun onResume() { super.onResume(); map.onResume() }
    override fun onPause()  { super.onPause();  map.onPause()  }
}