package com.example

import com.example.domain.BlainvilleTimeRules
import com.example.domain.NightPhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

class BlainvilleTimeRulesTest {

    private val blainvilleZone = BlainvilleTimeRules.BLAINVILLE_ZONE

    @Test
    fun `before and after midnight resolution matches Blainville specification`() {
        // Dec 22 at 5:05 PM -> retrieve Dec 23 (00:00 to 07:00)
        val dec22Evening = ZonedDateTime.of(2026, 12, 22, 17, 5, 0, 0, blainvilleZone)
        val ctx1 = BlainvilleTimeRules.resolveNightContext(dec22Evening)
        assertEquals(LocalDate.of(2026, 12, 23), ctx1.targetRestrictionDate)
        assertEquals(NightPhase.EVENING_PUBLISHED_WINDOW, ctx1.phase)

        // Dec 22 at 11:30 PM -> retrieve Dec 23
        val dec22Late = ZonedDateTime.of(2026, 12, 22, 23, 30, 0, 0, blainvilleZone)
        val ctx2 = BlainvilleTimeRules.resolveNightContext(dec22Late)
        assertEquals(LocalDate.of(2026, 12, 23), ctx2.targetRestrictionDate)
        assertEquals(NightPhase.EVENING_PUBLISHED_WINDOW, ctx2.phase)

        // Dec 23 at 2:00 AM -> retrieve Dec 23, NOT Dec 24
        val dec23Early = ZonedDateTime.of(2026, 12, 23, 2, 0, 0, 0, blainvilleZone)
        val ctx3 = BlainvilleTimeRules.resolveNightContext(dec23Early)
        assertEquals(LocalDate.of(2026, 12, 23), ctx3.targetRestrictionDate)
        assertEquals(NightPhase.ACTIVE_NIGHT, ctx3.phase)

        // Dec 23 at 10:00 AM -> previous restriction ended, waiting for 17:00 publication
        val dec23Morning = ZonedDateTime.of(2026, 12, 23, 10, 0, 0, 0, blainvilleZone)
        val ctx4 = BlainvilleTimeRules.resolveNightContext(dec23Morning)
        assertEquals(NightPhase.POST_WINDOW_WAITING_PUBLICATION, ctx4.phase)
        assertEquals(LocalDate.of(2026, 12, 23), ctx4.previousEndedDate)
        assertEquals(LocalDate.of(2026, 12, 24), ctx4.targetRestrictionDate)
        assertEquals(
            ZonedDateTime.of(2026, 12, 23, 17, 0, 0, 0, blainvilleZone),
            ctx4.expectedPublicationTime,
        )
    }

    @Test
    fun `december 31 to january 1 transition resolves to following year`() {
        val dec31Evening = ZonedDateTime.of(2026, 12, 31, 17, 5, 0, 0, blainvilleZone)
        val ctx = BlainvilleTimeRules.resolveNightContext(dec31Evening)
        assertEquals(LocalDate.of(2027, 1, 1), ctx.targetRestrictionDate)
        assertEquals(NightPhase.EVENING_PUBLISHED_WINDOW, ctx.phase)
        assertEquals(
            "du 31 décembre au 1er janvier",
            BlainvilleTimeRules.formatNightRangeFr(LocalDate.of(2027, 1, 1)),
        )
    }

    @Test
    fun `always converts foreign device timezone to America Toronto`() {
        // Dec 22 at 2:05 PM Pacific (America/Los_Angeles) == Dec 22 at 5:05 PM America/Toronto
        val pacificTime = ZonedDateTime.of(
            2026, 12, 22, 14, 5, 0, 0,
            ZoneId.of("America/Los_Angeles"),
        )
        val ctx = BlainvilleTimeRules.resolveNightContext(pacificTime)
        assertEquals(LocalDate.of(2026, 12, 23), ctx.targetRestrictionDate)
        assertEquals(NightPhase.EVENING_PUBLISHED_WINDOW, ctx.phase)
    }

