package com.example.loisirs

import android.content.res.AssetManager
import androidx.compose.ui.graphics.Color
import kotlin.math.*

internal enum class CycleKind(val id: Int, val label: String, val color: Color, val dash: Float = 0f) {
    PATH(97, "En site propre", Color(0xFF007F9E)),
    ROAD(100, "Sur route", Color(0xFF6A43BB)),
    SHARED(95, "Chaussée désignée", Color(0xFF305AC1), 7f),
    STONE(96, "Criblure de pierre", Color(0xFFA95A13), 3f),
    GREEN(98, "La Route verte", Color(0xFF008447)),
    UNFRIENDLY(99, "Non conviviale", Color(0xFFC02A3C), 4f),
}

internal data class District(val number: Int, val name: String, val label: World, val boundary: List<World>) {
    val title get() = "$number · $name"
    val color get() = districtColors[number - 1]
}

private val districtColors = listOf(
    Color(0xFF555CBD), Color(0xFFDA9026), Color(0xFF33787F), Color(0xFFD45241),
    Color(0xFF9057AC), Color(0xFFE29327), Color(0xFF3166BE), Color(0xFFC64D69),
    Color(0xFFBE443B), Color(0xFF507FCE), Color(0xFF497CC4), Color(0xFFCF7731),
)

internal data class CycleSection(val kind: CycleKind, val points: List<World>) {
    val bounds = WorldBounds(points)

    // Distances in projected map units, so hit tolerance follows the zoom.
    fun distanceTo(p: World, limit: Double): Double {
        if (p.x < bounds.min.x - limit || p.x > bounds.max.x + limit ||
            p.y < bounds.min.y - limit || p.y > bounds.max.y + limit)
            return Double.POSITIVE_INFINITY
        var best = Double.POSITIVE_INFINITY
        for (i in 1 until points.size) {
            val a = points[i - 1]
            val dx = points[i].x - a.x
            val dy = points[i].y - a.y
            val px = p.x - a.x
            val py = p.y - a.y
            val length2 = dx * dx + dy * dy
            val t = if (length2 == 0.0) 0.0 else ((px * dx + py * dy) / length2).coerceIn(0.0, 1.0)
            best = min(best, hypot(px - dx * t, py - dy * t))
        }
        return best
    }
}

internal class CityLayers(val districts: List<District>, val sections: List<CycleSection>) {
    val geometry = LayerGeometry(districts, sections)

    fun districtAt(point: World) = districts.firstOrNull { point.inside(it.boundary) }

    fun routeAt(point: World, kinds: Set<CycleKind>, zoomScale: Double): CycleKind? {
        var nearest = 8.0 / zoomScale
        var found: CycleKind? = null
        for (line in sections) {
            if (line.kind !in kinds) continue
            val distance = line.distanceTo(point, nearest)
            if (distance < nearest || (distance == nearest && found != null && line.kind > found)) {
                nearest = distance
                found = line.kind
            }
        }
        return found
    }

    companion object {
        fun load(assets: AssetManager) = assets.open("carte.txt").bufferedReader().useLines { parse(it) }

        fun parse(lines: Sequence<String>): CityLayers {
            val districts = mutableListOf<District>()
            val sections = mutableListOf<CycleSection>()
            for (line in lines) {
                val fields = line.split('\t')
                val id = fields.first().toInt()
                val points = decode(fields.last())
                require(points.size >= 2)
                if (fields.size == 5) {
                    require(points.size >= 4 && points.first() == points.last())
                    val label = ParkPoint(fields[2].toInt() / 1e6, fields[3].toInt() / 1e6).project()
                    require(label.inside(points))
                    districts += District(id, fields[1], label, points)
                } else {
                    require(fields.size == 2)
                    sections += CycleSection(CycleKind.entries.single { it.id == id }, points)
                }
            }
            require(districts.map { it.number } == (1..12).toList())
            require(sections.map { it.kind }.toSet() == CycleKind.entries.toSet())
            return CityLayers(districts, sections)
        }

        // One line per independent path. See scripts/map_layers.py.
        private fun decode(encoded: String): List<World> {
            var i = 0
            fun delta(): Int {
                var n = 0
                var shift = 0
                do {
                    val chunk = encoded[i++].code - 63
                    require(chunk in 0..63 && shift <= 25)
                    n = n or ((chunk and 31) shl shift)
                    shift += 5
                } while (chunk >= 32)
                return (n ushr 1) xor -(n and 1)
            }
            return buildList {
                var lat = 0
                var lon = 0
                while (i < encoded.length) {
                    lat += delta()
                    lon += delta()
                    require(lat in 45600000..45740000 && lon in -73970000..-73760000)
                    add(ParkPoint(lat / 1e6, lon / 1e6).project())
                }
            }
        }
    }
}
