package com.example.loisirs

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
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

@Composable
internal fun ParkMap(
    groups: List<List<Facility>>, stars: Set<String>, focus: String?, focusRequest: Int,
    fetchTile: suspend (Tile) -> ImageBitmap?, tick: () -> Unit,
    open: (Facility) -> Unit, muted: Boolean, filtered: Boolean, layers: MapLayerState,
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
        filtered, "Voir tous les parcs", layers) { modifier, cluster, action ->
        ParkMarker(modifier, cluster, stars, muted, action)
    }
}

@Composable
internal fun <T : MapTarget> CityMap(
    pins: List<T>, focus: String?, focusRequest: Int, fetchTile: suspend (Tile) -> ImageBitmap?,
    tick: () -> Unit, open: (T) -> Unit, muted: Boolean, filtered: Boolean, resetLabel: String,
    settings: MapLayerState, marker: @Composable (Modifier, List<T>, () -> Unit) -> Unit,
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
    val choice = settings.choice
    val data = settings.data
    val displayChoice = remember(choice, data) { choice.forMap(data?.districts?.size ?: 0) }
    val selection = remember(data, choice.selectedDistricts, choice.districts) {
        if (choice.districts) data?.districts.orEmpty().filter { it.number in choice.selectedDistricts }
        else emptyList()
    }
    var route by remember { mutableStateOf<CycleKind?>(null) }
    LaunchedEffect(choice) { route = null }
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
        val overview = remember(outline, positions, data, choice.bikes) {
            buildList {
                addAll(outline)
                addAll(positions)
                if (choice.bikes.isNotEmpty()) data?.sections?.forEach {
                    if (it.kind in choice.bikes) {
                        add(it.bounds.min)
                        add(it.bounds.max)
                    }
                }
            }
        }
        val initial = remember(overview, width, height) {
            Camera.fit(overview, width, height, overview = true)
        }
        // Empty filters retain the camera and context markers. Non-empty results can be framed.
        var camera by remember { mutableStateOf(initial) }
        var previousOverview by remember { mutableStateOf(initial) }
        LaunchedEffect(initial) {
            // Extend the overview for Route verte south of the city. Keep a manual zoom unchanged.
            if (camera == previousOverview) camera = initial
            previousOverview = initial
        }
        LaunchedEffect(positions, focus, focusRequest, filtered, muted, width, height, selection) {
            val target = pins.firstOrNull { it.mapKey == focus }
            camera = when {
                selection.isNotEmpty() && displayChoice.selectedDistricts.isEmpty() -> initial
                selection.isNotEmpty() -> Camera.fit(selection.flatMap { it.boundary }, width, height)
                target != null -> Camera(target.world, 15.0)
                muted -> camera
                filtered && positions.isNotEmpty() -> Camera.fit(positions, width, height)
                else -> initial
            }
        }
        val current = camera
        val ordered = remember(pins, outside) { anchorOrder(pins, outside) }
        val layers = remember(ordered, current.zoom, choice.markers) {
            if (choice.markers) mapGroups(pins, outside, current, ordered) else emptyList()
        }
        val anchors = remember(layers) { layers.map { it.anchor } }
        val scope = rememberCoroutineScope()
        val taps = remember(pins, width, height) { MapTaps(scope) }
        DisposableEffect(taps) { onDispose { taps.cancel() } }
        // Hit-test only after the double-tap window. Children (markers and controls)
        // get first refusal, and the existing gesture handler owns every multi-touch.
        val identify by rememberUpdatedState<(Double, Double) -> Unit> { x, y ->
            if (choice.hasOverlays && data != null) {
                val snapshot = camera
                val point = World(snapshot.center.x + x / snapshot.worldSize, snapshot.center.y + y / snapshot.worldSize)
                taps.activate {
                    if (camera != snapshot || settings.choice != choice) return@activate
                    val bike = data.routeAt(point, choice.bikes, snapshot.worldSize)
                    val area = if (choice.districts && bike == null) data.districtAt(point) else null
                    val next = if (area != null) choice.addDistrict(area.number) else choice
                    if (bike != null || next != choice) tick()
                    route = bike
                    if (next != choice) settings.choice = next
                }
            }
        }
        Column {
            Box(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(0.dp))
                .testTag("map_viewport")
                .semantics { stateDescription = "Zoom ${current.zoom.roundToInt()} sur 17" }
                .mapGestures(taps, tick, { x, y -> identify(x, y) }) { dx, dy, scale, x, y ->
                    route = null
                    camera = camera.move(dx, dy, scale, x, y)
                }) {
                BaseMap(current, width, height, fetchTile, tick, choice.customized)
                if (choice.hasOverlays && data != null) MunicipalLayers(data, displayChoice, current, anchors)
                MapOverlay(current, outline, fix)
                for ((cluster, anchor) in layers) {
                    val x = width / 2 + (anchor.x - current.center.x) * current.worldSize
                    val y = height / 2 + (anchor.y - current.center.y) * current.worldSize
                    if (x !in -26.0..width + 26 || y !in -26.0..height + 26) continue
                    // Retain the badge and hit target as the viewport moves. Read the exact
                    // position during placement instead of rebuilding its contents on each frame.
                    key(cluster.first().mapKey) {
                        val group = remember(cluster) { cluster }
                        val offset = remember(anchor, width, height) {
                            Modifier.offset {
                                val view = camera
                                val left = width / 2 - 26 + (anchor.x - view.center.x) * view.worldSize
                                val top = height / 2 - 26 + (anchor.y - view.center.y) * view.worldSize
                                IntOffset((left * density).roundToInt(), (top * density).roundToInt())
                            }
                        }
                        val action: () -> Unit = remember(taps, group, anchor, tick, open) {
                            {
                                val snapshot = camera
                                taps.activate {
                                    if (camera != snapshot) return@activate
                                    if (group.size > 1) {
                                        tick()
                                        if (snapshot.zoom >= 17.0 || group.all { it.world == anchor }) nearby = group
                                        else camera = Camera(group.midpoint(), min(17.0, snapshot.zoom + 1.5))
                                    } else open(group.first())
                                }
                            }
                        }
                        marker(offset, group, action)
                    }
                }
                fix?.let { PositionDot(current, it) }
                if (choice.customized) {
                    Surface(checked = choice.markers, onCheckedChange = {
                        tick()
                        settings.choice = choice.copy(markers = it)
                    }, modifier = Modifier.align(Alignment.BottomStart).padding(8.dp).testTag("map_markers"),
                        shape = RoundedCornerShape(20.dp), shadowElevation = 2.dp,
                        color = if (choice.markers) colors.primaryContainer else colors.surface,
                        contentColor = if (choice.markers) colors.onPrimaryContainer else colors.onSurface) {
                        Row(Modifier.heightIn(min = 40.dp).padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(if (choice.markers) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                                null, Modifier.size(18.dp))
                            Text("Repères", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
                val center = if (choice.markers && current.zoom >= 14) {
                    pins.singleOrNull { it.world == current.center }
                } else null
                val bike = route
                if (bike != null || selection.isNotEmpty()) {
                    Surface(modifier = Modifier.align(Alignment.TopCenter).padding(8.dp).testTag("layer_caption"),
                        shape = RoundedCornerShape(14.dp), shadowElevation = 2.dp) {
                        Row(Modifier.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (bike != null) RouteSample(bike)
                            Text(bike?.label ?: selection.selectionTitle(), Modifier.weight(1f, fill = false),
                                style = MaterialTheme.typography.labelLarge)
                            IconButton(onClick = {
                                tick()
                                if (bike != null) route = null else settings.choice = choice.copy(selectedDistricts = emptySet())
                            }) { Icon(Icons.Rounded.Close, if (bike != null) "Fermer le tracé" else "Tous les districts") }
                        }
                    }
                } else if (choice.markers && center != null && !muted) {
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
                    route = null
                    if (it != null) camera = it.camera()
                }, tick = tick)
                IconButton(onClick = {
                    tick()
                    route = null
                    settings.choice = choice.copy(selectedDistricts = emptySet())
                    camera = initial
                }, enabled = current != initial || selection.isNotEmpty()) {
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
    fetchTile: suspend (Tile) -> ImageBitmap?, tick: () -> Unit, showMarkerControl: Boolean) {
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
    val drawTiles by remember(wanted, buffer) {
        derivedStateOf { tileLayers(wanted, buffer.images.keys) }
    }
    Canvas(Modifier.matchParentSize()) {
        val world = camera.worldSize * density
        for (tile in drawTiles) {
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
        Surface(modifier = Modifier.align(Alignment.BottomCenter)
            .padding(bottom = if (showMarkerControl) 60.dp else 4.dp),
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
