package com.example.steptracker

import android.Manifest
import android.app.AlertDialog
import android.content.*
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import android.view.WindowManager
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.localbroadcastmanager.content.LocalBroadcastManager
import com.example.steptracker.databinding.ActivityMainBinding

class MainActivity : AppCompatActivity() {

    companion object {
        private const val TAG                = "MainActivity"
        private const val REQUEST_PERMISSIONS = 100
    }

    private lateinit var binding: ActivityMainBinding
    private var isTracking = false
    private var service: StepCounterService? = null
    private var bound = false

    private val conn = object : ServiceConnection {
        override fun onServiceConnected(n: ComponentName?, b: IBinder?) {
            service = (b as StepCounterService.LocalBinder).getService()
            bound   = true
            Log.d(TAG, "Service bound ✅")
        }
        override fun onServiceDisconnected(n: ComponentName?) {
            service = null; bound = false
        }
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (intent?.action != StepCounterService.ACTION_UPDATE) return
            val steps      = intent.getLongExtra(StepCounterService.EXTRA_STEPS, 0L)
            val timeMs     = intent.getLongExtra(StepCounterService.EXTRA_TIME, 0L)
            val activeMs   = intent.getLongExtra(StepCounterService.EXTRA_ACTIVE_TIME, timeMs)
            val inVehicle  = intent.getBooleanExtra(StepCounterService.EXTRA_IN_VEHICLE, false)
            val activity   = intent.getStringExtra(StepCounterService.EXTRA_ACTIVITY) ?: ""
            updateUI(steps, timeMs, activeMs, inVehicle, activity)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        binding.btnStartStop.setOnClickListener  { if (isTracking) stopTracking() else startTracking() }
        binding.btnReset.setOnClickListener      { if (isTracking) toast("Pehle STOP karo") else resetAll() }
        binding.btnHistory.setOnClickListener    { startActivity(Intent(this, HistoryActivity::class.java)) }
        binding.btnMap.setOnClickListener        { startActivity(Intent(this, MapActivity::class.java)) }
        binding.btnDiagnostic.setOnClickListener { startActivity(Intent(this, DiagnosticActivity::class.java)) }
        binding.tvSetGoal.setOnClickListener     { showGoalDialog() }

        binding.btnProfile.setOnClickListener    { showProfileDialog() }

        binding.switchGps.isChecked = UserPrefs.isGpsRouteEnabled(this)
        binding.switchGps.setOnCheckedChangeListener { _, on ->
            UserPrefs.setGpsRouteEnabled(this, on)
            toast(if (on) "GPS Route: ON 🗺️" else "GPS Route: OFF 🔋")
        }

        loadGoal()
        checkAndRequestPermissions()
        checkGpsEnabled()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (isTracking) moveTaskToBack(true) else super.onBackPressed()
    }

    private fun startTracking() {
        val prefs      = getSharedPreferences(StepCounterService.PREFS_NAME, MODE_PRIVATE)
        val prevSteps  = prefs.getLong(StepCounterService.PREF_STEPS, 0L)
        val prevTime   = prefs.getLong(StepCounterService.PREF_TIME, 0L)
        val prevActive = prefs.getLong(StepCounterService.PREF_ACTIVE_TIME, prevTime)
        val prevCounter= prefs.getLong(StepCounterService.PREF_COUNTER_VAL, -1L)

        val intent = Intent(this, StepCounterService::class.java).apply {
            putExtra("resume_steps",    prevSteps)
            putExtra("resume_time_ms",  prevTime)
            putExtra("resume_active_ms",prevActive)
            putExtra("counter_at_stop", prevCounter)
        }
        ContextCompat.startForegroundService(this, intent)
        bindService(intent, conn, Context.BIND_AUTO_CREATE)

        isTracking = true
        binding.btnStartStop.text = "⏹  STOP"
        binding.btnStartStop.setBackgroundColor(Color.parseColor("#C62828"))
        setStatus("🚶 Tracking...", "#00E5FF")
        Log.d(TAG, "Tracking started — resume=$prevSteps steps")
    }

    private fun stopTracking() {
        if (bound && service != null) {
            service!!.stopAndSave()
        } else {
            stopService(Intent(this, StepCounterService::class.java))
        }
        if (bound) {
            try { unbindService(conn) } catch (_: Exception) {}
            bound = false; service = null
        }
        isTracking = false
        binding.btnStartStop.text = "▶  START"
        binding.btnStartStop.setBackgroundColor(Color.parseColor("#2E7D32"))

        Handler(Looper.getMainLooper()).postDelayed({
            loadAndShowSavedData()
        }, 300)
    }

    private fun resetAll() {
        getSharedPreferences(StepCounterService.PREFS_NAME, MODE_PRIVATE)
            .edit().clear().apply()
        binding.tvSteps.text    = "0"
        binding.tvTime.text     = "00:00:00"
        binding.tvDistance.text = "0.00 km"
        binding.tvPace.text     = "--:-- /km"
        binding.tvCalories.text = "0 kcal"
        binding.tvVehicle.text  = ""
        updateGoalUI(0)
        setStatus("Ready", "#555555")
    }

