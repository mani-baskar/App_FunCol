package com.example.data

import androidx.room.withTransaction
import com.example.core.format.IndianFormatters
import com.example.data.db.AuditEntryEntity
import com.example.data.db.CashCountEntity
import com.example.data.db.EventEntity
import com.example.data.db.EventMembershipEntity
import com.example.data.db.ExpenseEntity
import com.example.data.db.FunColDatabase
import com.example.data.db.GiftEntity
import com.example.data.db.GiftLineEntity
import com.example.data.db.HandoverEntity
import com.example.data.db.PersonEntity
import com.example.data.db.PlannerContractEntity
import com.example.data.db.PlannerPaymentEntity
import com.example.data.db.PlannerTaskEntity
import com.example.data.db.ReciprocalGiftEntity
import com.example.data.db.TemplateVersionEntity
import com.example.data.db.VendorBillEntity
import com.example.identity.DeviceIdentity
import com.example.identity.EventRole
import com.example.identity.UserProfileType

/**
 * Seeds the exact Section 6 worked examples as clearly-labelled Demo Sample events
 * so both Family and Planner dashboards and test T09 can be explored immediately offline.
 */
object DemoSeeder {
    const val SAMPLE_FAMILY_EVENT_ID = "sample-family-kavya-arjun-001"
    const val SAMPLE_PLANNER_EVENT_ID = "sample-planner-trichy-002"

