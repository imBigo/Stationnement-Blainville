package com.example

import com.example.domain.NotificationFilterMode
import com.example.domain.ParkingStatus
import com.example.domain.UserPreferences
import com.example.notifications.NotificationDecision
import com.example.notifications.NotificationDecisionEngine
import com.example.notifications.ParkingNotificationManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class NotificationDecisionEngineTest {

    private val dec23 = LocalDate.of(2026, 12, 23)

    @Test
    fun `prevents duplicate notifications for same date and same status`() {
        val prefs = UserPreferences(
            notificationsEnabled = true,
            notificationFilterMode = NotificationFilterMode.ALL_NIGHTS,
            lastNotifiedDateIso = "2026-12-23",
            lastNotifiedStatus = ParkingStatus.AUTHORIZED_ODD.name,
        )

        val decision = NotificationDecisionEngine.evaluateStatusNotification(
            targetDate = dec23,
            status = ParkingStatus.AUTHORIZED_ODD,
            preferences = prefs,
        )
        assertEquals(NotificationDecision.SKIP_DUPLICATE, decision)
    }

    @Test
    fun `sends new notification if official status changes for same date`() {
        val prefs = UserPreferences(
            notificationsEnabled = true,
            notificationFilterMode = NotificationFilterMode.ALL_NIGHTS,
            lastNotifiedDateIso = "2026-12-23",
            lastNotifiedStatus = ParkingStatus.AUTHORIZED_ODD.name,
        )

        val decision = NotificationDecisionEngine.evaluateStatusNotification(
            targetDate = dec23,
            status = ParkingStatus.PROHIBITED,
            preferences = prefs,
        )
        assertEquals(NotificationDecision.SEND_STATUS, decision)
    }

    @Test
    fun `respects notification filter modes accurately`() {
        val prohibitedOnly = UserPreferences(
            notificationsEnabled = true,
            notificationFilterMode = NotificationFilterMode.PROHIBITED_ONLY,
        )
        assertEquals(
            NotificationDecision.SKIP_FILTERED_OUT,
            NotificationDecisionEngine.evaluateStatusNotification(dec23, ParkingStatus.AUTHORIZED_EVEN, prohibitedOnly),
        )
        assertEquals(
            NotificationDecision.SKIP_FILTERED_OUT,
            NotificationDecisionEngine.evaluateStatusNotification(dec23, ParkingStatus.PARTIALLY_AUTHORIZED_EVEN, prohibitedOnly),
        )
        assertEquals(
            NotificationDecision.SEND_STATUS,
            NotificationDecisionEngine.evaluateStatusNotification(dec23, ParkingStatus.PROHIBITED, prohibitedOnly),
        )

        val prohibitedAndPartial = prohibitedOnly.copy(
            notificationFilterMode = NotificationFilterMode.PROHIBITED_AND_PARTIAL,
        )
        assertEquals(
            NotificationDecision.SKIP_FILTERED_OUT,
            NotificationDecisionEngine.evaluateStatusNotification(dec23, ParkingStatus.AUTHORIZED_ODD, prohibitedAndPartial),
        )
        assertEquals(
            NotificationDecision.SEND_STATUS,
            NotificationDecisionEngine.evaluateStatusNotification(dec23, ParkingStatus.PARTIALLY_AUTHORIZED_ODD, prohibitedAndPartial),
        )
    }

    @Test
    fun `fallback reminder fires once when unconfirmed and skips once confirmed or already sent`() {
        val prefs = UserPreferences(
            notificationsEnabled = true,
            failureNotificationsEnabled = true,
        )
        assertEquals(
            NotificationDecision.SEND_FALLBACK_UNCONFIRMED,
            NotificationDecisionEngine.evaluateFallbackNotification(dec23, hasConfirmedRecordForDate = false, preferences = prefs),
        )
        assertEquals(
            NotificationDecision.SKIP_NOT_APPLICABLE,
            NotificationDecisionEngine.evaluateFallbackNotification(dec23, hasConfirmedRecordForDate = true, preferences = prefs),
        )
        assertEquals(
            NotificationDecision.SKIP_DUPLICATE,
            NotificationDecisionEngine.evaluateFallbackNotification(
                dec23,
                hasConfirmedRecordForDate = false,
                preferences = prefs.copy(lastFallbackNotifiedDateIso = "2026-12-23"),
            ),
        )
    }

    @Test
    fun `french notification templates include applicable date range and street side`() {
        val oddContent = ParkingNotificationManager.buildContent(dec23, ParkingStatus.AUTHORIZED_ODD)
        assertEquals("Côté IMPAIR", oddContent.title)
        assertEquals("🟢 Autorisé", oddContent.shortBody)
        assertTrue(oddContent.bigTextBody.contains("du 22 au 23 décembre"))
        assertTrue(oddContent.bigTextBody.contains("Adresses impaires seulement"))

        val partialContent = ParkingNotificationManager.buildContent(dec23, ParkingStatus.PARTIALLY_AUTHORIZED_EVEN)
        assertEquals("Côté PAIR", partialContent.title)
        assertEquals("🟡 Autorisé sauf certaines rues", partialContent.shortBody)
        assertTrue(partialContent.bigTextBody.contains("Adresses paires seulement"))
        assertEquals("Voir les restrictions", partialContent.actionLabel)

        val prohibitedContent = ParkingNotificationManager.buildContent(dec23, ParkingStatus.PROHIBITED)
        assertTrue(prohibitedContent.title.contains("Stationnement interdit"))
        assertTrue(prohibitedContent.bigTextBody.contains("De minuit à 7 h"))
    }

    @Test
    fun `official side stays neutral and the status starts both compact and expanded alerts`() {
        for ((status, side) in listOf(
            ParkingStatus.AUTHORIZED_EVEN to "PAIR",
            ParkingStatus.PARTIALLY_AUTHORIZED_EVEN to "PAIR",
            ParkingStatus.AUTHORIZED_ODD to "IMPAIR",
            ParkingStatus.PARTIALLY_AUTHORIZED_ODD to "IMPAIR",
        )) {
            val day = if (side == "PAIR") dec23 else dec23.minusDays(1)
            val update = ParkingNotificationManager.buildContent(day, status, isUpdate = true)
            val addresses = if (side == "PAIR") "Adresses paires seulement" else "Adresses impaires seulement"
            val expectedStatus = if (status.isPartiallyAuthorized) "🟡 Autorisé sauf certaines rues" else "🟢 Autorisé"
            val regular = ParkingNotificationManager.buildContent(day, status)
            val test = ParkingNotificationManager.buildContent(day, status, isTest = true)
            assertEquals("Côté $side", regular.title)
            assertEquals("Côté $side [Mise à jour]", update.title)
            assertEquals("[Test] Côté $side", test.title)
            for (alert in listOf(regular, update, test)) {
                assertEquals(expectedStatus, alert.shortBody)
                val lines = alert.bigTextBody.lines()
                assertEquals(3, lines.size)
                assertEquals(expectedStatus, lines[0])
                assertEquals(addresses, lines[1])
                assertTrue(lines[2].endsWith("De minuit à 7 h"))
            }
        }
    }

    @Test
    fun `no side is suggested without a confirmed authorization`() {
        for (status in listOf(ParkingStatus.PROHIBITED, ParkingStatus.OFF_SEASON,
            ParkingStatus.PENDING_PUBLICATION, ParkingStatus.UNAVAILABLE)) {
            val content = ParkingNotificationManager.buildContent(dec23, status, isUpdate = true)
            for (line in listOf(content.title, content.shortBody, content.bigTextBody)) {
                assertTrue(!line.contains("pair", ignoreCase = true))
                assertTrue(!line.contains("finissant", ignoreCase = true))
            }
        }
    }
}
