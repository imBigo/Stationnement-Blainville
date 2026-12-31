package com.example.loisirs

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

internal data class MapGroup<T : MapTarget>(val items: List<T>, val anchor: World)

private fun World.distanceSquared(other: World): Double {
    val dx = x - other.x
    val dy = y - other.y
    return dx * dx + dy * dy
}

// Reserve outlying sites first. Start near the city centre, then cover the largest
// remaining gap. This order is computed once per filter, independent of zoom and pan.
internal fun <T : MapTarget> anchorOrder(pins: List<T>, outside: Set<String>): List<T> {
    if (outside.isEmpty()) return pins
    val (external, local) = pins.sortedBy { it.mapKey }.partition { it.mapKey in outside }
    if (local.isEmpty()) return external
    val order = external.toMutableList()
    val center = local.midpoint()
    val remaining = local.toMutableList()
    var next = local.minBy { it.world.distanceSquared(center) }
    val nearest = mutableMapOf<String, Double>()
    while (remaining.isNotEmpty()) {
        order += next
        remaining.remove(next)
        for (pin in remaining) {
            val distance = pin.world.distanceSquared(next.world)
            nearest[pin.mapKey] = minOf(distance, nearest[pin.mapKey] ?: Double.MAX_VALUE)
        }
        next = remaining.maxByOrNull { nearest.getValue(it.mapKey) } ?: break
    }
    return order
}

// A pin can be grouped, but never moved. Every badge in this layout is centred on
// an actual member, even when the entire city is only a few touch targets wide.
internal fun <T : MapTarget> mapGroups(
    pins: List<T>, outside: Set<String>, camera: Camera,
    ordered: List<T> = anchorOrder(pins, outside),
): List<MapGroup<T>> {
    if (outside.isEmpty()) return clusters(pins, camera).map { MapGroup(it, it.midpoint()) }
    val gap = 52.0 / camera.worldSize
    val groups = mutableListOf<MutableList<T>>()
    val hidden = mutableListOf<T>()
    for (pin in ordered) {
        if (groups.any { pin.world.distanceSquared(it.first().world) < gap * gap }) {
            hidden += pin
        } else groups.add(mutableListOf(pin))
    }
    for (pin in hidden) {
        val external = pin.mapKey in outside
        // Prefer a neighbour on the same side of the boundary. For sparse
        // filtered results don't group a site with a distant one across town.
        val target = groups.minBy { group ->
            val anchor = group.first()
            val d = pin.world.distanceSquared(anchor.world)
            if (external == (anchor.mapKey in outside) && d < 4 * gap * gap) d - 4 * gap * gap else d
        }
        target += pin
    }
    return groups.map { MapGroup(it, it.first().world) }
}
