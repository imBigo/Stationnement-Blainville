package com.example.loisirs

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.test.core.app.ApplicationProvider
import com.example.StationnementApplication
import com.example.domain.AppThemeMode
import com.example.ui.theme.StationnementBlainvilleTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-xxhdpi")
class CityLayersTest {
    @get:Rule val rule = createComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<StationnementApplication>()
    private val data by lazy { CityLayers.load(app.assets) }

    @Test fun switchesHaveDistinctThumbsAndVisibleOutlinesInBothThemes() {
        fun contrast(a: Color, b: Color): Float {
            val x = a.luminance() + 0.05f
            val y = b.luminance() + 0.05f
            return maxOf(x, y) / minOf(x, y)
        }
        rule.setContent {
            for (mode in listOf(AppThemeMode.DARK, AppThemeMode.LIGHT)) {
                StationnementBlainvilleTheme(themeMode = mode) {
                    val colors = layerSwitchColors()
                    val sheet = MaterialTheme.colorScheme.surfaceContainerLow
                    assertTrue(contrast(colors.uncheckedThumbColor, colors.uncheckedTrackColor) >= 4.5f)
                    assertTrue(contrast(colors.uncheckedBorderColor, sheet) >= 3f)
                    assertTrue(contrast(colors.checkedTrackColor, sheet) >= 3f)
                    assertTrue(contrast(colors.checkedThumbColor, colors.checkedTrackColor) >= 4.5f)
                    assertTrue(contrast(colors.checkedIconColor, colors.checkedThumbColor) >= 4.5f)
                }
            }
        }
    }

    @Test fun tappingLabelsAndSwitchesChangesOnlyOneSettingAndTicksOnce() {
        val state = MapLayerState().also { it.data = data }
        var ticks = 0
        rule.setContent {
            StationnementBlainvilleTheme(themeMode = AppThemeMode.DARK) {
                LayersButton(state) { ticks++ }
            }
        }
        rule.onNodeWithTag("map_layers").performClick()
        val markers = rule.onNodeWithTag("layers_markers")
        val districts = rule.onNodeWithTag("districts_switch")
        val start = rule.runOnIdle { ticks }
        markers.assertIsOn().performTouchInput { click(Offset(width * 0.92f, center.y)) }
        markers.assertIsOff()
        districts.assertIsOff().performTouchInput { click(Offset(width * 0.1f, center.y)) }
        districts.assertIsOn()
        markers.assertIsOff()
        districts.performTouchInput { click(Offset(width * 0.92f, center.y)) }
        districts.assertIsOff()
        markers.assertIsOff().performTouchInput { click(Offset(width * 0.1f, center.y)) }
        markers.assertIsOn()
        rule.runOnIdle { assertEquals(start + 4, ticks) }
        rule.onNodeWithText("Réinitialiser").assertIsNotEnabled()
    }

    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test fun allLayersUseSimplifiedPathsAndReuseThePaddedViewport() {
        val kinds = CycleKind.entries.toSet()
        val view = LayerViewport(data.geometry, true, kinds)
        val points = data.sections.flatMap { it.points } + data.districts.flatMap { it.boundary }
        val fit = Camera.fit(points, 360.0, 420.0, overview = true)
        val overview = view.paths(fit, 360.0, 420.0)
        assertEquals(12, overview.districts.size)
        assertEquals(kinds, overview.bikes.map { it.first }.toSet())
        assertTrue(overview.bikes.all { !it.second.isEmpty })
        assertTrue(overview.vertices < points.size / 2)
        val street = Camera(parkPoints.getValue("chante-bois").project(), 17.0)
        val detail = view.paths(street, 360.0, 420.0)
        assertTrue(detail.districts.any { it.first.number == 6 })
        assertTrue(detail.vertices in 1 until points.size / 2)
        for (delta in 1..80) {
            val moved = street.move(delta.toDouble(), 0.0, 1.0, 0.0, 0.0)
            assertSame(detail, view.paths(moved, 360.0, 420.0))
        }
        val distant = Camera(parkPoints.getValue("fontainebleau").project(), 17.0)
        val moved = view.paths(distant, 360.0, 420.0)
        assertNotSame(detail, moved)
        assertTrue(moved.districts.any { it.first.number == 1 })
        assertEquals(overview.vertices, view.paths(fit, 360.0, 420.0).vertices)
        println("Municipal Geometry • original=${points.size} overview=${overview.vertices} street=${detail.vertices}")
    }

    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test fun everySectionCanStillBeDrawnAtStreetLevelWithOnlyItsLayerEnabled() {
        for (kind in CycleKind.entries) {
            val view = LayerViewport(data.geometry, false, setOf(kind))
            for (line in data.sections.filter { it.kind == kind }) {
                for (point in listOf(line.points.first(), line.points[line.points.size / 2], line.points.last())) {
                    val visible = view.paths(Camera(point, 17.0), 320.0, 350.0)
                    assertEquals(kind, visible.bikes.single().first)
                    assertFalse(visible.bikes.single().second.isEmpty)
                    assertTrue(visible.districts.isEmpty())
                }
            }
        }
    }

