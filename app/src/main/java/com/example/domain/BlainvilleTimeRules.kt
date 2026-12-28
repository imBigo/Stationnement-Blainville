package com.example.domain

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.Month
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

object BlainvilleTimeRules {

    val BLAINVILLE_ZONE: ZoneId = ZoneId.of("America/Toronto")
    val LOCALE_FR_CA: Locale = Locale.CANADA_FRENCH

    const val SEASON_START_MONTH = 11
    const val SEASON_START_DAY = 15
    const val SEASON_END_MONTH = 3
    const val SEASON_END_DAY = 21

    val RESTRICTION_START_TIME: LocalTime = LocalTime.MIDNIGHT
    val RESTRICTION_END_TIME: LocalTime = LocalTime.of(7, 0)
    val PUBLICATION_START_TIME: LocalTime = LocalTime.of(17, 0)

    const val DEFAULT_CHECK_HOUR = 17
    const val DEFAULT_CHECK_MINUTE = 5

    val RETRY_TIMES: List<LocalTime> = listOf(
        LocalTime.of(17, 15),
        LocalTime.of(17, 30),
        LocalTime.of(18, 0),
        LocalTime.of(18, 30),
        LocalTime.of(19, 0),
    )

    val FALLBACK_REMINDER_TIME: LocalTime = LocalTime.of(19, 2)
    private val CONNECTION_RETRY_SECONDS = listOf(10L, 20L, 40L, 60L, 120L, 300L)

    fun nowBlainville(): ZonedDateTime = ZonedDateTime.now(BLAINVILLE_ZONE)

    /**
     * Winter parking restrictions apply annually from November 15 through March 21 inclusive
     * on the actual restriction date (00:00 to 07:00).
     */
    fun isRestrictionDateInWinterSeason(restrictionDate: LocalDate): Boolean {
        val month = restrictionDate.monthValue
        val day = restrictionDate.dayOfMonth
        return when {
            month == SEASON_START_MONTH && day >= SEASON_START_DAY -> true
            month == 12 || month == 1 || month == 2 -> true
            month == SEASON_END_MONTH && day <= SEASON_END_DAY -> true
            else -> false
        }
    }

    /**
     * Returns true if a daily evening check on [checkDate] (at >= 17:00) corresponds to an
     * active winter restriction night ([checkDate] + 1 day is between Nov 15 and Mar 21 inclusive).
     * First evening check: Nov 14 -> for Nov 15.
     * Last evening check: Mar 20 -> for Mar 21.
     */
    fun isEveningCheckDateInSeason(checkDate: LocalDate): Boolean =
        isRestrictionDateInWinterSeason(checkDate.plusDays(1))

    /**
     * Returns the next November 15 winter season start date strictly after [fromDate]
     * (or Nov 15 of the same year when between Mar 22 and Nov 14).
     */
    fun nextSeasonStartDate(fromDate: LocalDate): LocalDate {
        val nov15ThisYear = LocalDate.of(fromDate.year, SEASON_START_MONTH, SEASON_START_DAY)
        return if (fromDate.isBefore(nov15ThisYear)) {
            nov15ThisYear
        } else {
            LocalDate.of(fromDate.year + 1, SEASON_START_MONTH, SEASON_START_DAY)
        }
    }

