package com.example.data.parser

import com.example.domain.ParkingStatus
import com.example.domain.ParseResult
import com.example.domain.ParsedParkingRow
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.text.Normalizer
import java.time.DateTimeException
import java.time.LocalDate
import java.time.Month
import java.time.Year
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs

class BlainvilleHtmlParser {

    fun parse(html: String, referenceDate: LocalDate): ParseResult {
        if (html.isBlank()) {
            return ParseResult(
                rows = emptyList(),
                foundCalendarTable = false,
                warnings = listOf("Contenu HTML vide."),
            )
        }

        val warnings = mutableListOf<String>()
        val document: Document = try {
            Jsoup.parse(html)
        } catch (e: Exception) {
            return ParseResult(
                rows = emptyList(),
                foundCalendarTable = false,
                warnings = listOf("Erreur d'analyse HTML : ${e.message}"),
            )
        }

        val targetTable = locateCalendarTable(document, referenceDate)
            ?: return ParseResult(
                rows = emptyList(),
                foundCalendarTable = false,
                warnings = listOf("Tableau « Calendrier récapitulatif » introuvable dans la page."),
            )

        val rowsByDate = linkedMapOf<LocalDate, ParsedParkingRow>()
        val tableRows = targetTable.select("tr")

        for (tr in tableRows) {
            val cells = tr.select("td, th")
            if (cells.size < 2) continue

            val rawDateText = cleanDisplayWhitespace(cells[0].text())
            val rawStatusText = cleanDisplayWhitespace(cells[1].text())
            if (rawDateText.isBlank() || rawStatusText.isBlank()) continue

            // Skip header rows cleanly
            if (isHeaderRow(rawDateText, rawStatusText)) continue

            val parsedDate = parseFrenchDate(rawDateText, referenceDate)
            if (parsedDate == null) {
                warnings.add("Date non reconnue ignorée : « $rawDateText »")
                continue
            }

            val parsedStatus = classifyMunicipalStatus(rawStatusText)
            if (parsedStatus == ParkingStatus.UNAVAILABLE) {
                warnings.add("Statut non interprétable pour $parsedDate : « $rawStatusText »")
            }

            // Preserve first occurrence if duplicate date appears, or overwrite only if previous was unavailable
            val existing = rowsByDate[parsedDate]
            if (existing == null || existing.status == ParkingStatus.UNAVAILABLE) {
                rowsByDate[parsedDate] = ParsedParkingRow(
                    date = parsedDate,
                    status = parsedStatus,
                    rawStatusText = rawStatusText,
                    rawDateText = rawDateText,
                )
            }
        }

        val sortedRows = rowsByDate.values.sortedByDescending { it.date }
        if (sortedRows.isEmpty()) {
            warnings.add("Aucune ligne datée valide extraite du tableau.")
        }

        return ParseResult(
            rows = sortedRows,
            foundCalendarTable = true,
            warnings = warnings,
        )
    }

    /**
     * Strict exact date match. Never falls back to first row or an older date.
     */
    fun findStatusForDate(
        rows: List<ParsedParkingRow>,
        targetDate: LocalDate,
    ): ParsedParkingRow? = rows.firstOrNull { it.date == targetDate }

