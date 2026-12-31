package com.example.loisirs

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import org.robolectric.annotation.GraphicsMode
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
import java.io.File
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xxhdpi")
class PlacesTest {
    @get:Rule val rule = createComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<StationnementApplication>()
    private val bundled get() = app.assets.open("lieux.json").bufferedReader().use { it.readText() }
    private val places get() = PlacesParser.parse(bundled)
    private val page = """
        <div id="overlayLocation"><span data-markerId="bibliotheque-paul-mercier-88"></span>
        <div class="info"><p><svg><use xlink:href="map.svg#ico-addresse"></use></svg>1003, rue de la Mairie</p>
        <p><svg><use xlink:href="map.svg#ico-heure"></use></svg>Lundi<br>9 h à 21 h</p></div></div>
    """
    private fun client(reply: () -> String) = OkHttpClient.Builder().addInterceptor { chain ->
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
            .code(200).message("OK").body(reply().toResponseBody()).build()
    }.build()

    @Test fun bundledDirectoryFilterAndGrouping() {
        val all = places
        assertEquals(103, all.size)
        assertEquals(119, all.sumOf { it.sites.size })
        assertEquals(all.size, all.distinctBy { it.mapKey }.size)
        assertTrue(all.all { Camera.covers(it.world) })
        val park = all.single { it.mapTitle == "Parc Blainville" }
        assertEquals(18, park.main.id)
        assertEquals(park.sites.last().directions, park.main.directions)
        val chambery = all.single { it.mapTitle == "Parc de Chambéry" }
        assertNotEquals(chambery.main.directions, chambery.sites.last().directions)
        assertEquals(setOf(18, 244), park.sites.map { it.id }.toSet())
        assertTrue(43 in park.tags && 18 in park.tags)
        assertEquals(park, all.matchingPlaces("patinoire", PlaceTopic.PARK, 43, true, setOf("18")).single())
        assertTrue(all.matchingPlaces("jeux eau", null, null, true, setOf("88")).isEmpty())
        assertEquals(5, all.matchingPlaces("jeux eau", null, null, false, emptySet()).size)
        assertEquals("88", all.matchingPlaces("bibliotheque paul", PlaceTopic.CULTURE,
            null, false, emptySet()).single().mapKey)
        assertEquals("88", all.matchingPlaces("", null, null, false, setOf("88")).first().mapKey)
        for (z in listOf(10.0, 12.5, 15.0, 17.0)) {
            val pins = clusters(all, Camera(park.world, z))
            assertEquals(all.size, pins.sumOf { it.size })
            assertEquals(all.toSet(), pins.flatten().toSet())
        }
    }

    @Test fun liveCityCatalogueWhenAvailable() {
        val path = System.getenv("BL_VILLE") ?: return
        val file = File(path, "pois")
        if (!file.exists()) return
        val all = PlacesParser.parse(file.readText())
        println("Municipal Lieux • ${all.size} lieux • ${all.sumOf { it.sites.size }} repères")
        assertTrue(all.size >= 85)
        assertTrue(all.single { it.mapKey == "18" }.tags.contains(18))
        val library = all.single { it.mapKey == "88" }
        val detail = File(path, library.main.slug)
        if (detail.exists()) {
            val info = PlacesParser.info(detail.readText(), library.main)
            assertTrue(info.address.contains("1003"))
            assertTrue(info.hours.contains("Lundi"))
            assertTrue(info.phone.isNotEmpty())
            println("Municipal Lieux • adresse, téléphone et horaire confirmés")
        }
    }

    @Test fun invalidRecordsAndMismatchedPagesCannotOpenOtherDestinations() {
        val invalid = bundled.replace("\"alencon\"", "\"../bad\"")
        assertFalse(PlacesParser.parse(invalid).any { it.mapKey == "11" })
        try {
            PlacesParser.info(page, places.single { it.mapKey == "18" }.main)
            fail("Unrelated page accepted")
        } catch (_: IOException) { }
    }

    @Test fun offlineAndMalformedDataPreserveTheDirectoryAndFavorites() = runBlocking {
        var data = bundled
        val http = client { data }
        val store = PlacesStore(app, http)
        val local = store.local()
        assertEquals(103, local.places.size)
        val fresh = store.refresh()
        val site = fresh.places.single { it.mapKey == "88" }.main
        store.favorites = setOf("88")
        assertTrue(FacilityStore(app, http).favorites.isEmpty())
        data = page
        val info = store.info(site)
        assertTrue(info.hours.contains("9 h"))
        data = """{"status":"success","data":{"pois":[]}}"""
        try {
            store.refresh()
            fail("Empty response was accepted")
        } catch (_: IOException) { }
        val next = PlacesStore(app, http)
        assertTrue(next.local().checked > 0L)
        assertEquals(local.places, next.local().places)
        assertEquals(setOf("88"), next.favorites)
        assertEquals(info, next.cachedInfo(site))
    }

    private fun render(theme: AppThemeMode) {
        val directory = Directory(places)
        val store = PlacesStore(app, client { page })
        rule.setContent {
            var stars by remember { mutableStateOf(emptySet<String>()) }
            StationnementBlainvilleTheme(themeMode = theme) {
                PlacesScreen(directory, false, false, stars, store, {}, { null }) {
                    stars = if (it in stars) stars - it else stars + it
                }
            }
        }
    }

    // Optional CI snapshots contain bundled municipal data only.
    private fun snapshot(name: String) {
        val root = System.getenv("BL_SNAPSHOTS") ?: return
        val bitmap = rule.onRoot().captureToImage().asAndroidBitmap()
        File(root, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(sdk = [35], qualifiers = "w360dp-h780dp-xxhdpi")
    @Test fun searchFavoriteOpenSheetAndLocateLibrary() {
        render(AppThemeMode.DARK)
        snapshot("liste-sombre")
        rule.onNodeWithContentDescription("Rechercher un lieu").performClick()
        rule.onNodeWithTag("place_query").performTextInput("bibliotheque paul")
        rule.onNodeWithTag("star_88").performClick()
        rule.onNodeWithTag("place_details").assertDoesNotExist()
        rule.onNodeWithText("Favoris").performClick()
        rule.onNodeWithTag("place_88").performClick()
        rule.onNodeWithTag("place_details").assertIsDisplayed()
        rule.onNodeWithText("Itinéraire").assertIsDisplayed()
        rule.onNode(hasText("Carte") and hasAnyAncestor(hasTestTag("place_details"))).performClick()
        rule.onNodeWithTag("map_viewport").assertIsDisplayed()
        rule.onNodeWithText("Bibliothèque Paul-Mercier").assertIsDisplayed()
    }

    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(sdk = [35], qualifiers = "w360dp-h780dp-xxhdpi")
    @Test fun emptyCombinedFiltersKeepMapAndCanBeCleared() {
        render(AppThemeMode.LIGHT)
        snapshot("liste-claire")
        rule.onNodeWithTag("place_filters").performClick()
        rule.onNodeWithText("Culture").performClick()
        rule.onNodeWithText("Favoris").performClick()
        rule.onNodeWithText("Aucun favori pour ces filtres.").assertIsDisplayed()
        rule.onNodeWithText("Carte").performClick()
        rule.onNodeWithTag("map_viewport").assertIsDisplayed()
        rule.onNodeWithText("Tout afficher").performClick()
        rule.onNodeWithText("À découvrir · 103 lieux").assertIsDisplayed()
        rule.onNodeWithContentDescription("Légende des lieux").performClick()
        rule.onNodeWithText("Légende des lieux").assertIsDisplayed()
    }
}
