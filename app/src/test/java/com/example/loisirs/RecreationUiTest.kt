package com.example.loisirs

import androidx.compose.runtime.*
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

    @Test fun findStarFilterAndExpand() {
        val board = Board(Snapshot(FacilityParser.parse(Sport.ICE, sample), 1L), loading = false)
        rule.setContent {
            var favorites by remember { mutableStateOf(emptySet<String>()) }
            StationnementBlainvilleTheme(themeMode = AppThemeMode.DARK) {
                RecreationScreen(Sport.ICE, board, favorites, {}, {}, whenOpen) { favorites = setOf(it) }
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

    @Test fun searchAndChangeSportInLightMode() {
        val board = Board(Snapshot(FacilityParser.parse(Sport.ICE, sample), 1L), loading = false, failed = true)
        var chosen = Sport.ICE
        rule.setContent {
            StationnementBlainvilleTheme(themeMode = AppThemeMode.LIGHT) {
                RecreationScreen(Sport.ICE, board, emptySet(), { chosen = it }, {}, whenOpen) {}
            }
        }
        rule.onNodeWithText("Réessayer").assertIsDisplayed()
        rule.onNodeWithContentDescription("Rechercher").performClick()
        rule.onNodeWithTag("facility_search").performTextInput("equestre")
        rule.onNodeWithText("Parc Est").assertDoesNotExist()
        rule.onNodeWithText("Parc équestre").assertIsDisplayed()
        rule.onNodeWithText("Baseball").performClick()
        rule.runOnIdle { assertEquals(Sport.BALL, chosen) }
    }

    @Test fun mapZoomAndParkSheetWithoutNetwork() {
        val board = Board(Snapshot(FacilityParser.parse(Sport.ICE, sample), 1L), loading = false)
        rule.setContent {
            StationnementBlainvilleTheme(themeMode = AppThemeMode.DARK) {
                RecreationScreen(Sport.ICE, board, emptySet(), {}, {}, whenOpen) {}
            }
        }
        rule.onNodeWithText("Carte").performClick()
        rule.onNodeWithTag("park_map").assertIsDisplayed()
        rule.onNodeWithContentDescription("Agrandir la carte").performClick()
        rule.onNodeWithContentDescription("Voir tous les parcs").performClick()
        rule.onNodeWithTag("pin_parc equestre").performClick()
        rule.onNodeWithTag("park_details").assertIsDisplayed()
        rule.onNodeWithText("Avec bandes").assertExists()
        rule.onNodeWithText("Anneau de glace").assertExists()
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
                RecreationScreen(Sport.ICE, board, emptySet(), {}, {}, whenOpen) {}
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
                RecreationScreen(Sport.ICE, board, emptySet(), {}, { refreshes++ }, whenOpen) {}
            }
        }
        rule.onNodeWithTag("pull_parks").performTouchInput { swipeDown() }
        rule.runOnIdle { assertEquals(1, refreshes) }
    }

    @Test fun offlineCachePersistenceAndIsolation() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<StationnementApplication>()
        assertFalse(app.container.preferencesRepository.getPreferences().notificationsEnabled)
        assertFalse(app.container.preferencesRepository.getPreferences().autoUpdateChecksEnabled)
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
    }
}
