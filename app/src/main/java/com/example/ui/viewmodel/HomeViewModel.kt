package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.data.repository.ParkingRepository
import com.example.domain.BlainvilleTimeRules
import com.example.domain.ResolvedParkingState
import com.example.domain.UserPreferences
import com.example.notifications.ConfirmedStatusDelivery
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class HomeUiState(
    val resolvedState: ResolvedParkingState? = null,
    val preferences: UserPreferences = UserPreferences(),
    val isRefreshing: Boolean = false,
    val lastRefreshFailed: Boolean = false,
    val lastRefreshWasOffline: Boolean = false,
    val statusBannerMessage: String? = null,
    val manualRefreshCompletionCounter: Int = 0,
)

class HomeViewModel(
    private val repository: ParkingRepository,
    private val statusDelivery: ConfirmedStatusDelivery,
) : ViewModel() {

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    private var didInitialCatchUpCheck = false
    private var activeRefreshJob: Job? = null

    init {
        viewModelScope.launch {
            repository.preferencesFlow.collect { prefs ->
                _uiState.update { it.copy(preferences = prefs) }
            }
        }
        viewModelScope.launch {
            repository.allHistoryFlow.collect {
                val resolved = repository.resolveCurrentState()
                _uiState.update { current ->
                    current.copy(
                        resolvedState = resolved.copy(
                            isConnectionFailure = current.lastRefreshWasOffline && !resolved.status.isConfirmedOfficial,
                        ),
                    )
                }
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
                // Upgrade recovery: a successful manual refresh in an older version could
                // have cached tonight's status and sent Bark while leaving Android pending.
                if (current.status.isConfirmedOfficial && prefs.lastBackgroundErrorMessage != null) {
                    statusDelivery.deliver(current.targetDate, current.status)
                }
                val neverFetchedBefore = prefs.lastSuccessfulFetchEpochMillis == null
                if (needsCatchUp || neverFetchedBefore) {
                    refreshNow(source = if (needsCatchUp) "CATCH_UP" else "INITIAL")
                }
            }
        }
    }

    fun refreshNow(source: String = "MANUAL") {
        // Prevent multiple simultaneous refresh requests
        if (_uiState.value.isRefreshing || activeRefreshJob?.isActive == true) return
        activeRefreshJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isRefreshing = true,
                    statusBannerMessage = null,
                )
            }
            try {
                val now = BlainvilleTimeRules.nowBlainville()
                val outcome = repository.refreshFromOfficialSource(
                    source = source,
                    forceNetwork = true,
                    now = now,
                )
                val resolved = outcome.resolvedState
                val refreshFailed = !outcome.networkSucceeded
                val banner = when {
                    !outcome.networkSucceeded -> {
                        if (resolved.isConnectionFailure) {
                            "Connexion indisponible"
                        } else {
                            "Actualisation impossible"
                        }
                    }
                    else -> null
                }

                if (outcome.confirmedForTargetNight && resolved.status.isConfirmedOfficial) {
                    statusDelivery.deliver(resolved.targetDate, resolved.status)
                }

                _uiState.update {
                    it.copy(
                        resolvedState = resolved,
                        isRefreshing = false,
                        lastRefreshFailed = refreshFailed,
                        lastRefreshWasOffline = refreshFailed && resolved.isConnectionFailure,
                        statusBannerMessage = banner,
                        manualRefreshCompletionCounter = if (source == "MANUAL") {
                            it.manualRefreshCompletionCounter + 1
                        } else {
                            it.manualRefreshCompletionCounter
                        },
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                repository.log("ERROR", source, "Exception actualisation : ${e.javaClass.simpleName}: ${e.message}")
                _uiState.update {
                    it.copy(
                        isRefreshing = false,
                        lastRefreshFailed = true,
                        lastRefreshWasOffline = false,
                        statusBannerMessage = "Actualisation impossible",
                        manualRefreshCompletionCounter = if (source == "MANUAL") {
                            it.manualRefreshCompletionCounter + 1
                        } else {
                            it.manualRefreshCompletionCounter
                        },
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
                        statusDelivery = container.confirmedStatusDelivery,
                    ) as T
                }
            }
    }
}
