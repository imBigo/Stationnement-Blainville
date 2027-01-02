package com.example.loisirs

import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.asImageBitmap
import org.robolectric.annotation.GraphicsMode
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import com.example.StationnementApplication
import com.example.domain.AppThemeMode
import com.example.ui.theme.StationnementBlainvilleTheme
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.time.LocalDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xxhdpi")
class RecreationUiTest {
    @get:Rule val rule = createComposeRule()

    private val whenOpen = LocalDateTime.parse("2026-12-29T11:30")
    private val sample = """
        <ul class="drawers plus">
        <li id="rubriqueparc-hiver"><div class="toggle">
          <h5>Anneau de glace</h5><h4>Parc équestre</h4><p class="etat">Ouvert</p></div>
          <div class="drawer"><div class="dynamic"><p>12, rue Exemple</p>
          <a class="carte" href="/carte-interactive/parc-equestre">Voir</a>
          <h4>Horaire</h4><ul><li>16 h 30 à 22 h</li></ul>
          <h4>Horaire des Fêtes</h4><ul><li>28 décembre : 9 h à 16 h</li><li>29 décembre : 9 h à 22 h</li></ul></div></div></li>
        <li id="rubriqueparc-hiver-2"><div class="toggle">
          <h5>Patinoire avec bandes</h5><h4>Parc équestre</h4><p class="etat">Fermé</p></div></li>
        <li id="rubriqueparc-est"><div class="toggle">
          <h5>Patinoire sans bandes</h5><h4>Parc Est</h4><p class="etat">Fermé</p></div></li>
        </ul>"""

    @Test fun newFavoriteMovesThroughAnIntermediatePositionThenSettles() {
        val board = Board(Snapshot(FacilityParser.parse(Sport.ICE, sample), 1L), loading = false)
        rule.setContent {
            var favorites by remember { mutableStateOf(emptySet<String>()) }
            StationnementBlainvilleTheme(themeMode = AppThemeMode.DARK) {
                RecreationScreen(Sport.ICE, board, favorites, {}, whenOpen) {
                    favorites = if (it in favorites) favorites - it else favorites + it
                }
            }
        }
        val first = rule.onNodeWithTag("star_parc equestre")
        val moving = rule.onNodeWithTag("star_parc est")
        val destination = first.fetchSemanticsNode().boundsInRoot.top
        val start = moving.fetchSemanticsNode().boundsInRoot.top
        assertTrue(start > destination)
        rule.mainClock.autoAdvance = false
        try {
            moving.performClick()
            // A lazy item starts moving after layout. Let Android place the rows
            // between frames rather than advancing the clock in one batch.
            val positions = List(24) {
                rule.mainClock.advanceTimeByFrame()
                rule.waitForIdle()
                moving.fetchSemanticsNode().boundsInRoot.top
            }
            val between = positions.filter { it > destination && it < start }
            assertTrue("Expected smooth movement from $start to $destination, got $positions",
                between.distinct().size >= 3 && positions.zipWithNext().all { (a, b) -> b <= a + 1f })
            assertEquals(destination, positions.last(), 1f)
            moving.assertContentDescriptionEquals("Retirer Parc Est des favoris")
        } finally {
            rule.mainClock.autoAdvance = true
        }
        moving.performClick()
        assertEquals(start, moving.fetchSemanticsNode().boundsInRoot.top, 1f)
        rule.onNodeWithTag("park_details").assertDoesNotExist()
    }

    @Test fun starringFirstVisibleParkDoesNotJumpToTheBeginningOfALongList() {
        val parks = (1..15).map { Facility("Parc $it", "Terrain naturel", Condition.OPEN, "",
            "", Sport.BALL.url, null, emptyList()) }
        val board = Board(Snapshot(Report(null, parks), 1L), loading = false)
        rule.setContent {
            var favorites by remember { mutableStateOf(emptySet<String>()) }
            StationnementBlainvilleTheme(themeMode = AppThemeMode.LIGHT) {
                RecreationScreen(Sport.BALL, board, favorites, {}, whenOpen) { favorites = setOf(it) }
            }
        }
        // Index zero is the municipal source. At index seven, park 7 anchors the list.
        rule.onNode(hasScrollToIndexAction()).performScrollToIndex(7)
        val neighbor = rule.onNodeWithTag("star_parc 8")
        val before = neighbor.fetchSemanticsNode().boundsInRoot.top
        rule.onNodeWithTag("star_parc 7").performClick()
        neighbor.assertIsDisplayed()
        assertEquals(before, neighbor.fetchSemanticsNode().boundsInRoot.top, 1f)
        rule.onNodeWithText("Favoris").performClick()
        rule.onNodeWithTag("star_parc 7").assertIsDisplayed()
        neighbor.assertDoesNotExist()
    }

