package com.example.loisirs

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.ui.components.openExternalUrl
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
            hypot(p.x - q.x, p.y - q.y) * camera.worldSize < 46
        }
        if (near == null) i++ else {
            groups[i].addAll(groups.removeAt(near))
            i = 0
        }
    }
    return groups
}

@Composable
internal fun ParkMap(
    groups: List<List<Facility>>, stars: Set<String>, focus: String?, focusRequest: Int,
    fetchTile: suspend (Tile) -> ImageBitmap?, tick: () -> Unit,
    open: (Facility) -> Unit,
) {
    val pins = groups.mapNotNull { group ->
        group.firstNotNullOfOrNull { it.point }?.let { Pin(group, it.project()) }
    }
    if (pins.size < groups.size) {
        Text("Certains parcs sont disponibles seulement dans la liste.",
            style = MaterialTheme.typography.bodySmall)
    }
    if (pins.isEmpty()) return
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current.density.toDouble()
    val context = LocalContext.current
    BoxWithConstraints(Modifier.fillMaxSize().padding(vertical = 6.dp)
        .clip(RoundedCornerShape(20.dp)).background(colors.surfaceContainer).testTag("park_map")) {
        val width = constraints.maxWidth / density
        val height = (constraints.maxHeight / density - 48).coerceAtLeast(1.0)
        val positions = pins.map { it.world }.sortedBy { it.x }
        val initial = Camera.fit(positions, width, height)
        var camera by remember(positions, width, height, focus, focusRequest) {
            val target = pins.firstOrNull { it.item.parkKey == focus }
            mutableStateOf(if (target == null) initial else Camera(target.world, 15.0))
        }
        val current = camera
        val layers = clusters(pins, current)
        Column {
            Box(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(0.dp))
                .pointerInput(density) {
                    detectTransformGestures { centroid, pan, scale, _ ->
                        camera = camera.move(pan.x / density, pan.y / density, scale.toDouble(),
                            (centroid.x - size.width / 2f) / density,
                            (centroid.y - size.height / 2f) / density)
                    }
                }) {
                BaseMap(current, width, height, fetchTile, tick)
                for (cluster in layers) {
                    val point = cluster.midpoint()
                    val x = width / 2 + (point.x - current.center.x) * current.worldSize
                    val y = height / 2 + (point.y - current.center.y) * current.worldSize
                    if (x !in -23.0..width + 23 || y !in -23.0..height + 23) continue
                    val pin = cluster.first()
                    val multiple = cluster.size > 1
                    val key = pin.item.parkKey
                    val description = if (multiple) "Agrandir pour voir " + cluster.size + " parcs, " +
                        cluster.count { it.state == Condition.OPEN } + " avec une surface ouverte"
                        else pin.item.park + " · " + pin.surfaces.joinToString { it.shortName + " " + it.condition.label }
                    val color = if (multiple) {
                        if (cluster.any { it.state == Condition.OPEN }) Color(0xFF116B3B) else Color(0xFF2254A2)
                    } else when (pin.state) {
                        Condition.OPEN -> Color(0xFF116B3B)
                        Condition.CLOSED, Condition.TEMPORARY -> Color(0xFFAA3237)
                        Condition.OUTSIDE -> Color(0xFF874C0B)
                        Condition.UNKNOWN -> Color(0xFF495469)
                    }
                    Box(Modifier.offset { IntOffset(((x - 23) * density).roundToInt(),
                        ((y - 23) * density).roundToInt()) }
                        .size(46.dp).semantics { contentDescription = description }
                        .testTag(if (multiple) "cluster_$key" else "pin_$key")
                        .clip(CircleShape).clickable {
                            if (multiple) {
                                tick()
                                camera = Camera(point, min(17.0, current.zoom + 1.5))
                            } else open(pin.item)
                        }, contentAlignment = Alignment.Center) {
                        Surface(shape = CircleShape, color = Color.White, shadowElevation = 4.dp) {
                            Box(Modifier.padding(2.dp).size(30.dp).background(color, CircleShape),
                                contentAlignment = Alignment.Center) {
                                if (multiple) Text(cluster.size.toString(), color = Color.White,
                                    style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                                else Icon(statusIcon(pin.state), null, Modifier.size(19.dp), tint = Color.White)
                            }
                        }
                        if (!multiple && key in stars) {
                            Icon(Icons.Rounded.Star, null, Modifier.align(Alignment.TopEnd)
                                .background(Color(0xFF322608), CircleShape).size(17.dp), tint = Color(0xFFFFD559))
                        }
                    }
                }
                val center = pins.singleOrNull {
                    it.world == camera.center && camera.zoom >= 14
                }
                if (center != null) {
                    Surface(onClick = { open(center.item) }, modifier = Modifier.align(Alignment.TopCenter)
                        .padding(8.dp), shape = RoundedCornerShape(12.dp), shadowElevation = 2.dp) {
                        Text(center.item.park, Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
            Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f).fillMaxHeight().clickable {
                    openExternalUrl(context, "https://www.openstreetmap.org/copyright")
                }.padding(start = 10.dp), contentAlignment = Alignment.CenterStart) {
                    Text("© contributeurs OpenStreetMap", color = colors.primary, textDecoration = TextDecoration.Underline,
                        style = MaterialTheme.typography.labelMedium)
                }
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
    val images = remember { mutableStateMapOf<Tile, ImageBitmap?>() }
    LaunchedEffect(wanted) {
        delay(160)
        tiles = wanted
        images.keys.toList().filterNot { it in wanted }.forEach { images.remove(it) }
    }
    for (tile in tiles) {
        key(tile) {
            LaunchedEffect(retry) {
                if (images[tile] == null) images[tile] = fetchTile(tile)
            }
        }
    }
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    Canvas(Modifier.matchParentSize()) {
        val world = camera.worldSize * density
        for ((tile, image) in images) {
            if (image == null) continue
            val tileSize = world / (1 shl tile.zoom)
            val left = size.width / 2 + tile.x * tileSize - camera.center.x * world
            val top = size.height / 2 + tile.y * tileSize - camera.center.y * world
            val side = ceil(tileSize).toInt() + 1
            drawImage(image, dstOffset = IntOffset(left.roundToInt(), top.roundToInt()),
                dstSize = IntSize(side, side))
        }
        if (dark) drawRect(Color(0x440F172A))
    }
    if (tiles.any { it in images && images[it] == null }) {
        Surface(modifier = Modifier.align(Alignment.BottomCenter).padding(4.dp),
            shape = RoundedCornerShape(12.dp)) {
            TextButton(onClick = {
                tick()
                images.keys.toList().filter { images[it] == null }.forEach { images.remove(it) }
                retry++
            }) {
                Text("Fond indisponible · Réessayer")
            }
        }
    }
}
