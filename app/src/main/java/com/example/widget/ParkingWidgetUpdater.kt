package com.example.widget

import android.content.Context
import androidx.glance.appwidget.updateAll

object ParkingWidgetUpdater {
    suspend fun updateAllWidgets(context: Context) {
        try {
            ParkingWidget().updateAll(context.applicationContext)
        } catch (_: Exception) {
            // Safe no-op in test or headless contexts where AppWidgetService is unavailable
        }
    }
}