    /**
     * Classifies official municipal French parking status text.
     *
     * Rules enforced:
     * 1. Detect explicit negation / prohibition carefully.
     * 2. Detect PARTIAL authorization BEFORE general authorization.
     * 3. Use strict word boundaries for "impaires" vs "paires".
     * 4. Never infer authorization or street side from date parity.
     * 5. Fail safe to UNAVAILABLE if ambiguous or unknown.
     */
    fun classifyMunicipalStatus(rawStatus: String): ParkingStatus {
        val cleaned = cleanDisplayWhitespace(rawStatus)
        if (cleaned.isBlank() || cleaned == "-" || cleaned == "—" || cleaned == "N/A") {
            return ParkingStatus.UNAVAILABLE
        }

        val norm = normalizeForMatching(cleaned)

        // Pending / awaiting publication
        if (
            PENDING_REGEX.containsMatchIn(norm)
        ) {
            return ParkingStatus.PENDING_PUBLICATION
        }

        // Off-season
        if (OFF_SEASON_REGEX.containsMatchIn(norm)) {
            return ParkingStatus.OFF_SEASON
        }

        val hasOdd = ODD_WORD_REGEX.containsMatchIn(norm)
        val hasEven = EVEN_WORD_REGEX.containsMatchIn(norm)
        val hasPartial = PARTIAL_WORD_REGEX.containsMatchIn(norm)
        val hasNegatedAuthorization = NEGATED_AUTH_REGEX.containsMatchIn(norm)
        val hasProhibitedWord = PROHIBITED_WORD_REGEX.containsMatchIn(norm)
        val hasAuthorizedWord = AUTHORIZED_WORD_REGEX.containsMatchIn(norm)

        // Explicit prohibition without partial authorization
        if (hasNegatedAuthorization) {
            return ParkingStatus.PROHIBITED
        }
        if (hasProhibitedWord && !hasPartial && !hasAuthorizedWord) {
            return ParkingStatus.PROHIBITED
        }
        if (EXPLICIT_FULL_PROHIBITION_REGEX.containsMatchIn(norm) && !hasPartial) {
            return ParkingStatus.PROHIBITED
        }

        // Ambiguous text mentioning BOTH even and odd sides -> fail safe
        if (hasOdd && hasEven) {
            return ParkingStatus.UNAVAILABLE
        }

        // 1) Partial authorization MUST be detected before general authorization
        if (hasPartial && (hasAuthorizedWord || hasOdd || hasEven)) {
            return when {
                hasOdd -> ParkingStatus.PARTIALLY_AUTHORIZED_ODD
                hasEven -> ParkingStatus.PARTIALLY_AUTHORIZED_EVEN
                else -> ParkingStatus.UNAVAILABLE
            }
        }

        // 2) General authorization
        if (hasAuthorizedWord && !hasProhibitedWord) {
            return when {
                hasOdd -> ParkingStatus.AUTHORIZED_ODD
                hasEven -> ParkingStatus.AUTHORIZED_EVEN
                else -> ParkingStatus.UNAVAILABLE
            }
        }

        // 3) Prohibited fallback if "interdit" appears with anything unclear (better safe than ticketed)
        if (hasProhibitedWord && !hasAuthorizedWord) {
            return ParkingStatus.PROHIBITED
        }

        return ParkingStatus.UNAVAILABLE
    }

    /**
     * Parses Canadian French dates using java.time.
     * Supports:
     * - "22 décembre 2026", "1er janvier 2027", "1 janvier 2027", "29 février 2028"
     * - Dates with weekday prefixes ("mardi 22 décembre 2026")
     * - Dates without explicit year ("22 décembre", "1er janvier") with Dec->Jan inference
     * - Non-breaking spaces, missing accents, uppercase/mixed case, abbreviated months
     * - ISO "YYYY-MM-DD" fallback
     */
    fun parseFrenchDate(rawText: String, referenceDate: LocalDate): LocalDate? {
        val cleaned = cleanDisplayWhitespace(rawText)
        if (cleaned.isBlank()) return null

        val norm = normalizeForMatching(cleaned)
            .replace(",", " ")
            .replace(Regex("\\s+"), " ")
            .trim()

        // ISO fallback (e.g. 2026-12-22)
        ISO_DATE_REGEX.matchEntire(norm)?.let { match ->
            val y = match.groupValues[1].toIntOrNull() ?: return null
            val m = match.groupValues[2].toIntOrNull() ?: return null
            val d = match.groupValues[3].toIntOrNull() ?: return null
            return safeLocalDate(y, m, d)
        }

        // Strip optional leading French weekday (e.g. "lundi ", "mar. ")
        val withoutWeekday = norm.replace(WEEKDAY_PREFIX_REGEX, "").trim()

        // Strip optional leading French article ("le 22 décembre 2026")
        val withoutArticle = withoutWeekday.replace(Regex("^le\\s+"), "").trim()

        val match = FRENCH_DATE_REGEX.matchEntire(withoutArticle) ?: return null
        val day = match.groupValues[1].toIntOrNull() ?: return null
        val monthToken = match.groupValues[2].trimEnd('.')
        val yearToken = match.groupValues[3]

        val month = MONTH_LOOKUP[monthToken] ?: return null

        return if (yearToken.isNotBlank()) {
            val year = yearToken.toIntOrNull() ?: return null
            safeLocalDate(year, month.value, day)
        } else {
            inferYearForMonthDay(month, day, referenceDate)
        }
    }

    private fun inferYearForMonthDay(
        month: Month,
        day: Int,
        referenceDate: LocalDate,
    ): LocalDate? {
        val candidateYears = listOf(
            referenceDate.year - 1,
            referenceDate.year,
            referenceDate.year + 1,
        )

        val validCandidates = candidateYears.mapNotNull { year ->
            if (month == Month.FEBRUARY && day == 29 && !Year.isLeap(year.toLong())) {
                null
            } else {
                safeLocalDate(year, month.value, day)
            }
        }
        if (validCandidates.isEmpty()) return null

        return validCandidates.minByOrNull { candidate ->
            abs(ChronoUnit.DAYS.between(referenceDate, candidate))
        }
    }

