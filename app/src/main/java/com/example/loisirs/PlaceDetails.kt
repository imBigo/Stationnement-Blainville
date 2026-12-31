package com.example.loisirs

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.ui.components.openExternalUrl
import kotlinx.coroutines.CancellationException

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PlaceDetails(
    place: Place, store: PlacesStore, favorite: Boolean, tick: () -> Unit,
    star: () -> Unit, showMap: () -> Unit, dismiss: () -> Unit,
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val site = place.main
    var info by remember(site) { mutableStateOf<PlaceInfo?>(null) }
    var failed by remember(site) { mutableStateOf(false) }
    var retry by remember(site) { mutableIntStateOf(0) }
    var loading by remember(site) { mutableStateOf(true) }
    LaunchedEffect(site, retry) {
        loading = true
        failed = false
        info = store.cachedInfo(site)
        try {
            info = store.info(site)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
        }
        loading = false
    }
    DetailSheet(site.name, "place", favorite, tick, star, dismiss) {
        Text(place.topic.label, style = MaterialTheme.typography.titleSmall, color = colors.primary)
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        info?.let {
            Field(Icons.Rounded.Place, it.address)
            Field(Icons.Rounded.Schedule, it.hours)
            Field(Icons.Rounded.Phone, it.phone)
        }
        if (failed) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(if (info == null) "Coordonnées indisponibles" else "Coordonnées enregistrées",
                Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            TextButton(onClick = { tick(); retry++ }) { Text("Réessayer") }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { tick(); showMap() }) {
                Icon(Icons.Rounded.Map, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Carte")
            }
            FilledTonalButton(onClick = { tick(); openExternalUrl(context, site.directions) }) {
                Icon(Icons.Rounded.Directions, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Itinéraire")
            }
        }
        for (extra in place.sites.distinctBy { it.point }.drop(1)) {
            val destination = if (43 in extra.tags) "le stationnement" else "la station vélo"
            TextButton(onClick = { tick(); openExternalUrl(context, extra.directions) }) {
                Icon(if (43 in extra.tags) Icons.Rounded.LocalParking else Icons.Rounded.PedalBike,
                    null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Itinéraire vers $destination")
            }
        }
        if (place.features.isNotEmpty()) {
            HorizontalDivider(color = colors.outlineVariant)
            Text("Sur place", style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                place.features.forEach { label ->
                    Surface(shape = RoundedCornerShape(12.dp), color = colors.surfaceContainerHigh) {
                        Text(label, Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
        TextButton(onClick = { tick(); openExternalUrl(context, site.url) }) {
            Text("Fiche de la Ville")
            Spacer(Modifier.width(6.dp))
            Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, Modifier.size(16.dp))
        }
    }
}

@Composable
private fun Field(icon: ImageVector, label: String) {
    if (label.isBlank()) return
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(icon, null, Modifier.size(19.dp), MaterialTheme.colorScheme.onSurfaceVariant)
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}
