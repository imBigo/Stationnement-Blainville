package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.data.repository.ParkingRepository
import com.example.domain.BlainvilleTimeRules
import com.example.domain.ParkingStatus
import com.example.domain.ResolvedParkingState
import com.example.domain.UserPreferences
import com.example.notifications.NotificationDecision
import com.example.notifications.NotificationDecisionEngine
import com.example.notifications.ParkingNotificationManager
import com.example.worker.WorkScheduler
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class HomeUiState(
    val resolvedState: ResolvedParkingState? = null,
    val preferences: UserPreferences = UserPreferences(),
    val isRefreshing: Boolean = false,
    val statusBannerMessage: String? = null,
)

class HomeViewModel(
    private val repository: ParkingRepository,
    private val preferencesRepository: com.example.data.local.PreferencesRepository,
    private val workScheduler: WorkScheduler,
    private val notificationManager: ParkingNotificationManager,
) : ViewModel() {

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    private var didInitialCatchUpCheck = false

    init {
        viewModelScope.launch {
            repository.preferencesFlow.collect { prefs ->
                _uiState.update { it.copy(preferences = prefs) }
            }
        }
        viewModelScope.launch {
            repository.allHistoryFlow.collect {
                val resolved = repository.resolveCurrentState()
                _uiState.update { it.copy(resolvedState = resolved) }
            }
        }
        performInitialLoadAndCatchUp()
    }

    private fun performInitialLoadAndCatchUp() {
        viewModelScope.launch {
            val current = repository.resolveCurrentState()
            val prefs = repository.getPreferences()
            _uiState.update { it.copy(resolvedState = current, preferences = prefs) }

            if (!didInitialCatchUpCheck) {
                didInitialCatchUpCheck = true
                val now = BlainvilleTimeRules.nowBlainville()
                val needsCatchUp = BlainvilleTimeRules.shouldPerformCatchUpCheck(
                    now = now,
                    checkHour = prefs.dailyCheckHour,
                    checkMinute = prefs.dailyCheckMinute,
                    hasConfirmedStatusForTargetNight = current.status.isConfirmedOfficial,
                )
                val neverFetchedBefore = prefs.lastSuccessfulFetchEpochMillis == null
                if (needsCatchUp || neverFetchedBefore) {
                    refreshNow(source = if (needsCatchUp) "CATCH_UP" else "INITIAL")
                }
            }
        }
    }

    fun refreshNow(source: String = "MANUAL") {
        if (_uiState.value.isRefreshing) return
        viewModelScope.launch {
            _uiState.update { it.copy(isRefreshing = true, statusBannerMessage = null) }
            try {
                val outcome = repository.refreshFromOfficialSource(
                    source = source,
                    forceNetwork = true,
                )
                val resolved = outcome.resolvedState
                val banner = when {
                    !outcome.networkSucceeded -> outcome.errorMessage
                    outcome.confirmedForTargetNight -> null
                    outcome.errorMessage != null -> outcome.errorMessage
                    else -> null
                }

                if (source == "CATCH_UP" && outcome.confirmedForTargetNight && resolved.status.isConfirmedOfficial) {
                    workScheduler.cancelRetriesAndFallback()
                    val latestPrefs = repository.getPreferences()
                    val decision = NotificationDecisionEngine.evaluateStatusNotification(
                        targetDate = resolved.targetDate,
                        status = resolved.status,
                        preferences = latestPrefs,
                    )
                    if (decision == NotificationDecision.SEND_STATUS) {
                        val posted = notificationManager.showStatusNotification(
                            targetDate = resolved.targetDate,
                            status = resolved.status,
                        )
                        if (posted) {
                            preferencesRepository.recordNotificationSent(resolved.targetDate, resolved.status)
                            repository.log(
                                "INFO",
                                "CATCH_UP",
                                "Vérification de rattrapage réussie et notification envoyée pour ${resolved.targetDate} (${resolved.status.officialCodeLabel}).",
                            )
                        }
                    }
                }

                _uiState.update {
                    it.copy(
                        resolvedState = resolved,
                        isRefreshing = false,
                        statusBannerMessage = banner,
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isRefreshing = false,
                        statusBannerMessage = "Erreur lors de l'actualisation : ${e.message}",
                    )
                }
            }
        }
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return HomeViewModel(
                        repository = container.parkingRepository,
                        preferencesRepository = container.preferencesRepository,
                        workScheduler = container.workScheduler,
                        notificationManager = container.notificationManager,
                    ) as T
                }
            }
    }
}
