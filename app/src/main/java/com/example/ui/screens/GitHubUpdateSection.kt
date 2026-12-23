package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SettingsBackupRestore
import androidx.compose.material.icons.rounded.Source
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.StationnementApplication
import com.example.data.network.GitHubReleaseInfo
import com.example.data.network.GitHubUpdateCheckResult
import com.example.data.network.GitHubUpdateClient
import com.example.domain.BlainvilleTimeRules
import com.example.domain.UserPreferences
import com.example.ui.components.openExternalUrl
import com.example.ui.theme.MonoFontFamily

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GitHubUpdateSection(
    preferences: UserPreferences,
    isChecking: Boolean,
    checkResult: GitHubUpdateCheckResult?,
    onCheckForUpdate: () -> Unit,
    onToggleAutoChecks: (Boolean) -> Unit,
    onChangeRepoSource: (String) -> Unit,
    onRestoreDefaultRepo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val effectiveRepo = GitHubUpdateClient.resolveEffectiveRepoSlug(preferences.githubRepoSlug)
    val isDefaultRepo = GitHubUpdateClient.isDefaultRepository(effectiveRepo)

    var showReleaseNotesSheet by remember { mutableStateOf(false) }
    var showSourceAdvanced by remember { mutableStateOf(false) }
    var showEditSourceDialog by remember { mutableStateOf(false) }
    var pendingUnofficialSlug by remember { mutableStateOf<String?>(null) }

    // Resolve live check result or cached release metadata from last successful check
    val activeRelease: GitHubReleaseInfo? = when (checkResult) {
        is GitHubUpdateCheckResult.Success -> checkResult.release
        is GitHubUpdateCheckResult.Error -> null
        null -> preferences.cachedLatestReleaseTag?.let { cachedTag ->
            val updateAvailable = GitHubUpdateClient.isRemoteReleaseNewer(
                remoteTag = cachedTag,
                currentVersionName = BuildConfig.VERSION_NAME,
                remoteVersionCode = GitHubUpdateClient.extractVersionCodeMetadata(
                    preferences.cachedLatestReleaseNotes.orEmpty(),
                    preferences.cachedLatestReleaseName.orEmpty(),
                ),
                currentVersionCode = BuildConfig.VERSION_CODE,
            )
            GitHubReleaseInfo(
                tagName = cachedTag,
                releaseName = preferences.cachedLatestReleaseName ?: cachedTag,
                notesPreview = preferences.cachedLatestReleaseNotes.orEmpty().take(260),
                fullReleaseNotes = preferences.cachedLatestReleaseNotes.orEmpty(),
                releasePageUrl = preferences.cachedLatestReleasePageUrl
                    ?: GitHubUpdateClient.buildLatestReleasePageUrl(effectiveRepo),
                apkDownloadUrl = preferences.cachedLatestApkDownloadUrl,
                apkAssetName = preferences.cachedLatestApkAssetName,
                publishedAtIso = preferences.cachedLatestPublishedAtIso,
                remoteVersionCode = null,
                isUpdateAvailable = updateAvailable,
                checkedAtEpochMillis = preferences.lastUpdateCheckEpochMillis ?: 0L,
            )
        }
    }

    val errorResult = checkResult as? GitHubUpdateCheckResult.Error
    val lastCheckedEpoch = (checkResult as? GitHubUpdateCheckResult.Success)
        ?.release?.checkedAtEpochMillis
        ?: preferences.lastUpdateCheckEpochMillis

    val installUpdate: () -> Unit = {
        showReleaseNotesSheet = false
        if (activeRelease?.isUpdateAvailable == true && activeRelease.apkDownloadUrl != null) {
            val app = context.applicationContext as StationnementApplication
            app.container.updater.request(effectiveRepo, activeRelease.tagName)
        }
    }

    if (showReleaseNotesSheet && activeRelease != null) {
        ReleaseNotesBottomSheet(
            release = activeRelease,
            onDownload = installUpdate,
            onOpenReleasePage = { openExternalUrl(context, activeRelease.releasePageUrl) },
            onDismiss = { showReleaseNotesSheet = false },
        )
    }

    if (showEditSourceDialog) {
        EditUpdateSourceDialog(
            currentRepo = effectiveRepo,
            onDismiss = { showEditSourceDialog = false },
            onSubmit = { normalized ->
                showEditSourceDialog = false
                if (GitHubUpdateClient.isDefaultRepository(normalized)) {
                    onRestoreDefaultRepo()
                } else {
                    pendingUnofficialSlug = normalized
                }
            },
        )
    }

    pendingUnofficialSlug?.let { candidate ->
        AlertDialog(
            onDismissRequest = { pendingUnofficialSlug = null },
            title = { Text("Source non officielle") },
            text = {
                Text(
                    "Vous êtes sur le point de changer la source des mises à jour vers « $candidate ». Assurez-vous de faire confiance à ce dépôt avant d'installer un fichier APK.",
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onChangeRepoSource(candidate)
                        pendingUnofficialSlug = null
                    },
                    modifier = Modifier.testTag("confirm_unofficial_repo_button"),
                ) {
                    Text("Confirmer")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingUnofficialSlug = null }) {
                    Text("Annuler")
                }
            },
        )
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Native Software Update Header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = if (activeRelease?.isUpdateAvailable == true) {
                        Icons.Rounded.NewReleases
                    } else {
                        Icons.Rounded.SystemUpdate
                    },
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp),
                )
                Text(
                    text = if (activeRelease?.isUpdateAvailable == true) {
                        "Mise à jour disponible"
                    } else {
                        "Mises à jour"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }

            // Status summary: NEVER claims "up to date" when verification failed
            when {
                errorResult != null -> {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.testTag("github_update_error_box"),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = errorResult.messageFr,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                        }
                    }
                }

                activeRelease != null && activeRelease.isUpdateAvailable -> {
                    val cleanRemote = activeRelease.tagName.removePrefix("v").removePrefix("V")
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.testTag("github_update_available_card"),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = "Version $cleanRemote",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )

                            if (activeRelease.apkDownloadUrl == null) {
                                Text(
                                    text = "Aucun fichier APK compatible (${GitHubUpdateClient.EXPECTED_APK_FILENAME}) trouvé dans cette release. Ouvrez la page GitHub pour vérifier.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedButton(
                                    onClick = { showReleaseNotesSheet = true },
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("github_release_notes_button"),
                                ) {
                                    Text("Voir les nouveautés")
                                }
                            }

                            Button(
                                onClick = {
                                    if (activeRelease.apkDownloadUrl != null) installUpdate()
                                    else openExternalUrl(context, activeRelease.releasePageUrl)
                                },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("github_download_apk_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Download,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    if (activeRelease.apkDownloadUrl != null) {
                                        "Mettre à jour"
                                    } else {
                                        "Ouvrir la page GitHub"
                                    },
                                )
                            }
                        }
                    }
                }

                activeRelease != null -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.testTag("github_up_to_date_label"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircleOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = "Votre application est à jour.",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }

                else -> {
                    Text(
                        text = "Vérifiez les nouvelles versions stables publiées sur GitHub.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (lastCheckedEpoch != null && lastCheckedEpoch > 0L) {
                Text(
                    text = "Dernière vérification\u00A0: ${formatRelativeUpdateCheck(lastCheckedEpoch)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilledTonalButton(
                    onClick = onCheckForUpdate,
                    enabled = !isChecking,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("github_check_update_button"),
                ) {
                    if (isChecking) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isChecking) "Vérification…" else "Vérifier",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (activeRelease != null && !activeRelease.isUpdateAvailable) {
                    OutlinedButton(
                        onClick = { showReleaseNotesSheet = true },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("github_release_notes_button"),
                    ) {
                        Text(
                            text = "Nouveautés",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            // Automatic 24-hour check toggle
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onToggleAutoChecks(!preferences.autoUpdateChecksEnabled) }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = "Vérification automatique",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        text = "Au plus une fois par 24\u00A0h",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = preferences.autoUpdateChecksEnabled,
                    onCheckedChange = onToggleAutoChecks,
                    modifier = Modifier.testTag("auto_update_checks_switch"),
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            // Expandable Advanced Section: Source des mises à jour
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { showSourceAdvanced = !showSourceAdvanced }
                    .padding(vertical = 6.dp)
                    .testTag("github_source_advanced_toggle"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Source,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = "Source des mises à jour",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = if (showSourceAdvanced) {
                        Icons.Rounded.ExpandLess
                    } else {
                        Icons.Rounded.ExpandMore
                    },
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            AnimatedVisibility(visible = showSourceAdvanced) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(top = 4.dp),
                ) {
                    Text(
                        text = effectiveRepo,
                        style = MaterialTheme.typography.bodyMedium,
                        fontFamily = MonoFontFamily,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.testTag("github_current_repo_text"),
                    )
                    Text(
                        text = if (isDefaultRepo) {
                            "Dépôt officiel par défaut"
                        } else {
                            "Source personnalisée (non officielle)"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = { showEditSourceDialog = true },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("github_edit_source_button"),
                        ) {
                            Text("Modifier la source")
                        }
                    }

                    TextButton(
                        onClick = onRestoreDefaultRepo,
                        enabled = !isDefaultRepo,
                        modifier = Modifier.testTag("github_restore_default_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SettingsBackupRestore,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Restaurer les paramètres par défaut")
                    }
                }
            }
        }
    }
}

