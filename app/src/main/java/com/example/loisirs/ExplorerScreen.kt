package com.example.loisirs

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.IceSkating
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.SportsBaseball
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.launch

private enum class Section(val title: String, val icon: ImageVector, val sport: Sport?) {
    PLACES("Lieux", Icons.Rounded.Place, null),
    ICE(Sport.ICE.label, Icons.Rounded.IceSkating, Sport.ICE),
    BALL(Sport.BALL.label, Icons.Rounded.SportsBaseball, Sport.BALL),
}

@Composable
internal fun ExplorerRoute(repository: ExplorerRepository) {
    val scope = rememberCoroutineScope()
    val layers = rememberMapLayers(repository)
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        scope.launch { repository.refreshMap() }
    }
    ExplorerScreen(
        places = { map -> PlacesRoute(repository, map, layers) },
        recreation = { sport, map -> RecreationRoute(repository, sport, map, layers) },
    )
}

@Composable
internal fun ExplorerScreen(
    places: @Composable (MutableState<Boolean>) -> Unit,
    recreation: @Composable (Sport, MutableState<Boolean>) -> Unit,
) {
    var section by rememberSaveable { mutableStateOf(Section.PLACES) }
    val map = rememberSaveable { mutableStateOf(false) }
    val state = rememberSaveableStateHolder()
    val focus = LocalFocusManager.current
    val haptics = LocalHapticFeedback.current
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize().testTag("explorer")) {
        // The section is the subject. List/map and the filters below change how it is shown.
        BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
            val compact = maxWidth < 355.dp * LocalDensity.current.fontScale
            Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (option in Section.entries) {
                    val active = section == option
                    Surface(
                        modifier = Modifier.weight(if (option == Section.ICE) 1.18f else 1f),
                        shape = MaterialTheme.shapes.large,
                        color = if (active) colors.primaryContainer else colors.surfaceContainer,
                        contentColor = if (active) colors.onPrimaryContainer else colors.onSurfaceVariant,
                    ) {
                        val tab = Modifier.selectable(active, role = Role.Tab) {
                            if (section != option) {
                                focus.clearFocus()
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                section = option
                            }
                        }.testTag("explore_${option.name}").heightIn(min = 48.dp)
                            .padding(horizontal = 2.dp, vertical = 6.dp)
                        val contents: @Composable () -> Unit = {
                            Icon(option.icon, null, Modifier.size(19.dp))
                            Text(option.title, style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                textAlign = TextAlign.Center)
                        }
                        if (compact) {
                            Column(tab, horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically)) { contents() }
                        } else {
                            Row(tab, verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally)) { contents() }
                        }
                    }
                }
            }
        }
        // Keep queries, filters and scroll positions separate. The display mode follows the user.
        state.SaveableStateProvider(section.name) {
            val sport = section.sport
            if (sport == null) places(map) else recreation(sport, map)
        }
    }
}