    private fun loadAndShowSavedData() {
        val prefs  = getSharedPreferences(StepCounterService.PREFS_NAME, MODE_PRIVATE)
        val steps  = prefs.getLong(StepCounterService.PREF_STEPS, 0L)
        val time   = prefs.getLong(StepCounterService.PREF_TIME, 0L)
        val active = prefs.getLong(StepCounterService.PREF_ACTIVE_TIME, time)
        if (steps > 0) {
            updateUI(steps, time, active, false, "")
            setStatus("⏸ Stopped — press START to resume", "#888888")
            binding.tvVehicle.text = "Press RESET for new session"
        } else {
            setStatus("Ready", "#555555")
            binding.tvVehicle.text = ""
        }
    }

    private fun updateUI(
        steps: Long, timeMs: Long, activeMs: Long,
        inVehicle: Boolean, activity: String
    ) {
        val stride  = UserPrefs.getStrideM(this)
        val distKm  = steps * stride / 1000.0
        val cals    = UserPrefs.calcCalories(this, steps)

        binding.tvSteps.text    = steps.toString()
        binding.tvTime.text     = formatTime(timeMs)
        binding.tvDistance.text = "${"%.2f".format(distKm)} km"
        binding.tvCalories.text = "$cals kcal"

        binding.tvPace.text = calcPace(activeMs, distKm)

        updateGoalUI(steps)

        when {
            inVehicle -> {
                setStatus("🚗 Vehicle — Paused", "#FF5722")
                binding.tvVehicle.text = "Speed > 25 km/h"
            }
            isTracking && activity.isNotEmpty() -> {
                val color = when {
                    activity.contains("Running") -> "#FF9800"
                    activity.contains("Walking") -> "#00E5FF"
                    activity.contains("still")   -> "#888888"
                    else                         -> "#00E5FF"
                }
                setStatus(activity, color)
                binding.tvVehicle.text = ""
            }
            !isTracking -> { }
        }
    }

    private fun calcPace(activeMs: Long, distKm: Double): String {
        if (distKm < 0.01 || activeMs < 10_000) return "--:-- /km"
        val paceMinPerKm = (activeMs / 60_000.0) / distKm
        val paceMin      = paceMinPerKm.toInt()
        val paceSec      = ((paceMinPerKm - paceMin) * 60).toInt()
        return "%d:%02d /km".format(paceMin, paceSec)
    }

    private fun formatTime(ms: Long): String {
        val s = (ms / 1000) % 60
        val m = (ms / 60000) % 60
        val h = ms / 3600000
        return "%02d:%02d:%02d".format(h, m, s)
    }

    private var dailyGoal = 8000

    private fun loadGoal() {
        dailyGoal = getSharedPreferences(StepCounterService.PREFS_NAME, MODE_PRIVATE)
            .getInt("daily_goal", 8000)
    }

    private fun updateGoalUI(steps: Long) {
        val pct   = ((steps.toFloat() / dailyGoal) * 100).toInt().coerceAtMost(100)
        val color = when {
            pct >= 100 -> Color.parseColor("#4CAF50")
            pct >= 70  -> Color.parseColor("#FF9800")
            else       -> Color.parseColor("#00E5FF")
        }
        binding.tvGoalLabel.text   = "Daily Goal: $steps / $dailyGoal"
        binding.tvGoalPercent.text = "$pct%"
        binding.progressGoal.progress = pct
        binding.tvGoalPercent.setTextColor(color)
        binding.progressGoal.progressTintList =
            android.content.res.ColorStateList.valueOf(color)
        if (pct >= 100 && isTracking) {
            binding.tvVehicle.text = "🎉 Goal Complete!"
            binding.tvVehicle.setTextColor(Color.parseColor("#4CAF50"))
        }
    }

    private fun showGoalDialog() {
        val et = EditText(this).apply {
            setText(dailyGoal.toString())
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            setPadding(40, 20, 40, 20)
        }
        AlertDialog.Builder(this)
            .setTitle("Daily Step Goal")
            .setView(et)
            .setPositiveButton("Save") { _, _ ->
                val g = et.text.toString().toIntOrNull()
                if (g != null && g in 1000..100000) {
                    dailyGoal = g
                    getSharedPreferences(StepCounterService.PREFS_NAME, MODE_PRIVATE)
                        .edit().putInt("daily_goal", g).apply()
                    toast("Goal: $g steps ✅")
                } else toast("1000 aur 100000 ke beech daalo")
            }
            .setNegativeButton("Cancel", null).show()
    }

