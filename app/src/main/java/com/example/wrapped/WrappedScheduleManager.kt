package com.example.wrapped

import android.os.SystemClock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * Deterministic Asia/Dhaka schedule & strict availability calculator for Glass Music Wrapped.
 *
 * Schedule Rules (Asia/Dhaka, UTC+6):
 * - Yearly Wrapped for calendar year Y:
 *     - Data range: Jan 1 Y 00:00:00 -> Jan 1 (Y+1) 00:00:00 Asia/Dhaka
 *     - Published: Jan 1 (Y+1) 00:00:00 Asia/Dhaka
 *     - Active: Jan 1 (Y+1) through Jan 10 (Y+1) inclusive
 *     - Expires: Jan 11 (Y+1) 00:00:00 Asia/Dhaka onward (zero archive access)
 * - Quarterly Wrapped (Q1, Q2, Q3 only — Q4 has no separate Quarterly Wrapped):
 *     - Q1 (Jan 1 .. Mar 31 Y): Published Apr 1 Y 00:00, Active Apr 1..7, Expires Apr 8 Y 00:00
 *     - Q2 (Apr 1 .. Jun 30 Y): Published Jul 1 Y 00:00, Active Jul 1..7, Expires Jul 8 Y 00:00
 *     - Q3 (Jul 1 .. Sep 30 Y): Published Oct 1 Y 00:00, Active Oct 1..7, Expires Oct 8 Y 00:00
 *     - Q4 (Oct 1 .. Dec 31 Y): Covered by Yearly Wrapped (Jan 1..10). Never published separately.
 *
 * Anti-clock-tampering:
 * - Once [syncServerTime] receives `server_now_epoch_ms` from Supabase, subsequent window
 *   checks advance monotonically from the server timestamp via `SystemClock.elapsedRealtime()`.
 */
object WrappedScheduleManager {
    val DHAKA_ZONE: ZoneId = ZoneId.of("Asia/Dhaka")

    @Volatile
    private var serverTimeBaseEpochMs: Long? = null

    @Volatile
    private var serverTimeBaseElapsedMs: Long? = null

    internal var elapsedRealtimeProvider: () -> Long = { SystemClock.elapsedRealtime() }
    internal var wallClockProvider: () -> Long = { System.currentTimeMillis() }

    fun syncServerTime(serverEpochMs: Long) {
        if (serverEpochMs <= 1_600_000_000_000L) return
        serverTimeBaseEpochMs = serverEpochMs
        serverTimeBaseElapsedMs = elapsedRealtimeProvider()
    }

    fun isServerTimeSynced(): Boolean =
        serverTimeBaseEpochMs != null && serverTimeBaseElapsedMs != null

    fun currentAuthoritativeEpochMs(): Long {
        val baseServer = serverTimeBaseEpochMs
        val baseElapsed = serverTimeBaseElapsedMs
        return if (baseServer != null && baseElapsed != null) {
            val delta = (elapsedRealtimeProvider() - baseElapsed).coerceAtLeast(0L)
            baseServer + delta
        } else {
            wallClockProvider()
        }
    }

    fun resetClockAnchorForTests() {
        serverTimeBaseEpochMs = null
        serverTimeBaseElapsedMs = null
        elapsedRealtimeProvider = { SystemClock.elapsedRealtime() }
        wallClockProvider = { System.currentTimeMillis() }
    }

    fun nowDhaka(epochMs: Long = currentAuthoritativeEpochMs()): ZonedDateTime =
        Instant.ofEpochMilli(epochMs).atZone(DHAKA_ZONE)

    fun quarterlyWindowForQuarter(
        dataYear: Int,
        quarter: Int,
        nowEpochMs: Long = currentAuthoritativeEpochMs()
    ): WrappedWindowInfo {
        require(quarter in 1..3) {
            "Quarterly Wrapped is only defined for Q1, Q2, and Q3 (Q4 is covered by Yearly Wrapped)."
        }
        val startMonth = (quarter - 1) * 3 + 1
        val dataStartDate = LocalDate.of(dataYear, startMonth, 1)
        val releaseStartDate = dataStartDate.plusMonths(3)
        val windowStart = dataStartDate.atStartOfDay(DHAKA_ZONE)
        val windowEnd = releaseStartDate.atStartOfDay(DHAKA_ZONE)
        val publishedAt = releaseStartDate.atStartOfDay(DHAKA_ZONE)
        val expiresAt = releaseStartDate.withDayOfMonth(8).atStartOfDay(DHAKA_ZONE)

        val subtitle = when (quarter) {
            1 -> "Quarterly Recap • Jan – Mar $dataYear"
            2 -> "Quarterly Recap • Apr – Jun $dataYear"
            else -> "Quarterly Recap • Jul – Sep $dataYear"
        }

        return buildWindowInfo(
            periodType = WrappedPeriodType.QUARTERLY,
            periodKey = "$dataYear-Q$quarter",
            periodYear = dataYear,
            periodMonth = quarter,
            periodQuarter = quarter,
            displayTitle = "Q$quarter $dataYear Wrapped",
            subtitle = subtitle,
            windowStart = windowStart,
            windowEnd = windowEnd,
            publishedAt = publishedAt,
            expiresAt = expiresAt,
            nowEpochMs = nowEpochMs
        )
    }

