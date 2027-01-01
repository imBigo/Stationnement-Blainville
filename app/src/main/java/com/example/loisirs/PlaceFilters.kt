package com.example.loisirs

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp

internal enum class ServiceGroup(val title: String, val icon: ImageVector, val ids: Set<Int>) {
    family("Parcs et famille", Icons.Rounded.Park, setOf(5, 16, 17, 23, 57, 13, 73, 83, 14)),
    sports("Terrains et jeux", Icons.Rounded.SportsBasketball, setOf(6, 12, 15, 25, 26, 20, 27, 21, 24, 19, 58, 103)),
    fitness("Sports et entraînement", Icons.Rounded.FitnessCenter, setOf(9, 18, 41, 44, 70, 71, 81, 86)),
    culture("Culture et lecture", Icons.Rounded.Museum, setOf(10, 30, 77, 78, 84, 85, 102)),
    access("Stationnement, recharge et vélo", Icons.Rounded.DirectionsCar, accessServices),
    civic("Services et sécurité", Icons.Rounded.AccountBalance, setOf(28, 29, 31, 32, 33, 34, 35, 36, 37, 39, 40, 42)),
}

private val serviceWords = amenities.mapValues { (id, name) ->
    val aliases = when (id) {
        11 -> "électrique"
        17 -> "canin"
        34 -> "dea"
        43 -> "parking"
        else -> ""
    }
    "$name $aliases".normalized().split(' ')
}

internal fun matchingServices(search: String): Set<Int> {
    val terms = search.normalized().split(' ')
    return serviceWords.filterValues { words ->
        terms.all { term -> words.any { it.startsWith(term) || it + "s" == term } }
    }.keys
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PlaceFilters(
    candidates: List<Place>, topic: PlaceTopic?, services: Set<Int>, tick: () -> Unit,
    dismiss: () -> Unit, applyFilters: (PlaceTopic?, Set<Int>) -> Unit,
) {
    // Keep the underlying map, list and active filters untouched until confirmation.
    var category by remember { mutableStateOf(topic) }
    var selected by remember { mutableStateOf(services) }
    var search by remember { mutableStateOf("") }
    var expanded by remember { mutableStateOf(emptySet<ServiceGroup>()) }
    val colors = MaterialTheme.colorScheme
    val dark = colors.background.luminance() < 0.5f
    val matching = remember(candidates, selected) { candidates.filter { it.tags.containsAll(selected) } }
    val results = remember(matching, category) {
        val group = category
        if (group == null) matching else matching.filter { group in it.topics }
    }
    val available = remember(results) { results.flatMapTo(mutableSetOf()) { it.tags } }
    val visible = remember(search) { matchingServices(search) }
    SlidingSheet("Filtres", "place_filters", tick, dismiss, expanded = true, footer = {
        HorizontalDivider()
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(enabled = selected.isNotEmpty() || category != null || search.isNotEmpty(),
                onClick = { tick(); category = null; selected = emptySet(); search = "" }) {
                Text("Effacer")
            }
            Button(onClick = { applyFilters(category, selected) }, enabled = results.isNotEmpty(),
                modifier = Modifier.weight(1f).testTag("apply_place_filters")) {
                Text(when (results.size) {
                    0 -> "Aucun résultat"
                    1 -> "Voir le lieu"
                    else -> "Voir les ${results.size} lieux"
                })
            }
        }
    }) {
        val focus = LocalFocusManager.current
        Text("Type de lieu", style = MaterialTheme.typography.titleSmall, color = colors.primary)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (group in listOf(null) + PlaceTopic.entries) {
                val active = group == category
                val enabled = active || group == null || matching.any { group in it.topics }
                FilterChip(selected = active, enabled = enabled,
                    modifier = Modifier.testTag("category_${group?.name ?: "all"}"),
                    onClick = { tick(); category = if (active) null else group },
                    shape = RoundedCornerShape(12.dp), label = { Text(group?.label ?: "Tous") },
                    leadingIcon = {
                        val tint = if (active) colors.onSecondaryContainer else group?.color(dark) ?: colors.primary
                        Icon(if (active) Icons.Rounded.Check else group?.icon ?: Icons.Rounded.Explore,
                            null, Modifier.size(17.dp), tint = if (enabled) tint else colors.onSurface.copy(alpha = 0.38f))
                    })
            }
        }
        HorizontalDivider(Modifier.padding(vertical = 12.dp))
        Text("Activités et services", style = MaterialTheme.typography.titleSmall, color = colors.primary)
        Text(if (candidates.isEmpty()) "Aucun lieu à filtrer. Vérifie la recherche et les favoris."
            else "Chaque lieu doit offrir tout ce que tu coches.",
            color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(top = 4.dp, bottom = 10.dp))
        OutlinedTextField(search, onValueChange = { search = it.take(80) }, singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("service_search"),
            shape = RoundedCornerShape(16.dp), placeholder = { Text("Ex. tennis, jeux d’eau") },
            leadingIcon = { Icon(Icons.Rounded.Search, null) },
            trailingIcon = if (search.isEmpty()) null else {
                { IconButton(onClick = { search = "" }) { Icon(Icons.Rounded.Close, "Effacer la recherche de filtres") } }
            }, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }))
        Spacer(Modifier.height(8.dp))
        if (visible.isEmpty()) {
            Text("Aucun filtre trouvé. Essaie un autre mot.", style = MaterialTheme.typography.bodyMedium)
        } else if (search.isNotBlank() && visible.none { it in available || it in selected }) {
            Text("Aucun lieu ne propose cette combinaison. Retire un filtre pour élargir la recherche.",
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
        for (group in ServiceGroup.entries) {
            val options = group.ids.intersect(visible)
            if (options.isEmpty()) continue
            val chosen = group.ids.intersect(selected)
            val searching = search.isNotBlank()
            val open = searching || group in expanded
            val state = if (open) "Dépliée" else "Repliée"
            Row(Modifier.fillMaxWidth().testTag("group_${group.name}")
                .then(if (searching) Modifier else Modifier.semantics { stateDescription = state }
                    .clickable(role = Role.Button) {
                        tick()
                        focus.clearFocus()
                        expanded = if (open) expanded - group else expanded + group
                    })
                .heightIn(min = 52.dp).padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(group.icon, null, Modifier.size(20.dp), tint = colors.primary)
                Column(Modifier.weight(1f)) {
                    Text(group.title, style = MaterialTheme.typography.titleSmall)
                    if (!open && chosen.isNotEmpty()) {
                        Text(chosen.joinToString(" · ") { amenities.getValue(it) },
                            style = MaterialTheme.typography.bodySmall, color = colors.primary)
                    }
                }
                if (!searching) Icon(if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    null, Modifier.size(22.dp), colors.onSurfaceVariant)
            }
            if (open) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (id in options) {
                        val active = id in selected
                        ServiceChip(id, amenities.getValue(id), active, "filter", enabled = active || id in available) {
                            tick()
                            focus.clearFocus()
                            selected = if (active) selected - id else selected + id
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
            }
            if (!searching && group != ServiceGroup.entries.last()) HorizontalDivider()
        }
    }
}
