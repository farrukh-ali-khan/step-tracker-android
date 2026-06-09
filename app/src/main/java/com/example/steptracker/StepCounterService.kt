package com.example.steptracker

import android.app.*
import android.content.Context
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.*
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.localbroadcastmanager.content.LocalBroadcastManager
import kotlin.math.sqrt

class StepCounterService : Service(), SensorEventListener {

    companion object {
        const val CHANNEL_ID        = "StepCounterChannel"
        const val NOTIFICATION_ID   = 1
        const val ACTION_UPDATE     = "com.example.steptracker.UPDATE"
        const val EXTRA_STEPS       = "steps"
        const val EXTRA_TIME        = "time"
        const val EXTRA_ACTIVE_TIME = "active_time"
        const val EXTRA_IN_VEHICLE  = "in_vehicle"
        const val EXTRA_ACTIVITY    = "activity"
        const val PREFS_NAME        = "StepTrackerPrefs"
        const val PREF_STEPS        = "saved_steps"
        const val PREF_TIME         = "saved_time_ms"
        const val PREF_ACTIVE_TIME  = "saved_active_ms"
        const val PREF_COUNTER_VAL  = "counter_value_at_stop"
        private const val TAG       = "StepService"

        private const val VEHICLE_SPEED  = 25f / 3.6f
        private const val STEP_DEBOUNCE  = 50L
        private const val STEP_MAX_GAP   = 6000L
        private const val WALK_CADENCE   = 55
        private const val RUN_CADENCE    = 160
        private const val CADENCE_WINDOW = 20_000L
        private const val ACCEL_THRESHOLD = 1.1
        private const val ACCEL_FILTER   = 0.8f

        // Modern: replaces deprecated getRunningServices
        var isRunning = false
            private set
    }

    inner class LocalBinder : Binder() {
        fun getService(): StepCounterService = this@StepCounterService
    }
    private val binder = LocalBinder()

    private lateinit var sensorManager: SensorManager
    private var sensorCounter  : Sensor? = null
    private var sensorDetector : Sensor? = null
    private var sensorAccel    : Sensor? = null

    enum class Mode { NONE, COUNTER, DETECTOR, ACCEL }
    private var activeMode = Mode.NONE

    // Step state
    var currentSteps         = 0L; private set
    private var resumeSteps  = 0L
    private var counterOffset = -1L          // raw counter value at session start
    private var lastCounterValue = -1L        // FIX Bug 2: track raw counter for save

    // FIX Bug 2: two separate time variables — correct clock domains
    private var lastStepRealtimeMs = 0L      // elapsedRealtime — for standing still
    private var lastStepTimeNs     = 0L      // hardware ns — for detector debounce

    // Accel fallback
    private val gravity   = FloatArray(3)
    private var accelPeak = false

    // Time
    private var startTime       = 0L
    val elapsedMs: Long get()   = SystemClock.elapsedRealtime() - startTime
    private var vehiclePausedMs = 0L
    private var vehicleEnterMs  = 0L

    // FIX Bug 3: activeMs includes current ongoing vehicle pause
    val activeMs: Long get() {
        val ongoingVehiclePause = if (isInVehicle && vehicleEnterMs > 0)
            SystemClock.elapsedRealtime() - vehicleEnterMs
        else 0L
        return (elapsedMs - vehiclePausedMs - ongoingVehiclePause).coerceAtLeast(0L)
    }

    private val stepTimestamps = mutableListOf<Long>()
    var currentActivity        = "Ready"; private set

    private val routePoints     = mutableListOf<GpsPoint>()
    private var lastRecordedLoc : Location? = null

    private var isInVehicle  = false
    private var wasInVehicle = false
    private var locationManager: LocationManager? = null
    private var dataSaved  = false
    private var wakeLock: PowerManager.WakeLock? = null
    private val handler    = Handler(Looper.getMainLooper())

