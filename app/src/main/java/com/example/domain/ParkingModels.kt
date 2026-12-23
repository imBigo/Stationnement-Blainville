package com.example.domain

import java.time.LocalDate
import java.time.ZonedDateTime

enum class ParkingStatus(
    val officialCodeLabel: String,
    val displayTitle: String,
    val streetSideHeadline: String,
    val compactSideLabel: String,
    val isConfirmedOfficial: Boolean,
) {
    AUTHORIZED_EVEN(
        officialCodeLabel = "AUTORISÉ - ADRESSES PAIRES",
        displayTitle = "Stationnement autorisé",
        streetSideHeadline = "Adresses paires",
        compactSideLabel = "PAIRES",
        isConfirmedOfficial = true,
    ),
    AUTHORIZED_ODD(
        officialCodeLabel = "AUTORISÉ - ADRESSES IMPAIRES",
        displayTitle = "Stationnement autorisé",
        streetSideHeadline = "Adresses impaires",
        compactSideLabel = "IMPAIRES",
        isConfirmedOfficial = true,
    ),
    PARTIALLY_AUTHORIZED_EVEN(
        officialCodeLabel = "AUTORISÉ PARTIELLEMENT - ADRESSES PAIRES",
        displayTitle = "Autorisé partiellement",
        streetSideHeadline = "Adresses paires*",
        compactSideLabel = "PAIRES*",
        isConfirmedOfficial = true,
    ),
    PARTIALLY_AUTHORIZED_ODD(
        officialCodeLabel = "AUTORISÉ PARTIELLEMENT - ADRESSES IMPAIRES",
        displayTitle = "Autorisé partiellement",
        streetSideHeadline = "Adresses impaires*",
        compactSideLabel = "IMPAIRES*",
        isConfirmedOfficial = true,
    ),
    PROHIBITED(
        officialCodeLabel = "INTERDIT",
        displayTitle = "Stationnement interdit",
        streetSideHeadline = "Interdit dans les rues",
        compactSideLabel = "INTERDIT",
        isConfirmedOfficial = true,
    ),
    PENDING_PUBLICATION(
        officialCodeLabel = "EN ATTENTE DE PUBLICATION",
        displayTitle = "En attente",
        streetSideHeadline = "Résultat disponible dès 17 h",
        compactSideLabel = "DÈS 17 H",
        isConfirmedOfficial = false,
    ),
    OFF_SEASON(
        officialCodeLabel = "HORS SAISON",
        displayTitle = "Hors saison hivernale",
        streetSideHeadline = "Aucune restriction hivernale",
        compactSideLabel = "HORS SAISON",
        isConfirmedOfficial = false,
    ),
    UNAVAILABLE(
        officialCodeLabel = "INFORMATION INDISPONIBLE",
        displayTitle = "Information indisponible",
        streetSideHeadline = "Statut non confirmé",
        compactSideLabel = "NON CONFIRMÉ",
        isConfirmedOfficial = false,
    );

    val isAuthorized: Boolean
        get() = this == AUTHORIZED_EVEN || this == AUTHORIZED_ODD

    val isPartiallyAuthorized: Boolean
        get() = this == PARTIALLY_AUTHORIZED_EVEN || this == PARTIALLY_AUTHORIZED_ODD

    val isProhibited: Boolean
        get() = this == PROHIBITED

    val isEvenSide: Boolean
        get() = this == AUTHORIZED_EVEN || this == PARTIALLY_AUTHORIZED_EVEN

    val isOddSide: Boolean
        get() = this == AUTHORIZED_ODD || this == PARTIALLY_AUTHORIZED_ODD

    companion object {
        fun fromNameOrUnavailable(name: String?): ParkingStatus {
            if (name.isNullOrBlank()) return UNAVAILABLE
            return entries.firstOrNull { it.name == name } ?: UNAVAILABLE
        }
    }
}

enum class NightPhase {
    OFF_SEASON,
    ACTIVE_NIGHT,
    POST_WINDOW_WAITING_PUBLICATION,
    EVENING_PUBLISHED_WINDOW,
}

data class NightContext(
    val evaluatedAt: ZonedDateTime,
    val targetRestrictionDate: LocalDate,
    val phase: NightPhase,
    val nextSeasonStartDate: LocalDate? = null,
    val previousEndedDate: LocalDate? = null,
    val expectedPublicationTime: ZonedDateTime? = null,
)

data class ParsedParkingRow(
    val date: LocalDate,
    val status: ParkingStatus,
    val rawStatusText: String,
    val rawDateText: String,
)

data class ParseResult(
    val rows: List<ParsedParkingRow>,
    val foundCalendarTable: Boolean,
    val warnings: List<String> = emptyList(),
)

