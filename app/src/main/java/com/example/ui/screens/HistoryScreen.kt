package com.example.ui.screens

import androidx.annotation.PluralsRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Refresh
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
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
import com.example.ui.theme.statusPaletteFor
import com.example.ui.viewmodel.HistoryDisplayMode
import com.example.ui.viewmodel.HistoryUiState
import java.time.LocalDate
import java.time.YearMonth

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
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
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
                contentPadding = PaddingValues(top = 12.dp, bottom = 36.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Minimal Header
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Historique",
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground,
                        )

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            if (!uiState.isViewingDefaultMonth) {
                                TextButton(
                                    onClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onJumpToToday()
                                    },
                                    modifier = Modifier.testTag("history_today_button"),
                                ) {
                                    Text(
                                        text = "Aujourd'hui",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                    )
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

                // Segmented Control: Calendrier | Liste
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

                // Compact Month Navigation & French Plural Monthly Stats
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            IconButton(
                                onClick = onPreviousMonth,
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
                                onClick = onNextMonth,
                                modifier = Modifier.testTag("history_next_month"),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = "Mois suivant",
                                )
                            }
                        }

                        CompactMonthlyStatsBar(
                            authorized = uiState.summary.authorizedCount,
                            partial = uiState.summary.partialCount,
                            prohibited = uiState.summary.prohibitedCount,
                            isDark = isDark,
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
                    // Clean Tonal Monthly Calendar differentiating Today, Selected, and Upcoming night
                    item {
                        MinimalCalendarGrid(
                            yearMonth = uiState.selectedMonth,
                            recordsByDate = uiState.monthRecordsByDate,
                            selectedDate = uiState.selectedDate,
                            todayDate = uiState.todayDate,
                            upcomingRestrictionDate = uiState.upcomingRestrictionDate,
                            isDark = isDark,
                            onSelectDate = { date ->
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelectDate(date)
                            },
                        )
                    }

                    // Simplified Selected Date Row (tap to open full details sheet)
                    item {
                        uiState.selectedDate?.let { date ->
                            SelectedDayCompactSummary(
                                date = date,
                                todayDate = uiState.todayDate,
                                upcomingRestrictionDate = uiState.upcomingRestrictionDate,
                                record = uiState.selectedRecord,
                                isDark = isDark,
                                onClick = { detailSheetTarget = date to uiState.selectedRecord },
                            )
                        }
                    }
                } else {
                    // Compact List View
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
                    } else {
                        item {
                            Surface(
                                shape = RoundedCornerShape(24.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    uiState.monthRecordsList.forEachIndexed { index, record ->
                                        CompactHistoryRow(
                                            record = record,
                                            isDark = isDark,
                                            onClick = {
                                                val d = record.toLocalDate()
                                                onSelectDate(d)
                                                detailSheetTarget = d to record
                                            },
                                        )
                                        if (index < uiState.monthRecordsList.lastIndex) {
                                            HorizontalDivider(
                                                modifier = Modifier.padding(start = 52.dp, end = 16.dp),
                                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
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
private fun CompactMonthlyStatsBar(
    authorized: Int,
    partial: Int,
    prohibited: Int,
    isDark: Boolean,
) {
    val authColor = statusPaletteFor(ParkingStatus.AUTHORIZED_EVEN, isDark).accent
    val partialColor = statusPaletteFor(ParkingStatus.PARTIALLY_AUTHORIZED_EVEN, isDark).accent
    val prohibColor = statusPaletteFor(ParkingStatus.PROHIBITED, isDark).accent

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StatInlineChip(
                dotColor = authColor,
                text = frenchPluralString(R.plurals.history_stat_authorized, authorized),
                testTag = "history_stat_authorized",
            )
            StatInlineChip(
                dotColor = partialColor,
                text = frenchPluralString(R.plurals.history_stat_partial, partial),
                testTag = "history_stat_partial",
            )
            StatInlineChip(
                dotColor = prohibColor,
                text = frenchPluralString(R.plurals.history_stat_prohibited, prohibited),
                testTag = "history_stat_prohibited",
            )
        }
    }
}

@Composable
private fun StatInlineChip(
    dotColor: Color,
    text: String,
    testTag: String,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.testTag(testTag),
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(dotColor),
        )
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun MinimalCalendarGrid(
    yearMonth: YearMonth,
    recordsByDate: Map<LocalDate, ParkingRecordEntity>,
    selectedDate: LocalDate?,
    todayDate: LocalDate,
    upcomingRestrictionDate: LocalDate,
    isDark: Boolean,
    onSelectDate: (LocalDate) -> Unit,
) {
    val weekHeaders = listOf("L", "M", "M", "J", "V", "S", "D")
    val firstDay = yearMonth.atDay(1)
    val leadingBlanks = firstDay.dayOfWeek.value - 1
    val totalDays = yearMonth.lengthOfMonth()
    val totalCells = ((leadingBlanks + totalDays + 6) / 7) * 7

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth()) {
                weekHeaders.forEach { day ->
                    Text(
                        text = day,
                        modifier = Modifier.weight(1f),
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(modifier = Modifier.height(2.dp))

            for (rowIndex in 0 until (totalCells / 7)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    for (colIndex in 0 until 7) {
                        val cellIndex = rowIndex * 7 + colIndex
                        val dayNumber = cellIndex - leadingBlanks + 1
                        if (dayNumber in 1..totalDays) {
                            val date = yearMonth.atDay(dayNumber)
                            val record = recordsByDate[date]
                            val isSelected = date == selectedDate
                            val isToday = date == todayDate
                            val isUpcomingNight = date == upcomingRestrictionDate && date != todayDate
                            val status = record?.toParkingStatus()?.takeIf { it.isConfirmedOfficial }
                            val dotColor = status?.let { statusPaletteFor(it, isDark).accent }

                            val cellShape = RoundedCornerShape(14.dp)
                            val cellBorder = when {
                                isToday -> BorderStroke(
                                    width = 1.5.dp,
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
                                    },
                                )
                                isUpcomingNight && !isSelected -> BorderStroke(
                                    width = 1.dp,
                                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f),
                                )
                                else -> null
                            }

                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .height(48.dp)
                                    .clip(cellShape)
                                    .background(
                                        when {
                                            isSelected -> MaterialTheme.colorScheme.primaryContainer
                                            isUpcomingNight -> MaterialTheme.colorScheme.surfaceContainerHigh
                                            else -> Color.Transparent
                                        },
                                    )
                                    .then(
                                        if (cellBorder != null) {
                                            Modifier.border(cellBorder, cellShape)
                                        } else {
                                            Modifier
                                        },
                                    )
                                    .clickable { onSelectDate(date) }
                                    .testTag("calendar_day_$date"),
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center,
                                ) {
                                    Text(
                                        text = dayNumber.toString(),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (isSelected || isToday || record != null) {
                                            FontWeight.SemiBold
                                        } else {
                                            FontWeight.Normal
                                        },
                                        color = when {
                                            isSelected -> MaterialTheme.colorScheme.onPrimaryContainer
                                            isToday -> MaterialTheme.colorScheme.primary
                                            else -> MaterialTheme.colorScheme.onSurface
                                        },
                                    )
                                    if (dotColor != null) {
                                        Box(
                                            modifier = Modifier
                                                .padding(top = 3.dp)
                                                .size(6.dp)
                                                .clip(CircleShape)
                                                .background(dotColor),
                                        )
                                    } else {
                                        Spacer(modifier = Modifier.height(9.dp))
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
    todayDate: LocalDate,
    upcomingRestrictionDate: LocalDate,
    record: ParkingRecordEntity?,
    isDark: Boolean,
    onClick: () -> Unit,
) {
    val status = record?.toParkingStatus()?.takeIf { it.isConfirmedOfficial }
    val palette = status?.let { statusPaletteFor(it, isDark) }
    val contextSuffix = when {
        date == upcomingRestrictionDate && date != todayDate -> " · Prochaine nuit"
        date == todayDate -> " · Aujourd'hui"
        else -> ""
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
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "${BlainvilleTimeRules.formatFullDateFr(date)}$contextSuffix",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = palette?.onContainer ?: MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = if (status != null) {
                        statusSelectedDaySummary(status)
                    } else if (date.isAfter(todayDate)) {
                        "Non confirmé"
                    } else {
                        "Aucune donnée enregistrée"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = (palette?.onContainer ?: MaterialTheme.colorScheme.onSurfaceVariant)
                        .copy(alpha = 0.85f),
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

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 13.dp)
            .testTag("history_row_${record.dateIso}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = statusIconFor(status),
            contentDescription = status.displayTitle,
            tint = palette.accent,
            modifier = Modifier.size(22.dp),
        )

        Text(
            text = BlainvilleTimeRules.formatDayMonthFr(date),
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )

        Text(
            text = statusCompactHistoryLabel(status),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = if (status.isProhibited || status.isPartiallyAuthorized) {
                palette.accent
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HistoryDetailBottomSheet(
    date: LocalDate,
    record: ParkingRecordEntity?,
    isDark: Boolean,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val status = record?.toParkingStatus()?.takeIf { it.isConfirmedOfficial }
    val palette = status?.let { statusPaletteFor(it, isDark) }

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
                text = BlainvilleTimeRules.formatFullDateFr(date),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )

            Text(
                text = "Nuit ${BlainvilleTimeRules.formatNightRangeFr(date)} · Minuit à 7\u00A0h",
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

                Text(
                    text = "Enregistré le ${BlainvilleTimeRules.formatEpochDateTimeFr(record.updatedAtEpochMillis)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Text(
                    text = "Aucun statut officiel enregistré pour cette date.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
