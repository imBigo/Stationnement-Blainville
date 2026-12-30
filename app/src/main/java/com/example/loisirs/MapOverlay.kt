package com.example.loisirs

import android.content.res.Resources
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.components.openExternalUrl
import kotlin.math.*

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
        drawPath(border, Color(0xE52D609E), style = Stroke(width = 1.8.dp.toPx()))

        if (fix != null) {
            val point = Offset(x(fix.center), y(fix.center))
            val meters = 40075016.69 * cos(Math.toRadians(fix.point.latitude))
            val radius = (fix.accuracyMeters * pixels / meters).toFloat().coerceAtLeast(13.dp.toPx())
            val blue = Color(0xFF1264EE)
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
        drawCircle(Color(0xFF1264EE), 5.5.dp.toPx(), point)
    }
}

@Composable
internal fun MapInfo(dismiss: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(onDismissRequest = dismiss,
        title = { Text("Lire la carte") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Un parc est en vert si au moins une surface est ouverte. Le rouge indique une fermeture, l’orange une installation hors horaire et le gris avec un ? un état à vérifier.")
                Text("Le chiffre indique le nombre de parcs regroupés. « 1/3 » indique un parc ouvert sur trois. Touche le groupe pour agrandir la carte.")
                Text("L’étoile signale un favori. Si aucun résultat ne correspond aux filtres, les repères sont grisés.")
                Text("Ma position", style = MaterialTheme.typography.titleSmall)
                Text("Le point bleu indique ta dernière position et le cercle sa précision. Le point disparaît après deux minutes ou quand tu quittes la carte. Le fond de carte utilise des images demandées à OpenStreetMap pour la zone affichée.")
                HorizontalDivider()
                Text("Le contour bleu indique la limite approximative de Blainville.",
                    style = MaterialTheme.typography.bodySmall)
                Text("Adapté de Statistique Canada, Fichier des limites des subdivisions de recensement, 2025. Cela ne constitue pas une approbation de ce produit par Statistique Canada.",
                    style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { openExternalUrl(context, "https://www.statcan.gc.ca/fr/avis/licence-ouverte") }) {
                    Text("Licence de Statistique Canada")
                }
                TextButton(onClick = { openExternalUrl(context, "https://www.openstreetmap.org/copyright") }) {
                    Text("© contributeurs OpenStreetMap")
                }
            }
        }, confirmButton = { TextButton(onClick = dismiss) { Text("Fermer") } })
}
