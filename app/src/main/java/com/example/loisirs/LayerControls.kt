package com.example.loisirs

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.theme.withDarkContrast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class LayerChoice(
    val districts: Boolean = false,
    val selected: Int? = null,
    val bikes: Set<CycleKind> = emptySet(),
    val markers: Boolean = true,
) {
    val hasOverlays get() = districts || bikes.isNotEmpty()
    val customized get() = hasOverlays || !markers
}

internal class MapLayerState(initial: LayerChoice = LayerChoice()) {
    var choice by mutableStateOf(initial)
    var data by mutableStateOf<CityLayers?>(null)

    fun revealMarker() {
        choice = choice.copy(markers = true, selected = null)
    }
}

// Shared across Explorer sections. Only small display preferences belong in saved state.
@Composable
internal fun rememberMapLayers(): MapLayerState {
    val state = rememberSaveable(saver = listSaver<MapLayerState, Int>(
        save = { state ->
            val c = state.choice
            listOf(if (c.districts) c.selected ?: 0 else -1, if (c.markers) 1 else 0) + c.bikes.map { it.id }
        },
        restore = { saved ->
            MapLayerState(LayerChoice(saved[0] >= 0, saved[0].takeIf { it > 0 },
                CycleKind.entries.filter { it.id in saved.drop(2) }.toSet(), saved[1] == 1))
        },
    )) { MapLayerState() }
    val assets = LocalContext.current.assets
    LaunchedEffect(state) {
        state.data = withContext(Dispatchers.Default) { CityLayers.load(assets) }
    }
    return state
}

@Composable
internal fun LayersButton(state: MapLayerState, tick: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    val choice = state.choice
    FilterChip(selected = choice.customized, onClick = { tick(); open = true },
        modifier = Modifier.testTag("map_layers"),
        label = { Text("Couches") }, shape = RoundedCornerShape(12.dp),
        leadingIcon = { Icon(Icons.Rounded.Layers, null, Modifier.size(18.dp)) })
    if (open) {
        val data = state.data
        var draft by remember { mutableStateOf(choice) }
        var expanded by remember { mutableStateOf(false) }
        val colors = MaterialTheme.colorScheme
        val names = data?.districts.orEmpty()
        val current = names.firstOrNull { it.number == draft.selected }
        SlidingSheet("Couches de la carte", "map_layers", tick, { open = false }, footer = {
            HorizontalDivider()
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TextButton(enabled = draft.customized, onClick = {
                    tick()
                    draft = LayerChoice()
                    expanded = false
                }) { Text("Réinitialiser") }
                Button(onClick = {
                    tick()
                    state.choice = draft
                    open = false
                }, enabled = data != null, modifier = Modifier.weight(1f).testTag("layers_apply")) {
                    Text("Voir la carte")
                }
            }
        }) {
            // Keep both switches above the expandable list so neither moves out of reach.
            LayerSwitch("Afficher les repères", "layers_markers", draft.markers) {
                tick()
                draft = draft.copy(markers = it)
            }
            LayerSwitch("Districts", "districts_switch", draft.districts) {
                tick()
                draft = draft.copy(districts = it, selected = null)
                expanded = false
            }
            if (draft.districts) {
                Surface(shape = RoundedCornerShape(16.dp), color = colors.surfaceContainerHigh) {
                    Column {
                        Row(Modifier.fillMaxWidth().testTag("district_picker")
                            .clickable { tick(); expanded = !expanded }
                            .heightIn(min = 50.dp).padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text(current?.title ?: "Tous les districts", Modifier.weight(1f),
                                color = colors.primary, style = MaterialTheme.typography.titleSmall)
                            Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null)
                        }
                        if (expanded) Column(Modifier.selectableGroup()) {
                            for (option in listOf(null) + names) {
                                val selected = option == current
                                Row(Modifier.fillMaxWidth().testTag("district_${option?.number ?: 0}")
                                    .selectable(selected, role = Role.RadioButton) {
                                        tick()
                                        draft = draft.copy(selected = option?.number)
                                        expanded = false
                                    }.heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically) {
                                    RadioButton(selected, onClick = null)
                                    if (option != null) Box(Modifier.size(12.dp)
                                        .background(option.color, RoundedCornerShape(3.dp)))
                                    Text(option?.title ?: "Tous les districts", style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                    }
                }
                Text(if (draft.markers) "Masque les repères pour mieux voir les numéros des districts."
                    else "Touche un district sur la carte pour le voir de plus près.",
                    style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp))
            }
            HorizontalDivider(Modifier.padding(top = 12.dp))
            val all = draft.bikes.size == CycleKind.entries.size
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Pistes cyclables", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold)
                TextButton(onClick = {
                    tick()
                    draft = draft.copy(bikes = if (all) emptySet() else CycleKind.entries.toSet())
                }, modifier = Modifier.testTag("cycles_all")) {
                    Text(if (all) "Tout décocher" else "Tout cocher")
                }
            }
            for (kind in CycleKind.entries) {
                val checked = kind in draft.bikes
                Row(Modifier.fillMaxWidth().testTag("cycle_${kind.id}").toggleable(checked, role = Role.Checkbox) {
                    tick()
                    draft = draft.copy(bikes = if (it) draft.bikes + kind else draft.bikes - kind)
                }.heightIn(min = 48.dp).padding(end = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    RouteSample(kind)
                    Text(kind.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    Checkbox(checked, onCheckedChange = null)
                }
            }
        }
    }
}

@Composable
internal fun layerSwitchColors(): SwitchColors {
    val colors = MaterialTheme.colorScheme
    return SwitchDefaults.colors(
        checkedTrackColor = colors.primary,
        checkedThumbColor = colors.onPrimary,
        checkedIconColor = colors.primary,
        uncheckedTrackColor = colors.surfaceVariant,
        uncheckedThumbColor = colors.onSurfaceVariant,
        uncheckedBorderColor = colors.onSurfaceVariant,
    ).withDarkContrast()
}

@Composable
private fun LayerSwitch(title: String, tag: String, checked: Boolean, change: (Boolean) -> Unit) {
    // A single touch target and accessibility action for the label and switch.
    Row(Modifier.fillMaxWidth().testTag(tag)
        .toggleable(checked, role = Role.Switch, onValueChange = change).heightIn(min = 54.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold)
        Switch(
            checked = checked,
            onCheckedChange = null,
            colors = layerSwitchColors(),
            thumbContent = if (checked) {
                { Icon(Icons.Rounded.Check, null, Modifier.size(SwitchDefaults.IconSize)) }
            } else null,
        )
    }
}
