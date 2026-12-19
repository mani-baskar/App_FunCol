package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import com.example.cloud.AuthResponseDto
import com.example.cloud.CloudAccountCredentials
import com.example.cloud.CloudEventDto
import com.example.cloud.CloudEventResponseDto
import com.example.cloud.CloudEventsListResponseDto
import com.example.cloud.CloudProfileMapper
import com.example.cloud.CloudSessionStore
import com.example.cloud.CloudSyncEngine
import com.example.cloud.CloudSyncRunResult
import com.example.cloud.CloudSyncScheduler
import com.example.cloud.CreateCloudEventRequestDto
import com.example.cloud.CreateOrderRequestDto
import com.example.cloud.CreateOrderResponseDto
import com.example.cloud.CustomerDto
import com.example.cloud.EventOrderDto
import com.example.cloud.FunColApiService
import com.example.cloud.HealthResponseDto
import com.example.cloud.LoginRequestDto
import com.example.cloud.PricingQuoteDto
import com.example.cloud.PricingResponseDto
import com.example.cloud.PulledOpDto
import com.example.cloud.RecoveryResetRequestDto
import com.example.cloud.RecoveryResetResponseDto
import com.example.cloud.RefreshRequestDto
import com.example.cloud.RegisterRequestDto
import com.example.cloud.ResumableActivationsResponseDto
import com.example.cloud.SyncOpResultDto
import com.example.cloud.SyncPullResponseDto
import com.example.cloud.SyncPushRequestDto
import com.example.cloud.SyncPushResponseDto
import com.example.cloud.TokenBundleDto
import com.example.data.CreateEventRequest
import com.example.data.FunColRepository
import com.example.data.NewGiftLineInput
import com.example.data.db.FunColDatabase
import com.example.identity.DeviceIdentity
import com.example.identity.SessionManager
import com.example.identity.UserProfileType
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.Response
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FunColCloudSyncRobolectricTest {

    private lateinit var context: Context
    private lateinit var db: FunColDatabase
    private lateinit var sessionStore: CloudSessionStore
    private lateinit var repo: FunColRepository
    private lateinit var deviceIdentity: DeviceIdentity
    private var queuedCallbacks = 0

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, FunColDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        sessionStore = CloudSessionStore(context)
        sessionStore.clear()
        deviceIdentity = DeviceIdentity("DEV-CLOUD-TEST1", "secret-cloud-hex-001", "11:22:33:44:55:66")
        queuedCallbacks = 0
        repo = FunColRepository(db, deviceIdentity) { queuedCallbacks++ }
    }

    @After
    fun tearDown() {
        sessionStore.clear()
        db.close()
    }

    @Test
    fun `Room MIGRATION_1_2 preserves existing v1 events and sync operations non-destructively`() {
        val dbName = "migration_1_2_test.db"
        context.deleteDatabase(dbName)
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(1) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL(
                            """
                            CREATE TABLE events (
                                eventId TEXT NOT NULL PRIMARY KEY,
                                humanId TEXT NOT NULL,
                                name TEXT NOT NULL,
                                eventType TEXT NOT NULL,
                                eventDate TEXT NOT NULL,
                                ownerDeviceId TEXT NOT NULL,
                                ownerKeyFingerprint TEXT NOT NULL,
                                createdByProfile TEXT NOT NULL,
                                createdAt INTEGER NOT NULL
                            )
                            """.trimIndent()
                        )
                        db.execSQL(
                            """
                            CREATE TABLE sync_operations (
                                operationUuid TEXT NOT NULL PRIMARY KEY,
                                eventId TEXT NOT NULL,
                                membershipVersion INTEGER NOT NULL,
                                stationCode TEXT NOT NULL,
                                stationSequence INTEGER NOT NULL,
                                recordId TEXT NOT NULL,
                                opType TEXT NOT NULL,
                                payloadJson TEXT NOT NULL,
                                payloadHash TEXT NOT NULL,
                                status TEXT NOT NULL,
                                sourceDeviceId TEXT NOT NULL,
                                createdAt INTEGER NOT NULL
                            )
                            """.trimIndent()
                        )
                        db.execSQL(
                            """
                            INSERT INTO events VALUES (
                                'ev_legacy_1', 'FCL-1111', 'Legacy Wedding', 'Wedding', '2026-10-01',
                                'DEV-OLD', 'FP-OLD', 'FAMILY', 1700000000000
                            )
                            """.trimIndent()
                        )
                        db.execSQL(
                            """
                            INSERT INTO sync_operations VALUES (
                                'op_legacy_1', 'ev_legacy_1', 1, 'A', 1, 'gift_1',
                                'GIFT_CREATE', '{}', 'hash1', 'APPLIED', 'DEV-OLD', 1700000000000
                            )
                            """.trimIndent()
                        )
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )

        val writable = helper.writableDatabase
        FunColDatabase.MIGRATION_1_2.migrate(writable)

        writable.query("SELECT eventId, name, isCloudBacked, cloudSyncCursor FROM events WHERE eventId = 'ev_legacy_1'").use { c ->
            assertTrue("Legacy event must survive migration", c.moveToFirst())
            assertEquals("Legacy Wedding", c.getString(1))
            assertEquals(0, c.getInt(2))
            assertEquals(0L, c.getLong(3))
        }
        writable.query("SELECT operationUuid, cloudStatus, cloudSeq, retryCount FROM sync_operations WHERE operationUuid = 'op_legacy_1'").use { c ->
            assertTrue("Legacy sync op must survive migration", c.moveToFirst())
            assertEquals("LOCAL_ONLY", c.getString(1))
            assertEquals(0L, c.getLong(2))
            assertEquals(0, c.getInt(3))
        }
        helper.close()
        context.deleteDatabase(dbName)
    }

    @Test
    fun `demo admin account stays strictly isolated from cloud sync`() = runTest {
        val fakeApi = FakeFunColApiService()
        val engine = CloudSyncEngine(fakeApi, sessionStore, repo)
        val sessionManager = SessionManager()

        val demoSession = sessionManager.login("admin", "admin", currentTaskId = 101).getOrThrow()
        assertTrue(demoSession.isDemoAdmin)
        assertFalse(demoSession.isCloudAccount)

        val runResult = engine.syncAllPendingCloudEvents()
        assertTrue("Demo / signed-out mode must skip cloud sync", runResult is CloudSyncRunResult.SkippedDemoOrSignedOut)
        assertEquals("Zero network calls allowed in demo mode", 0, fakeApi.pushCalls)
    }

    @Test
    fun `CloudProfileMapper maps Android MANAGER to backend PLANNER cleanly`() {
        assertEquals("FAMILY", CloudProfileMapper.toApi(UserProfileType.FAMILY))
        assertEquals("PLANNER", CloudProfileMapper.toApi(UserProfileType.MANAGER))
        assertEquals(UserProfileType.MANAGER, CloudProfileMapper.fromApi("PLANNER"))
        assertEquals(UserProfileType.MANAGER, CloudProfileMapper.fromApi("MANAGER"))
        assertEquals(UserProfileType.FAMILY, CloudProfileMapper.fromApi("FAMILY"))
    }

    @Test
    fun `cloud-backed event works offline during server downtime and syncs idempotently on recovery`() = runTest {
        val fakeApi = FakeFunColApiService()
        val engine = CloudSyncEngine(fakeApi, sessionStore, repo)

        // Sign in a commercial customer
        sessionStore.save(
            CloudAccountCredentials(
                customerId = "cust_001",
                phoneE164 = "+919876543210",
                email = null,
                displayName = "Anitha",
                profileType = UserProfileType.FAMILY,
                accessToken = "tok_access_1",
                refreshToken = "tok_refresh_1"
            )
        )

        val ev = repo.createCloudBackedEvent(
            request = CreateEventRequest(
                draftId = "cloud:ord_001",
                name = "Anitha Family Wedding",
                eventType = "Wedding",
                eventDate = "2026-12-20",
                venue = "Madurai",
                hostNames = "Anitha & Kumar",
                sidesCsv = "Bride,Groom",
                sessionsCsv = "Morning,Reception",
                defaultPaymentMode = "CASH",
                clientName = "",
                budgetPaise = 200_000_00L,
                receiptLanguage = "ta",
                profileType = UserProfileType.FAMILY,
                ownerDisplayName = "Anitha"
            ),
            cloudEventId = "ev_cloud_001",
            cloudOrderId = "ord_001",
            publicCode = "FCL-9001"
        ).getOrThrow()

        // 1. Simulate server downtime: customer still records gifts offline cleanly
        fakeApi.simulateServerDown = true
        val savedGift = repo.recordGift(
            eventId = ev.eventId,
            submissionId = "sub_offline_1",
            guestName = "Ramesh",
            isAnonymous = false,
            town = "Madurai",
            phone = "9840012345",
            sessionName = "Morning",
            side = "Bride",
            intermediary = "",
            occasionNote = "",
            lines = listOf(NewGiftLineInput(lineType = "CASH", amountPaise = 500_000L)),
            operatorName = "Anitha",
            enqueuePrint = false
        ).getOrThrow()

        assertEquals("A-0001", savedGift.receiptNumber)
        assertTrue("Queue hook must trigger WorkManager", queuedCallbacks >= 1)

        val downResult = engine.syncAllPendingCloudEvents()
        assertTrue("Server outage must return RetryableError", downResult is CloudSyncRunResult.RetryableError)

        val opDuringOutage = db.printAndSyncDao().getSyncOperation(savedGift.operationUuid)
        assertNotNull(opDuringOutage)
        assertEquals("PENDING", opDuringOutage!!.cloudStatus)
        assertEquals(1, opDuringOutage.retryCount)

        // 2. Server comes back online: WorkManager / sync engine retries and marks SYNCED without duplicates
        fakeApi.simulateServerDown = false
        val recoveryResult = engine.syncAllPendingCloudEvents()
        assertTrue("Recovery sync must succeed", recoveryResult is CloudSyncRunResult.Success)
        val success = recoveryResult as CloudSyncRunResult.Success
        assertEquals(1, success.pushed)

        val syncedOp = db.printAndSyncDao().getSyncOperation(savedGift.operationUuid)!!
        assertEquals("SYNCED", syncedOp.cloudStatus)
        assertTrue(syncedOp.cloudSeq > 0L)

        val updatedEvent = db.eventDao().getEvent(ev.eventId)!!
        assertTrue("Cloud cursor must advance after pull", updatedEvent.cloudSyncCursor >= syncedOp.cloudSeq)
        assertEquals("Local gifts must never duplicate", 1, db.giftDao().getGiftsOnce(ev.eventId).size)
    }

    @Test
    fun `WorkManager CloudSyncScheduler enqueues immediate and periodic connected sync work`() {
        val config = Configuration.Builder().build()
        WorkManagerTestInitHelper.initializeTestWorkManager(context, config)

        CloudSyncScheduler.enqueueImmediateSync(context)
        CloudSyncScheduler.ensurePeriodicSync(context)

        val wm = WorkManager.getInstance(context)
        val immediate = wm.getWorkInfosForUniqueWork(CloudSyncScheduler.IMMEDIATE_WORK_NAME).get()
        val periodic = wm.getWorkInfosForUniqueWork(CloudSyncScheduler.PERIODIC_WORK_NAME).get()

        assertEquals(1, immediate.size)
        assertEquals(WorkInfo.State.ENQUEUED, immediate.first().state)
        assertEquals(1, periodic.size)
        assertEquals(WorkInfo.State.ENQUEUED, periodic.first().state)
    }

    private class FakeFunColApiService : FunColApiService {
        var simulateServerDown = false
        var pushCalls = 0
        private var seqCounter = 0L

        override suspend fun health(): Response<HealthResponseDto> =
            Response.success(HealthResponseDto("ok", razorpayEnabled = false))

        override suspend fun register(body: RegisterRequestDto): Response<AuthResponseDto> =
            Response.success(
                AuthResponseDto(
                    customer = CustomerDto("cust_new", body.phone, body.email, body.displayName, body.profile),
                    tokens = TokenBundleDto("acc_1", "ref_1"),
                    recoveryCodes = listOf("AAAA-BBBB", "CCCC-DDDD")
                )
            )

        override suspend fun login(body: LoginRequestDto): Response<AuthResponseDto> =
            Response.success(
                AuthResponseDto(
                    customer = CustomerDto("cust_1", body.identifier, null, "Customer", "FAMILY"),
                    tokens = TokenBundleDto("acc_1", "ref_1")
                )
            )

        override suspend fun refresh(body: RefreshRequestDto): Response<AuthResponseDto> =
            Response.success(
                AuthResponseDto(
                    customer = CustomerDto("cust_1", "+919876543210", null, "Customer", "FAMILY"),
                    tokens = TokenBundleDto("acc_2", "ref_2")
                )
            )

        override suspend fun logout(bearer: String, deviceId: String): Response<Map<String, Any?>> =
            Response.success(mapOf("status" to "logged_out"))

        override suspend fun resetPasswordWithRecovery(body: RecoveryResetRequestDto): Response<RecoveryResetResponseDto> =
            Response.success(RecoveryResetResponseDto("password_reset", remainingRecoveryCodes = 7))

        override suspend fun getPricing(
            bearer: String,
            deviceId: String,
            profile: String,
            promoCode: String?
        ): Response<PricingResponseDto> = Response.success(
            PricingResponseDto(
                PricingQuoteDto(
                    profile = profile,
                    configured = true,
                    baseFeePaise = 49900L,
                    effectiveFeePaise = 49900L,
                    payablePaise = 49900L,
                    razorpayEnabled = false
                )
            )
        )

        override suspend fun createOrder(
            bearer: String,
            deviceId: String,
            body: CreateOrderRequestDto
        ): Response<CreateOrderResponseDto> = Response.success(
            CreateOrderResponseDto(
                EventOrderDto("ord_1", body.profile, 0L, body.promoCode, "LIVE", "PROMO", "VERIFIED")
            )
        )

        override suspend fun listResumableActivations(
            bearer: String,
            deviceId: String
        ): Response<ResumableActivationsResponseDto> = Response.success(ResumableActivationsResponseDto(emptyList()))

        override suspend fun createEvent(
            bearer: String,
            deviceId: String,
            body: CreateCloudEventRequestDto
        ): Response<CloudEventResponseDto> = Response.success(
            CloudEventResponseDto(
                CloudEventDto(
                    eventId = body.eventId ?: "ev_1",
                    orderId = body.orderId,
                    publicCode = "FCL-7777",
                    title = body.title,
                    profile = "FAMILY",
                    eventDate = body.eventDate
                )
            )
        )

        override suspend fun listEvents(bearer: String, deviceId: String): Response<CloudEventsListResponseDto> =
            Response.success(CloudEventsListResponseDto(emptyList()))

        override suspend fun pushSync(
            bearer: String,
            deviceId: String,
            eventId: String,
            body: SyncPushRequestDto
        ): Response<SyncPushResponseDto> {
            pushCalls++
            if (simulateServerDown) throw IOException("Simulated server outage")
            val results = body.operations.map { op ->
                seqCounter++
                SyncOpResultDto(opId = op.opId, status = "APPLIED", decision = "APPLIED", seq = seqCounter)
            }
            return Response.success(SyncPushResponseDto(eventId = eventId, lastSeq = seqCounter, results = results))
        }

        override suspend fun pullSync(
            bearer: String,
            deviceId: String,
            eventId: String,
            afterSeq: Long,
            limit: Int
        ): Response<SyncPullResponseDto> {
            if (simulateServerDown) throw IOException("Simulated server outage")
            val ops = if (seqCounter > afterSeq) {
                listOf(
                    PulledOpDto(
                        opId = "remote_op_1",
                        deviceId = deviceId,
                        seq = seqCounter,
                        decision = "APPLIED",
                        opType = "GIFT_CREATE",
                        payload = emptyMap()
                    )
                )
            } else {
                emptyList()
            }
            return Response.success(
                SyncPullResponseDto(
                    eventId = eventId,
                    lastSeq = seqCounter,
                    nextCursor = seqCounter,
                    operations = ops
                )
            )
        }
    }
}
