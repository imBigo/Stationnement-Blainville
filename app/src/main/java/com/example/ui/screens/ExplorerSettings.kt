package com.example.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.loisirs.MapStatus
import com.example.loisirs.localTime
import java.time.Instant

@Composable
internal fun ExplorerSettings(status: MapStatus, refresh: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    PixelSettingsCategory(title = "Explorer") {
        Text("Vérification automatique à la première ouverture de la journée.",
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        SourceCheck(Icons.Rounded.Place, "Lieux", status.directory?.checked, status.placesFailed, "places_checked")
        PixelRowDivider()
        SourceCheck(Icons.Rounded.Map, "Districts et pistes cyclables", status.layers?.checked, status.layersFailed,
            "paths_checked")
        FilledTonalButton(
            onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                refresh()
            },
            enabled = !status.busy && status.layers != null,
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp)
                .heightIn(min = 48.dp).testTag("explorer_refresh"),
        ) {
            if (status.busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            else Icon(Icons.Rounded.Refresh, null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(when {
                status.busy -> "Vérification en cours…"
                status.placesFailed || status.layersFailed -> "Réessayer"
                else -> "Actualiser maintenant"
            })
        }
    }
}

@Composable
private fun SourceCheck(icon: ImageVector, label: String, time: Long?, failed: Boolean, tag: String) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Icon(icon, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            val date = time?.takeIf { it > 0L }?.let { localTime.format(Instant.ofEpochMilli(it)) }
            Text(when {
                time == null -> "Chargement…"
                failed -> "Échec · " + (date?.let { "En mémoire depuis le $it" } ?: "Copie intégrée")
                date == null -> "Copie intégrée"
                else -> "Vérifiés le $date"
            }, Modifier.testTag(tag), style = MaterialTheme.typography.bodySmall,
                color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
