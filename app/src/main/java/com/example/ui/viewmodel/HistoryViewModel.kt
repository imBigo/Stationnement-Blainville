package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.data.local.ParkingRecordEntity
import com.example.data.local.PreferencesRepository
import com.example.data.repository.ParkingRepository
import com.example.domain.BlainvilleTimeRules
import com.example.domain.ParkingStatus
import com.example.notifications.ConfirmedStatusDelivery
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZonedDateTime

enum class HistoryDisplayMode {
    CALENDAR,
    LIST;

    companion object {
        fun fromNameOrDefault(name: String?): HistoryDisplayMode =
            if (name == LIST.name) LIST else CALENDAR
    }
}

enum class HistoryStatusFilter {
    AUTHORIZED,
    PARTIAL,
    PROHIBITED;

    fun matches(status: ParkingStatus): Boolean = when (this) {
        AUTHORIZED -> status.isAuthorized
        PARTIAL -> status.isPartiallyAuthorized
        PROHIBITED -> status.isProhibited
    }
}

data class MonthlySummaryStats(
    val authorizedCount: Int = 0,
    val partialCount: Int = 0,
    val prohibitedCount: Int = 0,
)

data class PastNight(val date: LocalDate, val status: ParkingStatus?)

// Consecutive, completed nights only, including at a month or year boundary.
// A missing municipal record must never be displayed as a permission to park.
internal fun recentNights(records: List<ParkingRecordEntity>, target: LocalDate): List<PastNight> {
    val first = target.minusDays(7)
    val past = records.filter { it.toParkingStatus().isConfirmedOfficial && it.toLocalDate() in first..<target }
        .associate { it.toLocalDate() to it.toParkingStatus() }
    if (past.isEmpty()) return emptyList()
    return List(7) { index ->
        val date = first.plusDays(index.toLong())
        PastNight(date, past[date])
    }
}

data class HistoryUiState(
    val selectedMonth: YearMonth = YearMonth.from(BlainvilleTimeRules.nowBlainville().toLocalDate()),
    val selectedDate: LocalDate? = BlainvilleTimeRules.nowBlainville().toLocalDate(),
    val todayDate: LocalDate = BlainvilleTimeRules.nowBlainville().toLocalDate(),
    val upcomingRestrictionDate: LocalDate = BlainvilleTimeRules.resolveNightContext(
        BlainvilleTimeRules.nowBlainville(),
    ).targetRestrictionDate,
    val evaluatedNow: ZonedDateTime = BlainvilleTimeRules.nowBlainville(),
    val isViewingDefaultMonth: Boolean = true,
    val displayMode: HistoryDisplayMode = HistoryDisplayMode.CALENDAR,
    val activeFilters: Set<HistoryStatusFilter> = emptySet(),
    val recentNights: List<PastNight> = emptyList(),
    val monthRecordsByDate: Map<LocalDate, ParkingRecordEntity> = emptyMap(),
    val monthRecordsList: List<ParkingRecordEntity> = emptyList(),
    val allRecordsCount: Int = 0,
    val summary: MonthlySummaryStats = MonthlySummaryStats(),
    val isRefreshing: Boolean = false,
) {
    val selectedRecord: ParkingRecordEntity?
        get() = selectedDate?.let { monthRecordsByDate[it] }

    val filteredMonthRecordsList: List<ParkingRecordEntity>
        get() = if (activeFilters.isEmpty()) {
            monthRecordsList
        } else {
            monthRecordsList.filter { record ->
                val status = record.toParkingStatus()
                activeFilters.any { it.matches(status) }
            }
        }

    fun matchesActiveFilters(status: ParkingStatus?): Boolean {
        if (activeFilters.isEmpty()) return true
        if (status == null || !status.isConfirmedOfficial) return false
        return activeFilters.any { it.matches(status) }
    }
}

private data class HistorySelectionState(
    val selectedMonth: YearMonth? = null,
    val selectedDate: LocalDate? = null,
    val hasManualSelection: Boolean = false,
)

class HistoryViewModel(
    private val repository: ParkingRepository,
    private val statusDelivery: ConfirmedStatusDelivery,
    private val preferencesRepository: PreferencesRepository? = null,
    private val nowProvider: () -> ZonedDateTime = { BlainvilleTimeRules.nowBlainville() },
) : ViewModel() {

    private val selectionFlow = MutableStateFlow(HistorySelectionState())
    private val displayModeFlow = MutableStateFlow(HistoryDisplayMode.CALENDAR)
    private val activeFiltersFlow = MutableStateFlow<Set<HistoryStatusFilter>>(emptySet())
    private val isRefreshingFlow = MutableStateFlow(false)

    init {
        viewModelScope.launch {
            repository.preferencesFlow
                .map { HistoryDisplayMode.fromNameOrDefault(it.historyDisplayMode) }
                .distinctUntilChanged()
                .collect { persistedMode ->
                    displayModeFlow.value = persistedMode
                }
        }
    }

    val uiState: StateFlow<HistoryUiState> = combine(
        repository.allHistoryFlow,
        selectionFlow,
        displayModeFlow,
        activeFiltersFlow,
        isRefreshingFlow,
    ) { allRecords, selection, mode, filters, refreshing ->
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
            evaluatedNow = now,
            isViewingDefaultMonth = effectiveMonth == defaultMonth,
            displayMode = mode,
            activeFilters = filters,
            recentNights = recentNights(confirmedRecords, upcomingDate),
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
        viewModelScope.launch {
            preferencesRepository?.setHistoryDisplayMode(mode.name)
        }
    }

    fun toggleStatusFilter(filter: HistoryStatusFilter) {
        val current = activeFiltersFlow.value
        activeFiltersFlow.value = if (filter in current) {
            current - filter
        } else {
            current + filter
        }
    }

    fun clearStatusFilters() {
        activeFiltersFlow.value = emptySet()
    }

    fun refreshHistory() {
        if (isRefreshingFlow.value) return
        viewModelScope.launch {
            isRefreshingFlow.value = true
            try {
                val outcome = repository.refreshFromOfficialSource(source = "HISTORY", forceNetwork = true)
                statusDelivery.deliverIfConfirmed(outcome)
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
                    return HistoryViewModel(
                        repository = container.parkingRepository,
                        statusDelivery = container.confirmedStatusDelivery,
                        preferencesRepository = container.preferencesRepository,
                    ) as T
                }
            }
    }
}
