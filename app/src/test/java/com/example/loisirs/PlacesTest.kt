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
import java.time.Instant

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

    @Test fun checkTimeIsVisibleInListAndMapAndSeparateFromPaths() {
        val store = PlacesStore(app, client { page })
        val placesAt = Instant.parse("2027-01-02T15:37:00Z")
        val pathsAt = Instant.parse("2027-01-02T11:05:00Z")
        val directory = Directory(places, placesAt.toEpochMilli())
        val paths = LayerStore(app, OkHttpClient()).local().copy(checked = pathsAt.toEpochMilli())
        val state = MapLayerState().apply {
            data = paths.data
            status = MapStatus(directory = directory, layers = paths)
        }
        var refreshes = 0
        rule.setContent {
            StationnementBlainvilleTheme(themeMode = AppThemeMode.DARK) {
                PlacesScreen(directory, false, false, emptySet(), store,
                    { refreshes++ }, { null }, layers = state) {}
            }
        }
        val label = "Vérifiés le " + localTime.format(placesAt)
        rule.onNodeWithTag("places_checked").assertTextEquals(label).assertIsDisplayed()
        rule.onNodeWithTag("places_refresh").performClick()
        rule.onNodeWithText("Carte").performClick()
        rule.onNodeWithTag("places_checked").assertTextEquals(label).assertIsDisplayed()
        rule.onNodeWithTag("places_refresh").performClick()
        rule.runOnIdle {
            assertEquals(2, refreshes)
            state.status = state.status!!.copy(checkingLayers = true)
        }
        rule.onNodeWithTag("places_refresh").assertIsNotEnabled()
        rule.onNodeWithTag("places_checked").assertTextEquals(label)
        rule.runOnIdle { state.status = state.status!!.copy(checkingLayers = false) }
        rule.onNodeWithTag("map_layers").performClick()
        rule.onNodeWithTag("paths_checked").performScrollTo().assertIsDisplayed()
            .assertTextEquals("Vérifiés le " + localTime.format(pathsAt))
        rule.onNodeWithText("Lieux · " + localTime.format(placesAt)).assertDoesNotExist()
    }

    @Test fun offlinePlacesKeepLastVerifiedTimeAndNeverInventOne() {
        val store = PlacesStore(app, client { page })
        val checked = Instant.parse("2027-01-02T15:37:00Z")
        val current = mutableStateOf(Directory(places))
        rule.setContent {
            StationnementBlainvilleTheme(themeMode = AppThemeMode.LIGHT) {
                PlacesScreen(current.value, false, true, emptySet(), store, {}, { null }) {}
            }
        }
        rule.onNodeWithTag("places_checked").assertTextContains("Copie intégrée", substring = true)
        rule.runOnIdle { current.value = current.value.copy(checked = checked.toEpochMilli()) }
        rule.onNodeWithTag("places_checked").assertTextEquals("En mémoire · " + localTime.format(checked))
    }

    @Test fun hideMarkersOnTheBaseMapAndBringThemBackWithoutOpeningLayers() {
        render(AppThemeMode.DARK)
        rule.onNodeWithText("Carte").performClick()
        val pin = rule.onNodeWithContentDescription("Parc du domaine vert")
        pin.assertIsDisplayed()
        val layers = rule.onNodeWithTag("map_layers")
        layers.performClick()
        val markers = rule.onNodeWithTag("layers_markers")
        markers.assertIsEnabled().assertIsOn().performClick().assertIsOff()
        rule.onNodeWithText("Réinitialiser").assertIsEnabled()
        rule.onNodeWithTag("layers_apply").assertIsEnabled().performClick()
        pin.assertDoesNotExist()
        rule.onNodeWithTag("municipal_layers").assertDoesNotExist()
        rule.onNodeWithTag("map_viewport").assertIsDisplayed()
        layers.performClick()
        markers.assertIsOff()
        rule.onNodeWithText("Réinitialiser").performClick()
        markers.assertIsOn()
        // Closing without applying must leave the map and its shortcut unchanged.
        rule.onNodeWithContentDescription("Fermer").performClick()
        rule.onNodeWithTag("map_markers").assertIsOff().performClick()
        pin.assertIsDisplayed()
        rule.onNodeWithTag("map_markers").assertDoesNotExist()
    }

    @Test fun chooseSeveralDistrictsReopenAndClearOnlyDistricts() {
        render(AppThemeMode.DARK)
        rule.onNodeWithText("Carte").performClick()
        val menu = rule.onNodeWithTag("map_layers")
        val picker = rule.onNodeWithTag("district_picker")
        val apply = rule.onNodeWithTag("layers_apply")
        fun district(n: Int) = rule.onNodeWithTag("district_$n").performScrollTo()
        menu.performClick()
        rule.onNodeWithTag("layers_markers").performClick()
        rule.onNodeWithTag("cycle_98").performScrollTo().performClick()
        rule.onNodeWithTag("districts_switch").performScrollTo().performClick()
        picker.performScrollTo().performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTag("district_12").fetchSemanticsNodes().isNotEmpty() }
        district(0).assertIsSelected()
        district(12).performClick().assertIsOn()
        district(1).performClick().assertIsOn()
        district(6).performClick().assertIsOn()
        district(6).performClick().assertIsOff()
        district(12).assertIsOn()
        district(0).assertIsNotSelected()
        picker.performScrollTo().assertTextEquals("2 districts sélectionnés").performClick()
        picker.assertTextEquals("Districts 1 et 12")
        apply.performClick()
        rule.onNodeWithText("Districts 1 et 12").assertIsDisplayed()
        rule.onNodeWithText("Liste").performClick()
        rule.onNodeWithText("Carte").performClick()
        rule.onNodeWithText("Districts 1 et 12").assertIsDisplayed()
        menu.performClick()
        picker.performClick()
        district(1).assertIsOn()
        district(12).assertIsOn()
        district(0).performClick().assertIsSelected()
        district(1).assertIsOff()
        district(12).assertIsOff()
        rule.onNodeWithTag("cycle_98").performScrollTo().assertIsOn()
        rule.onNodeWithTag("layers_markers").performScrollTo().assertIsOff()
        apply.performClick()
        rule.onNodeWithTag("municipal_layers").assertIsDisplayed()
        rule.onNodeWithTag("layer_caption").assertDoesNotExist()
    }

    @Test fun combineMapLayersAndRestorePlaceMarkers() {
        render(AppThemeMode.LIGHT)
        rule.onNodeWithText("Carte").performClick()
        rule.onNodeWithTag("municipal_layers").assertDoesNotExist()
        rule.onNodeWithTag("map_layers").performClick()
        rule.onNodeWithTag("districts_switch").performClick()
        rule.onNodeWithTag("district_picker").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTag("district_12").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("district_12").performScrollTo().performClick()
        rule.onNodeWithTag("cycles_all").performScrollTo().performClick()
        rule.onNodeWithTag("cycle_99").performScrollTo().assertIsOn().performClick()
        rule.onNodeWithTag("layers_markers").performScrollTo().assertIsOn().performClick().assertIsOff()
        rule.onNodeWithTag("layers_apply").performClick()
        rule.onNodeWithTag("municipal_layers").assertIsDisplayed()
        rule.onNodeWithText("12 · Henri-Dunant").assertIsDisplayed()
        rule.onNodeWithTag("map_markers").assertIsOff().performClick().assertIsOn().performClick()
        rule.onNodeWithText("Liste").performClick()
        rule.onNodeWithText("Carte").performClick()
        rule.onNodeWithTag("map_layers").performClick()
        rule.onNodeWithTag("cycle_98").assertIsOn()
        rule.onNodeWithTag("cycle_99").assertIsOff()
        rule.onNodeWithTag("layers_markers").assertIsOff()
        rule.onNodeWithText("Réinitialiser").performClick()
        rule.onNodeWithTag("layers_apply").performClick()
        rule.onNodeWithTag("municipal_layers").assertDoesNotExist()
        rule.onNodeWithContentDescription("Parc du domaine vert").assertIsDisplayed()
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
        rule.onNodeWithTag("category_CULTURE").performClick()
        rule.onNodeWithTag("apply_place_filters").performClick()
        rule.onNodeWithText("Favoris").performClick()
        rule.onNodeWithText("Aucun favori pour ces filtres.").assertIsDisplayed()
        rule.onNodeWithText("Carte").performClick()
        rule.onNodeWithTag("map_viewport").assertIsDisplayed()
        rule.onNodeWithText("Tout afficher").performClick()
        rule.onNodeWithText("À découvrir · 103 lieux").assertIsDisplayed()
        rule.onNodeWithText("Légende").performClick()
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
        rule.onNodeWithTag("group_access").performScrollTo().performClick()
        rule.onNodeWithTag("filter_tag_69").performScrollTo().assertIsDisplayed()
        rule.onNodeWithTag("group_sports").performScrollTo().performClick()
        rule.onNodeWithTag("category_all").performScrollTo()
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
        rule.onNodeWithText("Légende").performClick()
        rule.onNodeWithText("Limite approximative de Blainville").performScrollTo().assertIsDisplayed()
        swipeHeader("places_legend")
        rule.onNodeWithTag("map_viewport").assertIsDisplayed()
    }

    @Test fun outsideSitesRemainSeparateAcrossViewportSizes() {
        val all = places
        val outline = municipalOutline(app.resources)
        val outside = all.filterNot { it.world.inside(outline) }.map { it.mapKey }.toSet()
        assertEquals(setOf("92", "125", "243"), outside)
        for ((width, height) in listOf(378.0 to 543.0, 328.0 to 420.0, 288.0 to 298.0, 328.0 to 235.0, 275.0 to 225.0)) {
            val camera = Camera.fit(outline + all.map { it.world }, width, height, overview = true)
            val groups = mapGroups(all, outside, camera)
            assertEquals(all.size, groups.sumOf { it.items.size })
            assertEquals(all.toSet(), groups.flatMap { it.items }.toSet())
            for (key in outside) {
                val pin = groups.single { it.items.singleOrNull()?.mapKey == key }
                val x = width / 2 + (pin.anchor.x - camera.center.x) * camera.worldSize
                val y = height / 2 + (pin.anchor.y - camera.center.y) * camera.worldSize
                assertTrue("clipped $key at $width x $height", x in 26.0..(width - 26) && y in 26.0..(height - 26))
                for (other in groups.filterNot { it == pin }) {
                    val gap = kotlin.math.hypot(pin.anchor.x - other.anchor.x, pin.anchor.y - other.anchor.y)
                    assertTrue(gap * camera.worldSize >= 51.99)
                }
            }
        }
    }

    @Test fun overviewAndRecenterShowAllOutsideSites() {
        render(AppThemeMode.DARK)
        rule.onNodeWithText("Carte").performClick()
        fun checkMarkers() {
            for (title in listOf("Parc du domaine vert", "Stade d’athlétisme Richard-Garneau",
                "Centre d’excellence Sports Rousseau")) {
                rule.onNodeWithContentDescription(title).assertIsDisplayed()
            }
        }
        rule.onNodeWithTag("map_legend").assertTextEquals("Légende")
        checkMarkers()
        rule.onNodeWithContentDescription("Agrandir la carte").performClick()
        rule.onNodeWithContentDescription("Recentrer sur Blainville").performClick()
        checkMarkers()
    }

    @Test fun schoolAndOtherPinsNeverDriftWhenZoomingOut() {
        val all = places
        val outline = municipalOutline(app.resources)
        val outside = all.filterNot { it.world.inside(outline) }.map { it.mapKey }.toSet()
        val school = all.single { it.mapKey == "108" }
        val ordered = anchorOrder(all, outside)
        assertTrue(school.world.inside(outline))
        for (step in 0..140) {
            val camera = Camera(school.world, 10.0 + step / 20.0)
            val groups = mapGroups(all, outside, camera, ordered)
            assertEquals(all.size, groups.sumOf { it.items.size })
            assertEquals(all.toSet(), groups.flatMap { it.items }.toSet())
            for ((i, group) in groups.withIndex()) {
                assertTrue(group.items.any { it.world == group.anchor })
                for (other in groups.drop(i + 1)) {
                    val gap = kotlin.math.hypot(group.anchor.x - other.anchor.x, group.anchor.y - other.anchor.y)
                    assertTrue(gap * camera.worldSize >= 51.99)
                }
            }
            val group = groups.single { school in it.items }
            if (step == 0) assertTrue(group.items.size > 1)
            if (step == 140) assertEquals(school.world, group.anchor)
        }
        val isolated = mapGroups(listOf(school), emptySet(), Camera(school.world, 10.0)).single()
        assertEquals(school.world, isolated.anchor)
    }

    @Test fun doubleTapOnMarkerZoomsAndSingleTapStillOpensPlace() {
        render(AppThemeMode.DARK)
        rule.onNodeWithText("Carte").performClick()
        val marker = rule.onNodeWithContentDescription("Parc du domaine vert")
        val reset = rule.onNodeWithContentDescription("Recentrer sur Blainville")
        reset.assertIsNotEnabled()
        val before = marker.fetchSemanticsNode().boundsInRoot.center
        marker.performTouchInput { doubleClick() }
        rule.mainClock.advanceTimeBy(500)
        rule.onNodeWithTag("place_details").assertDoesNotExist()
        reset.assertIsEnabled()
        val after = marker.fetchSemanticsNode().boundsInRoot.center
        assertTrue((after - before).getDistance() < 5f)
        marker.performTouchInput { click() }
        rule.mainClock.advanceTimeBy(500)
        rule.onNodeWithTag("place_details").assertIsDisplayed()
        rule.onNodeWithText("Fiche de la Ville").assertIsDisplayed()
    }

    @Test fun twoFingerTapZoomsOutAndVerticalDoubleTapDragWorksBothWays() {
        render(AppThemeMode.LIGHT)
        rule.onNodeWithText("Carte").performClick()
        val map = rule.onNodeWithTag("map_viewport")
        val minus = rule.onNodeWithContentDescription("Réduire la carte")
        minus.performClick()
        minus.assertIsEnabled()
        map.performTouchInput {
            down(0, center - Offset(50f, 0f))
            down(1, center + Offset(50f, 0f))
            advanceEventTime(50)
            up(1)
            up(0)
        }
        minus.assertIsNotEnabled()
        fun slide(sign: Float) {
            map.performTouchInput {
                val start = center
                click(start)
                advanceEventTime(90)
                down(start)
                moveTo(start + Offset(0f, sign * height * 0.22f), 120)
                up()
            }
        }
        slide(1f)
        minus.assertIsEnabled()
        slide(-1.5f)
        minus.assertIsNotEnabled()
        rule.mainClock.advanceTimeBy(500)
        rule.onNodeWithTag("place_details").assertDoesNotExist()
    }

    @Test fun municipalLinkStaysOutsideTheScrollArea() {
        render(AppThemeMode.DARK)
        rule.onNodeWithContentDescription("Rechercher un lieu").performClick()
        rule.onNodeWithTag("place_query").performTextInput("Montessori")
        rule.onNodeWithTag("place_108").performClick()
        val link = rule.onNodeWithText("Fiche de la Ville").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val sheet = rule.onNodeWithTag("place_details").fetchSemanticsNode().boundsInRoot
        val scroll = rule.onNodeWithTag("place_scroll").fetchSemanticsNode().boundsInRoot
        assertTrue(link.top >= scroll.bottom)
        assertTrue(link.bottom < sheet.bottom)
    }

    @Test fun allServiceFiltersAreReachableAndSearchable() {
        val ids = ServiceGroup.entries.flatMap { it.ids }
        assertEquals(amenities.keys, ids.toSet())
        assertEquals(amenities.size, ids.size)
        assertEquals(setOf(34), matchingServices("defibrillateur"))
        assertEquals(setOf(16), matchingServices("jeux eau"))
        assertEquals(setOf(11), matchingServices("electrique"))
    }

    @Test fun editSeveralFiltersWithLiveCountAndCancelChanges() {
        render(AppThemeMode.DARK)
        rule.onNodeWithTag("place_filters").performClick()
        rule.onNodeWithTag("filter_tag_34").assertDoesNotExist()
        val search = rule.onNodeWithTag("service_search")
        search.performTextInput("defibrillateur")
        rule.onNodeWithTag("filter_tag_34").performScrollTo().performClick()
        rule.onNodeWithTag("apply_place_filters").assertTextEquals("Voir les 21 lieux")
        search.performTextReplacement("incendie")
        rule.onNodeWithTag("filter_tag_28").performScrollTo().performClick()
        rule.onNodeWithTag("apply_place_filters").assertTextEquals("Voir les 3 lieux").performClick()
        rule.onNodeWithText("3 lieux").assertIsDisplayed()
        rule.onNodeWithTag("place_filters").performClick()
        rule.onNodeWithText("Effacer").performClick()
        rule.onNodeWithTag("apply_place_filters").assertTextEquals("Voir les 103 lieux")
        swipeHeader("place_filters")
        rule.onNodeWithText("3 lieux").assertIsDisplayed()
    }

    @Test fun filterCountUsesActiveSearchAndFavorites() {
        render(AppThemeMode.LIGHT)
        rule.onNodeWithContentDescription("Rechercher un lieu").performClick()
        rule.onNodeWithTag("place_query").performTextInput("caserne")
        rule.onNodeWithTag("star_89").performClick()
        rule.onNodeWithText("Favoris").performClick()
        rule.onNodeWithTag("place_filters").performClick()
        rule.onNodeWithTag("category_SERVICES").performClick()
        rule.onNodeWithTag("category_CULTURE").assertIsNotEnabled()
        rule.onNodeWithTag("apply_place_filters").assertTextEquals("Voir le lieu").performClick()
        rule.onNodeWithTag("active_topic").performClick()
        rule.onNodeWithTag("place_89").assertIsDisplayed()
        rule.onNodeWithText("1 lieu").assertIsDisplayed()
    }

    private fun swipeHeader(id: String) {
        rule.onNodeWithTag("${id}_header").performTouchInput {
            swipe(center, center + Offset(0f, height * 2f), 300)
        }
        rule.onNodeWithTag("${id}_details").assertDoesNotExist()
    }
}
