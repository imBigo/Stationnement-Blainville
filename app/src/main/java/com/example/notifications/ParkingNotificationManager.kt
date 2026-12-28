package com.example.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.network.BlainvilleWebClient
import com.example.domain.BlainvilleTimeRules
import com.example.domain.ParkingStatus
import java.time.LocalDate

data class NotificationContent(
    val title: String,
    val shortBody: String,
    val bigTextBody: String,
    val actionLabel: String,
    val actionUrl: String,
)

/**
 * Reflects the actual Android OS notification state, separate from user app preferences.
 */
data class NotificationSystemStatus(
    val hasRuntimePermission: Boolean = true,
    val areAppNotificationsEnabled: Boolean = true,
    val isStatusChannelBlocked: Boolean = false,
    val isAlertsChannelBlocked: Boolean = false,
) {
    /** True when Android is actively preventing local parking status alerts from appearing. */
    val isBlockedByAndroid: Boolean
        get() = !hasRuntimePermission || !areAppNotificationsEnabled || isStatusChannelBlocked
}

class ParkingNotificationManager(private val context: Context) {

    fun ensureChannelsCreated() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return

        val statusChannel = NotificationChannel(
            CHANNEL_STATUS_ID,
            context.getString(R.string.channel_status_name),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = context.getString(R.string.channel_status_description)
            enableVibration(true)
        }

        val alertsChannel = NotificationChannel(
            CHANNEL_ALERTS_ID,
            context.getString(R.string.channel_alerts_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = context.getString(R.string.channel_alerts_description)
        }

        val updatesChannel = NotificationChannel(
            CHANNEL_UPDATES_ID,
            context.getString(R.string.channel_updates_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = context.getString(R.string.channel_updates_description)
        }

        manager.createNotificationChannel(statusChannel)
        manager.createNotificationChannel(alertsChannel)
        manager.createNotificationChannel(updatesChannel)
    }

    fun inspectSystemNotificationStatus(): NotificationSystemStatus {
        val hasRuntimePermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

        val areAppEnabled = NotificationManagerCompat.from(context).areNotificationsEnabled()

        var statusChannelBlocked = false
        var alertsChannelBlocked = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(NotificationManager::class.java)
            if (manager != null) {
                val statusChannel = manager.getNotificationChannel(CHANNEL_STATUS_ID)
                val alertsChannel = manager.getNotificationChannel(CHANNEL_ALERTS_ID)
                statusChannelBlocked = statusChannel != null &&
                    statusChannel.importance == NotificationManager.IMPORTANCE_NONE
                alertsChannelBlocked = alertsChannel != null &&
                    alertsChannel.importance == NotificationManager.IMPORTANCE_NONE
            }
        }

        return NotificationSystemStatus(
            hasRuntimePermission = hasRuntimePermission,
            areAppNotificationsEnabled = areAppEnabled,
            isStatusChannelBlocked = statusChannelBlocked,
            isAlertsChannelBlocked = alertsChannelBlocked,
        )
    }

    fun hasNotificationPermission(): Boolean = !inspectSystemNotificationStatus().isBlockedByAndroid