    /**
     * Determines the relevant restriction date and current phase for [now], always evaluated in
     * America/Toronto regardless of device timezone.
     */
    fun resolveNightContext(now: ZonedDateTime): NightContext {
        val local = now.withZoneSameInstant(BLAINVILLE_ZONE)
        val today = local.toLocalDate()
        val time = local.toLocalTime()

        return when {
            // 00:00 to 06:59: active overnight parking restriction for TODAY's date
            time.isBefore(RESTRICTION_END_TIME) -> {
                if (isRestrictionDateInWinterSeason(today)) {
                    NightContext(
                        evaluatedAt = local,
                        targetRestrictionDate = today,
                        phase = NightPhase.ACTIVE_NIGHT,
                    )
                } else {
                    NightContext(
                        evaluatedAt = local,
                        targetRestrictionDate = today,
                        phase = NightPhase.OFF_SEASON,
                        nextSeasonStartDate = nextSeasonStartDate(today),
                    )
                }
            }

            // 17:00 to 23:59: municipality publishes status for TOMORROW's 00:00-07:00 window
            !time.isBefore(PUBLICATION_START_TIME) -> {
                val tomorrow = today.plusDays(1)
                if (isRestrictionDateInWinterSeason(tomorrow)) {
                    NightContext(
                        evaluatedAt = local,
                        targetRestrictionDate = tomorrow,
                        phase = NightPhase.EVENING_PUBLISHED_WINDOW,
                    )
                } else {
                    NightContext(
                        evaluatedAt = local,
                        targetRestrictionDate = tomorrow,
                        phase = NightPhase.OFF_SEASON,
                        nextSeasonStartDate = nextSeasonStartDate(tomorrow),
                    )
                }
            }

            // 07:00 to 16:59: previous restriction ended; next publication expected at 17:00
            else -> {
                val tomorrow = today.plusDays(1)
                val todayInSeason = isRestrictionDateInWinterSeason(today)
                val tomorrowInSeason = isRestrictionDateInWinterSeason(tomorrow)
                if (tomorrowInSeason) {
                    NightContext(
                        evaluatedAt = local,
                        targetRestrictionDate = tomorrow,
                        phase = NightPhase.POST_WINDOW_WAITING_PUBLICATION,
                        previousEndedDate = if (todayInSeason) today else null,
                        expectedPublicationTime = ZonedDateTime.of(
                            today,
                            PUBLICATION_START_TIME,
                            BLAINVILLE_ZONE,
                        ),
                    )
                } else {
                    NightContext(
                        evaluatedAt = local,
                        targetRestrictionDate = tomorrow,
                        phase = NightPhase.OFF_SEASON,
                        nextSeasonStartDate = nextSeasonStartDate(today),
                        previousEndedDate = if (todayInSeason) today else null,
                    )
                }
            }
        }
    }

    /**
     * Resolves the most relevant calendar date to select when opening the History screen,
     * respecting America/Toronto timezone and December-to-January transitions:
     * - During active night (00:00–06:59, e.g., Dec 23 at 02:00): selects the current restriction date (Dec 23).
     * - During evening publication window (>= 17:00, e.g., Dec 22 at 18:15): selects the upcoming
     *   restriction date (Dec 23) if its official status is available; otherwise falls back to today (Dec 22).
     * - During daytime before publication (07:00–16:59) or off-season: selects today's date.
     */
    fun resolveDefaultHistoryDate(
        now: ZonedDateTime,
        confirmedDates: Set<LocalDate>,
    ): LocalDate {
        val localNow = now.withZoneSameInstant(BLAINVILLE_ZONE)
        val today = localNow.toLocalDate()
        val nightContext = resolveNightContext(localNow)
        return when (nightContext.phase) {
            NightPhase.ACTIVE_NIGHT -> nightContext.targetRestrictionDate
            NightPhase.EVENING_PUBLISHED_WINDOW -> {
                if (nightContext.targetRestrictionDate in confirmedDates) {
                    nightContext.targetRestrictionDate
                } else {
                    today
                }
            }
            NightPhase.POST_WINDOW_WAITING_PUBLICATION,
            NightPhase.OFF_SEASON,
            -> today
        }
    }

    /**
     * Clamps the user-configured daily check time so it is never earlier than 17:00.
     */
    fun clampCheckTime(hour: Int, minute: Int): LocalTime {
        val safeHour = hour.coerceIn(17, 23)
        val safeMinute = minute.coerceIn(0, 59)
        return LocalTime.of(safeHour, safeMinute)
    }

