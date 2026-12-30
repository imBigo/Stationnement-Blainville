package com.example.loisirs

import android.content.res.Resources
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.R
import kotlin.math.*

internal val PositionBlue = Color(0xFF1264EE)
internal val BoundaryBlue = Color(0xE52D609E)

internal fun municipalOutline(resources: Resources): List<World> =
    resources.openRawResource(R.raw.blainville).bufferedReader().useLines { lines ->
        lines.filter { it.isNotBlank() }.map {
            val (lat, lon) = it.split(',')
            ParkPoint(lat.toDouble(), lon.toDouble()).project()
        }.toList()
    }

@Composable
internal fun BoxScope.MapOverlay(camera: Camera, outline: List<World>, fix: MapFix?) {
    Canvas(Modifier.matchParentSize().testTag("municipal_outline")) {
        val pixels = camera.worldSize * density
        fun x(point: World) = center.x + ((point.x - camera.center.x) * pixels).toFloat()
        fun y(point: World) = center.y + ((point.y - camera.center.y) * pixels).toFloat()

        val border = Path().apply {
            moveTo(x(outline.first()), y(outline.first()))
            for (i in 1 until outline.size) lineTo(x(outline[i]), y(outline[i]))
            close()
        }
        val outside = Path().apply {
            fillType = PathFillType.EvenOdd
            addRect(androidx.compose.ui.geometry.Rect(Offset.Zero, size))
            addPath(border)
        }
        drawPath(outside, Color(0x350D2036))
        drawPath(border, Color(0xC7FFFFFF), style = Stroke(width = 3.4.dp.toPx()))
        drawPath(border, BoundaryBlue, style = Stroke(width = 1.8.dp.toPx()))

        if (fix != null) {
            val point = Offset(x(fix.center), y(fix.center))
            val meters = 40075016.69 * cos(Math.toRadians(fix.point.latitude))
            val radius = (fix.accuracyMeters * pixels / meters).toFloat().coerceAtLeast(13.dp.toPx())
            val blue = PositionBlue
            drawCircle(blue.copy(alpha = 0.17f), radius, point)
            drawCircle(blue.copy(alpha = 0.5f), radius, point, style = Stroke(1.dp.toPx()))
        }
    }
}

// Above the markers so the dot remains visible at the park. The canvas never handles taps.
@Composable
internal fun BoxScope.PositionDot(camera: Camera, fix: MapFix) {
    Canvas(Modifier.matchParentSize().testTag("my_position")) {
        val pixels = camera.worldSize * density
        val point = Offset(center.x + ((fix.center.x - camera.center.x) * pixels).toFloat(),
            center.y + ((fix.center.y - camera.center.y) * pixels).toFloat())
        drawCircle(Color.White, 8.dp.toPx(), point)
        drawCircle(PositionBlue, 5.5.dp.toPx(), point)
    }
}