    fun showStatusNotification(
        targetDate: LocalDate,
        status: ParkingStatus,
        isUpdate: Boolean = false,
        isTest: Boolean = false,
    ): Boolean {
        ensureChannelsCreated()
        val sysStatus = inspectSystemNotificationStatus()
        if (!sysStatus.hasRuntimePermission || !sysStatus.areAppNotificationsEnabled) return false

        val blocked = if (status.isConfirmedOfficial) sysStatus.isStatusChannelBlocked else sysStatus.isAlertsChannelBlocked
        if (blocked) return false
        val content = buildContent(targetDate = targetDate, status = status, isUpdate = isUpdate, isTest = isTest)
        val channelId = if (status.isConfirmedOfficial) CHANNEL_STATUS_ID else CHANNEL_ALERTS_ID
        val notificationId = if (isTest) NOTIFICATION_ID_TEST else NOTIFICATION_ID_DAILY

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openAppPendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val openWebIntent = Intent(Intent.ACTION_VIEW, Uri.parse(content.actionUrl)).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        val openWebPendingIntent = PendingIntent.getActivity(
            context,
            notificationId + 100,
            openWebIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_stat_parking)
            .setContentTitle(content.title)
            .setContentText(content.shortBody)
            .setStyle(NotificationCompat.BigTextStyle().bigText(content.bigTextBody))
            .setContentIntent(openAppPendingIntent)
            .setAutoCancel(true)
            .setPriority(
                if (status.isProhibited || status.isPartiallyAuthorized) {
                    NotificationCompat.PRIORITY_HIGH
                } else {
                    NotificationCompat.PRIORITY_DEFAULT
                },
            )
            .addAction(
                R.drawable.ic_stat_parking,
                content.actionLabel,
                openWebPendingIntent,
            )

        return try {
            NotificationManagerCompat.from(context).notify(notificationId, builder.build())
            true
        } catch (_: SecurityException) {
            false
        }
    }