    private fun safeLocalDate(year: Int, month: Int, day: Int): LocalDate? = try {
        LocalDate.of(year, month, day)
    } catch (_: DateTimeException) {
        null
    }

    private fun locateCalendarTable(document: Document, referenceDate: LocalDate): Element? {
        // Strategy 1: Find heading or section explicitly mentioning "Calendrier récapitulatif"
        val headings = document.select("h1, h2, h3, h4, h5, h6, caption, summary, button, strong, p, div")
        for (el in headings) {
            // Only examine compact label elements to avoid matching the whole body
            if (el.ownText().length > 120) continue
            val text = normalizeForMatching(cleanDisplayWhitespace(el.text()))
            if (text.length > 140) continue
            if (text.contains("calendrier") && text.contains("recapitulatif")) {
                findNearestFollowingTable(el)?.let { candidate ->
                    if (scoreTable(candidate, referenceDate) > 0) {
                        return candidate
                    }
                }
            }
        }

        // Strategy 2: Inspect all <table> elements and pick the highest-scoring parking calendar table
        val tables = document.select("table")
        var bestTable: Element? = null
        var bestScore = 0
        for (table in tables) {
            val score = scoreTable(table, referenceDate)
            if (score > bestScore) {
                bestScore = score
                bestTable = table
            }
        }
        return bestTable
    }

    private fun findNearestFollowingTable(heading: Element): Element? {
        if (heading.tagName().equals("caption", ignoreCase = true)) {
            return heading.closest("table")
        }

        // 1) Check inside same element (e.g. accordion/section container)
        heading.selectFirst("table")?.let { return it }

        // 2) Walk following siblings
        var sibling = heading.nextElementSibling()
        var steps = 0
        while (sibling != null && steps < 8) {
            if (sibling.tagName().equals("table", ignoreCase = true)) return sibling
            sibling.selectFirst("table")?.let { return it }
            sibling = sibling.nextElementSibling()
            steps++
        }

        // 3) Check parent's following siblings
        var parent = heading.parent()
        var depth = 0
        while (parent != null && depth < 4) {
            var parentSibling = parent.nextElementSibling()
            var pSteps = 0
            while (parentSibling != null && pSteps < 5) {
                if (parentSibling.tagName().equals("table", ignoreCase = true)) return parentSibling
                parentSibling.selectFirst("table")?.let { return it }
                parentSibling = parentSibling.nextElementSibling()
                pSteps++
            }
            parent = parent.parent()
            depth++
        }

        return null
    }

    private fun scoreTable(table: Element, referenceDate: LocalDate): Int {
        var score = 0
        val captionNorm = normalizeForMatching(cleanDisplayWhitespace(table.selectFirst("caption")?.text().orEmpty()))
        if (captionNorm.contains("calendrier") || captionNorm.contains("stationnement")) {
            score += 20
        }

        val headerText = normalizeForMatching(
            cleanDisplayWhitespace(table.select("thead th, tr:first-child th, tr:first-child td").text()),
        )
        val hasDateHeader = headerText.contains("date") || headerText.contains("nuit") || headerText.contains("jour")
        val hasStatusHeader = headerText.contains("statut") ||
            headerText.contains("stationnement") ||
            headerText.contains("etat") ||
            headerText.contains("situation") ||
            headerText.contains("autorisation")

        if (hasDateHeader) score += 15
        if (hasStatusHeader) score += 15

        var validDateRows = 0
        var recognizedStatusRows = 0
        val rows = table.select("tr")
        for (tr in rows) {
            val cells = tr.select("td, th")
            if (cells.size < 2) continue
            val col0 = cleanDisplayWhitespace(cells[0].text())
            val col1 = cleanDisplayWhitespace(cells[1].text())
            if (isHeaderRow(col0, col1)) continue
            if (parseFrenchDate(col0, referenceDate) != null) {
                validDateRows++
                val st = classifyMunicipalStatus(col1)
                if (st != ParkingStatus.UNAVAILABLE) {
                    recognizedStatusRows++
                }
            }
        }

        // Must have at least 1 valid dated row or explicit date+status headers
        if (validDateRows == 0 && !(hasDateHeader && hasStatusHeader)) {
            return 0
        }

        score += validDateRows * 10
        score += recognizedStatusRows * 10
        return score
    }

    private fun isHeaderRow(col0: String, col1: String): Boolean {
        val c0 = normalizeForMatching(col0)
        val c1 = normalizeForMatching(col1)
        val col0IsHeader = DATE_HEADER_REGEX.matches(c0)
        val col1IsHeader = c1.contains("statut") ||
            c1.contains("stationnement") ||
            c1.contains("autorisation") ||
            c1.contains("etat") ||
            c1.contains("decision")
        return col0IsHeader && col1IsHeader
    }