    /**
     * Calculates the next scheduled daily check in America/Toronto, respecting winter season
     * boundaries (Nov 14 through Mar 20 evening checks) and DST transitions accurately.
     */
    fun calculateNextDailyCheck(
        now: ZonedDateTime,
        checkHour: Int = DEFAULT_CHECK_HOUR,
        checkMinute: Int = DEFAULT_CHECK_MINUTE,
    ): ZonedDateTime {
        val localNow = now.withZoneSameInstant(BLAINVILLE_ZONE)
        val checkTime = clampCheckTime(checkHour, checkMinute)
        val today = localNow.toLocalDate()

        if (isEveningCheckDateInSeason(today)) {
            val todayCandidate = ZonedDateTime.of(today, checkTime, BLAINVILLE_ZONE)
            if (todayCandidate.isAfter(localNow)) {
                return todayCandidate
            }
        }

        val tomorrow = today.plusDays(1)
        if (isEveningCheckDateInSeason(tomorrow)) {
            return ZonedDateTime.of(tomorrow, checkTime, BLAINVILLE_ZONE)
        }

        // Otherwise jump cleanly to November 14 (evening before Nov 15) of the upcoming winter season
        val nov14ThisYear = LocalDate.of(today.year, SEASON_START_MONTH, SEASON_START_DAY - 1)
        val nextSeasonCheckDate = if (today.isBefore(nov14ThisYear)) {
            nov14ThisYear
        } else {
            LocalDate.of(today.year + 1, SEASON_START_MONTH, SEASON_START_DAY - 1)
        }
        return ZonedDateTime.of(nextSeasonCheckDate, checkTime, BLAINVILLE_ZONE)
    }

    /**
     * Computes exact delay duration from [now] to [target], never negative.
     */
    fun delayUntil(now: ZonedDateTime, target: ZonedDateTime): Duration {
        val duration = Duration.between(now.toInstant(), target.toInstant())
        return if (duration.isNegative) Duration.ZERO else duration
    }

    /**
     * Returns all scheduled retry slots (17:15, 17:30, 18:00, 18:30, 19:00) on the evening
     * preceding [targetRestrictionDate].
     */
    fun retrySlotsForRestrictionDate(targetRestrictionDate: LocalDate): List<ZonedDateTime> {
        val checkDate = targetRestrictionDate.minusDays(1)
        return RETRY_TIMES.map { slot ->
            ZonedDateTime.of(checkDate, slot, BLAINVILLE_ZONE)
        }
    }

    /**
     * Returns the next retry slot strictly after [now] (with a 30-second minimum lead buffer),
     * or null if all retry slots for [targetRestrictionDate] have passed.
     */
    fun nextRetrySlotAfter(
        now: ZonedDateTime,
        targetRestrictionDate: LocalDate,
    ): ZonedDateTime? {
        val threshold = now.withZoneSameInstant(BLAINVILLE_ZONE).plusSeconds(30)
        return retrySlotsForRestrictionDate(targetRestrictionDate)
            .firstOrNull { it.isAfter(threshold) }
    }

    /** An offline phone should not wait for the next municipal publication slot. */
    fun nextConnectionRetry(
        now: ZonedDateTime,
        targetDate: LocalDate,
        consecutiveRetries: Int,
    ): ZonedDateTime? {
        val night = resolveNightContext(now)
        if (night.targetRestrictionDate != targetDate ||
            (night.phase != NightPhase.EVENING_PUBLISHED_WINDOW && night.phase != NightPhase.ACTIVE_NIGHT)
        ) return null

        val index = consecutiveRetries.coerceIn(0, CONNECTION_RETRY_SECONDS.lastIndex)
        val candidate = night.evaluatedAt.plusSeconds(CONNECTION_RETRY_SECONDS[index])
        val nextSlot = nextRetrySlotAfter(now, targetDate)
        if (nextSlot != null) return minOf(candidate, nextSlot)

        // Also protect a user-selected check later than 19:00, without polling all night.
        if (consecutiveRetries >= CONNECTION_RETRY_SECONDS.lastIndex ||
            isRestrictionDateExpired(targetDate, candidate)
        ) return null
        return candidate
    }

    /**
     * Returns the independent local fallback reminder time (~19:02 America/Toronto) on the evening
     * preceding [targetRestrictionDate].
     */
    fun fallbackReminderTime(targetRestrictionDate: LocalDate): ZonedDateTime {
        val checkDate = targetRestrictionDate.minusDays(1)
        return ZonedDateTime.of(checkDate, FALLBACK_REMINDER_TIME, BLAINVILLE_ZONE)
    }

