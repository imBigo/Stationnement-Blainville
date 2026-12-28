package com.example

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.PreferencesRepository
import com.example.data.network.FetchHtmlResult
import com.example.data.network.MunicipalHtmlFetcher
import com.example.data.parser.BlainvilleHtmlParser
import com.example.data.repository.ParkingRepository
import com.example.domain.BlainvilleTimeRules
import com.example.domain.ParkingStatus
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException
import java.time.LocalDate
import java.time.ZonedDateTime

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ParkingRepositoryRobolectricTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var db: AppDatabase
    private val blainvilleZone = BlainvilleTimeRules.BLAINVILLE_ZONE

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun createPrefs(scope: TestScope, name: String): PreferencesRepository {
        val ds = PreferenceDataStoreFactory.create(
            scope = scope.backgroundScope,
            produceFile = { File(tempFolder.root, "$name.preferences_pb") },
        )
        return PreferencesRepository(ds)
    }

    @Test
    fun `brief connection loss followed by a published night returns the correct status`() = runTest {
        val prefs = createPrefs(this, "reconnect")
        val start = ZonedDateTime.of(2026, 12, 28, 17, 2, 0, 0, blainvilleZone)
        val target = LocalDate.of(2026, 12, 29)
        var attempts = 0
        val fetcher = object : MunicipalHtmlFetcher {
            override suspend fun fetchOvernightParkingHtml(): FetchHtmlResult {
                attempts++
                if (attempts < 3) return FetchHtmlResult.Failure(
                    "Connexion indisponible", "UnknownHostException", isConnectionFailure = true,
                )
                return FetchHtmlResult.Success(
                    """<table><tr><th>Date</th><th>Stationnement</th></tr>
                       <tr><td>29 décembre 2026</td><td>Interdit</td></tr></table>""",
                    200, start.plusSeconds(30).toInstant().toEpochMilli(),
                )
            }
        }
        val repo = ParkingRepository(fetcher, BlainvilleHtmlParser(), db.parkingDao(), db.diagnosticLogDao(), prefs)
        var time = start
        repeat(2) { retry ->
            val outcome = repo.refreshFromOfficialSource("WORKER", now = time)
            assertFalse(outcome.confirmedForTargetNight)
            assertTrue(outcome.resolvedState.isConnectionFailure)
            time = requireNotNull(BlainvilleTimeRules.nextConnectionRetry(time, target, retry))
        }
        assertEquals(start.plusSeconds(30), time)
        val recovered = repo.refreshFromOfficialSource("RETRY", now = time)
        assertTrue(recovered.confirmedForTargetNight)
        assertEquals(ParkingStatus.PROHIBITED, recovered.resolvedState.status)
        assertEquals(target, recovered.resolvedState.targetDate)
        assertTrue(prefs.getPreferences().lastErrorMessage == null)
    }

    @Test
    fun `network failure records error and never presents expired status as current`() = runTest {
        val prefsRepo = createPrefs(this, "net_fail")
        val failingFetcher = object : MunicipalHtmlFetcher {
            override suspend fun fetchOvernightParkingHtml(): FetchHtmlResult =
                FetchHtmlResult.Failure(
                    userMessageFr = "Impossible de joindre le site de la Ville.",
                    technicalDetail = "SocketTimeoutException",
                    cause = IOException("timeout"),
                )
        }

        // Seed yesterday's status (Dec 22) in Room
        db.parkingDao().upsert(
            com.example.data.local.ParkingRecordEntity(
                dateIso = "2026-12-22",
                status = ParkingStatus.AUTHORIZED_EVEN.name,
                rawStatusText = "Autorisé du côté des adresses paires",
                rawDateText = "22 décembre 2026",
                updatedAtEpochMillis = 1000L,
            ),
        )

        var widgetUpdateCalls = 0
        val repo = ParkingRepository(
            htmlFetcher = failingFetcher,
            parser = BlainvilleHtmlParser(),
            parkingDao = db.parkingDao(),
            diagnosticLogDao = db.diagnosticLogDao(),
            preferencesRepository = prefsRepo,
            onDataUpdated = { widgetUpdateCalls++ },
        )

        // Now it is Dec 22 at 19:15 -> target night is Dec 23!
        val now = ZonedDateTime.of(2026, 12, 22, 19, 15, 0, 0, blainvilleZone)
        val outcome = repo.refreshFromOfficialSource(source = "TEST", forceNetwork = true, now = now)

        assertFalse(outcome.networkSucceeded)
        assertFalse(outcome.confirmedForTargetNight)
        assertEquals(LocalDate.of(2026, 12, 23), outcome.resolvedState.targetDate)
        // Must NOT reuse Dec 22's AUTHORIZED_EVEN status!
        assertEquals(ParkingStatus.UNAVAILABLE, outcome.resolvedState.status)
        assertEquals(1, widgetUpdateCalls)
        assertTrue(prefsRepo.getPreferences().lastErrorMessage?.contains("Impossible") == true)
    }

    @Test
    fun `successful refresh stores all rows, resolves exact night, and updates widgets`() = runTest {
        val prefsRepo = createPrefs(this, "net_ok")
        val html = """
            <html><body>
              <h2>Calendrier récapitulatif</h2>
              <table>
                <tr><th>Date</th><th>Statut</th></tr>
                <tr><td>23 décembre 2026</td><td>Autorisé du côté des adresses impaires</td></tr>
                <tr><td>22 décembre 2026</td><td>Autorisé du côté des adresses paires</td></tr>
              </table>
            </body></html>
        """.trimIndent()

        val successFetcher = object : MunicipalHtmlFetcher {
            override suspend fun fetchOvernightParkingHtml(): FetchHtmlResult =
                FetchHtmlResult.Success(html = html, httpCode = 200, fetchedAtEpochMillis = 123456789L)
        }

        var widgetUpdates = 0
        val repo = ParkingRepository(
            htmlFetcher = successFetcher,
            parser = BlainvilleHtmlParser(),
            parkingDao = db.parkingDao(),
            diagnosticLogDao = db.diagnosticLogDao(),
            preferencesRepository = prefsRepo,
            onDataUpdated = { widgetUpdates++ },
        )

        val now = ZonedDateTime.of(2026, 12, 22, 17, 5, 0, 0, blainvilleZone)
        val outcome = repo.refreshFromOfficialSource(source = "TEST", forceNetwork = true, now = now)

        assertTrue(outcome.networkSucceeded)
        assertTrue(outcome.confirmedForTargetNight)
        assertEquals(2, outcome.rowsStoredCount)
        assertEquals(ParkingStatus.AUTHORIZED_ODD, outcome.resolvedState.status)
        assertEquals("Autorisé du côté des adresses impaires", outcome.resolvedState.rawMunicipalText)
        assertEquals(1, widgetUpdates)

        // Diagnostics inspection does not crash and extracts target date accurately
        val diag = repo.inspectDateForDiagnostics(LocalDate.of(2026, 12, 22), fetchLive = true)
        assertTrue(diag.foundCalendarTable)
        assertEquals(ParkingStatus.AUTHORIZED_EVEN, diag.resolvedStatus)
    }
}
