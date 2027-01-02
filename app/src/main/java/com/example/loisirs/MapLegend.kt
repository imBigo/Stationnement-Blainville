package com.example.loisirs

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.components.openExternalUrl

@Composable
internal fun MapLegend(tick: () -> Unit, choice: LayerChoice, dismiss: () -> Unit) {
    SlidingSheet("Légende de la carte", "recreation_legend", tick, dismiss) {
        SectionTitle("État des parcs")
        LegendRow("Ouvert", "Au moins une surface est ouverte.") {
            MarkerBadge(ClusterStatus(Condition.OPEN, 1, 1))
        }
        LegendRow("Fermé") { MarkerBadge(ClusterStatus(Condition.CLOSED, 0, 1)) }
        LegendRow("Fermé temporairement") {
            MarkerBadge(ClusterStatus(Condition.CLOSED, 0, 1), iconState = Condition.TEMPORARY)
        }
        LegendRow("Hors horaire", "En dehors des heures d’ouverture.") {
            MarkerBadge(ClusterStatus(Condition.OUTSIDE, 0, 1))
        }
        LegendRow("À vérifier", "État non confirmé.") {
            MarkerBadge(ClusterStatus(Condition.UNKNOWN, 0, 1))
        }

        SectionTitle("Parcs regroupés", divider = true)
        LegendRow("3 parcs fermés") { MarkerBadge(ClusterStatus(Condition.CLOSED, 0, 3)) }
        LegendRow("1 parc ouvert sur 3") { MarkerBadge(ClusterStatus(Condition.OPEN, 1, 3)) }
        Text("Touche un groupe pour zoomer ou un parc pour voir sa fiche.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp))

        SectionTitle("Autres repères", divider = true)
        LegendRow("Parc favori") { FavoriteBadge() }
        LegendRow("Hors filtre", "Sans résultat, les repères restent visibles en gris.") {
            MarkerBadge(ClusterStatus(Condition.CLOSED, 0, 1), muted = true)
        }
        MapReferenceRows(choice)
    }
}

@Composable
internal fun MapReferenceRows(choice: LayerChoice) {
    LegendRow("Couches", "Touche un district pour l’ajouter. Pour le retirer, décoche-le dans « Couches ». Touche une piste pour en voir le type.") {
        Icon(Icons.Rounded.Layers, null, tint = MaterialTheme.colorScheme.primary)
    }
    if (choice.districts) LegendRow("Districts", "Le numéro correspond au district de la Ville.") {
        Text("D1", style = MaterialTheme.typography.labelLarge)
    }
    for (kind in CycleKind.entries) if (kind in choice.bikes) {
        LegendRow(kind.label) { RouteSample(kind) }
    }
    LegendRow("Zoom", "Touche deux fois pour agrandir ou une fois avec deux doigts pour réduire. Au deuxième toucher, garde le doigt sur la carte et glisse pour ajuster le zoom.") {
        Icon(Icons.Rounded.ZoomIn, null, tint = MaterialTheme.colorScheme.primary)
    }
    LegendRow("Ma position", "Le cercle indique la précision. Le point disparaît après deux minutes ou quand tu quittes la carte.") {
        Canvas(Modifier.size(34.dp)) {
            drawCircle(PositionBlue.copy(alpha = 0.17f))
            drawCircle(PositionBlue.copy(alpha = 0.5f), style = Stroke(1.dp.toPx()))
            drawCircle(Color.White, 8.dp.toPx())
            drawCircle(PositionBlue, 5.5.dp.toPx())
        }
    }
    LegendRow("Limite approximative de Blainville") {
        Canvas(Modifier.size(34.dp)) {
            val start = Offset(0f, center.y)
            val end = Offset(size.width, center.y)
            drawLine(Color.White, start, end, strokeWidth = 4.dp.toPx())
            drawLine(BoundaryBlue, start, end, strokeWidth = 2.dp.toPx())
        }
    }
}

@Composable
internal fun LegendRow(label: String, hint: String? = null, symbol: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).padding(vertical = 5.dp)
        .semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.width(50.dp), contentAlignment = Alignment.Center) { symbol() }
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.titleSmall)
            if (hint != null) Text(hint, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun MapCredits(dismiss: () -> Unit) {
    MapPanel("Crédits de la carte", dismiss) {
        SectionTitle("Fond de carte")
        Text("OpenStreetMap fournit les images de la zone affichée.",
            style = MaterialTheme.typography.bodyMedium)
        CreditLink("© contributeurs OpenStreetMap", "https://www.openstreetmap.org/copyright")

        SectionTitle("Districts et pistes cyclables", divider = true)
        Text("Tracés de la Ville de Blainville. La date de vérification figure dans Réglages, sous Explorer. La carte ne précise pas l’état des pistes.",
            style = MaterialTheme.typography.bodyMedium)
        CreditLink("Carte interactive de la Ville", "https://blainville.ca/carte-interactive")
        SectionTitle("Limite de Blainville", divider = true)
        Text("Adapté de Statistique Canada, Fichier des limites des subdivisions de recensement, 2025.",
            style = MaterialTheme.typography.bodyMedium)
        Text("Cela ne constitue pas une approbation de ce produit par Statistique Canada.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp))
        CreditLink("Licence de Statistique Canada", "https://www.statcan.gc.ca/fr/avis/licence-ouverte")
    }
}

@Composable
private fun CreditLink(label: String, url: String) {
    val context = LocalContext.current
    TextButton(onClick = { openExternalUrl(context, url) }, contentPadding = PaddingValues(0.dp)) {
        Text(label, Modifier.weight(1f, fill = false))
        Spacer(Modifier.width(6.dp))
        Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, Modifier.size(16.dp))
    }
}

@Composable
private fun SectionTitle(label: String, divider: Boolean = false) {
    if (divider) HorizontalDivider(Modifier.padding(vertical = 12.dp),
        color = MaterialTheme.colorScheme.outlineVariant)
    Text(label, Modifier.padding(bottom = 6.dp).semantics { heading() },
        color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
}

@Composable
internal fun MapPanel(title: String, dismiss: () -> Unit, body: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = dismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val colors = MaterialTheme.colorScheme
        Surface(Modifier.padding(horizontal = 16.dp, vertical = 24.dp).widthIn(max = 480.dp).fillMaxWidth(),
            shape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
            color = colors.surfaceContainer, contentColor = colors.onSurface) {
            Column {
                Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(start = 20.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(title, Modifier.weight(1f).semantics { heading() },
                        style = MaterialTheme.typography.titleLarge)
                    IconButton(onClick = dismiss) { Icon(Icons.Rounded.Close, "Fermer") }
                }
                HorizontalDivider(color = colors.outlineVariant)
                Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState())
                    .padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 18.dp), content = body)
            }
        }
    }
}
