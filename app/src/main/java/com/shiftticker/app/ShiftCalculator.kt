package com.shiftticker.app

import java.util.Locale

data class ShiftSnapshot(
    val totalDollars: Double,
    val formattedAmount: String,
    val isOvertime: Boolean,
    val isOnBreak: Boolean,
    val currentHourlyRate: Double,
    val paidElapsedFormatted: String,
    val breakFormatted: String
)

object ShiftCalculator {
    fun calculate(
        elapsedMillis: Long,
        unpaidBreakMillis: Long = 0L,
        baseRateHourly: Double = 16.50,
        overtimeMultiplier: Double = 1.5,
        overtimeAfterHours: Double = 8.0,
        forceOvertime: Boolean = false,
        isOnBreak: Boolean = false
    ): ShiftSnapshot {
        val safeElapsed = elapsedMillis.coerceAtLeast(0L)
        val safeBreak = unpaidBreakMillis.coerceAtLeast(0L)
        val paidMillis = (safeElapsed - safeBreak).coerceAtLeast(0L)
        val paidHours = paidMillis / 3_600_000.0
        val otRate = baseRateHourly * overtimeMultiplier

        val (earned, inOvertime) = when {
            forceOvertime -> {
                (paidHours * otRate) to true
            }
            overtimeAfterHours > 0.0 && paidHours > overtimeAfterHours -> {
                val regularPay = overtimeAfterHours * baseRateHourly
                val otHours = paidHours - overtimeAfterHours
                (regularPay + otHours * otRate) to true
            }
            else -> {
                (paidHours * baseRateHourly) to false
            }
        }

        return ShiftSnapshot(
            totalDollars = earned,
            formattedAmount = String.format(Locale.US, "+$%.2f", earned),
            isOvertime = inOvertime,
            isOnBreak = isOnBreak,
            currentHourlyRate = if (inOvertime) otRate else baseRateHourly,
            paidElapsedFormatted = formatDuration(paidMillis),
            breakFormatted = formatDuration(safeBreak)
        )
    }

    private fun formatDuration(millis: Long): String {
        val totalSeconds = millis / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
    }
}
