package com.example.loisirs

import java.time.DateTimeException
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit
import kotlin.math.abs

internal data class HoursRow(
    val day: String,
    val value: String,
    val today: Boolean,
    val past: Boolean,
)

internal data class Schedule(
    val rows: List<List<HoursRow>>,
    val active: Int,
    val today: HoursRow?,
) {
    fun condition(city: Condition, now: LocalTime): Condition {
        // Hours can limit a confirmed opening, never reopen a closed or unknown surface.
        if (city != Condition.OPEN || rows.isEmpty()) return city
        val value = today?.value?.normalized() ?: return Condition.UNKNOWN
        if (value in setOf("ferme", "fermee")) return Condition.OUTSIDE
        val match = interval.matchEntire(value) ?: return Condition.UNKNOWN
        fun minutes(i: Int): Int? {
            val hour = match.groupValues[i].toInt()
            val minute = match.groupValues[i + 1].toIntOrNull() ?: 0
            return (60 * hour + minute).takeIf { hour in 0..23 && minute in 0..59 }
        }
        val start = minutes(1) ?: return Condition.UNKNOWN
        val end = minutes(3) ?: return Condition.UNKNOWN
        if (start >= end) return Condition.UNKNOWN
        return if (now.hour * 60 + now.minute in start until end) Condition.OPEN else Condition.OUTSIDE
    }
}

private val interval = Regex("""(\d{1,2})\s*h(?:\s*(\d{1,2}))? a (\d{1,2})\s*h(?:\s*(\d{1,2}))?""")
private val months = listOf("janvier", "fevrier", "mars", "avril", "mai", "juin",
    "juillet", "aout", "septembre", "octobre", "novembre", "decembre")
private val datePattern = Regex("""(\d{1,2})(?: ?er)?(?: ([a-z]+))?(?: au (\d{1,2})(?: ?er)? ([a-z]+))?""")

// Dates on the municipal winter schedule omit the year. Keep January next to December.
private fun period(label: String, date: LocalDate): ClosedRange<LocalDate>? {
    val (first, month, last, endMonth) = datePattern.matchEntire(label)?.destructured ?: return null
    val m1 = months.indexOf(month.ifBlank { endMonth }) + 1
    val m2 = months.indexOf(endMonth.ifBlank { month }) + 1
    return (date.year - 1..date.year + 1).mapNotNull { year ->
        try {
            val start = LocalDate.of(year, m1, first.toInt())
            val end = LocalDate.of(if (m2 < m1) year + 1 else year, m2, last.ifBlank { first }.toInt())
            (start..end).takeIf { !it.isEmpty() }
        } catch (_: DateTimeException) { null }
    }.minByOrNull { abs(ChronoUnit.DAYS.between(it.start, date)) }
}

internal fun List<Hours>.schedule(date: LocalDate): Schedule {
    val weekend = date.dayOfWeek.value >= 6
    val regular = indexOfFirst { it.title.normalized() in setOf("horaire", "horaire regulier") }
    val rows = mapIndexed { index, hours ->
        hours.lines.map { line ->
            val day = line.substringBefore(':', "").trim()
            val value = line.substringAfter(':').trim()
            val label = day.normalized()
            val span = period(label, date)
            val current = when {
                span != null -> date in span
                index != regular -> false
                label in setOf("la semaine", "en semaine") -> !weekend
                label in setOf("la fin de semaine", "fin de semaine") -> weekend
                else -> label.isBlank() && hours.lines.size == 1
            }
            HoursRow(day, value, current, span != null && span.endInclusive < date)
        }
    }
    val special = rows.indices.filter { it != regular && rows[it].any(HoursRow::today) }
    val active = special.firstOrNull() ?: regular.takeIf { it >= 0 } ?: 0
    val today = rows.getOrNull(active)?.singleOrNull { it.today }?.takeIf { special.size <= 1 }
    return Schedule(rows.mapIndexed { i, lines ->
        if (i == active) lines else lines.map { it.copy(today = false) }
    }, active, today)
}

internal fun Report.atTime(now: LocalDateTime): Report {
    val schedules = mutableMapOf<List<Hours>, Schedule>()
    return copy(facilities = facilities.map { item ->
        val schedule = schedules.getOrPut(item.hours) { item.hours.schedule(now.toLocalDate()) }
        item.copy(condition = schedule.condition(item.condition, now.toLocalTime()))
    })
}
