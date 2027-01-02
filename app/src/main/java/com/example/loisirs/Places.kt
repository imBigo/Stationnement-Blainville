package com.example.loisirs

import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import java.io.IOException

// Identifiers used by the City's interactive map. A site may match several filters.
internal enum class PlaceTopic(val label: String, val ids: Set<Int>) {
    PARK("Parcs et nature", setOf(1, 57, 73, 23)),
    CULTURE("Culture", setOf(10, 30, 77, 78, 84, 102)),
    SPORT("Sports", setOf(6, 9, 12, 13, 15, 18, 19, 20, 21, 24, 25, 26, 27, 41, 44, 58, 70, 71, 81, 86, 103)),
    SERVICES("Services publics", setOf(28, 29, 31, 32, 33, 35, 37, 39, 40, 42)),
    SCHOOL("Écoles", setOf(36)),

}

// Parking, charging and bike repair describe amenities, not the kind of place.
internal val accessServices = setOf(43, 11, 69)
internal val amenities = linkedMapOf(
    16 to "Jeux d’eau", 17 to "Parc à chiens", 23 to "Sentiers pédestres",
    13 to "Butte à glisser", 5 to "Aire de jeux", 10 to "Bibliothèque",
    41 to "Piscine", 11 to "Borne de recharge", 43 to "Stationnement",
    69 to "Réparation de vélos", 57 to "Boisé", 6 to "Baseball", 9 to "Aréna",
    12 to "Basketball", 14 to "Chalet à louer", 15 to "Football",
    18 to "Patinoire ou anneau de glace", 19 to "Pétanque", 20 to "Pickleball",
    21 to "Piste d’athlétisme", 24 to "Skatepark", 25 to "Soccer", 26 to "Tennis",
    27 to "Volleyball", 28 to "Sécurité incendie", 29 to "Centre communautaire",
    30 to "Exposition", 31 to "Ateliers municipaux", 32 to "Comptoir multiservices",
    33 to "Cour municipale", 34 to "Défibrillateur", 35 to "Écocentre",
    36 to "École", 37 to "Hôtel de ville", 39 to "La Zone", 40 to "Maison des associations",
    42 to "Police", 44 to "Village équestre", 58 to "Jeux de fer", 70 to "Gymnastique",
    71 to "Judo", 73 to "Jardin communautaire", 77 to "Circuit historique",
    78 to "Spectacles", 81 to "Course à pied", 83 to "Boîte à jouer", 84 to "Place de l’étang",
    85 to "Boîte à livres", 86 to "Station d’entraînement", 102 to "Piano public", 103 to "Ping-pong",
)

internal data class CityPoint(
    val id: Int, val name: String, val slug: String, val point: ParkPoint, val tags: Set<Int>,
) {
    val url get() = "https://blainville.ca/carte-interactive/$slug"
    val directions get() = "https://www.google.com/maps/dir/?api=1&destination=${point.latitude},${point.longitude}"
}

internal data class Place(val sites: List<CityPoint>) : MapTarget {
    val main = sites.first()
    val tags = sites.flatMapTo(mutableSetOf()) { it.tags }
    // Assign one primary section. A park with a tennis court stays searchable under Sports.
    private val matchedTopics = PlaceTopic.entries.filter { group -> group.ids.any { it in tags } }
    val topic = when {
        36 in tags -> PlaceTopic.SCHOOL
        1 in tags || main.name.normalized().startsWith("parc ") -> PlaceTopic.PARK
        else -> matchedTopics.firstOrNull() ?: PlaceTopic.SERVICES
    }
    val topics = (matchedTopics + topic).distinct()
    val featuresById = amenities.filterKeys { it in tags }
    val features = featuresById.values.toList()
    override val world = main.point.project()
    override val mapKey = main.id.toString()
    override val mapTitle = main.name
    private val keywords = buildList {
        add(mapTitle)
        addAll(topics.map { it.label })
        addAll(features)
        if (5 in tags) add("balançoires modules enfants")
        if (17 in tags) add("canin")
        if (11 in tags) add("électrique")
        if (34 in tags) add("DEA")
    }.joinToString(" ").normalized().split(' ')
    // Search word prefixes so “jeux eau” won't match the end of “Fontainebleau”.
    fun matches(words: List<String>) = words.all { word ->
        keywords.any { it.startsWith(word) || (word.length > 3 && word == it + "s") }
    }
}

