package com.example.ui.screens

import androidx.annotation.PluralsRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.ParkingRecordEntity
import com.example.domain.BlainvilleTimeRules
import com.example.domain.ParkingStatus
import com.example.ui.components.statusCompactHistoryLabel
import com.example.ui.components.statusIconFor
import com.example.ui.components.statusSelectedDaySummary
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.historyHeatmapPaletteFor
import com.example.ui.theme.statusPaletteFor
import com.example.ui.viewmodel.HistoryDisplayMode
import com.example.ui.viewmodel.HistoryStatusFilter
import com.example.ui.viewmodel.HistoryUiState
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZonedDateTime

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    uiState: HistoryUiState,
    onPreviousMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onSelectDate: (LocalDate) -> Unit,
    onJumpToToday: () -> Unit = {},
    onLeaveScreen: () -> Unit = {},
    onDisplayModeChange: (HistoryDisplayMode) -> Unit,
    onToggleStatusFilter: (HistoryStatusFilter) -> Unit = {},
    onClearStatusFilters: () -> Unit = {},
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
) {
    val isDark = LocalIsDarkTheme.current
    val haptics = LocalHapticFeedback.current

    var detailSheetTarget by remember { mutableStateOf<Pair<LocalDate, ParkingRecordEntity?>?>(null) }

    DisposableEffect(Unit) {
        onDispose { onLeaveScreen() }
    }

    detailSheetTarget?.let { (date, record) ->
        HistoryDetailBottomSheet(
            date = date,
            record = record,
            evaluatedNow = uiState.evaluatedNow,
            isDark = isDark,
            onDismiss = { detailSheetTarget = null },
        )
    }

    PullToRefreshBox(
        isRefreshing = uiState.isRefreshing,
        onRefresh = {
            if (!uiState.isRefreshing) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onRefresh()
            }
        },
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp)
                    .padding(horizontal = 20.dp),
                contentPadding = PaddingValues(top = 12.dp, bottom = 52.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                stickyHeader {
                    Row(
                        modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (onBack != null) {
                            IconButton(onClick = onBack, modifier = Modifier.testTag("history_back")) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Retour au stationnement")
                            }
                        }
                        Text(
                            text = "Historique",
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground,
                        )

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            if (!uiState.isViewingDefaultMonth) {
                                IconButton(
                                    onClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onJumpToToday()
                                    },
                                    modifier = Modifier.testTag("history_today_button"),
                                ) {
                                    Icon(Icons.Rounded.Today, "Revenir à aujourd’hui",
                                        tint = MaterialTheme.colorScheme.primary)
                                }
                            }

                            IconButton(
                                onClick = {
                                    if (!uiState.isRefreshing) {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onRefresh()
                                    }
                                },
                                enabled = !uiState.isRefreshing,
                                modifier = Modifier.testTag("history_refresh_button"),
                            ) {
                                if (uiState.isRefreshing) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(20.dp),
                                        strokeWidth = 2.dp,
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = "Actualiser l'historique",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }

                // Segmented Control: Calendrier | Liste (persisted in DataStore)
                item {
                    SingleChoiceSegmentedButtonRow(
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        SegmentedButton(
                            selected = uiState.displayMode == HistoryDisplayMode.CALENDAR,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onDisplayModeChange(HistoryDisplayMode.CALENDAR)
                            },
                            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                            icon = {
                                Icon(
                                    imageVector = Icons.Rounded.CalendarMonth,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            },
                            modifier = Modifier.testTag("history_mode_calendar"),
                        ) {
                            Text("Calendrier")
                        }
                        SegmentedButton(
                            selected = uiState.displayMode == HistoryDisplayMode.LIST,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onDisplayModeChange(HistoryDisplayMode.LIST)
                            },
                            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                            icon = {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.List,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            },
                            modifier = Modifier.testTag("history_mode_list"),
                        ) {
                            Text("Liste")
                        }
                    }
                }

                // Compact Month Navigation & Clickable Monthly Statistics Filters
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            IconButton(
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onPreviousMonth()
                                },
                                modifier = Modifier.testTag("history_prev_month"),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                                    contentDescription = "Mois précédent",
                                )
                            }

                            Text(
                                text = BlainvilleTimeRules.formatMonthYearFr(uiState.selectedMonth),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.testTag("history_month_title"),
                            )

                            IconButton(
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onNextMonth()
                                },
                                modifier = Modifier.testTag("history_next_month"),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = "Mois suivant",
                                )
                            }
                        }

                        InteractiveMonthlyStatsBar(
                            authorized = uiState.summary.authorizedCount,
                            partial = uiState.summary.partialCount,
                            prohibited = uiState.summary.prohibitedCount,
                            activeFilters = uiState.activeFilters,
                            isDark = isDark,
                            onToggleFilter = { filter ->
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onToggleStatusFilter(filter)
                            },
                        )
                    }
                }

                // Empty State
                if (uiState.allRecordsCount == 0) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(24.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Text(
                                    text = "Aucun historique enregistré",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                FilledTonalButton(onClick = onRefresh) {
                                    Text("Actualiser")
                                }
                            }
                        }
                    }
                } else if (uiState.displayMode == HistoryDisplayMode.CALENDAR) {
                    // Modern Heatmap Monthly Calendar with horizontal swipe navigation
                    item {
                        HeatmapCalendarGrid(
                            yearMonth = uiState.selectedMonth,
                            recordsByDate = uiState.monthRecordsByDate,
                            selectedDate = uiState.selectedDate,
                            todayDate = uiState.todayDate,
                            activeFilters = uiState.activeFilters,
                            isDark = isDark,
                            onSelectDate = { date ->
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelectDate(date)
                            },
                            onSwipePreviousMonth = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onPreviousMonth()
                            },
                            onSwipeNextMonth = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onNextMonth()
                            },
                        )
                    }

                    // Selected Date Summary with unambiguous America/Toronto temporal status
                    item {
                        uiState.selectedDate?.let { date ->
                            SelectedDayCompactSummary(
                                date = date,
                                evaluatedNow = uiState.evaluatedNow,
                                record = uiState.selectedRecord,
                                isDark = isDark,
                                onClick = { detailSheetTarget = date to uiState.selectedRecord },
                            )
                        }
                    }
                } else {
                    // Status-Tinted Compact List View
                    val displayedList = uiState.filteredMonthRecordsList
                    if (uiState.monthRecordsList.isEmpty()) {
                        item {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(24.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                            ) {
                                Text(
                                    text = "Aucune donnée pour ce mois",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(24.dp),
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    } else if (displayedList.isEmpty()) {
                        item {
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("history_empty_filter_state"),
                                shape = RoundedCornerShape(24.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Text(
                                        text = "Aucune nuit ne correspond aux filtres sélectionnés",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center,
                                    )
                                    TextButton(
                                        onClick = onClearStatusFilters,
                                        modifier = Modifier.testTag("history_clear_filters_button"),
                                    ) {
                                        Text("Afficher tout le mois")
                                    }
                                }
                            }
                        }
                    } else {
                        item {
                            Surface(
                                shape = RoundedCornerShape(24.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    displayedList.forEachIndexed { index, record ->
                                        CompactHistoryRow(
                                            record = record,
                                            isDark = isDark,
                                            onClick = {
                                                val d = record.toLocalDate()
                                                onSelectDate(d)
                                                detailSheetTarget = d to record
                                            },
                                        )
                                        if (index < displayedList.lastIndex) {
                                            HorizontalDivider(
                                                modifier = Modifier.padding(start = 52.dp, end = 16.dp),
                                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Formats Canadian French plurals via Android R.plurals resources while guaranteeing fr-CA grammar
 * (0 and 1 are singular, >= 2 are plural) even if the device system locale is set to English.
 */
@Composable
fun frenchPluralString(@PluralsRes resId: Int, count: Int): String {
    val resources = LocalContext.current.resources
    val frenchQuantity = if (count <= 1) 1 else count
    return resources.getQuantityString(resId, frenchQuantity, count)
}

@Composable
private fun InteractiveMonthlyStatsBar(
    authorized: Int,
    partial: Int,
    prohibited: Int,
    activeFilters: Set<HistoryStatusFilter>,
    isDark: Boolean,
    onToggleFilter: (HistoryStatusFilter) -> Unit,
) {
    val authPalette = statusPaletteFor(ParkingStatus.AUTHORIZED_EVEN, isDark)
    val partialPalette = statusPaletteFor(ParkingStatus.PARTIALLY_AUTHORIZED_EVEN, isDark)
    val prohibPalette = statusPaletteFor(ParkingStatus.PROHIBITED, isDark)

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StatFilterChip(
            accentColor = authPalette.accent,
            activeContainerColor = authPalette.container,
            activeContentColor = authPalette.onContainer,
            text = frenchPluralString(R.plurals.history_stat_authorized, authorized),
            selected = HistoryStatusFilter.AUTHORIZED in activeFilters,
            onClick = { onToggleFilter(HistoryStatusFilter.AUTHORIZED) },
            testTag = "history_stat_authorized",
            modifier = Modifier.weight(1f),
        )
        StatFilterChip(
            accentColor = partialPalette.accent,
            activeContainerColor = partialPalette.container,
            activeContentColor = partialPalette.onContainer,
            text = frenchPluralString(R.plurals.history_stat_partial, partial),
            selected = HistoryStatusFilter.PARTIAL in activeFilters,
            onClick = { onToggleFilter(HistoryStatusFilter.PARTIAL) },
            testTag = "history_stat_partial",
            modifier = Modifier.weight(1f),
        )
        StatFilterChip(
            accentColor = prohibPalette.accent,
            activeContainerColor = prohibPalette.container,
            activeContentColor = prohibPalette.onContainer,
            text = frenchPluralString(R.plurals.history_stat_prohibited, prohibited),
            selected = HistoryStatusFilter.PROHIBITED in activeFilters,
            onClick = { onToggleFilter(HistoryStatusFilter.PROHIBITED) },
            testTag = "history_stat_prohibited",
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun StatFilterChip(
    accentColor: Color,
    activeContainerColor: Color,
    activeContentColor: Color,
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(14.dp)
    Surface(
        shape = shape,
        color = if (selected) activeContainerColor else MaterialTheme.colorScheme.surfaceContainer,
        border = if (selected) {
            BorderStroke(1.5.dp, accentColor)
        } else {
            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
        },
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(shape)
            .semantics(mergeDescendants = true) {
                this.selected = selected
                this.contentDescription = if (selected) "$text, filtre actif" else "$text, toucher pour filtrer"
            }
            .clickable(role = Role.Checkbox, onClick = onClick)
            .testTag(testTag),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
        ) {
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(14.dp),
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(accentColor),
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) activeContentColor else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun HeatmapCalendarGrid(
    yearMonth: YearMonth,
    recordsByDate: Map<LocalDate, ParkingRecordEntity>,
    selectedDate: LocalDate?,
    todayDate: LocalDate,
    activeFilters: Set<HistoryStatusFilter>,
    isDark: Boolean,
    onSelectDate: (LocalDate) -> Unit,
    onSwipePreviousMonth: () -> Unit,
    onSwipeNextMonth: () -> Unit,
) {
    val weekHeaders = listOf("L", "M", "M", "J", "V", "S", "D")
    val firstDay = yearMonth.atDay(1)
    val leadingBlanks = firstDay.dayOfWeek.value - 1
    val totalDays = yearMonth.lengthOfMonth()
    val totalCells = ((leadingBlanks + totalDays + 6) / 7) * 7
    val heatmap = historyHeatmapPaletteFor(isDark)

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .pointerInput(yearMonth) {
                var accumulatedDrag = 0f
                var swipedInCurrentGesture = false
                detectHorizontalDragGestures(
                    onDragStart = {
                        accumulatedDrag = 0f
                        swipedInCurrentGesture = false
                    },
                    onHorizontalDrag = { _, dragAmount ->
                        if (swipedInCurrentGesture) return@detectHorizontalDragGestures
                        accumulatedDrag += dragAmount
                        if (accumulatedDrag <= -96f) {
                            swipedInCurrentGesture = true
                            onSwipeNextMonth()
                        } else if (accumulatedDrag >= 96f) {
                            swipedInCurrentGesture = true
                            onSwipePreviousMonth()
                        }
                    },
                )
            }
            .testTag("history_calendar_grid"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                weekHeaders.forEach { day ->
                    Text(
                        text = day,
                        modifier = Modifier.weight(1f),
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(modifier = Modifier.height(2.dp))

            for (rowIndex in 0 until (totalCells / 7)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    for (colIndex in 0 until 7) {
                        val cellIndex = rowIndex * 7 + colIndex
                        val dayNumber = cellIndex - leadingBlanks + 1
                        if (dayNumber in 1..totalDays) {
                            val date = yearMonth.atDay(dayNumber)
                            val record = recordsByDate[date]
                            val isSelected = date == selectedDate
                            val isToday = date == todayDate
                            val status = record?.toParkingStatus()?.takeIf { it.isConfirmedOfficial }
                            val matchesFilter = activeFilters.isEmpty() ||
                                (status != null && activeFilters.any { it.matches(status) })

                            val cellBg = when {
                                status == null -> Color.Transparent
                                status.isProhibited -> heatmap.prohibitedBg
                                status.isPartiallyAuthorized -> heatmap.partialBg
                                status.isAuthorized -> heatmap.authorizedBg
                                else -> Color.Transparent
                            }

                            val dayNumberColor = when {
                                status == null -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
                                status.isProhibited -> heatmap.prohibitedText
                                status.isPartiallyAuthorized -> heatmap.partialText
                                status.isAuthorized -> heatmap.authorizedText
                                else -> MaterialTheme.colorScheme.onSurface
                            }

                            val dayNumberWeight = when {
                                status?.isProhibited == true -> FontWeight.Bold
                                status?.isPartiallyAuthorized == true || isSelected || isToday -> FontWeight.SemiBold
                                status?.isAuthorized == true -> FontWeight.Medium
                                else -> FontWeight.Normal
                            }

                            // Preserve underlying status color for BOTH today and selected dates!
                            val cellShape = RoundedCornerShape(12.dp)
                            val cellBorder = when {
                                isSelected -> BorderStroke(
                                    width = 2.dp,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                isToday -> BorderStroke(
                                    width = 1.25.dp,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f),
                                )
                                else -> null
                            }

                            val semanticStatusLabel = when {
                                status == null -> "non publié"
                                status.isProhibited -> "interdit"
                                status.isPartiallyAuthorized -> "autorisé partiellement"
                                status.isAuthorized -> "autorisé"
                                else -> "non publié"
                            }
                            val semanticDesc = buildString {
                                append(BlainvilleTimeRules.formatFullDateFr(date))
                                append(", ")
                                append(semanticStatusLabel)
                                if (isToday) append(", aujourd'hui")
                                if (isSelected) append(", sélectionné")
                            }

                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .height(48.dp)
                                    .alpha(if (matchesFilter) 1f else 0.24f)
                                    .clip(cellShape)
                                    .background(cellBg)
                                    .then(
                                        if (cellBorder != null) {
                                            Modifier.border(cellBorder, cellShape)
                                        } else {
                                            Modifier
                                        },
                                    )
                                    .semantics(mergeDescendants = true) {
                                        contentDescription = semanticDesc
                                        selected = isSelected
                                    }
                                    .clickable { onSelectDate(date) }
                                    .testTag("calendar_day_$date"),
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
                                ) {
                                    Text(
                                        text = dayNumber.toString(),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = dayNumberWeight,
                                        color = dayNumberColor,
                                    )
                                    when {
                                        status?.isProhibited == true -> {
                                            Icon(
                                                imageVector = Icons.Rounded.Block,
                                                contentDescription = null,
                                                tint = heatmap.prohibitedIcon,
                                                modifier = Modifier.size(12.dp),
                                            )
                                        }

                                        status?.isPartiallyAuthorized == true -> {
                                            Icon(
                                                imageVector = Icons.Rounded.WarningAmber,
                                                contentDescription = null,
                                                tint = heatmap.partialIcon,
                                                modifier = Modifier.size(12.dp),
                                            )
                                        }

                                        status?.isAuthorized == true -> {
                                            Box(
                                                modifier = Modifier
                                                    .padding(vertical = 3.dp)
                                                    .size(5.dp)
                                                    .clip(CircleShape)
                                                    .background(heatmap.authorizedIndicator),
                                            )
                                        }

                                        else -> {
                                            Spacer(modifier = Modifier.height(12.dp))
                                        }
                                    }
                                }
                            }
                        } else {
                            Spacer(modifier = Modifier.weight(1f).height(48.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SelectedDayCompactSummary(
    date: LocalDate,
    evaluatedNow: ZonedDateTime,
    record: ParkingRecordEntity?,
    isDark: Boolean,
    onClick: () -> Unit,
) {
    val status = record?.toParkingStatus()?.takeIf { it.isConfirmedOfficial }
    val palette = status?.let { statusPaletteFor(it, isDark) }
    val temporalState = BlainvilleTimeRules.resolveRestrictionTemporalState(date, evaluatedNow)
    val temporalDetail = BlainvilleTimeRules.formatRestrictionTemporalDetailFr(
        restrictionDate = date,
        status = status,
        now = evaluatedNow,
    )

    val nightHeadline = "Nuit ${BlainvilleTimeRules.formatNightRangeFr(date)}"

    val secondaryLine = when (temporalState) {
        BlainvilleTimeRules.RestrictionTemporalState.ENDED -> temporalDetail
        BlainvilleTimeRules.RestrictionTemporalState.ACTIVE_NOW -> {
            if (status != null) {
                "${statusSelectedDaySummary(status)} · $temporalDetail"
            } else {
                temporalDetail
            }
        }
        BlainvilleTimeRules.RestrictionTemporalState.UPCOMING_TONIGHT -> {
            if (status != null) {
                "${statusSelectedDaySummary(status)} · $temporalDetail"
            } else {
                temporalDetail
            }
        }
        BlainvilleTimeRules.RestrictionTemporalState.FUTURE_UNSCHEDULED -> {
            if (status != null) {
                "${statusSelectedDaySummary(status)} · $temporalDetail"
            } else {
                temporalDetail
            }
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onClick)
            .testTag("history_selected_date_card"),
        shape = RoundedCornerShape(22.dp),
        color = palette?.container ?: MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (status != null && palette != null) {
                Icon(
                    imageVector = statusIconFor(status),
                    contentDescription = null,
                    tint = palette.accent,
                    modifier = Modifier.size(24.dp),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = nightHeadline,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = palette?.onContainer ?: MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = secondaryLine,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (status?.isProhibited == true) FontWeight.Medium else FontWeight.Normal,
                    color = (palette?.onContainer ?: MaterialTheme.colorScheme.onSurfaceVariant)
                        .copy(alpha = 0.88f),
                )
            }

            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = "Voir les détails",
                tint = (palette?.onContainer ?: MaterialTheme.colorScheme.onSurfaceVariant)
                    .copy(alpha = 0.65f),
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
private fun CompactHistoryRow(
    record: ParkingRecordEntity,
    isDark: Boolean,
    onClick: () -> Unit,
) {
    val date = record.toLocalDate()
    val status = record.toParkingStatus()
    val palette = statusPaletteFor(status, isDark)
    val heatmap = historyHeatmapPaletteFor(isDark)

    val rowBackground = when {
        status.isProhibited -> heatmap.listProhibitedBg
        status.isPartiallyAuthorized -> heatmap.listPartialBg
        else -> Color.Transparent
    }
    val leadingAccentColor = when {
        status.isProhibited -> heatmap.prohibitedIcon
        status.isPartiallyAuthorized -> heatmap.partialIcon
        else -> Color.Transparent
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .minimumInteractiveComponentSize()
            .background(rowBackground)
            .clickable(onClick = onClick)
            .testTag("history_row_${record.dateIso}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Subtle leading status accent bar for prohibited and partially authorized nights
        if (status.isProhibited || status.isPartiallyAuthorized) {
            Box(
                modifier = Modifier
                    .width(3.5.dp)
                    .fillMaxHeight()
                    .background(leadingAccentColor),
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = if (status.isProhibited || status.isPartiallyAuthorized) 12.5.dp else 16.dp,
                    end = 16.dp,
                    top = 12.dp,
                    bottom = 12.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = statusIconFor(status),
                contentDescription = status.displayTitle,
                tint = when {
                    status.isProhibited -> heatmap.prohibitedIcon
                    status.isPartiallyAuthorized -> heatmap.partialIcon
                    else -> palette.accent
                },
                modifier = Modifier.size(22.dp),
            )

            Text(
                text = BlainvilleTimeRules.formatDayMonthFr(date),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = when {
                    status.isProhibited -> FontWeight.Bold
                    status.isPartiallyAuthorized -> FontWeight.SemiBold
                    else -> FontWeight.Normal
                },
                color = when {
                    status.isProhibited -> heatmap.prohibitedText
                    status.isPartiallyAuthorized -> heatmap.partialText
                    else -> MaterialTheme.colorScheme.onSurface
                },
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            Text(
                text = statusCompactHistoryLabel(status),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = when {
                    status.isProhibited -> FontWeight.Bold
                    status.isPartiallyAuthorized -> FontWeight.SemiBold
                    else -> FontWeight.Normal
                },
                color = when {
                    status.isProhibited -> heatmap.prohibitedIcon
                    status.isPartiallyAuthorized -> heatmap.partialIcon
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HistoryDetailBottomSheet(
    date: LocalDate,
    record: ParkingRecordEntity?,
    evaluatedNow: ZonedDateTime,
    isDark: Boolean,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val status = record?.toParkingStatus()?.takeIf { it.isConfirmedOfficial }
    val palette = status?.let { statusPaletteFor(it, isDark) }
    val temporalDetail = BlainvilleTimeRules.formatRestrictionTemporalDetailFr(
        restrictionDate = date,
        status = status,
        now = evaluatedNow,
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = "Nuit ${BlainvilleTimeRules.formatNightRangeFr(date, includeYear = true)}",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )

            Text(
                text = temporalDetail,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (record != null && status != null && palette != null) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = palette.container,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            imageVector = statusIconFor(status),
                            contentDescription = null,
                            tint = palette.accent,
                            modifier = Modifier.size(26.dp),
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = statusSelectedDaySummary(status),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.onContainer,
                            )
                            Text(
                                text = "« ${record.rawStatusText} »",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.onContainer.copy(alpha = 0.85f),
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Date municipale : ${record.rawDateText.ifBlank { BlainvilleTimeRules.formatFullDateFr(date) }} (minuit à 7\u00A0h)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "Enregistré le ${BlainvilleTimeRules.formatEpochDateTimeFr(record.updatedAtEpochMillis)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                Text(
                    text = "Date municipale : ${BlainvilleTimeRules.formatFullDateFr(date)} (minuit à 7\u00A0h)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "Aucun statut officiel enregistré pour cette date.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
