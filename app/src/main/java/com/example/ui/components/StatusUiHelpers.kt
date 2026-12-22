package com.example.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.LocalParking
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.domain.ParkingStatus

fun statusIconFor(status: ParkingStatus): ImageVector = when (status) {
    ParkingStatus.AUTHORIZED_EVEN,
    ParkingStatus.AUTHORIZED_ODD,
    -> Icons.Rounded.CheckCircle

    ParkingStatus.PARTIALLY_AUTHORIZED_EVEN,
    ParkingStatus.PARTIALLY_AUTHORIZED_ODD,
    -> Icons.Rounded.WarningAmber

    ParkingStatus.PROHIBITED -> Icons.Rounded.Block
    ParkingStatus.PENDING_PUBLICATION -> Icons.Rounded.Schedule
    ParkingStatus.OFF_SEASON -> Icons.Rounded.AcUnit
    ParkingStatus.UNAVAILABLE -> Icons.Rounded.HelpOutline
}

fun parkingHeroIconFor(status: ParkingStatus): ImageVector = when (status) {
    ParkingStatus.AUTHORIZED_EVEN,
    ParkingStatus.AUTHORIZED_ODD,
    -> Icons.Rounded.LocalParking

    ParkingStatus.PARTIALLY_AUTHORIZED_EVEN,
    ParkingStatus.PARTIALLY_AUTHORIZED_ODD,
    -> Icons.Rounded.WarningAmber

    ParkingStatus.PROHIBITED -> Icons.Rounded.Block
    ParkingStatus.PENDING_PUBLICATION -> Icons.Rounded.Schedule
    ParkingStatus.OFF_SEASON -> Icons.Rounded.AcUnit
    ParkingStatus.UNAVAILABLE -> Icons.Rounded.HelpOutline
}

fun statusBadgeShortText(status: ParkingStatus): String = when (status) {
    ParkingStatus.AUTHORIZED_EVEN,
    ParkingStatus.AUTHORIZED_ODD,
    -> "AUTORISÉ"

    ParkingStatus.PARTIALLY_AUTHORIZED_EVEN,
    ParkingStatus.PARTIALLY_AUTHORIZED_ODD,
    -> "PARTIEL"

    ParkingStatus.PROHIBITED -> "INTERDIT"
    ParkingStatus.PENDING_PUBLICATION -> "EN ATTENTE"
    ParkingStatus.OFF_SEASON -> "HORS SAISON"
    ParkingStatus.UNAVAILABLE -> "INDISPONIBLE"
}

fun openExternalUrl(context: Context, url: String) {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }
}

fun openAndroidNotificationSettings(context: Context) {
    val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    } else {
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
    runCatching { context.startActivity(intent) }
}

/**
 * Opens standard zero-permission Android Battery Optimization settings screen
 * with safe fallback to App Details settings.
 */
fun openAndroidBatteryOptimizationSettings(context: Context) {
    val batteryIntent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    val opened = runCatching {
        context.startActivity(batteryIntent)
        true
    }.getOrDefault(false)

    if (!opened) {
        val fallback = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(fallback) }
    }
}
