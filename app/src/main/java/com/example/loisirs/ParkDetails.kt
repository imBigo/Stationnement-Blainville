package com.example.loisirs

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.components.openExternalUrl
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ParkDetails(
    group: List<Facility>, initial: Facility, board: Board, date: LocalDate, favorite: Boolean,
    tick: () -> Unit, star: () -> Unit, showMap: () -> Unit, dismiss: () -> Unit,
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val separate = group.any { it.hours != initial.hours || it.address != initial.address }
    var selected by remember(initial.parkKey) { mutableStateOf(initial.kind) }
    val item = group.firstOrNull { it.kind == selected } ?: initial
    val schedule = remember(item.hours, date) { item.hours.schedule(date) }
    // Keep the drag anchor independent of the changing top inset. Only the body scrolls.
    val maxHeight = LocalConfiguration.current.screenHeightDp.dp * 0.86f
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = dismiss, sheetState = sheet,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
    ) {
        Column(Modifier.fillMaxWidth().heightIn(max = maxHeight).navigationBarsPadding()
            .testTag("park_details")) {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, bottom = 6.dp)
                .testTag("park_header"), verticalAlignment = Alignment.CenterVertically) {
                Text(item.park, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                IconButton(onClick = star) {
                    Icon(if (favorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                        if (favorite) "Retirer des favoris" else "Ajouter aux favoris",
                        tint = if (favorite) favoriteColor() else colors.onSurfaceVariant)
                }
                IconButton(onClick = { tick(); dismiss() }) {
                    Icon(Icons.Rounded.Close, "Fermer la fiche")
                }
            }
            Column(Modifier.fillMaxWidth().weight(1f, fill = false)
                .testTag("park_scroll").verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (board.failed || board.loading) Text("Données en mémoire", color = colors.error)
                if (separate) Text("Choisis une surface pour voir son horaire.",
                    style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                Surface(color = colors.surfaceContainerHigh, shape = RoundedCornerShape(18.dp)) {
                    Column {
                        group.forEachIndexed { i, surface ->
                            if (i > 0) HorizontalDivider(color = colors.outlineVariant, modifier = Modifier.padding(horizontal = 12.dp))
                            val active = item == surface
                            val select = if (!separate) Modifier else Modifier.selectable(active, role = Role.RadioButton) {
                                if (!active) { tick(); selected = surface.kind }
                            }
                            Row(Modifier.fillMaxWidth().then(select).heightIn(min = 46.dp)
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (separate) RadioButton(selected = active, onClick = null, modifier = Modifier.size(18.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(surface.shortName, style = MaterialTheme.typography.titleSmall)
                                    if (surface.condition == Condition.UNKNOWN || surface.condition == Condition.TEMPORARY) {
                                        val note = if (surface.condition == Condition.UNKNOWN &&
                                            surface.notice.normalized().startsWith("ouvert")) "Horaire à confirmer"
                                            else surface.notice.ifBlank { "État non précisé" }
                                        Text(note, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                                    }
                                }
                                StatusBadge(surface.condition)
                            }
                        }
                    }
                }
                if (item.address.isNotBlank()) Text(item.address, style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (item.point != null || item.mapUrl != null) {
                        FilledTonalButton(onClick = {
                            if (item.point != null) { tick(); showMap() }
                            else item.mapUrl?.let { openExternalUrl(context, it) }
                        }) {
                            Icon(Icons.Rounded.Place, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(if (item.point != null) "Carte" else "Carte Ville")
                        }
                    }
                    TextButton(onClick = { openExternalUrl(context, item.cityUrl) }) {
                        Text("Fiche officielle")
                        Spacer(Modifier.width(5.dp))
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, Modifier.size(15.dp))
                    }
                }
                val order = item.hours.indices.sortedBy { it != schedule.active }
                for (index in order) {
                    key(item.hours, date, index) {
                        HoursSection(item.hours[index].title, schedule.rows[index], index == schedule.active, tick)
                    }
                }
                board.snapshot?.report?.published?.let {
                    Text("Mise à jour de la Ville le $it", style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun HoursSection(title: String, rows: List<HoursRow>, active: Boolean, tick: () -> Unit) {
    var expanded by remember { mutableStateOf(active) }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    Column {
        Row(Modifier.fillMaxWidth().clickable { tick(); expanded = !expanded }.heightIn(min = 46.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                if (expanded) "Réduire" else "Développer")
        }
        if (expanded) {
            // Keep today's hours above the fold even late in the holiday period.
            rows.filterNot { it.past }.forEach { DayRow(it) }
            val past = rows.filter { it.past }
            if (past.isNotEmpty()) {
                Text("Jours passés", Modifier.padding(start = 10.dp, top = 8.dp, bottom = 2.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                past.asReversed().forEach { DayRow(it) }
            }
        }
    }
}

@Composable
private fun DayRow(row: HoursRow) {
    val colors = MaterialTheme.colorScheme
    val ink = when {
        row.today -> colors.onPrimaryContainer
        row.past -> colors.onSurfaceVariant.copy(alpha = 0.74f)
        else -> colors.onSurface
    }
    Surface(shape = RoundedCornerShape(12.dp),
        color = if (row.today) colors.primaryContainer else Color.Transparent, contentColor = ink) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = if (row.today) 9.dp else 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Column(Modifier.weight(1f)) {
                if (row.today) Text("Aujourd’hui", style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold, color = colors.primary, modifier = Modifier.testTag("today_hours"))
                if (row.day.isNotBlank()) Text(row.day, style = MaterialTheme.typography.bodyMedium)
            }
            Text(row.value.replaceFirstChar { it.uppercaseChar() }, style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (row.today) FontWeight.SemiBold else FontWeight.Normal)
        }
    }
}
