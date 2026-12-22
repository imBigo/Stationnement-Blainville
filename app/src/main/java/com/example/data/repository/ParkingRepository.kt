package com.example.data.repository

import com.example.data.local.DiagnosticLogDao
import com.example.data.local.DiagnosticLogEntity
import com.example.data.local.ParkingDao
import com.example.data.local.ParkingRecordEntity
import com.example.data.local.PreferencesRepository
import com.example.data.network.FetchHtmlResult
import com.example.data.network.MunicipalHtmlFetcher
import com.example.data.parser.BlainvilleHtmlParser
import com.example.domain.BlainvilleTimeRules
import com.example.domain.DiagnosticInspectionResult
import com.example.domain.NightPhase
import com.example.domain.ParkingStatus
import com.example.domain.ResolvedParkingState
import com.example.domain.UserPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import java.time.ZonedDateTime

data class RefreshOutcome(
    val resolvedState: ResolvedParkingState,
    val networkSucceeded: Boolean,
    val rowsStoredCount: Int,
    val confirmedForTargetNight: Boolean,
    val errorMessage: String? = null,
)

class ParkingRepository(
    private val htmlFetcher: MunicipalHtmlFetcher,
    private val parser: BlainvilleHtmlParser,
    private val parkingDao: ParkingDao,
    private val diagnosticLogDao: DiagnosticLogDao,
    private val preferencesRepository: PreferencesRepository,
    private val onDataUpdated: suspend () -> Unit = {},
) {
    private val refreshMutex = Mutex()
    @Volatile
    private var lastFetchCompletedAtMillis: Long = 0L

    val preferencesFlow: Flow<UserPreferences> = preferencesRepository.preferencesFlow
    val allHistoryFlow: Flow<List<ParkingRecordEntity>> = parkingDao.observeAllRecords()
    val recentLogsFlow: Flow<List<DiagnosticLogEntity>> = diagnosticLogDao.observeRecentLogs(150)

    fun observeHistoryForMonth(startDate: LocalDate, endDate: LocalDate): Flow<List<ParkingRecordEntity>> =
        parkingDao.observeRecordsInRange(startDate.toString(), endDate.toString())

    suspend fun getPreferences(): UserPreferences = preferencesRepository.getPreferences()

    suspend fun getRecordForDate(date: LocalDate): ParkingRecordEntity? =
        parkingDao.getRecordByDate(date.toString())

    /**
     * Resolves the current display state strictly from local storage + America/Toronto time rules.
     * NEVER presents an expired or older date's status as tonight's confirmed status.
     */
    suspend fun resolveCurrentState(
        now: ZonedDateTime = BlainvilleTimeRules.nowBlainville(),
    ): ResolvedParkingState {
        val prefs = preferencesRepository.getPreferences()
        val nightContext = BlainvilleTimeRules.resolveNightContext(now)

        return when (nightContext.phase) {
            NightPhase.OFF_SEASON -> ResolvedParkingState(
                targetDate = nightContext.targetRestrictionDate,
                status = ParkingStatus.OFF_SEASON,
                rawMunicipalText = null,
                phase = NightPhase.OFF_SEASON,
                nextSeasonStartDate = nightContext.nextSeasonStartDate,
                previousEndedDate = nightContext.previousEndedDate,
                expectedPublicationTime = null,
                verifiedAtEpochMillis = prefs.lastSuccessfulFetchEpochMillis,
                isFromCache = true,
            )

            NightPhase.POST_WINDOW_WAITING_PUBLICATION -> ResolvedParkingState(
                targetDate = nightContext.targetRestrictionDate,
                status = ParkingStatus.PENDING_PUBLICATION,
                rawMunicipalText = null,
                phase = NightPhase.POST_WINDOW_WAITING_PUBLICATION,
                nextSeasonStartDate = null,
                previousEndedDate = nightContext.previousEndedDate,
                expectedPublicationTime = nightContext.expectedPublicationTime,
                verifiedAtEpochMillis = prefs.lastSuccessfulFetchEpochMillis,
                isFromCache = true,
            )

            NightPhase.ACTIVE_NIGHT,
            NightPhase.EVENING_PUBLISHED_WINDOW,
            -> {
                val exactRecord = parkingDao.getRecordByDate(nightContext.targetRestrictionDate.toString())
                if (exactRecord != null) {
                    val status = exactRecord.toParkingStatus()
                    ResolvedParkingState(
                        targetDate = nightContext.targetRestrictionDate,
                        status = status,
                        rawMunicipalText = exactRecord.rawStatusText,
                        phase = nightContext.phase,
                        nextSeasonStartDate = null,
                        previousEndedDate = null,
                        expectedPublicationTime = null,
                        verifiedAtEpochMillis = exactRecord.updatedAtEpochMillis,
                        isFromCache = true,
                    )
                } else {
                    val fallbackStatus = if (
                        nightContext.phase == NightPhase.EVENING_PUBLISHED_WINDOW &&
                        nightContext.evaluatedAt.hour < 19 &&
                        prefs.lastErrorMessage == null
                    ) {
                        ParkingStatus.PENDING_PUBLICATION
                    } else {
                        ParkingStatus.UNAVAILABLE
                    }
                    ResolvedParkingState(
                        targetDate = nightContext.targetRestrictionDate,
                        status = fallbackStatus,
                        rawMunicipalText = null,
                        phase = nightContext.phase,
                        nextSeasonStartDate = null,
                        previousEndedDate = null,
                        expectedPublicationTime = null,
                        verifiedAtEpochMillis = prefs.lastSuccessfulFetchEpochMillis,
                        isFromCache = true,
                        errorMessage = prefs.lastErrorMessage,
                    )
                }
            }
        }
    }

    /**
     * Fetches the official Blainville web page, parses the "Calendrier récapitulatif" table,
     * persists all valid dated rows into Room, updates telemetry, and notifies widget instances.
     * Protected by a mutex to prevent duplicate concurrent HTTP requests across App/Worker/Widget.
     */
    suspend fun refreshFromOfficialSource(
        source: String,
        forceNetwork: Boolean = true,
        now: ZonedDateTime = BlainvilleTimeRules.nowBlainville(),
    ): RefreshOutcome = refreshMutex.withLock {
        val currentMillis = System.currentTimeMillis()
        // Coalesce near-simultaneous automatic triggers within 5 seconds to prevent duplicate HTTP requests
        if (!forceNetwork && (currentMillis - lastFetchCompletedAtMillis) < 5_000L) {
            val cached = resolveCurrentState(now)
            return@withLock RefreshOutcome(
                resolvedState = cached,
                networkSucceeded = true,
                rowsStoredCount = 0,
                confirmedForTargetNight = cached.status.isConfirmedOfficial,
            )
        }

        val nightContext = BlainvilleTimeRules.resolveNightContext(now)
        log("INFO", source, "Vérification en cours pour la nuit cible ${nightContext.targetRestrictionDate}.")

        when (val fetchResult = htmlFetcher.fetchOvernightParkingHtml()) {
            is FetchHtmlResult.Failure -> {
                preferencesRepository.recordFetchError(fetchResult.userMessageFr)
                log("ERROR", source, "Échec HTTP : ${fetchResult.technicalDetail}")
                val fallbackState = resolveCurrentState(now).copy(
                    errorMessage = fetchResult.userMessageFr,
                    isConnectionFailure = fetchResult.isConnectionFailure,
                )
                safeNotifyWidgets()
                RefreshOutcome(
                    resolvedState = fallbackState,
                    networkSucceeded = false,
                    rowsStoredCount = 0,
                    confirmedForTargetNight = fallbackState.status.isConfirmedOfficial,
                    errorMessage = fetchResult.userMessageFr,
                )
            }

            is FetchHtmlResult.Success -> {
                lastFetchCompletedAtMillis = fetchResult.fetchedAtEpochMillis
                val referenceDate = now.withZoneSameInstant(BlainvilleTimeRules.BLAINVILLE_ZONE).toLocalDate()
                val parseResult = parser.parse(fetchResult.html, referenceDate)

                if (!parseResult.foundCalendarTable) {
                    val err = "Structure du site modifiée : tableau « Calendrier récapitulatif » introuvable."
                    preferencesRepository.recordFetchError(err)
                    log("ERROR", source, err)
                    val state = resolveCurrentState(now).copy(
                        status = if (nightContext.phase == NightPhase.OFF_SEASON) {
                            ParkingStatus.OFF_SEASON
                        } else {
                            ParkingStatus.UNAVAILABLE
                        },
                        errorMessage = err,
                    )
                    safeNotifyWidgets()
                    return@withLock RefreshOutcome(
                        resolvedState = state,
                        networkSucceeded = true,
                        rowsStoredCount = 0,
                        confirmedForTargetNight = false,
                        errorMessage = err,
                    )
                }

                val entities = parseResult.rows.map { row ->
                    ParkingRecordEntity(
                        dateIso = row.date.toString(),
                        status = row.status.name,
                        rawStatusText = row.rawStatusText,
                        rawDateText = row.rawDateText,
                        updatedAtEpochMillis = fetchResult.fetchedAtEpochMillis,
                    )
                }
                if (entities.isNotEmpty()) {
                    parkingDao.upsertAll(entities)
                }

                preferencesRepository.recordSuccessfulFetch(fetchResult.fetchedAtEpochMillis)

                val matchedTarget = parser.findStatusForDate(parseResult.rows, nightContext.targetRestrictionDate)
                val confirmed = matchedTarget?.status?.isConfirmedOfficial == true

                val summary = if (matchedTarget != null) {
                    "Récupération réussie (${entities.size} dates). ${nightContext.targetRestrictionDate} -> ${matchedTarget.status.officialCodeLabel} (« ${matchedTarget.rawStatusText} »)."
                } else {
                    "Récupération réussie (${entities.size} dates), mais ${nightContext.targetRestrictionDate} est absent du calendrier."
                }
                log(if (confirmed) "INFO" else "WARN", source, summary)
                parseResult.warnings.take(3).forEach { w ->
                    log("WARN", "PARSER", w)
                }

                val resolved = resolveCurrentState(now).copy(isFromCache = false)
                safeNotifyWidgets()

                RefreshOutcome(
                    resolvedState = resolved,
                    networkSucceeded = true,
                    rowsStoredCount = entities.size,
                    confirmedForTargetNight = confirmed,
                    errorMessage = if (!confirmed && nightContext.phase == NightPhase.EVENING_PUBLISHED_WINDOW) {
                        "La date du ${BlainvilleTimeRules.formatFullDateFr(nightContext.targetRestrictionDate)} n'est pas encore publiée."
                    } else {
                        null
                    },
                )
            }
        }
    }

    /**
     * Developer diagnostics inspection: inspects any target date from the live municipal HTML
     * (or local Room cache) without posting any notification.
     */
    suspend fun inspectDateForDiagnostics(
        targetDate: LocalDate,
        fetchLive: Boolean = true,
    ): DiagnosticInspectionResult {
        val inSeason = BlainvilleTimeRules.isRestrictionDateInWinterSeason(targetDate)
        if (!fetchLive) {
            val cached = parkingDao.getRecordByDate(targetDate.toString())
            val row = cached?.let {
                com.example.domain.ParsedParkingRow(
                    date = targetDate,
                    status = it.toParkingStatus(),
                    rawStatusText = it.rawStatusText,
                    rawDateText = it.rawDateText,
                )
            }
            return DiagnosticInspectionResult(
                requestedDate = targetDate,
                inWinterSeason = inSeason,
                foundCalendarTable = true,
                totalRowsParsed = if (row != null) 1 else 0,
                matchedRow = row,
                resolvedStatus = row?.status ?: if (!inSeason) ParkingStatus.OFF_SEASON else ParkingStatus.UNAVAILABLE,
                warnings = emptyList(),
                inspectedFromLiveNetwork = false,
            )
        }

        return when (val fetchResult = htmlFetcher.fetchOvernightParkingHtml()) {
            is FetchHtmlResult.Failure -> DiagnosticInspectionResult(
                requestedDate = targetDate,
                inWinterSeason = inSeason,
                foundCalendarTable = false,
                totalRowsParsed = 0,
                matchedRow = null,
                resolvedStatus = ParkingStatus.UNAVAILABLE,
                warnings = emptyList(),
                errorMessage = "${fetchResult.userMessageFr} (${fetchResult.technicalDetail})",
                inspectedFromLiveNetwork = true,
            )

            is FetchHtmlResult.Success -> {
                val parsed = parser.parse(fetchResult.html, targetDate)
                val matched = parser.findStatusForDate(parsed.rows, targetDate)
                val resolved = when {
                    matched != null -> matched.status
                    !inSeason -> ParkingStatus.OFF_SEASON
                    else -> ParkingStatus.UNAVAILABLE
                }
                log(
                    "INFO",
                    "DIAG",
                    "Inspection manuelle ($targetDate) : ${resolved.officialCodeLabel} (${parsed.rows.size} lignes).",
                )
                DiagnosticInspectionResult(
                    requestedDate = targetDate,
                    inWinterSeason = inSeason,
                    foundCalendarTable = parsed.foundCalendarTable,
                    totalRowsParsed = parsed.rows.size,
                    matchedRow = matched,
                    resolvedStatus = resolved,
                    warnings = parsed.warnings,
                    inspectedFromLiveNetwork = true,
                )
            }
        }
    }

    suspend fun log(level: String, source: String, message: String) {
        try {
            diagnosticLogDao.insert(
                DiagnosticLogEntity(
                    timestampEpochMillis = System.currentTimeMillis(),
                    level = level,
                    source = source,
                    message = message,
                ),
            )
            diagnosticLogDao.trimToLatest(200)
        } catch (_: Exception) {
            // Avoid failing core flows if logging fails
        }
    }

    suspend fun clearDiagnosticLogs() {
        diagnosticLogDao.clearAll()
    }

    private suspend fun safeNotifyWidgets() {
        try {
            onDataUpdated()
        } catch (_: Exception) {
            // Widget update errors must not break repository operations
        }
    }
}