    @Test fun findStarFilterAndExpand() {
        val board = Board(Snapshot(FacilityParser.parse(Sport.ICE, sample), 1L), loading = false)
        rule.setContent {
            var favorites by remember { mutableStateOf(emptySet<String>()) }
            StationnementBlainvilleTheme(themeMode = AppThemeMode.DARK) {
                RecreationScreen(Sport.ICE, board, favorites, {}, whenOpen) { favorites = setOf(it) }
            }
        }
        rule.onNodeWithTag("star_parc equestre").performClick()
        rule.onNodeWithText("Favoris").performClick()
        rule.onNodeWithText("Parc Est").assertDoesNotExist()
        rule.onNodeWithText("Avec bandes").assertIsDisplayed()
        rule.onNodeWithText("Ouvert · 1/3").performClick()
        rule.onNodeWithText("Avec bandes").assertDoesNotExist()
        rule.onNodeWithText("Anneau de glace").performClick()
        rule.onNodeWithText("12, rue Exemple").assertIsDisplayed()
        rule.onNodeWithText("9 h à 22 h").assertIsDisplayed()
        rule.onNodeWithTag("today_hours").assertIsDisplayed()
        rule.onNodeWithText("Avec bandes").assertIsDisplayed()
        rule.onNodeWithText("16 h 30 à 22 h").assertDoesNotExist()
    }

    @Test fun parkNameOpensDetailsButStarAndSpecificSurfacesKeepTheirOwnActions() {
        val board = Board(Snapshot(FacilityParser.parse(Sport.ICE, sample), 1L), loading = false)
        rule.setContent {
            var favorites by remember { mutableStateOf(emptySet<String>()) }
            StationnementBlainvilleTheme(themeMode = AppThemeMode.DARK) {
                RecreationScreen(Sport.ICE, board, favorites, {}, whenOpen) { favorites = setOf(it) }
            }
        }
        rule.onNodeWithTag("star_parc equestre").performTouchInput { click() }
        rule.onNodeWithTag("park_details").assertDoesNotExist()
        rule.onNodeWithText("Parc équestre", useUnmergedTree = true).performTouchInput { click() }
        rule.onNodeWithTag("park_favorite").assertContentDescriptionEquals("Retirer des favoris")
        rule.onNodeWithText("12, rue Exemple").assertIsDisplayed()
        rule.onNodeWithContentDescription("Fermer la fiche").performClick()
        rule.onNodeWithText("Avec bandes").performTouchInput { click() }
        rule.onNodeWithTag("park_details").assertIsDisplayed()
        rule.onNodeWithText("12, rue Exemple").assertDoesNotExist()
        rule.onNodeWithContentDescription("Fermer la fiche").performClick()
        rule.onNodeWithContentDescription("Rechercher").performClick()
        rule.onNodeWithTag("facility_search").performTextInput("avec bandes")
        rule.onNodeWithText("Parc équestre").assertHasClickAction().performClick()
        rule.onNodeWithTag("park_details").assertIsDisplayed()
        rule.onNodeWithText("12, rue Exemple").assertDoesNotExist()
    }

    @Test fun searchAndChangeSportInLightMode() {
        val board = Board(Snapshot(FacilityParser.parse(Sport.ICE, sample), 1L), loading = false, failed = true)
        var chosen = Sport.ICE
        rule.setContent {
            StationnementBlainvilleTheme(themeMode = AppThemeMode.LIGHT) {
                ExplorerScreen(places = {}) { sport, map ->
                    SideEffect { chosen = sport }
                    RecreationScreen(sport, board, emptySet(), {}, whenOpen, mapState = map) {}
                }
            }
        }
        rule.onNodeWithText("Patinoires").performClick()
        rule.onNodeWithText("Réessayer").assertIsDisplayed()
        rule.onNodeWithContentDescription("Rechercher").performClick()
        rule.onNodeWithTag("facility_search").performTextInput("equestre")
        rule.onNodeWithText("Parc Est").assertDoesNotExist()
        rule.onNodeWithText("Parc équestre").assertIsDisplayed()
        rule.onNodeWithText("Baseball").performClick()
        rule.runOnIdle { assertEquals(Sport.BALL, chosen) }
        rule.onNodeWithTag("facility_search").assertDoesNotExist()
        rule.onNodeWithText("Carte").performClick()
        rule.onNodeWithTag("explore_ICE").performClick()
        rule.onNodeWithTag("facility_search").assertTextContains("equestre")
        rule.onNodeWithTag("park_map").assertIsDisplayed()
    }

