package com.example.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.BlainvilleTimeRules
import com.example.ui.components.statusIconFor
import com.example.ui.components.statusSelectedDaySummary
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.statusPaletteFor
import com.example.ui.viewmodel.PastNight

@Composable
internal fun HistoryShortcut(nights: List<PastNight>, open: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val dark = LocalIsDarkTheme.current
    val haptics = LocalHapticFeedback.current
    Surface(
        onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            open()
        },
        modifier = Modifier.fillMaxWidth().testTag("nav_history"),
        shape = RoundedCornerShape(22.dp),
        color = colors.surfaceContainer,
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 14.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.CalendarMonth, null, Modifier.size(21.dp), colors.primary)
                Text("Historique", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold)
                if (nights.isNotEmpty()) {
                    val start = nights.first().date
                    val end = nights.last().date
                    val from = if (start.month == end.month) start.dayOfMonth.toString()
                        else BlainvilleTimeRules.formatDayShortMonthFr(start)
                    Text("$from – ${BlainvilleTimeRules.formatDayShortMonthFr(end)}",
                        style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                }
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(22.dp), colors.primary)
            }
            if (nights.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth().testTag("recent_nights")) {
                    for ((date, status) in nights) {
                        val summary = status?.let(::statusSelectedDaySummary) ?: "Non renseigné"
                        Column(
                            Modifier.weight(1f).clearAndSetSemantics {
                                contentDescription = "${BlainvilleTimeRules.formatFullDateFr(date)}, $summary"
                            },
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Text(date.dayOfMonth.toString(), style = MaterialTheme.typography.labelMedium,
                                color = colors.onSurfaceVariant)
                            Icon(status?.let(::statusIconFor) ?: Icons.Rounded.Remove, null, Modifier.size(19.dp),
                                tint = if (status == null) colors.onSurfaceVariant
                                    else statusPaletteFor(status, dark).accent)
                        }
                    }
                }
            }
        }
    }
}
