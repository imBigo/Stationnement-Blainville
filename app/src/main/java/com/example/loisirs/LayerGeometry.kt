package com.example.loisirs

import androidx.compose.ui.graphics.Path

// Use city-relative coordinates for float precision even at street level.
internal val layerOrigin = ParkPoint(45.68, -73.86).project()
internal const val LayerUnits = 33554432.0 // Web Mercator at zoom 17

internal class WorldBounds(val min: World, val max: World) {
    constructor(points: List<World>) : this(
        World(points.minOf { it.x }, points.minOf { it.y }),
        World(points.maxOf { it.x }, points.maxOf { it.y }),
    )

    fun intersects(other: WorldBounds) = max.x >= other.min.x && max.y >= other.min.y &&
        min.x <= other.max.x && min.y <= other.max.y

    fun contains(other: WorldBounds) = min.x <= other.min.x && min.y <= other.min.y &&
        max.x >= other.max.x && max.y >= other.max.y
}

// Douglas-Peucker on projected coordinates. Only the display copies are simplified.
// The source geometry stays intact for hit tests, camera fitting and district membership.
internal fun simplifyLine(points: List<World>, tolerance: Double): List<World> {
    if (points.size <= 2 || tolerance <= 0.0) return points
    val keep = BooleanArray(points.size)
    keep[0] = true
    keep[points.lastIndex] = true
    fun split(start: Int, end: Int, depth: Int) {
        // A path supplied by the City can be arbitrarily jagged. Preserve unsimplified detail at the cap.
        if (depth >= 48) {
            keep.fill(true, start, end + 1)
            return
        }
        val a = points[start]
        val b = points[end]
        val dx = b.x - a.x
        val dy = b.y - a.y
        val length = dx * dx + dy * dy
        var maxDistance = tolerance * tolerance
        var index = -1
        for (i in start + 1 until end) {
            val x = points[i].x - a.x
            val y = points[i].y - a.y
            val t = if (length == 0.0) 0.0 else ((x * dx + y * dy) / length).coerceIn(0.0, 1.0)
            val rx = x - t * dx
            val ry = y - t * dy
            val distance = rx * rx + ry * ry
            if (distance > maxDistance) {
                maxDistance = distance
                index = i
            }
        }
        if (index >= 0) {
            keep[index] = true
            split(start, index, depth + 1)
            split(index, end, depth + 1)
        }
    }
    split(0, points.lastIndex, 0)
    return points.filterIndexed { i, _ -> keep[i] }
}

private class Line(points: List<World>, closed: Boolean = false) {
    val bounds = WorldBounds(points)
    // Each level is valid up to its upper zoom, with at most 1/4 dp of deviation.
    val levels = intArrayOf(12, 14, 16, 17).map { zoom ->
        val reduced = if (zoom == 17) points else simplifyLine(points, 0.25 / (256 shl zoom))
        val shape = if (closed && reduced.size < 4) points else reduced
        val path = Path().apply {
            shape.forEachIndexed { i, point ->
                val x = ((point.x - layerOrigin.x) * LayerUnits).toFloat()
                val y = ((point.y - layerOrigin.y) * LayerUnits).toFloat()
                if (i == 0) moveTo(x, y) else lineTo(x, y)
            }
            if (closed) close()
        }
        path to shape.size
    }
}

// Prepared by the existing background loader. All source paths are read-only after publication.
internal class LayerGeometry(districts: List<District>, sections: List<CycleSection>) {
    private val areas = districts.map { it to Line(it.boundary, closed = true) }
    private val routes = sections.groupBy { it.kind }.mapValues { (kind, lines) ->
        buildList {
            for (line in lines) {
                // Share endpoints at the cuts. Keep dashed lines whole so their phase never jumps.
                val points = line.points
                val stride = if (kind.dash > 0f) points.size else 128
                for (i in 0 until points.lastIndex step stride) {
                    add(Line(points.subList(i, minOf(i + stride + 1, points.size))))
                }
            }
        }
    }

    fun visible(region: WorldBounds, level: Int, districts: Boolean, bikes: Set<CycleKind>): VisiblePaths {
        val areasInView = mutableListOf<Pair<District, Path>>()
        val routesInView = mutableListOf<Pair<CycleKind, Path>>()
        var vertices = 0
        if (districts) for ((area, line) in areas) {
            if (!region.intersects(line.bounds)) continue
            val (path, count) = line.levels[level]
            areasInView += area to path
            vertices += count
        }
        for (kind in CycleKind.entries) {
            if (kind !in bikes) continue
            val before = vertices
            val merged = Path()
            for (line in routes[kind].orEmpty()) {
                if (!region.intersects(line.bounds)) continue
                val (path, count) = line.levels[level]
                merged.addPath(path)
                vertices += count
            }
            if (vertices > before) routesInView += kind to merged
        }
        return VisiblePaths(areasInView, routesInView, vertices)
    }
}

internal class VisiblePaths(
    val districts: List<Pair<District, Path>>,
    val bikes: List<Pair<CycleKind, Path>>,
    val vertices: Int,
)

// One bounded working set per map. Reuse it across small pans and pinch frames.
// Always include a guard band wider than the largest stroke to avoid clipping at the edge.
internal class LayerViewport(
    private val geometry: LayerGeometry, private val districts: Boolean, private val bikes: Set<CycleKind>,
) {
    private var cachedLevel = -1
    private lateinit var cachedRegion: WorldBounds
    private lateinit var paths: VisiblePaths

    fun paths(camera: Camera, width: Double, height: Double): VisiblePaths {
        val level = when {
            camera.zoom <= 12 -> 0
            camera.zoom <= 14 -> 1
            camera.zoom <= 16 -> 2
            else -> 3
        }
        fun region(padding: Double): WorldBounds {
            val dx = (width / 2 + padding) / camera.worldSize
            val dy = (height / 2 + padding) / camera.worldSize
            return WorldBounds(World(camera.center.x - dx, camera.center.y - dy),
                World(camera.center.x + dx, camera.center.y + dy))
        }
        if (level != cachedLevel || !cachedRegion.contains(region(4.0))) {
            cachedRegion = region(96.0)
            paths = geometry.visible(cachedRegion, level, districts, bikes)
            cachedLevel = level
        }
        return paths
    }
}