    @Test fun mapZoomAndParkSheetWithoutNetwork() {
        val board = Board(Snapshot(FacilityParser.parse(Sport.ICE, sample), 1L), loading = false)
        rule.setContent {
            StationnementBlainvilleTheme(themeMode = AppThemeMode.DARK) {
                RecreationScreen(Sport.ICE, board, emptySet(), {}, whenOpen) {}
            }
        }
        rule.onNodeWithText("Carte").performClick()
        rule.onNodeWithTag("park_map").assertIsDisplayed()
        rule.onNodeWithContentDescription("Agrandir la carte").performClick()
        rule.onNodeWithContentDescription("Voir tous les parcs").performClick()
        val marker = rule.onNodeWithTag("pin_parc equestre")
        marker.performTouchInput { doubleClick() }
        rule.mainClock.advanceTimeBy(500)
        rule.onNodeWithTag("park_details").assertDoesNotExist()
        rule.onNodeWithContentDescription("Voir tous les parcs").assertIsEnabled().performClick()
        marker.performClick()
        rule.mainClock.advanceTimeBy(500)
        rule.onNodeWithTag("park_details").assertIsDisplayed()
        rule.onNodeWithText("Avec bandes").assertExists()
        rule.onNodeWithText("Anneau de glace").assertExists()
    }

    private fun testTile() = java.util.Base64.getDecoder().decode(
        "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII="
    ).let { BitmapFactory.decodeByteArray(it, 0, it.size)!!.asImageBitmap() }

    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(sdk = [35], qualifiers = "w360dp-h780dp-xxhdpi")
    @Test fun fastPinchOverMarkerWinsAndRevisitingZoomReusesTiles() {
        checkMarkerZoom(withLayers = false)
    }

    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(sdk = [35], qualifiers = "w360dp-h780dp-xxhdpi")
    @Test fun fastPinchWithRouteVertePreservesMarkerTapsAndCache() {
        checkMarkerZoom(withLayers = true)
    }

    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(sdk = [35], qualifiers = "w360dp-h780dp-xxhdpi")
    @Test fun fastPinchWithDistrictsAndAllRoutesKeepsMarkersAndReusesTiles() {
        checkMarkerZoom(withLayers = true, allLayers = true)
    }