    @Test
    fun `november 14 and november 15 season start boundaries`() {
        assertFalse(BlainvilleTimeRules.isRestrictionDateInWinterSeason(LocalDate.of(2026, 11, 14)))
        assertTrue(BlainvilleTimeRules.isRestrictionDateInWinterSeason(LocalDate.of(2026, 11, 15)))

        // First scheduled notification of the season: Nov 14 at 17:05 (for Nov 15)
        val nov14Morning = ZonedDateTime.of(2026, 11, 14, 10, 0, 0, 0, blainvilleZone)
        val firstCheck = BlainvilleTimeRules.calculateNextDailyCheck(nov14Morning, 17, 5)
        assertEquals(ZonedDateTime.of(2026, 11, 14, 17, 5, 0, 0, blainvilleZone), firstCheck)

        // At Nov 14 17:05 -> evening window for Nov 15
        val nov14Evening = ZonedDateTime.of(2026, 11, 14, 17, 5, 0, 0, blainvilleZone)
        val ctx = BlainvilleTimeRules.resolveNightContext(nov14Evening)
        assertEquals(NightPhase.EVENING_PUBLISHED_WINDOW, ctx.phase)
        assertEquals(LocalDate.of(2026, 11, 15), ctx.targetRestrictionDate)

        // At Nov 14 02:00 AM -> still off-season
        val nov14Night = ZonedDateTime.of(2026, 11, 14, 2, 0, 0, 0, blainvilleZone)
        val ctxOff = BlainvilleTimeRules.resolveNightContext(nov14Night)
        assertEquals(NightPhase.OFF_SEASON, ctxOff.phase)
        assertEquals(LocalDate.of(2026, 11, 15), ctxOff.nextSeasonStartDate)
    }

    @Test
    fun `march 20 and march 21 season end boundaries and automatic next winter resumption`() {
        assertTrue(BlainvilleTimeRules.isRestrictionDateInWinterSeason(LocalDate.of(2027, 3, 21)))
        assertFalse(BlainvilleTimeRules.isRestrictionDateInWinterSeason(LocalDate.of(2027, 3, 22)))

        // Last notification of the season: March 20 at 17:05 (for March 21)
        val mar20Morning = ZonedDateTime.of(2027, 3, 20, 12, 0, 0, 0, blainvilleZone)
        val lastCheck = BlainvilleTimeRules.calculateNextDailyCheck(mar20Morning, 17, 5)
        assertEquals(ZonedDateTime.of(2027, 3, 20, 17, 5, 0, 0, blainvilleZone), lastCheck)

        // After March 20 17:05 -> automatically jumps to November 14, 2027 at 17:05!
        val mar20EveningAfter = ZonedDateTime.of(2027, 3, 20, 17, 6, 0, 0, blainvilleZone)
        val nextWinterCheck = BlainvilleTimeRules.calculateNextDailyCheck(mar20EveningAfter, 17, 5)
        assertEquals(ZonedDateTime.of(2027, 11, 14, 17, 5, 0, 0, blainvilleZone), nextWinterCheck)

        // March 21 at 02:00 AM -> still active winter night for March 21
        val mar21Early = ZonedDateTime.of(2027, 3, 21, 2, 0, 0, 0, blainvilleZone)
        assertEquals(NightPhase.ACTIVE_NIGHT, BlainvilleTimeRules.resolveNightContext(mar21Early).phase)

        // March 21 at 10:00 AM -> season ended, off-season until Nov 15, 2027
        val mar21Morning = ZonedDateTime.of(2027, 3, 21, 10, 0, 0, 0, blainvilleZone)
        val ctxAfter = BlainvilleTimeRules.resolveNightContext(mar21Morning)
        assertEquals(NightPhase.OFF_SEASON, ctxAfter.phase)
        assertEquals(LocalDate.of(2027, 11, 15), ctxAfter.nextSeasonStartDate)
    }

    @Test
    fun `daylight saving time spring-forward transition calculates exact 23-hour delay`() {
        // In America/Toronto, DST Spring Forward in 2027 occurs on Sunday, March 14, 2027 at 02:00 AM.
        // Therefore March 13 17:05 EST -> March 14 17:05 EDT is exactly 23 hours, NOT 24 hours!
        val beforeSpringForward = ZonedDateTime.of(2027, 3, 13, 17, 5, 0, 0, blainvilleZone)
        val nextCheck = BlainvilleTimeRules.calculateNextDailyCheck(beforeSpringForward, 17, 5)
        assertEquals(LocalDate.of(2027, 3, 14), nextCheck.toLocalDate())
        assertEquals(LocalTime.of(17, 5), nextCheck.toLocalTime())

        val delay = BlainvilleTimeRules.delayUntil(beforeSpringForward, nextCheck)
        assertEquals(Duration.ofHours(23), delay)
    }

