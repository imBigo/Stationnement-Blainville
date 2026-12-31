package com.example.loisirs

import kotlin.math.*

// Use the same projected polygon as the blue outline. No service calls or lists of special IDs.
internal fun World.inside(outline: List<World>): Boolean {
    var previous = outline.lastOrNull() ?: return true
    var inside = false
    for (next in outline) {
        if ((previous.y > y) != (next.y > y)) {
            val crossing = previous.x + (next.x - previous.x) * (y - previous.y) / (next.y - previous.y)
            if (x < crossing) inside = !inside
        }
        previous = next
    }
    return inside
}

internal data class MapGroup<T : MapTarget>(val items: List<T>, val anchor: World, val label: World)

// Reserve the outlying sites first. When a numbered group would overlap a site,
// move its label to the closest free spot. Never change the actual tap/zoom destination.
internal fun <T : MapTarget> mapGroups(
    pins: List<T>, outside: Set<String>, camera: Camera,
): List<MapGroup<T>> {
    if (outside.isEmpty()) return clusters(pins, camera).map {
        val anchor = it.midpoint()
        MapGroup(it, anchor, anchor)
    }
    val (external, local) = pins.partition { it.mapKey in outside }
    val groups = external.map { listOf(it) } + clusters(local, camera).sortedBy { it.size }
    val placed = mutableListOf<MapGroup<T>>()
    val scale = camera.worldSize
    val gap = 52.0 / scale
    fun available(center: World) = placed.none {
        val dx = center.x - it.label.x
        val dy = center.y - it.label.y
        dx * dx + dy * dy < gap * gap
    }
    fun labelFor(anchor: World): World {
        if (available(anchor)) return anchor
        // Work in map coordinates so the labels don't jump when panning.
        val nearest = placed.minBy { hypot(anchor.x - it.label.x, anchor.y - it.label.y) }.label
        val direction = atan2(anchor.y - nearest.y, anchor.x - nearest.x)
        for (distance in 4..104 step 4) {
            for (index in 0..15) {
                val angle = direction + (if (index % 2 == 0) index / 2 else -(index + 1) / 2) * PI / 8
                val test = World(anchor.x + cos(angle) * distance / scale,
                    anchor.y + sin(angle) * distance / scale)
                if (available(test)) return test
            }
        }
        return anchor
    }
    for (group in groups) {
        val anchor = group.midpoint()
        placed += MapGroup(group, anchor, labelFor(anchor))
    }
    return placed
}
