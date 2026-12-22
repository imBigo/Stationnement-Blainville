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

class HistoryViewModel(
    private val repository: ParkingRepository,
) : ViewModel() {

    private val selectedMonthFlow = MutableStateFlow(
        YearMonth.from(BlainvilleTimeRules.nowBlainville().toLocalDate()),
    )
    private val selectedDateFlow = MutableStateFlow<LocalDate?>(
        BlainvilleTimeRules.nowBlainville().toLocalDate(),
    )
    private val displayModeFlow = MutableStateFlow(HistoryDisplayMode.CALENDAR)
    private val isRefreshingFlow = MutableStateFlow(false)

    val uiState: StateFlow<HistoryUiState> = combine(
        repository.allHistoryFlow,
        selectedMonthFlow,
        selectedDateFlow,
        displayModeFlow,
        isRefreshingFlow,
    ) { allRecords, month, selectedDate, mode, refreshing ->
        val start = month.atDay(1)
        val end = month.atEndOfMonth()
        val inMonth = allRecords.filter { entity ->
            val date = runCatching { entity.toLocalDate() }.getOrNull()
            date != null && !date.isBefore(start) && !date.isAfter(end)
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
            selectedMonth = month,
            selectedDate = selectedDate,
            displayMode = mode,
            monthRecordsByDate = byDate,
            monthRecordsList = inMonth,
            allRecordsCount = allRecords.size,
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
        val nextMonth = selectedMonthFlow.value.minusMonths(1)
        selectedMonthFlow.value = nextMonth
        selectedDateFlow.value = nextMonth.atDay(1)
    }

    fun nextMonth() {
        val nextMonth = selectedMonthFlow.value.plusMonths(1)
        selectedMonthFlow.value = nextMonth
        selectedDateFlow.value = nextMonth.atDay(1)
    }

    fun selectDate(date: LocalDate) {
        selectedDateFlow.value = date
        val month = YearMonth.from(date)
        if (month != selectedMonthFlow.value) {
            selectedMonthFlow.value = month
        }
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