    /**
     * Returns true once the 00:00–07:00 overnight parking restriction window for [targetRestrictionDate]
     * has already ended (>= 07:00 America/Toronto on [targetRestrictionDate]).
     * Expired parking notifications must never be retried or sent.
     */
    fun isRestrictionDateExpired(
        targetRestrictionDate: LocalDate,
        now: ZonedDateTime = nowBlainville(),
    ): Boolean {
        val expirationInstant = ZonedDateTime.of(
            targetRestrictionDate,
            RESTRICTION_END_TIME,
            BLAINVILLE_ZONE,
        )
        return !now.withZoneSameInstant(BLAINVILLE_ZONE).isBefore(expirationInstant)
    }

    /**
     * Returns true if the app was opened after the scheduled daily check time during an active
     * evening/overnight window and we still lack a confirmed official status for tonight.
     */
    fun shouldPerformCatchUpCheck(
        now: ZonedDateTime,
        checkHour: Int,
        checkMinute: Int,
        hasConfirmedStatusForTargetNight: Boolean,
    ): Boolean = !hasConfirmedStatusForTargetNight && isCheckDue(now, checkHour, checkMinute)

    fun isCheckDue(now: ZonedDateTime, checkHour: Int, checkMinute: Int): Boolean {
        val context = resolveNightContext(now)
        return when (context.phase) {
            NightPhase.ACTIVE_NIGHT -> true
            NightPhase.EVENING_PUBLISHED_WINDOW -> {
                val checkTime = clampCheckTime(checkHour, checkMinute)
                val scheduledCheck = ZonedDateTime.of(
                    context.evaluatedAt.toLocalDate(),
                    checkTime,
                    BLAINVILLE_ZONE,
                )
                !context.evaluatedAt.isBefore(scheduledCheck)
            }
            NightPhase.POST_WINDOW_WAITING_PUBLICATION, NightPhase.OFF_SEASON -> false
        }
    }

    // ---- Canadian French Date & 24-Hour Time Formatters ----

    private val MONTH_NAMES_FR = mapOf(
        Month.JANUARY to "janvier",
        Month.FEBRUARY to "février",
        Month.MARCH to "mars",
        Month.APRIL to "avril",
        Month.MAY to "mai",
        Month.JUNE to "juin",
        Month.JULY to "juillet",
        Month.AUGUST to "août",
        Month.SEPTEMBER to "septembre",
        Month.OCTOBER to "octobre",
        Month.NOVEMBER to "novembre",
        Month.DECEMBER to "décembre",
    )

    private val MONTH_SHORT_FR = mapOf(
        Month.JANUARY to "janv.",
        Month.FEBRUARY to "févr.",
        Month.MARCH to "mars",
        Month.APRIL to "avr.",
        Month.MAY to "mai",
        Month.JUNE to "juin",
        Month.JULY to "juill.",
        Month.AUGUST to "août",
        Month.SEPTEMBER to "sept.",
        Month.OCTOBER to "oct.",
        Month.NOVEMBER to "nov.",
        Month.DECEMBER to "déc.",
    )

    fun formatDayOrdinalFr(day: Int): String = if (day == 1) "1er" else day.toString()

    fun formatFullDateFr(date: LocalDate): String {
        val month = MONTH_NAMES_FR[date.month] ?: ""
        return "${formatDayOrdinalFr(date.dayOfMonth)} $month ${date.year}"
    }

    fun formatMonthYearFr(yearMonth: YearMonth): String {
        val month = MONTH_NAMES_FR[yearMonth.month] ?: ""
        return "${month.replaceFirstChar { it.uppercase(LOCALE_FR_CA) }} ${yearMonth.year}"
    }

    /**
     * Formats the overnight period ending on [restrictionDate] (e.g., "du 22 au 23 décembre",
     * or "du 31 décembre au 1er janvier").
     */
    fun formatNightRangeFr(restrictionDate: LocalDate, includeYear: Boolean = false): String {
        val eveningDate = restrictionDate.minusDays(1)
        val startDay = formatDayOrdinalFr(eveningDate.dayOfMonth)
        val endDay = formatDayOrdinalFr(restrictionDate.dayOfMonth)
        val startMonth = MONTH_NAMES_FR[eveningDate.month] ?: ""
        val endMonth = MONTH_NAMES_FR[restrictionDate.month] ?: ""
        val yearSuffix = if (includeYear) " ${restrictionDate.year}" else ""

        return if (eveningDate.month == restrictionDate.month) {
            "du $startDay au $endDay $endMonth$yearSuffix"
        } else {
            "du $startDay $startMonth au $endDay $endMonth$yearSuffix"
        }
    }