    suspend fun seedIfMissing(db: FunColDatabase, deviceIdentity: DeviceIdentity) {
        val now = System.currentTimeMillis()

        // 1. Section 6 Family Example:
        // Counter A records ₹1,001 cash, ₹501 confirmed UPI, a pending ₹2,001 transfer and 2 g gold.
        // Confirmed monetary gifts = ₹1,502.
        // After handing ₹800 to the owner, expected drawer cash = ₹201.
        // Counting ₹200 shows ₹1 short.
        // Paying the planner ₹10,000 from family bank makes family net flow = -₹8,498.
        if (db.eventDao().getEvent(SAMPLE_FAMILY_EVENT_ID) == null) {
            db.withTransaction {
                val ev = EventEntity(
                    eventId = SAMPLE_FAMILY_EVENT_ID,
                    humanId = "FC-DEMO-FAM1",
                    name = "Kavya & Arjun Wedding (Demo)",
                    eventType = "Wedding",
                    eventDate = "18 Dec 2026",
                    venue = "Sri Ranganathar Mahal, Trichy",
                    hostNames = "Kavya & Arjun",
                    sidesCsv = "Bride,Groom",
                    sessionsCsv = "Muhurtham,Reception",
                    defaultPaymentMode = "CASH",
                    budgetPaise = 2_500_000L, // ₹25,000 sample budget
                    receiptLanguage = "ta",
                    isSample = true,
                    ownerDeviceId = deviceIdentity.deviceId,
                    ownerKeyFingerprint = deviceIdentity.keyFingerprint,
                    createdByProfile = UserProfileType.FAMILY.name,
                    createdAt = now - 3600_000L,
                    lastTransferAt = now - 600_000L
                )
                db.eventDao().upsertEvent(ev)
                db.membershipDao().upsertMembership(
                    EventMembershipEntity(
                        membershipId = "mem-sample-fam-owner",
                        eventId = SAMPLE_FAMILY_EVENT_ID,
                        deviceId = deviceIdentity.deviceId,
                        displayName = "Demo Family Host",
                        role = EventRole.OWNER.name,
                        stationCode = "A",
                        nextSequence = 4,
                        openingFloatPaise = 0L,
                        membershipVersion = 1,
                        lastAckAt = now,
                        createdAt = now - 3600_000L
                    )
                )

                val g1 = GiftEntity(
                    giftId = "sample-gift-1",
                    eventId = SAMPLE_FAMILY_EVENT_ID,
                    submissionId = "sub-sample-1",
                    operationUuid = "op-sample-1",
                    stationCode = "A",
                    stationSequence = 1,
                    receiptNumber = "A-0001",
                    sessionName = "Muhurtham",
                    side = "Bride",
                    guestName = "ரவி (Ravi)",
                    normalizedGuestName = IndianFormatters.normalizeSearchText("ரவி (Ravi)"),
                    town = "திருச்சி",
                    normalizedTown = IndianFormatters.normalizeSearchText("திருச்சி"),
                    phone = "9842101122",
                    syncStatus = "RECEIVED_BY_OWNER",
                    operatorName = "Demo Admin",
                    operatorDeviceId = deviceIdentity.deviceId,
                    sourceTimeMillis = now - 2400_000L,
                    ownerReceiptTimeMillis = now - 2400_000L
                )
                val g2 = GiftEntity(
                    giftId = "sample-gift-2",
                    eventId = SAMPLE_FAMILY_EVENT_ID,
                    submissionId = "sub-sample-2",
                    operationUuid = "op-sample-2",
                    stationCode = "A",
                    stationSequence = 2,
                    receiptNumber = "A-0002",
                    sessionName = "Muhurtham",
                    side = "Groom",
                    guestName = "Meenakshi Sundaram",
                    normalizedGuestName = IndianFormatters.normalizeSearchText("Meenakshi Sundaram"),
                    town = "Madurai",
                    normalizedTown = IndianFormatters.normalizeSearchText("Madurai"),
                    phone = "9842203344",
                    syncStatus = "RECEIVED_BY_OWNER",
                    operatorName = "Demo Admin",
                    operatorDeviceId = deviceIdentity.deviceId,
                    sourceTimeMillis = now - 1800_000L,
                    ownerReceiptTimeMillis = now - 1800_000L
                )
                val g3 = GiftEntity(
                    giftId = "sample-gift-3",
                    eventId = SAMPLE_FAMILY_EVENT_ID,
                    submissionId = "sub-sample-3",
                    operationUuid = "op-sample-3",
                    stationCode = "A",
                    stationSequence = 3,
                    receiptNumber = "A-0003",
                    sessionName = "Reception",
                    side = "Bride",
                    guestName = "Karthik & Family",
                    normalizedGuestName = IndianFormatters.normalizeSearchText("Karthik & Family"),
                    town = "Thanjavur",
                    normalizedTown = IndianFormatters.normalizeSearchText("Thanjavur"),
                    phone = "9842305566",
                    syncStatus = "RECEIVED_BY_OWNER",
                    operatorName = "Demo Admin",
                    operatorDeviceId = deviceIdentity.deviceId,
                    sourceTimeMillis = now - 1200_000L,
                    ownerReceiptTimeMillis = now - 1200_000L
                )
                db.giftDao().upsertGift(g1)
                db.giftDao().upsertGift(g2)
                db.giftDao().upsertGift(g3)

                db.giftDao().insertGiftLines(
                    listOf(
                        GiftLineEntity("sl-1", g1.giftId, SAMPLE_FAMILY_EVENT_ID, "CASH", 100_100L, "CONFIRMED"),
                        GiftLineEntity("sl-2", g2.giftId, SAMPLE_FAMILY_EVENT_ID, "UPI", 50_100L, "CONFIRMED", referenceNo = "UPI432198"),
                        GiftLineEntity("sl-3", g3.giftId, SAMPLE_FAMILY_EVENT_ID, "BANK", 200_100L, "PENDING", referenceNo = "NEFT-PENDING-09"),
                        GiftLineEntity("sl-4", g3.giftId, SAMPLE_FAMILY_EVENT_ID, "GOLD", 0L, "CONFIRMED", weightMg = 2000L, weightUnit = "g", itemDescription = "Gold coin 2g")
                    )
                )

                db.accountingDao().insertHandover(
                    HandoverEntity(
                        handoverId = "ho-sample-1",
                        eventId = SAMPLE_FAMILY_EVENT_ID,
                        stationCode = "A",
                        direction = "TO_OWNER",
                        amountPaise = 80_000L, // ₹800 handed to owner
                        payerName = "Counter A",
                        receiverName = "Family Host",
                        payerConfirmed = true,
                        receiverConfirmed = true,
                        note = "Mid-morning cash sweep",
                        createdAt = now - 900_000L
                    )
                )

                db.accountingDao().insertCashCount(
                    CashCountEntity(
                        countId = "cc-sample-1",
                        eventId = SAMPLE_FAMILY_EVENT_ID,
                        stationCode = "A",
                        d200 = 1,
                        totalCountedPaise = 20_000L, // ₹200 counted vs ₹201 expected => ₹1 short
                        expectedPaise = 20_100L,
                        variancePaise = -100L,
                        reason = "₹1 coin short in drawer count",
                        operatorName = "Demo Admin",
                        createdAt = now - 300_000L
                    )
                )

                db.accountingDao().upsertExpense(
                    ExpenseEntity(
                        expenseId = "exp-sample-1",
                        eventId = SAMPLE_FAMILY_EVENT_ID,
                        category = "Event Planner",
                        title = "Wedding Planner Advance",
                        vendorName = "Kaveri Celebrations",
                        vendorPhone = "9443102200",
                        bookedPaise = 1_000_000L, // ₹10,000 booked & paid
                        paidPaise = 1_000_000L,
                        paymentMode = "BANK",
                        dueDate = "18 Dec 2026",
                        settlementRef = "SET-KA-10000",
                        notes = "Linked advance paid to event planner",
                        createdAt = now - 1000_000L
                    )
                )

                db.peopleDao().upsertPerson(
                    PersonEntity("p-1", SAMPLE_FAMILY_EVENT_ID, "ரவி (Ravi)", "ரவி (ravi)", "திருச்சி", "திருச்சி", relationship = "Uncle", side = "Bride", phone = "9842101122", roleTag = "GUEST", createdAt = now)
                )
                db.peopleDao().upsertPerson(
                    PersonEntity("p-2", SAMPLE_FAMILY_EVENT_ID, "Meenakshi Sundaram", "meenakshi sundaram", "Madurai", "madurai", relationship = "Family friend", side = "Groom", phone = "9842203344", roleTag = "GUEST", createdAt = now)
                )
                db.peopleDao().upsertPerson(
                    PersonEntity("p-3", SAMPLE_FAMILY_EVENT_ID, "Kaveri Celebrations", "kaveri celebrations", "Trichy", "trichy", phone = "9443102200", roleTag = "VENDOR", createdAt = now)
                )

                db.peopleDao().upsertReciprocalGift(
                    ReciprocalGiftEntity(
                        recordId = "rec-1",
                        personName = "ரவி (Ravi)",
                        normalizedName = "ரவி (ravi)",
                        town = "திருச்சி",
                        normalizedTown = "திருச்சி",
                        phone = "9842101122",
                        direction = "GIVEN",
                        occasionName = "Ravi Daughter Ear Piercing",
                        eventDate = "14 Feb 2025",
                        amountPaise = 100_100L,
                        reminderDate = "Feb 2027",
                        notes = "Private family reciprocal note",
                        createdAt = now
                    )
                )

                seedTemplates(db, ev)
                db.printAndSyncDao().insertAudit(
                    AuditEntryEntity("aud-s1", SAMPLE_FAMILY_EVENT_ID, "System", "SAMPLE_LOADED", "Loaded Section 6 Family worked example (Demo only)", now)
                )
            }
        }

        // 2. Section 6 Planner Example:
        // ₹60,000 contract + ₹5,000 approved extras, ₹10,000 advance => ₹55,000 client due.
        // ₹12,000 catering bill with ₹7,000 paid => ₹5,000 vendor payable.
        // Planner cash flow = ₹10,000 - ₹7,000 = ₹3,000.
        if (db.eventDao().getEvent(SAMPLE_PLANNER_EVENT_ID) == null) {
            db.withTransaction {
                val ev = EventEntity(
                    eventId = SAMPLE_PLANNER_EVENT_ID,
                    humanId = "FC-DEMO-PLN2",
                    name = "Kavya Wedding Contract (Planner Demo)",
                    eventType = "Wedding",
                    eventDate = "18 Dec 2026",
                    venue = "Sri Ranganathar Mahal, Trichy",
                    hostNames = "Kavya & Arjun",
                    clientName = "Subramanian Family",
                    budgetPaise = 6_000_000L,
                    receiptLanguage = "en",
                    isSample = true,
                    ownerDeviceId = deviceIdentity.deviceId,
                    ownerKeyFingerprint = deviceIdentity.keyFingerprint,
                    createdByProfile = UserProfileType.MANAGER.name,
                    createdAt = now - 3500_000L
                )
                db.eventDao().upsertEvent(ev)
                db.membershipDao().upsertMembership(
                    EventMembershipEntity(
                        membershipId = "mem-sample-pln-owner",
                        eventId = SAMPLE_PLANNER_EVENT_ID,
                        deviceId = deviceIdentity.deviceId,
                        displayName = "Kaveri Celebrations (Demo)",
                        role = EventRole.OWNER.name,
                        stationCode = "A",
                        nextSequence = 1,
                        membershipVersion = 1,
                        lastAckAt = now,
                        createdAt = now - 3500_000L
                    )
                )
                db.accountingDao().upsertPlannerContract(
                    PlannerContractEntity(
                        contractId = "pc-sample-1",
                        eventId = SAMPLE_PLANNER_EVENT_ID,
                        clientName = "Subramanian Family",
                        clientPhone = "9842199001",
                        agreedFeePaise = 6_000_000L, // ₹60,000
                        approvedExtrasPaise = 500_000L, // ₹5,000 approved extras
                        discountsPaise = 0L,
                        notes = "Full wedding decor, sound, and catering coordination"
                    )
                )
                db.accountingDao().upsertVendorBill(
                    VendorBillEntity(
                        billId = "vb-sample-1",
                        eventId = SAMPLE_PLANNER_EVENT_ID,
                        vendorName = "Annapoorna Catering",
                        vendorPhone = "9443299887",
                        category = "Catering",
                        approvedBillPaise = 1_200_000L, // ₹12,000
                        creditNotesPaise = 0L,
                        dueDate = "19 Dec 2026",
                        note = "Muhurtham breakfast & banana leaf lunch",
                        createdAt = now - 2000_000L
                    )
                )
                db.accountingDao().upsertPlannerPayment(
                    PlannerPaymentEntity(
                        paymentId = "pp-sample-1",
                        eventId = SAMPLE_PLANNER_EVENT_ID,
                        direction = "CLIENT_RECEIPT",
                        counterpartyName = "Subramanian Family",
                        counterpartyPhone = "9842199001",
                        amountPaise = 1_000_000L, // ₹10,000 advance
                        mode = "BANK",
                        status = "CONFIRMED",
                        settlementRef = "SET-KA-10000",
                        isMatchedWithFamily = true,
                        note = "Linked advance confirmed by both family & planner",
                        createdAt = now - 1500_000L
                    )
                )
                db.accountingDao().upsertPlannerPayment(
                    PlannerPaymentEntity(
                        paymentId = "pp-sample-2",
                        eventId = SAMPLE_PLANNER_EVENT_ID,
                        direction = "VENDOR_PAYMENT",
                        vendorBillId = "vb-sample-1",
                        counterpartyName = "Annapoorna Catering",
                        counterpartyPhone = "9443299887",
                        amountPaise = 700_000L, // ₹7,000 paid towards ₹12,000 bill
                        mode = "UPI",
                        status = "CONFIRMED",
                        settlementRef = "VND-CAT-7000",
                        note = "Part payment before setup",
                        createdAt = now - 1200_000L
                    )
                )
                db.accountingDao().upsertPlannerTask(
                    PlannerTaskEntity("pt-1", SAMPLE_PLANNER_EVENT_ID, "Confirm stage floral delivery", "Muthu", "05:30 AM", false, now)
                )
                db.accountingDao().upsertPlannerTask(
                    PlannerTaskEntity("pt-2", SAMPLE_PLANNER_EVENT_ID, "Verify 58mm paper rolls at entrance desk", "Priya", "06:15 AM", true, now)
                )
                seedTemplates(db, ev)
            }
        }
    }

    private suspend fun seedTemplates(db: FunColDatabase, event: EventEntity) {
        val now = System.currentTimeMillis()
        listOf(
            TemplateVersionEntity("${event.eventId}_SERIAL_ONLY", event.eventId, "SERIAL_ONLY", "Serial only", event.hostNames, event.eventDate, showAmount = false, updatedAt = now),
            TemplateVersionEntity("${event.eventId}_KEEPSAKE", event.eventId, "KEEPSAKE", "Keepsake", event.hostNames, event.eventDate, showAmount = false, updatedAt = now),
            TemplateVersionEntity("${event.eventId}_ACKNOWLEDGEMENT", event.eventId, "ACKNOWLEDGEMENT", "Acknowledgement", event.hostNames, event.eventDate, showAmount = false, showQr = true, updatedAt = now)
        ).forEach { db.printAndSyncDao().upsertTemplate(it) }
    }
}
