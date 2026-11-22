package com.shiftticker.app

import android.content.Context

class ShiftPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("shift_ticker_prefs", Context.MODE_PRIVATE)

    val isClockedIn: Boolean
        get() = prefs.getBoolean("is_clocked_in", false)

    private val clockInEpochMs: Long
        get() = prefs.getLong("clock_in_epoch_ms", 0L)

    val isOnBreak: Boolean
        get() = prefs.getBoolean("is_on_break", false)

    private val breakStartEpochMs: Long
        get() = prefs.getLong("break_start_epoch_ms", 0L)

    private val accumulatedBreakMs: Long
        get() = prefs.getLong("accumulated_break_ms", 0L)

    var autoDeductMealMinutes: Int
        get() = prefs.getInt("auto_deduct_meal_minutes", 0).coerceIn(0, 180)
        set(value) = prefs.edit().putInt("auto_deduct_meal_minutes", value.coerceIn(0, 180)).apply()

    var baseRate: Double
        get() = prefs.getFloat("base_rate", 16.50f).toDouble()
        set(value) = prefs.edit().putFloat("base_rate", value.toFloat()).apply()

    val otMultiplier = 1.5

    var otThresholdHours: Double
        get() = prefs.getFloat("ot_threshold_hours", 8.0f).toDouble()
        set(value) = prefs.edit().putFloat("ot_threshold_hours", value.toFloat()).apply()

    var forceOvertime: Boolean
        get() = prefs.getBoolean("force_overtime", false)
        set(value) = prefs.edit().putBoolean("force_overtime", value).apply()

    var peekIntervalMinutes: Int
        get() = prefs.getInt("peek_interval_minutes", 15).coerceIn(1, 60)
        set(value) = prefs.edit().putInt("peek_interval_minutes", value.coerceIn(1, 60)).apply()

    var peekDurationSeconds: Int
        get() = prefs.getInt("peek_duration_seconds", 20).coerceIn(5, 60)
        set(value) = prefs.edit().putInt("peek_duration_seconds", value.coerceIn(5, 60)).apply()

    var textOpacity: Float
        get() = prefs.getFloat("text_opacity", 0.55f).coerceIn(0.15f, 1.0f)
        set(value) = prefs.edit().putFloat("text_opacity", value.coerceIn(0.15f, 1.0f)).apply()

    fun snapshot(preview: Boolean = false): ShiftSnapshot {
        val now = System.currentTimeMillis()
        val elapsed = when {
            isClockedIn -> now - clockInEpochMs
            preview -> 4_320_000L
            else -> 0L
        }
        val activeBreak = if (isOnBreak) (now - breakStartEpochMs).coerceAtLeast(0L) else 0L
        return ShiftCalculator.calculate(
            elapsedMillis = elapsed,
            unpaidBreakMillis = if (isClockedIn) {
                accumulatedBreakMs + activeBreak + autoDeductMealMinutes * 60_000L
            } else 0L,
            baseRateHourly = baseRate,
            overtimeMultiplier = otMultiplier,
            overtimeAfterHours = otThresholdHours,
            forceOvertime = forceOvertime && (isClockedIn || preview),
            isOnBreak = isOnBreak
        )
    }

    fun startShift() {
        if (isClockedIn) return
        prefs.edit()
            .putBoolean("is_clocked_in", true)
            .putLong("clock_in_epoch_ms", System.currentTimeMillis())
            .remove("is_on_break")
            .remove("break_start_epoch_ms")
            .remove("accumulated_break_ms")
            .apply()
    }

    fun startBreak() {
        if (!isClockedIn || isOnBreak) return
        prefs.edit()
            .putBoolean("is_on_break", true)
            .putLong("break_start_epoch_ms", System.currentTimeMillis())
            .apply()
    }

    fun endBreak() {
        if (!isClockedIn || !isOnBreak) return
        val duration = (System.currentTimeMillis() - breakStartEpochMs).coerceAtLeast(0L)
        prefs.edit()
            .remove("is_on_break")
            .remove("break_start_epoch_ms")
            .putLong("accumulated_break_ms", accumulatedBreakMs + duration)
            .apply()
    }

    fun resetShiftSession() {
        prefs.edit()
            .remove("is_clocked_in")
            .remove("clock_in_epoch_ms")
            .remove("is_on_break")
            .remove("break_start_epoch_ms")
            .remove("accumulated_break_ms")
            .apply()
    }
}
