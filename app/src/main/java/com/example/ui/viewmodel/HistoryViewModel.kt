package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.data.local.ParkingRecordEntity
import com.example.data.repository.ParkingRepository
import com.example.domain.BlainvilleTimeRules
import com.example.domain.ParkingStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZonedDateTime

enum class HistoryDisplayMode {
    CALENDAR,
    LIST,
}

data class MonthlySummaryStats(
    val authorizedCount: Int = 0,
    val partialCount: Int = 0,
    val prohibitedCount: Int = 0,
)

data class HistoryUiState(
    val selectedMonth: YearMonth = YearMonth.from(BlainvilleTimeRules.nowBlainville().toLocalDate()),
    val selectedDate: LocalDate? = BlainvilleTimeRules.nowBlainville().toLocalDate(),
    val todayDate: LocalDate = BlainvilleTimeRules.nowBlainville().toLocalDate(),
    val upcomingRestrictionDate: LocalDate = BlainvilleTimeRules.resolveNightContext(
        BlainvilleTimeRules.nowBlainville(),
    ).targetRestrictionDate,
    val isViewingDefaultMonth: Boolean = true,
    val displayMode: HistoryDisplayMode = HistoryDisplayMode.CALENDAR,
    val monthRecordsByDate: Map<LocalDate, ParkingRecordEntity> = emptyMap(),
    val monthRecordsList: List<ParkingRecordEntity> = emptyList(),
    val allRecordsCount: Int = 0,
    val summary: MonthlySummaryStats = MonthlySummaryStats(),
    val isRefreshing: Boolean = false,
) {
    val selectedRecord: ParkingRecordEntity?
        get() = selectedDate?.let { monthRecordsByDate[it] }
}

private data class HistorySelectionState(
    val selectedMonth: YearMonth? = null,
    val selectedDate: LocalDate? = null,
    val hasManualSelection: Boolean = false,
)

class HistoryViewModel(
    private val repository: ParkingRepository,
    private val nowProvider: () -> ZonedDateTime = { BlainvilleTimeRules.nowBlainville() },
) : ViewModel() {

    private val selectionFlow = MutableStateFlow(HistorySelectionState())
    private val displayModeFlow = MutableStateFlow(HistoryDisplayMode.CALENDAR)
    private val isRefreshingFlow = MutableStateFlow(false)

    val uiState: StateFlow<HistoryUiState> = combine(
        repository.allHistoryFlow,
        selectionFlow,
        displayModeFlow,
        isRefreshingFlow,
    ) { allRecords, selection, mode, refreshing ->
        val now = nowProvider().withZoneSameInstant(BlainvilleTimeRules.BLAINVILLE_ZONE)
        val today = now.toLocalDate()
        val nightContext = BlainvilleTimeRules.resolveNightContext(now)
        val upcomingDate = nightContext.targetRestrictionDate

        // Single source of truth: only officially confirmed records are shown/counted;
        // future dates without confirmed status are never treated as authorized.
        val confirmedRecords = allRecords.filter { entity ->
            val date = runCatching { entity.toLocalDate() }.getOrNull()
            date != null && entity.toParkingStatus().isConfirmedOfficial
        }
        val confirmedDates = confirmedRecords.map { it.toLocalDate() }.toSet()

        val defaultDate = BlainvilleTimeRules.resolveDefaultHistoryDate(now, confirmedDates)
        val defaultMonth = YearMonth.from(defaultDate)

        val effectiveMonth = if (selection.hasManualSelection && selection.selectedMonth != null) {
            selection.selectedMonth
        } else {
            defaultMonth
        }
        val effectiveDate = if (selection.hasManualSelection) {
            selection.selectedDate
        } else {
            defaultDate
        }

        val start = effectiveMonth.atDay(1)
        val end = effectiveMonth.atEndOfMonth()
        val inMonth = confirmedRecords.filter { entity ->
            val date = entity.toLocalDate()
            !date.isBefore(start) && !date.isAfter(end)
        }.sortedByDescending { it.dateIso }

        val byDate = inMonth.associateBy { it.toLocalDate() }

        var auth = 0
        var partial = 0
        var prohibited = 0
        for (item in inMonth) {
            when (item.toParkingStatus()) {
                ParkingStatus.AUTHORIZED_EVEN,
                ParkingStatus.AUTHORIZED_ODD,
                -> auth++

                ParkingStatus.PARTIALLY_AUTHORIZED_EVEN,
                ParkingStatus.PARTIALLY_AUTHORIZED_ODD,
                -> partial++

                ParkingStatus.PROHIBITED -> prohibited++
                else -> Unit
            }
        }

        HistoryUiState(
            selectedMonth = effectiveMonth,
            selectedDate = effectiveDate,
            todayDate = today,
            upcomingRestrictionDate = upcomingDate,
            isViewingDefaultMonth = effectiveMonth == defaultMonth,
            displayMode = mode,
            monthRecordsByDate = byDate,
            monthRecordsList = inMonth,
            allRecordsCount = confirmedRecords.size,
            summary = MonthlySummaryStats(
                authorizedCount = auth,
                partialCount = partial,
                prohibitedCount = prohibited,
            ),
            isRefreshing = refreshing,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HistoryUiState(),
    )

    fun previousMonth() {
        val currentMonth = uiState.value.selectedMonth
        val nextMonth = currentMonth.minusMonths(1)
        selectionFlow.value = HistorySelectionState(
            selectedMonth = nextMonth,
            selectedDate = nextMonth.atDay(1),
            hasManualSelection = true,
        )
    }

    fun nextMonth() {
        val currentMonth = uiState.value.selectedMonth
        val nextMonth = currentMonth.plusMonths(1)
        selectionFlow.value = HistorySelectionState(
            selectedMonth = nextMonth,
            selectedDate = nextMonth.atDay(1),
            hasManualSelection = true,
        )
    }

    fun selectDate(date: LocalDate) {
        selectionFlow.value = HistorySelectionState(
            selectedMonth = YearMonth.from(date),
            selectedDate = date,
            hasManualSelection = true,
        )
    }

    fun jumpToToday() {
        selectionFlow.value = HistorySelectionState(hasManualSelection = false)
    }

    /**
     * Resets manual selection when the user navigates away from the History tab,
     * so re-opening History automatically focuses the currently relevant restriction night.
     */
    fun resetManualSelectionOnLeave() {
        selectionFlow.value = HistorySelectionState(hasManualSelection = false)
    }

    fun setDisplayMode(mode: HistoryDisplayMode) {
        displayModeFlow.value = mode
    }

    fun refreshHistory() {
        if (isRefreshingFlow.value) return
        viewModelScope.launch {
            isRefreshingFlow.value = true
            try {
                repository.refreshFromOfficialSource(source = "HISTORY", forceNetwork = true)
            } finally {
                isRefreshingFlow.value = false
            }
        }
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return HistoryViewModel(container.parkingRepository) as T
                }
            }
    }
}