    private val timerRunnable = object : Runnable {
        override fun run() {
            detectActivity()
            broadcastUpdate()
            updateNotification()
            handler.postDelayed(this, 1000)
        }
    }

    private val locationListener = object : LocationListener {
        override fun onLocationChanged(loc: Location) {
            handleVehicleDetection(loc)
            if (UserPrefs.isGpsRouteEnabled(this@StepCounterService) && !isInVehicle)
                recordGpsPoint(loc)
        }
        override fun onProviderEnabled(p: String)  { DiagnosticLog.log("GPS", "ON: $p") }
        override fun onProviderDisabled(p: String) { DiagnosticLog.log("GPS", "OFF: $p") }
    }

    // ── Lifecycle ──────────────────────────────────────────────────────────

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        sensorManager  = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        sensorCounter  = sensorManager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
        sensorDetector = sensorManager.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR)
        sensorAccel    = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val pm         = getSystemService(Context.POWER_SERVICE) as PowerManager
        // No timeout on WakeLock — service controls lifecycle (1hr was too short for long walks)
        wakeLock       = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "StepTracker::WL")

        DiagnosticLog.log("SENSOR",
            "Counter=${sensorCounter?.name ?: "NONE"}  " +
            "Detector=${sensorDetector?.name ?: "NONE"}  " +
            "Accel=${sensorAccel?.name ?: "NONE"}")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        isRunning = true
        DiagnosticLog.clear()

        resumeSteps         = intent?.getLongExtra("resume_steps",     0L) ?: 0L
        val resumeTimeMs    = intent?.getLongExtra("resume_time_ms",   0L) ?: 0L
        val resumeActiveMs  = intent?.getLongExtra("resume_active_ms", resumeTimeMs) ?: resumeTimeMs
        val savedCounter    = intent?.getLongExtra("counter_at_stop",  -1L) ?: -1L

        startTime           = SystemClock.elapsedRealtime() - resumeTimeMs
        currentSteps        = resumeSteps
        counterOffset       = savedCounter        // -1 = fresh, >0 = resume
        lastCounterValue    = savedCounter
        vehiclePausedMs     = (resumeTimeMs - resumeActiveMs).coerceAtLeast(0L)
        vehicleEnterMs      = 0L
        isInVehicle         = false
        wasInVehicle        = false
        lastStepRealtimeMs  = 0L
        lastStepTimeNs      = 0L
        dataSaved           = false
        routePoints.clear()
        lastRecordedLoc     = null
        stepTimestamps.clear()
        gravity.fill(0f)
        accelPeak           = false
        currentActivity     = if (resumeSteps > 0) "Resumed ✅" else "Starting..."

        DiagnosticLog.log("SERVICE",
            "START resume=$resumeSteps time=$resumeTimeMs counterOffset=$counterOffset")

        startForeground(NOTIFICATION_ID,
            buildNotification(currentSteps, formatTime(elapsedMs), false))
        wakeLock?.acquire()  // no timeout

        registerSensors()
        setupLocationTracking()
        handler.post(timerRunnable)
        return START_STICKY
    }

    override fun onDestroy() {
        isRunning = false
        DiagnosticLog.log("SERVICE", "onDestroy — dataSaved=$dataSaved")
        if (!dataSaved) { saveData(); saveSession() }
        cleanup()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder = binder
    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    // ── Sensors ────────────────────────────────────────────────────────────

    private fun registerSensors() {
        when {
            sensorCounter != null -> {
                sensorManager.registerListener(
                    this, sensorCounter!!, SensorManager.SENSOR_DELAY_NORMAL, 500_000)
                sensorDetector?.let {
                    sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_FASTEST)
                }
                activeMode = Mode.COUNTER
                DiagnosticLog.log("SENSOR", "Mode: COUNTER + DETECTOR hybrid")
            }
            sensorDetector != null -> {
                sensorManager.registerListener(this, sensorDetector!!, SensorManager.SENSOR_DELAY_FASTEST)
                activeMode = Mode.DETECTOR
                DiagnosticLog.log("SENSOR", "Mode: DETECTOR only")
            }
            sensorAccel != null -> {
                sensorManager.registerListener(this, sensorAccel!!, SensorManager.SENSOR_DELAY_GAME)
                activeMode = Mode.ACCEL
                DiagnosticLog.log("SENSOR", "Mode: ACCELEROMETER fallback")
            }
            else -> DiagnosticLog.log("SENSOR", "❌ No sensors!")
        }
    }

    override fun onSensorChanged(event: SensorEvent?) {
        event ?: return

        when (event.sensor.type) {

            // ── TYPE_STEP_COUNTER: accurate cumulative count ───────────────
            Sensor.TYPE_STEP_COUNTER -> {
                val counterValue = event.values[0].toLong()
                lastCounterValue = counterValue  // save for persistence

                if (counterOffset < 0) {
                    // First event: set baseline offset at current counter value
                    counterOffset = counterValue
                    DiagnosticLog.log("COUNTER", "Offset set: $counterOffset")
                }

                // FIX Bug 1: correct formula — add to resumeSteps, don't replace
                val newStepsSinceOffset = maxOf(0L, counterValue - counterOffset)
                val accurateSteps       = resumeSteps + newStepsSinceOffset

                if (accurateSteps != currentSteps) {
                    val diff = accurateSteps - currentSteps
                    DiagnosticLog.log("COUNTER",
                        "Correction: $currentSteps→$accurateSteps (diff=$diff)")
                    currentSteps = accurateSteps

                    // FIX Bug 2: update lastStepRealtimeMs in counter branch too
                    lastStepRealtimeMs = SystemClock.elapsedRealtime()
                    stepTimestamps.add(lastStepRealtimeMs)
                    pruneStepTimestamps()
                    broadcastUpdate()
                }
            }

            // ── TYPE_STEP_DETECTOR: instant UI feedback ────────────────────
            Sensor.TYPE_STEP_DETECTOR -> {
                if (event.values[0] != 1.0f || isInVehicle) return

                val nowNs = event.timestamp
                val gapMs = if (lastStepTimeNs > 0L)
                                (nowNs - lastStepTimeNs) / 1_000_000L
                            else Long.MAX_VALUE

                if (gapMs < STEP_DEBOUNCE) return

                lastStepTimeNs     = nowNs
                lastStepRealtimeMs = SystemClock.elapsedRealtime()

                currentSteps++

                stepTimestamps.add(lastStepRealtimeMs)
                pruneStepTimestamps()
                broadcastUpdate()
                DiagnosticLog.log("STEP", "#$currentSteps gap=${gapMs}ms [DET]")
            }

            // ── ACCELEROMETER: fallback if no hardware step sensors ────────
            Sensor.TYPE_ACCELEROMETER -> {
                if (activeMode != Mode.ACCEL || isInVehicle) return

                gravity[0] = ACCEL_FILTER * gravity[0] + (1 - ACCEL_FILTER) * event.values[0]
                gravity[1] = ACCEL_FILTER * gravity[1] + (1 - ACCEL_FILTER) * event.values[1]
                gravity[2] = ACCEL_FILTER * gravity[2] + (1 - ACCEL_FILTER) * event.values[2]

                val lx  = event.values[0] - gravity[0]
                val ly  = event.values[1] - gravity[1]
                val lz  = event.values[2] - gravity[2]
                val mag = sqrt((lx*lx + ly*ly + lz*lz).toDouble())
                val nowMs = SystemClock.elapsedRealtime()

                if (!accelPeak && mag > ACCEL_THRESHOLD
                    && nowMs - lastStepRealtimeMs > STEP_DEBOUNCE) {
                    accelPeak          = true
                    lastStepRealtimeMs = nowMs
                    currentSteps++
                    stepTimestamps.add(nowMs)
                    pruneStepTimestamps()
                    broadcastUpdate()
                    DiagnosticLog.log("STEP", "#$currentSteps mag=${"%.2f".format(mag)} [ACC]")
                } else if (mag < ACCEL_THRESHOLD * 0.5) {
                    accelPeak = false
                }
            }
        }
    }

    // ── Public API ─────────────────────────────────────────────────────────

    fun stopAndSave() {
        if (!dataSaved) {
            dataSaved = true
            saveData()
            saveSession()
        }
        stopSelf()
    }

    // ── Activity Detection ─────────────────────────────────────────────────

    private fun detectActivity() {
        if (isInVehicle) { currentActivity = "🚗 In Vehicle"; return }

        val nowMs           = SystemClock.elapsedRealtime()
        val sinceLastStepMs = if (lastStepRealtimeMs > 0L)
                                  nowMs - lastStepRealtimeMs
                              else Long.MAX_VALUE

        if (sinceLastStepMs > STEP_MAX_GAP) {
            currentActivity = if (currentSteps == 0L)
                "🚶 Chalo — counting shuru hogi"
            else "⏸ Standing still"
            return
        }

        val recent = stepTimestamps.filter { nowMs - it < CADENCE_WINDOW }
        if (recent.size < 4) {
            currentActivity = "🚶 Walking..."
            return
        }

        val span    = recent.last() - recent.first()
        val cadence = if (span > 0L) (recent.size * 60_000.0 / span).toInt() else 0
        val prev    = currentActivity

        currentActivity = when {
            cadence >= RUN_CADENCE  -> "🏃 Running ($cadence spm)"
            cadence >= WALK_CADENCE -> "🚶 Walking ($cadence spm)"
            else                    -> "🚶 Walking slowly ($cadence spm)"
        }
        if (currentActivity != prev)
            DiagnosticLog.log("ACTIVITY", "$prev → $currentActivity")
    }

    // ── Vehicle & GPS ──────────────────────────────────────────────────────

    private fun handleVehicleDetection(loc: Location) {
        if (!loc.hasSpeed()) return
        val nowVehicle = loc.speed > VEHICLE_SPEED

        if (nowVehicle && !wasInVehicle) {
            vehicleEnterMs = SystemClock.elapsedRealtime()
            DiagnosticLog.log("GPS", "Vehicle @ ${"%.0f".format(loc.speed * 3.6f)} km/h")
        } else if (!nowVehicle && wasInVehicle && vehicleEnterMs > 0) {
            vehiclePausedMs += SystemClock.elapsedRealtime() - vehicleEnterMs
            vehicleEnterMs   = 0L
            DiagnosticLog.log("GPS", "Exited. Total pause=${vehiclePausedMs}ms")
        }
        wasInVehicle = nowVehicle
        isInVehicle  = nowVehicle
    }

    private fun recordGpsPoint(loc: Location) {
        if (lastRecordedLoc == null || loc.distanceTo(lastRecordedLoc!!) >= 3f) {
            routePoints.add(GpsPoint(loc.latitude, loc.longitude))
            lastRecordedLoc = loc
        }
    }

    // ── Location Setup ─────────────────────────────────────────────────────

    private fun setupLocationTracking() {
        if (checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION)
            != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            DiagnosticLog.log("GPS", "Permission denied — skipping")
            return
        }
        try {
            locationManager = getSystemService(Context.LOCATION_SERVICE) as LocationManager
            val hasGPS = locationManager?.isProviderEnabled(LocationManager.GPS_PROVIDER) == true
            val hasNet = locationManager?.isProviderEnabled(LocationManager.NETWORK_PROVIDER) == true
            DiagnosticLog.log("GPS", "GPS=$hasGPS Net=$hasNet Route=${UserPrefs.isGpsRouteEnabled(this)}")
            if (hasGPS) locationManager?.requestLocationUpdates(
                LocationManager.GPS_PROVIDER, 2000L, 5f, locationListener)
            if (hasNet) locationManager?.requestLocationUpdates(
                LocationManager.NETWORK_PROVIDER, 3000L, 10f, locationListener)
        } catch (e: Exception) {
            DiagnosticLog.log("GPS", "Error: ${e.message}")
        }
    }

    // ── Persistence ────────────────────────────────────────────────────────

    private fun saveData() {
        getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putLong(PREF_STEPS,       currentSteps)
            .putLong(PREF_TIME,        elapsedMs)
            .putLong(PREF_ACTIVE_TIME, activeMs)
            .putLong(PREF_COUNTER_VAL, lastCounterValue)  // raw counter value at stop
            .apply()
        DiagnosticLog.log("SAVE",
            "steps=$currentSteps elapsed=$elapsedMs active=$activeMs counter=$lastCounterValue")
    }

    private fun saveSession() {
        if (currentSteps < 10) {
            DiagnosticLog.log("SAVE", "Skipped — $currentSteps steps < 10")
            return
        }
        val stride   = UserPrefs.getStrideM(this)
        val distKm   = currentSteps * stride / 1000.0
        val calories = UserPrefs.calcCalories(this, currentSteps)
        val type     = if (currentActivity.contains("Run")) "Run" else "Walk"
        SessionManager.save(this, Session(
            steps        = currentSteps,
            distanceKm   = distKm,
            durationMs   = elapsedMs,
            calories     = calories,
            activityType = type,
            route        = routePoints.toList()
        ))
        DiagnosticLog.log("SAVE",
            "Session: $currentSteps steps ${"%.2f".format(distKm)}km ${calories}kcal")
    }

    // ── Helpers ────────────────────────────────────────────────────────────

    private fun pruneStepTimestamps() {
        val cutoff = SystemClock.elapsedRealtime() - CADENCE_WINDOW
        stepTimestamps.removeAll { it < cutoff }
        if (stepTimestamps.size > 100) stepTimestamps.removeAt(0)
    }

    private fun broadcastUpdate() {
        LocalBroadcastManager.getInstance(this).sendBroadcast(
            Intent(ACTION_UPDATE).apply {
                putExtra(EXTRA_STEPS, currentSteps)
                putExtra(EXTRA_TIME, elapsedMs)
                putExtra(EXTRA_ACTIVE_TIME, activeMs)
                putExtra(EXTRA_IN_VEHICLE, isInVehicle)
                putExtra(EXTRA_ACTIVITY, currentActivity)
            }
        )
    }

    private fun updateNotification() {
        (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
            .notify(NOTIFICATION_ID, buildNotification(currentSteps, formatTime(elapsedMs), isInVehicle))
    }

    private fun buildNotification(steps: Long, time: String, inVehicle: Boolean): Notification {
        val text = if (inVehicle) "🚗 Vehicle — paused  |  ⏱ $time"
                   else "🚶 $steps steps  |  ⏱ $time"
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Step Tracker  •  $currentActivity")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentIntent(
                PendingIntent.getActivity(this, 0,
                    Intent(this, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP },
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            )
            .setOngoing(true).setSilent(true).build()
    }

    private fun createNotificationChannel() {
        val ch = NotificationChannel(CHANNEL_ID, "Step Counter", NotificationManager.IMPORTANCE_LOW)
            .apply { description = "Background step tracking"; setShowBadge(false); enableVibration(false) }
        (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
            .createNotificationChannel(ch)
    }

    fun formatTime(ms: Long): String {
        val s = (ms / 1000) % 60
        val m = (ms / 60000) % 60
        val h = ms / 3600000
        return "%02d:%02d:%02d".format(h, m, s)
    }

    private fun cleanup() {
        try { sensorManager.unregisterListener(this) }           catch (_: Exception) {}
        try { locationManager?.removeUpdates(locationListener) } catch (_: Exception) {}
        try { handler.removeCallbacks(timerRunnable) }           catch (_: Exception) {}
        try { if (wakeLock?.isHeld == true) wakeLock?.release() } catch (_: Exception) {}
        DiagnosticLog.log("SERVICE", "Cleanup done")
    }
}