package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.BuildConfig
import com.example.data.bark.BarkLocalSettings
import com.example.data.bark.BarkRecipient
import com.example.data.bark.BarkRecipientRepository
import com.example.data.local.DiagnosticLogEntity
import com.example.data.local.PreferencesRepository
import com.example.data.network.AppUpdateChecker
import com.example.data.network.GitHubUpdateCheckResult
import com.example.data.network.GitHubUpdateClient
import com.example.data.repository.ParkingRepository
import com.example.domain.AppThemeMode
import com.example.domain.BackgroundServiceDiagnostics
import com.example.domain.BlainvilleTimeRules
import com.example.domain.DiagnosticInspectionResult
import com.example.domain.NotificationFilterMode
import com.example.domain.ParkingStatus
import com.example.domain.UserPreferences
import com.example.notifications.BarkDeliveryManager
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
    val barkSettings: BarkLocalSettings = BarkLocalSettings(),
    val barkRecipients: List<BarkRecipient> = emptyList(),
    val testingRecipientId: Long? = null,
    val recentlySavedBarkRecipient: BarkRecipient? = null,
    val backgroundDiagnostics: BackgroundServiceDiagnostics = BackgroundServiceDiagnostics(),
    val isRepairingSchedule: Boolean = false,
    val diagnosticLogs: List<DiagnosticLogEntity> = emptyList(),
    val inspectionTargetDate: LocalDate = BlainvilleTimeRules.resolveNightContext(
        BlainvilleTimeRules.nowBlainville(),
    ).targetRestrictionDate,
    val isInspectingDate: Boolean = false,
    val inspectionResult: DiagnosticInspectionResult? = null,
    val isCheckingGithubUpdate: Boolean = false,
    val githubUpdateResult: GitHubUpdateCheckResult? = null,
    val feedbackMessage: String? = null,
) {
    val hasAvailableAppUpdate: Boolean
        get() {
            val liveResult = githubUpdateResult
            if (liveResult is GitHubUpdateCheckResult.Success) {
                return liveResult.release.isUpdateAvailable
            }
            val cachedTag = preferences.cachedLatestReleaseTag ?: return false
            return GitHubUpdateClient.isRemoteReleaseNewer(
                remoteTag = cachedTag,
                currentVersionName = BuildConfig.VERSION_NAME,
                currentVersionCode = BuildConfig.VERSION_CODE,
            )
        }

    val shouldShowUpgradeReleaseNotes: Boolean
        get() {
            val lastSeen = preferences.lastSeenAppVersionCode ?: return false
            return lastSeen < BuildConfig.VERSION_CODE
        }
}

