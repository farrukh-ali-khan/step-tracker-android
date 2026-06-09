package com.example.steptracker

import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.widget.*
import androidx.appcompat.app.AppCompatActivity

class HistoryActivity : AppCompatActivity() {

    private lateinit var container: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_history)
        container = findViewById(R.id.sessionContainer)
        renderSessions()
    }

    private fun renderSessions() {
        container.removeAllViews()
        val sessions = SessionManager.getAll(this)

        if (sessions.isEmpty()) {
            val tv = TextView(this).apply {
                text      = "No sessions yet.\nStart walking to record your first session!"
                textSize  = 15f
                setTextColor(Color.parseColor("#555555"))
                gravity   = Gravity.CENTER
                setPadding(20, 80, 20, 20)
            }
            container.addView(tv)
            return
        }

        // "Delete All" button at top
        val btnDeleteAll = Button(this).apply {
            text = "🗑️ Delete All Sessions"
            textSize = 13f
            setTextColor(Color.parseColor("#FF5252"))
            setBackgroundColor(Color.parseColor("#1A1A1A"))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 0, 0, 16) }
            setOnClickListener { confirmDeleteAll() }
        }
        container.addView(btnDeleteAll)

        sessions.forEach { session -> container.addView(buildSessionCard(session)) }
    }

    private fun buildSessionCard(session: Session): LinearLayout {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#111111"))
            setPadding(20, 16, 20, 16)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 0, 0, 10) }
        }

        // ─ Row 1: Date + Type + Delete button ─
        val row1 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity     = Gravity.CENTER_VERTICAL
        }

        val icon = when (session.activityType) {
            "Run" -> "🏃"
            else  -> "🚶"
        }

        val tvDate = TextView(this).apply {
            text = "$icon ${session.date}  •  ${session.activityType}"
            textSize = 13f
            setTextColor(Color.parseColor("#00E5FF"))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        row1.addView(tvDate)

        // Map button (if route exists)
        if (session.route.isNotEmpty()) {
            val btnMap = TextView(this).apply {
                text = "🗺️"
                textSize = 16f
                setPadding(12, 0, 8, 0)
                setOnClickListener {
                    startActivity(
                        Intent(this@HistoryActivity, MapActivity::class.java)
                            .putExtra("session_id", session.id)
                    )
                }
            }
            row1.addView(btnMap)
        }

        // Delete single session button
        val btnDelete = TextView(this).apply {
            text = "🗑️"
            textSize = 16f
            setPadding(8, 0, 0, 0)
            setOnClickListener { confirmDeleteOne(session) }
        }
        row1.addView(btnDelete)
        card.addView(row1)

        // ─ Row 2: Stats ─
        val mins    = session.durationMs / 60000
        val secs    = (session.durationMs / 1000) % 60
        val timeStr = when {
            mins >= 60  -> "${mins / 60}h ${mins % 60}m"
            mins > 0    -> "${mins}m ${secs}s"
            else        -> "${secs}s"
        }

        val tvStats = TextView(this).apply {
            text = "👟 ${session.steps} steps   " +
                   "📍 ${"%.2f".format(session.distanceKm)} km   " +
                   "⏱ $timeStr   " +
                   "🔥 ${session.calories} kcal"
            textSize = 13f
            setTextColor(Color.parseColor("#AAAAAA"))
            setPadding(0, 8, 0, 0)
        }
        card.addView(tvStats)

        return card
    }

    private fun confirmDeleteOne(session: Session) {
        AlertDialog.Builder(this)
            .setTitle("Delete Session")
            .setMessage("${session.date} ko delete karna chahte ho?")
            .setPositiveButton("Delete") { _, _ ->
                SessionManager.deleteById(this, session.id)
                renderSessions()
                Toast.makeText(this, "Session deleted", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun confirmDeleteAll() {
        AlertDialog.Builder(this)
            .setTitle("Delete All Sessions")
            .setMessage("Sab sessions delete ho jayenge. Confirm?")
            .setPositiveButton("Delete All") { _, _ ->
                SessionManager.deleteAll(this)
                renderSessions()
                Toast.makeText(this, "All sessions deleted", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
}