    /**
     * Compact date range for small Glance widget (e.g., "22–23 déc." or "31 déc.–1er janv.").
     */
    fun formatCompactNightRangeFr(restrictionDate: LocalDate): String {
        val eveningDate = restrictionDate.minusDays(1)
        val startDay = formatDayOrdinalFr(eveningDate.dayOfMonth)
        val endDay = formatDayOrdinalFr(restrictionDate.dayOfMonth)
        val startMonth = MONTH_SHORT_FR[eveningDate.month] ?: ""
        val endMonth = MONTH_SHORT_FR[restrictionDate.month] ?: ""
        return if (eveningDate.month == restrictionDate.month) {
            "$startDay–$endDay $endMonth"
        } else {
            "$startDay $startMonth–$endDay $endMonth"
        }
    }

    fun formatDayMonthFr(date: LocalDate): String {
        val month = MONTH_NAMES_FR[date.month] ?: ""
        return "${formatDayOrdinalFr(date.dayOfMonth)}\u00A0$month"
    }

    fun formatDayShortMonthFr(date: LocalDate): String {
        val month = MONTH_SHORT_FR[date.month] ?: ""
        return "${formatDayOrdinalFr(date.dayOfMonth)}\u00A0$month"
    }

    fun formatTime24h(hour: Int, minute: Int): String =
        String.format(LOCALE_FR_CA, "%02d\u00A0h\u00A0%02d", hour, minute)

    fun formatTime24h(zonedDateTime: ZonedDateTime): String {
        val local = zonedDateTime.withZoneSameInstant(BLAINVILLE_ZONE)
        return formatTime24h(local.hour, local.minute)
    }

    fun formatEpochTimeShortFr(epochMillis: Long): String {
        val local = Instant.ofEpochMilli(epochMillis).atZone(BLAINVILLE_ZONE)
        return formatTime24h(local.hour, local.minute)
    }

    enum class RestrictionTemporalState {
        ENDED,
        ACTIVE_NOW,
        UPCOMING_TONIGHT,
        FUTURE_UNSCHEDULED,
    }

    /**
     * Classifies a municipal restriction date (00:00-07:00 window) relative to [now]
     * strictly in America/Toronto so ended restrictions are never confused with tonight.
     */
    fun resolveRestrictionTemporalState(
        restrictionDate: LocalDate,
        now: ZonedDateTime = nowBlainville(),
    ): RestrictionTemporalState {
        val localNow = now.withZoneSameInstant(BLAINVILLE_ZONE)
        if (isRestrictionDateExpired(restrictionDate, localNow)) {
            return RestrictionTemporalState.ENDED
        }
        val nightContext = resolveNightContext(localNow)
        return when {
            nightContext.phase == NightPhase.ACTIVE_NIGHT &&
                restrictionDate == nightContext.targetRestrictionDate ->
                RestrictionTemporalState.ACTIVE_NOW

            nightContext.phase == NightPhase.EVENING_PUBLISHED_WINDOW &&
                restrictionDate == nightContext.targetRestrictionDate ->
                RestrictionTemporalState.UPCOMING_TONIGHT

            else -> RestrictionTemporalState.FUTURE_UNSCHEDULED
        }
    }

