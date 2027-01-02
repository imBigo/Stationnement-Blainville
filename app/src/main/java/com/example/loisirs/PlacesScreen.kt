package com.example.loisirs

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ui.components.rememberAnimationsEnabled
import java.time.Instant

@Composable
internal fun PlacesRoute(repository: ExplorerRepository, mapState: MutableState<Boolean>, layers: MapLayerState) {
    val context = LocalContext.current.applicationContext
    val store = repository.places
    var stars by remember { mutableStateOf(store.favorites) }
    val state by repository.map.collectAsState()
    PlacesScreen(state.directory, state.loading, state.placesFailed, stars, store, { layers.checkNow() },
        { MapTiles.fetch(context, it) }, mapState, layers) { key ->
        stars = if (key in stars) stars - key else stars + key
        store.favorites = stars
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun PlacesScreen(
    directory: Directory?, loading: Boolean, failed: Boolean, stars: Set<String>, store: PlacesStore,
    refresh: () -> Unit, tile: suspend (Tile) -> ImageBitmap?,
    mapState: MutableState<Boolean> = rememberSaveable { mutableStateOf(false) },
    layers: MapLayerState = rememberMapLayers(), toggle: (String) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val focusManager = LocalFocusManager.current
    val haptics = LocalHapticFeedback.current
    val tick = { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
    // The directory can finish before the municipal paths. Keep the refresh action busy until both finish.
    val refreshing = loading || layers.status?.checkingLayers == true
    val manual = { if (!refreshing) { tick(); refresh() } }
    var map by mapState
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var topic by rememberSaveable { mutableStateOf<PlaceTopic?>(null) }
    var services by rememberSaveable(stateSaver = listSaver<Set<Int>, Int>(
        save = { it.toList() }, restore = { it.toSet() },
    )) { mutableStateOf(emptySet()) }
    var collapsed by rememberSaveable(stateSaver = listSaver<Set<String>, String>(
        save = { it.toList() }, restore = { it.toSet() },
    )) { mutableStateOf(emptySet()) }
    var starred by rememberSaveable { mutableStateOf(false) }
    var selecting by remember { mutableStateOf(false) }
    var legend by remember { mutableStateOf(false) }
    var details by remember { mutableStateOf<Place?>(null) }
    var focus by rememberSaveable { mutableStateOf<String?>(null) }
    var request by remember { mutableIntStateOf(0) }
    val places = directory?.places.orEmpty()
    val filterName = topic?.label
    val filtered = filterName != null || services.isNotEmpty() || starred || query.isNotBlank()
    val results = remember(places, query, topic, services, starred, stars) {
        places.matchingPlaces(query, topic, services, starred, stars)
    }
    val sections = remember(results, filtered, stars) {
        if (filtered) emptyList() else results.sections(stars)
    }
    val allCollapsed = sections.isNotEmpty() && sections.all { it.key in collapsed }
    val empty = results.isEmpty() && places.isNotEmpty()
    val list = rememberLazyListState()
    val motion = rememberAnimationsEnabled()
    var previousFilters by remember { mutableStateOf(listOf(query, topic, services, starred)) }
    LaunchedEffect(query, topic, services, starred) {
        val filters = listOf(query, topic, services, starred)
        if (filters != previousFilters) list.scrollToItem(0)
        previousFilters = filters
    }
    fun open(place: Place) { focusManager.clearFocus(); tick(); details = place }
    fun favorite(place: Place) {
        tick()
        if (!map && list.layoutInfo.visibleItemsInfo.firstOrNull()?.key == place.mapKey) {
            list.requestScrollToItem(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset)
        }
        if (place.mapKey !in stars) collapsed = collapsed - "favorites"
        toggle(place.mapKey)
    }
    fun clear() {
        query = ""
        searching = false
        starred = false
        topic = null
        services = emptySet()
        focus = null
    }
    fun toggleService(id: Int) {
        tick()
        services = if (id in services) services - id else services + id
        focus = null
        details = null
        selecting = false
    }
    fun closeSearch() { searching = false; query = ""; focus = null }
    BackHandler(enabled = (map || searching) && details == null && !selecting && !legend) {
        if (searching) closeSearch() else { map = false; focus = null }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp).testTag("places_screen")) {
        Row(Modifier.fillMaxWidth().heightIn(min = 60.dp), verticalAlignment = Alignment.CenterVertically) {
            DisplayMode(Modifier.weight(1f).padding(end = 6.dp), map) {
                tick()
                focusManager.clearFocus()
                map = it
                focus = null
            }
            IconButton(onClick = { tick(); if (searching) closeSearch() else searching = true }) {
                Icon(if (searching) Icons.Rounded.Close else Icons.Rounded.Search,
                    if (searching) "Fermer la recherche" else "Rechercher un lieu")
            }
            IconButton(onClick = manual, enabled = !refreshing, modifier = Modifier.testTag("places_refresh")) {
                if (refreshing) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                else Icon(Icons.Rounded.Refresh, "Actualiser les lieux et les tracés")
            }
        }
        if (searching) {
            val keyboard = remember { FocusRequester() }
            OutlinedTextField(query, onValueChange = { query = it.take(120); focus = null },
                singleLine = true, placeholder = { Text("Lieu, activité ou service") },
                modifier = Modifier.fillMaxWidth().focusRequester(keyboard).testTag("place_query"),
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                shape = RoundedCornerShape(18.dp))
            LaunchedEffect(Unit) { keyboard.requestFocus() }
        }
        val filterCount = services.size + if (topic != null) 1 else 0
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            FilterChip(selected = filterCount > 0, onClick = { focusManager.clearFocus(); tick(); selecting = true },
                modifier = Modifier.testTag("place_filters"),
                label = { Text(if (filterCount == 0) "Filtres" else "Filtres · $filterCount") },
                shape = RoundedCornerShape(12.dp),
                leadingIcon = { Icon(Icons.Rounded.Tune, null, Modifier.size(18.dp)) })
            FilterButton(starred, favoriteColor(), "Favoris", true) {
                tick(); starred = !starred; focus = null
            }
            if (map) MapLegendButton { tick(); legend = true }
        }
        if (filterCount > 0) {
            // Stay one row high even when several tags are active on the map.
            val row = rememberLazyListState()
            LaunchedEffect(topic, services) { row.scrollToItem(0) }
            LazyRow(state = row, horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth().testTag("active_services")) {
                if (filterName != null) item(key = "topic") {
                    FilterChip(selected = true, onClick = { tick(); topic = null; focus = null },
                        modifier = Modifier.testTag("active_topic"), shape = RoundedCornerShape(12.dp),
                        label = { Text(filterName) },
                        trailingIcon = { Icon(Icons.Rounded.Close, "Retirer le filtre $filterName", Modifier.size(16.dp)) })
                }
                items(services.toList().asReversed(), key = { it }) { id ->
                    ServiceChip(id, amenities.getValue(id), true, "active") { toggleService(id) }
                }
            }
        }
        if (directory == null) {
            if (failed) Text("Catalogue indisponible. Réessaie plus tard.",
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            return@Column
        }
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            val subtitle = when {
                empty && starred && (query.isNotBlank() || filterName != null || services.isNotEmpty()) -> "Aucun favori pour ces filtres."
                empty && starred -> "Aucun lieu en favori."
                empty -> "Aucun lieu pour ces filtres."
                results.size == 1 -> "1 lieu"
                filtered -> "${results.size} lieux"
                else -> "À découvrir · ${places.size} lieux"
            }
            Column(Modifier.weight(1f)) {
                Text(subtitle, color = if (empty) colors.onSurface else colors.primary,
                    style = MaterialTheme.typography.titleSmall)
                val stamp = remember(directory.checked) {
                    directory.checked.takeIf { it > 0L }?.let { localTime.format(Instant.ofEpochMilli(it)) }
                }
                val verification = when {
                    loading -> "Vérification des lieux…"
                    failed && stamp == null -> "Vérification impossible · Copie intégrée"
                    failed -> "En mémoire · $stamp"
                    stamp == null -> "Copie intégrée"
                    results.size == 1 -> "Vérifié le $stamp"
                    else -> "Vérifiés le $stamp"
                }
                Text(verification, Modifier.testTag("places_checked"), style = MaterialTheme.typography.bodySmall,
                    color = if (failed) colors.error else colors.onSurfaceVariant)
            }
            if (filtered) TextButton(onClick = { tick(); clear() }) { Text("Tout afficher") }
            if (map) LayersButton(layers, tick)
            if (!map && sections.size > 1) TextButton(onClick = {
                tick()
                list.requestScrollToItem(0)
                collapsed = if (allCollapsed) emptySet() else sections.map { it.key }.toSet()
            }) { Text(if (allCollapsed) "Tout déplier" else "Tout replier") }
        }
        if (map) {
            CityMap(results.ifEmpty { places }, focus, request, tile, tick, ::open,
                empty, filtered, "Recentrer sur Blainville", layers) { modifier, pins, click ->
                PlaceMarker(modifier, pins, stars, empty, click)
            }
        } else {
            PullToRefreshBox(isRefreshing = loading && directory.checked != 0L,
                onRefresh = manual, modifier = Modifier.weight(1f)) {
                LazyColumn(state = list, modifier = Modifier.fillMaxSize().testTag("places_list"),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 18.dp)) {
                    if (empty) item {
                        Text(if (starred && stars.isEmpty()) "Touche l’étoile d’un lieu pour le retrouver ici."
                            else "Essaie une autre catégorie ou modifie ta recherche.",
                            color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                    }
                    fun rows(entries: List<Place>) {
                        items(entries, key = { it.mapKey }) { place ->
                            val movement = if (motion) Modifier.animateItem(fadeInSpec = null,
                                placementSpec = tween(260), fadeOutSpec = null) else Modifier
                            PlaceCard(place, place.mapKey in stars, services, query, movement,
                                { favorite(place) }, { open(place) })
                        }
                    }
                    if (filtered) rows(results)
                    for (section in sections) {
                        val folded = section.key in collapsed
                        stickyHeader(key = "group_${section.key}") {
                            SectionHeader(section, folded) {
                                tick()
                                collapsed = if (folded) collapsed - section.key else collapsed + section.key
                            }
                        }
                        if (!folded) rows(section.places)
                    }
                    item {
                        Text("Source · Carte interactive de la Ville de Blainville",
                            style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                }
            }
        }
    }
    if (legend) PlaceLegend(tick, layers.choice) { legend = false }
    if (selecting) {
        val candidates = remember(places, query, starred, stars) {
            places.matchingPlaces(query, null, emptySet(), starred, stars)
        }
        PlaceFilters(candidates, topic, services, tick, { selecting = false }) { group, tags ->
            tick()
            topic = group
            services = tags
            focus = null
            selecting = false
        }
    }
    details?.let { selected ->
        val place = places.firstOrNull { it.mapKey == selected.mapKey } ?: selected
        PlaceDetails(place, store, place.mapKey in stars, tick, { favorite(place) },
            services = services, toggle = ::toggleService,
            showMap = {
                if (place !in results) clear()
                layers.revealMarker()
                map = true
                focus = place.mapKey
                request++
                details = null
            }, dismiss = { details = null })
    }
}
