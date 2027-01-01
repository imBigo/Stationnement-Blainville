package com.example

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import androidx.test.core.app.ApplicationProvider
import com.example.domain.ParkingStatus
import com.example.notifications.ParkingNotificationManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class ParkingNotificationRobolectricTest {
    @Test
    fun `Android keeps the neutral title and the restriction in both notification layouts`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val manager = ParkingNotificationManager(app)
        val posted = manager.showStatusNotification(
            targetDate = LocalDate.of(2026, 12, 23),
            status = ParkingStatus.PARTIALLY_AUTHORIZED_EVEN,
        )
        assertTrue(posted)
        val system = requireNotNull(app.getSystemService(NotificationManager::class.java))
        val alert = system.activeNotifications.single().notification
        val status = "🟡 Autorisé sauf certaines rues"
        assertEquals("Côté PAIR", alert.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
        assertEquals(status, alert.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
        val expanded = alert.extras.getCharSequence(Notification.EXTRA_BIG_TEXT).toString()
        assertEquals("$status\nAdresses paires seulement\nNuit du 22 au 23 décembre · De minuit à 7 h", expanded)
        assertEquals("Voir les restrictions", alert.actions.single().title.toString())
    }
}
