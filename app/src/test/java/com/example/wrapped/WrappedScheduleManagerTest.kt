package com.example.wrapped

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDateTime

class WrappedScheduleManagerTest {

    @Before
    fun setup() {
        WrappedScheduleManager.resetClockAnchorForTests()
    }

    @After
    fun tearDown() {
        WrappedScheduleManager.resetClockAnchorForTests()
    }

    private fun dhakaEpoch(year: Int, month: Int, day: Int, hour: Int = 0, minute: Int = 0): Long {
        return LocalDateTime.of(year, month, day, hour, minute)
            .atZone(WrappedScheduleManager.DHAKA_ZONE)
            .toInstant()
            .toEpochMilli()
    }

    @Test
    fun quarterlyWindowsQ1Q2Q3ActiveForSevenDaysAndExpireOnEighthAsiaDhaka() {
        // Q1 2026: data Jan 1 .. Apr 1; active Apr 1 .. Apr 7; expires Apr 8 00:00
        val apr1 = dhakaEpoch(2026, 4, 1, 0, 1)
        val sApr1 = WrappedScheduleManager.getPublicationStatus(apr1)
        assertNotNull(sApr1.activeQuarterly)
        assertEquals("2026-Q1", sApr1.activeQuarterly!!.periodKey)
        assertEquals(1, sApr1.activeQuarterly!!.periodQuarter)
        assertEquals(7, sApr1.activeQuarterly!!.daysRemaining)
        assertTrue(sApr1.isAnyWrappedAvailable)

        val apr7Late = dhakaEpoch(2026, 4, 7, 23, 59)
        val sApr7 = WrappedScheduleManager.getPublicationStatus(apr7Late)
        assertNotNull(sApr7.activeQuarterly)
        assertEquals(1, sApr7.activeQuarterly!!.daysRemaining)

        val apr8 = dhakaEpoch(2026, 4, 8, 0, 0)
        val sApr8 = WrappedScheduleManager.getPublicationStatus(apr8)
        assertNull(sApr8.activeQuarterly)
        assertFalse(sApr8.isAnyWrappedAvailable)
        assertTrue(sApr8.latestDueQuarterly.isArchivedNow)

        // Q2 2026: active Jul 1 .. Jul 7; expires Jul 8 00:00
        val jul3 = dhakaEpoch(2026, 7, 3, 15, 0)
        val sJul3 = WrappedScheduleManager.getPublicationStatus(jul3)
        assertEquals("2026-Q2", sJul3.activeQuarterly?.periodKey)
        assertEquals(2, sJul3.activeQuarterly?.periodQuarter)
        assertTrue(sJul3.isAnyWrappedAvailable)

        val jul8 = dhakaEpoch(2026, 7, 8, 0, 0)
        assertFalse(WrappedScheduleManager.getPublicationStatus(jul8).isAnyWrappedAvailable)

        // Q3 2026: active Oct 1 .. Oct 7; expires Oct 8 00:00
        val oct5 = dhakaEpoch(2026, 10, 5, 12, 0)
        val sOct5 = WrappedScheduleManager.getPublicationStatus(oct5)
        assertEquals("2026-Q3", sOct5.activeQuarterly?.periodKey)
        assertEquals(3, sOct5.activeQuarterly?.periodQuarter)
        assertTrue(sOct5.isAnyWrappedAvailable)

        val oct8 = dhakaEpoch(2026, 10, 8, 0, 0)
        assertFalse(WrappedScheduleManager.getPublicationStatus(oct8).isAnyWrappedAvailable)
    }