    fun showUpdateAvailableNotification(
        tagName: String,
    ): Boolean {
        ensureChannelsCreated()
        val sysStatus = inspectSystemNotificationStatus()
        if (!sysStatus.hasRuntimePermission || !sysStatus.areAppNotificationsEnabled) return false

        val cleanVersion = tagName.trim().removePrefix("v").removePrefix("V")
        val openReleaseIntent = Intent(context, MainActivity::class.java).apply {
            action = MainActivity.ACTION_SHOW_UPDATES
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openReleasePendingIntent = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID_UPDATE,
            openReleaseIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_UPDATES_ID)
            .setSmallIcon(R.drawable.ic_stat_parking)
            .setContentTitle("Mise à jour disponible")
            .setContentText("Version $cleanVersion disponible. Touchez pour voir les nouveautés et mettre à jour.")
            .setContentIntent(openReleasePendingIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)

        return try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID_UPDATE, builder.build())
            true
        } catch (_: SecurityException) {
            false
        }
    }

    /**
     * Posts a clearly identified diagnostic test notification triggered by the isolated
     * background diagnostic worker. Does not affect parking notification deduplication or Bark.
     */
    fun showBackgroundDiagnosticTestNotification(executedAtEpochMillis: Long): Boolean {
        ensureChannelsCreated()
        val sysStatus = inspectSystemNotificationStatus()
        if (!sysStatus.hasRuntimePermission || !sysStatus.areAppNotificationsEnabled) return false

        val timeStr = BlainvilleTimeRules.formatEpochTimeShortFr(executedAtEpochMillis)
        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openAppPendingIntent = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID_BG_DIAGNOSTIC_TEST,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_ALERTS_ID)
            .setSmallIcon(R.drawable.ic_stat_parking)
            .setContentTitle("[Test arrière-plan] Exécution réussie")
            .setContentText("Tâche WorkManager exécutée à $timeStr. Aucun impact sur le stationnement ni sur iPhone.")
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    "Tâche de diagnostic WorkManager exécutée avec succès à $timeStr.\nAucune donnée de stationnement ni aucune notification iPhone (Bark) n'a été modifiée.",
                ),
            )
            .setContentIntent(openAppPendingIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)

        return try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID_BG_DIAGNOSTIC_TEST, builder.build())
            true
        } catch (_: SecurityException) {
            false
        }
    }

    companion object {
        const val CHANNEL_STATUS_ID = "blainville_parking_status"
        const val CHANNEL_ALERTS_ID = "blainville_parking_alerts"
        const val CHANNEL_UPDATES_ID = "blainville_app_updates"
        private const val NOTIFICATION_ID_DAILY = 1001
        private const val NOTIFICATION_ID_UPDATE = 1050
        private const val NOTIFICATION_ID_BG_DIAGNOSTIC_TEST = 1098
        private const val NOTIFICATION_ID_TEST = 1099

        fun buildContent(
            targetDate: LocalDate,
            status: ParkingStatus,
            isUpdate: Boolean = false,
            isTest: Boolean = false,
        ): NotificationContent {
            val range = BlainvilleTimeRules.formatNightRangeFr(targetDate)
            val prefix = when {
                isTest -> "[Test] "
                isUpdate -> "[Mise à jour] "
                else -> ""
            }

            return when (status) {
                ParkingStatus.AUTHORIZED_EVEN -> NotificationContent(
                    title = "${prefix}\uD83D\uDFE2 Stationnement autorisé",
                    shortBody = "Cette nuit, $range — Adresses paires seulement",
                    bigTextBody = "Cette nuit, $range\nAdresses paires seulement\nDe minuit à 7 h",
                    actionLabel = "Site officiel",
                    actionUrl = BlainvilleWebClient.URL_OVERNIGHT_PARKING,
                )

                ParkingStatus.AUTHORIZED_ODD -> NotificationContent(
                    title = "${prefix}\uD83D\uDFE2 Stationnement autorisé",
                    shortBody = "Cette nuit, $range — Adresses impaires seulement",
                    bigTextBody = "Cette nuit, $range\nAdresses impaires seulement\nDe minuit à 7 h",
                    actionLabel = "Site officiel",
                    actionUrl = BlainvilleWebClient.URL_OVERNIGHT_PARKING,
                )

                ParkingStatus.PARTIALLY_AUTHORIZED_EVEN -> NotificationContent(
                    title = "${prefix}\uD83D\uDFE1 Stationnement partiellement autorisé",
                    shortBody = "Adresses paires seulement. Certaines rues sont exclues.",
                    bigTextBody = "Cette nuit, $range\nAdresses paires seulement.\nCertaines rues sont exclues.\nDe minuit à 7 h — Consultez les restrictions.",
                    actionLabel = "Voir les restrictions",
                    actionUrl = BlainvilleWebClient.URL_MUNICIPAL_REGULATIONS,
                )

                ParkingStatus.PARTIALLY_AUTHORIZED_ODD -> NotificationContent(
                    title = "${prefix}\uD83D\uDFE1 Stationnement partiellement autorisé",
                    shortBody = "Adresses impaires seulement. Certaines rues sont exclues.",
                    bigTextBody = "Cette nuit, $range\nAdresses impaires seulement.\nCertaines rues sont exclues.\nDe minuit à 7 h — Consultez les restrictions.",
                    actionLabel = "Voir les restrictions",
                    actionUrl = BlainvilleWebClient.URL_MUNICIPAL_REGULATIONS,
                )

                ParkingStatus.PROHIBITED -> NotificationContent(
                    title = "${prefix}\uD83D\uDD34 Stationnement interdit",
                    shortBody = "Cette nuit, $range — Interdit dans les rues (minuit à 7 h)",
                    bigTextBody = "Cette nuit, $range\nStationnement interdit dans les rues\nDe minuit à 7 h",
                    actionLabel = "Site officiel",
                    actionUrl = BlainvilleWebClient.URL_OVERNIGHT_PARKING,
                )

                ParkingStatus.PENDING_PUBLICATION,
                ParkingStatus.UNAVAILABLE,
                ParkingStatus.OFF_SEASON,
                -> NotificationContent(
                    title = "${prefix}\u26A0\uFE0F Stationnement non confirmé",
                    shortBody = "Impossible de confirmer le stationnement de cette nuit. Consultez le site de la Ville.",
                    bigTextBody = "Impossible de confirmer le stationnement de cette nuit ($range).\nConsultez le site officiel de la Ville de Blainville.",
                    actionLabel = "Site officiel",
                    actionUrl = BlainvilleWebClient.URL_OVERNIGHT_PARKING,
                )
            }
        }
    }
}
