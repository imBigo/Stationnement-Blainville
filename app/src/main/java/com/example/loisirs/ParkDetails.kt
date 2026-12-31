package com.example.loisirs

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.ui.components.openExternalUrl
import java.time.LocalDate
import kotlin.math.abs
import kotlinx.coroutines.launch

// Decide who owns the gesture on touch-down, before verticalScroll can move.
// A swipe back to the start of the schedule must never turn into a dismissal.
private suspend fun PointerInputScope.detectParkPull(
    scroll: ScrollState,
    headerBottom: () -> Int,
    onPull: (distance: Float, ready: Boolean) -> Unit,
    onRelease: (dismiss: Boolean) -> Unit,
) = awaitEachGesture {
    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
    val header = down.position.y < headerBottom()
    if (!header && (scroll.value != 0 || scroll.isScrollInProgress)) return@awaitEachGesture

    val threshold = (if (header) 72.dp else 112.dp).toPx()
    val slop = viewConfiguration.touchSlop
    var delta = Offset.Zero
    var claimed = false
    var ready = false
    var released = false
    try {
        while (true) {
            val change = awaitPointerEvent(PointerEventPass.Initial).changes.singleOrNull() ?: break
            if (change.id != down.id || change.isConsumed) break
            // Both positions use the sheet's current coordinate space, even
            // when the graphics layer moved between two pointer events.
            delta += change.position - change.previousPosition
            if (!claimed) {
                if (!change.pressed) break
                if (delta.getDistance() <= slop) continue
                // Let taps, horizontal gestures and upward scrolling pass through.
                if (delta.y < abs(delta.x) * 1.4f) break
                claimed = true
            }
            change.consume()
            ready = delta.y >= threshold && delta.y >= abs(delta.x) * 1.4f
            if (!change.pressed) {
                released = true
                break
            }
            // Resist excess travel so the user can still see the grip and reverse.
            val travel = (delta.y - slop).coerceAtLeast(0f)
            onPull(travel.coerceAtMost(threshold) + (travel - threshold).coerceAtLeast(0f) * 0.25f, ready)
        }
    } finally {
        if (claimed) onRelease(released && ready)
    }
}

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
    SlidingSheet(item.park, "park", tick, dismiss, favorite, star) {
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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun SlidingSheet(
    title: String, tag: String, tick: () -> Unit, dismiss: () -> Unit,
    favorite: Boolean = false, star: (() -> Unit)? = null,
    expanded: Boolean = false, footer: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    // Keep the drag anchor independent of the changing top inset. Only the body scrolls.
    val maxHeight = LocalConfiguration.current.screenHeightDp.dp * 0.86f
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val scroll = rememberScrollState()
    var headerBottom by remember { mutableIntStateOf(0) }
    var ready by remember { mutableStateOf(false) }
    var pull by remember { mutableFloatStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }
    var closing by remember { mutableStateOf(false) }
    val displacement by animateFloatAsState(
        targetValue = pull.coerceAtLeast(0f),
        animationSpec = if (dragging) snap() else spring(dampingRatio = 1f, stiffness = 620f),
        label = "park_sheet_pull",
    )
    val onThreshold by rememberUpdatedState(tick)
    val onDismiss by rememberUpdatedState(dismiss)
    // Attach inside the modal, where y=0 is always the top of the sheet.
    val dismissGesture = Modifier.pointerInput(scroll, closing) {
        var signaled = false
        if (closing) return@pointerInput
        detectParkPull(scroll, { headerBottom },
            onPull = { distance, armed ->
                dragging = true
                pull = distance
                ready = armed
                if (armed && !signaled) {
                    signaled = true
                    onThreshold()
                }
            },
            onRelease = { close ->
                dragging = false
                ready = false
                signaled = false
                if (close) {
                    closing = true
                    scope.launch {
                        sheet.hide()
                        if (!sheet.isVisible) onDismiss()
                    }
                } else {
                    pull = 0f
                }
            },
        )
    }
    ModalBottomSheet(
        onDismissRequest = dismiss, sheetState = sheet,
        modifier = Modifier.graphicsLayer { translationY = displacement },
        sheetGesturesEnabled = false, dragHandle = null,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
    ) {
        Column(Modifier.fillMaxWidth().heightIn(max = maxHeight + 48.dp)
            .then(dismissGesture)
            .windowInsetsPadding(WindowInsets.safeDrawing.union(WindowInsets.navigationBarsIgnoringVisibility)
                .only(WindowInsetsSides.Bottom))
            .testTag("${tag}_details")) {
            Column(Modifier.fillMaxWidth().onSizeChanged { headerBottom = it.height }) {
                Box(Modifier.fillMaxWidth().height(48.dp).testTag("${tag}_grip"),
                    contentAlignment = Alignment.Center) {
                    Surface(
                        modifier = Modifier.width(if (ready) 60.dp else 44.dp).height(5.dp),
                        color = if (ready) colors.primary else colors.onSurfaceVariant,
                        shape = RoundedCornerShape(4.dp),
                    ) {}
                }
                Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, bottom = 6.dp)
                    .testTag("${tag}_header"), verticalAlignment = Alignment.CenterVertically) {
                    if (star != null) IconButton(onClick = star, modifier = Modifier.size(48.dp).testTag("${tag}_favorite")) {
                        Icon(if (favorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                            if (favorite) "Retirer des favoris" else "Ajouter aux favoris",
                            tint = if (favorite) favoriteColor() else colors.onSurfaceVariant)
                    }
                    Text(title, Modifier.weight(1f).semantics { heading() }
                        .padding(start = if (star == null) 12.dp else 4.dp, end = 4.dp),
                        textAlign = if (star == null) TextAlign.Start else TextAlign.Center,
                        style = if (star == null) MaterialTheme.typography.titleLarge
                            else MaterialTheme.typography.headlineSmall)
                    IconButton(onClick = { tick(); dismiss() }, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Rounded.Close, if (star == null) "Fermer" else "Fermer la fiche")
                    }
                }
                if (star == null) HorizontalDivider(color = colors.outlineVariant)
            }
            Column(Modifier.fillMaxWidth().weight(1f, fill = expanded)
                .testTag("${tag}_scroll").verticalScroll(scroll)
                .padding(start = 20.dp, end = 20.dp, top = if (star == null) 12.dp else 0.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(if (star == null) 0.dp else 8.dp)) {
                content()
            }
            footer?.invoke()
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
