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

internal data class Pin(val surfaces: List<Facility>, val world: World) {
    val item get() = surfaces.first()
    val state get() = listOf(Condition.OPEN, Condition.OUTSIDE, Condition.UNKNOWN,
        Condition.TEMPORARY, Condition.CLOSED).first { state -> surfaces.any { it.condition == state } }
}

internal fun List<Pin>.midpoint() = World(map { it.world.x }.average(), map { it.world.y }.average())

// Group nearby markers at the current zoom. Each tap either reveals the parks or opens a sheet.
internal fun clusters(pins: List<Pin>, camera: Camera): List<List<Pin>> {
    val groups = pins.sortedBy { it.world.x }.map { mutableListOf(it) }.toMutableList()
    var i = 0
    while (i < groups.size) {
        val p = groups[i].midpoint()
        val near = (i + 1 until groups.size).firstOrNull { j ->
            val q = groups[j].midpoint()
            hypot(p.x - q.x, p.y - q.y) * camera.worldSize < 53
        }
        if (near == null) i++ else {
            groups[i].addAll(groups.removeAt(near))
            i = 0
        }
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
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current.density.toDouble()
    val resources = LocalContext.current.resources
    val outline = remember(resources) { municipalOutline(resources) }
    var info by remember { mutableStateOf(false) }
    if (info) MapInfo { info = false }
    var fix by remember { mutableStateOf<MapFix?>(null) }
    BoxWithConstraints(Modifier.fillMaxSize().padding(vertical = 6.dp)
        .clip(RoundedCornerShape(20.dp)).background(colors.surfaceContainer).testTag("park_map")) {
        val width = constraints.maxWidth / density
        val height = (constraints.maxHeight / density - 48).coerceAtLeast(1.0)
        val positions = remember(pins) { pins.map { it.world }.sortedBy { it.x } }
        val initial = remember(outline, width, height) { Camera.fit(outline, width, height, overview = true) }
        // Empty filters retain the camera and context markers. Non-empty results can be framed.
        var camera by remember { mutableStateOf(initial) }
        LaunchedEffect(positions, focus, focusRequest, filtered, muted, width, height) {
            val target = pins.firstOrNull { it.item.parkKey == focus }
            camera = when {
                target != null -> Camera(target.world, 15.0)
                muted -> camera
                filtered && positions.isNotEmpty() -> Camera.fit(positions, width, height)
                else -> initial
            }
        }
        val current = camera
        val layers = remember(pins, current.zoom) { clusters(pins, current) }
        Column {
            Box(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(0.dp))
                .testTag("map_viewport")
                .mapGestures(density) { dx, dy, scale, x, y ->
                    camera = camera.move(dx, dy, scale, x, y)
                }) {
                BaseMap(current, width, height, fetchTile, tick)
                MapOverlay(current, outline, fix)
                for (cluster in layers) {
                    val point = cluster.midpoint()
                    val x = width / 2 + (point.x - current.center.x) * current.worldSize
                    val y = height / 2 + (point.y - current.center.y) * current.worldSize
                    if (x !in -26.0..width + 26 || y !in -26.0..height + 26) continue
                    ParkMarker(Modifier.offset { IntOffset(((x - 26) * density).roundToInt(),
                        ((y - 26) * density).roundToInt()) }, cluster, stars, muted) {
                        if (cluster.size > 1) {
                            tick()
                            camera = Camera(point, min(17.0, current.zoom + 1.5))
                        } else open(cluster.first().item)
                    }
                }
                fix?.let { PositionDot(current, it) }
                val center = pins.singleOrNull {
                    it.world == camera.center && camera.zoom >= 14
                }
                if (center != null && !muted) {
                    Surface(onClick = { open(center.item) }, modifier = Modifier.align(Alignment.TopCenter)
                        .padding(8.dp), shape = RoundedCornerShape(12.dp), shadowElevation = 2.dp) {
                        Text(center.item.park, Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
            Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).fillMaxHeight().clickable { tick(); info = true }
                    .padding(start = 9.dp).testTag("map_info"), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Info, "Légende et sources", Modifier.size(16.dp), tint = colors.primary)
                    Spacer(Modifier.width(4.dp))
                    Text("© OpenStreetMap", color = colors.primary, textDecoration = TextDecoration.Underline,
                        style = MaterialTheme.typography.labelSmall)
                }
                LocateButton(fix, onFix = {
                    fix = it
                    if (it != null) camera = it.camera()
                }, tick = tick)
                IconButton(onClick = { tick(); camera = initial }, enabled = current != initial) {
                    Icon(Icons.Rounded.CenterFocusStrong, "Voir tous les parcs")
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
