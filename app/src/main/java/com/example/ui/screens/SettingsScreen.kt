package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessTime
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.NotificationsPaused
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PhoneIphone
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.AppThemeMode
import com.example.domain.BlainvilleTimeRules
import com.example.domain.NotificationFilterMode
import com.example.notifications.NotificationSystemStatus
import com.example.ui.components.openAndroidBatteryOptimizationSettings
import com.example.ui.components.openAndroidNotificationSettings
import com.example.ui.theme.withDarkContrast
import com.example.ui.viewmodel.SettingsUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    uiState: SettingsUiState,
    notificationSystemStatus: NotificationSystemStatus = NotificationSystemStatus(),
    onAuthorizeNotifications: () -> Unit = {},
    onToggleNotifications: (Boolean) -> Unit,
    onChangeDailyCheckTime: (Int, Int) -> Unit,
    onChangeFilterMode: (NotificationFilterMode) -> Unit,
    onToggleFailureNotifications: (Boolean) -> Unit,
    onChangeThemeMode: (AppThemeMode) -> Unit,
    onOpenRemoteNotifications: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenAbout: () -> Unit,
    onDismissFeedback: () -> Unit,
    modifier: Modifier = Modifier,
    explorerSettings: @Composable () -> Unit = {},
) {
    val context = LocalContext.current
    val prefs = uiState.preferences
    val barkSettings = uiState.barkSettings
    val barkRecipients = uiState.barkRecipients
    val scrollState = rememberScrollState()
    val haptics = LocalHapticFeedback.current

    var showTimePicker by remember { mutableStateOf(false) }
    var showAlertTypesSheet by remember { mutableStateOf(false) }
    var showThemeSheet by remember { mutableStateOf(false) }
    var showAndroidSettingsSheet by remember { mutableStateOf(false) }

    if (showTimePicker) {
        DailyCheckTimePickerDialog(
            initialHour = prefs.dailyCheckHour,
            initialMinute = prefs.dailyCheckMinute,
            onDismiss = { showTimePicker = false },
            onConfirm = { hour, minute ->
                showTimePicker = false
                onChangeDailyCheckTime(hour, minute)
            },
        )
    }

    if (showAlertTypesSheet) {
        OptionPickerBottomSheet(
            title = "Types d'alertes",
            options = NotificationFilterMode.entries.map { mode ->
                PickerOption(
                    key = mode.name,
                    title = mode.labelFr,
                    subtitle = mode.descriptionFr,
                    selected = prefs.notificationFilterMode == mode,
                    testTag = "filter_${mode.name.lowercase()}",
                    onSelect = {
                        showAlertTypesSheet = false
                        onChangeFilterMode(mode)
                    },
                )
            },
            onDismiss = { showAlertTypesSheet = false },
        )
    }

    if (showThemeSheet) {
        OptionPickerBottomSheet(
            title = "Thème",
            options = AppThemeMode.entries.map { mode ->
                PickerOption(
                    key = mode.name,
                    title = mode.labelFr,
                    subtitle = null,
                    selected = prefs.themeMode == mode,
                    testTag = "theme_${mode.name.lowercase()}",
                    onSelect = {
                        showThemeSheet = false
                        onChangeThemeMode(mode)
                    },
                )
            },
            onDismiss = { showThemeSheet = false },
        )
    }

    if (showAndroidSettingsSheet) {
        AndroidSettingsModalSheet(
            onOpenNotificationSettings = {
                showAndroidSettingsSheet = false
                openAndroidNotificationSettings(context)
            },
            onOpenBatterySettings = {
                showAndroidSettingsSheet = false
                openAndroidBatteryOptimizationSettings(context)
            },
            onDismiss = { showAndroidSettingsSheet = false },
        )
    }

    val activeBarkCount = barkRecipients.count { it.enabled }
    val remoteSummary = when {
        !barkSettings.remoteNotificationsEnabled -> "Désactivées"
        activeBarkCount == 0 -> "Activées · Aucun appareil"
        else -> frenchPluralString(R.plurals.bark_active_recipients, activeBarkCount)
    }

    val showBlockedByAndroid = prefs.notificationsEnabled && notificationSystemStatus.isBlockedByAndroid

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 600.dp)
                .verticalScroll(scrollState)
                .padding(horizontal = 20.dp)
                .padding(top = 12.dp, bottom = 48.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Text(
                text = stringResource(R.string.nav_settings),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
            )

            // Compact system-blocked alert when user wants notifications but Android blocks them
            AnimatedVisibility(visible = showBlockedByAndroid) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.72f),
                    modifier = Modifier.testTag("settings_notifications_blocked_banner"),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.NotificationsOff,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = "Notifications bloquées par Android",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            onClick = onAuthorizeNotifications,
                            modifier = Modifier.testTag("settings_authorize_notifications_button"),
                        ) {
                            Text(
                                text = stringResource(R.string.action_enable_notifications),
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }

            // Transient confirmation pill
            AnimatedVisibility(visible = !uiState.feedbackMessage.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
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

            // CATEGORY 1 — NOTIFICATIONS
            PixelSettingsCategory(title = "Alertes de stationnement") {
                PixelSwitchRow(
                    icon = Icons.Rounded.NotificationsActive,
                    title = "Notifications automatiques",
                    summary = if (showBlockedByAndroid) {
                        "Bloquées dans les paramètres Android"
                    } else {
                        null
                    },
                    checked = prefs.notificationsEnabled,
                    onCheckedChange = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onToggleNotifications(it)
                    },
                    testTag = "notifications_enabled_switch",
                )
                PixelRowDivider()
                PixelValueRow(
                    icon = Icons.Rounded.AccessTime,
                    title = "Heure de vérification",
                    value = BlainvilleTimeRules.formatTime24h(prefs.dailyCheckHour, prefs.dailyCheckMinute),
                    enabled = prefs.notificationsEnabled,
                    onClick = { showTimePicker = true },
                    testTag = "daily_time_picker_row",
                )
                PixelRowDivider()
                PixelValueRow(
                    icon = Icons.Rounded.FilterList,
                    title = "Types d'alertes",
                    value = prefs.notificationFilterMode.compactLabelFr(),
                    enabled = prefs.notificationsEnabled,
                    onClick = { showAlertTypesSheet = true },
                    testTag = "notification_frequency_row",
                )
                PixelRowDivider()
                PixelSwitchRow(
                    icon = Icons.Rounded.NotificationsPaused,
                    title = "Rappel en cas d'échec",
                    summary = "Vers 19\u00A0h si le statut reste non confirmé",
                    checked = prefs.failureNotificationsEnabled,
                    enabled = prefs.notificationsEnabled,
                    onCheckedChange = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onToggleFailureNotifications(it)
                    },
                    testTag = "failure_notifications_switch",
                )
                PixelRowDivider()
                PixelNavigationRow(
                    icon = Icons.Rounded.PhoneIphone,
                    title = "Notifications iPhone",
                    summary = remoteSummary,
                    onClick = onOpenRemoteNotifications,
                    testTag = "settings_remote_notifications_row",
                )
            }

            explorerSettings()

            // CATEGORY 2 — APPARENCE
            PixelSettingsCategory(title = "Apparence") {
                PixelValueRow(
                    icon = Icons.Rounded.Palette,
                    title = "Thème",
                    value = prefs.themeMode.labelFr,
                    onClick = { showThemeSheet = true },
                    testTag = "settings_theme_row",
                )
            }

            // CATEGORY 3 — AVANCÉ
            PixelSettingsCategory(title = "Avancé") {
                PixelNavigationRow(
                    icon = Icons.Rounded.BugReport,
                    title = "Diagnostics",
                    summary = "Journal local, tests et inspecteur",
                    onClick = onOpenDiagnostics,
                    testTag = "settings_diagnostics_row",
                )
                PixelRowDivider()
                PixelNavigationRow(
                    icon = Icons.Rounded.PhoneAndroid,
                    title = "Paramètres Android",
                    summary = "Notifications système et batterie",
                    onClick = { showAndroidSettingsSheet = true },
                    testTag = "settings_android_row",
                )
            }

            // CATEGORY 4 — À PROPOS
            PixelSettingsCategory(title = "À propos") {
                PixelNavigationRow(
                    icon = Icons.Rounded.Info,
                    title = "À propos de l'application",
                    summary = "Mises à jour, partage et informations",
                    onClick = onOpenAbout,
                    testTag = "settings_about_row",
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AndroidSettingsModalSheet(
    onOpenNotificationSettings: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Paramètres Android",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 4.dp),
            )

            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    PixelNavigationRow(
                        icon = Icons.Rounded.Notifications,
                        title = "Notifications système",
                        summary = "Canaux, sons et permissions",
                        onClick = onOpenNotificationSettings,
                        testTag = "android_notif_settings_button",
                    )
                    PixelRowDivider()
                    PixelNavigationRow(
                        icon = Icons.Rounded.BatterySaver,
                        title = "Optimisation de la batterie",
                        summary = "Autoriser l'exécution en arrière-plan",
                        onClick = onOpenBatterySettings,
                        testTag = "android_battery_settings_button",
                    )
                }
            }
        }
    }
}

