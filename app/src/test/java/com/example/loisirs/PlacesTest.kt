package com.example.loisirs

import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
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
        assertEquals(park, all.matchingPlaces("patinoire", PlaceTopic.PARK, setOf(43), true, setOf("18")).single())
        assertTrue(all.matchingPlaces("jeux eau", null, emptySet(), true, setOf("88")).isEmpty())
        assertEquals(5, all.matchingPlaces("jeux eau", null, emptySet(), false, emptySet()).size)
        assertEquals("88", all.matchingPlaces("bibliotheque paul", PlaceTopic.CULTURE,
            emptySet(), false, emptySet()).single().mapKey)
        assertEquals("88", all.matchingPlaces("", null, emptySet(), false, setOf("88")).first().mapKey)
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

    @Test fun searchFavoriteOpenSheetAndLocateLibrary() {
        render(AppThemeMode.DARK)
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

    @Test fun emptyCombinedFiltersKeepMapAndCanBeCleared() {
        render(AppThemeMode.LIGHT)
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
    @Test fun sectionsAreUniqueAndAccessServicesRemainSearchable() {
        val all = places
        val groups = all.sections(setOf("89", "18"))
        assertEquals("Mes favoris", groups.first().title)
        assertEquals(2, groups.first().places.size)
        assertEquals(all.size, groups.sumOf { it.places.size })
        assertEquals(all.toSet(), groups.flatMap { it.places }.toSet())
        assertEquals(PlaceTopic.SERVICES, all.single { it.mapTitle == "Gare Blainville" }.topic)
        assertEquals(PlaceTopic.PARK, all.single { it.mapTitle == "Parc Ronald-Leduc" }.topic)
        assertEquals(listOf(18, 4, 2), listOf(43, 11, 69).map { id -> all.count { id in it.tags } })
        assertEquals(3, all.matchingPlaces("", null, setOf(28, 34), false, emptySet()).size)
        assertEquals("89", all.matchingPlaces("caserne", PlaceTopic.SERVICES, setOf(28, 34),
            true, setOf("89", "18")).single().mapKey)
    }

    @Test fun combinedTagsFromCaserneSevenWorkInBothViews() {
        render(AppThemeMode.DARK)
        rule.onNodeWithContentDescription("Rechercher un lieu").performClick()
        rule.onNodeWithTag("place_query").performTextInput("caserne")
        rule.onNodeWithTag("place_89").performClick()
        rule.onNodeWithTag("detail_tag_34").performScrollTo().performClick()
        rule.onNodeWithTag("place_details").assertDoesNotExist()
        rule.onNodeWithTag("active_tag_34").assertIsDisplayed()
        rule.onNodeWithText("2 lieux").assertIsDisplayed()
        rule.onNodeWithContentDescription("Fermer la recherche").performClick()
        rule.onNodeWithText("21 lieux").assertIsDisplayed()
        rule.onNodeWithTag("places_list").performScrollToNode(hasTestTag("place_89"))
        rule.onNodeWithTag("place_89").performClick()
        rule.onNodeWithTag("detail_tag_28").performScrollTo().performClick()
        rule.onNodeWithText("3 lieux").assertIsDisplayed()
        rule.onNodeWithText("Carte").performClick()
        rule.onNodeWithTag("active_tag_28").performClick()
        rule.onNodeWithText("21 lieux").assertIsDisplayed()
        rule.onNodeWithTag("map_viewport").assertIsDisplayed()
        rule.onNodeWithTag("active_tag_34").performClick()
        rule.onNodeWithText("À découvrir · 103 lieux").assertIsDisplayed()
    }

    @Test fun groupNavigationAndSlidingSheets() {
        render(AppThemeMode.LIGHT)
        rule.onNodeWithText("Tout replier").performClick()
        rule.onNodeWithTag("section_SERVICES").performClick()
        rule.onNodeWithTag("places_list").performScrollToNode(hasTestTag("place_89"))
        rule.onNodeWithTag("place_89").assertIsDisplayed()
        rule.onNodeWithTag("place_filters").performClick()
        rule.onNodeWithText("Mobilité").assertDoesNotExist()
        rule.onNodeWithTag("filter_tag_69").performScrollTo().assertIsDisplayed()
        // The bike chip fits without scrolling on some displays. Move through the body
        // first so a downward swipe really scrolls back instead of dismissing from the top.
        val body = rule.onNodeWithTag("place_filters_scroll")
        body.performTouchInput {
            swipe(center, center - Offset(0f, height * 0.26f), 800)
        }
        rule.waitForIdle()
        val axis = SemanticsProperties.VerticalScrollAxisRange
        assertTrue(body.fetchSemanticsNode().config[axis].value() > 0f)
        body.performTouchInput { swipeDown(durationMillis = 400) }
        rule.waitForIdle()
        assertEquals(0f, body.fetchSemanticsNode().config[axis].value(), 1f)
        rule.onNodeWithTag("place_filters_details").assertIsDisplayed()
        swipeHeader("place_filters")
        rule.onNodeWithText("Carte").performClick()
        rule.onNodeWithContentDescription("Légende des lieux").performClick()
        rule.onNodeWithText("Limite approximative de Blainville").performScrollTo().assertIsDisplayed()
        swipeHeader("places_legend")
        rule.onNodeWithTag("map_viewport").assertIsDisplayed()
    }

    private fun swipeHeader(id: String) {
        rule.onNodeWithTag("${id}_header").performTouchInput {
            swipe(center, center + Offset(0f, height * 2f), 300)
        }
        rule.onNodeWithTag("${id}_details").assertDoesNotExist()
    }
}
