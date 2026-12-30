package com.example.loisirs

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import org.junit.Assert.*
import org.junit.Test

class ScheduleTest {
    private val hours = listOf(
        Hours("Horaire", listOf("La semaine : 16 h 30 à 22 h", "La fin de semaine : 9 h à 22 h")),
        Hours("Horaire des Fêtes", listOf("24 décembre : 9 h à 16 h", "25 décembre : fermé",
            "29 décembre : 9 h à 22 h", "31 décembre : 9 h à 16 h", "1er janvier : fermé")),
        Hours("Horaire de la relâche", listOf("1er au 5 mars : 9 h à 22 h")),
    )

    private fun state(dateTime: String, city: Condition = Condition.OPEN): Condition {
        val time = LocalDateTime.parse(dateTime)
        return hours.schedule(time.toLocalDate()).condition(city, time.toLocalTime())
    }

    @Test fun holidaysSpanNewYear() {
        val today = hours.schedule(LocalDate.parse("2026-12-29"))
        assertEquals(1, today.active)
        assertEquals("29 décembre", today.today?.day)
        assertEquals(listOf(true, true, false, false, false), today.rows[1].map { it.past })
        assertEquals(1, today.rows.flatten().count { it.today })
        assertEquals(Condition.OPEN, state("2026-12-29T10:00"))
        assertEquals(Condition.OUTSIDE, state("2026-12-24T16:00"))
        assertEquals(Condition.OUTSIDE, state("2026-12-25T12:00"))
        val jan = hours.schedule(LocalDate.parse("2027-01-01"))
        assertEquals(1, jan.active)
        assertTrue(jan.rows[1].dropLast(1).all { it.past })
        assertEquals("1er janvier", jan.today?.day)
        assertEquals(0, hours.schedule(LocalDate.parse("2027-01-02")).active)
    }

    @Test fun regularAndBreakBoundaries() {
        assertEquals(Condition.OPEN, state("2027-03-01T09:00"))
        assertEquals(Condition.OPEN, state("2027-03-05T10:00"))
        assertEquals(Condition.OPEN, state("2027-03-06T10:00"))
        assertEquals(Condition.OUTSIDE, state("2027-03-08T16:29"))
        assertEquals(Condition.OPEN, state("2027-03-08T16:30"))
        assertEquals(Condition.OUTSIDE, state("2027-03-08T22:00"))
        assertEquals(2, hours.schedule(LocalDate.parse("2027-03-04")).active)
    }

    @Test fun neverGuessWhyTheCityClosedOrReopenAnUnknownSurface() {
        for (city in listOf(Condition.CLOSED, Condition.TEMPORARY, Condition.UNKNOWN)) {
            assertEquals(city, state("2026-12-29T10:00", city))
            assertEquals(city, state("2026-12-25T20:00", city))
        }
        fun check(rows: List<Hours>) = rows.schedule(LocalDate.parse("2026-12-29"))
            .condition(Condition.OPEN, LocalTime.NOON)
        assertEquals(Condition.OPEN, check(emptyList()))
        assertEquals(Condition.UNKNOWN, check(listOf(Hours("Horaire", listOf("Variable")))))
        assertEquals(Condition.UNKNOWN, check(listOf(Hours("Horaire", listOf("9 h à 25 h")))))
    }
}
