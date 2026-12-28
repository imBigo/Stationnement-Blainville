package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PauseCircleOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.ScheduleSend
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.domain.BlainvilleTimeRules
import com.example.domain.ParkingStatus
import com.example.domain.ServiceHealthLevel
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.statusPaletteFor
import com.example.ui.viewmodel.SettingsUiState
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiagnosticsScreen(
    uiState: SettingsUiState,
    onBack: () -> Unit,
    onRefreshDiagnostics: () -> Unit = {},
    onRepairScheduling: () -> Unit = {},
    onScheduleBackgroundTest: () -> Unit = {},
    onSendTestNotification: (ParkingStatus) -> Unit,
    onSelectInspectionDate: (LocalDate) -> Unit,
    onRunDateInspection: (Boolean) -> Unit,
    onClearLogs: () -> Unit,
    onDismissFeedback: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val prefs = uiState.preferences
    val diag = uiState.backgroundDiagnostics
    val isDark = LocalIsDarkTheme.current
    val scrollState = rememberScrollState()
    val lifecycleOwner = LocalLifecycleOwner.current

    var showTestDialog by remember { mutableStateOf(false) }
    var showLogsExpanded by remember { mutableStateOf(false) }

    LaunchedEffect(
        prefs.lastBackgroundErrorEpochMillis,
        prefs.lastAndroidNotificationEpochMillis,
        prefs.nextScheduledRunEpochMillis,
    ) {
        onRefreshDiagnostics()
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                onRefreshDiagnostics()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    if (showTestDialog) {
        TestNotificationChooserDialog(
            onDismiss = { showTestDialog = false },
            onSendTest = onSendTestNotification,
        )
    }

    val healthPalette = when (diag.healthLevel) {
        ServiceHealthLevel.ACTIVE -> statusPaletteFor(ParkingStatus.AUTHORIZED_EVEN, isDark)
        ServiceHealthLevel.CHECK_CONFIG -> statusPaletteFor(ParkingStatus.PARTIALLY_AUTHORIZED_EVEN, isDark)
        ServiceHealthLevel.NOT_SCHEDULED -> statusPaletteFor(ParkingStatus.PROHIBITED, isDark)
        ServiceHealthLevel.DISABLED -> statusPaletteFor(ParkingStatus.UNAVAILABLE, isDark)
    }
    val healthIcon = when (diag.healthLevel) {
        ServiceHealthLevel.ACTIVE -> Icons.Rounded.CheckCircle
        ServiceHealthLevel.CHECK_CONFIG -> Icons.Rounded.WarningAmber
        ServiceHealthLevel.NOT_SCHEDULED -> Icons.Rounded.ErrorOutline
        ServiceHealthLevel.DISABLED -> Icons.Rounded.PauseCircleOutline
    }

    val latestBarkSuccess = remember(uiState.barkRecipients) {
        uiState.barkRecipients
            .filter { it.lastAcceptedAtEpochMillis != null }
            .maxByOrNull { it.lastAcceptedAtEpochMillis ?: 0L }
    }

    val lastAndroidNotifSummary = remember(
        prefs.lastAndroidNotificationEpochMillis,
        prefs.lastNotifiedStatus,
        prefs.lastNotifiedDateIso,
    ) {
        val statusLabel = prefs.lastNotifiedStatus?.let {
            ParkingStatus.fromNameOrUnavailable(it).displayTitle
        }
        val ts = prefs.lastAndroidNotificationEpochMillis
        when {
            ts != null && statusLabel != null ->
                "${BlainvilleTimeRules.formatEpochDateTimeFr(ts)} ($statusLabel)"
            ts != null ->
                BlainvilleTimeRules.formatEpochDateTimeFr(ts)
            prefs.lastNotifiedDateIso != null && statusLabel != null ->
                "${prefs.lastNotifiedDateIso} ($statusLabel)"
            else -> "Aucune notification Android envoyée"
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = { Text("Diagnostics") },
                windowInsets = WindowInsets(0, 0, 0, 0),
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("diagnostics_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Retour",
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = onRefreshDiagnostics,
                        modifier = Modifier.testTag("diagnostics_refresh_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Actualiser l'état WorkManager",
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp)
                    .verticalScroll(scrollState)
                    .padding(horizontal = 20.dp)
                    .padding(top = 8.dp, bottom = 48.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                AnimatedVisibility(visible = !uiState.feedbackMessage.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp),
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

                // Compact 4-State Service Health Indicator (real WorkManager inspection)
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = healthPalette.container,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("diagnostics_health_card"),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Icon(
                            imageVector = healthIcon,
                            contentDescription = diag.healthLevel.labelFr,
                            tint = healthPalette.accent,
                            modifier = Modifier.size(30.dp),
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Text(
                                text = diag.healthLevel.labelFr,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = healthPalette.onContainer,
                                modifier = Modifier.testTag("diagnostics_health_label"),
                            )
                            Text(
                                text = diag.healthSummaryFr,
                                style = MaterialTheme.typography.bodySmall,
                                color = healthPalette.onContainer.copy(alpha = 0.86f),
                            )
                        }
                    }
                }

                // Real WorkManager & Execution Telemetry
                PixelSettingsCategory(title = "Service en arrière-plan") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        DiagnosticItem(
                            label = "Heure d'exécution attendue",
                            value = diag.expectedExecutionEpochMillis?.let {
                                BlainvilleTimeRules.formatEpochDateTimeFr(it)
                            } ?: "Désactivée",
                        )
                        DiagnosticItem(
                            label = "État réel WorkManager (quotidien)",
                            value = diag.dailyWorkStateLabelFr,
                        )
                        if (diag.retryWorkStateLabelFr != "Aucune reprise active" ||
                            diag.fallbackWorkStateLabelFr != "Aucun rappel planifié"
                        ) {
                            DiagnosticItem(
                                label = "Reprises / Rappel 19\u00A0h",
                                value = "${diag.retryWorkStateLabelFr} · ${diag.fallbackWorkStateLabelFr}",
                            )
                        }
                        DiagnosticItem(
                            label = "Dernière exécution en arrière-plan",
                            value = prefs.lastBackgroundRunEpochMillis?.let {
                                BlainvilleTimeRules.formatEpochDateTimeFr(it)
                            } ?: "Aucune exécution enregistrée",
                        )
                        DiagnosticItem(
                            label = "Dernière requête réseau réussie",
                            value = prefs.lastSuccessfulFetchEpochMillis?.let {
                                BlainvilleTimeRules.formatEpochDateTimeFr(it)
                            } ?: "Aucune requête réussie",
                        )
                        DiagnosticItem(
                            label = "Dernière notification Android",
                            value = lastAndroidNotifSummary,
                        )
                        DiagnosticItem(
                            label = "Dernier envoi Bark réussi",
                            value = latestBarkSuccess?.lastAcceptedAtEpochMillis?.let { ts ->
                                "${BlainvilleTimeRules.formatEpochDateTimeFr(ts)} (${latestBarkSuccess.name})"
                            } ?: "Aucun envoi Bark accepté",
                        )

                        if (!prefs.lastBackgroundErrorMessage.isNullOrBlank()) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.errorContainer,
                                modifier = Modifier.testTag("diagnostics_bg_error_card"),
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    val errTime = prefs.lastBackgroundErrorEpochMillis?.let {
                                        " · ${BlainvilleTimeRules.formatEpochDateTimeFr(it)}"
                                    }.orEmpty()
                                    Text(
                                        text = "Dernière erreur en arrière-plan$errTime",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.error,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        text = prefs.lastBackgroundErrorMessage,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                    )
                                }
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

                        // Repair Scheduling button
                        FilledTonalButton(
                            onClick = onRepairScheduling,
                            enabled = !uiState.isRepairingSchedule,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("repair_scheduling_button"),
                        ) {
                            if (uiState.isRepairingSchedule) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Build,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Réparer la planification")
                        }

                        // Isolated >= 60s Background Execution Test
                        OutlinedButton(
                            onClick = onScheduleBackgroundTest,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("test_background_worker_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ScheduleSend,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Tester l'exécution en arrière-plan")
                        }

                        if (diag.isDiagnosticTestPending || prefs.lastDiagnosticTestEpochMillis != null) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("diagnostics_bg_test_status"),
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(
                                        text = "Test arrière-plan (délai min. 60\u00A0s) : ${diag.diagnosticTestWorkStateLabelFr}",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    prefs.lastDiagnosticTestMessage?.let { msg ->
                                        Text(
                                            text = msg,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    prefs.lastDiagnosticTestEpochMillis?.let { ts ->
                                        Text(
                                            text = "Dernier résultat : ${BlainvilleTimeRules.formatEpochDateTimeFr(ts)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }

                        OutlinedButton(
                            onClick = { showTestDialog = true },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("test_notification_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Notifications,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Tester une notification Android")
                        }
                    }
                }

                // Date Inspector (Live Website + Local Cache)
                DeveloperDateInspectorCard(
                    selectedDate = uiState.inspectionTargetDate,
                    isInspecting = uiState.isInspectingDate,
                    result = uiState.inspectionResult,
                    onSelectDate = onSelectInspectionDate,
                    onInspectLive = { onRunDateInspection(true) },
                    onInspectCache = { onRunDateInspection(false) },
                )

                // Local Logs
                PixelSettingsCategory(title = "Journal local") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "${uiState.diagnosticLogs.size} entrées",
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
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            ) {
                                if (uiState.diagnosticLogs.isEmpty()) {
                                    Text(
                                        text = "Le journal local est vide.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(14.dp),
                                    )
                                } else {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp),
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
                }

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun DiagnosticItem(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
