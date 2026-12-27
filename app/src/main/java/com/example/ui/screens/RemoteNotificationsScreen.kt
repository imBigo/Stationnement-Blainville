package com.example.ui.screens

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NotificationsPaused
import androidx.compose.material.icons.rounded.PhoneIphone
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.bark.BarkLocalSettings
import com.example.data.bark.BarkRecipient
import com.example.data.bark.BarkRecipientRepository
import com.example.domain.BlainvilleTimeRules
import com.example.domain.NotificationFilterMode
import com.example.ui.components.openExternalUrl
import com.example.ui.components.shareBarkAppLink
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.withDarkContrast

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RemoteNotificationsScreen(
    barkSettings: BarkLocalSettings,
    recipients: List<BarkRecipient>,
    testingRecipientId: Long?,
    recentlySavedRecipient: BarkRecipient? = null,
    feedbackMessage: String?,
    onBack: () -> Unit,
    onToggleRemoteEnabled: (Boolean) -> Unit,
    onToggleRemoteFailureWarnings: (Boolean) -> Unit,
    onAddRecipient: (name: String, rawDeviceKey: String, filterMode: NotificationFilterMode) -> Unit,
    onUpdateRecipient: (id: Long, name: String, rawDeviceKey: String, filterMode: NotificationFilterMode) -> Unit,
    onDeleteRecipient: (Long) -> Unit,
    onToggleRecipientEnabled: (Long, Boolean) -> Unit,
    onLoadKeyForEdit: (recipientId: Long, onLoaded: (String?) -> Unit) -> Unit,
    onSendTestToRecipient: (Long) -> Unit,
    onDismissPostSaveTestPrompt: () -> Unit = {},
    onDismissFeedback: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val scrollState = rememberScrollState()

    var showAddDialog by remember { mutableStateOf(false) }
    var editingRecipient by remember { mutableStateOf<BarkRecipient?>(null) }
    var editingInitialKey by remember { mutableStateOf("") }
    var deletingRecipient by remember { mutableStateOf<BarkRecipient?>(null) }
    var showSetupGuide by remember { mutableStateOf(false) }
    var showAdvancedOptions by remember { mutableStateOf(false) }

    if (showAddDialog) {
        BarkRecipientEditorDialog(
            title = "Configurer un iPhone",
            initialName = "",
            initialKey = "",
            initialFilterMode = NotificationFilterMode.ALL_NIGHTS,
            confirmLabel = "Enregistrer",
            onDismiss = { showAddDialog = false },
            onConfirm = { name, key, filterMode ->
                showAddDialog = false
                if (!barkSettings.remoteNotificationsEnabled) {
                    onToggleRemoteEnabled(true)
                }
                onAddRecipient(name, key, filterMode)
            },
        )
    }

    editingRecipient?.let { target ->
        BarkRecipientEditorDialog(
            title = "Modifier l'appareil",
            initialName = target.name,
            initialKey = editingInitialKey,
            initialFilterMode = target.filterMode,
            confirmLabel = "Enregistrer",
            onDismiss = {
                editingRecipient = null
                editingInitialKey = ""
            },
            onConfirm = { name, key, filterMode ->
                onUpdateRecipient(target.id, name, key, filterMode)
                editingRecipient = null
                editingInitialKey = ""
            },
        )
    }

    // Explicit confirmation prompt after saving a recipient
    recentlySavedRecipient?.let { savedTarget ->
        AlertDialog(
            onDismissRequest = onDismissPostSaveTestPrompt,
            modifier = Modifier.testTag("bark_post_save_test_dialog"),
            title = { Text("Envoyer une notification de test") },
            text = {
                Text(
                    "L'appareil « ${savedTarget.name} » a été enregistré. Souhaitez-vous envoyer une notification de test via Bark pour vérifier la réception sur cet iPhone ?",
                )
            },
            confirmButton = {
                Button(
                    onClick = { onSendTestToRecipient(savedTarget.id) },
                    modifier = Modifier.testTag("bark_confirm_post_save_test_button"),
                ) {
                    Text("Envoyer le test")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = onDismissPostSaveTestPrompt,
                    modifier = Modifier.testTag("bark_skip_post_save_test_button"),
                ) {
                    Text("Plus tard")
                }
            },
        )
    }

    deletingRecipient?.let { target ->
        AlertDialog(
            onDismissRequest = { deletingRecipient = null },
            title = { Text("Supprimer « ${target.name} » ?") },
            text = {
                Text("Ce destinataire et sa clé Bark chiffrée seront retirés de cet appareil.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteRecipient(target.id)
                        deletingRecipient = null
                    },
                    modifier = Modifier.testTag("confirm_delete_bark_recipient_button"),
                ) {
                    Text("Supprimer")
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingRecipient = null }) {
                    Text("Annuler")
                }
            },
        )
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = { Text("Notifications iPhone") },
                windowInsets = WindowInsets(0, 0, 0, 0),
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("remote_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Retour",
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
                AnimatedVisibility(visible = !feedbackMessage.isNullOrBlank()) {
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
                                text = feedbackMessage.orEmpty(),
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

                // Master Toggle (strictly device-local, disabled by default)
                PixelSettingsCategory(title = "Activation") {
                    PixelSwitchRow(
                        icon = Icons.Rounded.PhoneIphone,
                        title = "Activer les envois Bark",
                        summary = "Configuration propre à ce téléphone",
                        checked = barkSettings.remoteNotificationsEnabled,
                        onCheckedChange = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onToggleRemoteEnabled(it)
                        },
                        testTag = "remote_notifications_switch",
                    )
                }

                // First-time setup card OR configured recipients
                if (recipients.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Text(
                                text = "Envoyez les alertes à un iPhone avec Bark.",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )

                            Button(
                                onClick = { showAddDialog = true },
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("add_bark_recipient_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Configurer un iPhone")
                            }

                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                            )

                            // Expandable 5-step setup guide + App Store link
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { showSetupGuide = !showSetupGuide }
                                    .padding(vertical = 6.dp)
                                    .testTag("bark_setup_guide_toggle"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.HelpOutline,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp),
                                )
                                Text(
                                    text = "Guide de configuration",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.weight(1f),
                                )
                                Icon(
                                    imageVector = if (showSetupGuide) {
                                        Icons.Rounded.ExpandLess
                                    } else {
                                        Icons.Rounded.ExpandMore
                                    },
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }

                            AnimatedVisibility(visible = showSetupGuide) {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(top = 4.dp),
                                ) {
                                    val steps = listOf(
                                        "1. Installer Bark sur l'iPhone.",
                                        "2. Autoriser les notifications.",
                                        "3. Copier la clé de l'appareil.",
                                        "4. Ajouter la clé dans cette application.",
                                        "5. Envoyer une notification de test.",
                                    )
                                    steps.forEach { step ->
                                        Text(
                                            text = step,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }

                                    Spacer(modifier = Modifier.height(4.dp))

                                    FilledTonalButton(
                                        onClick = { shareBarkAppLink(context) },
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("bark_share_iphone_link_button"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Share,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Envoyer le lien à l'iPhone")
                                    }

                                    TextButton(
                                        onClick = {
                                            openExternalUrl(context, BarkRecipientRepository.BARK_APP_STORE_URL)
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("bark_app_store_button"),
                                    ) {
                                        Text("Ouvrir dans l'App Store")
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            text = "APPAREILS CONFIGURÉS",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 8.dp),
                        )

                        recipients.forEach { recipient ->
                            BarkRecipientCleanCard(
                                recipient = recipient,
                                remoteEnabled = barkSettings.remoteNotificationsEnabled,
                                isSendingTest = testingRecipientId == recipient.id,
                                onToggleEnabled = { enabled ->
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onToggleRecipientEnabled(recipient.id, enabled)
                                },
                                onTest = { onSendTestToRecipient(recipient.id) },
                                onEdit = {
                                    onLoadKeyForEdit(recipient.id) { decrypted ->
                                        editingInitialKey = decrypted.orEmpty()
                                        editingRecipient = recipient
                                    }
                                },
                                onDelete = { deletingRecipient = recipient },
                            )
                        }

                        FilledTonalButton(
                            onClick = { showAddDialog = true },
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("add_bark_recipient_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Ajouter un iPhone")
                        }
                    }
                }

                // Expandable Advanced Options & Privacy Notice (Progressive Disclosure)
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showAdvancedOptions = !showAdvancedOptions }
                                .padding(horizontal = 16.dp, vertical = 16.dp)
                                .testTag("bark_advanced_toggle"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Info,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = "Options avancées et confidentialité",
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.weight(1f),
                            )
                            Icon(
                                imageVector = if (showAdvancedOptions) {
                                    Icons.Rounded.ExpandLess
                                } else {
                                    Icons.Rounded.ExpandMore
                                },
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        AnimatedVisibility(visible = showAdvancedOptions) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                PixelRowDivider()

                                PixelSwitchRow(
                                    icon = Icons.Rounded.NotificationsPaused,
                                    title = "Avertissements d'échec (19\u00A0h)",
                                    summary = "Aviser les iPhone si le statut officiel reste non confirmé",
                                    checked = barkSettings.remoteFailureWarningsEnabled,
                                    enabled = barkSettings.remoteNotificationsEnabled,
                                    onCheckedChange = onToggleRemoteFailureWarnings,
                                    testTag = "remote_failure_warnings_switch",
                                )

                                Column(
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.Top,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Lock,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Text(
                                            text = "Les clés Bark sont chiffrées localement via Android Keystore, exclues des sauvegardes cloud et jamais transmises à d'autres utilisateurs.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }

                                    Text(
                                        text = "Remarque\u00A0: une requête acceptée par l'API HTTPS Bark (api.day.app) confirme la réception par Bark, mais pas l'affichage final sur l'iPhone (qui dépend d'Apple APNs et du mode Concentration).",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )

                                    FilledTonalButton(
                                        onClick = { shareBarkAppLink(context) },
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("bark_advanced_share_iphone_link_button"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Share,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Envoyer le lien à l'iPhone")
                                    }

                                    TextButton(
                                        onClick = {
                                            openExternalUrl(context, BarkRecipientRepository.BARK_APP_STORE_URL)
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Text("Ouvrir dans l'App Store")
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BarkRecipientCleanCard(
    recipient: BarkRecipient,
    remoteEnabled: Boolean,
    isSendingTest: Boolean,
    onToggleEnabled: (Boolean) -> Unit,
    onTest: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("bark_recipient_card_${recipient.id}"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = recipient.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "${recipient.filterMode.compactLabelFr()} · ${recipient.maskedKeyPreview}",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = MonoFontFamily,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = recipient.enabled,
                    enabled = remoteEnabled,
                    onCheckedChange = onToggleEnabled,
                    colors = SwitchDefaults.colors(
                        disabledCheckedThumbColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f),
                        disabledCheckedTrackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.28f),
                        disabledCheckedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
                        disabledUncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                        disabledUncheckedTrackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        disabledUncheckedBorderColor = MaterialTheme.colorScheme.outline,
                    ).withDarkContrast(),
                    modifier = Modifier.testTag("bark_recipient_switch_${recipient.id}"),
                )
            }

            recipient.lastAcceptedAtEpochMillis?.let { acceptedAt ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircleOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = "Accepté par Bark ${BlainvilleTimeRules.formatEpochRelativeFr(acceptedAt)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (!recipient.lastErrorMessage.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = recipient.lastErrorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(
                    onClick = onTest,
                    enabled = !isSendingTest,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("bark_test_recipient_button_${recipient.id}"),
                ) {
                    if (isSendingTest) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Send,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (isSendingTest) "Envoi…" else "Tester")
                }

                IconButton(
                    onClick = onEdit,
                    modifier = Modifier.testTag("bark_edit_recipient_button_${recipient.id}"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = "Modifier ${recipient.name}",
                    )
                }

                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.testTag("bark_delete_recipient_button_${recipient.id}"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Supprimer ${recipient.name}",
                        tint = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BarkRecipientEditorDialog(
    title: String,
    initialName: String,
    initialKey: String,
    initialFilterMode: NotificationFilterMode,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (name: String, rawDeviceKey: String, filterMode: NotificationFilterMode) -> Unit,
) {
    val context = LocalContext.current
    val sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var name by remember(initialName) { mutableStateOf(initialName) }
    var deviceKeyInput by remember(initialKey) { mutableStateOf(initialKey) }
    var keyVisible by remember { mutableStateOf(false) }
    var selectedFilter by remember(initialFilterMode) { mutableStateOf(initialFilterMode) }
    var validationError by remember { mutableStateOf<String?>(null) }

    val extractedKey = remember(deviceKeyInput) {
        BarkRecipientRepository.extractDeviceKeyFromInput(deviceKeyInput)
    }
    val pastedBarkUrl = deviceKeyInput.trim().startsWith("https://", ignoreCase = true) &&
        extractedKey != null

    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )

            OutlinedTextField(
                value = name,
                onValueChange = {
                    name = it
                    validationError = null
                },
                label = { Text("Nom de l'appareil") },
                placeholder = { Text("Ex.\u00A0: iPhone de Marie") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("bark_recipient_name_input"),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = deviceKeyInput,
                    onValueChange = {
                        deviceKeyInput = it
                        validationError = null
                    },
                    label = { Text("Clé ou URL Bark") },
                    placeholder = { Text("Clé ou https://api.day.app/...") },
                    singleLine = true,
                    visualTransformation = if (keyVisible) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        autoCorrectEnabled = false,
                    ),
                    trailingIcon = {
                        IconButton(
                            onClick = { keyVisible = !keyVisible },
                            modifier = Modifier.testTag("bark_key_visibility_toggle"),
                        ) {
                            Icon(
                                imageVector = if (keyVisible) {
                                    Icons.Rounded.VisibilityOff
                                } else {
                                    Icons.Rounded.Visibility
                                },
                                contentDescription = if (keyVisible) {
                                    "Masquer la clé Bark"
                                } else {
                                    "Afficher la clé Bark"
                                },
                            )
                        }
                    },
                    supportingText = {
                        Text(
                            if (pastedBarkUrl) {
                                "Clé Bark extraite localement depuis l'URL api.day.app."
                            } else {
                                "Collez la clé d'appareil ou l'URL HTTPS api.day.app."
                            },
                        )
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("bark_recipient_key_input"),
                )

                // Explicit user-triggered paste button beside the Bark key input
                // (clipboard is NEVER read automatically)
                FilledTonalButton(
                    onClick = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        val clipText = clipboard?.primaryClip
                            ?.takeIf { it.itemCount > 0 }
                            ?.getItemAt(0)
                            ?.coerceToText(context)
                            ?.toString()
                            ?.trim()
                        if (clipText.isNullOrBlank()) {
                            validationError = "Le presse-papiers ne contient aucun texte à coller."
                        } else {
                            deviceKeyInput = clipText
                            validationError = null
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .padding(top = 8.dp)
                        .testTag("bark_paste_key_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentPaste,
                        contentDescription = "Coller la clé Bark depuis le presse-papiers",
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            Text(
                text = "Types d'alertes",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
            )

            NotificationFilterMode.entries.forEach { mode ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { selectedFilter = mode }
                        .padding(vertical = 4.dp)
                        .testTag("bark_dialog_filter_${mode.name.lowercase()}"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(
                        selected = selectedFilter == mode,
                        onClick = { selectedFilter = mode },
                    )
                    Text(
                        text = mode.labelFr,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }

            if (!validationError.isNullOrBlank()) {
                Text(
                    text = validationError.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Annuler")
                }
                Button(
                    onClick = {
                        val trimmedName = name.trim()
                        val resolvedKey = BarkRecipientRepository.extractDeviceKeyFromInput(deviceKeyInput)
                        when {
                            trimmedName.isEmpty() -> {
                                validationError = "Veuillez entrer un nom pour cet appareil."
                            }
                            resolvedKey == null -> {
                                validationError = "Clé ou URL Bark (https://api.day.app/...) invalide."
                            }
                            else -> onConfirm(trimmedName, resolvedKey, selectedFilter)
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("bark_dialog_confirm_button"),
                ) {
                    Text(confirmLabel)
                }
            }
        }
    }
}
