package com.example.loisirs

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

private val PlaceTopic.icon get() = when (this) {
    PlaceTopic.PARK -> Icons.Rounded.Park
    PlaceTopic.CULTURE -> Icons.Rounded.Museum
    PlaceTopic.SPORT -> Icons.Rounded.SportsBasketball
    PlaceTopic.SERVICES -> Icons.Rounded.AccountBalance
    PlaceTopic.SCHOOL -> Icons.Rounded.School
    PlaceTopic.TRANSIT -> Icons.Rounded.DirectionsCar
}

private fun PlaceTopic.color(dark: Boolean) = when (this) {
    PlaceTopic.PARK -> if (dark) Color(0xFF73DEB4) else Color(0xFF116B52)
    PlaceTopic.CULTURE -> if (dark) Color(0xFFD3AAFF) else Color(0xFF7545A2)
    PlaceTopic.SPORT -> if (dark) Color(0xFFFFB87D) else Color(0xFF984607)
    PlaceTopic.SERVICES -> if (dark) Color(0xFF98C3FF) else Color(0xFF265AA0)
    PlaceTopic.SCHOOL -> if (dark) Color(0xFFF6A6C7) else Color(0xFF973D6C)
    PlaceTopic.TRANSIT -> if (dark) Color(0xFF80DAED) else Color(0xFF10667D)
}

@Composable
private fun TopicIcon(topic: PlaceTopic) {
    val tint = topic.color(MaterialTheme.colorScheme.background.luminance() < 0.5f)
    Box(Modifier.size(40.dp).background(tint.copy(alpha = 0.14f), RoundedCornerShape(14.dp)),
        contentAlignment = Alignment.Center) {
        Icon(topic.icon, topic.label, Modifier.size(22.dp), tint)
    }
}

@Composable
internal fun PlaceCard(
    place: Place, favorite: Boolean, service: Int?, query: String, modifier: Modifier,
    star: () -> Unit, open: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val description = remember(place, service, query) {
        val match = query.normalized()
        val sorted = place.features.sortedByDescending { feature ->
            feature == service?.let { amenities[it] } || (match.isNotBlank() && match in feature.normalized())
        }
        val hints = sorted.filterNot { it.normalized() in place.mapTitle.normalized() }
        if (hints.isEmpty()) place.topic.label else hints.take(2).joinToString("  ·  ") +
            if (hints.size > 2) "  +${hints.size - 2}" else ""
    }
    Surface(onClick = open, modifier = modifier.fillMaxWidth().testTag("place_${place.mapKey}"),
        color = colors.surfaceContainer, shape = RoundedCornerShape(22.dp)) {
        Row(Modifier.padding(start = 14.dp, end = 4.dp, top = 13.dp, bottom = 13.dp),
            verticalAlignment = Alignment.CenterVertically) {
            TopicIcon(place.topic)
            Column(Modifier.weight(1f).padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(place.mapTitle, style = MaterialTheme.typography.titleMedium)
                Text(description, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = star, modifier = Modifier.testTag("star_${place.mapKey}")) {
                Icon(if (favorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                    if (favorite) "Retirer ${place.mapTitle} des favoris" else "Ajouter ${place.mapTitle} aux favoris",
                    tint = if (favorite) favoriteColor() else colors.onSurfaceVariant)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PlaceFilters(
    places: List<Place>, topic: PlaceTopic?, service: Int?, dismiss: () -> Unit,
    choose: (PlaceTopic?, Int?) -> Unit,
) {
    val counts = remember(places) { places.flatMap { it.tags }.groupingBy { it }.eachCount() }
    MapPanel("Explorer par catégorie", dismiss) {
        for (group in listOf(null) + PlaceTopic.entries) {
            val selected = group == topic && service == null
            val count = places.count { group == null || group in it.topics }
            if (count == 0) continue
            Row(Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton) {
                choose(group, null)
            }.heightIn(min = 54.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (group != null) TopicIcon(group) else Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Explore, null, tint = MaterialTheme.colorScheme.primary)
                }
                Text(group?.label ?: "Tous les lieux", Modifier.weight(1f),
                    style = MaterialTheme.typography.titleSmall)
                Text("$count", color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium)
                RadioButton(selected, onClick = null)
            }
        }
        HorizontalDivider(Modifier.padding(vertical = 12.dp))
        Text("Activités et services", style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for ((id, label) in amenities) {
                if (id !in counts) continue
                FilterChip(selected = service == id, label = { Text(label) },
                    onClick = { choose(null, id.takeUnless { it == service }) })
            }
        }
    }
}

@Composable
internal fun PlaceMarker(
    modifier: Modifier, pins: List<Place>, stars: Set<String>, muted: Boolean, click: () -> Unit,
) {
    val group = pins.size > 1
    val topic = pins.first().topic
    val tint = when {
        muted -> Color(0xFF626971)
        group && pins.any { it.topic != topic } -> Color(0xFF203952)
        else -> topic.color(false)
    }
    val favorite = pins.any { it.mapKey in stars }
    val label = if (group) "${pins.size} lieux regroupés" else pins.first().mapTitle
    Box(modifier.size(52.dp).semantics {
        contentDescription = label + if (favorite) ", favori" else ""
    }.clickable(role = Role.Button, onClick = click), contentAlignment = Alignment.Center) {
        Box(Modifier.size(36.dp).background(tint, CircleShape).border(2.dp, Color.White, CircleShape),
            contentAlignment = Alignment.Center) {
            if (group) Text(pins.size.toString(), color = Color.White, fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.labelLarge)
            else Icon(topic.icon, null, Modifier.size(20.dp), Color.White)
        }
        if (favorite) FavoriteBadge(Modifier.align(Alignment.TopEnd), muted)
    }
}

@Composable
internal fun PlaceLegend(dismiss: () -> Unit) {
    MapPanel("Légende des lieux", dismiss) {
        for (topic in PlaceTopic.entries) {
            LegendRow(topic.label) {
                Box(Modifier.size(34.dp).background(topic.color(false), CircleShape),
                    contentAlignment = Alignment.Center) {
                    Icon(topic.icon, null, Modifier.size(20.dp), Color.White)
                }
            }
        }
        HorizontalDivider(Modifier.padding(vertical = 10.dp))
        LegendRow("Groupe de lieux", "Touche le chiffre pour zoomer ou choisir un lieu.") {
            Box(Modifier.size(34.dp).background(Color(0xFF203952), CircleShape),
                contentAlignment = Alignment.Center) { Text("3", color = Color.White) }
        }
        LegendRow("Favori") { FavoriteBadge() }
        LegendRow("Hors filtre", "Sans résultat, les lieux restent visibles en gris.") {
            Icon(Icons.Rounded.Place, null, tint = Color.Gray)
        }
        LegendRow("Ma position", "Le point bleu disparaît après deux minutes ou quand tu quittes la carte.") {
            Icon(Icons.Rounded.MyLocation, null, tint = MaterialTheme.colorScheme.primary)
        }
        Text("Le trait bleu délimite approximativement Blainville.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
