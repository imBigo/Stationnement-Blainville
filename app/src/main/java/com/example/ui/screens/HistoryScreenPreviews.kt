package com.example.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.example.data.local.ParkingRecordEntity
import com.example.domain.AppThemeMode
import com.example.domain.BlainvilleTimeRules
import com.example.domain.ParkingStatus
import com.example.ui.theme.StationnementBlainvilleTheme
import com.example.ui.viewmodel.HistoryDisplayMode
import com.example.ui.viewmodel.HistoryUiState
import com.example.ui.viewmodel.MonthlySummaryStats
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZonedDateTime

/**
 * Preview-only sample generator for visual validation of the History heatmap and list views.
 * Never referenced by production code.
 */
private fun previewMonthWith29AuthorizedAnd1Prohibited(): HistoryUiState {
    val month = YearMonth.of(2026, 12)
    val now = ZonedDateTime.of(2026, 12, 31, 9, 0, 0, 0, BlainvilleTimeRules.BLAINVILLE_ZONE)
    val records = (1..30).map { day ->
        val date = month.atDay(day)
        val status = when {
            day == 18 -> ParkingStatus.PROHIBITED
            day % 2 == 0 -> ParkingStatus.AUTHORIZED_EVEN
            else -> ParkingStatus.AUTHORIZED_ODD
        }
        ParkingRecordEntity(
            dateIso = date.toString(),
            status = status.name,
            rawStatusText = status.officialCodeLabel,
            rawDateText = BlainvilleTimeRules.formatFullDateFr(date),
            updatedAtEpochMillis = now.toInstant().toEpochMilli(),
        )
    }
    return HistoryUiState(
        selectedMonth = month,
        selectedDate = month.atDay(18), // Select the single prohibited night to verify red bg + blue border
        todayDate = month.atDay(31),
        upcomingRestrictionDate = LocalDate.of(2027, 1, 1),
        evaluatedNow = now,
        isViewingDefaultMonth = true,
        displayMode = HistoryDisplayMode.CALENDAR,
        monthRecordsByDate = records.associateBy { it.toLocalDate() },
        monthRecordsList = records.sortedByDescending { it.dateIso },
        allRecordsCount = records.size,
        summary = MonthlySummaryStats(authorizedCount = 29, partialCount = 0, prohibitedCount = 1),
    )
}

private fun previewMixedStatesMonth(mode: HistoryDisplayMode): HistoryUiState {
    val month = YearMonth.of(2026, 12)
    val now = ZonedDateTime.of(2026, 12, 23, 8, 13, 0, 0, BlainvilleTimeRules.BLAINVILLE_ZONE)
    val records = (1..23).map { day ->
        val date = month.atDay(day)
        val status = when (day) {
            10, 23 -> ParkingStatus.PROHIBITED
            14, 19 -> ParkingStatus.PARTIALLY_AUTHORIZED_EVEN
            else -> if (day % 2 == 0) ParkingStatus.AUTHORIZED_EVEN else ParkingStatus.AUTHORIZED_ODD
        }
        ParkingRecordEntity(
            dateIso = date.toString(),
            status = status.name,
            rawStatusText = status.officialCodeLabel,
            rawDateText = BlainvilleTimeRules.formatFullDateFr(date),
            updatedAtEpochMillis = now.toInstant().toEpochMilli(),
        )
    }
    return HistoryUiState(
        selectedMonth = month,
        selectedDate = month.atDay(23), // Ended prohibited night on Dec 23 at 08:13
        todayDate = month.atDay(23),
        upcomingRestrictionDate = month.atDay(24),
        evaluatedNow = now,
        isViewingDefaultMonth = true,
        displayMode = mode,
        monthRecordsByDate = records.associateBy { it.toLocalDate() },
        monthRecordsList = records.sortedByDescending { it.dateIso },
        allRecordsCount = records.size,
        summary = MonthlySummaryStats(authorizedCount = 19, partialCount = 2, prohibitedCount = 2),
    )
}

@Preview(name = "Heatmap 29 Auth / 1 Prohib (OLED Dark)", showBackground = true, widthDp = 411, heightDp = 891)
@Composable
private fun HistoryHeatmap29Auth1ProhibDarkPreview() {
    StationnementBlainvilleTheme(themeMode = AppThemeMode.DARK) {
        HistoryScreen(
            uiState = previewMonthWith29AuthorizedAnd1Prohibited(),
            onPreviousMonth = {},
            onNextMonth = {},
            onSelectDate = {},
            onDisplayModeChange = {},
            onRefresh = {},
        )
    }
}

@Preview(name = "Heatmap Mixed States (Light)", showBackground = true, widthDp = 411, heightDp = 891)
@Composable
private fun HistoryHeatmapMixedLightPreview() {
    StationnementBlainvilleTheme(themeMode = AppThemeMode.LIGHT) {
        HistoryScreen(
            uiState = previewMixedStatesMonth(HistoryDisplayMode.CALENDAR),
            onPreviousMonth = {},
            onNextMonth = {},
            onSelectDate = {},
            onDisplayModeChange = {},
            onRefresh = {},
        )
    }
}

@Preview(name = "List Status-Tinted Rows (OLED Dark)", showBackground = true, widthDp = 411, heightDp = 891)
@Composable
private fun HistoryListTintedDarkPreview() {
    StationnementBlainvilleTheme(themeMode = AppThemeMode.DARK) {
        HistoryScreen(
            uiState = previewMixedStatesMonth(HistoryDisplayMode.LIST),
            onPreviousMonth = {},
            onNextMonth = {},
            onSelectDate = {},
            onDisplayModeChange = {},
            onRefresh = {},
        )
    }
}