    private fun checkMarkerZoom(withLayers: Boolean, allLayers: Boolean = false) {
        val board = Board(Snapshot(FacilityParser.parse(Sport.ICE, sample), 1L), loading = false)
        val fetched = mutableListOf<Tile>()
        val image = testTile()
        rule.setContent {
            StationnementBlainvilleTheme(themeMode = AppThemeMode.DARK) {
                RecreationScreen(Sport.ICE, board, emptySet(), {}, whenOpen,
                    fetchTile = { tile -> fetched.add(tile); image }) {}
            }
        }
        fun settle() {
            // The subcomposition must lay out the new camera before the 220 ms tile debounce starts.
            repeat(5) {
                rule.mainClock.advanceTimeBy(100)
                rule.waitForIdle()
            }
        }
        rule.onNodeWithText("Carte").performClick()
        if (withLayers) {
            rule.onNodeWithTag("map_layers").performClick()
            if (allLayers) {
                rule.onNodeWithTag("districts_switch").performClick()
                rule.onNodeWithTag("cycles_all").performScrollTo().performClick()
            } else {
                rule.onNodeWithTag("cycle_98").performScrollTo().performClick()
            }
            rule.onNodeWithTag("layers_apply").assertIsEnabled().performClick()
            rule.onNodeWithTag("municipal_layers").assertIsDisplayed()
        }
        settle()
        fun zoom() = rule.onNodeWithTag("map_viewport").fetchSemanticsNode()
            .config[SemanticsProperties.StateDescription].split(" ")[1].toInt()
        val startingZoom = zoom()
        val initial = fetched.toList()
        assertTrue(initial.isNotEmpty())
        val marker = rule.onNodeWithTag("pin_parc equestre")
        val reset = rule.onNodeWithContentDescription("Voir tous les parcs")
        reset.assertIsNotEnabled()
        // First finger on the clickable pin, then a quick pinch out.
        marker.performTouchInput {
            down(0, center)
            down(1, center + Offset(width * 0.8f, 0f))
            moveTo(1, center + Offset(width * 1.6f, 0f), 22L)
            up(1)
            up(0)
        }
        settle()
        rule.onNodeWithTag("park_details").assertDoesNotExist()
        reset.assertIsEnabled()
        assertEquals("Pinch must double the map scale", startingZoom + 1, zoom())
        assertTrue("Before pinch: $initial, after: $fetched", fetched.any { it.zoom > initial.first().zoom })
        val countAfterZoom = fetched.size
        reset.performClick()
        settle()
        assertEquals(startingZoom, zoom())
        assertEquals(countAfterZoom, fetched.size)
        // The second finger can also land on the marker without opening its sheet.
        marker.performTouchInput {
            down(0, center + Offset(width * 0.8f, 0f))
            down(1, center)
            moveTo(0, center + Offset(width * 1.6f, 0f), 22L)
            up(0)
            up(1)
        }
        settle()
        rule.onNodeWithTag("park_details").assertDoesNotExist()
        reset.assertIsEnabled()
        assertEquals(startingZoom + 1, zoom())
        assertEquals(countAfterZoom, fetched.size)
        marker.performClick()
        settle()
        rule.onNodeWithTag("park_details").assertIsDisplayed()
    }

    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(sdk = [35])
    @Test fun decodedTileBufferEvictsTheLeastRecentlyViewedTile() {
        val image = testTile()
        val buffer = TileBuffer(capacity = 2)
        val (one, two, three) = (1..3).map { Tile(12, it, 1412) }
        buffer.put(one, image, listOf(one))
        buffer.put(two, image, listOf(two))
        buffer.touch(listOf(one))
        buffer.put(three, image, listOf(three))
        assertEquals(setOf(one, three), buffer.images.keys.toSet())
    }

    @Test fun sharedHoursAppearOnceAndAllSurfacesRemainAccessible() {
        val address = "38, 84e Avenue Est"
        val common = listOf(Hours("Horaire", listOf("La semaine : 16 h 30 à 22 h")),
            Hours("Horaire des Fêtes", listOf("28 décembre : 9 h à 22 h", "29 décembre : 9 h à 22 h")))
        val rink = Facility("Parc Chante-Bois", "Patinoire avec bandes", Condition.OPEN, "", address,
            Sport.ICE.url, "https://blainville.ca/carte-interactive/chante-bois", common)
        val other = rink.copy(kind = "Patinoire sans bandes", condition = Condition.CLOSED)
        val report = Report(null, listOf(rink, other)).atTime(whenOpen)
        val board = Board(Snapshot(report, 1L), loading = false)
        rule.setContent {
            StationnementBlainvilleTheme(themeMode = AppThemeMode.DARK) {
                RecreationScreen(Sport.ICE, board, emptySet(), {}, whenOpen) {}
            }
        }
        rule.onNodeWithText("Ouvert · 1/2").performClick()
        rule.onNodeWithText("Avec bandes").performClick()
        rule.onNodeWithText(address).assertIsDisplayed()
        rule.onNodeWithText("Sans bandes").assertIsDisplayed()
        rule.onNodeWithText("Horaire des Fêtes").assertIsDisplayed()
        rule.onNodeWithText("29 décembre").assertIsDisplayed()
        rule.onNodeWithText("Jours passés").assertExists()
        rule.onNodeWithText("Choisis une surface", substring = true).assertDoesNotExist()
        rule.onNode(hasText("Carte") and hasAnyAncestor(hasTestTag("park_details"))).performClick()
        rule.onNodeWithTag("pin_parc chante bois").assertIsDisplayed()
    }

