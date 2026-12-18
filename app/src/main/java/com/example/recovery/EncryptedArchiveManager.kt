package com.example.recovery

import android.util.Base64
import androidx.room.withTransaction
import com.example.data.FunColRepository
import com.example.data.db.AuditEntryEntity
import com.example.data.db.CashCountEntity
import com.example.data.db.EventEntity
import com.example.data.db.EventMembershipEntity
import com.example.data.db.ExpenseEntity
import com.example.data.db.GiftEntity
import com.example.data.db.GiftLineEntity
import com.example.data.db.HandoverEntity
import com.example.data.db.PersonEntity
import com.example.data.db.PlannerContractEntity
import com.example.data.db.PlannerPaymentEntity
import com.example.data.db.PlannerTaskEntity
import com.example.data.db.TemplateVersionEntity
import com.example.data.db.VendorBillEntity
import com.example.domain.PermissionGuard
import com.example.identity.EventRole
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

data class RestorePreview(
    val schemaVersion: Int,
    val eventName: String,
    val humanEventId: String,
    val giftCount: Int,
    val expenseCount: Int,
    val createdAt: Long,
    val isPartial: Boolean,
    val rawPayload: JSONObject
)

/**
 * Authenticated encrypted backup & restore (AES-256-GCM + PBKDF2WithHmacSHA256).
 * Excludes passwords, active sessions, OAuth tokens, private device keys, and unused invitations (spec §8.1).
 */
class EncryptedArchiveManager(private val repository: FunColRepository) {
    companion object {
        private const val SCHEMA_VERSION = 1
        private const val PBKDF2_ITERATIONS = 100_000
        private const val KEY_LENGTH_BITS = 256
    }

    private val random = SecureRandom()

