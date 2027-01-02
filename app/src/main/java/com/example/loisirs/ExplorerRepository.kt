package com.example.loisirs

import android.content.Context
import com.example.domain.BlainvilleTimeRules
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.time.Instant

// Compare local dates, not 24 h intervals. This also handles both daylight-saving transitions.
internal fun checkedToday(checked: Long, now: Long): Boolean {
    fun date(time: Long) = Instant.ofEpochMilli(time).atZone(BlainvilleTimeRules.BLAINVILLE_ZONE).toLocalDate()
    return checked in 1L..now && date(checked) == date(now)
}

internal data class MapStatus(
    val directory: Directory? = null,
    val layers: LayerSnapshot? = null,
    val loading: Boolean = false,
    val checkingLayers: Boolean = false,
    val placesFailed: Boolean = false,
    val layersFailed: Boolean = false,
) {
    val busy get() = loading || checkingLayers
}

// Share the same data and refresh lock between the app, settings and Explorer.
internal class ExplorerRepository(
    context: Context, client: OkHttpClient,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    val places = PlacesStore(context, client)
    val facilities = FacilityStore(context, client)
    private val layers = LayerStore(context, client)
    private val lastOpen = context.getSharedPreferences("explorer_checks", Context.MODE_PRIVATE)
    private val mapLock = Mutex()
    private val openLock = Mutex()
    private val current = MutableStateFlow(MapStatus())
    val map = current.asStateFlow()

    private val locks = Sport.entries.associateWith { Mutex() }
    private val boards = Sport.entries.associateWith { MutableStateFlow(Board(loading = false)) }
    fun board(sport: Sport) = boards.getValue(sport).asStateFlow()

    // Called only from the visible activity. Background parking jobs must not trigger a city sync.
    suspend fun onAppOpen() = withContext(Dispatchers.IO) {
        openLock.withLock {
            val now = clock()
            val alreadyTried = checkedToday(lastOpen.getLong("automatic", 0L), now)
            if (alreadyTried) {
                // A cold launch still needs to hydrate the UI, even after a previous failed attempt.
                mapLock.withLock {
                    if (current.value.layers == null) {
                        val saved = places.local()
                        val previous = layers.local()
                        current.value = MapStatus(saved, previous,
                            placesFailed = !checkedToday(saved.checked, now),
                            layersFailed = !checkedToday(previous.checked, now) || !previous.matches(saved.sources))
                    }
                }
                return@withLock
            }
            lastOpen.edit().putLong("automatic", now).commit()
            refreshMap()
            for (sport in Sport.entries) refreshSport(sport, daily = true)
        }
    }

    // The arrow and pull gesture in Lieux refresh just the catalogue. Settings always checks all sources.
    suspend fun refreshMap(placesOnly: Boolean = false): Boolean = withContext(Dispatchers.IO) {
        mapLock.withLock {
            val saved = current.value.directory ?: places.local()
            val previous = current.value.layers ?: layers.local()
            current.value = current.value.copy(directory = saved, layers = previous,
                loading = true, placesFailed = false, layersFailed = placesOnly && current.value.layersFailed)
            try {
                val fresh = places.refresh()
                val checkPaths = !placesOnly || !previous.matches(fresh.sources)
                current.value = current.value.copy(directory = fresh, loading = false, checkingLayers = checkPaths)
                if (checkPaths) {
                    val update = layers.refresh(previous, fresh.sources, clock())
                    current.value = current.value.copy(layers = update, layersFailed = false)
                }
                true
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                current.value = current.value.copy(placesFailed = current.value.loading,
                    layersFailed = !placesOnly || current.value.checkingLayers || current.value.layersFailed)
                false
            } finally {
                current.value = current.value.copy(loading = false, checkingLayers = false)
            }
        }
    }

    suspend fun refreshSport(sport: Sport, daily: Boolean = false): Boolean = withContext(Dispatchers.IO) {
        val board = boards.getValue(sport)
        val started = clock()
        locks.getValue(sport).withLock {
            val previous = board.value.snapshot ?: facilities.cache(sport)
            if (previous != null && !board.value.failed &&
                (daily && checkedToday(previous.checkedAt, clock()) || previous.checkedAt in started..clock())) {
                board.value = Board(previous, loading = false)
                return@withLock true
            }
            board.value = Board(previous)
            try {
                board.value = Board(facilities.refresh(sport), loading = false)
                true
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                board.value = Board(previous, loading = false, failed = true)
                false
            } finally {
                if (board.value.loading) board.value = board.value.copy(loading = false)
            }
        }
    }
}
