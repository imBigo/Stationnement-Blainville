package com.example.loisirs

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.mapSaver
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
import kotlinx.coroutines.launch
import java.time.Instant

internal data class LayerChoice(
    val districts: Boolean = false,
    // An empty set shows the whole city when the district layer is enabled.
    val selectedDistricts: Set<Int> = emptySet(),
    val bikes: Set<CycleKind> = emptySet(),
    val markers: Boolean = true,
) {
    val hasOverlays get() = districts || bikes.isNotEmpty()
    val customized get() = hasOverlays || !markers

    fun toggleDistrict(number: Int) = copy(
        selectedDistricts = if (number in selectedDistricts) selectedDistricts - number
            else selectedDistricts + number,
    )

    // Only the checkbox can remove a district. A map tap can only add one.
    fun addDistrict(number: Int) = if (number in selectedDistricts) this
        else copy(selectedDistricts = selectedDistricts + number)

    // Draw all twelve as an overview while keeping explicit choices in the picker.
    fun forMap(total: Int) = if (selectedDistricts.size == total || !districts) {
        copy(selectedDistricts = emptySet())
    } else this
}

internal fun List<District>.selectionTitle(): String = when (size) {
    0 -> "Tous les districts"
    1 -> first().title
    in 2..4 -> "Districts " + dropLast(1).joinToString(", ") { it.number.toString() } + " et ${last().number}"
    else -> "$size districts sélectionnés"
}

internal class MapLayerState(initial: LayerChoice = LayerChoice()) {
    var choice by mutableStateOf(initial)
    var data by mutableStateOf<CityLayers?>(null)

    var status by mutableStateOf<MapStatus?>(null)
    var checkNow: () -> Unit = {}

    fun revealMarker() {
        choice = choice.copy(markers = true, selectedDistricts = emptySet())
    }
}

// Shared across Explorer sections. Only small display preferences belong in saved state.
@Composable
internal fun rememberMapLayers(repository: ExplorerRepository? = null): MapLayerState {
    val state = rememberSaveable(saver = mapSaver(
        save = { state: MapLayerState ->
            val c = state.choice
            mapOf(
                "districts" to c.districts,
                "selected" to c.selectedDistricts.toIntArray(),
                "markers" to c.markers,
                "bikes" to c.bikes.map { it.id }.toIntArray(),
            )
        },
        restore = { saved ->
            val bikeIds = saved["bikes"] as IntArray
            MapLayerState(LayerChoice(
                districts = saved["districts"] as Boolean,
                selectedDistricts = (saved["selected"] as IntArray).toSet(),
                markers = saved["markers"] as Boolean,
                bikes = CycleKind.entries.filter { it.id in bikeIds }.toSet(),
            ))
        },
    )) { MapLayerState() }
    val assets = LocalContext.current.assets
    val scope = rememberCoroutineScope()
    LaunchedEffect(state, repository) {
        if (repository == null) {
            state.data = withContext(Dispatchers.Default) { CityLayers.load(assets) }
        } else {
            state.checkNow = {
                val current = repository.map.value
                if (!current.loading && !current.checkingLayers) {
                    scope.launch { repository.refreshMap(manual = true) }
                }
            }
            repository.map.collect { value ->
                state.status = value
                state.data = value.layers?.data
            }
        }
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
                draft = draft.copy(districts = it, selectedDistricts = emptySet())
                expanded = false
            }
            if (draft.districts) {
                DistrictPicker(
                    districts = names, selected = draft.selectedDistricts, expanded = expanded,
                    onExpand = { tick(); expanded = !expanded },
                    onAll = { tick(); draft = draft.copy(selectedDistricts = emptySet()) },
                    onToggle = { tick(); draft = draft.toggleDistrict(it) },
                )
                Text("Touche un district sur la carte pour l’ajouter. Décoche-le ici pour le retirer.",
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
            state.status?.let { status ->
                HorizontalDivider(Modifier.padding(top = 12.dp))
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    val busy = status.loading || status.checkingLayers
                    fun stamp(time: Long?) = if (time == null || time == 0L) "Copie intégrée"
                        else localTime.format(Instant.ofEpochMilli(time))
                    Column(Modifier.weight(1f)) {
                        Text(when {
                            busy -> "Vérification en cours…"
                            status.layersFailed || status.placesFailed -> "Données en mémoire"
                            else -> "Dernière vérification"
                        }, style = MaterialTheme.typography.labelLarge)
                        Text("Lieux · " + stamp(status.directory?.checked), style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant)
                        Text("Tracés · " + stamp(status.layers?.checked), style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant)
                    }
                    TextButton(onClick = { tick(); state.checkNow() }, enabled = !busy,
                        modifier = Modifier.testTag("layers_check")) {
                        Text(if (status.layersFailed || status.placesFailed) "Réessayer" else "Vérifier")
                    }
                }
            }
        }
    }
}

@Composable
private fun DistrictPicker(
    districts: List<District>, selected: Set<Int>, expanded: Boolean,
    onExpand: () -> Unit, onAll: () -> Unit, onToggle: (Int) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val all = selected.isEmpty() || selected.size == districts.size
    val summary = when {
        expanded && all -> "Choisir les districts"
        expanded && selected.size == 1 -> "1 district sélectionné"
        expanded -> "${selected.size} districts sélectionnés"
        all -> "Tous les districts"
        else -> districts.filter { it.number in selected }.selectionTitle()
    }
    Surface(shape = RoundedCornerShape(16.dp), color = colors.surfaceContainerHigh) {
        Column {
            Row(Modifier.fillMaxWidth().testTag("district_picker")
                .clickable(onClickLabel = if (expanded) "Replier" else "Développer", onClick = onExpand)
                .heightIn(min = 50.dp).padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(summary, Modifier.weight(1f), color = colors.primary,
                    style = MaterialTheme.typography.titleSmall)
                Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null)
            }
            if (expanded) {
                HorizontalDivider(color = colors.outlineVariant)
                Row(Modifier.fillMaxWidth().testTag("district_0")
                    .selectable(all, role = Role.Button, onClick = onAll)
                    .heightIn(min = 48.dp).padding(horizontal = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Layers, null, Modifier.size(18.dp), tint = colors.primary)
                    Text("Tous les districts", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    if (all) Icon(Icons.Rounded.Check, null, tint = colors.primary)
                }
                for (district in districts) {
                    val checked = district.number in selected
                    Row(Modifier.fillMaxWidth().testTag("district_${district.number}")
                        .toggleable(checked, role = Role.Checkbox) { onToggle(district.number) }
                        .heightIn(min = 48.dp).padding(start = 16.dp, end = 14.dp, top = 4.dp, bottom = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(12.dp).background(district.color, RoundedCornerShape(3.dp)))
                        Text(district.title, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        Checkbox(checked, onCheckedChange = null)
                    }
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