    @Test fun simplifiedRoutesStayWithinAQuarterDpAndKeepTheirEnds() {
        for (zoom in listOf(12, 14, 16)) {
            val tolerance = 0.25 / (256 shl zoom)
            for (source in data.sections) {
                val shape = simplifyLine(source.points, tolerance)
                assertSame(source.points.first(), shape.first())
                assertSame(source.points.last(), shape.last())
                // Check each original point against its corresponding simplified segment.
                var index = 0
                for (end in shape.drop(1)) {
                    val edge = CycleSection(source.kind, listOf(source.points[index], end))
                    while (source.points[index] !== end) {
                        assertTrue(edge.distanceTo(source.points[index++], tolerance) <= tolerance + 1e-12)
                    }
                }
                assertEquals(source.points.lastIndex, index)
            }
        }
    }

    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test fun fullCatalogueWithAllLayersHandlesZoomPanAndReset() {
        val all = LayerChoice(districts = true, bikes = CycleKind.entries.toSet())
        val layers = MapLayerState(all).also { it.data = data }
        val places = app.assets.open("lieux.json").bufferedReader().use { PlacesParser.parse(it.readText()) }
        assertEquals(103, places.size)
        var opened = 0
        rule.setContent {
            StationnementBlainvilleTheme(themeMode = AppThemeMode.DARK) {
                CityMap(places, null, 0, { null }, {}, { opened++ }, false, false, "Recentrer", layers) { mod, pins, click ->
                    PlaceMarker(mod, pins, emptySet(), false, click)
                }
            }
        }
        val map = rule.onNodeWithTag("map_viewport")
        val reset = rule.onNodeWithContentDescription("Recentrer")
        val zoom = rule.onNodeWithContentDescription("Agrandir la carte")
        reset.assertIsNotEnabled()
        repeat(6) {
            zoom.performClick()
            rule.onNodeWithTag("municipal_layers").assertIsDisplayed()
        }
        zoom.assertIsNotEnabled()
        map.performTouchInput { swipe(center, center + Offset(width * 0.3f, height * 0.15f), 240) }
        reset.assertIsEnabled().performClick()
        reset.assertIsNotEnabled()
        rule.onNodeWithTag("map_markers").assertIsOn()
        rule.runOnIdle {
            assertEquals(0, opened)
            assertEquals(all, layers.choice)
        }
    }

    @Test fun allDistrictsAreClosedAndTheirNumbersAreInside() {
        assertEquals((1..12).toList(), data.districts.map { it.number })
        for (d in data.districts) {
            assertEquals(d.boundary.first(), d.boundary.last())
            assertTrue(d.boundary.all { Camera.covers(it) })
            assertEquals(d, data.districtAt(d.label))
        }
        for ((park, number) in mapOf("fontainebleau" to 1, "chante-bois" to 6, "alencon" to 8, "henri-dunant" to 12)) {
            assertEquals(number, data.districtAt(parkPoints.getValue(park).project())?.number)
        }
        assertNull(data.districtAt(ParkPoint(45.62, -73.94).project()))
    }

    @Test fun districtSelectionSurvivesRestorationWithIndependentLayers() {
        val restoration = StateRestorationTester(rule)
        lateinit var state: MapLayerState
        restoration.setContent { state = rememberMapLayers() }
        val choice = LayerChoice(districts = true, selectedDistricts = setOf(1, 6, 12),
            markers = false, bikes = setOf(CycleKind.GREEN, CycleKind.ROAD))
        rule.runOnIdle { state.choice = choice }
        restoration.emulateSavedInstanceStateRestore()
        rule.runOnIdle { assertEquals(choice, state.choice) }
    }

    @Test fun deselectingLastDistrictAndChoosingAllTwelveRestoreTheOverview() {
        val initial = LayerChoice(districts = true, markers = false, bikes = setOf(CycleKind.GREEN))
        val one = initial.toggleDistrict(8)
        assertEquals(initial, one.toggleDistrict(8))
        val all = data.districts.fold(initial) { c, d -> c.toggleDistrict(d.number) }
        assertEquals(12, all.selectedDistricts.size)
        assertEquals(initial, all.forMap(data.districts.size))
        assertEquals(11, all.toggleDistrict(3).forMap(data.districts.size).selectedDistricts.size)
    }