    suspend fun createEncryptedEventBackup(
        eventId: String,
        passphrase: String
    ): Result<ByteArray> = runCatching {
        if (passphrase.length < 6) {
            throw IllegalArgumentException("Recovery passphrase must be at least 6 characters.")
        }
        val db = repository.db
        val membership = db.membershipDao().getMembership(eventId, repository.deviceIdentity.deviceId)
        PermissionGuard.requireOwner(membership, "create an encrypted backup")

        val event = db.eventDao().getEvent(eventId) ?: throw IllegalStateException("Event not found.")
        val gifts = db.giftDao().getGiftsOnce(eventId)
        val lines = db.giftDao().getGiftLinesOnce(eventId)
        val people = db.peopleDao().getPeopleOnce(eventId)
        val expenses = db.accountingDao().getExpensesOnce(eventId)
        val handovers = db.accountingDao().getHandoversOnce(eventId)
        val cashCounts = db.accountingDao().getCashCountsOnce(eventId)
        val contract = db.accountingDao().getPlannerContractOnce(eventId)
        val bills = db.accountingDao().getVendorBillsOnce(eventId)
        val payments = db.accountingDao().getPlannerPaymentsOnce(eventId)
        val tasks = db.accountingDao().getPlannerTasksOnce(eventId)
        val templates = db.printAndSyncDao().getTemplatesOnce(eventId)
        val audits = db.printAndSyncDao().getAuditEntriesOnce(eventId)
        val isPartial = gifts.any { it.syncStatus == "WAITING_TO_SEND" || it.syncStatus == "NEEDS_REVIEW" }

        val manifest = JSONObject().apply {
            put("schemaVersion", SCHEMA_VERSION)
            put("archiveType", "FUNCOL_EVENT_BACKUP")
            put("createdAt", System.currentTimeMillis())
            put("isPartial", isPartial)
            put("event", JSONObject().apply {
                put("eventId", event.eventId)
                put("humanId", event.humanId)
                put("name", event.name)
                put("eventType", event.eventType)
                put("eventDate", event.eventDate)
                put("venue", event.venue)
                put("hostNames", event.hostNames)
                put("sidesCsv", event.sidesCsv)
                put("sessionsCsv", event.sessionsCsv)
                put("defaultPaymentMode", event.defaultPaymentMode)
                put("clientName", event.clientName)
                put("budgetPaise", event.budgetPaise)
                put("receiptLanguage", event.receiptLanguage)
                put("isClosed", event.isClosed)
                put("reportVersion", event.reportVersion)
                put("createdByProfile", event.createdByProfile)
            })
            put("gifts", JSONArray().apply {
                gifts.forEach { g ->
                    put(JSONObject().apply {
                        put("giftId", g.giftId)
                        put("submissionId", g.submissionId)
                        put("operationUuid", g.operationUuid)
                        put("stationCode", g.stationCode)
                        put("stationSequence", g.stationSequence)
                        put("receiptNumber", g.receiptNumber)
                        put("sessionName", g.sessionName)
                        put("side", g.side)
                        put("guestName", g.guestName)
                        put("town", g.town)
                        put("phone", g.phone)
                        put("isAnonymous", g.isAnonymous)
                        put("intermediary", g.intermediary)
                        put("occasionNote", g.occasionNote)
                        put("syncStatus", g.syncStatus)
                        put("isReversed", g.isReversed)
                        put("reversesGiftId", g.reversesGiftId ?: "")
                        put("reversedByGiftId", g.reversedByGiftId ?: "")
                        put("correctionReason", g.correctionReason ?: "")
                        put("operatorName", g.operatorName)
                        put("sourceTimeMillis", g.sourceTimeMillis)
                        put("ownerReceiptTimeMillis", g.ownerReceiptTimeMillis)
                    })
                }
            })
            put("giftLines", JSONArray().apply {
                lines.forEach { l ->
                    put(JSONObject().apply {
                        put("lineId", l.lineId)
                        put("giftId", l.giftId)
                        put("lineType", l.lineType)
                        put("amountPaise", l.amountPaise)
                        put("paymentStatus", l.paymentStatus)
                        put("weightMg", l.weightMg)
                        put("weightUnit", l.weightUnit)
                        put("itemDescription", l.itemDescription)
                        put("quantity", l.quantity)
                        put("estimatedValuePaise", l.estimatedValuePaise)
                        put("referenceNo", l.referenceNo)
                    })
                }
            })
            put("people", JSONArray().apply {
                people.forEach { p ->
                    put(JSONObject().apply {
                        put("personId", p.personId)
                        put("name", p.name)
                        put("town", p.town)
                        put("relationship", p.relationship)
                        put("household", p.household)
                        put("side", p.side)
                        put("phone", p.phone)
                        put("roleTag", p.roleTag)
                        put("notes", p.notes)
                    })
                }
            })
            put("expenses", JSONArray().apply {
                expenses.forEach { e ->
                    put(JSONObject().apply {
                        put("expenseId", e.expenseId)
                        put("category", e.category)
                        put("title", e.title)
                        put("vendorName", e.vendorName)
                        put("vendorPhone", e.vendorPhone)
                        put("bookedPaise", e.bookedPaise)
                        put("paidPaise", e.paidPaise)
                        put("paymentMode", e.paymentMode)
                        put("dueDate", e.dueDate)
                        put("settlementRef", e.settlementRef)
                        put("notes", e.notes)
                        put("createdAt", e.createdAt)
                    })
                }
            })
            put("handovers", JSONArray().apply {
                handovers.forEach { h ->
                    put(JSONObject().apply {
                        put("handoverId", h.handoverId)
                        put("stationCode", h.stationCode)
                        put("direction", h.direction)
                        put("amountPaise", h.amountPaise)
                        put("payerName", h.payerName)
                        put("receiverName", h.receiverName)
                        put("payerConfirmed", h.payerConfirmed)
                        put("receiverConfirmed", h.receiverConfirmed)
                        put("note", h.note)
                        put("createdAt", h.createdAt)
                    })
                }
            })
            put("cashCounts", JSONArray().apply {
                cashCounts.forEach { c ->
                    put(JSONObject().apply {
                        put("countId", c.countId)
                        put("stationCode", c.stationCode)
                        put("d500", c.d500); put("d200", c.d200); put("d100", c.d100)
                        put("d50", c.d50); put("d20", c.d20); put("d10", c.d10)
                        put("coinsPaise", c.coinsPaise); put("customPaise", c.customPaise)
                        put("totalCountedPaise", c.totalCountedPaise)
                        put("expectedPaise", c.expectedPaise)
                        put("variancePaise", c.variancePaise)
                        put("reason", c.reason)
                        put("operatorName", c.operatorName)
                        put("createdAt", c.createdAt)
                    })
                }
            })
            if (contract != null) {
                put("contract", JSONObject().apply {
                    put("contractId", contract.contractId)
                    put("clientName", contract.clientName)
                    put("clientPhone", contract.clientPhone)
                    put("agreedFeePaise", contract.agreedFeePaise)
                    put("approvedExtrasPaise", contract.approvedExtrasPaise)
                    put("discountsPaise", contract.discountsPaise)
                    put("notes", contract.notes)
                })
            }
            put("vendorBills", JSONArray().apply {
                bills.forEach { b ->
                    put(JSONObject().apply {
                        put("billId", b.billId)
                        put("vendorName", b.vendorName)
                        put("vendorPhone", b.vendorPhone)
                        put("category", b.category)
                        put("approvedBillPaise", b.approvedBillPaise)
                        put("creditNotesPaise", b.creditNotesPaise)
                        put("dueDate", b.dueDate)
                        put("note", b.note)
                        put("createdAt", b.createdAt)
                    })
                }
            })
            put("plannerPayments", JSONArray().apply {
                payments.forEach { p ->
                    put(JSONObject().apply {
                        put("paymentId", p.paymentId)
                        put("direction", p.direction)
                        put("vendorBillId", p.vendorBillId ?: "")
                        put("counterpartyName", p.counterpartyName)
                        put("counterpartyPhone", p.counterpartyPhone)
                        put("amountPaise", p.amountPaise)
                        put("mode", p.mode)
                        put("status", p.status)
                        put("settlementRef", p.settlementRef)
                        put("isMatchedWithFamily", p.isMatchedWithFamily)
                        put("note", p.note)
                        put("createdAt", p.createdAt)
                    })
                }
            })
            put("plannerTasks", JSONArray().apply {
                tasks.forEach { t ->
                    put(JSONObject().apply {
                        put("taskId", t.taskId)
                        put("title", t.title)
                        put("assignee", t.assignee)
                        put("dueTimeLabel", t.dueTimeLabel)
                        put("isDone", t.isDone)
                        put("createdAt", t.createdAt)
                    })
                }
            })
            put("templates", JSONArray().apply {
                templates.forEach { t ->
                    put(JSONObject().apply {
                        put("templateId", t.templateId)
                        put("templateType", t.templateType)
                        put("title", t.title)
                        put("coupleNames", t.coupleNames)
                        put("dateLine", t.dateLine)
                        put("wishTamil", t.wishTamil)
                        put("wishEnglish", t.wishEnglish)
                        put("showAmount", t.showAmount)
                        put("showQr", t.showQr)
                        put("ditherMode", t.ditherMode)
                        put("versionNumber", t.versionNumber)
                    })
                }
            })
            put("audits", JSONArray().apply {
                audits.forEach { a ->
                    put(JSONObject().apply {
                        put("auditId", a.auditId)
                        put("actorName", a.actorName)
                        put("action", a.action)
                        put("summary", a.summary)
                        put("createdAt", a.createdAt)
                    })
                }
            })
        }

        val encryptedBytes = encryptString(manifest.toString(), passphrase)
        val now = System.currentTimeMillis()
        db.eventDao().updateEvent(event.copy(lastBackupAt = now))
        repository.updateSettings {
            it.copy(
                lastBackupAt = now,
                lastBackupSummary = "Local encrypted archive (${if (isPartial) "Partial" else "Verified"})"
            )
        }
        encryptedBytes
    }

