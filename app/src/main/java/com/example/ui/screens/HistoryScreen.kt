package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.ParkingRecordEntity
import com.example.domain.BlainvilleTimeRules
import com.example.domain.ParkingStatus
import com.example.ui.components.statusBadgeShortText
import com.example.ui.components.statusIconFor
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.statusPaletteFor
import com.example.ui.viewmodel.HistoryDisplayMode
import com.example.ui.viewmodel.HistoryUiState
import java.time.LocalDate
import java.time.YearMonth

@Composable
fun HistoryScreen(
    uiState: HistoryUiState,
    onPreviousMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onSelectDate: (LocalDate) -> Unit,
    onDisplayModeChange: (HistoryDisplayMode) -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isDark = LocalIsDarkTheme.current

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 640.dp)
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Historique",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Text(
                            text = "Calendrier récapitulatif officiel enregistré",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(
                        onClick = onRefresh,
                        enabled = !uiState.isRefreshing,
                        modifier = Modifier.testTag("history_refresh_button"),
                    ) {
                        if (uiState.isRefreshing) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Actualiser l'historique",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }

            // View Mode Toggle (Calendar / List)
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    FilterChip(
                        selected = uiState.displayMode == HistoryDisplayMode.CALENDAR,
                        onClick = { onDisplayModeChange(HistoryDisplayMode.CALENDAR) },
                        label = { Text("Calendrier") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.CalendarMonth,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                        },
                        modifier = Modifier.testTag("history_mode_calendar"),
                    )
                    FilterChip(
                        selected = uiState.displayMode == HistoryDisplayMode.LIST,
                        onClick = { onDisplayModeChange(HistoryDisplayMode.LIST) },
                        label = { Text("Liste") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.List,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                        },
                        modifier = Modifier.testTag("history_mode_list"),
                    )
                }
            }

            // Month Selector
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 4.dp),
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
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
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
                }
            }

            // Monthly Summary Counts (Authorized / Partial / Prohibited)
            item {
                val authPalette = statusPaletteFor(ParkingStatus.AUTHORIZED_EVEN, isDark)
                val partialPalette = statusPaletteFor(ParkingStatus.PARTIALLY_AUTHORIZED_EVEN, isDark)
                val prohibitedPalette = statusPaletteFor(ParkingStatus.PROHIBITED, isDark)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    MonthStatPill(
                        modifier = Modifier.weight(1f),
                        count = uiState.summary.authorizedCount,
                        label = "Autorisées",
                        container = authPalette.container,
                        content = authPalette.onContainer,
                        accent = authPalette.accent,
                    )
                    MonthStatPill(
                        modifier = Modifier.weight(1f),
                        count = uiState.summary.partialCount,
                        label = "Partielles",
                        container = partialPalette.container,
                        content = partialPalette.onContainer,
                        accent = partialPalette.accent,
                    )
                    MonthStatPill(
                        modifier = Modifier.weight(1f),
                        count = uiState.summary.prohibitedCount,
                        label = "Interdites",
                        container = prohibitedPalette.container,
                        content = prohibitedPalette.onContainer,
                        accent = prohibitedPalette.accent,
                    )
                }
            }

            // Empty state when no records exist anywhere yet
            if (uiState.allRecordsCount == 0) {
                item {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.img_winter_street_art_1797954590077),
                                contentDescription = "Illustration rue hivernale",
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(120.dp)
                                    .clip(RoundedCornerShape(16.dp)),
                                contentScale = ContentScale.Crop,
                            )
                            Text(
                                text = "Aucun historique local enregistré",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = "Actualisez les données pour récupérer le calendrier récapitulatif officiel publié par la Ville de Blainville.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                            Button(onClick = onRefresh) {
                                Text("Actualiser maintenant")
                            }
                        }
                    }
                }
            } else if (uiState.displayMode == HistoryDisplayMode.CALENDAR) {
                // Monthly Calendar Grid
                item {
                    MonthlyCalendarCard(
                        yearMonth = uiState.selectedMonth,
                        recordsByDate = uiState.monthRecordsByDate,
                        selectedDate = uiState.selectedDate,
                        isDark = isDark,
                        onSelectDate = onSelectDate,
                    )
                }

                // Selected Day Detail Card
                item {
                    uiState.selectedDate?.let { date ->
                        SelectedDateDetailCard(
                            date = date,
                            record = uiState.selectedRecord,
                            isDark = isDark,
                        )
                    }
                }
            } else {
                // List View for Selected Month
                if (uiState.monthRecordsList.isEmpty()) {
                    item {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                        ) {
                            Text(
                                text = "Aucune donnée municipale enregistrée pour ${BlainvilleTimeRules.formatMonthYearFr(uiState.selectedMonth)}.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(20.dp),
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                } else {
                    items(uiState.monthRecordsList, key = { it.dateIso }) { record ->
                        HistoryRecordRowCard(
                            record = record,
                            isDark = isDark,
                            onClick = {
                                onSelectDate(record.toLocalDate())
                                onDisplayModeChange(HistoryDisplayMode.CALENDAR)
                            },
                        )
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun MonthStatPill(
    count: Int,
    label: String,
    container: Color,
    content: Color,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = container,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = accent,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = content,
            )
        }
    }
}

@Composable
private fun MonthlyCalendarCard(
    yearMonth: YearMonth,
    recordsByDate: Map<LocalDate, ParkingRecordEntity>,
    selectedDate: LocalDate?,
    isDark: Boolean,
    onSelectDate: (LocalDate) -> Unit,
) {
    val weekHeaders = listOf("L", "M", "M", "J", "V", "S", "D")
    val firstDay = yearMonth.atDay(1)
    val leadingBlanks = firstDay.dayOfWeek.value - 1 // Monday = 1 -> 0 blanks
    val totalDays = yearMonth.lengthOfMonth()
    val totalCells = ((leadingBlanks + totalDays + 6) / 7) * 7

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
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
                            val status = record?.toParkingStatus()
                            val palette = status?.let { statusPaletteFor(it, isDark) }

                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .height(48.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(
                                        when {
                                            isSelected -> MaterialTheme.colorScheme.primaryContainer
                                            palette != null -> palette.container.copy(alpha = 0.65f)
                                            else -> Color.Transparent
                                        },
                                    )
                                    .clickable { onSelectDate(date) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center,
                                ) {
                                    Text(
                                        text = dayNumber.toString(),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (isSelected || record != null) FontWeight.Bold else FontWeight.Normal,
                                        color = when {
                                            isSelected -> MaterialTheme.colorScheme.onPrimaryContainer
                                            palette != null -> palette.onContainer
                                            else -> MaterialTheme.colorScheme.onSurface
                                        },
                                    )
                                    if (palette != null && status != null) {
                                        Box(
                                            modifier = Modifier
                                                .padding(top = 2.dp)
                                                .size(7.dp)
                                                .clip(CircleShape)
                                                .background(palette.accent),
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
private fun SelectedDateDetailCard(
    date: LocalDate,
    record: ParkingRecordEntity?,
    isDark: Boolean,
) {
    val status = record?.toParkingStatus()
    val palette = status?.let { statusPaletteFor(it, isDark) }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("history_selected_date_card"),
        shape = RoundedCornerShape(22.dp),
        color = palette?.container ?: MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, palette?.border ?: MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = BlainvilleTimeRules.formatFullDateFr(date),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = palette?.onContainer ?: MaterialTheme.colorScheme.onSurface,
                )
                if (status != null && palette != null) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = palette.badgeContainer,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = statusIconFor(status),
                                contentDescription = null,
                                tint = palette.onBadge,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = statusBadgeShortText(status),
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.onBadge,
                            )
                        }
                    }
                }
            }

            if (record != null && status != null) {
                Text(
                    text = "Nuit ${BlainvilleTimeRules.formatNightRangeFr(date)} (minuit à 7 h)",
                    style = MaterialTheme.typography.bodySmall,
                    color = (palette?.onContainer ?: MaterialTheme.colorScheme.onSurfaceVariant).copy(alpha = 0.8f),
                )
                Text(
                    text = status.streetSideHeadline,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = palette?.onContainer ?: MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "Mention officielle : « ${record.rawStatusText} »",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette?.onContainer ?: MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "Enregistré le ${BlainvilleTimeRules.formatEpochDateTimeFr(record.updatedAtEpochMillis)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = (palette?.onContainer ?: MaterialTheme.colorScheme.onSurfaceVariant).copy(alpha = 0.72f),
                )
            } else {
                val inSeason = BlainvilleTimeRules.isRestrictionDateInWinterSeason(date)
                Text(
                    text = if (inSeason) {
                        "Aucune donnée municipale enregistrée pour cette nuit."
                    } else {
                        "Cette date se situe hors de la saison hivernale (15 novembre au 21 mars)."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun HistoryRecordRowCard(
    record: ParkingRecordEntity,
    isDark: Boolean,
    onClick: () -> Unit,
) {
    val date = record.toLocalDate()
    val status = record.toParkingStatus()
    val palette = statusPaletteFor(status, isDark)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, palette.border.copy(alpha = 0.7f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(palette.container),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = statusIconFor(status),
                    contentDescription = status.displayTitle,
                    tint = palette.accent,
                    modifier = Modifier.size(22.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = BlainvilleTimeRules.formatFullDateFr(date),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = status.streetSideHeadline,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.accent,
                )
                Text(
                    text = record.rawStatusText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(modifier = Modifier.width(4.dp))
            Surface(
                shape = RoundedCornerShape(50),
                color = palette.badgeContainer,
            ) {
                Text(
                    text = statusBadgeShortText(status),
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.onBadge,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
    }
}
