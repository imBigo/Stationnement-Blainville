package com.example.loisirs

import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import java.io.IOException
import java.text.Normalizer
import java.util.Locale

internal enum class Sport(val label: String, val slug: String) {
    ICE("Patinoires", "etat-des-patinoires"),
    BALL("Baseball", "etat-des-terrains-de-baseball");

    val url get() = "https://blainville.ca/activites/installations-recreatives/$slug"
}

internal enum class Condition(val label: String) {
    OPEN("Ouvert"), OUTSIDE("Hors horaire"), CLOSED("Fermé"), TEMPORARY("Fermé temporairement"), UNKNOWN("À vérifier")
}

internal data class Hours(val title: String, val lines: List<String>)
internal data class Facility(
    val park: String,
    val kind: String,
    val condition: Condition,
    val notice: String,
    val address: String,
    val cityUrl: String,
    val mapUrl: String?,
    val hours: List<Hours>,
    val site: CityPoint? = null,
) {
    val point get() = mapUrl?.parkSlug()?.let { slug -> site?.takeIf { it.slug == slug }?.point ?: parkPoints[slug] }
    val parkKey = park.normalized()
    val searchTerms = "$park $kind $address".normalized()
    val shortName = kind.removePrefix("Patinoire ").removePrefix("Terrain ")
        .replaceFirstChar { it.uppercaseChar() }
}

internal data class Report(val published: String?, val facilities: List<Facility>) {
    val openCount = facilities.count { it.condition == Condition.OPEN }

    fun byPark(query: String, openOnly: Boolean, starsOnly: Boolean, stars: Set<String>): List<List<Facility>> {
        val tokens = query.normalized().split(' ')
        return facilities.filter { f ->
            (!openOnly || f.condition == Condition.OPEN) &&
                (!starsOnly || f.parkKey in stars) && tokens.all { it in f.searchTerms }
        }.groupBy { it.parkKey }.values.sortedByDescending { it.first().parkKey in stars }
    }
}

private val accents = Regex("\\p{M}+")
private val separators = Regex("[^a-z0-9]+")
private val spacing = Regex("[\\s\\u00a0\\u202f]+")
internal fun String.normalized() = Normalizer.normalize(lowercase(Locale.ROOT), Normalizer.Form.NFD)
    .replace(accents, "").replace(separators, " ").trim()
private fun Element.clean() = text().replace(spacing, " ").trim()

internal object FacilityParser {
    private val stamp = Regex("""(?i)^Dernière mise à jour(?: effectuée)?(?: le)?\s*[:–-]?\s*(.+)$""")
    private val anchor = Regex("[a-zA-Z0-9_-]+")
    private val mapLink = Regex("""https://blainville\.ca/carte-interactive/[a-zA-Z0-9_/-]+""")

    // An accordion marked li.open is expanded, not necessarily open for skating.
    // Only the municipal status field counts. Schedules contain unrelated closures.
    private fun condition(status: Element?): Condition {
        if (status == null) return Condition.UNKNOWN
        val value = status.clean().normalized()
        return when {
            value in setOf("ouvert", "ouverte", "ouverts", "ouvertes") &&
                !status.hasClass("close") && !status.hasClass("closed") -> Condition.OPEN
            value in setOf("ferme", "fermee", "fermes", "fermees") -> Condition.CLOSED
            value.contains("ferme") && value.contains("temporaire") -> Condition.TEMPORARY
            else -> Condition.UNKNOWN
        }
    }

    fun parse(sport: Sport, html: String): Report {
        val document = Jsoup.parse(html, sport.url)
        val published = document.select("p").firstNotNullOfOrNull {
            stamp.matchEntire(it.clean())?.groupValues?.get(1)?.take(80)
        }
        val facilities = document.select("ul.drawers > li").mapNotNull { row ->
            val header = row.selectFirst(".toggle") ?: return@mapNotNull null
            val kind = header.selectFirst("h5")?.clean().orEmpty()
            val park = header.selectFirst("h4")?.clean().orEmpty()
            val name = kind.normalized()
            val expected = when (sport) {
                Sport.ICE -> name.startsWith("patinoire") || name.startsWith("anneau")
                Sport.BALL -> name.startsWith("terrain")
            }
            if (!expected || park.isBlank()) return@mapNotNull null
            val status = header.select(".etat").singleOrNull()
            val drawer = row.selectFirst(".drawer .dynamic")
            val address = drawer?.selectFirst("p")?.clean().orEmpty()
            val hours = drawer?.select("h4")?.mapNotNull { heading ->
                val list = heading.nextElementSibling() ?: return@mapNotNull null
                if (list.tagName() != "ul") return@mapNotNull null
                Hours(heading.clean(), list.select("li").map { it.clean() })
            }.orEmpty()
            val fragment = row.id().removePrefix("rubrique").takeIf { anchor.matches(it) }
            val url = if (fragment == null) sport.url else sport.url + "#" + fragment
            Facility(
                park, kind, condition(status), status?.clean().orEmpty(), address, url,
                drawer?.selectFirst("a.carte")?.absUrl("href")?.takeIf { mapLink.matches(it) }, hours,
            )
        }
        if (facilities.isEmpty()) throw IOException("Aucune fiche municipale reconnue")
        return Report(published, facilities)
    }
}
