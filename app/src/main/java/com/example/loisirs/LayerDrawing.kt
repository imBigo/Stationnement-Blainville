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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import kotlin.math.abs

private fun routeStroke(kind: CycleKind, unit: Float, width: Float): Stroke {
    val effect = if (kind.dash > 0f) PathEffect.dashPathEffect(
        floatArrayOf(kind.dash * unit, 4.5f * unit)) else null
    return Stroke(width * unit, cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = effect)
}

private class LayerStrokes(camera: Camera, bikes: Set<CycleKind>) {
    private val unit = (LayerUnits / camera.worldSize).toFloat()
    private val width = if (camera.zoom < 13) 1.8f else 2.8f
    val districtHalo = Stroke(2.7f * unit)
    val districtBorder = Stroke(1.15f * unit)
    val districtSelected = Stroke(2.8f * unit)
    val routeHalo = Stroke((width + 1.7f) * unit, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val routes = bikes.associateWith { routeStroke(it, unit, width) }
}

@Composable
internal fun RouteSample(kind: CycleKind) {
    Canvas(Modifier.size(width = 36.dp, height = 20.dp)) {
        val line = Path().apply { moveTo(0f, center.y); lineTo(size.width, center.y) }
        drawPath(line, Color.White, style = Stroke(5.dp.toPx(), cap = StrokeCap.Round))
        drawPath(line, kind.color, style = routeStroke(kind, density, 3f))
    }
}

@Composable
internal fun BoxScope.MunicipalLayers(
    data: CityLayers, choice: LayerChoice, camera: Camera, anchors: List<World>,
) {
    val viewport = remember(data, choice.districts, choice.bikes) {
        LayerViewport(data.geometry, choice.districts, choice.bikes)
    }
    val strokes = remember(camera.zoom, choice.bikes) { LayerStrokes(camera, choice.bikes) }
    val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.DEFAULT_BOLD
        textAlign = Paint.Align.CENTER
    } }
    Canvas(Modifier.matchParentSize().testTag("municipal_layers")) {
        val paths = viewport.paths(camera, size.width / density.toDouble(), size.height / density.toDouble())
        val pixels = camera.worldSize * density
        fun screen(p: World) = Offset(center.x + ((p.x - camera.center.x) * pixels).toFloat(),
            center.y + ((p.y - camera.center.y) * pixels).toFloat())
        val scale = (pixels / LayerUnits).toFloat()
        val start = screen(layerOrigin)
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
                    drawPath(path, Color(0xBFFFFFFF), style = strokes.districtHalo)
                    drawPath(path, Color(0xCF474567), style = strokes.districtBorder)
                }
                for ((district, path) in paths.districts) {
                    if (district.number in choice.selectedDistricts) {
                        drawPath(path, district.color, style = strokes.districtSelected)
                    }
                }
            }
            for ((_, path) in paths.bikes) {
                drawPath(path, Color(0xF5FFFFFF), style = strokes.routeHalo)
            }
            for ((kind, path) in paths.bikes) {
                drawPath(path, kind.color, style = strokes.routes.getValue(kind))
            }
        }
        if (!choice.districts) return@Canvas
        // District numbers have their own shape and never cover a place badge.
        val drawn = mutableListOf<Offset>()
        for ((district, _) in paths.districts) {
            if (choice.selectedDistricts.isNotEmpty() && district.number !in choice.selectedDistricts) continue
            val at = screen(district.label)
            if (at.x !in 0f..size.width || at.y !in 0f..size.height) continue
            val clearance = 39.dp.toPx()
            if (anchors.any { (screen(it) - at).getDistanceSquared() < clearance * clearance }) continue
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
