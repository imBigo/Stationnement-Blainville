package com.example.loisirs

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.example.ui.components.openExternalUrl
import com.example.ui.theme.*
import kotlinx.coroutines.CancellationException
import okhttp3.OkHttpClient
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val localTime = DateTimeFormatter.ofPattern("d MMM à HH 'h' mm", Locale.CANADA_FRENCH)
    .withZone(ZoneId.of("America/Toronto"))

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

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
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
    RecreationScreen(sport, board, stars, { sport = it }, { refresh++ }) { key ->
        stars = if (key in stars) stars - key else stars + key
        store.favorites = stars
    }
}

@Composable
internal fun RecreationScreen(
    sport: Sport, board: Board, stars: Set<String>,
    choose: (Sport) -> Unit, refresh: () -> Unit, toggle: (String) -> Unit,
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    var query by rememberSaveable { mutableStateOf("") }
    var searching by rememberSaveable { mutableStateOf(false) }
    var openOnly by rememberSaveable { mutableStateOf(false) }
    var favoritesOnly by rememberSaveable { mutableStateOf(false) }
    var details by remember(sport) { mutableStateOf<String?>(null) }
    val report = board.snapshot?.report
    val groups = remember(report, stars, openOnly, favoritesOnly, query) {
        report?.byPark(query, openOnly, favoritesOnly, stars).orEmpty()
    }
    val list = rememberLazyListState()
    LaunchedEffect(sport, query, openOnly, favoritesOnly) { list.scrollToItem(0) }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 60.dp), verticalAlignment = Alignment.CenterVertically) {
            if (searching) {
                OutlinedTextField(
                    value = query, onValueChange = { query = it }, singleLine = true,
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
                Text("Installations", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                IconButton(onClick = { searching = true }) { Icon(Icons.Rounded.Search, "Rechercher") }
            }
            IconButton(onClick = refresh, enabled = !board.loading) {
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
        LazyColumn(state = list, modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item(key = "filters") {
                Column {
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        FilterChip(selected = openOnly, onClick = { openOnly = !openOnly },
                            label = { Text(report?.let { "Ouvert · " + it.openCount + "/" + it.facilities.size } ?: "Ouvert") },
                            leadingIcon = {
                                Icon(Icons.Rounded.CheckCircle, null, Modifier.size(17.dp))
                            })
                        FilterChip(selected = favoritesOnly, onClick = { favoritesOnly = !favoritesOnly },
                            label = { Text("Favoris") },
                            leadingIcon = { Icon(Icons.Rounded.Star, null, Modifier.size(17.dp)) })
                    }
                    if (board.failed) {
                        Surface(color = colors.errorContainer, shape = RoundedCornerShape(16.dp)) {
                            Row(Modifier.fillMaxWidth().padding(start = 12.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Text(if (report == null) "Vérification impossible"
                                    else "Actualisation impossible · données en mémoire",
                                    Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                TextButton(onClick = refresh) { Text("Réessayer") }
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
            if (report != null && groups.isEmpty()) {
                item {
                    Text(when {
                        query.isNotBlank() -> "Aucun résultat pour cette recherche."
                        favoritesOnly && stars.isEmpty() -> "Touche l’étoile d’un parc pour l’ajouter à tes favoris."
                        favoritesOnly -> "Aucun favori ne correspond aux filtres."
                        else -> "La Ville n’indique aucune installation ouverte dans cette catégorie."
                    })
                    TextButton(onClick = { query = ""; openOnly = false; favoritesOnly = false; searching = false }) {
                        Text("Tout afficher")
                    }
                }
            }
            items(groups, key = { "park_" + it.first().parkKey }) { group ->
                val park = group.first()
                ParkCard(group, park.parkKey in stars, { toggle(park.parkKey) }) {
                    details = it.parkKey + "|" + it.kind
                }
            }
        }
    }
    report?.facilities?.firstOrNull { it.parkKey + "|" + it.kind == details }?.let { facility ->
        FacilityDetails(facility, board) { details = null }
    }
}

@Composable
private fun ParkCard(group: List<Facility>, favorite: Boolean, toggle: () -> Unit, select: (Facility) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(color = colors.surfaceContainer, shape = RoundedCornerShape(22.dp)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val park = group.first().park
                Text(park, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold)
                IconButton(onClick = toggle, modifier = Modifier.testTag("star_" + group.first().parkKey)) {
                    Icon(if (favorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                        if (favorite) "Retirer $park des favoris" else "Ajouter $park aux favoris",
                        tint = if (favorite) colors.primary else colors.onSurfaceVariant)
                }
            }
            group.forEach { item ->
                HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.55f))
                Row(Modifier.fillMaxWidth().clickable { select(item) }.heightIn(min = 52.dp)
                    .padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically,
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
private fun StatusBadge(status: Condition) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val palette = when (status) {
        Condition.OPEN -> if (dark) AuthorizedDark else AuthorizedLight
        Condition.CLOSED -> if (dark) ProhibitedDark else ProhibitedLight
        else -> if (dark) PartialDark else PartialLight
    }
    val icon = when (status) {
        Condition.OPEN -> Icons.Rounded.CheckCircle
        Condition.CLOSED -> Icons.Rounded.Block
        Condition.TEMPORARY -> Icons.Rounded.Schedule
        Condition.UNKNOWN -> Icons.Rounded.HelpOutline
    }
    Surface(color = palette.container, contentColor = palette.accent, shape = RoundedCornerShape(12.dp)) {
        Row(Modifier.padding(horizontal = 9.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Icon(icon, null, Modifier.size(16.dp))
            Text(if (status == Condition.TEMPORARY) "Fermé temp." else status.label,
                style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FacilityDetails(item: Facility, board: Board, dismiss: () -> Unit) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    ModalBottomSheet(onDismissRequest = dismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(start = 22.dp, end = 22.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(item.park, style = MaterialTheme.typography.headlineSmall)
            Text(item.kind, style = MaterialTheme.typography.titleMedium)
            StatusBadge(item.condition)
            if (item.condition == Condition.TEMPORARY || item.condition == Condition.UNKNOWN) {
                Text(item.notice.ifBlank { "La Ville n’indique aucun état reconnu." })
            }
            if (board.failed || board.loading) Text("Données en mémoire", color = colors.error)
            board.snapshot?.report?.published?.let { Text("Mise à jour de la Ville le " + it,
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant) }
            if (item.address.isNotBlank()) Text(item.address)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                item.mapUrl?.let { map ->
                    FilledTonalButton(onClick = { openExternalUrl(context, map) }) {
                        Icon(Icons.Rounded.Place, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Carte")
                    }
                }
                TextButton(onClick = { openExternalUrl(context, item.cityUrl) }) {
                    Text("Fiche officielle")
                    Spacer(Modifier.width(6.dp))
                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, Modifier.size(16.dp))
                }
            }
            item.hours.forEachIndexed { index, section ->
                var expanded by remember(item.cityUrl, index) { mutableStateOf(index == 0) }
                HorizontalDivider()
                Row(Modifier.fillMaxWidth().clickable { expanded = !expanded }.heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(section.title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        if (expanded) "Réduire" else "Développer")
                }
                if (expanded) section.lines.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
            }
        }
    }
}
