# 📱 Step Tracker — Android Pedometer App

A clean, accurate, battery-efficient step counter app for Android.
Built for personal use. Works offline — no internet required for step counting.

---

## ✨ Features

| Feature              | Details                                                                                             |
| -------------------- | --------------------------------------------------------------------------------------------------- |
| 🚶 Step Counting     | Hardware `TYPE_STEP_COUNTER` (primary) + `TYPE_STEP_DETECTOR` (instant UI) + Accelerometer fallback |
| ⏱ Timer              | Total time + Active time (vehicle pause excluded)                                                   |
| 📍 Distance          | User height-based stride estimation                                                                 |
| 🔥 Calories          | Weight-based MET formula                                                                            |
| ⚡ Pace              | min/km (active time only — pauses excluded)                                                         |
| 🎯 Daily Goal        | Configurable step goal with color-coded progress bar                                                |
| 🚗 Vehicle Detection | GPS speed-based auto-pause (>25 km/h)                                                               |
| 🗺️ GPS Route Map     | Optional route recording via OpenStreetMap (offline-capable)                                        |
| 📊 Session History   | Last 10 sessions with delete option                                                                 |
| 🔍 Diagnostic Log    | Real-time sensor/GPS/step events — exportable as .txt                                               |
| ⏸ Stop & Resume      | Stop saves data, Start resumes from same point                                                      |
| 💾 Persist on Close  | Data survives app close/reopen                                                                      |

---

## 📱 Requirements

- Android **8.0+** (API 26)
- `TYPE_STEP_DETECTOR` sensor recommended (falls back to accelerometer)
- GPS optional (only needed for route map)
- No internet required for step counting

---

## 🏗️ Tech Stack

Language : Kotlin
Min SDK : API 26 (Android 8.0)
Target SDK : API 34 (Android 14)
Sensors : TYPE_STEP_COUNTER + TYPE_STEP_DETECTOR + Accelerometer fallback
Maps : OSMDroid (OpenStreetMap — no API key needed)
Persistence : SharedPreferences + Gson
Service : Foreground Service + WakeLock

---

## 🚀 Build & Install

### Requirements

- Android Studio Koala 2024.1.1+
- JDK 17
- Android SDK 34

### Clone

```bash
git clone https://github.com/YOUR_USERNAME/step-tracker-android.git
cd step-tracker-android
```

### Build Debug APK

```bash
./gradlew clean assembleDebug
```

### Install on Device

```bash
adb install app/build/outputs/apk/debug/app-debug.apk
```

---

## 📂 Project Structure

app/src/main/java/com/example/steptracker/
├── StepCounterService.kt # Core: sensor, step counting, GPS, background service
├── MainActivity.kt # UI: start/stop, stats display, profile
├── UserPrefs.kt # User profile: height, weight, stride, GPS toggle
├── SessionManager.kt # Session history persistence (Gson)
├── DiagnosticLog.kt # Real-time event logger
├── DiagnosticActivity.kt # Log viewer with export
├── HistoryActivity.kt # Session history with delete
└── MapActivity.kt # GPS route map (OSMDroid)
res/layout/
├── activity_main.xml
├── activity_history.xml
├── activity_diagnostic.xml
└── activity_map.xml

---

## ⚙️ Sensor Strategy

1st Priority → TYPE_STEP_COUNTER (hardware cumulative, most accurate)

- TYPE_STEP_DETECTOR (instant per-step UI feedback)
  2nd Priority → TYPE_STEP_DETECTOR (if no counter available)
  3rd Priority → Accelerometer (fallback — peak detection algorithm)

---

## 🔑 Permissions

```xml
ACTIVITY_RECOGNITION      — step counting (Android 10+)
ACCESS_FINE_LOCATION      — GPS route + vehicle detection
FOREGROUND_SERVICE_HEALTH — background step counting
WAKE_LOCK                 — keep CPU awake when screen off
POST_NOTIFICATIONS        — foreground service notification
INTERNET                  — OSMDroid map tiles (optional)
```

---

## 📊 How Vehicle Detection Works

GPS speed is monitored every 2 seconds.
If speed > 25 km/h → step counting paused automatically.
When speed drops below 25 km/h → counting resumes.
Vehicle pause time is excluded from active time and pace calculations.

---

## 🤝 Usage

1. Open app → grant permissions when asked
2. Tap **👤 Profile** → enter height & weight for accurate distance/calories
3. Tap **▶ START** to begin tracking
4. Minimize app — tracking continues in background
5. Tap **⏹ STOP** to pause (data saved)
6. Tap **▶ START** again → auto-resumes from last position
7. Tap **RESET** → clears all data for fresh session
8. Enable **🗺️ GPS Route** toggle for route recording (battery note: GPS uses extra battery)

---

## 📄 License

MIT License — free to use, modify, and distribute.

---

_Built with ❤️ for personal fitness tracking._---

## 🔑 Permissions

```xml
ACTIVITY_RECOGNITION      — step counting (Android 10+)
ACCESS_FINE_LOCATION      — GPS route + vehicle detection
FOREGROUND_SERVICE_HEALTH — background step counting
WAKE_LOCK                 — keep CPU awake when screen off
POST_NOTIFICATIONS        — foreground service notification
INTERNET                  — OSMDroid map tiles (optional)
```

---

## 📊 How Vehicle Detection Works

GPS speed is monitored every 2 seconds.
If speed > 25 km/h → step counting paused automatically.
When speed drops below 25 km/h → counting resumes.
Vehicle pause time is excluded from active time and pace calculations.

---

## 🤝 Usage

1. Open app → grant permissions when asked
2. Tap **👤 Profile** → enter height & weight for accurate distance/calories
3. Tap **▶ START** to begin tracking
4. Minimize app — tracking continues in background
5. Tap **⏹ STOP** to pause (data saved)
6. Tap **▶ START** again → auto-resumes from last position
7. Tap **RESET** → clears all data for fresh session
8. Enable **🗺️ GPS Route** toggle for route recording (battery note: GPS uses extra battery)

---

## 📄 License

MIT License — free to use, modify, and distribute.

---
