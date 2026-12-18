package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.CreateEventRequest
import com.example.data.FunColRepository
import com.example.data.NewGiftLineInput
import com.example.data.db.FunColDatabase
import com.example.data.db.GiftEntity
import com.example.data.db.GiftLineEntity
import com.example.identity.DeviceIdentity
import com.example.identity.DeviceIdentityProvider
import com.example.identity.EventRole
import com.example.identity.UserProfileType
import com.example.recovery.EncryptedArchiveManager
import kotlinx.coroutines.test.runTest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FunColRepositoryRobolectricTest {

    private lateinit var db: FunColDatabase
    private lateinit var ownerIdentity: DeviceIdentity
    private lateinit var repo: FunColRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, FunColDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        ownerIdentity = DeviceIdentity("DEV-OWNER1", "secret-owner-hex-001", "AA:BB:CC:DD:EE:FF")
        repo = FunColRepository(db, ownerIdentity)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `T03 draft entitlement reuse and atomic single event creation`() = runTest {
        val d1 = repo.acquireOrReuseDraftEntitlement(UserProfileType.FAMILY)
        val d2 = repo.acquireOrReuseDraftEntitlement(UserProfileType.FAMILY)
        assertEquals("Repeated OK taps must reuse single draft", d1.draftId, d2.draftId)

        val created = repo.createEventFromDraft(
            CreateEventRequest(
                draftId = d1.draftId,
                name = "Trichy Wedding",
                eventType = "Wedding",
                eventDate = "18 Dec 2026",
                venue = "Mahal",
                hostNames = "Host",
                sidesCsv = "Bride,Groom",
                sessionsCsv = "Morning",
                defaultPaymentMode = "CASH",
                clientName = "",
                budgetPaise = 1_000_000L,
                receiptLanguage = "ta",
                profileType = UserProfileType.FAMILY,
                ownerDisplayName = "Owner"
            )
        ).getOrThrow()

        // Second create with same consumed draft must fail
        val secondAttempt = repo.createEventFromDraft(
            CreateEventRequest(
                draftId = d1.draftId,
                name = "Duplicate",
                eventType = "Wedding",
                eventDate = "18 Dec 2026",
                venue = "",
                hostNames = "",
                sidesCsv = "Bride",
                sessionsCsv = "Morning",
                defaultPaymentMode = "CASH",
                clientName = "",
                budgetPaise = 0L,
                receiptLanguage = "en",
                profileType = UserProfileType.FAMILY,
                ownerDisplayName = "Owner"
            )
        )
        assertTrue(secondAttempt.isFailure)
        assertEquals(1, db.eventDao().getAllEventsOnce().size)
        assertEquals("A", db.membershipDao().getMembership(created.eventId, ownerIdentity.deviceId)?.stationCode)
    }

    @Test
    fun `T06 T07 T08 T14 permissions deduplicated 100 gift sync revoked quarantine and encrypted restore`() = runTest {
        val draft = repo.acquireOrReuseDraftEntitlement(UserProfileType.FAMILY)
        val event = repo.createEventFromDraft(
            CreateEventRequest(
                draftId = draft.draftId,
                name = "Sync Test Function",
                eventType = "Wedding",
                eventDate = "18 Dec 2026",
                venue = "Trichy",
                hostNames = "Kavya & Arjun",
                sidesCsv = "Bride,Groom",
                sessionsCsv = "Morning",
                defaultPaymentMode = "CASH",
                clientName = "",
                budgetPaise = 500_000L,
                receiptLanguage = "ta",
                profileType = UserProfileType.FAMILY,
                ownerDisplayName = "Owner"
            )
        ).getOrThrow()

        // Pair Counter B and Counter C
        val invB = repo.createLocalInvitation(event.eventId, EventRole.COUNTER_JOINER, "B", "192.168.1.2:4000").getOrThrow()
        repo.approveJoinRequest(invB.inviteId, "DEV-HELPER-B", "Helper B", "Owner").getOrThrow()

        val invC = repo.createLocalInvitation(event.eventId, EventRole.COUNTER_JOINER, "C", "192.168.1.2:4000").getOrThrow()
        repo.approveJoinRequest(invC.inviteId, "DEV-HELPER-C", "Helper C", "Owner").getOrThrow()

        // T06: Helper B repository instance cannot close event or create invites
        val helperRepo = FunColRepository(db, DeviceIdentity("DEV-HELPER-B", "sec-b", "11:22"))
        assertTrue(helperRepo.closeEvent(event.eventId, "Helper B").isFailure)
        assertTrue(helperRepo.createLocalInvitation(event.eventId, EventRole.VIEWER, "", "127.0.0.1:1").isFailure)

        // T07: 50 gifts from Counter B + 50 gifts from Counter C, resent TWICE => exactly 100 gifts!
        fun buildOpsBatch(station: String, deviceId: String, count: Int): JSONArray {
            val arr = JSONArray()
            for (i in 1..count) {
                val giftId = "gift-$station-$i"
                val opUuid = "op-$station-$i"
                val g = GiftEntity(
                    giftId = giftId,
                    eventId = event.eventId,
                    submissionId = "sub-$station-$i",
                    operationUuid = opUuid,
                    stationCode = station,
                    stationSequence = i,
                    receiptNumber = "$station-${i.toString().padStart(4, '0')}",
                    guestName = "Guest $station $i",
                    normalizedGuestName = "guest $station $i",
                    town = "Trichy",
                    normalizedTown = "trichy",
                    operatorName = "Staff $station",
                    operatorDeviceId = deviceId,
                    sourceTimeMillis = 1000L + i
                )
                val line = GiftLineEntity(
                    lineId = "line-$station-$i",
                    giftId = giftId,
                    eventId = event.eventId,
                    lineType = "CASH",
                    amountPaise = 10_100L, // ₹101
                    paymentStatus = "CONFIRMED"
                )
                val payload = repo.serializeGiftPayload(g, listOf(line))
                arr.put(JSONObject().apply {
                    put("operationUuid", opUuid)
                    put("membershipVersion", 1)
                    put("stationCode", station)
                    put("stationSequence", i)
                    put("recordId", giftId)
                    put("opType", "GIFT_CREATE")
                    put("payloadJson", payload)
                    put("payloadHash", DeviceIdentityProvider.sha256Hex(payload))
                })
            }
            return arr
        }

        val opsB = buildOpsBatch("B", "DEV-HELPER-B", 50)
        val opsC = buildOpsBatch("C", "DEV-HELPER-C", 50)

        // First send
        val resB1 = repo.ingestIncomingOperations(event.eventId, "DEV-HELPER-B", opsB).getOrThrow()
        val resC1 = repo.ingestIncomingOperations(event.eventId, "DEV-HELPER-C", opsC).getOrThrow()
        assertEquals(50, resB1.first.size)
        assertEquals(50, resC1.first.size)

        // Resend all operations a SECOND time -> must not duplicate!
        repo.ingestIncomingOperations(event.eventId, "DEV-HELPER-B", opsB).getOrThrow()
        repo.ingestIncomingOperations(event.eventId, "DEV-HELPER-C", opsC).getOrThrow()
        assertEquals(100, db.giftDao().getGiftsOnce(event.eventId).size)

        // T08: Revoke Helper B, then ingest a late offline entry #51 -> must be QUARANTINED!
        repo.revokeMember(event.eventId, "DEV-HELPER-B", "Owner").getOrThrow()
        val lateGift = GiftEntity(
            giftId = "gift-B-51", eventId = event.eventId, submissionId = "sub-B-51", operationUuid = "op-B-51",
            stationCode = "B", stationSequence = 51, receiptNumber = "B-0051",
            guestName = "Late Guest", normalizedGuestName = "late guest",
            operatorName = "Staff B", operatorDeviceId = "DEV-HELPER-B", sourceTimeMillis = 9999L
        )
        val latePayload = repo.serializeGiftPayload(lateGift, listOf(GiftLineEntity("line-B-51", "gift-B-51", event.eventId, "CASH", 50_100L)))
        val lateArr = JSONArray().put(JSONObject().apply {
            put("operationUuid", "op-B-51")
            put("membershipVersion", 1)
            put("stationCode", "B")
            put("stationSequence", 51)
            put("recordId", "gift-B-51")
            put("opType", "GIFT_CREATE")
            put("payloadJson", latePayload)
            put("payloadHash", DeviceIdentityProvider.sha256Hex(latePayload))
        })
        val lateRes = repo.ingestIncomingOperations(event.eventId, "DEV-HELPER-B", lateArr).getOrThrow()
        assertEquals(0, lateRes.first.size)
        assertEquals(1, lateRes.second.size)
        assertEquals("NEEDS_REVIEW", db.giftDao().getGift("gift-B-51")?.syncStatus)

        // T14 & TC-42: Encrypted backup, plain-language wrong passphrase rejection, and non-duplicating restore
        val archiveMgr = EncryptedArchiveManager(repo)
        val backupBytes = archiveMgr.createEncryptedEventBackup(event.eventId, "TrichySecret2026").getOrThrow()
        val wrongResult = archiveMgr.verifyAndPreviewBackup(backupBytes, "WrongPassword")
        assertTrue(wrongResult.isFailure)
        val wrongMsg = wrongResult.exceptionOrNull()?.message.orEmpty()
        assertTrue("Expected plain-language error, got: $wrongMsg", wrongMsg.contains("Incorrect recovery passphrase"))
        assertTrue("Should not leak raw AEAD exception: $wrongMsg", !wrongMsg.contains("AEADBadTagException"))

        val preview = archiveMgr.verifyAndPreviewBackup(backupBytes, "TrichySecret2026").getOrThrow()
        assertEquals(101, preview.giftCount)
        archiveMgr.applyVerifiedRestore(preview, "Owner").getOrThrow()
        // Restoring into existing DB must NOT double counts!
        assertEquals(101, db.giftDao().getGiftsOnce(event.eventId).size)

        // TC-27: Helper package import reports newly imported count on first import and "already existed" on duplicate re-import
        val invD = repo.createLocalInvitation(event.eventId, EventRole.COUNTER_JOINER, "D", "192.168.1.2:4000").getOrThrow()
        val memD = repo.approveJoinRequest(invD.inviteId, "DEV-HELPER-D", "Helper D", "Owner").getOrThrow()
        val helperDb = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            FunColDatabase::class.java
        ).allowMainThreadQueries().build()
        try {
            val helperDRepo = FunColRepository(helperDb, DeviceIdentity("DEV-HELPER-D", "sec-d", "33:44"))
            helperDRepo.persistJoinedEventGrant(event, memD)
            helperDRepo.recordGift(
                event.eventId, "sub-d-1", "Helper Guest", false, "Trichy", "", "Morning", "Bride", "", "",
                listOf(NewGiftLineInput("CASH", 50_100L, "CONFIRMED")), "Helper D", enqueuePrint = false
            ).getOrThrow()
            val helperDArchiveMgr = EncryptedArchiveManager(helperDRepo)
            val pkgBytes = helperDArchiveMgr.exportHelperPendingPackage(event.eventId, "helper2026").getOrThrow()

            val firstImportMsg = archiveMgr.importHelperPendingPackage(pkgBytes, "helper2026").getOrThrow()
            assertTrue("Expected 1 new entry on first import, got: $firstImportMsg", firstImportMsg.contains("Imported 1 new entries"))
            val secondImportMsg = archiveMgr.importHelperPendingPackage(pkgBytes, "helper2026").getOrThrow()
            assertTrue("Expected 0 new entries & already existed on second import, got: $secondImportMsg", secondImportMsg.contains("Imported 0 new entries") && secondImportMsg.contains("1 already existed"))
        } finally {
            helperDb.close()
        }
    }

    @Test
    fun `T15 idempotent submission and reversal replacement preserve audit trail`() = runTest {
        val draft = repo.acquireOrReuseDraftEntitlement(UserProfileType.FAMILY)
        val event = repo.createEventFromDraft(
            CreateEventRequest(
                draft.draftId, "Audit Test", "Wedding", "18 Dec 2026", "", "Host",
                "Bride", "Morning", "CASH", "", 0L, "en", UserProfileType.FAMILY, "Owner"
            )
        ).getOrThrow()

        val subId = UUID.randomUUID().toString()
        val g1 = repo.recordGift(
            event.eventId, subId, "Senthil", false, "Trichy", "9842100001", "Morning", "Bride", "", "",
            listOf(NewGiftLineInput("CASH", 100_100L, "CONFIRMED")), "Owner", enqueuePrint = false
        ).getOrThrow()
        // Repeat tap with same submissionId returns same gift, no duplicate
        val g1Again = repo.recordGift(
            event.eventId, subId, "Senthil", false, "Trichy", "9842100001", "Morning", "Bride", "", "",
            listOf(NewGiftLineInput("CASH", 100_100L, "CONFIRMED")), "Owner", enqueuePrint = false
        ).getOrThrow()
        assertEquals(g1.giftId, g1Again.giftId)
        assertEquals(1, db.giftDao().getGiftsOnce(event.eventId).size)

        // Reverse and replace
        val g2 = repo.reverseAndReplaceGift(
            event.eventId, g1.giftId, "Wrong amount typed", "Senthil", "Trichy", "9842100001",
            listOf(NewGiftLineInput("CASH", 200_100L, "CONFIRMED")), "Owner", enqueueReprint = false
        ).getOrThrow()
        assertTrue(db.giftDao().getGift(g1.giftId)!!.isReversed)
        assertEquals(g1.giftId, g2.reversesGiftId)
        assertEquals("A-0002", g2.receiptNumber)
    }
}
