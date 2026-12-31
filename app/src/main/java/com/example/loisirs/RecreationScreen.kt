package com.example.loisirs

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.example.domain.BlainvilleTimeRules
import com.example.ui.components.openExternalUrl
import com.example.ui.components.rememberAnimationsEnabled
import com.example.ui.theme.*
import java.time.Instant
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import okhttp3.OkHttpClient

private const val ParkMoveMillis = 260

private val localTime = DateTimeFormatter.ofPattern("d MMM à HH 'h' mm", Locale.CANADA_FRENCH)
    .withZone(BlainvilleTimeRules.BLAINVILLE_ZONE)

internal data class Board(
    val snapshot: Snapshot? = null,
    val loading: Boolean = true,
    val failed: Boolean = false,
)

@Composable
internal fun RecreationRoute(client: OkHttpClient) {
    val context = LocalContext.current.applicationContext
    val store = remember(context, client) { FacilityStore(context, client) }
    var stars by remember { mutableStateOf(store.favorites) }
    var sport by rememberSaveable { mutableStateOf(Sport.ICE) }
    var refresh by remember { mutableIntStateOf(0) }
    var board by remember(sport) { mutableStateOf(Board()) }

    var now by remember { mutableStateOf(BlainvilleTimeRules.nowBlainville().toLocalDateTime()) }
    fun updateClock() { now = BlainvilleTimeRules.nowBlainville().toLocalDateTime() }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000L - System.currentTimeMillis() % 60_000L)
            updateClock()
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        updateClock()
        val age = System.currentTimeMillis() - (board.snapshot?.checkedAt ?: 0L)
        if (!board.loading && (board.failed || age !in 0L..120_000L)) refresh++
    }
    LaunchedEffect(sport, refresh) {
        val target = sport
        board = Board(snapshot = board.snapshot ?: store.cache(target))
        try {
            board = Board(snapshot = store.refresh(target), loading = false)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            board = board.copy(loading = false, failed = true)
        }
    }
    RecreationScreen(sport, board, stars, { sport = it }, { updateClock(); refresh++ },
        now = now, fetchTile = { MapTiles.fetch(context, it) }) { key ->
        stars = if (key in stars) stars - key else stars + key
        store.favorites = stars
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun RecreationScreen(
    sport: Sport, board: Board, stars: Set<String>,
    choose: (Sport) -> Unit, refresh: () -> Unit,
    now: LocalDateTime, fetchTile: suspend (Tile) -> ImageBitmap? = { null },
    toggle: (String) -> Unit,
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    var query by rememberSaveable { mutableStateOf("") }
    var searching by rememberSaveable { mutableStateOf(false) }
    var openOnly by rememberSaveable { mutableStateOf(false) }
    var favoritesOnly by rememberSaveable { mutableStateOf(false) }
    var details by remember(sport) { mutableStateOf<String?>(null) }
    var map by rememberSaveable { mutableStateOf(false) }
    var focus by remember(sport) { mutableStateOf<String?>(null) }
    var focusRequest by remember { mutableIntStateOf(0) }
    val haptics = LocalHapticFeedback.current
    val tick = { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
    val manual = { if (!board.loading) { tick(); refresh() } }
    val report = remember(board.snapshot, now) { board.snapshot?.report?.atTime(now) }
    fun select(item: Facility) {
        tick()
        details = item.parkKey + "|" + item.kind
    }
    fun star(key: String) { tick(); toggle(key) }
    BackHandler(enabled = (map || searching) && details == null) {
        if (searching) { searching = false; query = "" } else { map = false; focus = null }
    }
    val groups = remember(report, stars, openOnly, favoritesOnly, query) {
        report?.byPark(query, openOnly, favoritesOnly, stars).orEmpty()
    }
    val empty = report != null && groups.isEmpty()
    val emptyMessage = when {
        favoritesOnly && openOnly -> if (query.isBlank()) "Aucun favori ouvert en ce moment."
            else "Aucun favori ouvert ne correspond à ta recherche."
        query.isNotBlank() -> "Aucun résultat pour cette recherche."
        favoritesOnly && stars.isEmpty() -> if (map) "Aucun parc en favori."
            else "Touche l’étoile d’un parc pour l’ajouter à tes favoris."
        favoritesOnly -> "Aucun favori dans cette catégorie."
        sport == Sport.ICE -> "Aucune patinoire ouverte en ce moment."
        else -> "Aucun terrain ouvert en ce moment."
    }
    fun reset() {
        tick()
        query = ""
        openOnly = false
        favoritesOnly = false
        searching = false
        focus = null
        focusRequest++
    }
    val list = rememberLazyListState()
    LaunchedEffect(sport, query, openOnly, favoritesOnly) { list.scrollToItem(0) }
    val animate = rememberAnimationsEnabled()
    var addedPark by remember(sport, query, openOnly, favoritesOnly, map) { mutableStateOf<String?>(null) }
    val glow = remember { Animatable(0f) }
    LaunchedEffect(addedPark) {
        if (addedPark == null) return@LaunchedEffect
        glow.snapTo(1f)
        glow.animateTo(0f, tween(durationMillis = 320, delayMillis = 100))
        addedPark = null
    }
    fun toggleInList(key: String) {
        // If the first visible park moves, don't let the list follow its key and jump.
        if (list.layoutInfo.visibleItemsInfo.firstOrNull()?.key == "park_$key") {
            list.requestScrollToItem(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset)
        }
        addedPark = key.takeIf { animate && it !in stars }
        star(key)
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 60.dp), verticalAlignment = Alignment.CenterVertically) {
            if (searching) {
                OutlinedTextField(
                    value = query, onValueChange = { query = it; focus = null }, singleLine = true,
                    placeholder = { Text("Parc, rue ou activité") },
                    modifier = Modifier.weight(1f).testTag("facility_search"),
                    shape = RoundedCornerShape(18.dp),
                    trailingIcon = {
                        IconButton(onClick = { query = ""; searching = false }) {
                            Icon(Icons.Rounded.Close, "Fermer la recherche")
                        }
                    },
                )
            } else {
                DisplayMode(Modifier.weight(1f).padding(end = 8.dp), map) {
                    tick()
                    map = it
                    focus = null
                }
                IconButton(onClick = { searching = true }) { Icon(Icons.Rounded.Search, "Rechercher") }
            }
            IconButton(onClick = manual, enabled = !board.loading) {
                if (board.loading) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                else Icon(Icons.Rounded.Refresh, "Actualiser les installations")
            }
        }
        Row(Modifier.fillMaxWidth().selectableGroup().padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Sport.entries.forEach { option ->
                val selected = sport == option
                Surface(
                    modifier = Modifier.weight(1f), shape = RoundedCornerShape(16.dp),
                    color = if (selected) colors.primaryContainer else colors.surfaceContainer,
                    contentColor = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
                ) {
                    Row(Modifier.selectable(selected, role = Role.Tab, onClick = {
                        if (!selected) {
                            tick()
                            query = ""
                            searching = false
                            openOnly = false
                            favoritesOnly = false
                            choose(option)
                        }
                    }).heightIn(min = 48.dp).padding(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center) {
                        Icon(if (option == Sport.ICE) Icons.Rounded.IceSkating else Icons.Rounded.SportsBaseball,
                            null, Modifier.size(19.dp))
                        Spacer(Modifier.width(7.dp))
                        Text(option.label, style = MaterialTheme.typography.titleSmall)
                    }
                }
            }
        }
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            val dark = colors.background.luminance() < 0.5f
            val green = if (dark) AuthorizedDark.accent else AuthorizedLight.accent
            val gold = favoriteColor()
            FilterButton(openOnly, green,
                report?.let { "Ouvert · " + it.openCount + "/" + it.facilities.size } ?: "Ouvert",
                false) { tick(); openOnly = !openOnly; focus = null }
            // The source row occupies index 0. If the destination is above the
            // viewport, briefly emphasize the shortcut instead of scrolling there.
            val above = addedPark?.let { key ->
                val index = groups.indexOfFirst { it.first().parkKey == key }
                index >= 0 && index + 1 < list.firstVisibleItemIndex
            } == true
            FilterButton(favoritesOnly, gold, "Favoris", true, if (above) glow.value else 0f) {
                tick(); favoritesOnly = !favoritesOnly; focus = null
            }
            if (map) {
                var legend by remember { mutableStateOf(false) }
                TextButton(
                    onClick = { tick(); legend = true }, modifier = Modifier.testTag("map_legend"),
                    contentPadding = PaddingValues(horizontal = 6.dp),
                ) {
                    Icon(Icons.Rounded.Layers, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Légende")
                }
                if (legend) MapLegend(tick) { legend = false }
            }
        }
        val source: @Composable () -> Unit = {
            Column {
                if (board.failed) {
                    Surface(color = colors.errorContainer, shape = RoundedCornerShape(16.dp)) {
                        Row(Modifier.fillMaxWidth().padding(start = 12.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text(if (report == null) "Vérification impossible"
                                else "Actualisation impossible · données en mémoire",
                                Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            TextButton(onClick = manual) { Text("Réessayer") }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().clickable { openExternalUrl(context, sport.url) }
                    .heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(report?.published?.let { "Ville · " + it } ?: "Site de la Ville",
                            style = MaterialTheme.typography.labelLarge, color = colors.primary)
                        board.snapshot?.let {
                            val prefix = if (board.failed || board.loading) "En mémoire" else "Consulté"
                            Text(prefix + " le " + localTime.format(Instant.ofEpochMilli(it.checkedAt)),
                                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                        }
                    }
                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, "Ouvrir le site de la Ville",
                        Modifier.size(18.dp), tint = colors.primary)
                }
            }
        }
        if (map) {
            if (empty && !board.failed) {
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("map_empty"),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(emptyMessage, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurface)
                    TextButton(onClick = ::reset) { Text("Tout afficher") }
                }
            } else {
                source()
                if (empty) {
                    TextButton(onClick = ::reset) { Text("$emptyMessage Tout afficher") }
                }
            }
            val mapped = if (empty) report?.byPark("", false, false, stars).orEmpty() else groups
            ParkMap(mapped, stars, focus, focusRequest, fetchTile, tick, ::select,
                muted = empty, filtered = !empty && (openOnly || favoritesOnly || query.isNotBlank()))
        } else {
            PullToRefreshBox(
                isRefreshing = board.loading && board.snapshot != null,
                onRefresh = manual, modifier = Modifier.fillMaxSize().testTag("pull_parks"),
            ) {
                LazyColumn(state = list, modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item(key = "source") { source() }
                    if (empty) {
                        item {
                            Text(emptyMessage)
                            TextButton(onClick = ::reset) { Text("Tout afficher") }
                        }
                    }
                    items(groups, key = { "park_" + it.first().parkKey }) { group ->
                        val key = group.first().parkKey
                        val lifted = addedPark == key
                        val motion = if (animate) Modifier.animateItem(
                            fadeInSpec = null,
                            placementSpec = tween(ParkMoveMillis, easing = FastOutSlowInEasing),
                            fadeOutSpec = null,
                        ) else Modifier
                        ParkCard(group, key in stars, { toggleInList(key) }, ::select,
                            modifier = motion.zIndex(if (lifted) 1f else 0f),
                            highlight = if (lifted) glow.value else 0f)
                    }
                }
            }
        }
    }
    report?.facilities?.firstOrNull { it.parkKey + "|" + it.kind == details }?.let { item ->
        // The filters narrow the results, never the contents of a park sheet.
        ParkDetails(report.facilities.filter { it.parkKey == item.parkKey }, item, board,
            now.toLocalDate(), item.parkKey in stars, tick, { star(item.parkKey) },
            showMap = { focus = item.parkKey; focusRequest++; map = true; details = null },
            dismiss = { details = null })
    }
}

@Composable
internal fun DisplayMode(modifier: Modifier, map: Boolean, switch: (Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(modifier, shape = RoundedCornerShape(28.dp),
        color = colors.surfaceContainer, border = BorderStroke(1.dp, colors.outlineVariant)) {
        Row(Modifier.selectableGroup().padding(4.dp)) {
            for (isMap in listOf(false, true)) {
                val selected = map == isMap
                Surface(Modifier.weight(1f), shape = RoundedCornerShape(24.dp),
                    color = if (selected) colors.primary else Color.Transparent,
                    contentColor = if (selected) colors.onPrimary else colors.onSurface) {
                    Row(Modifier.selectable(selected, role = Role.Tab) {
                        if (!selected) switch(isMap)
                    }.heightIn(min = 40.dp).padding(horizontal = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center) {
                        Icon(if (isMap) Icons.Rounded.Map else Icons.AutoMirrored.Rounded.FormatListBulleted,
                            null, Modifier.size(18.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(if (isMap) "Carte" else "Liste", style = MaterialTheme.typography.titleSmall,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
                    }
                }
            }
        }
    }
}

@Composable
internal fun favoriteColor() = if (MaterialTheme.colorScheme.background.luminance() < 0.5f)
    Color(0xFFFFD65C) else Color(0xFF805A00)

@Composable
internal fun FilterButton(active: Boolean, color: Color, title: String, star: Boolean,
    highlight: Float = 0f, click: () -> Unit) {
    val ink = if (active) MaterialTheme.colorScheme.background else color
    FilterChip(selected = active, onClick = click, label = { Text(title) },
        shape = RoundedCornerShape(12.dp),
        colors = FilterChipDefaults.filterChipColors(
            containerColor = color.copy(alpha = 0.09f + 0.16f * highlight), selectedContainerColor = color,
            labelColor = color, selectedLabelColor = ink),
        border = BorderStroke(1.dp, color.copy(alpha = if (active) 1f else 0.44f)),
        leadingIcon = {
            Icon(if (star) Icons.Rounded.Star else Icons.Rounded.CheckCircle,
                null, Modifier.size(16.dp), tint = ink)
        })
}

@Composable
private fun ParkCard(group: List<Facility>, favorite: Boolean, toggle: () -> Unit, select: (Facility) -> Unit,
    modifier: Modifier, highlight: Float) {
    val colors = MaterialTheme.colorScheme
    val first = group.first()
    val park = first.park
    Surface(modifier = modifier, color = lerp(colors.surfaceContainer, favoriteColor(), 0.09f * highlight),
        shape = RoundedCornerShape(22.dp)) {
        // The card opens the first visible surface. The star and each row own their taps.
        Column(Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Ouvrir la fiche de $park") {
            select(first)
        }.padding(vertical = 4.dp)) {
            Row(Modifier.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(park, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold)
                IconButton(onClick = toggle, modifier = Modifier.testTag("star_" + first.parkKey)) {
                    Icon(if (favorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                        if (favorite) "Retirer $park des favoris" else "Ajouter $park aux favoris",
                        tint = if (favorite) favoriteColor() else colors.onSurfaceVariant)
                }
            }
            group.forEach { item ->
                HorizontalDivider(Modifier.padding(horizontal = 14.dp), color = colors.outlineVariant.copy(alpha = 0.55f))
                Row(Modifier.fillMaxWidth().clickable { select(item) }.heightIn(min = 52.dp)
                    .padding(horizontal = 14.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(item.shortName, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant)
                    StatusBadge(item.condition)
                    Icon(Icons.Rounded.ChevronRight, null, Modifier.size(18.dp), tint = colors.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
internal fun StatusBadge(status: Condition) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val palette = when (status) {
        Condition.OPEN -> if (dark) AuthorizedDark else AuthorizedLight
        Condition.CLOSED -> if (dark) ProhibitedDark else ProhibitedLight
        else -> if (dark) PartialDark else PartialLight
    }
    val icon = statusIcon(status)
    Surface(color = palette.container, contentColor = palette.accent, shape = RoundedCornerShape(12.dp)) {
        Row(Modifier.padding(horizontal = 9.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Icon(icon, null, Modifier.size(16.dp))
            Text(if (status == Condition.TEMPORARY) "Fermé temp." else status.label,
                style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
        }
    }
}

internal fun statusIcon(status: Condition) = when (status) {
    Condition.OPEN -> Icons.Rounded.CheckCircle
    Condition.CLOSED -> Icons.Rounded.Block
    Condition.OUTSIDE, Condition.TEMPORARY -> Icons.Rounded.Schedule
    Condition.UNKNOWN -> Icons.AutoMirrored.Rounded.HelpOutline
}
