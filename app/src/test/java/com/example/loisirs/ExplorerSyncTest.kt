package com.example.loisirs

import androidx.test.core.app.ApplicationProvider
import com.example.StationnementApplication
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.Instant
import java.util.concurrent.CopyOnWriteArrayList

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExplorerSyncTest {
    private val app get() = ApplicationProvider.getApplicationContext<StationnementApplication>()
    private val calls = CopyOnWriteArrayList<Request>()
    private val empty = OkHttpClient()
    private val original by lazy { LayerStore(app, empty).local() }
    private val catalogue by lazy {
        val json = app.assets.open("lieux.json").bufferedReader().use { JSONObject(it.readText()) }
        val rows = json.getJSONObject("data").getJSONArray("pois")
        for ((id, part) in original.parts) {
            val row = JSONObject().put("kml", part.url)
            val kind = CycleKind.entries.singleOrNull { it.id == id }
            if (kind == null) {
                row.put("nom", "District " + id + " – " + part.rows.split('\t')[1])
                    .put("categoriesID", JSONArray().put(0).put(67))
            } else {
                row.put("slug", kind.label.normalized().replace(' ', '-'))
                    .put("categoriesID", JSONObject().put("0", 94).put("2", id))
            }
            rows.put(row)
        }
        json.toString()
    }
    private val line = """<kml xmlns="http://www.opengis.net/kml/2.2"><Document><LineString>
        <coordinates>-73.89,45.68,0.0 -73.89,45.68,0.0
        -73.885,45.69,0</coordinates></LineString></Document></kml>"""
    private val district = """<kml><Polygon><outerBoundaryIs><LinearRing><coordinates>
        -73.86,45.65 -73.84,45.65 -73.84,45.68 -73.86,45.68 -73.86,45.65
        </coordinates></LinearRing></outerBoundaryIs></Polygon></kml>"""

    private fun client(reply: (Request) -> String?) = OkHttpClient.Builder().addInterceptor { chain ->
        val req = chain.request()
        calls.add(req)
        val body = reply(req)
        Response.Builder().protocol(Protocol.HTTP_1_1).request(req)
            .code(if (body == null) 304 else 200).message("OK")
            .header("ETag", "\"v2\"").body(body.orEmpty().toResponseBody()).build()
    }.build()

    @Test fun dayBoundaryUsesBlainvilleEvenInSummer() {
        fun at(text: String) = Instant.parse(text).toEpochMilli()
        val winter = at("2027-01-02T04:59:59Z")
        val summer = at("2027-07-02T03:59:59Z")
        for (t in listOf(winter, summer)) {
            assertTrue(checkedToday(t - 60000, t))
            assertFalse(checkedToday(t, t + 1000))
            assertFalse(checkedToday(t + 1, t))
            assertFalse(checkedToday(0, t))
        }
    }

    @Test fun catalogAcceptsOnlyCompleteMunicipalSources() {
        val sources = LayerSource.fromCatalog(catalogue)
        assertEquals(18, sources.size)
        assertTrue(original.matches(sources))
        val bad = JSONObject(catalogue)
        val rows = bad.getJSONObject("data").getJSONArray("pois")
        val row = rows.getJSONObject(rows.length() - 1)
        for (path in listOf("https://example.com/data.kml", "https://blainville.ca/storage/app/uploads/public/a/../outside.kml")) {
            row.put("kml", path)
            assertTrue(LayerSource.fromCatalog(bad.toString()).isEmpty())
        }
        rows.remove(rows.length() - 1)
        assertTrue(LayerSource.fromCatalog(bad.toString()).isEmpty())
        val root = System.getenv("BL_VILLE") ?: return
        val live = File(root, "pois")
        if (live.exists()) {
            val actual = LayerSource.fromCatalog(live.readText())
            assertEquals(18, actual.size)
            println("Municipal Sources • 12 districts et 6 catégories cyclables reconnues")
            for (source in actual) {
                val kml = File(root, source.url.substringAfterLast('/'))
                if (kml.exists()) {
                    val paths = MunicipalKml.rows(source, kml.readText()).lines()
                    println("Municipal KML • " + source.id + " • " + paths.size + " tracés")
                    assertTrue(paths.isNotEmpty())
                }
            }
        }
    }

    private fun normalReply(req: Request): String? = when (req.url.toString()) {
        PlacesParser.URL -> catalogue
        Sport.ICE.url -> bulletin("Patinoire avec bandes")
        Sport.BALL.url -> bulletin("Terrain naturel")
        else -> null
    }

    @Test fun sameDayAndConcurrentVisitsReuseTheVerifiedCopy() = runBlocking {
        val http = client(::normalReply)
        val repo = ExplorerRepository(app, http)
        List(3) { async { repo.onAppOpen() } }.awaitAll()
        assertEquals(21, calls.size)
        val paths = calls.filter { it.url.encodedPath.endsWith(".kml") }
        assertEquals(18, paths.size)
        assertTrue(paths.all { !it.header("If-None-Match").isNullOrBlank() })
        val previous = repo.map.value.layers!!
        assertEquals(178, previous.data.sections.size)
        assertTrue(previous.checked > 0)
        repeat(3) { assertTrue(repo.refreshMap()) }
        assertEquals(21 + 3 * 19, calls.size)
        assertSame(previous.data, repo.map.value.layers!!.data)
        val next = ExplorerRepository(app, http)
        next.onAppOpen()
        assertEquals(21 + 3 * 19, calls.size)
        assertEquals(previous.parts, next.map.value.layers!!.parts)
        calls.clear()
        assertTrue(next.refreshMap(placesOnly = true))
        assertEquals(listOf(PlacesParser.URL), calls.map { it.url.toString() })
    }

    @Test fun autoChecksOnceAcrossProcessRestartsAndAgainAtLocalMidnight() = runBlocking {
        var now = Instant.parse("2027-07-02T04:01:00Z").toEpochMilli()
        val http = client(::normalReply)
        fun count() = calls.count { it.url.toString() == PlacesParser.URL }
        val repo = ExplorerRepository(app, http) { now }
        repo.onAppOpen()
        now = Instant.parse("2027-07-03T03:59:59Z").toEpochMilli()
        repo.onAppOpen()
        ExplorerRepository(app, http) { now }.onAppOpen()
        assertEquals(1, count())
        now += 1000
        repo.onAppOpen()
        repo.onAppOpen()
        assertEquals(2, count())
    }

    @Test fun offlineLaunchDoesNotLoopAndSettingsCanRetryImmediately() = runBlocking {
        var offline = true
        val http = client { req -> if (offline) throw java.io.IOException("hors ligne") else normalReply(req) }
        val repo = ExplorerRepository(app, http)
        repo.onAppOpen()
        assertTrue(repo.map.value.placesFailed)
        assertEquals(103, repo.map.value.directory!!.places.size)
        assertEquals(178, repo.map.value.layers!!.data.sections.size)
        calls.clear()
        offline = false
        val next = ExplorerRepository(app, http)
        next.onAppOpen()
        assertTrue(calls.isEmpty())
        assertTrue(next.map.value.layersFailed)
        assertTrue(next.refreshMap())
        assertFalse(next.map.value.layersFailed)
        assertFalse(next.map.value.placesFailed)
        assertEquals(19, calls.size)
    }

    @Test fun changedDistrictAndRoutePersistAndFailedDownloadPreservesBoth() = runBlocking {
        val routeUrl = original.parts.getValue(97).url
        val districtUrl = original.parts.getValue(4).url
        var fail = false
        val http = client { req ->
            when (req.url.toString()) {
                PlacesParser.URL -> catalogue
                routeUrl -> if (fail) line.replace("45.69", "1.0") else line
                districtUrl -> district
                else -> null
            }
        }
        val repo = ExplorerRepository(app, http)
        repo.places.favorites = setOf("18")
        assertTrue(repo.refreshMap())
        val verified = repo.map.value.layers!!
        assertEquals(2, verified.data.sections.single { it.kind == CycleKind.PATH }.points.size)
        val d = verified.data.districts.single { it.number == 4 }
        assertEquals(5, d.boundary.size)
        assertTrue(d.label.inside(d.boundary))
        assertEquals("\"v2\"", verified.parts.getValue(97).tag)
        fail = true
        assertFalse(repo.refreshMap())
        assertEquals("\"v2\"", calls.last { it.url.toString() == routeUrl }.header("If-None-Match"))
        assertTrue(repo.map.value.layersFailed)
        assertFalse(repo.map.value.placesFailed)
        assertSame(verified, repo.map.value.layers)
        val saved = LayerStore(app, http).local()
        assertEquals(verified.checked, saved.checked)
        assertEquals(verified.parts, saved.parts)
        assertEquals(setOf("18"), repo.places.favorites)
    }

    @Test fun newFileCannotReuseOldTagAndInvalidGeometryIsRejected() = runBlocking {
        val source = LayerSource.fromCatalog(catalogue)
        val changed = source.map { if (it.id == 95) it.copy(url = it.url.substringBeforeLast('/') + "/changed.kml") else it }
        val http = client { if (it.url.encodedPath.endsWith("/changed.kml")) line else null }
        val result = LayerStore(app, http).refresh(original, changed, System.currentTimeMillis())
        assertNull(calls.single { it.url.encodedPath.endsWith("/changed.kml") }.header("If-None-Match"))
        assertTrue(result.matches(changed))
        for (bad in listOf("<html/>", district.replaceFirst("45.65", "45.64"), "<!DOCTYPE kml>" + district,
            district.replace("-73.86", "NaN"), line)) {
            assertTrue(runCatching { MunicipalKml.rows(source.first(), bad) }.isFailure)
        }
    }

    @Test fun oneUnavailableBulletinDoesNotBlockTheMapOrOtherSport() = runBlocking {
        var unavailable = true
        val http = client { req ->
            when (req.url.toString()) {
                PlacesParser.URL -> catalogue
                Sport.ICE.url -> if (unavailable) "<html/>" else bulletin("Patinoire avec bandes")
                Sport.BALL.url -> bulletin("Terrain naturel")
                else -> null
            }
        }
        val repo = ExplorerRepository(app, http)
        repo.onAppOpen()
        assertTrue(repo.board(Sport.ICE).value.failed)
        assertNotNull(repo.board(Sport.BALL).value.snapshot)
        assertTrue(repo.map.value.layers!!.checked > 0)
        calls.clear()
        unavailable = false
        assertTrue(repo.refreshSport(Sport.ICE))
        assertEquals(listOf(Sport.ICE.url), calls.map { it.url.toString() })
        calls.clear()
        repo.onAppOpen()
        assertTrue(calls.isEmpty())
        val point = ParkPoint(45.68, -73.91)
        val directory = Directory(listOf(Place(listOf(CityPoint(18, "Parc", "blainville", point, setOf(1))))))
        val fresh = repo.board(Sport.ICE).value.snapshot!!.report.locatedIn(directory)
        assertEquals(point, fresh.facilities.single().point)
    }

    private fun bulletin(kind: String) = """<ul class="drawers"><li>
        <div class="toggle"><h5>$kind</h5><h4>Parc</h4></div>
        <div class="drawer"><div class="dynamic"><a class="carte" href="/carte-interactive/blainville">Carte</a></div></div>
        </li></ul>"""
}