    private fun showProfileDialog() {

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 8)
        }

        val etHeight = EditText(this).apply {
            hint      = "Height (cm) — e.g. 175"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            val h = (UserPrefs.getStrideM(this@MainActivity) / 0.414 * 100).toInt()
            if (h in 100..220) setText(h.toString())
        }
        val etWeight = EditText(this).apply {
            hint      = "Weight (kg) — e.g. 70"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or
                    android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
            setText(UserPrefs.getWeightKg(this@MainActivity).toInt().toString())
        }
        val currentStride = "%.3f".format(UserPrefs.getStrideM(this))
        val tvStrideInfo  = TextView(this).apply {
            text      = "Current stride: ${currentStride}m  (auto from height)"
            textSize  = 11f
            setTextColor(Color.parseColor("#888888"))
            setPadding(0, 4, 0, 0)
        }

        layout.addView(TextView(this).apply {
            text = "Height (cm)"; setTextColor(Color.parseColor("#AAAAAA")) })
        layout.addView(etHeight)
        layout.addView(TextView(this).apply {
            text = "Weight (kg)"; setTextColor(Color.parseColor("#AAAAAA"))
            setPadding(0, 16, 0, 0) })
        layout.addView(etWeight)
        layout.addView(tvStrideInfo)

        AlertDialog.Builder(this)
            .setTitle("👤 User Profile")
            .setView(layout)
            .setPositiveButton("Save") { _, _ ->
                val h = etHeight.text.toString().toIntOrNull()
                val w = etWeight.text.toString().toFloatOrNull()
                if (h != null && h in 100..220) {
                    UserPrefs.setStrideFromHeight(this, h)
                    val stride = UserPrefs.getStrideM(this)
                    toast("Stride set: ${"%.3f".format(stride)}m ✅")
                }
                if (w != null && w in 30f..200f) {
                    UserPrefs.setWeightKg(this, w)
                }
                if (h != null && w != null) toast("Profile saved ✅")
                else if (h == null) toast("Height 100-220 ke beech daalo")
                else if (w == null) toast("Weight 30-200 ke beech daalo")
            }
            .setNegativeButton("Cancel", null).show()
    }

    private fun checkAndRequestPermissions() {
        val needed = mutableListOf<String>()
        fun needs(p: String) =
            ContextCompat.checkSelfPermission(this, p) != PackageManager.PERMISSION_GRANTED
        if (needs(Manifest.permission.ACTIVITY_RECOGNITION)) needed.add(Manifest.permission.ACTIVITY_RECOGNITION)
        if (needs(Manifest.permission.ACCESS_FINE_LOCATION))  needed.add(Manifest.permission.ACCESS_FINE_LOCATION)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            needs(Manifest.permission.POST_NOTIFICATIONS)) needed.add(Manifest.permission.POST_NOTIFICATIONS)
        if (needed.isNotEmpty())
            ActivityCompat.requestPermissions(this, needed.toTypedArray(), REQUEST_PERMISSIONS)
        else Log.d(TAG, "✅ All permissions OK")
    }

    private fun checkGpsEnabled() {
        val lm = getSystemService(Context.LOCATION_SERVICE) as android.location.LocationManager
        if (!lm.isProviderEnabled(android.location.LocationManager.GPS_PROVIDER)) {
            AlertDialog.Builder(this)
                .setTitle("GPS Band Hai")
                .setMessage("Steps count hote rahenge.\nRoute map ke liye GPS ON karo:\nSettings → Location → GPS ON")
                .setPositiveButton("Settings") { _, _ ->
                    startActivity(Intent(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                }
                .setNegativeButton("Theek Hai", null).show()
        }
    }

    override fun onRequestPermissionsResult(rc: Int, perms: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(rc, perms, results)
        perms.forEachIndexed { i, p ->
            Log.d(TAG, "$p → ${if (results[i] == PackageManager.PERMISSION_GRANTED) "✅" else "❌"}")
        }
    }

    override fun onResume() {
        super.onResume()
        LocalBroadcastManager.getInstance(this)
            .registerReceiver(receiver, IntentFilter(StepCounterService.ACTION_UPDATE))

        if (StepCounterService.isRunning && !bound) {
            isTracking = true
            bindService(
                Intent(this, StepCounterService::class.java),
                conn, Context.BIND_AUTO_CREATE
            )
            binding.btnStartStop.text = "⏹  STOP"
            binding.btnStartStop.setBackgroundColor(Color.parseColor("#C62828"))
            setStatus("🚶 Tracking...", "#00E5FF")
        } else if (!isTracking) {
            loadAndShowSavedData()
        }
        loadGoal()
    }

    override fun onPause() {
        super.onPause()
        LocalBroadcastManager.getInstance(this).unregisterReceiver(receiver)
        if (bound) {
            try { unbindService(conn) } catch (_: Exception) {}
            bound = false; service = null
        }
    }

    private fun setStatus(text: String, hex: String) {
        binding.tvStatus.text = text
        binding.tvStatus.setTextColor(Color.parseColor(hex))
    }

    private fun toast(msg: String) =
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
}