    /**
     * Stages and authenticates an encrypted archive without modifying live data (spec §8.5, T14).
     */
    fun verifyAndPreviewBackup(archiveBytes: ByteArray, passphrase: String): Result<RestorePreview> = runCatching {
        val plain = decryptToString(archiveBytes, passphrase)
        val root = JSONObject(plain)
        val schema = root.optInt("schemaVersion", -1)
        if (schema != SCHEMA_VERSION || root.optString("archiveType") != "FUNCOL_EVENT_BACKUP") {
            throw IllegalArgumentException("Unsupported or incompatible FunCol archive format.")
        }
        val ev = root.getJSONObject("event")
        RestorePreview(
            schemaVersion = schema,
            eventName = ev.getString("name"),
            humanEventId = ev.getString("humanId"),
            giftCount = root.getJSONArray("gifts").length(),
            expenseCount = root.getJSONArray("expenses").length(),
            createdAt = root.optLong("createdAt", 0L),
            isPartial = root.optBoolean("isPartial", false),
            rawPayload = root
        )
    }

    /**
     * Atomically replaces the restored event in Room (never adds restored amounts onto existing rows!).
     * Rotates ownership to this device so helpers must re-pair (spec §8.5).
     */
    suspend fun applyVerifiedRestore(preview: RestorePreview, actorName: String): Result<EventEntity> = runCatching {
        val root = preview.rawPayload
        val evObj = root.getJSONObject("event")
        val eventId = evObj.getString("eventId")
        val now = System.currentTimeMillis()

        repository.db.withTransaction {
            // Delete prior copy of this eventId cleanly before inserting so amounts are never doubled (T14)
            repository.db.eventDao().deleteEvent(eventId)

            val restoredEvent = EventEntity(
                eventId = eventId,
                humanId = evObj.getString("humanId"),
                name = evObj.getString("name"),
                eventType = evObj.optString("eventType", "Wedding"),
                eventDate = evObj.optString("eventDate", ""),
                venue = evObj.optString("venue", ""),
                hostNames = evObj.optString("hostNames", ""),
                sidesCsv = evObj.optString("sidesCsv", "Bride,Groom"),
                sessionsCsv = evObj.optString("sessionsCsv", "Morning,Reception"),
                defaultPaymentMode = evObj.optString("defaultPaymentMode", "CASH"),
                clientName = evObj.optString("clientName", ""),
                budgetPaise = evObj.optLong("budgetPaise", 0L),
                receiptLanguage = evObj.optString("receiptLanguage", "en"),
                isSample = false,
                isClosed = evObj.optBoolean("isClosed", false),
                reportVersion = evObj.optInt("reportVersion", 1),
                ownerDeviceId = repository.deviceIdentity.deviceId,
                ownerKeyFingerprint = repository.deviceIdentity.keyFingerprint,
                createdByProfile = evObj.optString("createdByProfile", "FAMILY"),
                createdAt = now,
                lastBackupAt = preview.createdAt
            )
            repository.db.eventDao().insertEvent(restoredEvent)

            // Re-establish ownership epoch on this device
            val giftsArr = root.getJSONArray("gifts")
            var maxStationASeq = 0
            for (i in 0 until giftsArr.length()) {
                val g = giftsArr.getJSONObject(i)
                if (g.optString("stationCode") == "A") {
                    maxStationASeq = maxOf(maxStationASeq, g.optInt("stationSequence", 0))
                }
            }
            repository.db.membershipDao().upsertMembership(
                EventMembershipEntity(
                    membershipId = UUID.randomUUID().toString(),
                    eventId = eventId,
                    deviceId = repository.deviceIdentity.deviceId,
                    displayName = actorName,
                    role = EventRole.OWNER.name,
                    stationCode = "A",
                    nextSequence = maxStationASeq + 1,
                    membershipVersion = 2,
                    lastAckAt = now,
                    createdAt = now
                )
            )

            for (i in 0 until giftsArr.length()) {
                val g = giftsArr.getJSONObject(i)
                repository.db.giftDao().insertGift(
                    GiftEntity(
                        giftId = g.getString("giftId"),
                        eventId = eventId,
                        submissionId = g.getString("submissionId"),
                        operationUuid = g.getString("operationUuid"),
                        stationCode = g.getString("stationCode"),
                        stationSequence = g.getInt("stationSequence"),
                        receiptNumber = g.getString("receiptNumber"),
                        sessionName = g.optString("sessionName", "Morning"),
                        side = g.optString("side", ""),
                        guestName = g.getString("guestName"),
                        normalizedGuestName = g.getString("guestName").lowercase(),
                        town = g.optString("town", ""),
                        normalizedTown = g.optString("town", "").lowercase(),
                        phone = g.optString("phone", ""),
                        isAnonymous = g.optBoolean("isAnonymous", false),
                        intermediary = g.optString("intermediary", ""),
                        occasionNote = g.optString("occasionNote", ""),
                        syncStatus = g.optString("syncStatus", "RECEIVED_BY_OWNER"),
                        isReversed = g.optBoolean("isReversed", false),
                        reversesGiftId = g.optString("reversesGiftId").ifBlank { null },
                        reversedByGiftId = g.optString("reversedByGiftId").ifBlank { null },
                        correctionReason = g.optString("correctionReason").ifBlank { null },
                        operatorName = g.optString("operatorName", actorName),
                        operatorDeviceId = repository.deviceIdentity.deviceId,
                        sourceTimeMillis = g.optLong("sourceTimeMillis", now),
                        ownerReceiptTimeMillis = g.optLong("ownerReceiptTimeMillis", now)
                    )
                )
            }
            val linesArr = root.getJSONArray("giftLines")
            val lineList = mutableListOf<GiftLineEntity>()
            for (i in 0 until linesArr.length()) {
                val l = linesArr.getJSONObject(i)
                lineList.add(
                    GiftLineEntity(
                        lineId = l.getString("lineId"),
                        giftId = l.getString("giftId"),
                        eventId = eventId,
                        lineType = l.getString("lineType"),
                        amountPaise = l.optLong("amountPaise", 0L),
                        paymentStatus = l.optString("paymentStatus", "CONFIRMED"),
                        weightMg = l.optLong("weightMg", 0L),
                        weightUnit = l.optString("weightUnit", "g"),
                        itemDescription = l.optString("itemDescription", ""),
                        quantity = l.optInt("quantity", 1),
                        estimatedValuePaise = l.optLong("estimatedValuePaise", 0L),
                        referenceNo = l.optString("referenceNo", "")
                    )
                )
            }
            repository.db.giftDao().insertGiftLines(lineList)

            val peopleArr = root.optJSONArray("people") ?: JSONArray()
            for (i in 0 until peopleArr.length()) {
                val p = peopleArr.getJSONObject(i)
                repository.db.peopleDao().upsertPerson(
                    PersonEntity(
                        personId = p.getString("personId"),
                        eventId = eventId,
                        name = p.getString("name"),
                        normalizedName = p.getString("name").lowercase(),
                        town = p.optString("town", ""),
                        normalizedTown = p.optString("town", "").lowercase(),
                        relationship = p.optString("relationship", ""),
                        household = p.optString("household", ""),
                        side = p.optString("side", ""),
                        phone = p.optString("phone", ""),
                        roleTag = p.optString("roleTag", "GUEST"),
                        notes = p.optString("notes", ""),
                        createdAt = now
                    )
                )
            }

            val expArr = root.optJSONArray("expenses") ?: JSONArray()
            for (i in 0 until expArr.length()) {
                val e = expArr.getJSONObject(i)
                repository.db.accountingDao().upsertExpense(
                    ExpenseEntity(
                        expenseId = e.getString("expenseId"),
                        eventId = eventId,
                        category = e.getString("category"),
                        title = e.getString("title"),
                        vendorName = e.optString("vendorName", ""),
                        vendorPhone = e.optString("vendorPhone", ""),
                        bookedPaise = e.optLong("bookedPaise", 0L),
                        paidPaise = e.optLong("paidPaise", 0L),
                        paymentMode = e.optString("paymentMode", "BANK"),
                        dueDate = e.optString("dueDate", ""),
                        settlementRef = e.optString("settlementRef", ""),
                        notes = e.optString("notes", ""),
                        createdAt = e.optLong("createdAt", now)
                    )
                )
            }

            val hoArr = root.optJSONArray("handovers") ?: JSONArray()
            for (i in 0 until hoArr.length()) {
                val h = hoArr.getJSONObject(i)
                repository.db.accountingDao().insertHandover(
                    HandoverEntity(
                        handoverId = h.getString("handoverId"),
                        eventId = eventId,
                        stationCode = h.getString("stationCode"),
                        direction = h.getString("direction"),
                        amountPaise = h.getLong("amountPaise"),
                        payerName = h.optString("payerName", ""),
                        receiverName = h.optString("receiverName", ""),
                        payerConfirmed = h.optBoolean("payerConfirmed", true),
                        receiverConfirmed = h.optBoolean("receiverConfirmed", true),
                        note = h.optString("note", ""),
                        createdAt = h.optLong("createdAt", now)
                    )
                )
            }

            val ccArr = root.optJSONArray("cashCounts") ?: JSONArray()
            for (i in 0 until ccArr.length()) {
                val c = ccArr.getJSONObject(i)
                repository.db.accountingDao().insertCashCount(
                    CashCountEntity(
                        countId = c.getString("countId"),
                        eventId = eventId,
                        stationCode = c.getString("stationCode"),
                        d500 = c.optInt("d500"), d200 = c.optInt("d200"), d100 = c.optInt("d100"),
                        d50 = c.optInt("d50"), d20 = c.optInt("d20"), d10 = c.optInt("d10"),
                        coinsPaise = c.optLong("coinsPaise"), customPaise = c.optLong("customPaise"),
                        totalCountedPaise = c.optLong("totalCountedPaise"),
                        expectedPaise = c.optLong("expectedPaise"),
                        variancePaise = c.optLong("variancePaise"),
                        reason = c.optString("reason", ""),
                        operatorName = c.optString("operatorName", actorName),
                        createdAt = c.optLong("createdAt", now)
                    )
                )
            }

            root.optJSONObject("contract")?.let { c ->
                repository.db.accountingDao().upsertPlannerContract(
                    PlannerContractEntity(
                        contractId = c.getString("contractId"),
                        eventId = eventId,
                        clientName = c.getString("clientName"),
                        clientPhone = c.optString("clientPhone", ""),
                        agreedFeePaise = c.optLong("agreedFeePaise"),
                        approvedExtrasPaise = c.optLong("approvedExtrasPaise"),
                        discountsPaise = c.optLong("discountsPaise"),
                        notes = c.optString("notes", "")
                    )
                )
            }

            val billsArr = root.optJSONArray("vendorBills") ?: JSONArray()
            for (i in 0 until billsArr.length()) {
                val b = billsArr.getJSONObject(i)
                repository.db.accountingDao().upsertVendorBill(
                    VendorBillEntity(
                        billId = b.getString("billId"),
                        eventId = eventId,
                        vendorName = b.getString("vendorName"),
                        vendorPhone = b.optString("vendorPhone", ""),
                        category = b.optString("category", ""),
                        approvedBillPaise = b.optLong("approvedBillPaise"),
                        creditNotesPaise = b.optLong("creditNotesPaise"),
                        dueDate = b.optString("dueDate", ""),
                        note = b.optString("note", ""),
                        createdAt = b.optLong("createdAt", now)
                    )
                )
            }

            val payArr = root.optJSONArray("plannerPayments") ?: JSONArray()
            for (i in 0 until payArr.length()) {
                val p = payArr.getJSONObject(i)
                repository.db.accountingDao().upsertPlannerPayment(
                    PlannerPaymentEntity(
                        paymentId = p.getString("paymentId"),
                        eventId = eventId,
                        direction = p.getString("direction"),
                        vendorBillId = p.optString("vendorBillId").ifBlank { null },
                        counterpartyName = p.getString("counterpartyName"),
                        counterpartyPhone = p.optString("counterpartyPhone", ""),
                        amountPaise = p.optLong("amountPaise"),
                        mode = p.optString("mode", "BANK"),
                        status = p.optString("status", "CONFIRMED"),
                        settlementRef = p.optString("settlementRef", ""),
                        isMatchedWithFamily = p.optBoolean("isMatchedWithFamily", false),
                        note = p.optString("note", ""),
                        createdAt = p.optLong("createdAt", now)
                    )
                )
            }

            val taskArr = root.optJSONArray("plannerTasks") ?: JSONArray()
            for (i in 0 until taskArr.length()) {
                val t = taskArr.getJSONObject(i)
                repository.db.accountingDao().upsertPlannerTask(
                    PlannerTaskEntity(
                        taskId = t.getString("taskId"),
                        eventId = eventId,
                        title = t.getString("title"),
                        assignee = t.optString("assignee", ""),
                        dueTimeLabel = t.optString("dueTimeLabel", ""),
                        isDone = t.optBoolean("isDone", false),
                        createdAt = t.optLong("createdAt", now)
                    )
                )
            }

            val tmplArr = root.optJSONArray("templates") ?: JSONArray()
            for (i in 0 until tmplArr.length()) {
                val t = tmplArr.getJSONObject(i)
                repository.db.printAndSyncDao().upsertTemplate(
                    TemplateVersionEntity(
                        templateId = t.getString("templateId"),
                        eventId = eventId,
                        templateType = t.getString("templateType"),
                        title = t.getString("title"),
                        coupleNames = t.optString("coupleNames", ""),
                        dateLine = t.optString("dateLine", ""),
                        wishTamil = t.optString("wishTamil", ""),
                        wishEnglish = t.optString("wishEnglish", ""),
                        showAmount = t.optBoolean("showAmount", false),
                        showQr = t.optBoolean("showQr", false),
                        ditherMode = t.optString("ditherMode", "ATKINSON"),
                        versionNumber = t.optInt("versionNumber", 1),
                        updatedAt = now
                    )
                )
            }

            repository.db.printAndSyncDao().insertAudit(
                AuditEntryEntity(
                    auditId = UUID.randomUUID().toString(),
                    eventId = eventId,
                    actorName = actorName,
                    action = "ARCHIVE_RESTORED",
                    summary = "Restored verified archive (${preview.giftCount} gifts, ${preview.expenseCount} expenses). Ownership epoch rotated.",
                    createdAt = now
                )
            )
            restoredEvent
        }
    }

