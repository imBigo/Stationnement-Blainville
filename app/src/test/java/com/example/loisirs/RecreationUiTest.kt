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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xxhdpi")
class RecreationUiTest {
    @get:Rule val rule = createComposeRule()

    private val sample = """
        <ul class="drawers plus">
        <li id="rubriqueparc-hiver"><div class="toggle">
          <h5>Anneau de glace</h5><h4>Parc équestre</h4><p class="etat">Ouvert</p></div>
          <div class="drawer"><div class="dynamic"><p>12, rue Exemple</p>
          <h4>Horaire</h4><ul><li>9 h à 22 h</li></ul></div></div></li>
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
                RecreationScreen(Sport.ICE, board, favorites, {}, {}) { favorites = setOf(it) }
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
        rule.onNodeWithText("9 h à 22 h").assertExists()
    }

    @Test fun searchAndChangeSportInLightMode() {
        val board = Board(Snapshot(FacilityParser.parse(Sport.ICE, sample), 1L), loading = false, failed = true)
        var chosen = Sport.ICE
        rule.setContent {
            StationnementBlainvilleTheme(themeMode = AppThemeMode.LIGHT) {
                RecreationScreen(Sport.ICE, board, emptySet(), { chosen = it }, {}, {})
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
