package com.shiftticker.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShiftCalculatorTest {

    @Test
    fun baseRate_oneHour_is1650() {
        val snap = ShiftCalculator.calculate(elapsedMillis = 3_600_000L)
        assertEquals(16.50, snap.totalDollars, 0.001)
        assertEquals("+$16.50", snap.formattedAmount)
        assertFalse(snap.isOvertime)
    }

    @Test
    fun unpaidBreak_deductedBeforePayAndOvertime() {
        // 8.5h on clock with 30m unpaid meal = 8.0h paid = $132.00 (no OT yet)
        val snap = ShiftCalculator.calculate(
            elapsedMillis = (8.5 * 3_600_000L).toLong(),
            unpaidBreakMillis = 30 * 60_000L
        )
        assertEquals(132.00, snap.totalDollars, 0.001)
        assertEquals("+$132.00", snap.formattedAmount)
        assertFalse(snap.isOvertime)
        assertEquals("08:00:00", snap.paidElapsedFormatted)
    }

    @Test
    fun overtimeAfter8PaidHours_adds50Percent() {
        // 10.5h on clock with 30m unpaid meal = 10h paid -> 8h @ $16.50 + 2h @ $24.75 = $181.50
        val snap = ShiftCalculator.calculate(
            elapsedMillis = (10.5 * 3_600_000L).toLong(),
            unpaidBreakMillis = 30 * 60_000L
        )
        assertEquals(181.50, snap.totalDollars, 0.001)
        assertEquals("+$181.50", snap.formattedAmount)
        assertTrue(snap.isOvertime)
        assertEquals(24.75, snap.currentHourlyRate, 0.001)
    }

    @Test
    fun forceOvertime_uses2475FromStart() {
        val snap = ShiftCalculator.calculate(elapsedMillis = 3_600_000L, forceOvertime = true)
        assertEquals(24.75, snap.totalDollars, 0.001)
        assertEquals("+$24.75", snap.formattedAmount)
        assertTrue(snap.isOvertime)
    }

    @Test
    fun ongoingBreakFreezesPaidTimeAndEarnings() {
        val before = ShiftCalculator.calculate(elapsedMillis = 9 * 3_600_000L)
        val during = ShiftCalculator.calculate(
            elapsedMillis = 9 * 3_600_000L + 900_000L,
            unpaidBreakMillis = 900_000L,
            isOnBreak = true
        )
        assertEquals(before.totalDollars, during.totalDollars, 0.001)
        assertEquals(before.paidElapsedFormatted, during.paidElapsedFormatted)
        assertEquals("00:15:00", during.breakFormatted)
        assertTrue(during.isOnBreak)
    }

    @Test
    fun fixedDeductionLargerThanElapsedDoesNotCreateNegativePay() {
        val snap = ShiftCalculator.calculate(elapsedMillis = 60_000L, unpaidBreakMillis = 1_800_000L)
        assertEquals("+$0.00", snap.formattedAmount)
        assertEquals("00:00:00", snap.paidElapsedFormatted)
    }

    @Test
    fun zeroOvertimeThresholdDisablesAutomaticOvertime() {
        val snap = ShiftCalculator.calculate(elapsedMillis = 10 * 3_600_000L, overtimeAfterHours = 0.0)
        assertEquals(165.00, snap.totalDollars, 0.001)
        assertFalse(snap.isOvertime)
    }

}
