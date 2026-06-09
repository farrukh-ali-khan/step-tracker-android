package com.example.steptracker

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.text.SimpleDateFormat
import java.util.*

data class GpsPoint(val lat: Double, val lon: Double)

data class Session(
    val id: Long           = System.currentTimeMillis(),
    val date: String       = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault()).format(Date()),
    val steps: Long        = 0L,
    val distanceKm: Double = 0.0,
    val durationMs: Long   = 0L,
    val calories: Int      = 0,
    val activityType: String = "Walk",
    val route: List<GpsPoint> = emptyList()
)

object SessionManager {
    private const val PREFS = "SessionHistory"
    private const val KEY   = "sessions"
    private const val MAX   = 10          // increased to 10
    private val gson        = Gson()

    fun save(ctx: Context, session: Session) {
        val list = getAll(ctx).toMutableList()
        list.add(0, session)
        if (list.size > MAX) list.removeAt(list.size - 1)
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY, gson.toJson(list)).apply()
    }

    fun getAll(ctx: Context): List<Session> {
        val json = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY, null) ?: return emptyList()
        return try {
            val type = object : TypeToken<List<Session>>() {}.type
            gson.fromJson(json, type) ?: emptyList()
        } catch (e: Exception) { emptyList() }
    }

    // Delete one session by ID
    fun deleteById(ctx: Context, id: Long) {
        val list = getAll(ctx).toMutableList()
        list.removeAll { it.id == id }
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY, gson.toJson(list)).apply()
    }

    // Delete ALL sessions
    fun deleteAll(ctx: Context) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().remove(KEY).apply()
    }
}