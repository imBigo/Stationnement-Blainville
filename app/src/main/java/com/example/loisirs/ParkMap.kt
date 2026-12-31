package com.example.loisirs

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.*

internal interface MapTarget {
    val world: World
    val mapKey: String
    val mapTitle: String
}

internal data class Pin(val surfaces: List<Facility>, override val world: World) : MapTarget {
    override val mapKey get() = item.parkKey
    override val mapTitle get() = item.park
    val item get() = surfaces.first()
    val state get() = listOf(Condition.OPEN, Condition.OUTSIDE, Condition.UNKNOWN,
        Condition.TEMPORARY, Condition.CLOSED).first { state -> surfaces.any { it.condition == state } }
}

internal fun List<MapTarget>.midpoint() = World(sumOf { it.world.x } / size, sumOf { it.world.y } / size)

// Only the merged centre moves. Compare that group again, without restarting the
// entire search on every collision during a pinch. Distances are in screen dp.
internal fun <T : MapTarget> clusters(pins: List<T>, camera: Camera): List<List<T>> {
    val groups = mutableListOf<MutableList<T>>()
    val centers = mutableListOf<World>()
    val threshold = (53.0 / camera.worldSize).let { it * it }
    for (pin in pins.sortedBy { it.world.x }) {
        val next = mutableListOf(pin)
        var center = pin.world
        while (true) {
            val near = centers.indexOfFirst {
                val dx = center.x - it.x
                val dy = center.y - it.y
                dx * dx + dy * dy < threshold
            }
            if (near < 0) break
            next.addAll(groups.removeAt(near))
            centers.removeAt(near)
            center = next.midpoint()
        }
        groups.add(next)
        centers.add(center)
    }
    return groups
}

// Observe before clickable pins. Claim the sequence at the second finger (no pinch
// slop), or once one finger actually pans. A stationary single tap reaches the pin.
private fun Modifier.mapGestures(
    pxPerDp: Double,
    transform: (Double, Double, Double, Double, Double) -> Unit,
) = pointerInput(pxPerDp) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        var travel = Offset.Zero
        var claimed = false
        do {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val pan = event.calculatePan()
            travel += pan
            if (!claimed) {
                claimed = event.changes.count { it.pressed || it.previousPressed } > 1 ||
                    travel.getDistance() > viewConfiguration.touchSlop
            }
            if (claimed) {
                val scale = event.calculateZoom()
                val focus = event.calculateCentroid(useCurrent = false)
                if (focus != Offset.Unspecified && scale.isFinite() && scale > 0f &&
                    (scale != 1f || pan != Offset.Zero)) {
                    transform(pan.x / pxPerDp, pan.y / pxPerDp, scale.toDouble(),
                        (focus.x - size.width / 2f) / pxPerDp,
                        (focus.y - size.height / 2f) / pxPerDp)
                }
                event.changes.forEach { it.consume() }
            }
        } while (event.changes.any { it.pressed })
    }
}

@Composable
internal fun ParkMap(
    groups: List<List<Facility>>, stars: Set<String>, focus: String?, focusRequest: Int,
    fetchTile: suspend (Tile) -> ImageBitmap?, tick: () -> Unit,
    open: (Facility) -> Unit, muted: Boolean, filtered: Boolean,
) {
    val pins = remember(groups) {
        groups.mapNotNull { group ->
            group.firstNotNullOfOrNull { it.point }?.let { Pin(group, it.project()) }
        }
    }
    if (!muted && pins.size < groups.size) {
        Text("Certains parcs sont disponibles seulement dans la liste.",
            style = MaterialTheme.typography.bodySmall)
    }
    CityMap(pins, focus, focusRequest, fetchTile, tick, { open(it.item) }, muted,
        filtered, "Voir tous les parcs") { modifier, cluster, action ->
        ParkMarker(modifier, cluster, stars, muted, action)
    }
}

