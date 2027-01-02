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
)

// One owner for the UI and WorkManager. Publish the directory immediately, independently of the KML files.
internal class ExplorerRepository(
    context: Context, client: OkHttpClient,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    val places = PlacesStore(context, client)
    val facilities = FacilityStore(context, client)
    private val layers = LayerStore(context, client)
    private val mapLock = Mutex()
    private val current = MutableStateFlow(MapStatus())
    val map = current.asStateFlow()

    private val locks = Sport.entries.associateWith { Mutex() }
    private val boards = Sport.entries.associateWith { MutableStateFlow(Board(loading = false)) }
    fun board(sport: Sport) = boards.getValue(sport).asStateFlow()

    suspend fun refreshMap(manual: Boolean = false, foreground: Boolean = true): Boolean = withContext(Dispatchers.IO) {
        mapLock.withLock {
            val now = clock()
            val saved = current.value.directory ?: places.local()
            current.value = current.value.copy(directory = saved)
            val previous = current.value.layers ?: layers.local()
            current.value = current.value.copy(layers = previous)
            val checkLayers = manual || current.value.layersFailed || !checkedToday(previous.checked, now) ||
                !previous.matches(saved.sources)
            val checkPlaces = checkLayers || current.value.placesFailed || !checkedToday(saved.checked, now) ||
                (foreground && now - saved.checked >= 3_600_000L)
            if (!checkPlaces) return@withLock true
            current.value = current.value.copy(loading = true, placesFailed = false)
            try {
                val fresh = places.refresh()
                current.value = current.value.copy(directory = fresh, loading = false)
                if (checkLayers || fresh.sources != saved.sources) {
                    current.value = current.value.copy(checkingLayers = true, layersFailed = false)
                    val update = layers.refresh(previous, fresh.sources, clock())
                    current.value = current.value.copy(layers = update)
                }
                true
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                current.value = current.value.copy(placesFailed = current.value.loading,
                    layersFailed = checkLayers || current.value.checkingLayers)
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

    suspend fun daily(): Boolean {
        var complete = refreshMap(foreground = false)
        // A temporarily unavailable bulletin must not block the other sport.
        for (sport in Sport.entries) if (!refreshSport(sport, daily = true)) complete = false
        return complete
    }
}
