package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.BlainvilleTimeRules
import com.example.domain.DiagnosticInspectionResult
import com.example.domain.ParkingStatus
import com.example.ui.theme.MonoFontFamily
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DailyCheckTimePickerDialog(
    initialHour: Int,
    initialMinute: Int,
    onDismiss: () -> Unit,
    onConfirm: (hour: Int, minute: Int) -> Unit,
) {
    val state = rememberTimePickerState(
        initialHour = initialHour.coerceIn(17, 23),
        initialMinute = initialMinute.coerceIn(0, 59),
        is24Hour = true,
    )
    val isTooEarly = state.hour < 17

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Heure quotidienne de vérification") },
        text = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "La Ville de Blainville publie le statut à compter de 17 h 00 (heure de Blainville). Choisissez une heure entre 17 h 00 et 23 h 59.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TimePicker(state = state)
                if (isTooEarly) {
                    Text(
                        text = "L'heure ne peut pas être antérieure à 17 h 00.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(state.hour.coerceAtLeast(17), state.minute) },
                enabled = !isTooEarly,
                modifier = Modifier.testTag("time_picker_confirm_button"),
            ) {
                Text("Enregistrer")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Annuler")
            }
        },
    )
}

@Composable
fun TestNotificationChooserDialog(
    onDismiss: () -> Unit,
    onSendTest: (ParkingStatus) -> Unit,
) {
    val options = listOf(
        ParkingStatus.AUTHORIZED_EVEN to "🟢 Autorisé — Adresses paires",
        ParkingStatus.AUTHORIZED_ODD to "🟢 Autorisé — Adresses impaires",
        ParkingStatus.PARTIALLY_AUTHORIZED_EVEN to "🟡 Partiellement autorisé — Paires",
        ParkingStatus.PROHIBITED to "🔴 Stationnement interdit",
        ParkingStatus.UNAVAILABLE to "⚠️ Statut non confirmé (rappel 19 h)",
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Tester une notification") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Choisissez un scénario à afficher immédiatement dans la barre de notifications Android :",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                options.forEach { (status, label) ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                onSendTest(status)
                                onDismiss()
                            },
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Fermer")
            }
        },
    )
}

@Composable
fun DeveloperDateInspectorCard(
    selectedDate: LocalDate,
    isInspecting: Boolean,
    result: DiagnosticInspectionResult?,
    onSelectDate: (LocalDate) -> Unit,
    onInspectLive: () -> Unit,
    onInspectCache: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.BugReport,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Column {
                    Text(
                        text = "Inspecteur de date (Diagnostic)",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Vérifie l'extraction municipale pour une date précise sans envoyer de notification.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // Date stepper
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    IconButton(
                        onClick = { onSelectDate(selectedDate.minusDays(1)) },
                        modifier = Modifier.testTag("diag_prev_day"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                            contentDescription = "Jour précédent",
                        )
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = BlainvilleTimeRules.formatFullDateFr(selectedDate),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = selectedDate.toString(),
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(
                        onClick = { onSelectDate(selectedDate.plusDays(1)) },
                        modifier = Modifier.testTag("diag_next_day"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = "Jour suivant",
                        )
                    }
                }
            }

            // Quick date presets
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val tonight = BlainvilleTimeRules.resolveNightContext(
                    BlainvilleTimeRules.nowBlainville(),
                ).targetRestrictionDate
                OutlinedButton(
                    onClick = { onSelectDate(tonight) },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text("Ce soir", style = MaterialTheme.typography.labelMedium)
                }
                OutlinedButton(
                    onClick = { onSelectDate(tonight.minusDays(1)) },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text("Hier", style = MaterialTheme.typography.labelMedium)
                }
                OutlinedButton(
                    onClick = { onSelectDate(LocalDate.of(selectedDate.year, 11, 15)) },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text("15 nov.", style = MaterialTheme.typography.labelMedium)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = onInspectLive,
                    enabled = !isInspecting,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("diag_inspect_live_button"),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    if (isInspecting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Text("Site en direct")
                }
                OutlinedButton(
                    onClick = onInspectCache,
                    enabled = !isInspecting,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Text("Cache local")
                }
            }

            if (result != null) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "Résultat (${if (result.inspectedFromLiveNetwork) "en direct" else "cache"})",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = "Statut interprété : ${result.resolvedStatus.officialCodeLabel}",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "En saison hivernale : ${if (result.inWinterSeason) "Oui" else "Non"} · Tableau trouvé : ${if (result.foundCalendarTable) "Oui" else "Non"} (${result.totalRowsParsed} lignes)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (result.matchedRow != null) {
                            Text(
                                text = "Date brute : « ${result.matchedRow.rawDateText} »",
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                            )
                            Text(
                                text = "Texte municipal : « ${result.matchedRow.rawStatusText} »",
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                            )
                        } else {
                            Text(
                                text = "Aucune ligne exacte trouvée pour ${result.requestedDate}.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (!result.errorMessage.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "Erreur : ${result.errorMessage}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                        result.warnings.take(3).forEach { w ->
                            Text(
                                text = "• $w",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}