@Composable
internal fun <T : MapTarget> CityMap(
    pins: List<T>, focus: String?, focusRequest: Int, fetchTile: suspend (Tile) -> ImageBitmap?,
    tick: () -> Unit, open: (T) -> Unit, muted: Boolean, filtered: Boolean, resetLabel: String,
    marker: @Composable (Modifier, List<T>, () -> Unit) -> Unit,
) {
    var nearby by remember(pins) { mutableStateOf<List<T>>(emptyList()) }
    if (nearby.isNotEmpty()) MapPanel("Au même endroit", { nearby = emptyList() }) {
        for (target in nearby.sortedBy { it.mapTitle.normalized() }) {
            TextButton(onClick = { nearby = emptyList(); open(target) },
                modifier = Modifier.fillMaxWidth()) { Text(target.mapTitle) }
        }
    }
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current.density.toDouble()
    val resources = LocalContext.current.resources
    val outline = remember(resources) { municipalOutline(resources) }
    var credits by remember { mutableStateOf(false) }
    if (credits) MapCredits { credits = false }
    var fix by remember { mutableStateOf<MapFix?>(null) }
    BoxWithConstraints(Modifier.fillMaxSize().padding(vertical = 6.dp)
        .clip(RoundedCornerShape(20.dp)).background(colors.surfaceContainer).testTag("park_map")) {
        val width = constraints.maxWidth / density
        val height = (constraints.maxHeight / density - 48).coerceAtLeast(1.0)
        val positions = remember(pins) { pins.map { it.world }.sortedBy { it.x } }
        val outside = remember(pins, outline) {
            pins.filterNot { it.world.inside(outline) }.mapTo(mutableSetOf()) { it.mapKey }
        }
        val initial = remember(outline, positions, width, height) {
            Camera.fit(outline + positions, width, height, overview = true)
        }
        // Empty filters retain the camera and context markers. Non-empty results can be framed.
        var camera by remember { mutableStateOf(initial) }
        LaunchedEffect(positions, focus, focusRequest, filtered, muted, width, height) {
            val target = pins.firstOrNull { it.mapKey == focus }
            camera = when {
                target != null -> Camera(target.world, 15.0)
                muted -> camera
                filtered && positions.isNotEmpty() -> Camera.fit(positions, width, height)
                else -> initial
            }
        }
        val current = camera
        val layers = remember(pins, outside, current.zoom) { mapGroups(pins, outside, current) }
        Column {
            Box(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(0.dp))
                .testTag("map_viewport")
                .mapGestures(density) { dx, dy, scale, x, y ->
                    camera = camera.move(dx, dy, scale, x, y)
                }) {
                BaseMap(current, width, height, fetchTile, tick)
                MapOverlay(current, outline, fix)
                // A tightly spaced pair at street level may need a short leader
                // from a displaced single icon back to its exact geographic point.
                Canvas(Modifier.matchParentSize()) {
                    val scale = current.worldSize * density
                    fun project(p: World) = Offset(center.x + ((p.x - current.center.x) * scale).toFloat(),
                        center.y + ((p.y - current.center.y) * scale).toFloat())
                    for ((items, anchor, label) in layers) {
                        if (items.size > 1 || anchor == label) continue
                        val start = project(anchor)
                        val end = project(label)
                        if ((end - start).getDistance() < 18.dp.toPx()) continue
                        drawLine(Color.White, start, end, 4.dp.toPx())
                        drawLine(Color(0xFF203952), start, end, 2.dp.toPx())
                        drawCircle(Color.White, 4.dp.toPx(), start)
                        drawCircle(Color(0xFF203952), 2.5.dp.toPx(), start)
                    }
                }
                for ((cluster, point, label) in layers) {
                    val x = width / 2 + (label.x - current.center.x) * current.worldSize
                    val y = height / 2 + (label.y - current.center.y) * current.worldSize
                    if (x !in -26.0..width + 26 || y !in -26.0..height + 26) continue
                    marker(Modifier.offset { IntOffset(((x - 26) * density).roundToInt(),
                        ((y - 26) * density).roundToInt()) }, cluster) {
                        if (cluster.size > 1) {
                            tick()
                            if (current.zoom >= 17.0 || cluster.all { it.world == point }) nearby = cluster
                            else camera = Camera(point, min(17.0, current.zoom + 1.5))
                        } else open(cluster.first())
                    }
                }
                fix?.let { PositionDot(current, it) }
                val center = pins.singleOrNull {
                    it.world == camera.center && camera.zoom >= 14
                }
                if (center != null && !muted) {
                    Surface(onClick = { open(center) }, modifier = Modifier.align(Alignment.TopCenter)
                        .padding(8.dp), shape = RoundedCornerShape(12.dp), shadowElevation = 2.dp) {
                        Text(center.mapTitle, Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
            Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f).fillMaxHeight().testTag("map_credits")
                    .clickable(onClickLabel = "Voir les crédits de la carte") { tick(); credits = true }
                    .padding(start = 10.dp), contentAlignment = Alignment.CenterStart) {
                    Text("© OpenStreetMap", color = colors.primary, textDecoration = TextDecoration.Underline,
                        style = MaterialTheme.typography.labelSmall)
                }
                LocateButton(fix, onFix = {
                    fix = it
                    if (it != null) camera = it.camera()
                }, tick = tick)
                IconButton(onClick = { tick(); camera = initial }, enabled = current != initial) {
                    Icon(Icons.Rounded.CenterFocusStrong, resetLabel)
                }
                IconButton(onClick = { tick(); camera = current.move(0.0, 0.0, 0.5, 0.0, 0.0) },
                    enabled = current.zoom > 10) { Icon(Icons.Rounded.Remove, "Réduire la carte") }
                IconButton(onClick = { tick(); camera = current.move(0.0, 0.0, 2.0, 0.0, 0.0) },
                    enabled = current.zoom < 17) { Icon(Icons.Rounded.Add, "Agrandir la carte") }
            }
        }
    }
}

