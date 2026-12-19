package com.example.data

import androidx.room.withTransaction
import com.example.core.format.IndianFormatters
import com.example.data.db.AppSettingsEntity
import com.example.data.db.AuditEntryEntity
import com.example.data.db.CashCountEntity
import com.example.data.db.DraftEntitlementEntity
import com.example.data.db.EventEntity
import com.example.data.db.EventMembershipEntity
import com.example.data.db.ExpenseEntity
import com.example.data.db.FunColDatabase
import com.example.data.db.GiftEntity
import com.example.data.db.GiftLineEntity
import com.example.data.db.HandoverEntity
import com.example.data.db.InvitationEntity
import com.example.data.db.PersonEntity
import com.example.data.db.PlannerContractEntity
import com.example.data.db.PlannerPaymentEntity
import com.example.data.db.PlannerTaskEntity
import com.example.data.db.PrintJobEntity
import com.example.data.db.PrinterProfileEntity
import com.example.data.db.ReciprocalGiftEntity
import com.example.data.db.SyncOperationEntity
import com.example.data.db.TemplateVersionEntity
import com.example.data.db.VendorBillEntity
import com.example.domain.AccountingEngine
import com.example.domain.PermissionGuard
import com.example.identity.DeviceIdentity
import com.example.identity.DeviceIdentityProvider
import com.example.identity.EventRole
import com.example.identity.UserProfileType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom
import java.util.Locale
import java.util.UUID

data class GiftWithLines(
    val gift: GiftEntity,
    val lines: List<GiftLineEntity>
) {
    val confirmedMonetaryPaise: Long
        get() = lines
            .filter { AccountingEngine.isMonetaryLine(it.lineType) && it.paymentStatus == "CONFIRMED" }
            .sumOf { it.amountPaise }
    val pendingMonetaryPaise: Long
        get() = lines
            .filter { AccountingEngine.isMonetaryLine(it.lineType) && it.paymentStatus == "PENDING" }
            .sumOf { it.amountPaise }
}

data class NewGiftLineInput(
    val lineType: String,
    val amountPaise: Long = 0L,
    val paymentStatus: String = "CONFIRMED",
    val weightMg: Long = 0L,
    val weightUnit: String = "g",
    val itemDescription: String = "",
    val quantity: Int = 1,
    val estimatedValuePaise: Long = 0L,
    val referenceNo: String = "",
    val photoPath: String? = null
)

data class DuplicateGiftWarning(
    val existingReceipt: String,
    val existingGuest: String,
    val existingTown: String,
    val reason: String
)

data class CreateEventRequest(
    val draftId: String,
    val name: String,
    val eventType: String,
    val eventDate: String,
    val venue: String,
    val hostNames: String,
    val sidesCsv: String,
    val sessionsCsv: String,
    val defaultPaymentMode: String,
    val clientName: String,
    val budgetPaise: Long,
    val receiptLanguage: String,
    val profileType: UserProfileType,
    val ownerDisplayName: String,
    val photoPath: String? = null
)