    @Test
    fun `retry schedule covers 17h15 to 19h00 and stops after 19h00`() {
        val targetDate = LocalDate.of(2026, 12, 23)
        val slots = BlainvilleTimeRules.retrySlotsForRestrictionDate(targetDate)
        assertEquals(5, slots.size)
        assertEquals(LocalTime.of(17, 15), slots[0].toLocalTime())
        assertEquals(LocalTime.of(17, 30), slots[1].toLocalTime())
        assertEquals(LocalTime.of(18, 0), slots[2].toLocalTime())
        assertEquals(LocalTime.of(18, 30), slots[3].toLocalTime())
        assertEquals(LocalTime.of(19, 0), slots[4].toLocalTime())

        val at1706 = ZonedDateTime.of(2026, 12, 22, 17, 6, 0, 0, blainvilleZone)
        assertEquals(LocalTime.of(17, 15), BlainvilleTimeRules.nextRetrySlotAfter(at1706, targetDate)?.toLocalTime())

        val at1901 = ZonedDateTime.of(2026, 12, 22, 19, 1, 0, 0, blainvilleZone)
        assertNull(BlainvilleTimeRules.nextRetrySlotAfter(at1901, targetDate))
    }

    @Test
    fun `configured check time is clamped to at least 17h00`() {
        assertEquals(LocalTime.of(17, 0), BlainvilleTimeRules.clampCheckTime(15, 0))
        assertEquals(LocalTime.of(17, 5), BlainvilleTimeRules.clampCheckTime(17, 5))
        assertEquals(LocalTime.of(18, 30), BlainvilleTimeRules.clampCheckTime(18, 30))
    }

    @Test
    fun `resolveDefaultHistoryDate selects upcoming night when confirmed in evening and current night overnight`() {
        // Dec 22 at 18:15 when Dec 23 IS confirmed -> Dec 23
        val dec22Evening = ZonedDateTime.of(2026, 12, 22, 18, 15, 0, 0, blainvilleZone)
        assertEquals(
            LocalDate.of(2026, 12, 23),
            BlainvilleTimeRules.resolveDefaultHistoryDate(
                now = dec22Evening,
                confirmedDates = setOf(LocalDate.of(2026, 12, 22), LocalDate.of(2026, 12, 23)),
            ),
        )

        // Dec 22 at 18:15 when Dec 23 is NOT yet confirmed -> Dec 22
        assertEquals(
            LocalDate.of(2026, 12, 22),
            BlainvilleTimeRules.resolveDefaultHistoryDate(
                now = dec22Evening,
                confirmedDates = setOf(LocalDate.of(2026, 12, 22)),
            ),
        )

        // Dec 23 at 02:00 (active night) -> Dec 23
        val dec23Overnight = ZonedDateTime.of(2026, 12, 23, 2, 0, 0, 0, blainvilleZone)
        assertEquals(
            LocalDate.of(2026, 12, 23),
            BlainvilleTimeRules.resolveDefaultHistoryDate(
                now = dec23Overnight,
                confirmedDates = emptySet(),
            ),
        )

        // Dec 23 at 10:00 (morning) -> Dec 23
        val dec23Morning = ZonedDateTime.of(2026, 12, 23, 10, 0, 0, 0, blainvilleZone)
        assertEquals(
            LocalDate.of(2026, 12, 23),
            BlainvilleTimeRules.resolveDefaultHistoryDate(
                now = dec23Morning,
                confirmedDates = setOf(LocalDate.of(2026, 12, 23)),
            ),
        )

        // Dec 31 at 18:30 when Jan 1 IS confirmed -> Jan 1 next year
        val dec31Evening = ZonedDateTime.of(2026, 12, 31, 18, 30, 0, 0, blainvilleZone)
        assertEquals(
            LocalDate.of(2027, 1, 1),
            BlainvilleTimeRules.resolveDefaultHistoryDate(
                now = dec31Evening,
                confirmedDates = setOf(LocalDate.of(2027, 1, 1)),
            ),
        )
    }
}
