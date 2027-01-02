package com.example.loisirs

import android.util.Xml
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader
import kotlin.math.abs
import kotlin.math.roundToInt

internal data class LayerSource(val id: Int, val url: String, val district: String?) {
    companion object {
        private val file = Regex("""https://blainville\.ca/storage/app/uploads/public/(?:[a-zA-Z0-9_-]+/){1,8}[a-zA-Z0-9_-]+\.kml""")
        private val title = Regex("""District (\d+) [-–] ([^\t\r\n]{1,100})""")
        val ids = (1..12).toList() + CycleKind.entries.map { it.id }.sorted()

        // Accept only the City's existing district and cycle categories. Other records can also contain KML.
        fun fromCatalog(json: String): List<LayerSource> {
            val rows = JSONObject(json).getJSONObject("data").getJSONArray("pois")
            val sources = mutableListOf<LayerSource>()
            for (i in 0 until rows.length()) {
                val row = rows.optJSONObject(i) ?: continue
                val tags = row.categories()
                if (67 !in tags && 94 !in tags) continue
                val url = row.optString("kml")
                if (!file.matches(url)) return emptyList()
                if (67 in tags) {
                    val match = title.matchEntire(row.optString("nom")) ?: return emptyList()
                    val id = match.groupValues[1].toIntOrNull() ?: return emptyList()
                    if (id !in 1..12) return emptyList()
                    sources += LayerSource(id, url, match.groupValues[2])
                } else {
                    val kind = CycleKind.entries.singleOrNull { it.id in tags } ?: return emptyList()
                    if (row.optString("slug") != kind.label.normalized().replace(' ', '-')) return emptyList()
                    sources += LayerSource(kind.id, url, null)
                }
            }
            return sources.sortedBy { it.id }.takeIf {
                it.map { s -> s.id } == ids && it.distinctBy { s -> s.url }.size == ids.size
            }.orEmpty()
        }
    }
}

// Convert changed municipal KML files to the same compact, six-decimal format as the offline map.
internal object MunicipalKml {
    private data class Point(val lat: Int, val lon: Int)
    private val token = Regex("""\S+""")

    fun rows(source: LayerSource, xml: String): String {
        require(!xml.contains("<!DOCTYPE", ignoreCase = true))
        val reader = Xml.newPullParser()
        reader.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        reader.setInput(StringReader(xml))
        val parents = mutableListOf<String>()
        val result = mutableListOf<String>()
        var total = 0
        var shapes = 0
        while (reader.next() != XmlPullParser.END_DOCUMENT) {
            when (reader.eventType) {
                XmlPullParser.START_TAG -> {
                    require(reader.depth <= 60)
                    val tag = reader.name
                    if (reader.depth == 1) require(tag == "kml")
                    if (tag == "innerBoundaryIs") error("Unsupported district hole")
                    if (tag == (if (source.district == null) "LineString" else "Polygon")) shapes++
                    if (tag != "coordinates") {
                        parents.add(tag)
                        continue
                    }
                    val district = source.district
                    if (district != null) {
                        require(parents.takeLast(3) == listOf("Polygon", "outerBoundaryIs", "LinearRing"))
                    } else require(parents.lastOrNull() == "LineString")
                    val points = mutableListOf<Point>()
                    for (pair in token.findAll(reader.nextText())) {
                        val fields = pair.value.split(',', limit = 3)
                        val lon = fields[0].toDouble()
                        val lat = fields[1].toDouble()
                        require(lat in 45.60..45.74 && lon in -73.97..-73.76)
                        val point = Point((lat * 1e6).roundToInt(), (lon * 1e6).roundToInt())
                        if (points.lastOrNull() != point) points.add(point)
                        require(++total <= 60000)
                    }
                    require(points.size in 2..15000 && result.size < 1000)
                    val prefix = if (district == null) "${source.id}" else {
                        require(result.isEmpty() && points.size >= 4 && points.first() == points.last())
                        val label = label(points)
                        "${source.id}\t$district\t${label.lat}\t${label.lon}"
                    }
                    result.add("$prefix\t${encode(points)}")
                }
                XmlPullParser.END_TAG -> parents.removeAt(parents.lastIndex)
            }
        }
        require(result.isNotEmpty() && result.size == shapes)
        return result.joinToString("\n")
    }

    // Find a wide interior span even for concave districts, as in scripts/map_layers.py.
    private fun label(points: List<Point>): Point {
        val south = points.minOf { it.lat }
        val north = points.maxOf { it.lat }
        var best = 0.0
        var label: Point? = null
        for (i in 1..19) {
            val y = south + (north - south) * i / 20
            val xs = points.zipWithNext { a, b ->
                if ((a.lat > y) == (b.lat > y)) null
                else a.lon + (y - a.lat).toDouble() * (b.lon - a.lon) / (b.lat - a.lat)
            }.filterNotNull().sorted()
            for (j in 1 until xs.size step 2) {
                val weight = (xs[j] - xs[j - 1]) * (1 - abs(i - 10) / 12.0)
                if (weight > best) {
                    best = weight
                    label = Point(y, ((xs[j] + xs[j - 1]) / 2).roundToInt())
                }
            }
        }
        return requireNotNull(label)
    }

    private fun encode(points: List<Point>) = buildString {
        fun delta(value: Int) {
            var n = (value shl 1) xor (value shr 31)
            while (n >= 32) {
                append((95 + (n and 31)).toChar())
                n = n ushr 5
            }
            append((63 + n).toChar())
        }
        var last = Point(0, 0)
        for (p in points) {
            delta(p.lat - last.lat)
            delta(p.lon - last.lon)
            last = p
        }
    }
}
