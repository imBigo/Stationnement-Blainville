package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.data.local.DiagnosticLogEntity
import com.example.data.local.PreferencesRepository
import com.example.data.repository.ParkingRepository
import com.example.domain.AppThemeMode
import com.example.domain.BlainvilleTimeRules
import com.example.domain.DiagnosticInspectionResult
import com.example.domain.NotificationFilterMode
import com.example.domain.ParkingStatus
import com.example.domain.UserPreferences
import com.example.notifications.ParkingNotificationManager
import com.example.worker.WorkScheduler
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

data class SettingsUiState(
    val preferences: UserPreferences = UserPreferences(),
    val diagnosticLogs: List<DiagnosticLogEntity> = emptyList(),
    val inspectionTargetDate: LocalDate = BlainvilleTimeRules.resolveNightContext(
        BlainvilleTimeRules.nowBlainville(),
    ).targetRestrictionDate,
    val isInspectingDate: Boolean = false,
    val inspectionResult: DiagnosticInspectionResult? = null,
    val feedbackMessage: String? = null,
)

class SettingsViewModel(
    private val preferencesRepository: PreferencesRepository,
    private val parkingRepository: ParkingRepository,
    private val workScheduler: WorkScheduler,
    private val notificationManager: ParkingNotificationManager,
) : ViewModel() {

    private val inspectionDateFlow = MutableStateFlow(
        BlainvilleTimeRules.resolveNightContext(BlainvilleTimeRules.nowBlainville()).targetRestrictionDate,
    )
    private val isInspectingFlow = MutableStateFlow(false)
    private val inspectionResultFlow = MutableStateFlow<DiagnosticInspectionResult?>(null)
    private val feedbackMessageFlow = MutableStateFlow<String?>(null)

    val uiState: StateFlow<SettingsUiState> = combine(
        preferencesRepository.preferencesFlow,
        parkingRepository.recentLogsFlow,
        inspectionDateFlow,
        isInspectingFlow,
        combine(inspectionResultFlow, feedbackMessageFlow) { res, msg -> res to msg },
    ) { prefs, logs, targetDate, inspecting, (inspectionResult, feedback) ->
        SettingsUiState(
            preferences = prefs,
            diagnosticLogs = logs,
            inspectionTargetDate = targetDate,
            isInspectingDate = inspecting,
            inspectionResult = inspectionResult,
            feedbackMessage = feedback,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SettingsUiState(),
    )

    fun setNotificationsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setNotificationsEnabled(enabled)
            if (enabled) {
                val next = workScheduler.scheduleNextDailyCheck()
                val msg = if (next != null) {
                    "Notifications activées. Prochaine vérification : ${BlainvilleTimeRules.formatFullDateFr(next.toLocalDate())} à ${BlainvilleTimeRules.formatTime24h(next)}."
                } else {
                    "Notifications activées."
                }
                parkingRepository.log("INFO", "SETTINGS", msg)
                feedbackMessageFlow.value = msg
            } else {
                workScheduler.cancelAllScheduledChecks()
                parkingRepository.log("INFO", "SETTINGS", "Notifications automatiques désactivées.")
                feedbackMessageFlow.value = "Notifications automatiques désactivées."
            }
        }
    }

    fun setDailyCheckTime(hour: Int, minute: Int) {
        viewModelScope.launch {
            val clamped = BlainvilleTimeRules.clampCheckTime(hour, minute)
            preferencesRepository.setDailyCheckTime(clamped.hour, clamped.minute)
            val next = workScheduler.scheduleNextDailyCheck()
            val formatted = BlainvilleTimeRules.formatTime24h(clamped.hour, clamped.minute)
            val msg = if (next != null) {
                "Heure réglée à $formatted (prochaine exécution : ${BlainvilleTimeRules.formatFullDateFr(next.toLocalDate())})."
            } else {
                "Heure quotidienne réglée à $formatted."
            }
            parkingRepository.log("INFO", "SETTINGS", msg)
            feedbackMessageFlow.value = msg
        }
    }

    fun setNotificationFilterMode(mode: NotificationFilterMode) {
        viewModelScope.launch {
            preferencesRepository.setNotificationFilterMode(mode)
            parkingRepository.log("INFO", "SETTINGS", "Filtre de notification : ${mode.labelFr}.")
        }
    }

    fun setFailureNotificationsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setFailureNotificationsEnabled(enabled)
            parkingRepository.log(
                "INFO",
                "SETTINGS",
                "Rappels d'échec (19 h) : ${if (enabled) "activés" else "désactivés"}.",
            )
        }
    }

    fun setThemeMode(mode: AppThemeMode) {
        viewModelScope.launch {
            preferencesRepository.setThemeMode(mode)
        }
    }

    fun sendTestNotification(status: ParkingStatus) {
        viewModelScope.launch {
            val nightContext = BlainvilleTimeRules.resolveNightContext(BlainvilleTimeRules.nowBlainville())
            val posted = notificationManager.showStatusNotification(
                targetDate = nightContext.targetRestrictionDate,
                status = status,
                isTest = true,
            )
            if (posted) {
                parkingRepository.log("INFO", "TEST", "Notification de test envoyée (${status.officialCodeLabel}).")
                feedbackMessageFlow.value = "Notification de test envoyée."
            } else {
                parkingRepository.log("WARN", "TEST", "Impossible d'afficher la notification de test (permission manquante).")
                feedbackMessageFlow.value = "Autorisez les notifications Android pour recevoir le test."
            }
        }
    }

    fun selectInspectionDate(date: LocalDate) {
        inspectionDateFlow.value = date
        inspectionResultFlow.value = null
    }

    fun runDateInspection(fetchLive: Boolean = true) {
        if (isInspectingFlow.value) return
        viewModelScope.launch {
            isInspectingFlow.value = true
            try {
                val result = parkingRepository.inspectDateForDiagnostics(
                    targetDate = inspectionDateFlow.value,
                    fetchLive = fetchLive,
                )
                inspectionResultFlow.value = result
            } finally {
                isInspectingFlow.value = false
            }
        }
    }

    fun clearDiagnosticLogs() {
        viewModelScope.launch {
            parkingRepository.clearDiagnosticLogs()
            feedbackMessageFlow.value = "Journal de diagnostic effacé."
        }
    }

    fun clearFeedback() {
        feedbackMessageFlow.value = null
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return SettingsViewModel(
                        preferencesRepository = container.preferencesRepository,
                        parkingRepository = container.parkingRepository,
                        workScheduler = container.workScheduler,
                        notificationManager = container.notificationManager,
                    ) as T
                }
            }
    }
}
