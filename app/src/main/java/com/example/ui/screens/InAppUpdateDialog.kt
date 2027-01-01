package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.updates.InAppUpdater
import com.example.updates.InstallState

@Composable
internal fun InAppUpdateDialog(updater: InAppUpdater) {
    val context = LocalContext.current
    val settings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        updater.afterSettings()
    }
    val state = updater.status.collectAsStateWithLifecycle().value
    when (state) {
        InstallState.Idle -> return
        is InstallState.Confirm -> {
            // If the phone was locked during download, wait until this app is visible again.
            LifecycleResumeEffect(state) {
                updater.launchConfirmation(state)
                onPauseOrDispose { }
            }
            return
        }
        else -> Unit
    }

    AlertDialog(
        onDismissRequest = updater::dismiss,
        title = { Text("Mise à jour") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when (state) {
                    is InstallState.Permission -> Text(
                        "Pour continuer, activez « Autoriser depuis cette source » pour ${context.getString(R.string.app_name)}, puis revenez ici. Android vous demandera de confirmer l’installation.",
                    )
                    is InstallState.Download -> {
                        val percent = state.percent
                        if (percent == null) {
                            Text("Vérification de la version…")
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                        } else {
                            Text("Téléchargement · $percent %")
                            LinearProgressIndicator(
                                progress = { percent / 100f },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                    InstallState.Installing -> {
                        Text("Installation par Android…")
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                    is InstallState.Error -> Text(state.text)
                    else -> Unit
                }
            }
        },
        confirmButton = {
            if (state is InstallState.Permission) {
                Button(onClick = {
                    try {
                        settings.launch(
                            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")),
                        )
                    } catch (_: RuntimeException) {
                        updater.systemUiUnavailable()
                    }
                }) { Text("Ouvrir les paramètres") }
            }
        },
        dismissButton = {
            TextButton(onClick = updater::dismiss) {
                Text(if (state is InstallState.Error || state == InstallState.Installing) "Fermer" else "Annuler")
            }
        },
    )
}