class SettingsViewModel(
    private val preferencesRepository: PreferencesRepository,
    private val parkingRepository: ParkingRepository,
    private val workScheduler: WorkScheduler,
    private val notificationManager: ParkingNotificationManager,
    private val barkRecipientRepository: BarkRecipientRepository,
    private val barkDeliveryManager: BarkDeliveryManager,
    private val appUpdateChecker: AppUpdateChecker,
) : ViewModel() {

    private val inspectionDateFlow = MutableStateFlow(
        BlainvilleTimeRules.resolveNightContext(BlainvilleTimeRules.nowBlainville()).targetRestrictionDate,
    )
    private val isInspectingFlow = MutableStateFlow(false)
    private val inspectionResultFlow = MutableStateFlow<DiagnosticInspectionResult?>(null)
    private val feedbackMessageFlow = MutableStateFlow<String?>(null)
    private val testingRecipientIdFlow = MutableStateFlow<Long?>(null)
    private val recentlySavedBarkRecipientFlow = MutableStateFlow<BarkRecipient?>(null)
    private val backgroundDiagnosticsFlow = MutableStateFlow(BackgroundServiceDiagnostics())
    private val isRepairingScheduleFlow = MutableStateFlow(false)
    private val isCheckingGithubUpdateFlow = MutableStateFlow(false)
    private val githubUpdateResultFlow = MutableStateFlow<GitHubUpdateCheckResult?>(null)

    private val barkUiFlow = combine(
        barkRecipientRepository.settingsFlow,
        barkRecipientRepository.recipientsFlow,
        testingRecipientIdFlow,
        recentlySavedBarkRecipientFlow,
    ) { settings, recipients, testingId, recentlySaved ->
        BarkBundle(settings, recipients, testingId, recentlySaved)
    }

    private val diagnosticsUiFlow = combine(
        parkingRepository.recentLogsFlow,
        inspectionDateFlow,
        isInspectingFlow,
        inspectionResultFlow,
        backgroundDiagnosticsFlow,
    ) { logs, targetDate, inspecting, result, bgDiag ->
        DiagnosticsBundle(logs, targetDate, inspecting, result, bgDiag)
    }

    private val updateUiFlow = combine(
        isCheckingGithubUpdateFlow,
        githubUpdateResultFlow,
        feedbackMessageFlow,
        isRepairingScheduleFlow,
    ) { checking, result, feedback, repairing ->
        UpdateBundle(checking, result, feedback, repairing)
    }

    val uiState: StateFlow<SettingsUiState> = combine(
        preferencesRepository.preferencesFlow,
        barkUiFlow,
        diagnosticsUiFlow,
        updateUiFlow,
    ) { prefs, bark, diag, upd ->
        SettingsUiState(
            preferences = prefs,
            barkSettings = bark.settings,
            barkRecipients = bark.recipients,
            testingRecipientId = bark.testingId,
            recentlySavedBarkRecipient = bark.recentlySaved,
            backgroundDiagnostics = diag.backgroundDiagnostics,
            isRepairingSchedule = upd.isRepairingSchedule,
            diagnosticLogs = diag.logs,
            inspectionTargetDate = diag.targetDate,
            isInspectingDate = diag.isInspecting,
            inspectionResult = diag.inspectionResult,
            isCheckingGithubUpdate = upd.checkingUpdate,
            githubUpdateResult = upd.updateResult,
            feedbackMessage = upd.feedback,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SettingsUiState(),
    )

    init {
        refreshBackgroundDiagnostics()
    }

    fun refreshBackgroundDiagnostics() {
        viewModelScope.launch {
            val prefs = preferencesRepository.getPreferences()
            val barkEnabled = barkRecipientRepository.getSettings().remoteNotificationsEnabled
            val sysNotif = notificationManager.inspectSystemNotificationStatus()
            backgroundDiagnosticsFlow.value = workScheduler.inspectWorkManagerDiagnostics(
                prefs = prefs,
                remoteNotificationsEnabled = barkEnabled,
                notificationSystemStatus = sysNotif,
            )
        }
    }

    fun repairBackgroundScheduling() {
        if (isRepairingScheduleFlow.value) return
        viewModelScope.launch {
            isRepairingScheduleFlow.value = true
            try {
                val nextRun = workScheduler.repairScheduling()
                refreshBackgroundDiagnostics()
                val msg = if (nextRun != null) {
                    "Planification vérifiée. Prochaine exécution : ${BlainvilleTimeRules.formatFullDateFr(nextRun.toLocalDate())} à ${BlainvilleTimeRules.formatTime24h(nextRun)}."
                } else {
                    "Aucune tâche planifiée : les notifications automatiques et Bark sont désactivées."
                }
                parkingRepository.log("INFO", "DIAG", msg)
                feedbackMessageFlow.value = msg
            } catch (e: Exception) {
                val msg = "Impossible de réparer la planification : ${e.message ?: e.javaClass.simpleName}"
                parkingRepository.log("ERROR", "DIAG", msg)
                feedbackMessageFlow.value = msg
            } finally {
                isRepairingScheduleFlow.value = false
            }
        }
    }

    fun scheduleBackgroundDiagnosticTest() {
        viewModelScope.launch {
            try {
                val delaySeconds = workScheduler.scheduleBackgroundDiagnosticTest(
                    WorkScheduler.DIAGNOSTIC_TEST_MIN_DELAY_SECONDS,
                )
                refreshBackgroundDiagnostics()
                val msg = "Test en arrière-plan planifié dans $delaySeconds secondes (isolé de Bark et de l'historique)."
                parkingRepository.log("INFO", "DIAG_TEST", msg)
                feedbackMessageFlow.value = msg
            } catch (e: Exception) {
                val msg = "Impossible de planifier le test en arrière-plan : ${e.message ?: e.javaClass.simpleName}"
                parkingRepository.log("ERROR", "DIAG_TEST", msg)
                feedbackMessageFlow.value = msg
            }
        }
    }

    fun dismissUpgradeReleaseNotes() {
        viewModelScope.launch {
            preferencesRepository.markUpgradeReleaseNotesSeen(BuildConfig.VERSION_CODE)
        }
    }

    fun setNotificationsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setNotificationsEnabled(enabled)
            val barkEnabled = barkRecipientRepository.getSettings().remoteNotificationsEnabled
            if (enabled || barkEnabled) {
                val next = workScheduler.scheduleNextDailyCheck()
                val msg = if (enabled && next != null) {
                    "Notifications Android activées. Prochaine vérification : ${BlainvilleTimeRules.formatFullDateFr(next.toLocalDate())} à ${BlainvilleTimeRules.formatTime24h(next)}."
                } else if (enabled) {
                    "Notifications Android activées."
                } else {
                    "Notifications Android désactivées (vérification conservée pour les notifications à distance)."
                }
                parkingRepository.log("INFO", "SETTINGS", msg)
                feedbackMessageFlow.value = msg
            } else {
                workScheduler.cancelAllScheduledChecks()
                parkingRepository.log("INFO", "SETTINGS", "Notifications automatiques désactivées.")
                feedbackMessageFlow.value = "Notifications automatiques désactivées."
            }
            refreshBackgroundDiagnostics()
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
            refreshBackgroundDiagnostics()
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

    // --- Remote iPhone Notifications (Bark) — strictly device-local & opt-in ---

    fun setRemoteNotificationsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            barkRecipientRepository.setRemoteNotificationsEnabled(enabled)
            val localEnabled = preferencesRepository.getPreferences().notificationsEnabled
            if (enabled || localEnabled) {
                workScheduler.scheduleNextDailyCheck()
            } else {
                workScheduler.cancelAllScheduledChecks()
            }
            if (!enabled) {
                workScheduler.cancelBarkRetries()
            }
            val msg = if (enabled) {
                "Notifications à distance (Bark) activées sur cet appareil."
            } else {
                "Notifications à distance (Bark) désactivées."
            }
            parkingRepository.log("INFO", "BARK", msg)
            feedbackMessageFlow.value = msg
            refreshBackgroundDiagnostics()
        }
    }

    fun setRemoteFailureWarningsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            barkRecipientRepository.setRemoteFailureWarningsEnabled(enabled)
            parkingRepository.log(
                "INFO",
                "BARK",
                "Avertissements d'échec à distance (19 h) : ${if (enabled) "activés" else "désactivés"}.",
            )
        }
    }

    fun addBarkRecipient(
        name: String,
        rawDeviceKey: String,
        filterMode: NotificationFilterMode,
    ) {
        viewModelScope.launch {
            try {
                val insertedId = barkRecipientRepository.addRecipient(
                    name = name,
                    rawDeviceKey = rawDeviceKey,
                    filterMode = filterMode,
                )
                val saved = barkRecipientRepository.getRecipientById(insertedId)
                recentlySavedBarkRecipientFlow.value = saved
                parkingRepository.log("INFO", "BARK", "Destinataire Bark ajouté : « ${name.trim()} ».")
                feedbackMessageFlow.value = "Destinataire « ${name.trim()} » enregistré avec clé chiffrée."
            } catch (e: Exception) {
                feedbackMessageFlow.value = e.message ?: "Impossible d'ajouter le destinataire."
            }
        }
    }

    fun updateBarkRecipient(
        id: Long,
        name: String,
        rawDeviceKey: String,
        filterMode: NotificationFilterMode,
    ) {
        viewModelScope.launch {
            try {
                barkRecipientRepository.updateRecipient(
                    id = id,
                    name = name,
                    rawDeviceKey = rawDeviceKey,
                    filterMode = filterMode,
                )
                val updated = barkRecipientRepository.getRecipientById(id)
                recentlySavedBarkRecipientFlow.value = updated
                parkingRepository.log("INFO", "BARK", "Destinataire Bark mis à jour : « ${name.trim()} ».")
                feedbackMessageFlow.value = "Destinataire « ${name.trim()} » mis à jour."
            } catch (e: Exception) {
                feedbackMessageFlow.value = e.message ?: "Impossible de mettre à jour le destinataire."
            }
        }
    }

    fun dismissPostSaveBarkTestPrompt() {
        recentlySavedBarkRecipientFlow.value = null
    }

    fun deleteBarkRecipient(id: Long) {
        viewModelScope.launch {
            val existing = barkRecipientRepository.getRecipientById(id)
            barkRecipientRepository.deleteRecipient(id)
            if (recentlySavedBarkRecipientFlow.value?.id == id) {
                recentlySavedBarkRecipientFlow.value = null
            }
            val label = existing?.name ?: "#$id"
            parkingRepository.log("INFO", "BARK", "Destinataire Bark supprimé : « $label ».")
            feedbackMessageFlow.value = "Destinataire « $label » supprimé."
        }
    }

    fun setBarkRecipientEnabled(id: Long, enabled: Boolean) {
        viewModelScope.launch {
            barkRecipientRepository.setRecipientEnabled(id, enabled)
            val existing = barkRecipientRepository.getRecipientById(id)
            val label = existing?.name ?: "#$id"
            parkingRepository.log(
                "INFO",
                "BARK",
                "Destinataire « $label » ${if (enabled) "activé" else "désactivé"}.",
            )
        }
    }

    fun loadBarkKeyForEdit(recipientId: Long, onLoaded: (String?) -> Unit) {
        viewModelScope.launch {
            val decrypted = runCatching {
                barkRecipientRepository.getDecryptedDeviceKey(recipientId)
            }.getOrNull()
            onLoaded(decrypted)
        }
    }

    fun sendBarkTestNotification(recipientId: Long) {
        if (testingRecipientIdFlow.value != null) return
        recentlySavedBarkRecipientFlow.value = null
        viewModelScope.launch {
            testingRecipientIdFlow.value = recipientId
            try {
                val outcome = barkDeliveryManager.sendTestNotification(recipientId)
                feedbackMessageFlow.value = outcome.messageFr
            } catch (e: Exception) {
                feedbackMessageFlow.value = "Erreur lors du test Bark : ${e.javaClass.simpleName}"
            } finally {
                testingRecipientIdFlow.value = null
            }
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

    fun setAutoUpdateChecksEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setAutoUpdateChecksEnabled(enabled)
            if (enabled) {
                workScheduler.schedulePeriodicUpdateChecks()
            } else {
                workScheduler.cancelPeriodicUpdateChecks()
            }
            parkingRepository.log(
                "INFO",
                "UPDATE",
                "Vérification automatique des mises à jour : ${if (enabled) "activée" else "désactivée"}.",
            )
        }
    }

    fun checkForGitHubUpdate(overrideRepoSlug: String? = null) {
        if (isCheckingGithubUpdateFlow.value) return
        viewModelScope.launch {
            isCheckingGithubUpdateFlow.value = true
            try {
                val prefs = preferencesRepository.getPreferences()
                val effectiveRepo = GitHubUpdateClient.resolveEffectiveRepoSlug(
                    overrideRepoSlug ?: prefs.githubRepoSlug,
                )
                val result = appUpdateChecker.checkLatestRelease(
                    rawRepoInput = effectiveRepo,
                    currentVersionName = BuildConfig.VERSION_NAME,
                    currentVersionCode = BuildConfig.VERSION_CODE,
                )
                githubUpdateResultFlow.value = result
                when (result) {
                    is GitHubUpdateCheckResult.Success -> {
                        preferencesRepository.recordUpdateCheckSuccess(
                            release = result.release,
                            checkedAtEpochMillis = result.release.checkedAtEpochMillis,
                        )
                        val msg = if (result.release.isUpdateAvailable) {
                            "Nouvelle version GitHub détectée : ${result.release.tagName}."
                        } else {
                            "Application à jour (${result.release.tagName})."
                        }
                        parkingRepository.log("INFO", "UPDATE", msg)
                    }
                    is GitHubUpdateCheckResult.Error -> {
                        parkingRepository.log("WARN", "UPDATE", "Vérification GitHub : ${result.messageFr}")
                    }
                }
            } finally {
                isCheckingGithubUpdateFlow.value = false
            }
        }
    }

    fun updateCustomGithubRepo(rawRepoInput: String) {
        viewModelScope.launch {
            val normalized = GitHubUpdateClient.normalizeRepoSlug(rawRepoInput)
            if (normalized == null || GitHubUpdateClient.isPlaceholderRepoSlug(normalized)) {
                feedbackMessageFlow.value = "Format de dépôt invalide. Utilisez « propriétaire/dépôt »."
                return@launch
            }
            preferencesRepository.setGithubRepoSlug(normalized)
            githubUpdateResultFlow.value = null
            parkingRepository.log("INFO", "UPDATE", "Source des mises à jour modifiée : $normalized.")
            feedbackMessageFlow.value = "Source des mises à jour enregistrée : $normalized."
        }
    }

    fun resetGithubRepoToDefault() {
        viewModelScope.launch {
            preferencesRepository.resetGithubRepoToDefault()
            githubUpdateResultFlow.value = null
            parkingRepository.log(
                "INFO",
                "UPDATE",
                "Source des mises à jour restaurée : ${GitHubUpdateClient.DEFAULT_REPO_SLUG}.",
            )
            feedbackMessageFlow.value = "Source officielle restaurée (${GitHubUpdateClient.DEFAULT_REPO_SLUG})."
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

    private data class BarkBundle(
        val settings: BarkLocalSettings,
        val recipients: List<BarkRecipient>,
        val testingId: Long?,
        val recentlySaved: BarkRecipient?,
    )

    private data class DiagnosticsBundle(
        val logs: List<DiagnosticLogEntity>,
        val targetDate: LocalDate,
        val isInspecting: Boolean,
        val inspectionResult: DiagnosticInspectionResult?,
        val backgroundDiagnostics: BackgroundServiceDiagnostics,
    )

    private data class UpdateBundle(
        val checkingUpdate: Boolean,
        val updateResult: GitHubUpdateCheckResult?,
        val feedback: String?,
        val isRepairingSchedule: Boolean,
    )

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
                        barkRecipientRepository = container.barkRecipientRepository,
                        barkDeliveryManager = container.barkDeliveryManager,
                        appUpdateChecker = container.gitHubUpdateClient,
                    ) as T
                }
            }
    }
}