internal fun List<Place>.matchingPlaces(
    query: String, topic: PlaceTopic?, services: Set<Int>, favoritesOnly: Boolean, stars: Set<String>,
): List<Place> {
    val words = query.normalized().split(' ')
    return filter { place ->
        (!favoritesOnly || place.mapKey in stars) && (topic == null || topic in place.topics) &&
            place.tags.containsAll(services) && place.matches(words)
    }.sortedByDescending { it.mapKey in stars }
}

internal data class PlaceSection(val topic: PlaceTopic?, val places: List<Place>) {
    val key get() = topic?.name ?: "favorites"
    val title get() = topic?.label ?: "Mes favoris"
}

internal fun List<Place>.sections(stars: Set<String>): List<PlaceSection> {
    val groups = groupBy { if (it.mapKey in stars) null else it.topic }
    return (listOf(null) + PlaceTopic.entries).mapNotNull { topic ->
        groups[topic]?.let { PlaceSection(topic, it) }
    }
}

internal data class PlaceInfo(val address: String, val hours: String, val phone: String)

internal fun JSONObject.categories(): Set<Int> = when (val ids = opt("categoriesID")) {
    is JSONArray -> (0 until ids.length()).map { ids.optInt(it) }.toSet()
    is JSONObject -> ids.keys().asSequence().map { ids.optInt(it) }.toSet()
    else -> emptySet()
}

internal object PlacesParser {
    const val URL = "https://blainville.ca/api/v1/pois"
    private val slug = Regex("[a-z0-9-]{1,150}")

    fun parse(data: String): List<Place> {
        val result = JSONObject(data)
        if (result.optString("status") != "success") throw IOException("Catalogue indisponible")
        val records = result.getJSONObject("data").getJSONArray("pois")
        val points = buildList {
            for (i in 0 until records.length()) {
                val row = records.optJSONObject(i) ?: continue
                val position = row.optJSONObject("position") ?: continue
                val point = ParkPoint(position.optDouble("lat"), position.optDouble("lng"))
                if (point.latitude !in 45.60..45.74 || point.longitude !in -73.97..-73.76) continue
                // Sparse PHP arrays arrive as objects. Their values are category IDs.
                val tags = row.categories()
                // Municipal sites and parks only. Bicycle racks at shops are not shop listings.
                if (1 !in tags && 2 !in tags) continue
                val id = row.optInt("id")
                val name = (row.opt("nom") as? String)?.trim() ?: continue
                val path = row.opt("slug") as? String ?: continue
                if (id <= 0 || name.length !in 1..150 || !slug.matches(path)) continue
                add(CityPoint(id, name, path, point, tags))
            }
        }.distinctBy { it.id }
        if (points.isEmpty()) throw IOException("Aucun lieu reconnu")
        // Combine park + parking/service entries, retaining separate destination coordinates.
        val parks = points.filter { 1 in it.tags }.associateBy { it.name.normalized() }
        return points.groupBy { p ->
            val park = parks[p.name.normalized()]
            if (park != null && 1 !in p.tags && (43 in p.tags || 69 in p.tags)) park.id else p.id
        }.values.map { Place(it.sortedByDescending { site -> 1 in site.tags }) }
            .sortedBy { it.mapTitle.normalized() }
    }

    fun info(page: String, site: CityPoint): PlaceInfo {
        val overlay = Jsoup.parse(page).getElementById("overlayLocation")
            ?: throw IOException("Fiche indisponible")
        if (overlay.selectFirst("[data-markerid]")?.attr("data-markerid") != "${site.slug}-${site.id}")
            throw IOException("Fiche différente")
        val box = overlay.selectFirst(".info") ?: throw IOException("Aucune coordonnée")
        fun field(icon: String): String {
            val section = box.select("p, a").firstOrNull { row ->
                row.select("use").any { it.attr("xlink:href").endsWith("#ico-$icon") }
            } ?: return ""
            return section.wholeText().lines().map { it.trim() }.filter { it.isNotBlank() }
                .joinToString("\n").take(900)
        }
        return PlaceInfo(field("addresse"), field("heure"), field("telephone"))
    }
}