class FunColRepository(
    val db: FunColDatabase,
    val deviceIdentity: DeviceIdentity,
    private val onCloudOperationQueued: (() -> Unit)? = null
) {
    private val random = SecureRandom()

    val allEvents: Flow<List<EventEntity>> = db.eventDao().observeAllEvents()
    val myMemberships: Flow<List<EventMembershipEntity>> =
        db.membershipDao().observeMembershipsForDevice(deviceIdentity.deviceId)
    val settings: Flow<AppSettingsEntity> = db.printAndSyncDao().observeSettings().map {
        it ?: AppSettingsEntity()
    }
    val printerProfiles: Flow<List<PrinterProfileEntity>> = db.printAndSyncDao().observePrinterProfiles()
    val reciprocalGifts: Flow<List<ReciprocalGiftEntity>> = db.peopleDao().observeReciprocalGifts()
    val pendingCloudOpsCount: Flow<Int> = db.printAndSyncDao().observePendingCloudOpsCount()

    fun observeEvent(eventId: String): Flow<EventEntity?> = db.eventDao().observeEvent(eventId)

    fun observeMembership(eventId: String): Flow<EventMembershipEntity?> =
        db.membershipDao().observeMembership(eventId, deviceIdentity.deviceId)

    fun observeAllMemberships(eventId: String): Flow<List<EventMembershipEntity>> =
        db.membershipDao().observeMemberships(eventId)

    fun observeInvitations(eventId: String): Flow<List<InvitationEntity>> =
        db.membershipDao().observeInvitations(eventId)

    /**
     * Role-scoped gift observation (spec section 4):
     * - OWNER sees all event gifts
     * - COUNTER_JOINER / assigned INVITED_MANAGER sees ONLY their own station entries
     * - VIEWER / revoked gets empty list
     */
    fun observeScopedGifts(eventId: String): Flow<List<GiftWithLines>> {
        return combine(
            observeMembership(eventId),
            db.giftDao().observeGifts(eventId),
            db.giftDao().observeGiftLines(eventId)
        ) { membership, gifts, lines ->
            val role = PermissionGuard.roleOf(membership) ?: return@combine emptyList()
            val linesByGift = lines.groupBy { it.giftId }
            val visibleGifts = when (role) {
                EventRole.OWNER -> gifts
                EventRole.COUNTER_JOINER, EventRole.INVITED_MANAGER -> {
                    val station = membership?.stationCode.orEmpty()
                    if (station.isBlank()) emptyList()
                    else gifts.filter { it.stationCode == station }
                }
                EventRole.VIEWER -> emptyList()
            }
            visibleGifts.map { GiftWithLines(it, linesByGift[it.giftId].orEmpty()) }
        }
    }

    fun observeRecentTowns(eventId: String): Flow<List<String>> = db.giftDao().observeRecentTowns(eventId)
    fun observePeople(eventId: String): Flow<List<PersonEntity>> = db.peopleDao().observePeople(eventId)
    fun observeExpenses(eventId: String): Flow<List<ExpenseEntity>> = db.accountingDao().observeExpenses(eventId)
    fun observeHandovers(eventId: String): Flow<List<HandoverEntity>> = db.accountingDao().observeHandovers(eventId)
    fun observeCashCounts(eventId: String): Flow<List<CashCountEntity>> = db.accountingDao().observeCashCounts(eventId)
    fun observePlannerContract(eventId: String): Flow<PlannerContractEntity?> = db.accountingDao().observePlannerContract(eventId)
    fun observeVendorBills(eventId: String): Flow<List<VendorBillEntity>> = db.accountingDao().observeVendorBills(eventId)
    fun observePlannerPayments(eventId: String): Flow<List<PlannerPaymentEntity>> = db.accountingDao().observePlannerPayments(eventId)
    fun observePlannerTasks(eventId: String): Flow<List<PlannerTaskEntity>> = db.accountingDao().observePlannerTasks(eventId)
    fun observeTemplates(eventId: String): Flow<List<TemplateVersionEntity>> = db.printAndSyncDao().observeTemplates(eventId)
    fun observePrintJobs(eventId: String): Flow<List<PrintJobEntity>> = db.printAndSyncDao().observePrintJobs(eventId)
    fun observeSyncOperations(eventId: String): Flow<List<SyncOperationEntity>> = db.printAndSyncDao().observeSyncOperations(eventId)
    fun observeAuditEntries(eventId: String): Flow<List<AuditEntryEntity>> = db.printAndSyncDao().observeAuditEntries(eventId)

    suspend fun ensureDefaultsAndDemoSamples() {
        if (db.printAndSyncDao().getSettingsOnce() == null) {
            db.printAndSyncDao().upsertSettings(AppSettingsEntity())
        }
        if (db.printAndSyncDao().getPrinterProfilesOnce().isEmpty()) {
            db.printAndSyncDao().upsertPrinterProfile(
                PrinterProfileEntity(
                    profileId = "default_58mm_384",
                    name = "58mm Trial Profile (384 dots)",
                    macAddress = "",
                    transport = "BLUETOOTH_SPP",
                    printableWidthDots = 384,
                    density = 2,
                    feedLines = 4,
                    packetSize = 256,
                    isDefault = true
                )
            )
        }
        DemoSeeder.seedIfMissing(db, deviceIdentity)
    }

    /**
     * Spec section 3 (Home & Creation):
     * Tapping OK on demo Payment creates ONE resumable local draft entitlement.
     * Repeated taps reuse the existing available draft without duplicating.
     */
    suspend fun acquireOrReuseDraftEntitlement(profileType: UserProfileType): DraftEntitlementEntity {
        val existing = db.eventDao().getAvailableDraft(profileType.name)
        if (existing != null) return existing
        val feeLabel = if (profileType == UserProfileType.FAMILY) {
            "Family one-time event fee (unset · demo)"
        } else {
            "Event manager one-time event fee (unset · demo)"
        }
        val draft = DraftEntitlementEntity(
            draftId = UUID.randomUUID().toString(),
            profileType = profileType.name,
            feeLabel = feeLabel,
            status = "AVAILABLE",
            createdAt = System.currentTimeMillis()
        )
        db.eventDao().insertDraft(draft)
        return draft
    }

    /**
     * Atomically saves Event, Owner Membership, Initial Counter A, default print templates,
     * and consumes the draft entitlement in ONE local Room transaction (T03).
     */
    suspend fun createEventFromDraft(request: CreateEventRequest): Result<EventEntity> {
        if (request.name.isBlank()) {
            return Result.failure(IllegalArgumentException("Event name is required."))
        }
        if (request.eventDate.isBlank()) {
            return Result.failure(IllegalArgumentException("Event date is required."))
        }
        return runCatching {
            db.withTransaction {
                val draft = db.eventDao().getAvailableDraft(request.profileType.name)
                    ?: throw IllegalStateException("No available event draft entitlement. Confirm activation first.")
                if (draft.draftId != request.draftId && draft.status != "AVAILABLE") {
                    throw IllegalStateException("Draft entitlement already consumed.")
                }
                val now = System.currentTimeMillis()
                val eventId = UUID.randomUUID().toString()
                val humanId = IndianFormatters.generateHumanEventId()
                val event = EventEntity(
                    eventId = eventId,
                    humanId = humanId,
                    name = request.name.trim(),
                    eventType = request.eventType,
                    eventDate = request.eventDate.trim(),
                    venue = request.venue.trim(),
                    hostNames = request.hostNames.trim(),
                    sidesCsv = request.sidesCsv.ifBlank { "Bride,Groom" },
                    sessionsCsv = request.sessionsCsv.ifBlank { "Morning,Reception" },
                    defaultPaymentMode = request.defaultPaymentMode.ifBlank { "CASH" },
                    clientName = request.clientName.trim(),
                    budgetPaise = request.budgetPaise.coerceAtLeast(0L),
                    receiptLanguage = request.receiptLanguage,
                    photoPath = request.photoPath,
                    isSample = false,
                    ownerDeviceId = deviceIdentity.deviceId,
                    ownerKeyFingerprint = deviceIdentity.keyFingerprint,
                    createdByProfile = request.profileType.name,
                    createdAt = now
                )
                db.eventDao().insertEvent(event)
                db.eventDao().updateDraft(
                    draft.copy(status = "CONSUMED", consumedEventId = eventId)
                )
                db.membershipDao().upsertMembership(
                    EventMembershipEntity(
                        membershipId = UUID.randomUUID().toString(),
                        eventId = eventId,
                        deviceId = deviceIdentity.deviceId,
                        displayName = request.ownerDisplayName,
                        role = EventRole.OWNER.name,
                        stationCode = "A",
                        nextSequence = 1,
                        openingFloatPaise = 0L,
                        membershipVersion = 1,
                        roleGrantSignature = DeviceIdentityProvider.sha256Hex("$eventId:${deviceIdentity.deviceId}:OWNER:1:${deviceIdentity.deviceSecretHex}"),
                        lastAckAt = now,
                        createdAt = now
                    )
                )
                if (request.profileType == UserProfileType.MANAGER) {
                    db.accountingDao().upsertPlannerContract(
                        PlannerContractEntity(
                            contractId = UUID.randomUUID().toString(),
                            eventId = eventId,
                            clientName = request.clientName.ifBlank { request.hostNames.ifBlank { "Client" } },
                            agreedFeePaise = request.budgetPaise,
                            approvedExtrasPaise = 0L,
                            discountsPaise = 0L
                        )
                    )
                }
                seedDefaultTemplatesForEvent(event)
                db.printAndSyncDao().insertAudit(
                    AuditEntryEntity(
                        auditId = UUID.randomUUID().toString(),
                        eventId = eventId,
                        actorName = request.ownerDisplayName,
                        action = "EVENT_CREATED",
                        summary = "Created ${event.name} (${event.humanId}) under ${request.profileType.label}",
                        createdAt = now
                    )
                )
                event
            }
        }
    }

    /**
     * Persists a newly activated commercial cloud event locally in Room so it works 100% offline
     * from the moment of creation, and automatically queues future entries for WorkManager cloud sync.
     */
    suspend fun createCloudBackedEvent(
        request: CreateEventRequest,
        cloudEventId: String,
        cloudOrderId: String,
        publicCode: String
    ): Result<EventEntity> {
        return runCatching {
            db.withTransaction {
                val now = System.currentTimeMillis()
                val event = EventEntity(
                    eventId = cloudEventId,
                    humanId = publicCode.ifBlank { IndianFormatters.generateHumanEventId() },
                    name = request.name.trim(),
                    eventType = request.eventType,
                    eventDate = request.eventDate.trim(),
                    venue = request.venue.trim(),
                    hostNames = request.hostNames.trim(),
                    sidesCsv = request.sidesCsv.ifBlank { "Bride,Groom" },
                    sessionsCsv = request.sessionsCsv.ifBlank { "Morning,Reception" },
                    defaultPaymentMode = request.defaultPaymentMode.ifBlank { "CASH" },
                    clientName = request.clientName.trim(),
                    budgetPaise = request.budgetPaise.coerceAtLeast(0L),
                    receiptLanguage = request.receiptLanguage,
                    photoPath = request.photoPath,
                    isSample = false,
                    ownerDeviceId = deviceIdentity.deviceId,
                    ownerKeyFingerprint = deviceIdentity.keyFingerprint,
                    createdByProfile = request.profileType.name,
                    createdAt = now,
                    cloudEventId = cloudEventId,
                    cloudOrderId = cloudOrderId,
                    cloudSyncCursor = 0L,
                    isCloudBacked = true
                )
                db.eventDao().upsertEvent(event)
                db.membershipDao().upsertMembership(
                    EventMembershipEntity(
                        membershipId = UUID.randomUUID().toString(),
                        eventId = cloudEventId,
                        deviceId = deviceIdentity.deviceId,
                        displayName = request.ownerDisplayName,
                        role = EventRole.OWNER.name,
                        stationCode = "A",
                        nextSequence = 1,
                        openingFloatPaise = 0L,
                        membershipVersion = 1,
                        roleGrantSignature = DeviceIdentityProvider.sha256Hex("$cloudEventId:${deviceIdentity.deviceId}:OWNER:1:${deviceIdentity.deviceSecretHex}"),
                        lastAckAt = now,
                        createdAt = now
                    )
                )
                if (request.profileType == UserProfileType.MANAGER) {
                    val contract = PlannerContractEntity(
                        contractId = UUID.randomUUID().toString(),
                        eventId = cloudEventId,
                        clientName = request.clientName.ifBlank { request.hostNames.ifBlank { "Client" } },
                        agreedFeePaise = request.budgetPaise,
                        approvedExtrasPaise = 0L,
                        discountsPaise = 0L
                    )
                    db.accountingDao().upsertPlannerContract(contract)
                    queueCloudAccountingOp(
                        eventId = cloudEventId,
                        opType = "PLANNER_CONTRACT_UPSERT",
                        recordId = contract.contractId,
                        payload = JSONObject().apply {
                            put("client_name", contract.clientName)
                            put("fee_paise", contract.agreedFeePaise)
                            put("extras_paise", contract.approvedExtrasPaise)
                            put("discount_paise", contract.discountsPaise)
                        }
                    )
                }
                seedDefaultTemplatesForEvent(event)
                db.printAndSyncDao().insertAudit(
                    AuditEntryEntity(
                        auditId = UUID.randomUUID().toString(),
                        eventId = cloudEventId,
                        actorName = request.ownerDisplayName,
                        action = "EVENT_CREATED",
                        summary = "Activated cloud event ${event.name} (${event.humanId})",
                        createdAt = now
                    )
                )
                event
            }.also {
                onCloudOperationQueued?.invoke()
            }
        }
    }

    private suspend fun seedDefaultTemplatesForEvent(event: EventEntity) {
        val now = System.currentTimeMillis()
        val couple = event.hostNames.ifBlank { event.name }
        listOf(
            TemplateVersionEntity(
                templateId = "${event.eventId}_SERIAL_ONLY",
                eventId = event.eventId,
                templateType = "SERIAL_ONLY",
                title = "Serial only",
                coupleNames = couple,
                dateLine = event.eventDate,
                showAmount = false,
                showQr = false,
                updatedAt = now
            ),
            TemplateVersionEntity(
                templateId = "${event.eventId}_KEEPSAKE",
                eventId = event.eventId,
                templateType = "KEEPSAKE",
                title = "Keepsake",
                coupleNames = couple,
                dateLine = event.eventDate,
                wishTamil = "உங்கள் அன்புக்கும் வாழ்த்துகளுக்கும் நன்றி!",
                wishEnglish = "With love from our family",
                showAmount = false,
                showQr = false,
                photoPath = event.photoPath,
                updatedAt = now
            ),
            TemplateVersionEntity(
                templateId = "${event.eventId}_ACKNOWLEDGEMENT",
                eventId = event.eventId,
                templateType = "ACKNOWLEDGEMENT",
                title = "Acknowledgement",
                coupleNames = couple,
                dateLine = event.eventDate,
                showAmount = false,
                showQr = true,
                updatedAt = now
            )
        ).forEach { db.printAndSyncDao().upsertTemplate(it) }
    }

    suspend fun findPotentialDuplicate(
        eventId: String,
        guestName: String,
        town: String,
        totalPaise: Long,
        referenceNo: String
    ): DuplicateGiftWarning? {
        val tenMinutesAgo = System.currentTimeMillis() - 10 * 60 * 1000L
        val normName = IndianFormatters.normalizeSearchText(guestName)
        val normTown = IndianFormatters.normalizeSearchText(town)
        val existingGifts = db.giftDao().getGiftsOnce(eventId).filter { !it.isReversed }
        val allLines = db.giftDao().getGiftLinesOnce(eventId).groupBy { it.giftId }

        if (referenceNo.isNotBlank()) {
            val refHit = existingGifts.firstOrNull { g ->
                allLines[g.giftId].orEmpty().any {
                    it.referenceNo.equals(referenceNo.trim(), ignoreCase = true)
                }
            }
            if (refHit != null) {
                return DuplicateGiftWarning(
                    existingReceipt = refHit.receiptNumber,
                    existingGuest = refHit.guestName,
                    existingTown = refHit.town,
                    reason = "Matching payment reference ($referenceNo) already saved on ${refHit.receiptNumber}."
                )
            }
        }

        val recentSame = existingGifts.firstOrNull { g ->
            val gAmount = allLines[g.giftId].orEmpty().sumOf { it.amountPaise }
            g.sourceTimeMillis >= tenMinutesAgo &&
                g.normalizedGuestName == normName &&
                (normTown.isEmpty() || g.normalizedTown == normTown) &&
                totalPaise > 0L && gAmount == totalPaise
        }
        return recentSame?.let {
            DuplicateGiftWarning(
                existingReceipt = it.receiptNumber,
                existingGuest = it.guestName,
                existingTown = it.town,
                reason = "Similar gift (${IndianFormatters.formatRupees(totalPaise)}) from ${it.guestName} recorded recently on ${it.receiptNumber}."
            )
        }
    }

    /**
     * Atomically records a gift + lines + station sequence + outbound sync op + optional print job.
     * Idempotent on submissionId: double tapping Save cannot create a second entry!
     */
    suspend fun recordGift(
        eventId: String,
        submissionId: String,
        guestName: String,
        isAnonymous: Boolean,
        town: String,
        phone: String,
        sessionName: String,
        side: String,
        intermediary: String,
        occasionNote: String,
        lines: List<NewGiftLineInput>,
        operatorName: String,
        enqueuePrint: Boolean,
        templateType: String = "KEEPSAKE"
    ): Result<GiftEntity> {
        return runCatching {
            if (!isAnonymous && guestName.isBlank()) {
                throw IllegalArgumentException("Guest name is required unless Anonymous is selected.")
            }
            if (lines.isEmpty()) {
                throw IllegalArgumentException("Add at least one gift line (cash, UPI, gold, silver, or article).")
            }
            lines.forEach { line ->
                if (AccountingEngine.isMonetaryLine(line.lineType) && line.amountPaise <= 0L) {
                    throw IllegalArgumentException("Enter a valid positive amount for ${line.lineType}.")
                }
            }
            db.withTransaction {
                // Idempotent check on submissionId
                val alreadySaved = db.giftDao().getGiftBySubmissionId(submissionId)
                if (alreadySaved != null) return@withTransaction alreadySaved to false

                val event = db.eventDao().getEvent(eventId)
                    ?: throw IllegalStateException("Event not found.")
                if (event.isClosed || event.intakeFrozen) {
                    throw IllegalStateException("Counter intake is frozen or event is closed.")
                }
                val membership = db.membershipDao().getMembership(eventId, deviceIdentity.deviceId)
                PermissionGuard.requireCanAddGift(membership)
                val member = membership!!

                val now = System.currentTimeMillis()
                val station = member.stationCode.ifBlank { "A" }
                val seq = member.nextSequence
                val receiptNo = "$station-${seq.toString().padStart(4, '0')}"
                val giftId = UUID.randomUUID().toString()
                val opUuid = UUID.randomUUID().toString()
                val resolvedName = if (isAnonymous) "Anonymous" else guestName.trim()
                val isOwner = member.role == EventRole.OWNER.name

                // Save or match local person snapshot
                val personId = if (!isAnonymous) {
                    val existingPerson = db.peopleDao().getPeopleOnce(eventId).firstOrNull {
                        it.normalizedName == IndianFormatters.normalizeSearchText(resolvedName) &&
                            it.normalizedTown == IndianFormatters.normalizeSearchText(town)
                    }
                    if (existingPerson != null) {
                        if (phone.isNotBlank() && existingPerson.phone.isBlank()) {
                            db.peopleDao().upsertPerson(existingPerson.copy(phone = phone.trim()))
                        }
                        existingPerson.personId
                    } else {
                        val pid = UUID.randomUUID().toString()
                        db.peopleDao().upsertPerson(
                            PersonEntity(
                                personId = pid,
                                eventId = eventId,
                                name = resolvedName,
                                normalizedName = IndianFormatters.normalizeSearchText(resolvedName),
                                town = town.trim(),
                                normalizedTown = IndianFormatters.normalizeSearchText(town),
                                side = side,
                                phone = phone.trim(),
                                roleTag = "GUEST",
                                createdAt = now
                            )
                        )
                        pid
                    }
                } else null

                val gift = GiftEntity(
                    giftId = giftId,
                    eventId = eventId,
                    submissionId = submissionId,
                    operationUuid = opUuid,
                    stationCode = station,
                    stationSequence = seq,
                    receiptNumber = receiptNo,
                    sessionName = sessionName.ifBlank { "Morning" },
                    side = side,
                    personId = personId,
                    guestName = resolvedName,
                    normalizedGuestName = IndianFormatters.normalizeSearchText(resolvedName),
                    town = town.trim(),
                    normalizedTown = IndianFormatters.normalizeSearchText(town),
                    phone = phone.trim(),
                    isAnonymous = isAnonymous,
                    intermediary = intermediary.trim(),
                    occasionNote = occasionNote.trim(),
                    syncStatus = if (isOwner) "RECEIVED_BY_OWNER" else "WAITING_TO_SEND",
                    operatorName = operatorName,
                    operatorDeviceId = deviceIdentity.deviceId,
                    sourceTimeMillis = now,
                    ownerReceiptTimeMillis = if (isOwner) now else 0L
                )

                val lineEntities = lines.map { input ->
                    GiftLineEntity(
                        lineId = UUID.randomUUID().toString(),
                        giftId = giftId,
                        eventId = eventId,
                        lineType = input.lineType,
                        amountPaise = input.amountPaise,
                        paymentStatus = input.paymentStatus,
                        weightMg = input.weightMg,
                        weightUnit = input.weightUnit,
                        itemDescription = input.itemDescription.trim(),
                        quantity = input.quantity.coerceAtLeast(1),
                        estimatedValuePaise = input.estimatedValuePaise,
                        referenceNo = input.referenceNo.trim(),
                        photoPath = input.photoPath
                    )
                }

                db.giftDao().insertGift(gift)
                db.giftDao().insertGiftLines(lineEntities)
                db.membershipDao().updateMembership(member.copy(nextSequence = seq + 1))

                // Record outbound operation for Wi-Fi sync / cloud sync / offline package
                val opPayload = serializeGiftPayload(gift, lineEntities)
                val shouldCloudSync = event.isCloudBacked && !event.isSample
                db.printAndSyncDao().insertSyncOperationIgnore(
                    SyncOperationEntity(
                        operationUuid = opUuid,
                        eventId = eventId,
                        membershipVersion = member.membershipVersion,
                        stationCode = station,
                        stationSequence = seq,
                        recordId = giftId,
                        opType = "GIFT_CREATE",
                        payloadJson = opPayload,
                        payloadHash = DeviceIdentityProvider.sha256Hex(opPayload),
                        status = if (isOwner) "APPLIED" else "PENDING",
                        sourceDeviceId = deviceIdentity.deviceId,
                        createdAt = now,
                        cloudStatus = if (shouldCloudSync) "PENDING" else "LOCAL_ONLY"
                    )
                )

                if (enqueuePrint) {
                    enqueuePrintJobInternal(event, gift, lineEntities, templateType, isCopy = false)
                }

                db.printAndSyncDao().insertAudit(
                    AuditEntryEntity(
                        auditId = UUID.randomUUID().toString(),
                        eventId = eventId,
                        actorName = operatorName,
                        action = "GIFT_RECORDED",
                        summary = "Saved ${gift.receiptNumber} · ${gift.guestName}",
                        createdAt = now
                    )
                )
                gift to shouldCloudSync
            }.let { (savedGift, shouldCloudSync) ->
                if (shouldCloudSync) onCloudOperationQueued?.invoke()
                savedGift
            }
        }
    }

    /**
     * Spec section 5: No silent deletion. Reversal & replacement creates a linked replacement gift
     * with operator, reason, and timestamps.
     */
    suspend fun reverseAndReplaceGift(
        eventId: String,
        originalGiftId: String,
        reason: String,
        newGuestName: String,
        newTown: String,
        newPhone: String,
        newLines: List<NewGiftLineInput>,
        operatorName: String,
        enqueueReprint: Boolean
    ): Result<GiftEntity> {
        return runCatching {
            if (reason.isBlank()) throw IllegalArgumentException("Correction reason is required.")
            db.withTransaction {
                val original = db.giftDao().getGift(originalGiftId)
                    ?: throw IllegalStateException("Original gift not found.")
                if (original.isReversed) {
                    throw IllegalStateException("This entry was already reversed.")
                }
                val membership = db.membershipDao().getMembership(eventId, deviceIdentity.deviceId)
                if (!PermissionGuard.canReverseAndReplaceGift(membership, original.stationCode)) {
                    throw SecurityException("Permission denied to correct ${original.receiptNumber}.")
                }
                val member = membership!!
                val event = db.eventDao().getEvent(eventId)
                    ?: throw IllegalStateException("Event not found.")
                val now = System.currentTimeMillis()
                val station = member.stationCode.ifBlank { "A" }
                val seq = member.nextSequence
                val newReceipt = "$station-${seq.toString().padStart(4, '0')}"
                val newGiftId = UUID.randomUUID().toString()
                val opUuid = UUID.randomUUID().toString()
                val isOwner = member.role == EventRole.OWNER.name

                val replacement = original.copy(
                    giftId = newGiftId,
                    submissionId = "corr_${UUID.randomUUID()}",
                    operationUuid = opUuid,
                    stationCode = station,
                    stationSequence = seq,
                    receiptNumber = newReceipt,
                    guestName = newGuestName.trim().ifBlank { original.guestName },
                    normalizedGuestName = IndianFormatters.normalizeSearchText(newGuestName.ifBlank { original.guestName }),
                    town = newTown.trim(),
                    normalizedTown = IndianFormatters.normalizeSearchText(newTown),
                    phone = newPhone.trim(),
                    syncStatus = if (isOwner) "RECEIVED_BY_OWNER" else "WAITING_TO_SEND",
                    isReversed = false,
                    reversesGiftId = original.giftId,
                    reversedByGiftId = null,
                    correctionReason = reason.trim(),
                    operatorName = operatorName,
                    operatorDeviceId = deviceIdentity.deviceId,
                    sourceTimeMillis = now,
                    ownerReceiptTimeMillis = if (isOwner) now else 0L
                )
                val newLineEntities = newLines.map { input ->
                    GiftLineEntity(
                        lineId = UUID.randomUUID().toString(),
                        giftId = newGiftId,
                        eventId = eventId,
                        lineType = input.lineType,
                        amountPaise = input.amountPaise,
                        paymentStatus = input.paymentStatus,
                        weightMg = input.weightMg,
                        weightUnit = input.weightUnit,
                        itemDescription = input.itemDescription.trim(),
                        quantity = input.quantity.coerceAtLeast(1),
                        estimatedValuePaise = input.estimatedValuePaise,
                        referenceNo = input.referenceNo.trim(),
                        photoPath = input.photoPath
                    )
                }
                db.giftDao().updateGift(
                    original.copy(
                        isReversed = true,
                        reversedByGiftId = newGiftId,
                        correctionReason = reason.trim()
                    )
                )
                db.giftDao().insertGift(replacement)
                db.giftDao().insertGiftLines(newLineEntities)
                db.membershipDao().updateMembership(member.copy(nextSequence = seq + 1))

                val payload = serializeGiftPayload(replacement, newLineEntities, reversesOriginalId = original.giftId)
                val shouldCloudSync = event.isCloudBacked && !event.isSample
                db.printAndSyncDao().insertSyncOperationIgnore(
                    SyncOperationEntity(
                        operationUuid = opUuid,
                        eventId = eventId,
                        membershipVersion = member.membershipVersion,
                        stationCode = station,
                        stationSequence = seq,
                        recordId = newGiftId,
                        opType = "GIFT_CORRECT",
                        payloadJson = payload,
                        payloadHash = DeviceIdentityProvider.sha256Hex(payload),
                        status = if (isOwner) "APPLIED" else "PENDING",
                        sourceDeviceId = deviceIdentity.deviceId,
                        createdAt = now,
                        cloudStatus = if (shouldCloudSync) "PENDING" else "LOCAL_ONLY"
                    )
                )
                if (enqueueReprint) {
                    enqueuePrintJobInternal(event, replacement, newLineEntities, "ACKNOWLEDGEMENT", isCopy = false)
                }
                db.printAndSyncDao().insertAudit(
                    AuditEntryEntity(
                        auditId = UUID.randomUUID().toString(),
                        eventId = eventId,
                        actorName = operatorName,
                        action = "GIFT_CORRECTED",
                        summary = "Reversed ${original.receiptNumber} → ${replacement.receiptNumber} ($reason)",
                        createdAt = now
                    )
                )
                replacement to shouldCloudSync
            }.let { (savedReplacement, shouldCloudSync) ->
                if (shouldCloudSync) onCloudOperationQueued?.invoke()
                savedReplacement
            }
        }
    }

    suspend fun enqueueReprint(eventId: String, giftId: String, templateType: String): Result<PrintJobEntity> {
        return runCatching {
            val membership = db.membershipDao().getMembership(eventId, deviceIdentity.deviceId)
            val gift = db.giftDao().getGift(giftId) ?: throw IllegalStateException("Gift not found.")
            if (!PermissionGuard.canPrintSlip(membership, gift.stationCode)) {
                throw SecurityException("Permission denied to print ${gift.receiptNumber}.")
            }
            val event = db.eventDao().getEvent(eventId) ?: throw IllegalStateException("Event not found.")
            val lines = db.giftDao().getLinesForGift(giftId)
            enqueuePrintJobInternal(event, gift, lines, templateType, isCopy = true)
        }
    }

    private suspend fun enqueuePrintJobInternal(
        event: EventEntity,
        gift: GiftEntity,
        lines: List<GiftLineEntity>,
        templateType: String,
        isCopy: Boolean
    ): PrintJobEntity {
        val now = System.currentTimeMillis()
        val template = db.printAndSyncDao().getTemplatesOnce(event.eventId)
            .firstOrNull { it.templateType == templateType }
            ?: TemplateVersionEntity(
                templateId = "${event.eventId}_$templateType",
                eventId = event.eventId,
                templateType = templateType,
                title = templateType,
                coupleNames = event.hostNames.ifBlank { event.name },
                dateLine = event.eventDate,
                updatedAt = now
            )
        val confirmedAmount = lines
            .filter { AccountingEngine.isMonetaryLine(it.lineType) && it.paymentStatus == "CONFIRMED" }
            .sumOf { it.amountPaise }
        val nonMoneySummary = lines
            .filter { !AccountingEngine.isMonetaryLine(it.lineType) }
            .joinToString(", ") {
                when (it.lineType) {
                    "GOLD" -> "Gold ${IndianFormatters.formatWeightMg(it.weightMg, it.weightUnit)}"
                    "SILVER" -> "Silver ${IndianFormatters.formatWeightMg(it.weightMg, it.weightUnit)}"
                    else -> "${it.quantity}× ${it.itemDescription}"
                }
            }

        val snapshot = JSONObject().apply {
            put("eventName", event.name)
            put("humanEventId", event.humanId)
            put("receiptNumber", gift.receiptNumber)
            put("guestName", gift.guestName)
            put("town", gift.town)
            put("confirmedAmountPaise", confirmedAmount)
            put("nonMoneySummary", nonMoneySummary)
            put("templateType", template.templateType)
            put("templateVersion", template.versionNumber)
            put("coupleNames", template.coupleNames)
            put("dateLine", template.dateLine)
            put("wishTamil", template.wishTamil)
            put("wishEnglish", template.wishEnglish)
            put("showAmount", template.showAmount)
            put("showQr", template.showQr)
            put("photoPath", template.photoPath ?: "")
            put("ditherMode", template.ditherMode)
            put("brightness", template.brightness.toDouble())
            put("contrast", template.contrast.toDouble())
            put("gamma", template.gamma.toDouble())
            put("blackThreshold", template.blackThreshold)
            put("isCopy", isCopy)
        }.toString()

        val job = PrintJobEntity(
            jobId = UUID.randomUUID().toString(),
            eventId = event.eventId,
            giftId = gift.giftId,
            receiptNumber = gift.receiptNumber,
            templateType = template.templateType,
            isCopy = isCopy,
            status = "QUEUED",
            snapshotJson = snapshot,
            createdAt = now,
            updatedAt = now
        )
        db.printAndSyncDao().upsertPrintJob(job)
        return job
    }

    suspend fun updatePrintJobStatus(jobId: String, status: String, error: String? = null) {
        val allEvents = db.eventDao().getAllEventsOnce()
        for (ev in allEvents) {
            val found = db.printAndSyncDao().getPrintJobsOnce(ev.eventId).firstOrNull { it.jobId == jobId }
            if (found != null) {
                db.printAndSyncDao().upsertPrintJob(
                    found.copy(status = status, errorMessage = error, updatedAt = System.currentTimeMillis())
                )
                return
            }
        }
    }

    suspend fun saveTemplate(template: TemplateVersionEntity) {
        db.printAndSyncDao().upsertTemplate(
            template.copy(
                versionNumber = template.versionNumber + 1,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun savePrinterProfile(profile: PrinterProfileEntity) {
        db.printAndSyncDao().upsertPrinterProfile(profile)
    }

    // --- Expenses, Handovers, Cash Counts ---

    private suspend fun queueCloudAccountingOp(
        eventId: String,
        opType: String,
        recordId: String,
        payload: JSONObject
    ) {
        val event = db.eventDao().getEvent(eventId) ?: return
        if (!event.isCloudBacked || event.isSample) return
        val payloadStr = payload.toString()
        val now = System.currentTimeMillis()
        db.printAndSyncDao().insertSyncOperationIgnore(
            SyncOperationEntity(
                operationUuid = UUID.randomUUID().toString(),
                eventId = eventId,
                membershipVersion = 1,
                stationCode = "A",
                stationSequence = 0,
                recordId = recordId,
                opType = opType,
                payloadJson = payloadStr,
                payloadHash = DeviceIdentityProvider.sha256Hex(payloadStr),
                status = "APPLIED",
                sourceDeviceId = deviceIdentity.deviceId,
                createdAt = now,
                cloudStatus = "PENDING"
            )
        )
        onCloudOperationQueued?.invoke()
    }

    suspend fun saveExpense(eventId: String, expense: ExpenseEntity, actorName: String): Result<Unit> {
        return runCatching {
            val membership = db.membershipDao().getMembership(eventId, deviceIdentity.deviceId)
            PermissionGuard.requireCanManageAccounts(membership)
            db.accountingDao().upsertExpense(expense)
            queueCloudAccountingOp(
                eventId = eventId,
                opType = "EXPENSE_UPSERT",
                recordId = expense.expenseId,
                payload = JSONObject().apply {
                    put("expense_id", expense.expenseId)
                    put("category", expense.category)
                    put("title", expense.title)
                    put("booked_paise", expense.bookedPaise)
                    put("paid_paise", expense.paidPaise)
                    if (expense.vendorName.isNotBlank()) put("vendor_name", expense.vendorName)
                    if (expense.vendorPhone.isNotBlank()) put("vendor_phone", expense.vendorPhone)
                    if (expense.notes.isNotBlank()) put("notes", expense.notes)
                }
            )
            db.printAndSyncDao().insertAudit(
                AuditEntryEntity(
                    auditId = UUID.randomUUID().toString(),
                    eventId = eventId,
                    actorName = actorName,
                    action = "EXPENSE_SAVED",
                    summary = "${expense.title} · Booked ${IndianFormatters.formatRupees(expense.bookedPaise)} / Paid ${IndianFormatters.formatRupees(expense.paidPaise)}",
                    createdAt = System.currentTimeMillis()
                )
            )
        }
    }

    suspend fun recordHandover(eventId: String, handover: HandoverEntity, actorName: String): Result<Unit> {
        return runCatching {
            val membership = db.membershipDao().getMembership(eventId, deviceIdentity.deviceId)
            PermissionGuard.requireOwner(membership, "record cash handover")
            db.accountingDao().insertHandover(handover)
            val apiKind = when (handover.direction) {
                "AUTHORISED_PAYOUT" -> "PAYOUT"
                "CASH_REFUND" -> "REFUND"
                else -> "HANDOVER"
            }
            queueCloudAccountingOp(
                eventId = eventId,
                opType = "CASH_MOVEMENT",
                recordId = handover.handoverId,
                payload = JSONObject().apply {
                    put("movement_id", handover.handoverId)
                    put("station", handover.stationCode.ifBlank { "A" })
                    put("kind", apiKind)
                    put("amount_paise", handover.amountPaise)
                    if (handover.note.isNotBlank()) put("notes", handover.note)
                }
            )
            db.printAndSyncDao().insertAudit(
                AuditEntryEntity(
                    auditId = UUID.randomUUID().toString(),
                    eventId = eventId,
                    actorName = actorName,
                    action = "CASH_HANDOVER",
                    summary = "Station ${handover.stationCode} ${handover.direction} ${IndianFormatters.formatRupees(handover.amountPaise)}",
                    createdAt = System.currentTimeMillis()
                )
            )
        }
    }

    suspend fun recordCashCount(eventId: String, cashCount: CashCountEntity, actorName: String): Result<Unit> {
        return runCatching {
            val membership = db.membershipDao().getMembership(eventId, deviceIdentity.deviceId)
            PermissionGuard.requireOwner(membership, "record denomination count")
            db.accountingDao().insertCashCount(cashCount)
            queueCloudAccountingOp(
                eventId = eventId,
                opType = "CASH_COUNT",
                recordId = cashCount.countId,
                payload = JSONObject().apply {
                    put("count_id", cashCount.countId)
                    put("station", cashCount.stationCode.ifBlank { "A" })
                    put("counted_paise", cashCount.totalCountedPaise)
                    put("expected_paise", cashCount.expectedPaise)
                    put(
                        "denominations",
                        JSONObject().apply {
                            put("500", cashCount.d500)
                            put("200", cashCount.d200)
                            put("100", cashCount.d100)
                            put("50", cashCount.d50)
                            put("20", cashCount.d20)
                            put("10", cashCount.d10)
                            put("coins_paise", cashCount.coinsPaise)
                        }
                    )
                    if (cashCount.reason.isNotBlank()) put("notes", cashCount.reason)
                }
            )
            db.printAndSyncDao().insertAudit(
                AuditEntryEntity(
                    auditId = UUID.randomUUID().toString(),
                    eventId = eventId,
                    actorName = actorName,
                    action = "CASH_COUNT",
                    summary = "Station ${cashCount.stationCode} counted ${IndianFormatters.formatRupees(cashCount.totalCountedPaise)} (variance ${IndianFormatters.formatRupees(cashCount.variancePaise)})",
                    createdAt = System.currentTimeMillis()
                )
            )
        }
    }

    // --- Planner Contract, Vendor Bills, Payments, Tasks ---

    suspend fun savePlannerContract(eventId: String, contract: PlannerContractEntity): Result<Unit> {
        return runCatching {
            val membership = db.membershipDao().getMembership(eventId, deviceIdentity.deviceId)
            PermissionGuard.requireCanManageAccounts(membership)
            db.accountingDao().upsertPlannerContract(contract)
            queueCloudAccountingOp(
                eventId = eventId,
                opType = "PLANNER_CONTRACT_UPSERT",
                recordId = contract.contractId,
                payload = JSONObject().apply {
                    put("client_name", contract.clientName)
                    put("fee_paise", contract.agreedFeePaise)
                    put("extras_paise", contract.approvedExtrasPaise)
                    put("discount_paise", contract.discountsPaise)
                    if (contract.clientPhone.isNotBlank()) put("client_phone", contract.clientPhone)
                    if (contract.notes.isNotBlank()) put("notes", contract.notes)
                }
            )
        }
    }

    suspend fun saveVendorBill(eventId: String, bill: VendorBillEntity): Result<Unit> {
        return runCatching {
            val membership = db.membershipDao().getMembership(eventId, deviceIdentity.deviceId)
            PermissionGuard.requireCanManageAccounts(membership)
            db.accountingDao().upsertVendorBill(bill)
            queueCloudAccountingOp(
                eventId = eventId,
                opType = "VENDOR_BILL_UPSERT",
                recordId = bill.billId,
                payload = JSONObject().apply {
                    put("bill_id", bill.billId)
                    put("vendor_id", "vnd_${bill.billId.take(12)}")
                    put("vendor_name", bill.vendorName)
                    put("approved_paise", bill.approvedBillPaise)
                    put("category", bill.category)
                    put("title", bill.vendorName)
                    if (bill.note.isNotBlank()) put("notes", bill.note)
                }
            )
        }
    }

    suspend fun savePlannerPayment(eventId: String, payment: PlannerPaymentEntity): Result<Unit> {
        return runCatching {
            val membership = db.membershipDao().getMembership(eventId, deviceIdentity.deviceId)
            PermissionGuard.requireCanManageAccounts(membership)
            db.accountingDao().upsertPlannerPayment(payment)
            val apiKind = if (payment.direction == "CLIENT_RECEIPT") "CLIENT" else "VENDOR"
            if (apiKind == "CLIENT" || !payment.vendorBillId.isNullOrBlank()) {
                queueCloudAccountingOp(
                    eventId = eventId,
                    opType = "PLANNER_PAYMENT_UPSERT",
                    recordId = payment.paymentId,
                    payload = JSONObject().apply {
                        put("payment_id", payment.paymentId)
                        put("kind", apiKind)
                        if (apiKind == "VENDOR") put("bill_id", payment.vendorBillId)
                        put("amount_paise", payment.amountPaise)
                        put("payment_status", payment.status)
                        put("payment_mode", payment.mode)
                        if (payment.settlementRef.isNotBlank()) put("reference_code", payment.settlementRef)
                        if (payment.note.isNotBlank()) put("notes", payment.note)
                    }
                )
            }
        }
    }

    suspend fun savePlannerTask(eventId: String, task: PlannerTaskEntity): Result<Unit> {
        return runCatching {
            val membership = db.membershipDao().getMembership(eventId, deviceIdentity.deviceId)
            PermissionGuard.requireCanManageAccounts(membership)
            db.accountingDao().upsertPlannerTask(task)
            queueCloudAccountingOp(
                eventId = eventId,
                opType = "PLANNER_TASK_UPSERT",
                recordId = task.taskId,
                payload = JSONObject().apply {
                    put("task_id", task.taskId)
                    put("title", task.title)
                    if (task.assignee.isNotBlank()) put("assignee_name", task.assignee)
                    put("status", if (task.isDone) "DONE" else "OPEN")
                }
            )
        }
    }

    // --- People & Private Given/Received ---

    suspend fun savePerson(eventId: String, person: PersonEntity): Result<Unit> {
        return runCatching {
            val membership = db.membershipDao().getMembership(eventId, deviceIdentity.deviceId)
            if (PermissionGuard.roleOf(membership) == null) {
                throw SecurityException("No active membership for this event.")
            }
            db.peopleDao().upsertPerson(
                person.copy(
                    normalizedName = IndianFormatters.normalizeSearchText(person.name),
                    normalizedTown = IndianFormatters.normalizeSearchText(person.town)
                )
            )
        }
    }

    suspend fun saveReciprocalGift(item: ReciprocalGiftEntity) {
        db.peopleDao().upsertReciprocalGift(
            item.copy(
                normalizedName = IndianFormatters.normalizeSearchText(item.personName),
                normalizedTown = IndianFormatters.normalizeSearchText(item.town)
            )
        )
    }

    // --- Team, Invitations, Revocation, Sync & Merge ---

    suspend fun createLocalInvitation(
        eventId: String,
        role: EventRole,
        stationCode: String,
        endpoint: String
    ): Result<InvitationEntity> {
        return runCatching {
            val membership = db.membershipDao().getMembership(eventId, deviceIdentity.deviceId)
            PermissionGuard.requireOwner(membership, "create team invitations")
            val event = db.eventDao().getEvent(eventId) ?: throw IllegalStateException("Event not found.")
            val activeMembers = db.membershipDao().getMembershipsOnce(eventId).filter { !it.isRevoked }
            val cleanStation = stationCode.trim().uppercase(Locale.US)
            if (role == EventRole.COUNTER_JOINER) {
                if (cleanStation.isBlank()) throw IllegalArgumentException("Station code (e.g. B, C) is required.")
                if (activeMembers.any { it.stationCode.equals(cleanStation, ignoreCase = true) }) {
                    throw IllegalArgumentException("Station $cleanStation is already assigned to an active device.")
                }
            }
            val now = System.currentTimeMillis()
            val secretBytes = ByteArray(12)
            random.nextBytes(secretBytes)
            val secret = secretBytes.joinToString("") { "%02x".format(it) }
            val verifyCode = (100000 + random.nextInt(900000)).toString()
            val invite = InvitationEntity(
                inviteId = UUID.randomUUID().toString(),
                eventId = eventId,
                humanEventId = event.humanId,
                role = role.name,
                stationCode = cleanStation,
                secretToken = secret,
                verificationCode = verifyCode,
                endpoint = endpoint,
                ownerFingerprint = deviceIdentity.keyFingerprint,
                expiresAt = now + 20 * 60 * 1000L, // 20 min single-use invite
                isUsed = false,
                createdAt = now
            )
            db.membershipDao().upsertInvitation(invite)
            invite
        }
    }

    suspend fun approveJoinRequest(
        inviteId: String,
        joinerDeviceId: String,
        joinerDisplayName: String,
        ownerActorName: String
    ): Result<EventMembershipEntity> {
        return runCatching {
            db.withTransaction {
                val invite = db.membershipDao().getInvitation(inviteId)
                    ?: throw IllegalStateException("Invitation not found.")
                if (invite.isUsed) throw IllegalStateException("Invitation already used (replay rejected).")
                if (System.currentTimeMillis() > invite.expiresAt) {
                    throw IllegalStateException("Invitation expired.")
                }
                val ownerMem = db.membershipDao().getMembership(invite.eventId, deviceIdentity.deviceId)
                PermissionGuard.requireOwner(ownerMem, "approve join request")

                val existing = db.membershipDao().getMembership(invite.eventId, joinerDeviceId)
                val nextVer = (existing?.membershipVersion ?: 0) + 1
                val now = System.currentTimeMillis()
                val sig = DeviceIdentityProvider.sha256Hex(
                    "${invite.eventId}:$joinerDeviceId:${invite.role}:${invite.stationCode}:$nextVer:${deviceIdentity.deviceSecretHex}"
                )
                val newMember = EventMembershipEntity(
                    membershipId = existing?.membershipId ?: UUID.randomUUID().toString(),
                    eventId = invite.eventId,
                    deviceId = joinerDeviceId,
                    displayName = joinerDisplayName.ifBlank { "Counter Staff" },
                    role = invite.role,
                    stationCode = invite.stationCode,
                    nextSequence = existing?.nextSequence ?: 1,
                    membershipVersion = nextVer,
                    isRevoked = false,
                    roleGrantSignature = sig,
                    lastAckAt = now,
                    createdAt = existing?.createdAt ?: now
                )
                db.membershipDao().upsertMembership(newMember)
                db.membershipDao().updateInvitation(invite.copy(isUsed = true))
                db.printAndSyncDao().insertAudit(
                    AuditEntryEntity(
                        auditId = UUID.randomUUID().toString(),
                        eventId = invite.eventId,
                        actorName = ownerActorName,
                        action = "MEMBER_APPROVED",
                        summary = "Approved ${newMember.displayName} as ${newMember.role} (Station ${newMember.stationCode})",
                        createdAt = now
                    )
                )
                newMember
            }
        }
    }

    /**
     * Persists a joined event & scoped membership grant on the Joiner's device after Owner approval.
     */
    suspend fun persistJoinedEventGrant(
        event: EventEntity,
        membership: EventMembershipEntity
    ) {
        db.withTransaction {
            db.eventDao().upsertEvent(event)
            db.membershipDao().upsertMembership(membership)
            if (db.printAndSyncDao().getTemplatesOnce(event.eventId).isEmpty()) {
                seedDefaultTemplatesForEvent(event)
            }
        }
    }

    suspend fun revokeMember(eventId: String, targetDeviceId: String, actorName: String): Result<Unit> {
        return runCatching {
            val ownerMem = db.membershipDao().getMembership(eventId, deviceIdentity.deviceId)
            PermissionGuard.requireOwner(ownerMem, "revoke device access")
            val target = db.membershipDao().getMembership(eventId, targetDeviceId)
                ?: throw IllegalStateException("Member not found.")
            if (target.role == EventRole.OWNER.name) {
                throw IllegalArgumentException("Cannot revoke the event Owner.")
            }
            db.membershipDao().updateMembership(
                target.copy(isRevoked = true, membershipVersion = target.membershipVersion + 1)
            )
            db.printAndSyncDao().insertAudit(
                AuditEntryEntity(
                    auditId = UUID.randomUUID().toString(),
                    eventId = eventId,
                    actorName = actorName,
                    action = "MEMBER_REVOKED",
                    summary = "Revoked ${target.displayName} (Station ${target.stationCode}). Late offline operations will be quarantined.",
                    createdAt = System.currentTimeMillis()
                )
            )
        }
    }

    /**
     * Owner applies incoming signed operations from a Counter device (over Wi-Fi or encrypted file).
     * - Deduplicates by operationUuid (re-sending 50 ops twice produces exactly 50 entries, T07!).
     * - Quarantines late operations from revoked devices into NEEDS_REVIEW (T08!).
     */
    suspend fun ingestIncomingOperations(
        eventId: String,
        sourceDeviceId: String,
        operationsJson: JSONArray
    ): Result<Pair<List<String>, List<String>>> {
        return runCatching {
            val ownerMem = db.membershipDao().getMembership(eventId, deviceIdentity.deviceId)
            PermissionGuard.requireOwner(ownerMem, "receive synced operations")
            val senderMembership = db.membershipDao().getMembership(eventId, sourceDeviceId)
                ?: throw SecurityException("Unknown device $sourceDeviceId is not a member of this event.")

            val ackedOpUuids = mutableListOf<String>()
            val quarantinedOpUuids = mutableListOf<String>()
            val now = System.currentTimeMillis()

            db.withTransaction {
                for (i in 0 until operationsJson.length()) {
                    val obj = operationsJson.getJSONObject(i)
                    val opUuid = obj.getString("operationUuid")
                    val payloadJson = obj.getString("payloadJson")
                    val payloadHash = obj.getString("payloadHash")
                    val computedHash = DeviceIdentityProvider.sha256Hex(payloadJson)
                    if (computedHash != payloadHash) continue // reject tampered payload

                    // Deduplicate: if already applied or quarantined, return ACK cleanly
                    val existingOp = db.printAndSyncDao().getSyncOperation(opUuid)
                    if (existingOp != null) {
                        if (existingOp.status == "APPLIED") ackedOpUuids.add(opUuid)
                        else if (existingOp.status == "QUARANTINED") quarantinedOpUuids.add(opUuid)
                        continue
                    }

                    val stationCode = obj.getString("stationCode")
                    val stationSeq = obj.getInt("stationSequence")
                    val recordId = obj.getString("recordId")
                    val opType = obj.getString("opType")
                    val memVer = obj.optInt("membershipVersion", 1)

                    if (senderMembership.isRevoked) {
                        // T08: Quarantine late offline operations for owner review!
                        db.printAndSyncDao().insertSyncOperationIgnore(
                            SyncOperationEntity(
                                operationUuid = opUuid,
                                eventId = eventId,
                                membershipVersion = memVer,
                                stationCode = stationCode,
                                stationSequence = stationSeq,
                                recordId = recordId,
                                opType = opType,
                                payloadJson = payloadJson,
                                payloadHash = payloadHash,
                                status = "QUARANTINED",
                                sourceDeviceId = sourceDeviceId,
                                createdAt = now
                            )
                        )
                        applyGiftPayloadInternal(eventId, payloadJson, syncStatus = "NEEDS_REVIEW", ownerReceiptTime = now)
                        quarantinedOpUuids.add(opUuid)
                    } else {
                        db.printAndSyncDao().insertSyncOperationIgnore(
                            SyncOperationEntity(
                                operationUuid = opUuid,
                                eventId = eventId,
                                membershipVersion = memVer,
                                stationCode = stationCode,
                                stationSequence = stationSeq,
                                recordId = recordId,
                                opType = opType,
                                payloadJson = payloadJson,
                                payloadHash = payloadHash,
                                status = "APPLIED",
                                sourceDeviceId = sourceDeviceId,
                                createdAt = now
                            )
                        )
                        applyGiftPayloadInternal(eventId, payloadJson, syncStatus = "RECEIVED_BY_OWNER", ownerReceiptTime = now)
                        ackedOpUuids.add(opUuid)
                    }
                }
                db.membershipDao().updateMembership(senderMembership.copy(lastAckAt = now))
                val ev = db.eventDao().getEvent(eventId)
                if (ev != null) {
                    db.eventDao().updateEvent(ev.copy(lastTransferAt = now, lastOwnerAckAt = now))
                }
            }
            ackedOpUuids to quarantinedOpUuids
        }
    }

    suspend fun resolveQuarantinedOperation(eventId: String, operationUuid: String, approve: Boolean, actorName: String): Result<Unit> {
        return runCatching {
            val ownerMem = db.membershipDao().getMembership(eventId, deviceIdentity.deviceId)
            PermissionGuard.requireOwner(ownerMem, "review quarantined operations")
            db.withTransaction {
                val op = db.printAndSyncDao().getSyncOperation(operationUuid)
                    ?: throw IllegalStateException("Operation not found.")
                val gift = db.giftDao().getGiftByOperationUuid(operationUuid)
                if (approve) {
                    db.printAndSyncDao().updateSyncOperation(op.copy(status = "APPLIED"))
                    if (gift != null) {
                        db.giftDao().updateGift(gift.copy(syncStatus = "RECEIVED_BY_OWNER"))
                    }
                } else {
                    db.printAndSyncDao().updateSyncOperation(op.copy(status = "REJECTED"))
                    if (gift != null) {
                        db.giftDao().updateGift(gift.copy(isReversed = true, correctionReason = "Rejected revoked device sync"))
                    }
                }
                db.printAndSyncDao().insertAudit(
                    AuditEntryEntity(
                        auditId = UUID.randomUUID().toString(),
                        eventId = eventId,
                        actorName = actorName,
                        action = if (approve) "QUARANTINE_APPROVED" else "QUARANTINE_REJECTED",
                        summary = "${if (approve) "Approved" else "Rejected"} late entry ${gift?.receiptNumber ?: op.recordId}",
                        createdAt = System.currentTimeMillis()
                    )
                )
            }
        }
    }

    suspend fun markOutboundOperationsAcknowledged(eventId: String, ackedOpUuids: List<String>, quarantinedOpUuids: List<String>) {
        val now = System.currentTimeMillis()
        db.withTransaction {
            ackedOpUuids.forEach { uuid ->
                val op = db.printAndSyncDao().getSyncOperation(uuid)
                if (op != null) db.printAndSyncDao().updateSyncOperation(op.copy(status = "ACKNOWLEDGED"))
                val gift = db.giftDao().getGiftByOperationUuid(uuid)
                if (gift != null) {
                    db.giftDao().updateGift(gift.copy(syncStatus = "RECEIVED_BY_OWNER", ownerReceiptTimeMillis = now))
                }
            }
            quarantinedOpUuids.forEach { uuid ->
                val op = db.printAndSyncDao().getSyncOperation(uuid)
                if (op != null) db.printAndSyncDao().updateSyncOperation(op.copy(status = "QUARANTINED"))
                val gift = db.giftDao().getGiftByOperationUuid(uuid)
                if (gift != null) {
                    db.giftDao().updateGift(gift.copy(syncStatus = "NEEDS_REVIEW"))
                }
            }
            val ev = db.eventDao().getEvent(eventId)
            if (ev != null) {
                db.eventDao().updateEvent(ev.copy(lastTransferAt = now, lastOwnerAckAt = now))
            }
        }
    }

    private suspend fun applyGiftPayloadInternal(
        eventId: String,
        payloadJson: String,
        syncStatus: String,
        ownerReceiptTime: Long
    ) {
        val obj = JSONObject(payloadJson)
        val giftId = obj.getString("giftId")
        val existing = db.giftDao().getGift(giftId)
        if (existing != null) return

        val reversesId = obj.optString("reversesGiftId").ifBlank { null }
        if (reversesId != null) {
            val orig = db.giftDao().getGift(reversesId)
            if (orig != null) {
                db.giftDao().updateGift(
                    orig.copy(
                        isReversed = true,
                        reversedByGiftId = giftId,
                        correctionReason = obj.optString("correctionReason", "Corrected by station")
                    )
                )
            }
        }

        val gift = GiftEntity(
            giftId = giftId,
            eventId = eventId,
            submissionId = obj.getString("submissionId"),
            operationUuid = obj.getString("operationUuid"),
            stationCode = obj.getString("stationCode"),
            stationSequence = obj.getInt("stationSequence"),
            receiptNumber = obj.getString("receiptNumber"),
            sessionName = obj.optString("sessionName", "Morning"),
            side = obj.optString("side", ""),
            guestName = obj.getString("guestName"),
            normalizedGuestName = IndianFormatters.normalizeSearchText(obj.getString("guestName")),
            town = obj.optString("town", ""),
            normalizedTown = IndianFormatters.normalizeSearchText(obj.optString("town", "")),
            phone = obj.optString("phone", ""),
            isAnonymous = obj.optBoolean("isAnonymous", false),
            intermediary = obj.optString("intermediary", ""),
            occasionNote = obj.optString("occasionNote", ""),
            syncStatus = syncStatus,
            isReversed = false,
            reversesGiftId = reversesId,
            correctionReason = obj.optString("correctionReason").ifBlank { null },
            operatorName = obj.optString("operatorName", "Staff"),
            operatorDeviceId = obj.optString("operatorDeviceId", ""),
            sourceTimeMillis = obj.getLong("sourceTimeMillis"),
            ownerReceiptTimeMillis = ownerReceiptTime
        )
        db.giftDao().insertGift(gift)

        val linesArr = obj.getJSONArray("lines")
        val lines = mutableListOf<GiftLineEntity>()
        for (j in 0 until linesArr.length()) {
            val lo = linesArr.getJSONObject(j)
            lines.add(
                GiftLineEntity(
                    lineId = lo.getString("lineId"),
                    giftId = giftId,
                    eventId = eventId,
                    lineType = lo.getString("lineType"),
                    amountPaise = lo.optLong("amountPaise", 0L),
                    paymentStatus = lo.optString("paymentStatus", "CONFIRMED"),
                    weightMg = lo.optLong("weightMg", 0L),
                    weightUnit = lo.optString("weightUnit", "g"),
                    itemDescription = lo.optString("itemDescription", ""),
                    quantity = lo.optInt("quantity", 1),
                    estimatedValuePaise = lo.optLong("estimatedValuePaise", 0L),
                    referenceNo = lo.optString("referenceNo", "")
                )
            )
        }
        db.giftDao().insertGiftLines(lines)
    }

    fun serializeGiftPayload(
        gift: GiftEntity,
        lines: List<GiftLineEntity>,
        reversesOriginalId: String? = gift.reversesGiftId
    ): String {
        val arr = JSONArray()
        lines.forEach { l ->
            arr.put(JSONObject().apply {
                put("lineId", l.lineId)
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
        return JSONObject().apply {
            put("giftId", gift.giftId)
            put("submissionId", gift.submissionId)
            put("operationUuid", gift.operationUuid)
            put("stationCode", gift.stationCode)
            put("stationSequence", gift.stationSequence)
            put("receiptNumber", gift.receiptNumber)
            put("sessionName", gift.sessionName)
            put("side", gift.side)
            put("personId", gift.personId ?: "")
            put("guestName", gift.guestName)
            put("town", gift.town)
            put("phone", gift.phone)
            put("isAnonymous", gift.isAnonymous)
            put("intermediary", gift.intermediary)
            put("occasionNote", gift.occasionNote)
            put("reversesGiftId", reversesOriginalId ?: "")
            put("correctionReason", gift.correctionReason ?: "")
            put("operatorName", gift.operatorName)
            put("operatorDeviceId", gift.operatorDeviceId)
            put("sourceTimeMillis", gift.sourceTimeMillis)
            put("lines", arr)
        }.toString()
    }

    // --- Close / Reopen / Settings ---

    suspend fun toggleFreezeIntake(eventId: String, freeze: Boolean, actorName: String): Result<Unit> {
        return runCatching {
            val ownerMem = db.membershipDao().getMembership(eventId, deviceIdentity.deviceId)
            PermissionGuard.requireOwner(ownerMem, "freeze counter intake")
            val ev = db.eventDao().getEvent(eventId) ?: throw IllegalStateException("Event not found.")
            db.eventDao().updateEvent(ev.copy(intakeFrozen = freeze))
            db.printAndSyncDao().insertAudit(
                AuditEntryEntity(
                    auditId = UUID.randomUUID().toString(),
                    eventId = eventId,
                    actorName = actorName,
                    action = if (freeze) "INTAKE_FROZEN" else "INTAKE_UNFROZEN",
                    summary = if (freeze) "Froze new counter intake for closing" else "Resumed counter intake",
                    createdAt = System.currentTimeMillis()
                )
            )
        }
    }

    suspend fun closeEvent(eventId: String, actorName: String): Result<Unit> {
        return runCatching {
            val ownerMem = db.membershipDao().getMembership(eventId, deviceIdentity.deviceId)
            PermissionGuard.requireOwner(ownerMem, "close event")
            val ev = db.eventDao().getEvent(eventId) ?: throw IllegalStateException("Event not found.")
            db.eventDao().updateEvent(ev.copy(isClosed = true, intakeFrozen = true))
            db.printAndSyncDao().insertAudit(
                AuditEntryEntity(
                    auditId = UUID.randomUUID().toString(),
                    eventId = eventId,
                    actorName = actorName,
                    action = "EVENT_CLOSED",
                    summary = "Closed event read-only at report v${ev.reportVersion}",
                    createdAt = System.currentTimeMillis()
                )
            )
        }
    }

    suspend fun reopenEvent(eventId: String, reason: String, actorName: String): Result<Unit> {
        return runCatching {
            if (reason.isBlank()) throw IllegalArgumentException("A reason is required to reopen a closed event.")
            val ownerMem = db.membershipDao().getMembership(eventId, deviceIdentity.deviceId)
            PermissionGuard.requireOwner(ownerMem, "reopen event")
            val ev = db.eventDao().getEvent(eventId) ?: throw IllegalStateException("Event not found.")
            val nextVersion = ev.reportVersion + 1
            db.eventDao().updateEvent(
                ev.copy(
                    isClosed = false,
                    intakeFrozen = false,
                    reportVersion = nextVersion,
                    closeReason = reason.trim()
                )
            )
            db.printAndSyncDao().insertAudit(
                AuditEntryEntity(
                    auditId = UUID.randomUUID().toString(),
                    eventId = eventId,
                    actorName = actorName,
                    action = "EVENT_REOPENED",
                    summary = "Reopened event (report v$nextVersion, no extra fee): $reason",
                    createdAt = System.currentTimeMillis()
                )
            )
        }
    }

    suspend fun updateSettings(transform: (AppSettingsEntity) -> AppSettingsEntity) {
        val current = db.printAndSyncDao().getSettingsOnce() ?: AppSettingsEntity()
        db.printAndSyncDao().upsertSettings(transform(current))
    }

    suspend fun deleteLocalEvent(eventId: String): Result<Unit> {
        return runCatching {
            val ev = db.eventDao().getEvent(eventId) ?: return@runCatching
            if (ev.isSample) throw IllegalArgumentException("Demo sample events cannot be deleted.")
            db.eventDao().deleteEvent(eventId)
        }
    }
}