    /**
     * Emergency offline helper change package export (spec §8.4).
     */
    suspend fun exportHelperPendingPackage(eventId: String, passphrase: String): Result<ByteArray> = runCatching {
        if (passphrase.length < 4) throw IllegalArgumentException("Passphrase must be at least 4 characters.")
        val ops = repository.db.printAndSyncDao().getSyncOperationsByStatus(eventId, "PENDING")
        val arr = JSONArray()
        ops.forEach { op ->
            arr.put(JSONObject().apply {
                put("operationUuid", op.operationUuid)
                put("membershipVersion", op.membershipVersion)
                put("stationCode", op.stationCode)
                put("stationSequence", op.stationSequence)
                put("recordId", op.recordId)
                put("opType", op.opType)
                put("payloadJson", op.payloadJson)
                put("payloadHash", op.payloadHash)
            })
        }
        val pkg = JSONObject().apply {
            put("archiveType", "FUNCOL_HELPER_OPS")
            put("eventId", eventId)
            put("sourceDeviceId", repository.deviceIdentity.deviceId)
            put("operations", arr)
        }
        encryptString(pkg.toString(), passphrase)
    }

    suspend fun importHelperPendingPackage(archiveBytes: ByteArray, passphrase: String): Result<String> = runCatching {
        val plain = decryptToString(archiveBytes, passphrase)
        val root = JSONObject(plain)
        if (root.optString("archiveType") != "FUNCOL_HELPER_OPS") {
            throw IllegalArgumentException("Not a valid helper change package.")
        }
        val eventId = root.getString("eventId")
        val sourceDeviceId = root.getString("sourceDeviceId")
        val ops = root.getJSONArray("operations")
        val alreadyExistingUuids = mutableSetOf<String>()
        for (i in 0 until ops.length()) {
            val uuid = ops.optJSONObject(i)?.optString("operationUuid").orEmpty()
            if (uuid.isNotBlank() && repository.db.printAndSyncDao().getSyncOperation(uuid) != null) {
                alreadyExistingUuids.add(uuid)
            }
        }
        val (acked, quarantined) = repository.ingestIncomingOperations(eventId, sourceDeviceId, ops).getOrThrow()
        val newlyApplied = acked.count { it !in alreadyExistingUuids }
        val newlyQuarantined = quarantined.count { it !in alreadyExistingUuids }
        val skippedDuplicates = acked.count { it in alreadyExistingUuids } + quarantined.count { it in alreadyExistingUuids }
        if (skippedDuplicates > 0) {
            "Imported $newlyApplied new entries ($skippedDuplicates already existed, $newlyQuarantined quarantined for review)."
        } else {
            "Imported $newlyApplied new entries ($newlyQuarantined quarantined for review)."
        }
    }

