package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerLayoutType
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.BlainvilleTimeRules
import com.example.domain.DiagnosticInspectionResult
import com.example.domain.ParkingStatus
import com.example.ui.components.statusIconFor
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.statusPaletteFor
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
    // Android can override portrait in multi-window mode and on large displays.
    val compact = LocalConfiguration.current.screenHeightDp < 600

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Heure de vérification") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (compact) {
                    TimeInput(state = state, modifier = Modifier.testTag("time_picker_compact"))
                } else {
                    TimePicker(
                        state = state,
                        layoutType = TimePickerLayoutType.Vertical,
                        modifier = Modifier.testTag("time_picker_vertical"),
                    )
                }
                if (isTooEarly) {
                    Text(
                        text = "Choisissez une heure à partir de 17\u00A0h\u00A000.",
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
    val isDark = LocalIsDarkTheme.current
    val options = listOf(
        ParkingStatus.AUTHORIZED_EVEN to "Côté PAIR · Autorisé",
        ParkingStatus.AUTHORIZED_ODD to "Côté IMPAIR · Autorisé",
        ParkingStatus.PARTIALLY_AUTHORIZED_EVEN to "Côté PAIR · Restrictions",
        ParkingStatus.PARTIALLY_AUTHORIZED_ODD to "Côté IMPAIR · Restrictions",
        ParkingStatus.PROHIBITED to "Stationnement interdit",
        ParkingStatus.UNAVAILABLE to "Statut indisponible (19\u00A0h)",
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Tester une notification") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                options.forEach { (status, label) ->
                    val palette = statusPaletteFor(status, isDark)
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
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                imageVector = statusIconFor(status),
                                contentDescription = null,
                                tint = palette.accent,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                            )
                        }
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
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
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
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = "Inspecteur de date",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            // Date stepper
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 2.dp),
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
                            fontWeight = FontWeight.SemiBold,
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
                FilledTonalButton(
                    onClick = { onSelectDate(tonight) },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text("Ce soir", style = MaterialTheme.typography.labelMedium)
                }
                FilledTonalButton(
                    onClick = { onSelectDate(tonight.minusDays(1)) },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text("Hier", style = MaterialTheme.typography.labelMedium)
                }
                FilledTonalButton(
                    onClick = { onSelectDate(LocalDate.of(selectedDate.year, 11, 15)) },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text("15\u00A0nov.", style = MaterialTheme.typography.labelMedium)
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
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "Résultat (${if (result.inspectedFromLiveNetwork) "en direct" else "cache"})",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = result.resolvedStatus.officialCodeLabel,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "En saison : ${if (result.inWinterSeason) "Oui" else "Non"} · Tableau : ${if (result.foundCalendarTable) "Oui" else "Non"} (${result.totalRowsParsed} lignes)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (result.matchedRow != null) {
                            Text(
                                text = "Date : « ${result.matchedRow.rawDateText} »",
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                            )
                            Text(
                                text = "Texte : « ${result.matchedRow.rawStatusText} »",
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                            )
                        } else {
                            Text(
                                text = "Aucune ligne trouvée pour ${result.requestedDate}.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (!result.errorMessage.isNullOrBlank()) {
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
