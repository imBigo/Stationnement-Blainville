package com.example.loisirs

import java.io.File
import java.io.IOException
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

class FacilitiesTest {
    private fun item(park: String, type: String, status: String, anchor: String = "parc-test") = """
        <li class="open" id="rubrique$anchor"><div class="toggle"><div class="flex"><div>
        <h5>$type</h5><h4>$park</h4>$status</div></div></div>
        <div class="drawer"><div><div class="dynamic">
        <div class="voirCarte"><a class="carte" href="/carte-interactive/test">Carte</a></div>
        <p>12, 1<sup>re</sup> Avenue</p><h4>Horaire des Fêtes</h4>
        <ul><li>25 décembre : fermé</li></ul></div></div></div></li>
    """
    private fun sheet(content: String) = """
        <p><em>Dernière mise à jour effectuée le 8 décembre 2026 à 17:12</em></p>
        <ul class="drawers plus">$content</ul>
    """

    @Test fun separateSurfacesAndOfficialClosures() {
        val report = FacilityParser.parse(Sport.ICE, sheet(
            item("Parc Blainville", "Patinoire avec bandes", "<p class='etat close'>Fermé</p>", "parc-blainville-1") +
            item("Parc équestre", "Patinoire sans bandes", "<p class='etat open'>Ouverte</p>") +
            item("Parc équestre", "Anneau de glace", "<p class='etat'>Fermé temporairement</p>")
        ))
        assertEquals("8 décembre 2026 à 17:12", report.published)
        assertEquals(listOf(Condition.CLOSED, Condition.OPEN, Condition.TEMPORARY),
            report.facilities.map { it.condition })
        val first = report.facilities.first()
        assertEquals(Sport.ICE.url + "#parc-blainville-1", first.cityUrl)
        assertEquals("https://blainville.ca/carte-interactive/test", first.mapUrl)
        assertEquals("12, 1re Avenue", first.address)
        assertEquals("25 décembre : fermé", first.hours.single().lines.single())
        val stars = setOf("parc equestre")
        assertEquals(2, report.byPark("", false, false, stars).first().size)
        assertEquals(2, report.byPark("", false, true, stars).single().size)
        assertEquals("Sans bandes", report.byPark("equestre", true, false, stars).single().single().shortName)
        assertTrue(report.byPark("blainville", true, false, stars).isEmpty())
    }

    @Test fun neverInferOpenFromScheduleOrAmbiguousStatus() {
        for (value in listOf("", "<p class='etat'>Ouvert sous réserve</p>", "<p class='etat close'>Ouvert</p>",
            "<p class='etat'>Ouvert</p><p class='etat'>Fermé</p>")) {
            val report = FacilityParser.parse(Sport.BALL, sheet(item("Parc A", "Terrain naturel #2", value)))
            assertEquals(Condition.UNKNOWN, report.facilities.single().condition)
            assertEquals(0, report.openCount)
        }
    }

    @Test(expected = IOException::class) fun wrongPageFails() {
        FacilityParser.parse(Sport.BALL, sheet(item("Parc A", "Anneau de glace", "")))
    }

    @Test fun liveMunicipalPagesWhenAvailable() {
        val path = System.getenv("BL_VILLE") ?: return
        val sources = Sport.entries.filter { File(path, it.slug).isFile }
        assumeTrue(sources.isNotEmpty())
        sources.forEach { sport ->
            val report = FacilityParser.parse(sport, File(path, sport.slug).readText())
            val list = report.facilities
            println("Municipal $sport • ${report.published} • ${list.size} fiches • ${list.groupingBy { it.condition }.eachCount()}")
            assertTrue(list.any { it.condition != Condition.UNKNOWN })
            assertTrue(list.any { it.address.isNotBlank() })
            assertNotNull(report.published)
            val time = java.time.LocalDateTime.parse("2026-12-29T16:45")
            val points = list.mapNotNull { it.point }.distinct()
            val holidays = list.filter { it.hours.schedule(time.toLocalDate()).today?.day == "29 décembre" }
            println("Municipal $sport • ${points.size} parcs géolocalisés • ${holidays.size} horaires du 29 décembre")
            assertTrue(list.all { it.point != null })
            if (sport == Sport.ICE && holidays.isNotEmpty()) {
                assertTrue(holidays.all { it.hours.schedule(time.toLocalDate())
                    .condition(Condition.OPEN, time.toLocalTime()) == Condition.OPEN })
            }
        }
    }
}