    @Test fun tappingAnySelectedDistrictKeepsAllTwelveAndOtherLayers() {
        val initial = LayerChoice(districts = true, markers = false, bikes = setOf(CycleKind.GREEN))
        val all = data.districts.fold(initial) { c, d -> c.addDistrict(d.number) }
        assertEquals((1..12).toSet(), all.selectedDistricts)
        assertEquals(initial, all.forMap(data.districts.size))
        for (d in data.districts) assertEquals(all, all.addDistrict(d.number))
        assertEquals(all.selectedDistricts - 6, all.toggleDistrict(6).selectedDistricts)
    }

    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test fun tappingSelectedDistrictsKeepsTheSelectionWithoutExtraHaptics() {
        val layers = MapLayerState(LayerChoice(districts = true, markers = false,
            selectedDistricts = setOf(1))).also { it.data = data }
        var ticks = 0
        rule.setContent {
            StationnementBlainvilleTheme(themeMode = AppThemeMode.DARK) {
                CityMap<Place>(emptyList(), null, 0, { null }, { ticks++ }, {}, false, false, "Recentrer", layers) { _, _, _ -> }
            }
        }
        val map = rule.onNodeWithTag("map_viewport")
        val bounds = map.fetchSemanticsNode().boundsInRoot
        val density = rule.density.density.toDouble()
        fun tap(number: Int, visible: Set<Int>) {
            val points = data.districts.filter { it.number in visible }.flatMap { it.boundary }
            val camera = Camera.fit(points, bounds.width / density, bounds.height / density)
            val label = data.districts.single { it.number == number }.label
            val point = Offset((bounds.width / 2 + (label.x - camera.center.x) * camera.worldSize * density).toFloat(),
                (bounds.height / 2 + (label.y - camera.center.y) * camera.worldSize * density).toFloat())
            map.performTouchInput { click(point) }
            rule.mainClock.advanceTimeBy(500)
        }
        rule.onNodeWithText("1 · Fontainebleau").assertIsDisplayed()
        tap(1, setOf(1))
        rule.runOnIdle {
            assertEquals(setOf(1), layers.choice.selectedDistricts)
            assertEquals(0, ticks)
        }
        tap(2, setOf(1))
        rule.onNodeWithText("Districts 1 et 2").assertIsDisplayed()
        tap(1, setOf(1, 2))
        tap(2, setOf(1, 2))
        rule.onNodeWithText("Districts 1 et 2").assertIsDisplayed()
        rule.runOnIdle {
            assertEquals(setOf(1, 2), layers.choice.selectedDistricts)
            assertEquals(1, ticks)
        }
        rule.onNodeWithContentDescription("Tous les districts").performClick()
        rule.onNodeWithTag("layer_caption").assertDoesNotExist()
    }

    @Test fun independentCycleSectionsAreHitTestedOnlyWhenVisible() {
        assertEquals(178, data.sections.size)
        assertEquals(CycleKind.entries.toSet(), data.sections.map { it.kind }.toSet())
        for (line in data.sections) {
            assertTrue(line.points.size >= 2 && line.points.all { Camera.covers(it) })
            val first = line.points.first()
            val second = line.points[1]
            val mid = World((first.x + second.x) / 2, (first.y + second.y) / 2)
            assertEquals(line.kind, data.routeAt(mid, setOf(line.kind), 33554432.0))
            assertNull(data.routeAt(mid, emptySet(), 33554432.0))
        }
        assertNull(data.routeAt(ParkPoint(45.62, -73.94).project(), CycleKind.entries.toSet(), 262144.0))
    }

    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test fun tappingADistrictFitsItWhileDoubleTapOnlyZooms() {
        val layers = MapLayerState(LayerChoice(districts = true, markers = false)).also { it.data = data }
        val outline = municipalOutline(app.resources)
        rule.setContent {
            StationnementBlainvilleTheme(themeMode = AppThemeMode.DARK) {
                CityMap<Place>(emptyList(), null, 0, { null }, {}, {}, false, false, "Recentrer", layers) { _, _, _ -> }
            }
        }
        val map = rule.onNodeWithTag("map_viewport")
        rule.onNodeWithTag("municipal_layers").assertIsDisplayed()
        val bounds = map.fetchSemanticsNode().boundsInRoot
        val density = rule.density.density.toDouble()
        val camera = Camera.fit(outline, bounds.width / density, bounds.height / density, overview = true)
        val label = data.districts.first().label
        val point = Offset((bounds.width / 2 + (label.x - camera.center.x) * camera.worldSize * density).toFloat(),
            (bounds.height / 2 + (label.y - camera.center.y) * camera.worldSize * density).toFloat())
        map.performTouchInput { doubleClick(point) }
        rule.mainClock.advanceTimeBy(500)
        rule.onNodeWithTag("layer_caption").assertDoesNotExist()
        rule.onNodeWithContentDescription("Recentrer").assertIsEnabled().performClick()
        map.performTouchInput { click(point) }
        rule.mainClock.advanceTimeBy(500)
        rule.onNodeWithText("1 · Fontainebleau").assertIsDisplayed()
        rule.onNodeWithContentDescription("Tous les districts").performClick()
        rule.onNodeWithTag("layer_caption").assertDoesNotExist()
        rule.runOnIdle {
            layers.choice = LayerChoice(bikes = setOf(CycleKind.UNFRIENDLY), markers = false)
        }
        val route = data.sections.first { it.kind == CycleKind.UNFRIENDLY }.points.first()
        map.performTouchInput {
            click(Offset((bounds.width / 2 + (route.x - camera.center.x) * camera.worldSize * density).toFloat(),
                (bounds.height / 2 + (route.y - camera.center.y) * camera.worldSize * density).toFloat()))
        }
        rule.mainClock.advanceTimeBy(500)
        rule.onNodeWithText("Non conviviale").assertIsDisplayed()
        rule.onNodeWithContentDescription("Fermer le tracé").performClick()
        rule.onNodeWithTag("layer_caption").assertDoesNotExist()
    }
}
