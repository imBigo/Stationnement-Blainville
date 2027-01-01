package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.bark.BarkApiClient
import com.example.data.bark.BarkApiResult
import com.example.data.bark.BarkDatabase
import com.example.data.bark.BarkDeliveryDao
import com.example.data.bark.BarkDeliveryRecordEntity
import com.example.data.bark.BarkPushClient
import com.example.data.bark.BarkPushRequest
import com.example.data.bark.BarkRecipientRepository
import com.example.data.bark.BarkSubmissionResult
import com.example.data.bark.RecipientDeliveryStatus
import com.example.domain.BlainvilleTimeRules
import com.example.domain.NotificationFilterMode
import com.example.domain.ParkingStatus
import com.example.domain.UserPreferences
import com.example.notifications.BarkDeliveryManager
import com.example.notifications.NotificationDecision
import com.example.notifications.NotificationDecisionEngine
import com.example.security.DeviceKeyCipher
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.time.LocalDate
import java.time.ZonedDateTime
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BarkNotificationTest {

    private lateinit var db: BarkDatabase
    private lateinit var repository: BarkRecipientRepository
    private val fakeCipher = FakeDeviceKeyCipher()
    private val blainvilleZone = BlainvilleTimeRules.BLAINVILLE_ZONE
    private val eveningDec22 = ZonedDateTime.of(2026, 12, 22, 17, 10, 0, 0, blainvilleZone)
    private val targetDec23 = LocalDate.of(2026, 12, 23)

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, BarkDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = BarkRecipientRepository(
            settingsDao = db.barkLocalSettingsDao(),
            recipientDao = db.barkRecipientDao(),
            deliveryDao = db.barkDeliveryDao(),
            cipher = fakeCipher,
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `fresh installation has Bark disabled, zero recipients, and sends zero remote notifications`() = runTest {
        val settings = repository.getSettings()
        assertFalse(settings.remoteNotificationsEnabled)
        assertFalse(settings.remoteFailureWarningsEnabled)
        assertTrue(repository.getAllRecipients().isEmpty())

        val pushCount = AtomicInteger(0)
        val mockClient = object : BarkPushClient {
            override suspend fun sendPush(request: BarkPushRequest): BarkApiResult {
                pushCount.incrementAndGet()
                return BarkApiResult.Accepted(200, "success", 1000L)
            }
        }
        val manager = BarkDeliveryManager(repository, mockClient)

        val statusReport = manager.deliverStatusToEnabledRecipients(
            targetDate = targetDec23,
            status = ParkingStatus.PROHIBITED,
            now = eveningDec22,
        )
        val fallbackReport = manager.deliverFailureWarningToEnabledRecipients(
            targetDate = targetDec23,
            now = eveningDec22.withHour(19),
        )

        assertTrue(statusReport.outcomes.isEmpty())
        assertTrue(fallbackReport.outcomes.isEmpty())
        assertEquals(0, pushCount.get())

        // Even if a recipient is manually added while Bark master toggle is OFF, still 0 requests sent
        repository.addRecipient("iPhone Test", "ValidKeyAlpha1234", NotificationFilterMode.ALL_NIGHTS)
        val reportWhileDisabled = manager.deliverStatusToEnabledRecipients(
            targetDate = targetDec23,
            status = ParkingStatus.PROHIBITED,
            now = eveningDec22,
        )
        assertTrue(reportWhileDisabled.outcomes.isEmpty())
        assertEquals(0, pushCount.get())

        // Native local Android notifications remain completely independent
        val localDecision = NotificationDecisionEngine.evaluateStatusNotification(
            targetDate = targetDec23,
            status = ParkingStatus.PROHIBITED,
            preferences = UserPreferences(notificationsEnabled = true),
        )
        assertEquals(NotificationDecision.SEND_STATUS, localDecision)
    }

    @Test
    fun `device key is encrypted at rest and never exposed in logs or string representations`() = runTest {
        val secretKey = "SuperSecretBarkKey987654"
        val id = repository.addRecipient("iPhone Copine", secretKey, NotificationFilterMode.ALL_NIGHTS)

        val storedEntity = db.barkRecipientDao().getById(id)
        assertNotNull(storedEntity)
        assertNotEquals(secretKey, storedEntity!!.encryptedDeviceKey)
        assertFalse(storedEntity.encryptedDeviceKey.contains(secretKey))
        assertFalse(storedEntity.toString().contains(secretKey))
        assertEquals("••••••••7654", storedEntity.maskedKeyPreview)
        assertEquals(secretKey, repository.getDecryptedDeviceKey(id))

        val req = BarkPushRequest(
            deviceKey = secretKey,
            title = "Test",
            body = "Corps",
            url = "https://blainville.ca/services/environnement-et-voirie/stationnement-nuit",
        )
        assertFalse(req.toString().contains(secretKey))
        assertTrue(req.toString().contains("[REDACTED]"))

        val logs = mutableListOf<String>()
        repository.setRemoteNotificationsEnabled(true)
        val manager = BarkDeliveryManager(
            recipientRepository = repository,
            barkPushClient = object : BarkPushClient {
                override suspend fun sendPush(request: BarkPushRequest): BarkApiResult =
                    BarkApiResult.PermanentFailure(
                        userMessageFr = "Clé refusée",
                        technicalDetail = BarkApiClient.sanitize("HTTP 400 invalid $secretKey", secretKey),
                    )
            },
            logSink = { _, _, msg -> logs.add(msg) },
        )

        manager.deliverStatusToEnabledRecipients(targetDec23, ParkingStatus.AUTHORIZED_ODD, eveningDec22)
        assertTrue(logs.isNotEmpty())
        assertTrue(logs.none { it.contains(secretKey) })
    }

    @Test
    fun `BarkApiClient enforces HTTPS, builds exact JSON payload, and classifies mocked HTTP responses`() = runTest {
        var rejectedHttp = false
        try {
            BarkApiClient(okHttpClient = OkHttpClient(), endpointUrl = "http://api.day.app/push")
        } catch (_: IllegalArgumentException) {
            rejectedHttp = true
        }
        assertTrue("BarkApiClient must reject non-HTTPS endpoints", rejectedHttp)

        val sampleReq = BarkPushRequest(
            deviceKey = "MockDeviceKey12345",
            title = "Côté IMPAIR",
            body = "🟢 Autorisé\nAdresses impaires seulement\nNuit du 22 au 23 décembre · De minuit à 7 h",
            group = "Stationnement Blainville",
            sound = "minuet",
            url = "https://blainville.ca/services/environnement-et-voirie/stationnement-nuit",
        )
        val json = BarkApiClient.buildPayloadJson(sampleReq)
        assertEquals("MockDeviceKey12345", json.getString("device_key"))
        assertEquals("Côté IMPAIR", json.getString("title"))
        assertEquals(sampleReq.body, json.getString("body"))
        assertEquals("Stationnement Blainville", json.getString("group"))
        assertEquals("minuet", json.getString("sound"))
        assertEquals(
            "https://blainville.ca/services/environnement-et-voirie/stationnement-nuit",
            json.getString("url"),
        )

        // 1. Mocked HTTP 200 success
        val okClient = BarkApiClient(mockedOkHttp(200, """{"code":200,"message":"success"}"""))
        assertTrue(okClient.sendPush(sampleReq) is BarkApiResult.Accepted)

        // 2. Mocked HTTP 400 invalid key -> PermanentFailure with key redacted
        val badKeyClient = BarkApiClient(
            mockedOkHttp(400, """{"code":400,"message":"cannot find key MockDeviceKey12345"}"""),
        )
        val badKeyResult = badKeyClient.sendPush(sampleReq)
        assertTrue(badKeyResult is BarkApiResult.PermanentFailure)
        assertFalse((badKeyResult as BarkApiResult.PermanentFailure).technicalDetail.contains("MockDeviceKey12345"))

        // 3. Mocked HTTP 503 -> TemporaryFailure (retryable)
        val unavailableClient = BarkApiClient(mockedOkHttp(503, """{"code":503,"message":"busy"}"""))
        assertTrue(unavailableClient.sendPush(sampleReq) is BarkApiResult.TemporaryFailure)

        // 4. Mocked HTTP 504 -> UncertainTimeout (do NOT blindly resend)
        val gatewayTimeoutClient = BarkApiClient(mockedOkHttp(504, """{"code":504,"message":"timeout"}"""))
        assertTrue(gatewayTimeoutClient.sendPush(sampleReq) is BarkApiResult.UncertainTimeout)

        // 5. Mocked SocketTimeoutException (read timeout) -> UncertainTimeout
        val readTimeoutClient = BarkApiClient(throwingOkHttp(SocketTimeoutException("timeout")))
        assertTrue(readTimeoutClient.sendPush(sampleReq) is BarkApiResult.UncertainTimeout)

        // 6. Mocked SocketTimeoutException (connect timed out) -> TemporaryFailure
        val connectTimeoutClient = BarkApiClient(throwingOkHttp(SocketTimeoutException("connect timed out")))
        assertTrue(connectTimeoutClient.sendPush(sampleReq) is BarkApiResult.TemporaryFailure)

        // 7. Mocked DNS failure -> TemporaryFailure
        val dnsClient = BarkApiClient(throwingOkHttp(UnknownHostException("api.day.app")))
        assertTrue(dnsClient.sendPush(sampleReq) is BarkApiResult.TemporaryFailure)
    }

    @Test
    fun `independent recipient filters, disabled toggle, and independent failure isolation`() = runTest {
        repository.setRemoteNotificationsEnabled(true)
        val idAll = repository.addRecipient("Alice", "KeyAlice12345678", NotificationFilterMode.ALL_NIGHTS)
        val idPartial = repository.addRecipient("Bob", "KeyBob1234567890", NotificationFilterMode.PROHIBITED_AND_PARTIAL)
        val idProhib = repository.addRecipient("Claire", "KeyClaire1234567", NotificationFilterMode.PROHIBITED_ONLY)
        val idDisabled = repository.addRecipient("Dan", "KeyDan1234567890", NotificationFilterMode.ALL_NIGHTS)
        repository.setRecipientEnabled(idDisabled, false)

        val sentKeys = mutableListOf<String>()
        val client = object : BarkPushClient {
            override suspend fun sendPush(request: BarkPushRequest): BarkApiResult {
                sentKeys.add(request.deviceKey)
                // Simulate Alice failing temporarily while Bob succeeds
                return if (request.deviceKey == "KeyAlice12345678") {
                    BarkApiResult.TemporaryFailure("Erreur réseau", "IOException")
                } else {
                    BarkApiResult.Accepted(200, "success", 2000L)
                }
            }
        }
        val manager = BarkDeliveryManager(repository, client)

        // Night 1: AUTHORIZED_ODD -> only Alice matches (fails temporarily); Bob & Claire filtered; Dan disabled
        val report1 = manager.deliverStatusToEnabledRecipients(targetDec23, ParkingStatus.AUTHORIZED_ODD, eveningDec22)
        assertEquals(listOf("KeyAlice12345678"), sentKeys)
        assertTrue(report1.hasRetryableFailures)
        assertEquals(RecipientDeliveryStatus.FAILED_TEMPORARY, report1.outcomes.first { it.recipientId == idAll }.outcome)
        assertEquals(RecipientDeliveryStatus.SKIPPED_FILTERED_OUT, report1.outcomes.first { it.recipientId == idPartial }.outcome)
        assertEquals(RecipientDeliveryStatus.SKIPPED_FILTERED_OUT, report1.outcomes.first { it.recipientId == idProhib }.outcome)
        assertEquals(RecipientDeliveryStatus.SKIPPED_DISABLED, report1.outcomes.first { it.recipientId == idDisabled }.outcome)

        // Night 2: PARTIALLY_AUTHORIZED_EVEN -> Alice fails temp, Bob succeeds independently!
        sentKeys.clear()
        val night2 = LocalDate.of(2026, 12, 24)
        val now2 = ZonedDateTime.of(2026, 12, 23, 17, 15, 0, 0, blainvilleZone)
        val report2 = manager.deliverStatusToEnabledRecipients(night2, ParkingStatus.PARTIALLY_AUTHORIZED_EVEN, now2)
        assertEquals(listOf("KeyAlice12345678", "KeyBob1234567890"), sentKeys)
        assertEquals(RecipientDeliveryStatus.FAILED_TEMPORARY, report2.outcomes.first { it.recipientId == idAll }.outcome)
        assertEquals(RecipientDeliveryStatus.ACCEPTED_BY_API, report2.outcomes.first { it.recipientId == idPartial }.outcome)
        assertEquals(RecipientDeliveryStatus.SKIPPED_FILTERED_OUT, report2.outcomes.first { it.recipientId == idProhib }.outcome)

        // Retry Night 2 now that network recovered -> ONLY Alice is retried; Bob is skipped as duplicate!
        sentKeys.clear()
        val okManager = BarkDeliveryManager(
            repository,
            object : BarkPushClient {
                override suspend fun sendPush(request: BarkPushRequest): BarkApiResult {
                    sentKeys.add(request.deviceKey)
                    assertEquals("Côté PAIR", request.title)
                    assertEquals("🟡 Autorisé sauf certaines rues\nAdresses paires seulement\nNuit du 23 au 24 décembre · De minuit à 7 h", request.body)
                    return BarkApiResult.Accepted(200, "success", 3000L)
                }
            },
        )
        val retryReport = okManager.deliverStatusToEnabledRecipients(night2, ParkingStatus.PARTIALLY_AUTHORIZED_EVEN, now2)
        assertEquals(listOf("KeyAlice12345678"), sentKeys)
        assertFalse(retryReport.hasRetryableFailures)
        assertEquals(RecipientDeliveryStatus.ACCEPTED_BY_API, retryReport.outcomes.first { it.recipientId == idAll }.outcome)
        assertEquals(RecipientDeliveryStatus.SKIPPED_DUPLICATE, retryReport.outcomes.first { it.recipientId == idPartial }.outcome)
    }

    @Test
    fun `persistent Room duplicate prevention blocks duplicates across restarts, concurrent calls, and supports status updates`() = runBlocking {
        repository.setRemoteNotificationsEnabled(true)
        val recipientId = repository.addRecipient("iPhone Marie", "KeyMarie12345678", NotificationFilterMode.ALL_NIGHTS)
        val recipient = repository.getRecipientById(recipientId)!!

        val sentRequests = CopyOnWriteArrayList<BarkPushRequest>()
        val gate = CompletableDeferred<Unit>()
        val slowClient = object : BarkPushClient {
            override suspend fun sendPush(request: BarkPushRequest): BarkApiResult {
                sentRequests.add(request)
                gate.await()
                return BarkApiResult.Accepted(200, "success", 5000L)
            }
        }

        // Launch 5 concurrent delivery attempts (simulating manual refresh + widget + background worker racing)
        val jobs = (1..5).map {
            async(Dispatchers.IO) {
                val freshManager = BarkDeliveryManager(repository, slowClient)
                freshManager.deliverStatusToEnabledRecipients(
                    targetDate = targetDec23,
                    status = ParkingStatus.AUTHORIZED_ODD,
                    now = eveningDec22,
                )
            }
        }
        delay(100)
        gate.complete(Unit)
        jobs.awaitAll()

        // Atomic Room slot claim MUST ensure at most ONE HTTP push was ever sent!
        assertEquals(1, sentRequests.size)
        assertEquals("Côté IMPAIR", sentRequests.single().title)
        assertEquals("🟢 Autorisé\nAdresses impaires seulement\nNuit du 22 au 23 décembre · De minuit à 7 h",
            sentRequests.single().body)
        val persistedRecords = repository.getDeliveryRecordsForRecipientAndDate(recipient.localUuid, targetDec23)
        assertEquals(1, persistedRecords.size)
        assertEquals(BarkSubmissionResult.ACCEPTED_BY_API.name, persistedRecords.first().submissionResult)

        // Simulate app restart / device reboot with a brand-new BarkDeliveryManager instance
        val restartManager = BarkDeliveryManager(
            repository,
            object : BarkPushClient {
                override suspend fun sendPush(request: BarkPushRequest): BarkApiResult {
                    sentRequests.add(request)
                    return BarkApiResult.Accepted(200, "success", 6000L)
                }
            },
        )
        val afterRestart = restartManager.deliverStatusToEnabledRecipients(
            targetDate = targetDec23,
            status = ParkingStatus.AUTHORIZED_ODD,
            now = eveningDec22.plusHours(1),
        )
        assertEquals(1, sentRequests.size)
        assertEquals(RecipientDeliveryStatus.SKIPPED_DUPLICATE, afterRestart.outcomes.single().outcome)

        // Official status changes from AUTHORIZED_ODD -> PROHIBITED: must send ONE updated notification!
        val afterStatusChange = restartManager.deliverStatusToEnabledRecipients(
            targetDate = targetDec23,
            status = ParkingStatus.PROHIBITED,
            now = eveningDec22.plusHours(2),
        )
        assertEquals(2, sentRequests.size)
        assertEquals(RecipientDeliveryStatus.ACCEPTED_BY_API, afterStatusChange.outcomes.single().outcome)
        assertTrue(
            "Updated notification title should indicate change",
            sentRequests.last().title.contains("[Mise à jour]"),
        )

        // Calling again with PROHIBITED does not duplicate the update
        val duplicateUpdate = restartManager.deliverStatusToEnabledRecipients(
            targetDate = targetDec23,
            status = ParkingStatus.PROHIBITED,
            now = eveningDec22.plusHours(3),
        )
        assertEquals(2, sentRequests.size)
        assertEquals(RecipientDeliveryStatus.SKIPPED_DUPLICATE, duplicateUpdate.outcomes.single().outcome)
    }

    @Test
    fun `uncertain HTTP timeout and stale crash-interrupted IN_FLIGHT are never blindly resent`() = runTest {
        repository.setRemoteNotificationsEnabled(true)
        val recipientId = repository.addRecipient("iPhone Julie", "KeyJulie12345678", NotificationFilterMode.ALL_NIGHTS)
        val recipient = repository.getRecipientById(recipientId)!!

        val pushAttempts = AtomicInteger(0)
        val timeoutManager = BarkDeliveryManager(
            repository,
            object : BarkPushClient {
                override suspend fun sendPush(request: BarkPushRequest): BarkApiResult {
                    pushAttempts.incrementAndGet()
                    return BarkApiResult.UncertainTimeout(
                        userMessageFr = "Délai d'attente expiré : résultat incertain.",
                        technicalDetail = "SocketTimeoutException: timeout",
                    )
                }
            },
        )

        // Attempt 1 times out ambiguously
        val report1 = timeoutManager.deliverStatusToEnabledRecipients(targetDec23, ParkingStatus.PROHIBITED, eveningDec22)
        assertEquals(1, pushAttempts.get())
        assertEquals(RecipientDeliveryStatus.UNCERTAIN_TIMEOUT, report1.outcomes.single().outcome)
        assertFalse("Uncertain timeout must NOT trigger blind automatic retry", report1.hasRetryableFailures)

        // Attempt 2 (e.g. manual refresh or worker restart) MUST NOT blindly resend
        val report2 = timeoutManager.deliverStatusToEnabledRecipients(targetDec23, ParkingStatus.PROHIBITED, eveningDec22.plusMinutes(5))
        assertEquals(1, pushAttempts.get())
        assertEquals(RecipientDeliveryStatus.UNCERTAIN_TIMEOUT, report2.outcomes.single().outcome)

        // Also test stale IN_FLIGHT record left behind by an app crash/reboot on a new date
        val night2 = LocalDate.of(2026, 12, 24)
        db.barkDeliveryDao().insertOrIgnore(
            BarkDeliveryRecordEntity(
                recipientLocalId = recipient.localUuid,
                targetRestrictionDateIso = night2.toString(),
                parkingStatus = ParkingStatus.PROHIBITED.name,
                submissionTimestampMillis = 1_000L, // old timestamp (> 60s ago)
                submissionResult = BarkSubmissionResult.IN_FLIGHT.name,
            ),
        )
        val crashRecoveryManager = BarkDeliveryManager(
            recipientRepository = repository,
            barkPushClient = object : BarkPushClient {
                override suspend fun sendPush(request: BarkPushRequest): BarkApiResult {
                    pushAttempts.incrementAndGet()
                    return BarkApiResult.Accepted(200, "success", 200_000L)
                }
            },
            clockMillis = { 200_000L },
        )
        val reportAfterCrash = crashRecoveryManager.deliverStatusToEnabledRecipients(
            targetDate = night2,
            status = ParkingStatus.PROHIBITED,
            now = ZonedDateTime.of(2026, 12, 23, 18, 0, 0, 0, blainvilleZone),
        )
        assertEquals(1, pushAttempts.get())
        assertEquals(RecipientDeliveryStatus.UNCERTAIN_TIMEOUT, reportAfterCrash.outcomes.single().outcome)
        val recoveredRecord = db.barkDeliveryDao().getRecord(
            recipient.localUuid,
            night2.toString(),
            ParkingStatus.PROHIBITED.name,
        )
        assertEquals(BarkSubmissionResult.UNCERTAIN_TIMEOUT.name, recoveredRecord?.submissionResult)
    }

    @Test
    fun `expired parking notifications are never sent or retried and failure warnings respect opt-in and suppression`() = runTest {
        repository.setRemoteNotificationsEnabled(true)
        repository.addRecipient("iPhone Alex", "KeyAlex123456789", NotificationFilterMode.ALL_NIGHTS)

        val pushAttempts = AtomicInteger(0)
        val manager = BarkDeliveryManager(
            repository,
            object : BarkPushClient {
                override suspend fun sendPush(request: BarkPushRequest): BarkApiResult {
                    pushAttempts.incrementAndGet()
                    return BarkApiResult.Accepted(200, "success", 9000L)
                }
            },
        )

        // At 07:00 on Dec 23, targetDec23 is expired -> must NOT send
        val morningExpired = ZonedDateTime.of(2026, 12, 23, 7, 0, 0, 0, blainvilleZone)
        val expiredReport = manager.deliverStatusToEnabledRecipients(
            targetDate = targetDec23,
            status = ParkingStatus.PROHIBITED,
            now = morningExpired,
        )
        assertEquals(0, pushAttempts.get())
        assertFalse(expiredReport.hasRetryableFailures)
        assertEquals(RecipientDeliveryStatus.SKIPPED_EXPIRED, expiredReport.outcomes.single().outcome)

        // Failure warning disabled by default -> sends 0
        val warningOff = manager.deliverFailureWarningToEnabledRecipients(
            targetDate = targetDec23,
            now = eveningDec22.withHour(19),
        )
        assertEquals(0, pushAttempts.get())
        assertTrue(warningOff.outcomes.isEmpty())

        // Enable failure warnings -> sends once, deduplicates second time
        repository.setRemoteFailureWarningsEnabled(true)
        val warningOn1 = manager.deliverFailureWarningToEnabledRecipients(
            targetDate = targetDec23,
            now = eveningDec22.withHour(19),
        )
        assertEquals(1, pushAttempts.get())
        assertEquals(RecipientDeliveryStatus.ACCEPTED_BY_API, warningOn1.outcomes.single().outcome)

        val warningOn2 = manager.deliverFailureWarningToEnabledRecipients(
            targetDate = targetDec23,
            now = eveningDec22.withHour(19).plusMinutes(5),
        )
        assertEquals(1, pushAttempts.get())
        assertEquals(RecipientDeliveryStatus.SKIPPED_DUPLICATE, warningOn2.outcomes.single().outcome)

        // If a confirmed status WAS already delivered for night2, failure warning must be suppressed
        val night2 = LocalDate.of(2026, 12, 24)
        val now2 = ZonedDateTime.of(2026, 12, 23, 17, 10, 0, 0, blainvilleZone)
        manager.deliverStatusToEnabledRecipients(night2, ParkingStatus.AUTHORIZED_EVEN, now2)
        assertEquals(2, pushAttempts.get())

        val suppressedWarning = manager.deliverFailureWarningToEnabledRecipients(night2, now2.withHour(19))
        assertEquals(2, pushAttempts.get())
        assertEquals(RecipientDeliveryStatus.SKIPPED_DUPLICATE, suppressedWarning.outcomes.single().outcome)
        assertNotNull(
            db.barkDeliveryDao().getRecord(
                repository.getAllRecipients().single().localUuid,
                targetDec23.toString(),
                BarkDeliveryDao.STATUS_FALLBACK_UNCONFIRMED,
            ),
        )
    }

    @Test
    fun `extractDeviceKeyFromInput accepts raw keys and official https Bark URLs while rejecting unsafe inputs`() {
        assertEquals(
            "AbCdEfGhIjKlMnOpQrStUv",
            BarkRecipientRepository.extractDeviceKeyFromInput("  AbCdEfGhIjKlMnOpQrStUv  "),
        )
        assertEquals(
            "AbCdEfGhIjKlMnOpQrStUv",
            BarkRecipientRepository.extractDeviceKeyFromInput("https://api.day.app/AbCdEfGhIjKlMnOpQrStUv"),
        )
        assertEquals(
            "AbCdEfGhIjKlMnOpQrStUv",
            BarkRecipientRepository.extractDeviceKeyFromInput(
                "https://api.day.app/AbCdEfGhIjKlMnOpQrStUv/Titre/Message?sound=minuet",
            ),
        )

        // Unsafe or invalid inputs must return null
        assertEquals(
            null,
            BarkRecipientRepository.extractDeviceKeyFromInput("http://api.day.app/AbCdEfGhIjKlMnOpQrStUv"),
        )
        assertEquals(
            null,
            BarkRecipientRepository.extractDeviceKeyFromInput("https://api.day.app/push"),
        )
        assertEquals(
            null,
            BarkRecipientRepository.extractDeviceKeyFromInput("https://evil.example.com/AbCdEfGhIjKlMnOpQrStUv"),
        )
        assertEquals(
            null,
            BarkRecipientRepository.extractDeviceKeyFromInput("short"),
        )
    }

    @Test
    fun `duplicate Bark device key is rejected on add and update including URL equivalent`() = runTest {
        val rawKey = "UniqueBarkDeviceKey12345"
        val firstId = repository.addRecipient("iPhone Principal", rawKey, NotificationFilterMode.ALL_NIGHTS)
        val secondId = repository.addRecipient("iPhone Secondaire", "AnotherValidKey987654", NotificationFilterMode.PROHIBITED_ONLY)

        // Attempting to add the exact same raw key must fail
        var rejectedRawDuplicate = false
        try {
            repository.addRecipient("Doublon", rawKey, NotificationFilterMode.ALL_NIGHTS)
        } catch (_: IllegalArgumentException) {
            rejectedRawDuplicate = true
        }
        assertTrue("Duplicate raw Bark key must be rejected", rejectedRawDuplicate)

        // Attempting to add the same key wrapped in a Bark URL must also fail
        var rejectedUrlDuplicate = false
        try {
            repository.addRecipient("Doublon URL", "https://api.day.app/$rawKey", NotificationFilterMode.ALL_NIGHTS)
        } catch (_: IllegalArgumentException) {
            rejectedUrlDuplicate = true
        }
        assertTrue("Duplicate Bark URL resolving to same key must be rejected", rejectedUrlDuplicate)

        // Updating the second recipient to reuse the first recipient's key must fail
        var rejectedUpdateDuplicate = false
        try {
            repository.updateRecipient(secondId, "iPhone Secondaire", rawKey, NotificationFilterMode.ALL_NIGHTS)
        } catch (_: IllegalArgumentException) {
            rejectedUpdateDuplicate = true
        }
        assertTrue("Updating another recipient to an existing Bark key must be rejected", rejectedUpdateDuplicate)

        // Updating the FIRST recipient while keeping its own key must succeed
        repository.updateRecipient(firstId, "iPhone Renommé", rawKey, NotificationFilterMode.PROHIBITED_AND_PARTIAL)
        val updated = repository.getRecipientById(firstId)
        assertEquals("iPhone Renommé", updated?.name)
        assertEquals(NotificationFilterMode.PROHIBITED_AND_PARTIAL, updated?.filterMode)
    }

    private fun mockedOkHttp(code: Int, jsonBody: String): OkHttpClient = OkHttpClient.Builder()
        .addInterceptor(
            Interceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(code)
                    .message("Mocked")
                    .body(jsonBody.toResponseBody("application/json; charset=utf-8".toMediaType()))
                    .build()
            },
        )
        .build()

    private fun throwingOkHttp(exception: Exception): OkHttpClient = OkHttpClient.Builder()
        .addInterceptor(
            Interceptor { _ ->
                throw exception
            },
        )
        .build()

    private class FakeDeviceKeyCipher : DeviceKeyCipher {
        override fun encrypt(plaintext: String): String =
            "enc_v1:${plaintext.reversed()}"

        override fun decrypt(ciphertext: String): String? =
            ciphertext.removePrefix("enc_v1:").takeIf { ciphertext.startsWith("enc_v1:") }?.reversed()
    }
}
