package com.example.loisirs

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import kotlin.math.abs

// Keep small, city-relative coordinates for float precision. Project once, then pan
// and scale the paths without rebuilding all municipal vertices on each frame.
private val origin = ParkPoint(45.68, -73.86).project()
private const val Units = 33554432.0 // Web Mercator at zoom 17

private fun Path.addLine(points: List<World>) {
    points.forEachIndexed { i, point ->
        val x = ((point.x - origin.x) * Units).toFloat()
        val y = ((point.y - origin.y) * Units).toFloat()
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
}

private class LayerPaths(data: CityLayers) {
    val districts = data.districts.associateWith { district ->
        Path().apply { addLine(district.boundary); close() }
    }
    val bikes = CycleKind.entries.associateWith { kind ->
        Path().apply { for (line in data.sections) if (line.kind == kind) addLine(line.points) }
    }
}

private fun DrawScope.routeLine(path: Path, kind: CycleKind, unit: Float, width: Float) {
    val effect = if (kind.dash > 0f) PathEffect.dashPathEffect(
        floatArrayOf(kind.dash * unit, 4.5f * unit)) else null
    drawPath(path, kind.color, style = Stroke(width * unit, cap = StrokeCap.Round,
        join = StrokeJoin.Round, pathEffect = effect))
}

@Composable
internal fun RouteSample(kind: CycleKind) {
    Canvas(Modifier.size(width = 36.dp, height = 20.dp)) {
        val line = Path().apply { moveTo(0f, center.y); lineTo(size.width, center.y) }
        drawPath(line, Color.White, style = Stroke(5.dp.toPx(), cap = StrokeCap.Round))
        routeLine(line, kind, density, 3f)
    }
}

@Composable
internal fun BoxScope.MunicipalLayers(
    data: CityLayers, choice: LayerChoice, camera: Camera, anchors: List<World>,
) {
    val paths = remember(data) { LayerPaths(data) }
    val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.DEFAULT_BOLD
        textAlign = Paint.Align.CENTER
    } }
    Canvas(Modifier.matchParentSize().testTag("municipal_layers")) {
        val pixels = camera.worldSize * density
        fun screen(p: World) = Offset(center.x + ((p.x - camera.center.x) * pixels).toFloat(),
            center.y + ((p.y - camera.center.y) * pixels).toFloat())
        val scale = (pixels / Units).toFloat()
        val unit = density / scale
        val start = screen(origin)
        withTransform({
            translate(start.x, start.y)
            scale(scale, scale, Offset.Zero)
        }) {
            if (choice.districts) {
                for ((district, path) in paths.districts) {
                    val opacity = when {
                        choice.selectedDistricts.isEmpty() -> if (choice.bikes.isEmpty()) 0.24f else 0.14f
                        district.number in choice.selectedDistricts -> 0.29f
                        else -> 0.045f
                    }
                    drawPath(path, district.color.copy(alpha = opacity))
                    drawPath(path, Color(0xBFFFFFFF), style = Stroke(2.7f * unit))
                    drawPath(path, Color(0xCF474567), style = Stroke(1.15f * unit))
                }
                for ((district, path) in paths.districts) {
                    if (district.number in choice.selectedDistricts) {
                        drawPath(path, district.color, style = Stroke(2.8f * unit))
                    }
                }
            }
            val width = if (camera.zoom < 13) 1.8f else 2.8f
            for ((kind, path) in paths.bikes) if (kind in choice.bikes) {
                drawPath(path, Color(0xF5FFFFFF), style = Stroke((width + 1.7f) * unit,
                    cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            for ((kind, path) in paths.bikes) if (kind in choice.bikes) {
                routeLine(path, kind, unit, width)
            }
        }
        if (!choice.districts) return@Canvas
        // District numbers have their own shape and never cover a place badge.
        val drawn = mutableListOf<Offset>()
        for (district in data.districts) {
            if (choice.selectedDistricts.isNotEmpty() && district.number !in choice.selectedDistricts) continue
            val at = screen(district.label)
            if (at.x !in 0f..size.width || at.y !in 0f..size.height) continue
            if (anchors.any { (screen(it) - at).getDistance() < 39.dp.toPx() }) continue
            if (drawn.any { abs(it.x - at.x) < 34.dp.toPx() && abs(it.y - at.y) < 24.dp.toPx() }) continue
            drawn += at
            val half = if (district.number < 10) 12.dp.toPx() else 15.dp.toPx()
            val height = 10.dp.toPx()
            val radius = 6.dp.toPx()
            val canvas = drawContext.canvas.nativeCanvas
            paint.style = Paint.Style.FILL
            paint.color = Color.White.toArgb()
            canvas.drawRoundRect(at.x - half, at.y - height, at.x + half, at.y + height, radius, radius, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1.7.dp.toPx()
            paint.color = district.color.toArgb()
            canvas.drawRoundRect(at.x - half, at.y - height, at.x + half, at.y + height, radius, radius, paint)
            paint.style = Paint.Style.FILL
            paint.color = 0xFF182439.toInt()
            paint.textSize = 11.dp.toPx()
            canvas.drawText("D${district.number}", at.x, at.y - (paint.ascent() + paint.descent()) / 2, paint)
        }
    }
}