    @Test fun pullAtTopRefreshesOnce() {
        val board = Board(Snapshot(FacilityParser.parse(Sport.ICE, sample), 1L), loading = false)
        var refreshes = 0
        rule.setContent {
            StationnementBlainvilleTheme(themeMode = AppThemeMode.DARK) {
                RecreationScreen(Sport.ICE, board, emptySet(), { refreshes++ }, whenOpen) {}
            }
        }
        rule.onNodeWithTag("pull_parks").performTouchInput { swipeDown() }
        rule.runOnIdle { assertEquals(1, refreshes) }
    }

    @Test fun offlineCachePersistenceAndIsolation() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<StationnementApplication>()
        val prefs = app.container.preferencesRepository
        assertTrue(prefs.getPreferences().notificationsEnabled)
        assertTrue(prefs.getPreferences().autoUpdateChecksEnabled)
        prefs.setNotificationsEnabled(false)
        prefs.setAutoUpdateChecksEnabled(false)
        var body = sample
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(200).message("OK").body(body.toResponseBody()).build()
        }.build()
        val store = FacilityStore(app, http)
        val first = store.refresh(Sport.ICE)
        assertEquals(3, first.report.facilities.size)
        store.favorites = setOf("parc est")
        body = "<html>indisponible</html>"
        try {
            store.refresh(Sport.ICE)
            fail("An error page must not replace the last report")
        } catch (_: IOException) { }
        val next = FacilityStore(app, http)
        assertEquals(first.report, next.cache(Sport.ICE)?.report)
        assertNull(next.cache(Sport.BALL))
        assertEquals(store.favorites, next.favorites)
        assertFalse(prefs.getPreferences().notificationsEnabled)
        assertFalse(prefs.getPreferences().autoUpdateChecksEnabled)
    }

    @Test fun combinedFiltersExplainEmptyFavoritesInListAndMap() {
        val board = Board(Snapshot(FacilityParser.parse(Sport.ICE, sample), 1L), loading = false)
        rule.setContent {
            StationnementBlainvilleTheme(themeMode = AppThemeMode.DARK) {
                RecreationScreen(Sport.ICE, board, emptySet(), {}, whenOpen) {}
            }
        }
        val combined = "Aucun favori ouvert en ce moment."
        rule.onNodeWithText("Favoris").performClick()
        rule.onNodeWithText("Touche l’étoile d’un parc pour l’ajouter à tes favoris.").assertIsDisplayed()
        rule.onNodeWithText("Ouvert · 1/3").performClick()
        rule.onNodeWithText(combined).assertIsDisplayed()
        rule.onNodeWithText("Carte").performClick()
        rule.onNodeWithText(combined).assertIsDisplayed()
        rule.onNodeWithTag("park_map").assertIsDisplayed()
        rule.onNodeWithText("Ouvert · 1/3").performClick()
        rule.onNodeWithText("Aucun parc en favori.").assertIsDisplayed()
        rule.onNodeWithText("Ouvert · 1/3").performClick()
        rule.onNodeWithContentDescription("Rechercher").performClick()
        rule.onNodeWithTag("facility_search").performTextInput("est")
        rule.onNodeWithText("Aucun favori ouvert ne correspond à ta recherche.").assertIsDisplayed()
        rule.onNodeWithText("Tout afficher").performClick()
        rule.onNodeWithTag("map_empty").assertDoesNotExist()
    }

    @Test fun emptyResultsKeepTheMapAndFavoriteBadges() {
        val report = FacilityParser.parse(Sport.ICE, sample)
        val closed = report.copy(facilities = report.facilities.map { it.copy(condition = Condition.CLOSED) })
        val board = Board(Snapshot(closed, 1L), loading = false)
        rule.setContent {
            StationnementBlainvilleTheme(themeMode = AppThemeMode.DARK) {
                RecreationScreen(Sport.ICE, board, setOf("parc equestre"), {}, whenOpen) {}
            }
        }
        rule.onNodeWithText("Liste").assertIsSelected()
        rule.onNodeWithText("Carte").performClick().assertIsSelected()
        rule.onNodeWithContentDescription("Ma position").assertIsDisplayed()
        rule.onNodeWithTag("municipal_outline").assertIsDisplayed()
        rule.onNodeWithText("Favoris").performClick()
        rule.onNodeWithTag("favorite_parc equestre", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithText("Ouvert · 0/3").performClick()
        rule.onNodeWithTag("map_empty").assertIsDisplayed()
        rule.onNodeWithText("Aucun favori ouvert en ce moment.").assertIsDisplayed()
        rule.onNodeWithTag("park_map").assertIsDisplayed()
        rule.onNodeWithTag("pin_parc equestre").assert(
            hasContentDescription("Hors filtre", substring = true))
        rule.onNodeWithText("Tout afficher").performClick()
        rule.onNodeWithTag("map_empty").assertDoesNotExist()
        rule.onNodeWithTag("park_map").assertIsDisplayed()
        rule.onNodeWithText("Légende").assertIsDisplayed().performClick()
        rule.onNodeWithText("Légende de la carte").assertIsDisplayed()
        rule.onNodeWithText("État des parcs").assertIsDisplayed()
        rule.onNodeWithText("1 parc ouvert sur 3").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Limite approximative de Blainville").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Licence de Statistique Canada").assertDoesNotExist()
        rule.onNodeWithText("© contributeurs OpenStreetMap").assertDoesNotExist()
        rule.onNodeWithTag("recreation_legend_header").performTouchInput {
            swipe(center, center + Offset(0f, height * 2f), 300)
        }
        rule.onNodeWithTag("recreation_legend_details").assertDoesNotExist()
        rule.onNodeWithText("© OpenStreetMap").performClick()
        rule.onNodeWithText("Crédits de la carte").assertIsDisplayed()
        rule.onNodeWithText("© contributeurs OpenStreetMap").assertIsDisplayed()
        rule.onNodeWithText("Licence de Statistique Canada").assertIsDisplayed()
        rule.onNodeWithText("État des parcs").assertDoesNotExist()
        rule.onNodeWithContentDescription("Fermer").performClick()
        rule.onNodeWithText("Liste").performClick().assertIsSelected()
    }

    private fun openLongRinkSheet() {
        val hours = listOf(Hours("Horaire des Fêtes", (1..31).map { "$it décembre : 9 h à 22 h" }))
        val rink = FacilityParser.parse(Sport.ICE, sample).facilities.first().copy(hours = hours)
        val board = Board(Snapshot(Report(null, listOf(rink)), 1L), loading = false)
        rule.setContent {
            StationnementBlainvilleTheme(themeMode = AppThemeMode.DARK) {
                RecreationScreen(Sport.ICE, board, emptySet(), {}, whenOpen) {}
            }
        }
        rule.onNodeWithText("Anneau de glace").performClick()
        rule.onNodeWithTag("park_details").assertIsDisplayed()
    }

    @Test fun returningToTopDoesNotDismissUntilANewDeliberatePull() {
        openLongRinkSheet()
        val header = rule.onNodeWithTag("park_header")
        val top = header.fetchSemanticsNode().boundsInRoot.top
        val body = rule.onNodeWithTag("park_scroll")
        fun scrollY() = body.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()
        body.performTouchInput {
            swipe(center, center - Offset(0f, height * 0.26f), 800)
        }
        rule.waitForIdle()
        assertTrue(scrollY() > 0f)
        assertEquals(top, header.fetchSemanticsNode().boundsInRoot.top, 1f)
        // The same swipe continues well beyond the top. It must only scroll.
        body.performTouchInput { swipeDown(durationMillis = 350) }
        rule.waitForIdle()
        assertEquals(0f, scrollY(), 1f)
        assertEquals(top, header.fetchSemanticsNode().boundsInRoot.top, 1f)
        // A short fast pull at the top doesn't qualify, even at high velocity.
        val unit = rule.onNodeWithTag("park_grip").fetchSemanticsNode().boundsInRoot.height
        body.performTouchInput { swipe(center, center + Offset(0f, unit * 2), 60) }
        rule.waitForIdle()
        assertEquals(top, header.fetchSemanticsNode().boundsInRoot.top, 1f)
        body.performTouchInput { swipe(center, center + Offset(0f, unit * 3), 300) }
        rule.onNodeWithTag("park_details").assertDoesNotExist()
    }

    @Test fun titleCanCloseAScrolledRinkSheetWithAShorterPull() {
        openLongRinkSheet()
        val body = rule.onNodeWithTag("park_scroll")
        body.performTouchInput { swipeUp() }
        rule.waitForIdle()
        assertTrue(body.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value() > 0f)
        rule.onNodeWithTag("park_header").performTouchInput {
            swipe(center, center + Offset(0f, height * 1.8f), 250)
        }
        rule.onNodeWithTag("park_details").assertDoesNotExist()
    }

    @Test fun shortReversedAndCancelledPullsStayOpenThenGripCloses() {
        openLongRinkSheet()
        val header = rule.onNodeWithTag("park_header")
        val top = header.fetchSemanticsNode().boundsInRoot.top
        val handle = rule.onNodeWithTag("park_grip")
        handle.performTouchInput { click() }
        handle.performTouchInput { swipe(center, center + Offset(0f, height.toFloat()), 55) }
        rule.waitForIdle()
        assertEquals(top, header.fetchSemanticsNode().boundsInRoot.top, 1f)
        handle.performTouchInput {
            down(center)
            repeat(6) { moveBy(Offset(0f, height * 0.5f)) }
            repeat(5) { moveBy(Offset(0f, -height * 0.5f)) }
            up()
        }
        rule.waitForIdle()
        assertEquals(top, header.fetchSemanticsNode().boundsInRoot.top, 1f)
        handle.performTouchInput {
            down(center)
            moveBy(Offset(0f, height * 3f))
            cancel()
        }
        rule.waitForIdle()
        assertEquals(top, header.fetchSemanticsNode().boundsInRoot.top, 1f)
        handle.performTouchInput {
            val start = Offset(width * 0.12f, center.y)
            swipe(start, start + Offset(0f, height * 2f), 350)
        }
        rule.onNodeWithTag("park_details").assertDoesNotExist()
    }

    @Test fun baseballSheetSeparatesFavoriteAndCloseAndAcceptsBodyPulls() {
        val park = Facility("Parc Blainville", "Terrain naturel", Condition.CLOSED, "",
            "425, 22e Avenue Est", Sport.BALL.url, null, emptyList())
        val board = Board(Snapshot(Report(null, listOf(park)), 1L), loading = false)
        rule.setContent {
            var favorites by remember { mutableStateOf(emptySet<String>()) }
            StationnementBlainvilleTheme(themeMode = AppThemeMode.LIGHT) {
                RecreationScreen(Sport.BALL, board, favorites, {}, whenOpen) {
                    favorites = if (it in favorites) emptySet() else setOf(it)
                }
            }
        }
        rule.onNodeWithText(park.park, useUnmergedTree = true).performTouchInput { click() }
        val star = rule.onNodeWithTag("park_favorite")
        val close = rule.onNodeWithContentDescription("Fermer la fiche")
        val header = rule.onNodeWithTag("park_header").fetchSemanticsNode().boundsInRoot
        assertTrue(star.fetchSemanticsNode().boundsInRoot.center.x < header.left + header.width * 0.2f)
        assertTrue(close.fetchSemanticsNode().boundsInRoot.center.x > header.right - header.width * 0.2f)
        star.performTouchInput { click() }
        star.assertContentDescriptionEquals("Retirer des favoris")
        rule.onNodeWithTag("park_grip").performTouchInput {
            swipe(center, center + Offset(0f, height * 1.25f), 60)
        }
        close.performTouchInput { click() }
        rule.onNodeWithTag("park_details").assertDoesNotExist()
        rule.onNodeWithText(park.shortName).performClick()
        star.assertContentDescriptionEquals("Retirer des favoris")
        val unit = rule.onNodeWithTag("park_grip").fetchSemanticsNode().boundsInRoot.height
        rule.onNodeWithTag("park_scroll").performTouchInput {
            val start = Offset(center.x, height * 0.08f)
            swipe(start, start + Offset(0f, unit * 2.5f), 300)
        }
        rule.onNodeWithTag("park_details").assertDoesNotExist()
    }

    @Test fun municipalOutlineIncludesAllParks() {
        val app = ApplicationProvider.getApplicationContext<StationnementApplication>()
        val ring = municipalOutline(app.resources)
        assertTrue(ring.size > 100)
        val edges = (ring + ring.first()).zipWithNext()
        for (park in parkPoints.values) {
            val p = park.project()
            val crossings = edges.count { (a, b) ->
                (a.y > p.y) != (b.y > p.y) && p.x < a.x + (b.x - a.x) * (p.y - a.y) / (b.y - a.y)
            }
            assertTrue(crossings % 2 == 1)
        }
    }
}
