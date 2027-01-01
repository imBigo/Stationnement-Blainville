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
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import com.example.R
import com.example.data.bark.BarkRecipientRepository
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
    ParkingStatus.UNAVAILABLE -> Icons.Rounded.CloudOff
}

fun parkingHeroIconFor(status: ParkingStatus): ImageVector = statusIconFor(status)

fun statusCompactHistoryLabel(status: ParkingStatus): String = when (status) {
    ParkingStatus.AUTHORIZED_EVEN -> "Côté pair"
    ParkingStatus.AUTHORIZED_ODD -> "Côté impair"
    ParkingStatus.PARTIALLY_AUTHORIZED_EVEN -> "Partiel · Côté pair"
    ParkingStatus.PARTIALLY_AUTHORIZED_ODD -> "Partiel · Côté impair"
    ParkingStatus.PROHIBITED -> "Interdit"
    ParkingStatus.PENDING_PUBLICATION -> "En attente"
    ParkingStatus.OFF_SEASON -> "Hors saison"
    ParkingStatus.UNAVAILABLE -> "Indisponible"
}

fun statusSelectedDaySummary(status: ParkingStatus): String = when (status) {
    ParkingStatus.AUTHORIZED_EVEN -> "Autorisé · Côté pair"
    ParkingStatus.AUTHORIZED_ODD -> "Autorisé · Côté impair"
    ParkingStatus.PARTIALLY_AUTHORIZED_EVEN -> "Autorisé partiellement · Côté pair"
    ParkingStatus.PARTIALLY_AUTHORIZED_ODD -> "Autorisé partiellement · Côté impair"
    ParkingStatus.PROHIBITED -> "Interdit"
    ParkingStatus.PENDING_PUBLICATION -> "En attente"
    ParkingStatus.OFF_SEASON -> "Hors saison"
    ParkingStatus.UNAVAILABLE -> "Indisponible"
}

/**
 * Respects Android's system-wide reduced motion / Remove animations accessibility setting.
 */
@Composable
fun rememberAnimationsEnabled(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ) > 0f
        }.getOrDefault(true)
    }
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

fun shareApplication(
    context: Context,
    message: String,
    latestReleaseUrl: String,
) {
    val shareText = "$message\n$latestReleaseUrl"
    val sendIntent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.app_name))
        putExtra(Intent.EXTRA_TEXT, shareText)
    }
    val chooser = Intent.createChooser(sendIntent, "Partager l'application").apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(chooser) }
}

/**
 * Opens the native Android Sharesheet with a short Canadian French installation message
 * and the official Apple App Store link for Bark.
 */
fun shareBarkAppLink(context: Context) {
    val shareText =
        "Installe l'application gratuite Bark sur ton iPhone pour recevoir les alertes de stationnement hivernal de Blainville :\n${BarkRecipientRepository.BARK_APP_STORE_URL}\n\nOuvre ensuite Bark, autorise les notifications et partage-moi ta clé ou ton URL Bark."
    val sendIntent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, "Installer Bark sur iPhone — ${context.getString(R.string.app_name)}")
        putExtra(Intent.EXTRA_TEXT, shareText)
    }
    val chooser = Intent.createChooser(sendIntent, "Envoyer le lien à l'iPhone").apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(chooser) }
}
