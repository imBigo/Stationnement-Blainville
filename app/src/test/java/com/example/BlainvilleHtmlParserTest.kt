package com.example

import com.example.data.parser.BlainvilleHtmlParser
import com.example.domain.ParkingStatus
import org.jsoup.Jsoup
import java.io.File
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class BlainvilleHtmlParserTest {

    private val parser = BlainvilleHtmlParser()

    @Test
    fun liveParkingCalendarWhenAvailable() {
        val path = System.getenv("BL_VILLE") ?: return
        val file = File(path, "stationnement-nuit")
        if (!file.exists()) return
        val html = file.readText()
        val reference = LocalDate.now(ZoneId.of("America/Toronto"))
        val result = parser.parse(html, reference)
        val document = Jsoup.parse(html)
        val feeds = document.select("link[rel~=alternate][type], a[type]").filter {
            val type = it.attr("type")
            listOf("json", "rss", "atom", "csv").any { format -> type.contains(format, ignoreCase = true) }
        }
        println("Municipal Stationnement • ${result.rows.size} dates HTML • ${result.warnings.size} avertissements • " +
            "flux alternatifs : ${feeds.map { it.attr("href") }}")
        // The calendar can be empty in summer or at the start of a season.
        if (result.rows.isEmpty() && !document.text().contains("Calendrier récapitulatif")) return
        assertTrue(result.foundCalendarTable)
        assertTrue(result.warnings.toString(), result.warnings.isEmpty())
        val newest = result.rows.firstOrNull() ?: return
        println("Municipal Stationnement • dernière date : ${newest.date} • ${newest.status}")
        assertNull(parser.findStatusForDate(result.rows, newest.date.plusDays(1)))
    }

    @Test
    fun `municipal header with overnight hours produces no date warning`() {
        val html = """
            <table>
              <thead><tr><th>Date (de minuit à 7 h)</th><th>Stationnement hivernal de nuit</th></tr></thead>
              <tbody><tr><td>18 novembre 2026</td><td>Autorisé du côté des adresses paires</td></tr></tbody>
            </table>
        """.trimIndent()

        val result = parser.parse(html, LocalDate.of(2026, 12, 27))
        assertTrue(result.warnings.toString(), result.warnings.isEmpty())
        val row = result.rows.single()
        assertEquals(LocalDate.of(2026, 11, 18), row.date)
        assertEquals(ParkingStatus.AUTHORIZED_EVEN, row.status)
    }

    @Test
    fun `header spacing variants still leave invalid dates visible in diagnostics`() {
        for (hour in listOf("7h", "7&nbsp;h", "7&#8239;h")) {
            val html = """
                <table>
                  <tr><td>Date (de minuit à $hour)</td><td>Stationnement hivernal de nuit</td></tr>
                  <tr><td>31 novembre 2026</td><td>Stationnement interdit</td></tr>
                  <tr><td>30 novembre 2026</td><td>Interdit</td></tr>
                </table>
            """.trimIndent()

            val result = parser.parse(html, LocalDate.of(2026, 12, 1))
            assertEquals(LocalDate.of(2026, 11, 30), result.rows.single().date)
            assertTrue(result.warnings.single().contains("31 novembre 2026"))
        }
    }

    @Test
    fun `parses official Blainville calendar table rows accurately`() {
        val html = """
            <html><body>
              <section>
                <h2>Calendrier récapitulatif</h2>
                <table>
                  <thead>
                    <tr><th>Date</th><th>Statut du stationnement</th></tr>
                  </thead>
                  <tbody>
                    <tr><td>22 décembre 2026</td><td>Autorisé du côté des adresses paires</td></tr>
                    <tr><td>21 décembre 2026</td><td>Autorisé du côté des adresses impaires</td></tr>
                    <tr><td>20 décembre 2026</td><td>Autorisé partiellement du côté des adresses paires</td></tr>
                    <tr><td>19 décembre 2026</td><td>Autorisé partiellement du côté des adresses impaires</td></tr>
                    <tr><td>18 décembre 2026</td><td>Interdit</td></tr>
                  </tbody>
                </table>
              </section>
            </body></html>
        """.trimIndent()

        val result = parser.parse(html, LocalDate.of(2026, 12, 22))
        assertTrue(result.foundCalendarTable)
        assertEquals(5, result.rows.size)

        val dec22 = parser.findStatusForDate(result.rows, LocalDate.of(2026, 12, 22))
        assertNotNull(dec22)
        assertEquals(ParkingStatus.AUTHORIZED_EVEN, dec22?.status)
        assertEquals("Autorisé du côté des adresses paires", dec22?.rawStatusText)

        val dec21 = parser.findStatusForDate(result.rows, LocalDate.of(2026, 12, 21))
        assertEquals(ParkingStatus.AUTHORIZED_ODD, dec21?.status)

        val dec20 = parser.findStatusForDate(result.rows, LocalDate.of(2026, 12, 20))
        assertEquals(ParkingStatus.PARTIALLY_AUTHORIZED_EVEN, dec20?.status)

        val dec19 = parser.findStatusForDate(result.rows, LocalDate.of(2026, 12, 19))
        assertEquals(ParkingStatus.PARTIALLY_AUTHORIZED_ODD, dec19?.status)

        val dec18 = parser.findStatusForDate(result.rows, LocalDate.of(2026, 12, 18))
        assertEquals(ParkingStatus.PROHIBITED, dec18?.status)
    }

    @Test
    fun `impaires never matches paires due to strict word boundaries`() {
        assertEquals(
            ParkingStatus.AUTHORIZED_ODD,
            parser.classifyMunicipalStatus("Autorisé du côté des adresses impaires"),
        )
        assertEquals(
            ParkingStatus.AUTHORIZED_EVEN,
            parser.classifyMunicipalStatus("Autorisé du côté des adresses paires"),
        )
        assertEquals(
            ParkingStatus.PARTIALLY_AUTHORIZED_ODD,
            parser.classifyMunicipalStatus("Autorisé partiellement (côté impair seulement)"),
        )
        assertEquals(
            ParkingStatus.PARTIALLY_AUTHORIZED_EVEN,
            parser.classifyMunicipalStatus("Autorisation partielle - côté pair"),
        )
    }

    @Test
    fun `partial authorization is detected before general authorization and never guesses parity`() {
        assertEquals(
            ParkingStatus.PARTIALLY_AUTHORIZED_EVEN,
            parser.classifyMunicipalStatus("Autorisé partiellement du côté des adresses paires (certaines rues interdites)"),
        )
        // Missing street side must NEVER be inferred from date parity -> fail safe to UNAVAILABLE
        assertEquals(
            ParkingStatus.UNAVAILABLE,
            parser.classifyMunicipalStatus("Autorisé partiellement"),
        )
        assertEquals(
            ParkingStatus.UNAVAILABLE,
            parser.classifyMunicipalStatus("Stationnement autorisé"),
        )
        // Ambiguous text mentioning both sides -> UNAVAILABLE
        assertEquals(
            ParkingStatus.UNAVAILABLE,
            parser.classifyMunicipalStatus("Autorisé adresses paires et impaires"),
        )
    }

    @Test
    fun `prohibited status variations are classified as PROHIBITED`() {
        assertEquals(ParkingStatus.PROHIBITED, parser.classifyMunicipalStatus("Interdit"))
        assertEquals(ParkingStatus.PROHIBITED, parser.classifyMunicipalStatus("Stationnement interdit"))
        assertEquals(ParkingStatus.PROHIBITED, parser.classifyMunicipalStatus("Non autorisé"))
        assertEquals(ParkingStatus.PROHIBITED, parser.classifyMunicipalStatus("INTERDIT sur tout le territoire"))
        assertEquals(ParkingStatus.PROHIBITED, parser.classifyMunicipalStatus("Aucun stationnement permis"))
    }

    @Test
    fun `french date parsing supports 1er, 1, non-breaking spaces, missing accents, weekdays, and missing year`() {
        val refDec = LocalDate.of(2026, 12, 31)

        assertEquals(
            LocalDate.of(2027, 1, 1),
            parser.parseFrenchDate("1er\u00A0janvier\u00A02027", refDec),
        )
        assertEquals(
            LocalDate.of(2027, 1, 1),
            parser.parseFrenchDate("1 janvier 2027", refDec),
        )
        assertEquals(
            LocalDate.of(2026, 12, 22),
            parser.parseFrenchDate("Mardi 22 decembre 2026", refDec),
        )
        // Without explicit year across December -> January transition
        assertEquals(
            LocalDate.of(2027, 1, 1),
            parser.parseFrenchDate("1er janvier", refDec),
        )
        assertEquals(
            LocalDate.of(2026, 12, 31),
            parser.parseFrenchDate("31 décembre", LocalDate.of(2027, 1, 2)),
        )
    }

    @Test
    fun `february 29 leap year handling succeeds in 2028 and rejects invalid non-leap year 2026`() {
        assertEquals(
            LocalDate.of(2028, 2, 29),
            parser.parseFrenchDate("29 février 2028", LocalDate.of(2028, 2, 28)),
        )
        assertEquals(
            LocalDate.of(2028, 2, 29),
            parser.parseFrenchDate("29 février", LocalDate.of(2028, 2, 28)),
        )
        assertNull(
            parser.parseFrenchDate("29 février 2026", LocalDate.of(2026, 2, 28)),
        )
    }

    @Test
    fun `missing target date returns null and never falls back to first row`() {
        val html = """
            <html><body>
              <h3>Calendrier récapitulatif</h3>
              <table>
                <tr><th>Date</th><th>Statut</th></tr>
                <tr><td>22 décembre 2026</td><td>Autorisé du côté des adresses paires</td></tr>
                <tr><td>21 décembre 2026</td><td>Interdit</td></tr>
              </table>
            </body></html>
        """.trimIndent()

        val result = parser.parse(html, LocalDate.of(2026, 12, 22))
        assertTrue(result.foundCalendarTable)
        assertNull(parser.findStatusForDate(result.rows, LocalDate.of(2026, 12, 23)))
    }

    @Test
    fun `invalid or modified html fails safely without crashing`() {
        val emptyResult = parser.parse("", LocalDate.of(2026, 12, 22))
        assertFalse(emptyResult.foundCalendarTable)
        assertTrue(emptyResult.rows.isEmpty())

        val unrelatedHtml = """
            <html><body>
              <h1>Heures d'ouverture</h1>
              <table>
                <tr><th>Jour</th><th>Heures</th></tr>
                <tr><td>Lundi</td><td>8 h 30 à 16 h 30</td></tr>
              </table>
            </body></html>
        """.trimIndent()
        val unrelatedResult = parser.parse(unrelatedHtml, LocalDate.of(2026, 12, 22))
        assertFalse(unrelatedResult.foundCalendarTable)
        assertTrue(unrelatedResult.rows.isEmpty())
    }
}
