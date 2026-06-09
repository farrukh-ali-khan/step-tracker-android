package com.example.steptracker

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.*
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import java.io.File

class DiagnosticActivity : AppCompatActivity() {

    private lateinit var logContainer : LinearLayout
    private lateinit var scrollView   : ScrollView
    private lateinit var tvCount      : TextView
    private val handler = Handler(Looper.getMainLooper())
    private var autoRefresh = true

    // Color per category
    private val categoryColors = mapOf(
        "STEP"     to "#00E5FF",   // cyan — every step
        "SENSOR"   to "#4CAF50",   // green — sensor events
        "ACTIVITY" to "#FF9800",   // orange — activity changes
        "GPS"      to "#9C27B0",   // purple — GPS events
        "SERVICE"  to "#2196F3",   // blue — lifecycle
        "SAVE"     to "#FF5722",   // red-orange — save events
    )

    private val refreshRunnable = object : Runnable {
        override fun run() {
            if (autoRefresh) {
                renderLog()
                handler.postDelayed(this, 1500)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_diagnostic)

        logContainer = findViewById(R.id.logContainer)
        scrollView   = findViewById(R.id.scrollLog)
        tvCount      = findViewById(R.id.tvLogCount)

        findViewById<Button>(R.id.btnExport).setOnClickListener { exportLog() }
        findViewById<Button>(R.id.btnClearLog).setOnClickListener {
            DiagnosticLog.clear()
            renderLog()
            Toast.makeText(this, "Log cleared", Toast.LENGTH_SHORT).show()
        }

        renderLog()
    }

    override fun onResume() {
        super.onResume()
        autoRefresh = true
        handler.post(refreshRunnable)
    }

    override fun onPause() {
        super.onPause()
        autoRefresh = false
        handler.removeCallbacks(refreshRunnable)
    }

    private fun renderLog() {
        val entries = DiagnosticLog.getAll()
        tvCount.text = "${entries.size} log entries  (auto-refresh ON)"

        logContainer.removeAllViews()

        if (entries.isEmpty()) {
            val tv = TextView(this).apply {
                text = "No log entries.\nStart the tracker to see live events."
                textSize = 14f
                setTextColor(Color.parseColor("#444444"))
                setPadding(16, 40, 16, 16)
            }
            logContainer.addView(tv)
            return
        }

        entries.forEach { entry ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(4, 3, 4, 3)
            }

            // Time
            val tvTime = TextView(this).apply {
                text      = entry.timeStr
                textSize  = 10f
                typeface  = Typeface.MONOSPACE
                setTextColor(Color.parseColor("#555555"))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = 8 }
            }

            // Category badge
            val color = categoryColors[entry.category] ?: "#888888"
            val tvCat = TextView(this).apply {
                text      = entry.category
                textSize  = 9f
                typeface  = Typeface.DEFAULT_BOLD
                setTextColor(Color.parseColor(color))
                layoutParams = LinearLayout.LayoutParams(
                    160, LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = 8 }
            }

            // Message
            val tvMsg = TextView(this).apply {
                text      = entry.message
                textSize  = 11f
                typeface  = Typeface.MONOSPACE
                setTextColor(Color.parseColor("#DDDDDD"))
                layoutParams = LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
                )
            }

            row.addView(tvTime)
            row.addView(tvCat)
            row.addView(tvMsg)
            logContainer.addView(row)

            // Thin divider
            val divider = android.view.View(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, 1
                ).apply { setMargins(0, 1, 0, 1) }
                setBackgroundColor(Color.parseColor("#111111"))
            }
            logContainer.addView(divider)
        }
    }

    private fun exportLog() {
        try {
            val dir  = File(getExternalFilesDir(null), "logs").also { it.mkdirs() }
            val file = DiagnosticLog.exportToFile(dir)

            val uri = FileProvider.getUriForFile(
                this,
                "${packageName}.fileprovider",
                file
            )
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type     = "text/plain"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "Step Tracker Diagnostic Log")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(shareIntent, "Export Log via..."))

        } catch (e: Exception) {
            Toast.makeText(this, "Export failed: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }
}