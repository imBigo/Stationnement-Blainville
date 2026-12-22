package com.example.worker

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.StationnementApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Re-verifies WorkManager daily scheduling and refreshes Glance widgets after device reboot,
 * app update, or clock/timezone changes.
 */
class BootAndTimeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (
            action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED &&
            action != Intent.ACTION_TIME_CHANGED &&
            action != Intent.ACTION_TIMEZONE_CHANGED
        ) {
            return
        }

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val app = context.applicationContext as? StationnementApplication ?: return@launch
                val container = app.container
                val prefs = container.preferencesRepository.getPreferences()
                val barkSettings = container.barkRecipientRepository.getSettings()
                if (prefs.notificationsEnabled || barkSettings.remoteNotificationsEnabled) {
                    container.workScheduler.scheduleNextDailyCheck()
                }
                container.parkingRepository.log(
                    "INFO",
                    "SYSTEM",
                    "Planification et widgets réactualisés suite à $action.",
                )
                container.updateAllWidgets()
            } finally {
                pendingResult.finish()
            }
        }
    }
}
