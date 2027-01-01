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
