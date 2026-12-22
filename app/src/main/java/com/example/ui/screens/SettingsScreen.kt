package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AccessTime
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Policy
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.network.BlainvilleWebClient
import com.example.domain.AppThemeMode
import com.example.domain.BlainvilleTimeRules
import com.example.domain.NotificationFilterMode
import com.example.domain.ParkingStatus
import com.example.ui.components.openAndroidBatteryOptimizationSettings
import com.example.ui.components.openAndroidNotificationSettings
import com.example.ui.components.openExternalUrl
import com.example.ui.theme.MonoFontFamily
import com.example.ui.viewmodel.SettingsUiState
import java.time.LocalDate

@Composable
fun SettingsScreen(
    uiState: SettingsUiState,
    onToggleNotifications: (Boolean) -> Unit,
    onChangeDailyCheckTime: (Int, Int) -> Unit,
    onChangeFilterMode: (NotificationFilterMode) -> Unit,
    onToggleFailureNotifications: (Boolean) -> Unit,
    onChangeThemeMode: (AppThemeMode) -> Unit,
    onSendTestNotification: (ParkingStatus) -> Unit,
    onSelectInspectionDate: (LocalDate) -> Unit,
    onRunDateInspection: (Boolean) -> Unit,
    onClearLogs: () -> Unit,
    onDismissFeedback: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val prefs = uiState.preferences
    val scrollState = rememberScrollState()

    var showTimePicker by remember { mutableStateOf(false) }
    var showTestDialog by remember { mutableStateOf(false) }
    var showLogsExpanded by remember { mutableStateOf(false) }

    if (showTimePicker) {
        DailyCheckTimePickerDialog(
            initialHour = prefs.dailyCheckHour,
            initialMinute = prefs.dailyCheckMinute,
            onDismiss = { showTimePicker = false },
            onConfirm = { h, m ->
                onChangeDailyCheckTime(h, m)
                showTimePicker = false
            },
        )
    }

    if (showTestDialog) {
        TestNotificationChooserDialog(
            onDismiss = { showTestDialog = false },
            onSendTest = onSendTestNotification,
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 640.dp)
                .verticalScroll(scrollState)
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Header
            Column {
                Text(
                    text = stringResource(R.string.nav_settings),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = "Notifications, apparence et diagnostics",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            // Transient Feedback Banner
            AnimatedVisibility(visible = !uiState.feedbackMessage.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = uiState.feedbackMessage.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = onDismissFeedback) {
                            Text("OK")
                        }
                    }
                }
            }

            // SECTION 1: Notifications
            SettingsSectionCard(
                title = "Notifications automatiques",
                icon = Icons.Rounded.NotificationsActive,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(
                            text = "Vérification quotidienne automatique",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            text = "Actif automatiquement du 14 novembre au 20 mars (heure de Blainville).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = prefs.notificationsEnabled,
                        onCheckedChange = onToggleNotifications,
                        modifier = Modifier.testTag("notifications_enabled_switch"),
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // Configurable daily time (default 17:05, min 17:00)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { showTimePicker = true }
                        .padding(vertical = 8.dp)
                        .testTag("daily_time_picker_row"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AccessTime,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Column {
                            Text(
                                text = "Heure de vérification quotidienne",
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                text = "Minimum 17 h 00 (par défaut : 17 h 05)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                    ) {
                        Text(
                            text = BlainvilleTimeRules.formatTime24h(prefs.dailyCheckHour, prefs.dailyCheckMinute),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // Notification filter preferences
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Quand notifier",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    NotificationFilterMode.entries.forEach { mode ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onChangeFilterMode(mode) }
                                .padding(vertical = 6.dp)
                                .testTag("filter_mode_${mode.name.lowercase()}"),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = prefs.notificationFilterMode == mode,
                                onClick = { onChangeFilterMode(mode) },
                            )
                            Column(modifier = Modifier.padding(start = 6.dp)) {
                                Text(
                                    text = mode.labelFr,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                )
                                Text(
                                    text = mode.descriptionFr,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // Failure / Unconfirmed Fallback Notifications
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(
                            text = "Notifications d'échec (rappel 19 h)",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            text = "Alerte locale autonome vers 19 h si le statut n'a pas pu être confirmé (même hors ligne).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = prefs.failureNotificationsEnabled,
                        onCheckedChange = onToggleFailureNotifications,
                        modifier = Modifier.testTag("failure_notifications_switch"),
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // Test Notification + Android System Settings Shortcuts
                Button(
                    onClick = { showTestDialog = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("test_notification_button"),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Notifications,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Tester une notification")
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = { openAndroidNotificationSettings(context) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("android_notif_settings_button"),
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Text("Notifs Android", style = MaterialTheme.typography.labelMedium)
                    }
                    OutlinedButton(
                        onClick = { openAndroidBatteryOptimizationSettings(context) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("android_battery_settings_button"),
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.BatterySaver,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Batterie", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }

            // SECTION 2: Appearance / Theme
            SettingsSectionCard(
                title = "Apparence",
                icon = Icons.Rounded.Palette,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AppThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = prefs.themeMode == mode,
                            onClick = { onChangeThemeMode(mode) },
                            label = { Text(mode.labelFr) },
                            modifier = Modifier.testTag("theme_mode_${mode.name.lowercase()}"),
                        )
                    }
                }
            }

            // SECTION 3: Background Execution & Status Diagnostics
            SettingsSectionCard(
                title = "État du service en arrière-plan",
                icon = Icons.Rounded.Terminal,
            ) {
                DiagnosticKeyValueRow(
                    label = "Dernière exécution en arrière-plan",
                    value = prefs.lastBackgroundRunEpochMillis?.let {
                        BlainvilleTimeRules.formatEpochDateTimeFr(it)
                    } ?: "Aucune exécution enregistrée",
                )
                DiagnosticKeyValueRow(
                    label = "Prochaine exécution planifiée",
                    value = prefs.nextScheduledRunEpochMillis?.let {
                        BlainvilleTimeRules.formatEpochDateTimeFr(it)
                    } ?: if (prefs.notificationsEnabled) "Non planifiée" else "Désactivée",
                )
                DiagnosticKeyValueRow(
                    label = "Dernière récupération réussie",
                    value = prefs.lastSuccessfulFetchEpochMillis?.let {
                        BlainvilleTimeRules.formatEpochDateTimeFr(it)
                    } ?: "Aucune récupération réussie",
                )
                if (!prefs.lastErrorMessage.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                    ) {
                        Column(modifier = Modifier.fillMaxWidth().padding(10.dp)) {
                            Text(
                                text = "Dernière erreur",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = prefs.lastErrorMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // Local Diagnostic Log Viewer
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Journal local (${uiState.diagnosticLogs.size} entrées)",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(
                            onClick = { showLogsExpanded = !showLogsExpanded },
                            modifier = Modifier.testTag("toggle_logs_button"),
                        ) {
                            Text(if (showLogsExpanded) "Masquer" else "Afficher")
                        }
                        if (uiState.diagnosticLogs.isNotEmpty()) {
                            TextButton(
                                onClick = onClearLogs,
                                modifier = Modifier.testTag("clear_logs_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Effacer")
                            }
                        }
                    }
                }

                AnimatedVisibility(visible = showLogsExpanded) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        if (uiState.diagnosticLogs.isEmpty()) {
                            Text(
                                text = "Le journal local est vide.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(12.dp),
                            )
                        } else {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                uiState.diagnosticLogs.take(40).forEach { entry ->
                                    Text(
                                        text = "${BlainvilleTimeRules.formatLogTimestampFr(entry.timestampEpochMillis)} [${entry.level}/${entry.source}] ${entry.message}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                        color = when (entry.level) {
                                            "ERROR" -> MaterialTheme.colorScheme.error
                                            "WARN" -> MaterialTheme.colorScheme.primary
                                            else -> MaterialTheme.colorScheme.onSurface
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // SECTION 4: Developer Date Inspection Tool
            DeveloperDateInspectorCard(
                selectedDate = uiState.inspectionTargetDate,
                isInspecting = uiState.isInspectingDate,
                result = uiState.inspectionResult,
                onSelectDate = onSelectInspectionDate,
                onInspectLive = { onRunDateInspection(true) },
                onInspectCache = { onRunDateInspection(false) },
            )

            // SECTION 5: About & Legal Disclaimer
            SettingsSectionCard(
                title = "À propos et avis juridique",
                icon = Icons.Rounded.Info,
            ) {
                Text(
                    text = "Stationnement Blainville (v1.0) — Outil autonome de suivi du stationnement hivernal de nuit à Blainville (Québec), du 15 novembre au 21 mars, sans compte utilisateur ni serveur tiers.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Policy,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = stringResource(R.string.disclaimer_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = stringResource(R.string.disclaimer_body),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                OutlinedButton(
                    onClick = { openExternalUrl(context, BlainvilleWebClient.URL_OVERNIGHT_PARKING) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_official_site_button"),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Stationnement de nuit (blainville.ca)")
                }

                OutlinedButton(
                    onClick = { openExternalUrl(context, BlainvilleWebClient.URL_MUNICIPAL_REGULATIONS) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.action_open_regulations))
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    content: @Composable () -> Unit,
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
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            content()
        }
    }
}

@Composable
private fun DiagnosticKeyValueRow(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
