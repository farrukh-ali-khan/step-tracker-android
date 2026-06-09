package com.example.steptracker

import android.content.Context

object UserPrefs {
    private const val PREFS = "UserProfile"

    // ── Stride ───────────────────────────────────────────────────────────────
    fun getStrideM(ctx: Context): Double =
        ctx.prefs().getFloat("stride_m", 0.762f).toDouble()

    fun setStrideFromHeight(ctx: Context, heightCm: Int) {
        // stride ≈ height × 0.414 (scientific average)
        val stride = (heightCm / 100.0) * 0.414
        ctx.prefs().edit().putFloat("stride_m", stride.toFloat()).apply()
    }

    fun setStrideDirect(ctx: Context, strideM: Float) =
        ctx.prefs().edit().putFloat("stride_m", strideM).apply()

    // ── Weight ───────────────────────────────────────────────────────────────
    fun getWeightKg(ctx: Context): Float =
        ctx.prefs().getFloat("weight_kg", 70f)

    fun setWeightKg(ctx: Context, kg: Float) =
        ctx.prefs().edit().putFloat("weight_kg", kg).apply()

    // ── GPS Route toggle (default OFF — battery saving) ───────────────────
    fun isGpsRouteEnabled(ctx: Context): Boolean =
        ctx.prefs().getBoolean("gps_route_enabled", false)

    fun setGpsRouteEnabled(ctx: Context, on: Boolean) =
        ctx.prefs().edit().putBoolean("gps_route_enabled", on).apply()

    // ── Calories — weight + distance based (accurate) ────────────────────
    fun calcCalories(ctx: Context, steps: Long): Int {
        val weight = getWeightKg(ctx)
        val stride = getStrideM(ctx)
        val distKm = steps * stride / 1000.0
        return (distKm * weight * 0.9).toInt()
    }

    private fun Context.prefs() =
        getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}