    private fun encryptString(plaintext: String, passphrase: String): ByteArray {
        val salt = ByteArray(16).also { random.nextBytes(it) }
        val iv = ByteArray(12).also { random.nextBytes(it) }
        val key = deriveKey(passphrase, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
        val cipherText = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        val envelope = JSONObject().apply {
            put("alg", "AES-256-GCM-PBKDF2")
            put("iter", PBKDF2_ITERATIONS)
            put("salt", Base64.encodeToString(salt, Base64.NO_WRAP))
            put("iv", Base64.encodeToString(iv, Base64.NO_WRAP))
            put("data", Base64.encodeToString(cipherText, Base64.NO_WRAP))
        }
        return envelope.toString().toByteArray(Charsets.UTF_8)
    }

    private fun decryptToString(bytes: ByteArray, passphrase: String): String {
        try {
            val envelope = JSONObject(String(bytes, Charsets.UTF_8))
            val salt = Base64.decode(envelope.getString("salt"), Base64.NO_WRAP)
            val iv = Base64.decode(envelope.getString("iv"), Base64.NO_WRAP)
            val data = Base64.decode(envelope.getString("data"), Base64.NO_WRAP)
            val key = deriveKey(passphrase, salt)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            val plainBytes = cipher.doFinal(data)
            return String(plainBytes, Charsets.UTF_8)
        } catch (e: Exception) {
            throw IllegalArgumentException(
                "Incorrect recovery passphrase or corrupted backup file. Your live data was not changed."
            )
        }
    }

    private fun deriveKey(passphrase: String, salt: ByteArray): SecretKeySpec {
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, PBKDF2_ITERATIONS, KEY_LENGTH_BITS)
        val secret = factory.generateSecret(spec).encoded
        return SecretKeySpec(secret, "AES")
    }
}