@Composable
internal fun PixelSettingsCategory(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title.uppercase(),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 8.dp),
        )
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                content()
            }
        }
    }
}

@Composable
internal fun PixelRowDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 56.dp, end = 16.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
    )
}

@Composable
internal fun PixelSwitchRow(
    icon: ImageVector,
    title: String,
    summary: String? = null,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (enabled) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
            },
            modifier = Modifier.size(22.dp),
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .alpha(if (enabled) 1f else 0.62f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (!summary.isNullOrBlank()) {
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                disabledCheckedThumbColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.78f),
                disabledCheckedTrackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.30f),
                disabledCheckedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.50f),
                disabledUncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.80f),
                disabledUncheckedTrackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                disabledUncheckedBorderColor = MaterialTheme.colorScheme.outline,
            ).withDarkContrast(),
            modifier = Modifier.testTag(testTag),
        )
    }
}

@Composable
internal fun PixelValueRow(
    icon: ImageVector,
    title: String,
    value: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
    testTag: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 16.dp)
            .alpha(if (enabled) 1f else 0.48f)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (enabled) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.size(22.dp),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun PixelNavigationRow(
    icon: ImageVector,
    title: String,
    summary: String? = null,
    onClick: () -> Unit,
    testTag: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 15.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (!summary.isNullOrBlank()) {
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
            modifier = Modifier.size(20.dp),
        )
    }
}

private data class PickerOption(
    val key: String,
    val title: String,
    val subtitle: String?,
    val selected: Boolean,
    val testTag: String,
    val onSelect: () -> Unit,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OptionPickerBottomSheet(
    title: String,
    options: List<PickerOption>,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            )

            options.forEach { option ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable(onClick = option.onSelect)
                        .padding(horizontal = 8.dp, vertical = 12.dp)
                        .testTag(option.testTag),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    RadioButton(
                        selected = option.selected,
                        onClick = option.onSelect,
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = option.title,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = if (option.selected) FontWeight.SemiBold else FontWeight.Normal,
                        )
                        if (!option.subtitle.isNullOrBlank()) {
                            Text(
                                text = option.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

internal fun NotificationFilterMode.compactLabelFr(): String = when (this) {
    NotificationFilterMode.ALL_NIGHTS -> "Toutes les nuits"
    NotificationFilterMode.PROHIBITED_AND_PARTIAL -> "Interdictions et partielles"
    NotificationFilterMode.PROHIBITED_ONLY -> "Interdictions seulement"
}