data class ResolvedParkingState(
    val targetDate: LocalDate,
    val status: ParkingStatus,
    val rawMunicipalText: String?,
    val phase: NightPhase,
    val nextSeasonStartDate: LocalDate?,
    val previousEndedDate: LocalDate?,
    val expectedPublicationTime: ZonedDateTime?,
    val verifiedAtEpochMillis: Long?,
    val isFromCache: Boolean,
    val errorMessage: String? = null,
    val isConnectionFailure: Boolean = false,
)

enum class NotificationFilterMode(val labelFr: String, val descriptionFr: String) {
    ALL_NIGHTS(
        labelFr = "Toutes les nuits",
        descriptionFr = "Recevoir une notification chaque soir, même lorsque le stationnement est autorisé.",
    ),
    PROHIBITED_AND_PARTIAL(
        labelFr = "Interdictions et restrictions seulement",
        descriptionFr = "Notifier uniquement lors d'une interdiction ou d'une autorisation partielle.",
    ),
    PROHIBITED_ONLY(
        labelFr = "Interdictions seulement",
        descriptionFr = "Notifier uniquement lorsque le stationnement est complètement interdit.",
    );

    companion object {
        fun fromNameOrDefault(name: String?): NotificationFilterMode =
            entries.firstOrNull { it.name == name } ?: ALL_NIGHTS
    }
}

enum class AppThemeMode(val labelFr: String) {
    SYSTEM("Système"),
    LIGHT("Clair"),
    DARK("Sombre OLED");

    companion object {
        fun fromNameOrDefault(name: String?): AppThemeMode =
            entries.firstOrNull { it.name == name } ?: SYSTEM
    }
}

enum class ServiceHealthLevel(val labelFr: String) {
    ACTIVE("Service actif"),
    CHECK_CONFIG("Configuration à vérifier"),
    NOT_SCHEDULED("Service non planifié"),
    DISABLED("Service désactivé"),
}

data class BackgroundServiceDiagnostics(
    val healthLevel: ServiceHealthLevel = ServiceHealthLevel.DISABLED,
    val healthSummaryFr: String = "Les notifications automatiques sont désactivées.",
    val expectedExecutionEpochMillis: Long? = null,
    val dailyWorkStateLabelFr: String = "Aucune tâche planifiée",
    val retryWorkStateLabelFr: String = "Aucune reprise active",
    val fallbackWorkStateLabelFr: String = "Aucun rappel planifié",
    val diagnosticTestWorkStateLabelFr: String = "Aucun test en cours",
    val hasActiveDailyWork: Boolean = false,
    val isDiagnosticTestPending: Boolean = false,
    val inspectedAtEpochMillis: Long = 0L,
)

data class UserPreferences(
    val notificationsEnabled: Boolean = true,
    val dailyCheckHour: Int = 17,
    val dailyCheckMinute: Int = 5,
    val notificationFilterMode: NotificationFilterMode = NotificationFilterMode.ALL_NIGHTS,
    val failureNotificationsEnabled: Boolean = true,
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val historyDisplayMode: String = "CALENDAR",
    val lastNotifiedDateIso: String? = null,
    val lastNotifiedStatus: String? = null,
    val lastAndroidNotificationEpochMillis: Long? = null,
    val lastFallbackNotifiedDateIso: String? = null,
    val lastBackgroundRunEpochMillis: Long? = null,
    val lastSuccessfulFetchEpochMillis: Long? = null,
    val nextScheduledRunEpochMillis: Long? = null,
    val lastErrorMessage: String? = null,
    val lastBackgroundErrorMessage: String? = null,
    val lastBackgroundErrorEpochMillis: Long? = null,
    val lastDiagnosticTestEpochMillis: Long? = null,
    val lastDiagnosticTestMessage: String? = null,
    val lastDiagnosticTestSucceeded: Boolean? = null,
    val lastSeenAppVersionCode: Int? = null,
    val githubRepoSlug: String = com.example.BuildConfig.DEFAULT_GITHUB_REPO,
    val autoUpdateChecksEnabled: Boolean = true,
    val lastUpdateCheckEpochMillis: Long? = null,
    val lastNotifiedUpdateTag: String? = null,
    val cachedLatestReleaseTag: String? = null,
    val cachedLatestReleaseName: String? = null,
    val cachedLatestReleaseNotes: String? = null,
    val cachedLatestReleasePageUrl: String? = null,
    val cachedLatestApkDownloadUrl: String? = null,
    val cachedLatestApkAssetName: String? = null,
    val cachedLatestPublishedAtIso: String? = null,
)

data class DiagnosticInspectionResult(
    val requestedDate: LocalDate,
    val inWinterSeason: Boolean,
    val foundCalendarTable: Boolean,
    val totalRowsParsed: Int,
    val matchedRow: ParsedParkingRow?,
    val resolvedStatus: ParkingStatus,
    val warnings: List<String>,
    val errorMessage: String? = null,
    val inspectedFromLiveNetwork: Boolean,
)