    @Test
    fun q4HasNoSeparateQuarterlyWrappedAndNovDecHaveNoActiveWindow() {
        for (date in listOf(
            dhakaEpoch(2026, 10, 15, 12, 0),
            dhakaEpoch(2026, 11, 1, 0, 5),
            dhakaEpoch(2026, 12, 1, 0, 0),
            dhakaEpoch(2026, 12, 25, 20, 0),
            dhakaEpoch(2026, 12, 31, 23, 59)
        )) {
            val status = WrappedScheduleManager.getPublicationStatus(date)
            assertNull(status.activeQuarterly)
            assertNull(status.activeYearly)
            assertNull(status.activeWindow)
            assertFalse(status.isAnyWrappedAvailable)
        }

        val throwsOnQ4 = runCatching { WrappedScheduleManager.quarterlyWindowForQuarter(2026, 4) }.isFailure
        assertTrue("Q4 must never be constructible as a separate quarterly window", throwsOnQ4)
    }

    @Test
    fun yearlyWindowActiveJan1ThroughJan10AndExpiresJan11AsiaDhakaWithoutQuarterlyOverlap() {
        val dec31 = dhakaEpoch(2026, 12, 31, 23, 59)
        assertFalse(WrappedScheduleManager.getPublicationStatus(dec31).isAnyWrappedAvailable)

        // Jan 1 2027 00:00 Asia/Dhaka -> 2026 Yearly Wrapped ACTIVE (10 days), NO Quarterly overlap
        val jan1 = dhakaEpoch(2027, 1, 1, 0, 0)
        val sJan1 = WrappedScheduleManager.getPublicationStatus(jan1)
        assertNotNull(sJan1.activeYearly)
        assertNull(sJan1.activeQuarterly)
        assertEquals("2026", sJan1.activeYearly!!.periodKey)
        assertEquals(2026, sJan1.activeYearly!!.periodYear)
        assertEquals(10, sJan1.activeYearly!!.daysRemaining)
        assertEquals(dhakaEpoch(2026, 1, 1, 0, 0), sJan1.activeYearly!!.windowStartEpochMs)
        assertEquals(dhakaEpoch(2027, 1, 1, 0, 0), sJan1.activeYearly!!.windowEndEpochMs)

        // Jan 10 2027 23:59 -> still active (1 day left)
        val jan10 = dhakaEpoch(2027, 1, 10, 23, 59)
        val sJan10 = WrappedScheduleManager.getPublicationStatus(jan10)
        assertNotNull(sJan10.activeYearly)
        assertEquals(1, sJan10.activeYearly!!.daysRemaining)

        // Jan 11 2027 00:00 -> expired immediately!
        val jan11 = dhakaEpoch(2027, 1, 11, 0, 0)
        val sJan11 = WrappedScheduleManager.getPublicationStatus(jan11)
        assertNull(sJan11.activeYearly)
        assertFalse(sJan11.isAnyWrappedAvailable)
        assertTrue(sJan11.latestDueYearly.isArchivedNow)
        assertEquals("2026", sJan11.latestDueYearly.periodKey)
    }

    @Test
    fun monotonicServerClockDefeatsLocalDeviceClockTampering() {
        var elapsedMs = 10_000L
        var manipulatedDeviceWallMs = dhakaEpoch(2026, 5, 20, 12, 0)
        WrappedScheduleManager.elapsedRealtimeProvider = { elapsedMs }
        WrappedScheduleManager.wallClockProvider = { manipulatedDeviceWallMs }

        // Server says true time is Apr 15, 2026 (inactive)
        val apr15 = dhakaEpoch(2026, 4, 15, 12, 0)
        WrappedScheduleManager.syncServerTime(apr15)
        assertTrue(WrappedScheduleManager.isServerTimeSynced())

        // User sets phone clock back to Jan 3, 2026 (which looks like an active Yearly window!)
        manipulatedDeviceWallMs = dhakaEpoch(2026, 1, 3, 12, 0)
        elapsedMs += 60_000L

        // Authoritative time only advanced 60s from Apr 15 -> still inactive!
        val status = WrappedScheduleManager.getPublicationStatus()
        assertFalse(status.isAnyWrappedAvailable)
        assertTrue(status.isServerTimeVerified)
        assertEquals(apr15 + 60_000L, status.serverNowEpochMs)
        assertFalse(WrappedScheduleManager.isWindowAccessibleNow(WrappedScheduleManager.yearlyWindowForYear(2025)))
    }
}
