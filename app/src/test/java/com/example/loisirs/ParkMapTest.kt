package com.example.loisirs

import kotlin.math.abs
import org.junit.Assert.*
import org.junit.Test

class ParkMapTest {
    private val pins = parkPoints.map { (id, point) ->
        Pin(listOf(Facility(id, "Anneau de glace", Condition.OPEN, "", "",
            "", "https://blainville.ca/carte-interactive/$id", emptyList())), point.project())
    }

    @Test fun allParksFitAndSeparateAtStreetLevel() {
        assertEquals(13, pins.size)
        val camera = Camera.fit(pins.map { it.world }, 328.0, 410.0)
        assertTrue(pins.all { abs(it.world.x - camera.center.x) * camera.worldSize < 150 &&
            abs(it.world.y - camera.center.y) * camera.worldSize < 175 })
        val groups = clusters(pins, camera)
        assertTrue(groups.size < pins.size)
        assertEquals(pins.toSet(), groups.flatten().toSet())
        assertEquals(pins.size, clusters(pins, camera.copy(zoom = 15.0)).size)
        val tiles = camera.visibleTiles(328.0, 410.0)
        assertTrue(tiles.size in 1..16)
        assertTrue(tiles.all { it.url.startsWith("https://tile.openstreetmap.org/") })
    }

    @Test fun zoomKeepsThePinchAnchorAndPanningIsBounded() {
        val camera = Camera.fit(listOf(pins.first().world), 328.0, 410.0)
        assertEquals(15.0, camera.zoom, 0.0)
        val next = camera.move(0.0, 0.0, 2.0, 28.0, -64.0)
        assertEquals(camera.center.x + 28 / camera.worldSize, next.center.x + 28 / next.worldSize, 1e-9)
        assertEquals(camera.center.y - 64 / camera.worldSize, next.center.y - 64 / next.worldSize, 1e-9)
        val far = next.move(1e9, 1e9, 16.0, 0.0, 0.0)
        assertEquals(ParkPoint(45.74, -73.97).project(), far.center)
        assertEquals(17.0, far.zoom, 0.0)
    }

    @Test fun mixedParkHasAnOpeningButTheFilterKeepsOnlyTheActiveSurface() {
        val surface = pins.first().item
        val court = surface.copy(kind = "Patinoire avec bandes", condition = Condition.OUTSIDE)
        val group = listOf(court, surface)
        assertEquals(Condition.OPEN, Pin(group, pins.first().world).state)
        assertEquals(listOf(surface), Report(null, group).byPark("", true, false, emptySet()).single())
        assertNull(surface.copy(mapUrl = "https://blainville.ca/carte-interactive/unknown").point)
    }

    @Test fun groupBadgesDistinguishClosuresMixedParksAndUnknowns() {
        fun park(status: Condition) = Pin(listOf(pins.first().item.copy(condition = status)), pins.first().world)
        val closed = park(Condition.CLOSED)
        val off = park(Condition.OUTSIDE)
        val unknown = park(Condition.UNKNOWN)
        assertEquals(Condition.CLOSED, groupStatus(listOf(closed, closed)).state)
        assertEquals(Condition.OUTSIDE, groupStatus(listOf(off, off)).state)
        assertEquals(Condition.UNKNOWN, groupStatus(listOf(unknown, closed)).state)
        assertEquals("1/3", groupStatus(listOf(closed, pins.first(), off)).label)
        assertEquals("2", groupStatus(listOf(closed, closed)).label)
    }

    @Test fun locationKeepsBlainvilleCoverageAndAdaptsToAccuracy() {
        val park = parkPoints.getValue("chante-bois")
        val precise = MapFix(park, 12f)
        val coarse = MapFix(park, 1800f)
        assertTrue(Camera.covers(precise.center))
        assertFalse(Camera.covers(ParkPoint(45.12, -75.0).project()))
        assertTrue(precise.camera().zoom > coarse.camera().zoom)
        assertEquals(park.project(), coarse.camera().center)
    }

    @Test fun keepsLowerResolutionUntilTheNewTilesArrive() {
        val left = Tile(13, 2400, 2920)
        val right = left.copy(x = left.x + 1)
        val parent = left.parentAt(12)
        val fallback = left.parentAt(11)
        val wanted = listOf(left, right)
        assertEquals(listOf(fallback), tileLayers(wanted, setOf(fallback)))
        assertEquals(listOf(parent), tileLayers(wanted, setOf(parent, fallback)))
        assertEquals(listOf(parent, left), tileLayers(wanted, setOf(left, parent)))
        assertEquals(wanted, tileLayers(wanted, setOf(left, right, parent)))
    }

    @Test fun zoomOutKeepsPreviouslyViewedChildrenOnlyInsideViewport() {
        val tile = Tile(13, 2400, 2920)
        val neighbor = tile.copy(x = 2401)
        val outside = tile.copy(x = 2410)
        val wanted = listOf(tile.parentAt(12))
        val available = setOf(tile, neighbor, outside)
        assertEquals(listOf(tile, neighbor), tileLayers(wanted, available))
        assertEquals(wanted, tileLayers(wanted, available + wanted))
    }
}