    /**
     * Builds a clear, unambiguous Canadian French temporal line for a selected history date.
     * Only uses "Cette nuit" when [restrictionDate] actually corresponds to the upcoming night.
     */
    fun formatRestrictionTemporalDetailFr(
        restrictionDate: LocalDate,
        status: ParkingStatus?,
        now: ZonedDateTime = nowBlainville(),
    ): String {
        val temporal = resolveRestrictionTemporalState(restrictionDate, now)
        val shortStatus = when (status) {
            ParkingStatus.AUTHORIZED_EVEN -> "Autorisé · Côté pair"
            ParkingStatus.AUTHORIZED_ODD -> "Autorisé · Côté impair"
            ParkingStatus.PARTIALLY_AUTHORIZED_EVEN -> "Autorisé partiellement · Côté pair"
            ParkingStatus.PARTIALLY_AUTHORIZED_ODD -> "Autorisé partiellement · Côté impair"
            ParkingStatus.PROHIBITED -> "Interdit"
            else -> null
        }

        return when (temporal) {
            RestrictionTemporalState.ENDED -> {
                if (shortStatus != null) {
                    "$shortStatus · Période terminée"
                } else {
                    "Période terminée"
                }
            }

            RestrictionTemporalState.ACTIVE_NOW -> {
                "En vigueur jusqu'à 7\u00A0h"
            }

            RestrictionTemporalState.UPCOMING_TONIGHT -> {
                if (status?.isConfirmedOfficial == true) {
                    "Cette nuit · Minuit à 7\u00A0h"
                } else {
                    "Publication municipale en attente"
                }
            }

            RestrictionTemporalState.FUTURE_UNSCHEDULED -> {
                if (!isRestrictionDateInWinterSeason(restrictionDate)) {
                    "Hors saison hivernale"
                } else if (status?.isConfirmedOfficial == true) {
                    "Minuit à 7\u00A0h"
                } else {
                    "Résultat disponible dès 17\u00A0h"
                }
            }
        }
    }

    /**
     * Formats a concise relative refresh timestamp in Canadian French:
     * - "À l'instant" (< 1 min)
     * - "Actualisé il y a 5 min" (1..59 min)
     * - "Actualisé il y a 2 h" (1..23 h on same day)
     * - "Actualisé hier à 17 h 05" (yesterday)
     * - "Actualisé le 20 déc. à 17 h 05" (older)
     */
    fun formatRefreshTimestampFr(
        epochMillis: Long,
        now: ZonedDateTime = nowBlainville(),
    ): String {
        val localNow = now.withZoneSameInstant(BLAINVILLE_ZONE)
        val localThen = Instant.ofEpochMilli(epochMillis).atZone(BLAINVILLE_ZONE)
        val elapsedSeconds = Duration.between(localThen.toInstant(), localNow.toInstant()).seconds

        if (elapsedSeconds < 60L) {
            return "À l'instant"
        }

        val today = localNow.toLocalDate()
        val thenDate = localThen.toLocalDate()
        val elapsedMinutes = elapsedSeconds / 60L

        if (elapsedMinutes < 60L) {
            return "Actualisé il y a $elapsedMinutes\u00A0min"
        }

        val elapsedHours = elapsedMinutes / 60L
        if (thenDate == today && elapsedHours < 24L) {
            return "Actualisé il y a $elapsedHours\u00A0h"
        }

        val timeStr = formatTime24h(localThen.hour, localThen.minute)
        return when (thenDate) {
            today.minusDays(1) -> "Actualisé hier à\u00A0$timeStr"
            else -> "Actualisé le\u00A0${formatDayShortMonthFr(thenDate)} à\u00A0$timeStr"
        }
    }

    fun formatEpochRelativeFr(
        epochMillis: Long,
        now: ZonedDateTime = nowBlainville(),
    ): String {
        val local = Instant.ofEpochMilli(epochMillis).atZone(BLAINVILLE_ZONE)
        val today = now.withZoneSameInstant(BLAINVILLE_ZONE).toLocalDate()
        val targetDate = local.toLocalDate()
        val time = formatTime24h(local.hour, local.minute)
        return when (targetDate) {
            today -> "à\u00A0$time"
            today.plusDays(1) -> "demain à\u00A0$time"
            today.minusDays(1) -> "hier à\u00A0$time"
            else -> "le\u00A0${formatDayShortMonthFr(targetDate)} à\u00A0$time"
        }
    }

    fun formatEpochDateTimeFr(epochMillis: Long): String {
        val local = Instant.ofEpochMilli(epochMillis).atZone(BLAINVILLE_ZONE)
        return "${formatFullDateFr(local.toLocalDate())} à\u00A0${formatTime24h(local.hour, local.minute)}"
    }

    fun formatLogTimestampFr(epochMillis: Long): String {
        val local = Instant.ofEpochMilli(epochMillis).atZone(BLAINVILLE_ZONE)
        return local.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", LOCALE_FR_CA))
    }
}