    fun yearlyWindowForYear(
        recapYear: Int,
        nowEpochMs: Long = currentAuthoritativeEpochMs()
    ): WrappedWindowInfo {
        val windowStart = LocalDate.of(recapYear, 1, 1).atStartOfDay(DHAKA_ZONE)
        val nextYearJan1 = LocalDate.of(recapYear + 1, 1, 1).atStartOfDay(DHAKA_ZONE)
        val publishedAt = nextYearJan1
        val expiresAt = LocalDate.of(recapYear + 1, 1, 11).atStartOfDay(DHAKA_ZONE)

        return buildWindowInfo(
            periodType = WrappedPeriodType.YEARLY,
            periodKey = recapYear.toString(),
            periodYear = recapYear,
            periodMonth = null,
            periodQuarter = null,
            displayTitle = "$recapYear Wrapped",
            subtitle = "Year in Music • Jan 1 – Dec 31, $recapYear",
            windowStart = windowStart,
            windowEnd = nextYearJan1,
            publishedAt = publishedAt,
            expiresAt = expiresAt,
            nowEpochMs = nowEpochMs
        )
    }

    fun isWindowAccessibleNow(
        window: WrappedWindowInfo,
        nowEpochMs: Long = currentAuthoritativeEpochMs()
    ): Boolean {
        val canonical = when (window.periodType) {
            WrappedPeriodType.YEARLY -> yearlyWindowForYear(window.periodYear, nowEpochMs)
            WrappedPeriodType.QUARTERLY -> {
                val q = window.periodQuarter ?: window.periodMonth ?: return false
                if (q !in 1..3) return false
                quarterlyWindowForQuarter(window.periodYear, q, nowEpochMs)
            }
            @Suppress("DEPRECATION")
            WrappedPeriodType.MONTHLY -> return false
        }
        return canonical.isActiveNow && nowEpochMs in canonical.publishedAtEpochMs until canonical.expiresAtEpochMs
    }

    fun getPublicationStatus(
        nowEpochMs: Long = currentAuthoritativeEpochMs(),
        isServerTimeVerified: Boolean = isServerTimeSynced()
    ): WrappedPublicationStatus {
        val dhakaNow = nowDhaka(nowEpochMs)
        val y = dhakaNow.year
        val m = dhakaNow.monthValue

        // Yearly Wrapped for calendar year (y - 1) is published Jan 1 y 00:00 and expires Jan 11 y 00:00.
        val latestDueYearly = yearlyWindowForYear(y - 1, nowEpochMs)
        val activeYearly = if (latestDueYearly.isActiveNow) latestDueYearly else null

        // Quarterly Wrapped is strictly Q1 (Apr 1-7), Q2 (Jul 1-7), Q3 (Oct 1-7). Never Q4.
        val latestDueQuarterly = when {
            m in 1..3 -> quarterlyWindowForQuarter(y - 1, 3, nowEpochMs)
            m in 4..6 -> quarterlyWindowForQuarter(y, 1, nowEpochMs)
            m in 7..9 -> quarterlyWindowForQuarter(y, 2, nowEpochMs)
            else -> quarterlyWindowForQuarter(y, 3, nowEpochMs)
        }
        val activeQuarterly = if (latestDueQuarterly.isActiveNow) latestDueQuarterly else null

        val formatter = DateTimeFormatter.ofPattern("MMM dd, yyyy", Locale.ENGLISH)
        return WrappedPublicationStatus(
            activeQuarterly = activeQuarterly,
            activeYearly = activeYearly,
            latestDueQuarterly = latestDueQuarterly,
            latestDueYearly = latestDueYearly,
            dhakaNowDisplay = dhakaNow.format(formatter),
            serverNowEpochMs = nowEpochMs,
            isServerTimeVerified = isServerTimeVerified
        )
    }

    private fun buildWindowInfo(
        periodType: WrappedPeriodType,
        periodKey: String,
        periodYear: Int,
        periodMonth: Int?,
        periodQuarter: Int?,
        displayTitle: String,
        subtitle: String,
        windowStart: ZonedDateTime,
        windowEnd: ZonedDateTime,
        publishedAt: ZonedDateTime,
        expiresAt: ZonedDateTime,
        nowEpochMs: Long
    ): WrappedWindowInfo {
        val pubMs = publishedAt.toInstant().toEpochMilli()
        val expMs = expiresAt.toInstant().toEpochMilli()
        val isActive = nowEpochMs in pubMs until expMs
        val isArchived = nowEpochMs >= expMs
        val daysLeft = if (isActive) {
            val nowDate = nowDhaka(nowEpochMs).toLocalDate()
            val lastActiveDate = expiresAt.toLocalDate().minusDays(1)
            (ChronoUnit.DAYS.between(nowDate, lastActiveDate).toInt() + 1).coerceAtLeast(1)
        } else {
            0
        }
        return WrappedWindowInfo(
            periodType = periodType,
            periodKey = periodKey,
            periodYear = periodYear,
            periodMonth = periodMonth,
            displayTitle = displayTitle,
            subtitle = subtitle,
            windowStartEpochMs = windowStart.toInstant().toEpochMilli(),
            windowEndEpochMs = windowEnd.toInstant().toEpochMilli(),
            publishedAtEpochMs = pubMs,
            expiresAtEpochMs = expMs,
            isActiveNow = isActive,
            isArchivedNow = isArchived,
            daysRemaining = daysLeft,
            periodQuarter = periodQuarter
        )
    }
}