    companion object {
        fun cleanDisplayWhitespace(input: String): String = input
            .replace('\u00A0', ' ')
            .replace('\u202F', ' ')
            .replace('\u2007', ' ')
            .replace('\u200B', ' ')
            .replace(Regex("\\s+"), " ")
            .trim()

        fun normalizeForMatching(input: String): String {
            val decomposed = Normalizer.normalize(cleanDisplayWhitespace(input), Normalizer.Form.NFD)
            val withoutAccents = DIACRITICS_REGEX.replace(decomposed, "")
            return withoutAccents
                .lowercase(Locale.CANADA_FRENCH)
                .replace('\u2019', '\'')
                .replace('\u2018', '\'')
                .replace(Regex("\\s+"), " ")
                .trim()
        }

        private val DIACRITICS_REGEX = Regex("\\p{InCombiningDiacriticalMarks}+")
        private val DATE_HEADER_REGEX = Regex("""dates?(?:\s*\(\s*de minuit a 7\s*h\s*\))?|nuit|jour""")
        private val ISO_DATE_REGEX = Regex("^(\\d{4})-(\\d{1,2})-(\\d{1,2})$")
        private val WEEKDAY_PREFIX_REGEX = Regex(
            "^(?:lundi|mardi|mercredi|jeudi|vendredi|samedi|dimanche|lun\\.?|mar\\.?|mer\\.?|jeu\\.?|ven\\.?|sam\\.?|dim\\.?)\\s+",
        )
        private val FRENCH_DATE_REGEX = Regex(
            "^(\\d{1,2})(?:er|e|ere)?\\s+([a-z]+\\.?)\\s*(\\d{4})?$",
        )

        private val ODD_WORD_REGEX = Regex("\\bimpaire?s?\\b")
        private val EVEN_WORD_REGEX = Regex("\\bpaire?s?\\b")
        private val PARTIAL_WORD_REGEX = Regex("\\bpartiel(?:le|lement)?\\b|\\bcertaines\\s+rues\\s+exclues\\b")
        private val AUTHORIZED_WORD_REGEX = Regex("\\bautoris(?:e|ee|es|ees|ation)\\b|\\bpermis(?:e|es)?\\b")
        private val PROHIBITED_WORD_REGEX = Regex("\\binterdit(?:e|s|es)?\\b|\\binterdiction\\b|\\bdefendu(?:e|s|es)?\\b")
        private val NEGATED_AUTH_REGEX = Regex(
            "\\b(?:non|pas)\\s+autoris(?:e|ee|es|ees)\\b|\\baucun\\s+stationnement\\b",
        )
        private val EXPLICIT_FULL_PROHIBITION_REGEX = Regex(
            "\\bstationnement\\s+interdit\\b|\\binterdit\\s+partout\\b|\\binterdit\\s+sur\\s+tout\\b",
        )
        private val PENDING_REGEX = Regex(
            "\\ben\\s+attente\\b|\\ba\\s+venir\\b|\\ba\\s+determiner\\b|\\bnon\\s+publi(?:e|ee)\\b|\\bstatut\\s+a\\s+confirmer\\b",
        )
        private val OFF_SEASON_REGEX = Regex(
            "\\bhors\\s+saison\\b|\\ben\\s+dehors\\s+de\\s+la\\s+periode\\b|\\bperiode\\s+hivernale\\s+terminee\\b",
        )

        private val MONTH_LOOKUP: Map<String, Month> = mapOf(
            "janvier" to Month.JANUARY,
            "janv" to Month.JANUARY,
            "jan" to Month.JANUARY,
            "fevrier" to Month.FEBRUARY,
            "fevr" to Month.FEBRUARY,
            "fev" to Month.FEBRUARY,
            "mars" to Month.MARCH,
            "mar" to Month.MARCH,
            "avril" to Month.APRIL,
            "avr" to Month.APRIL,
            "mai" to Month.MAY,
            "juin" to Month.JUNE,
            "juillet" to Month.JULY,
            "juill" to Month.JULY,
            "juil" to Month.JULY,
            "aout" to Month.AUGUST,
            "septembre" to Month.SEPTEMBER,
            "sept" to Month.SEPTEMBER,
            "sep" to Month.SEPTEMBER,
            "octobre" to Month.OCTOBER,
            "oct" to Month.OCTOBER,
            "novembre" to Month.NOVEMBER,
            "nov" to Month.NOVEMBER,
            "decembre" to Month.DECEMBER,
            "dec" to Month.DECEMBER,
        )
    }
}