@Composable
private fun BoxScope.BaseMap(camera: Camera, width: Double, height: Double,
    fetchTile: suspend (Tile) -> ImageBitmap?, tick: () -> Unit) {
    val wanted = camera.visibleTiles(width, height)
    var tiles by remember { mutableStateOf(wanted) }
    var retry by remember { mutableIntStateOf(0) }
    val buffer = remember { TileBuffer() }
    val failed = remember { mutableStateMapOf<Tile, Boolean>() }
    val visible by rememberUpdatedState(wanted)
    LaunchedEffect(wanted) {
        buffer.touch(wanted)
        // Draw from memory immediately. Wait for the pinch to settle before
        // fetching new detail, skipping intermediate zoom levels.
        delay(220)
        tiles = wanted
        failed.keys.toList().filterNot { it in wanted }.forEach { failed.remove(it) }
    }
    for (tile in tiles) {
        key(tile) {
            LaunchedEffect(retry) {
                if (tile !in buffer.images) {
                    val image = fetchTile(tile)
                    if (image != null) buffer.put(tile, image, visible) else failed[tile] = true
                }
            }
        }
    }
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    Canvas(Modifier.matchParentSize()) {
        val world = camera.worldSize * density
        for (tile in tileLayers(wanted, buffer.images.keys)) {
            val image = buffer.images[tile] ?: continue
            val tileSize = world / (1 shl tile.zoom)
            val left = size.width / 2 + tile.x * tileSize - camera.center.x * world
            val top = size.height / 2 + tile.y * tileSize - camera.center.y * world
            val side = ceil(tileSize).toInt() + 1
            drawImage(image, dstOffset = IntOffset(left.roundToInt(), top.roundToInt()),
                dstSize = IntSize(side, side))
        }
        if (dark) drawRect(Color(0x440F172A))
    }
    if (wanted.any { it in failed }) {
        Surface(modifier = Modifier.align(Alignment.BottomCenter).padding(4.dp),
            shape = RoundedCornerShape(12.dp)) {
            TextButton(onClick = {
                tick()
                failed.clear()
                retry++
            }) {
                Text("Fond indisponible · Réessayer")
            }
        }
    }
}
