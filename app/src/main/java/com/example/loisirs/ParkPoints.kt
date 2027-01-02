package com.example.loisirs

import kotlin.math.*

internal data class ParkPoint(val latitude: Double, val longitude: Double) {
    fun project() = World(
        (longitude + 180.0) / 360.0,
        (1.0 - asinh(tan(Math.toRadians(latitude))) / PI) / 2.0,
    )
}

// Park centroids published by https://blainville.ca/api/v1/pois on 2026-12-29.
// Match the City's stable map slug, never a fuzzy match against a street or park name.
internal val parkPoints = mapOf(
    "alencon" to ParkPoint(45.68443035, -73.90507248),
    "blainville" to ParkPoint(45.6574217, -73.84958039),
    "bolivars" to ParkPoint(45.70015896, -73.89810209),
    "chante-bois" to ParkPoint(45.68240493, -73.8867656),
    "dubreuil" to ParkPoint(45.64879821, -73.81249237),
    "fontainebleau" to ParkPoint(45.65806156, -73.81442342),
    "henri-dunant" to ParkPoint(45.66680025, -73.88397826),
    "hirondelles" to ParkPoint(45.67785455, -73.89983789),
    "jacques-viger" to ParkPoint(45.67110733, -73.88799617),
    "marc-aurele-fortin" to ParkPoint(45.69176574, -73.89592571),
    "maurice-tessier" to ParkPoint(45.67830796, -73.87256802),
    "pedro-da-silva" to ParkPoint(45.68420686, -73.82811308),
    "parc-equestre" to ParkPoint(45.68367289, -73.87206513),
)

internal fun String.parkSlug() = trimEnd('/').substringAfterLast('/')

internal fun Report.locatedIn(directory: Directory): Report {
    val sites = directory.places.flatMap { it.sites }.associateBy { it.slug }
    return copy(facilities = facilities.map { facility ->
        val site = facility.mapUrl?.parkSlug()?.let(sites::get)
        if (site == null) facility else facility.copy(site = site)
    })
}

internal data class World(val x: Double, val y: Double)

internal data class Camera(val center: World, val zoom: Double) {
    val worldSize = 256.0 * 2.0.pow(zoom)

    fun move(dx: Double, dy: Double, scale: Double, focusX: Double, focusY: Double): Camera {
        val nextZoom = (zoom + log2(scale)).coerceIn(10.0, 17.0)
        val nextSize = 256.0 * 2.0.pow(nextZoom)
        val next = World(
            (center.x + focusX / worldSize - (focusX + dx) / nextSize)
                .coerceIn(west.x, east.x),
            (center.y + focusY / worldSize - (focusY + dy) / nextSize)
                .coerceIn(west.y, east.y),
        )
        return Camera(next, nextZoom)
    }

    companion object {
        private val west = ParkPoint(45.74, -73.97).project()
        private val east = ParkPoint(45.60, -73.76).project()

        fun covers(world: World) = world.x in west.x..east.x && world.y in west.y..east.y

        fun fit(points: List<World>, width: Double, height: Double, overview: Boolean = false): Camera {
            val left = points.minOf { it.x }
            val right = points.maxOf { it.x }
            val top = points.minOf { it.y }
            val bottom = points.maxOf { it.y }
            val availableWidth = width - if (overview) 60.0 else 96.0
            val availableHeight = height - if (overview) 56.0 else 118.0
            val size = min(availableWidth.coerceAtLeast(1.0) / (right - left),
                availableHeight.coerceAtLeast(1.0) / (bottom - top))
            return Camera(World((left + right) / 2, (top + bottom) / 2),
                log2(size / 256).coerceIn(10.0, 15.0))
        }
    }
}
