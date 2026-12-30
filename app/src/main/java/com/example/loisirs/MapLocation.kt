package com.example.loisirs

import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.CancellationSignal
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.*
import kotlin.coroutines.resume

internal class MapFix(val point: ParkPoint, val accuracyMeters: Float) {
    val center = point.project()
    fun camera() = Camera(center, when {
        accuracyMeters > 1500 -> 11.5
        accuracyMeters > 350 -> 13.0
        else -> 14.5
    })
}

private enum class Problem(val message: String) {
    DENIED("Autorise la position dans les réglages Android pour te voir sur la carte."),
    OFF("La localisation de ton téléphone est désactivée."),
    MISSING("Position introuvable pour le moment. Réessaie à l’extérieur."),
    FAR("Ta position est en dehors de la zone couverte par la carte de Blainville."),
}

private fun Context.granted(permission: String) =
    ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

// The request belongs to one visible screen. No subscription, disk storage or background work.
@SuppressLint("MissingPermission")
private suspend fun Context.oneFix(manager: LocationManager): MapFix? {
    if (!granted(ACCESS_COARSE_LOCATION)) return null
    val precise = granted(ACCESS_FINE_LOCATION)
    val candidates = buildList {
        if (Build.VERSION.SDK_INT >= 31) add(LocationManager.FUSED_PROVIDER)
        add(LocationManager.NETWORK_PROVIDER)
        if (precise) add(LocationManager.GPS_PROVIDER)
    }.filter { it in manager.allProviders && manager.isProviderEnabled(it) }
    if (candidates.isEmpty()) return null
    val location = withTimeoutOrNull(16_000) {
        suspendCancellableCoroutine<Location?> { result ->
            val executor = ContextCompat.getMainExecutor(this@oneFix)
            val signals = candidates.map { CancellationSignal() }
            result.invokeOnCancellation { signals.forEach { it.cancel() } }
            var remaining = candidates.size
            // All callbacks are on the main thread. Stop the other providers on the first fix.
            fun accept(location: Location?) {
                if (!result.isActive) return
                remaining--
                if (location != null || remaining == 0) {
                    result.resume(location)
                    signals.forEach { it.cancel() }
                }
            }
            candidates.forEachIndexed { index, provider ->
                if (result.isActive) {
                    try {
                        LocationManagerCompat.getCurrentLocation(manager, provider, signals[index], executor) {
                            accept(it)
                        }
                    } catch (_: IllegalArgumentException) {
                        accept(null)
                    } catch (_: SecurityException) {
                        accept(null)
                    }
                }
            }
        }
    } ?: return null
    val radius = if (location.hasAccuracy()) location.accuracy else 500f
    return MapFix(ParkPoint(location.latitude, location.longitude),
        if (precise) radius else radius.coerceAtLeast(1000f))
}

@Composable
internal fun LocateButton(fix: MapFix?, onFix: (MapFix?) -> Unit, tick: () -> Unit) {
    val context = LocalContext.current
    val manager = remember(context) { context.getSystemService(LocationManager::class.java) }
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf<Job?>(null) }
    var problem by remember { mutableStateOf<Problem?>(null) }
    val deliver by rememberUpdatedState(onFix)
    fun find() {
        pending?.cancel()
        if (manager == null || !LocationManagerCompat.isLocationEnabled(manager)) {
            problem = Problem.OFF
            return
        }
        pending = scope.launch {
            val result = try { context.oneFix(manager) } catch (_: SecurityException) { null }
            ensureActive()
            when {
                result == null -> problem = Problem.MISSING
                !Camera.covers(result.center) -> problem = Problem.FAR
                else -> deliver(result)
            }
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (context.granted(ACCESS_COARSE_LOCATION)) find() else problem = Problem.DENIED
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        pending?.cancel()
        pending = null
        deliver(null)
    }
    LaunchedEffect(fix) {
        if (fix != null) {
            delay(120_000)
            deliver(null)
        }
    }
    val busy = pending?.isActive == true
    // Job.isActive alone is not observable. Clear the state when this request finishes.
    LaunchedEffect(pending) {
        val job = pending ?: return@LaunchedEffect
        job.join()
        if (pending === job) pending = null
    }
    IconButton(onClick = {
        tick()
        if (busy) {
            pending?.cancel()
            pending = null
        } else if (context.granted(ACCESS_COARSE_LOCATION)) find()
        else permission.launch(arrayOf(ACCESS_COARSE_LOCATION, ACCESS_FINE_LOCATION))
    }) {
        if (busy) CircularProgressIndicator(Modifier.size(20.dp).semantics { contentDescription = "Annuler la localisation" }, strokeWidth = 2.dp)
        else Icon(Icons.Rounded.MyLocation, "Ma position",
            tint = if (fix == null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.primary)
    }
    problem?.let { issue ->
        AlertDialog(onDismissRequest = { problem = null }, title = { Text("Ma position") },
            text = { Text(issue.message) },
            confirmButton = { TextButton(onClick = { problem = null }) { Text("Fermer") } },
            dismissButton = {
                if (issue == Problem.DENIED || issue == Problem.OFF) {
                    TextButton(onClick = {
                        problem = null
                        val intent = if (issue == Problem.OFF) Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
                            else Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + context.packageName))
                        runCatching { context.startActivity(intent) }
                    }) { Text("Réglages") }
                }
            })
    }
}