private fun formatRelativeUpdateCheck(epochMillis: Long): String {
    val relative = BlainvilleTimeRules.formatEpochRelativeFr(epochMillis)
    return if (relative.startsWith("à")) {
        "Aujourd'hui $relative"
    } else {
        relative.replaceFirstChar { it.uppercase() }
    }
}

@Composable
private fun EditUpdateSourceDialog(
    currentRepo: String,
    onDismiss: () -> Unit,
    onSubmit: (String) -> Unit,
) {
    var input by remember(currentRepo) { mutableStateOf(currentRepo) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Modifier la source") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = input,
                    onValueChange = {
                        input = it
                        error = null
                    },
                    label = { Text("Dépôt GitHub") },
                    placeholder = { Text(GitHubUpdateClient.DEFAULT_REPO_SLUG) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("github_repo_input"),
                )
                if (!error.isNullOrBlank()) {
                    Text(
                        text = error.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val normalized = GitHubUpdateClient.normalizeRepoSlug(input)
                    if (normalized == null || GitHubUpdateClient.isPlaceholderRepoSlug(normalized)) {
                        error = "Format invalide. Utilisez « propriétaire/dépôt »."
                    } else {
                        onSubmit(normalized)
                    }
                },
                modifier = Modifier.testTag("github_repo_save_button"),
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReleaseNotesBottomSheet(
    release: GitHubReleaseInfo,
    onDownload: () -> Unit,
    onOpenReleasePage: () -> Unit,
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
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = release.releaseName,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )

            Text(
                text = "Version ${release.tagName.removePrefix("v").removePrefix("V")}",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )

            Text(
                text = release.fullReleaseNotes.ifBlank {
                    "Aucune note de version détaillée n'a été fournie pour cette release."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            if (release.isUpdateAvailable && release.apkDownloadUrl != null) {
                Button(
                    onClick = onDownload,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Mettre à jour")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                TextButton(onClick = onOpenReleasePage) {
                    Text("Voir sur GitHub")
                    Spacer(modifier = Modifier.width(6.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                }
                TextButton(onClick = onDismiss) {
                    Text("Fermer")
                }
            }
        }
    }
}
