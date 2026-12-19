package com.example.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface EventDao {
    @Query("SELECT * FROM events ORDER BY isSample ASC, createdAt DESC")
    fun observeAllEvents(): Flow<List<EventEntity>>

    @Query("SELECT * FROM events WHERE eventId = :eventId LIMIT 1")
    fun observeEvent(eventId: String): Flow<EventEntity?>

    @Query("SELECT * FROM events WHERE eventId = :eventId LIMIT 1")
    suspend fun getEvent(eventId: String): EventEntity?

    @Query("SELECT * FROM events WHERE humanId = :humanId LIMIT 1")
    suspend fun getEventByHumanId(humanId: String): EventEntity?

    @Query("SELECT * FROM events")
    suspend fun getAllEventsOnce(): List<EventEntity>

    @Query("SELECT * FROM events WHERE isCloudBacked = 1 AND isSample = 0")
    suspend fun getCloudBackedEventsOnce(): List<EventEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertEvent(event: EventEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertEvent(event: EventEntity)

    @Update
    suspend fun updateEvent(event: EventEntity)

    @Query("DELETE FROM events WHERE eventId = :eventId")
    suspend fun deleteEvent(eventId: String)

    @Query("SELECT * FROM draft_entitlements WHERE status = 'AVAILABLE' AND profileType = :profileType ORDER BY createdAt DESC LIMIT 1")
    suspend fun getAvailableDraft(profileType: String): DraftEntitlementEntity?

    @Query("SELECT * FROM draft_entitlements WHERE status = 'AVAILABLE' ORDER BY createdAt DESC")
    fun observeAvailableDrafts(): Flow<List<DraftEntitlementEntity>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertDraft(draft: DraftEntitlementEntity)

    @Update
    suspend fun updateDraft(draft: DraftEntitlementEntity)
}

@Dao
interface MembershipDao {
    @Query("SELECT * FROM event_memberships WHERE eventId = :eventId ORDER BY createdAt ASC")
    fun observeMemberships(eventId: String): Flow<List<EventMembershipEntity>>

    @Query("SELECT * FROM event_memberships WHERE eventId = :eventId")
    suspend fun getMembershipsOnce(eventId: String): List<EventMembershipEntity>

    @Query("SELECT * FROM event_memberships WHERE deviceId = :deviceId")
    fun observeMembershipsForDevice(deviceId: String): Flow<List<EventMembershipEntity>>

    @Query("SELECT * FROM event_memberships WHERE eventId = :eventId AND deviceId = :deviceId LIMIT 1")
    suspend fun getMembership(eventId: String, deviceId: String): EventMembershipEntity?

    @Query("SELECT * FROM event_memberships WHERE eventId = :eventId AND deviceId = :deviceId LIMIT 1")
    fun observeMembership(eventId: String, deviceId: String): Flow<EventMembershipEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMembership(membership: EventMembershipEntity)

    @Update
    suspend fun updateMembership(membership: EventMembershipEntity)

    @Query("SELECT * FROM invitations WHERE eventId = :eventId ORDER BY createdAt DESC")
    fun observeInvitations(eventId: String): Flow<List<InvitationEntity>>

    @Query("SELECT * FROM invitations WHERE inviteId = :inviteId LIMIT 1")
    suspend fun getInvitation(inviteId: String): InvitationEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertInvitation(invite: InvitationEntity)

    @Update
    suspend fun updateInvitation(invite: InvitationEntity)
}

@Dao
interface GiftDao {
    @Query("SELECT * FROM gifts WHERE eventId = :eventId ORDER BY sourceTimeMillis DESC")
    fun observeGifts(eventId: String): Flow<List<GiftEntity>>

    @Query("SELECT * FROM gifts WHERE eventId = :eventId AND stationCode = :stationCode ORDER BY sourceTimeMillis DESC")
    fun observeStationGifts(eventId: String, stationCode: String): Flow<List<GiftEntity>>

    @Query("SELECT * FROM gifts WHERE eventId = :eventId")
    suspend fun getGiftsOnce(eventId: String): List<GiftEntity>

    @Query("SELECT * FROM gifts WHERE giftId = :giftId LIMIT 1")
    suspend fun getGift(giftId: String): GiftEntity?

    @Query("SELECT * FROM gifts WHERE submissionId = :submissionId LIMIT 1")
    suspend fun getGiftBySubmissionId(submissionId: String): GiftEntity?

    @Query("SELECT * FROM gifts WHERE operationUuid = :operationUuid LIMIT 1")
    suspend fun getGiftByOperationUuid(operationUuid: String): GiftEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertGift(gift: GiftEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertGift(gift: GiftEntity)

    @Update
    suspend fun updateGift(gift: GiftEntity)

    @Query("SELECT * FROM gift_lines WHERE eventId = :eventId")
    fun observeGiftLines(eventId: String): Flow<List<GiftLineEntity>>

    @Query("SELECT * FROM gift_lines WHERE eventId = :eventId")
    suspend fun getGiftLinesOnce(eventId: String): List<GiftLineEntity>

    @Query("SELECT * FROM gift_lines WHERE giftId = :giftId")
    suspend fun getLinesForGift(giftId: String): List<GiftLineEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGiftLines(lines: List<GiftLineEntity>)

    @Query("SELECT DISTINCT town FROM gifts WHERE eventId = :eventId AND town != '' ORDER BY sourceTimeMillis DESC LIMIT 12")
    fun observeRecentTowns(eventId: String): Flow<List<String>>
}

@Dao
interface PeopleDao {
    @Query("SELECT * FROM people WHERE eventId = :eventId ORDER BY name ASC")
    fun observePeople(eventId: String): Flow<List<PersonEntity>>

    @Query("SELECT * FROM people WHERE eventId = :eventId")
    suspend fun getPeopleOnce(eventId: String): List<PersonEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPerson(person: PersonEntity)

    @Query("SELECT * FROM reciprocal_gifts ORDER BY createdAt DESC")
    fun observeReciprocalGifts(): Flow<List<ReciprocalGiftEntity>>

    @Query("SELECT * FROM reciprocal_gifts")
    suspend fun getReciprocalGiftsOnce(): List<ReciprocalGiftEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertReciprocalGift(item: ReciprocalGiftEntity)
}

@Dao
interface AccountingDao {
    @Query("SELECT * FROM expenses WHERE eventId = :eventId ORDER BY createdAt DESC")
    fun observeExpenses(eventId: String): Flow<List<ExpenseEntity>>

    @Query("SELECT * FROM expenses WHERE eventId = :eventId")
    suspend fun getExpensesOnce(eventId: String): List<ExpenseEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertExpense(expense: ExpenseEntity)

    @Query("SELECT * FROM handovers WHERE eventId = :eventId ORDER BY createdAt DESC")
    fun observeHandovers(eventId: String): Flow<List<HandoverEntity>>

    @Query("SELECT * FROM handovers WHERE eventId = :eventId")
    suspend fun getHandoversOnce(eventId: String): List<HandoverEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHandover(handover: HandoverEntity)

    @Query("SELECT * FROM cash_counts WHERE eventId = :eventId ORDER BY createdAt DESC")
    fun observeCashCounts(eventId: String): Flow<List<CashCountEntity>>

    @Query("SELECT * FROM cash_counts WHERE eventId = :eventId")
    suspend fun getCashCountsOnce(eventId: String): List<CashCountEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCashCount(cashCount: CashCountEntity)

    @Query("SELECT * FROM planner_contracts WHERE eventId = :eventId LIMIT 1")
    fun observePlannerContract(eventId: String): Flow<PlannerContractEntity?>

    @Query("SELECT * FROM planner_contracts WHERE eventId = :eventId LIMIT 1")
    suspend fun getPlannerContractOnce(eventId: String): PlannerContractEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlannerContract(contract: PlannerContractEntity)

    @Query("SELECT * FROM vendor_bills WHERE eventId = :eventId ORDER BY createdAt DESC")
    fun observeVendorBills(eventId: String): Flow<List<VendorBillEntity>>

    @Query("SELECT * FROM vendor_bills WHERE eventId = :eventId")
    suspend fun getVendorBillsOnce(eventId: String): List<VendorBillEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertVendorBill(bill: VendorBillEntity)

    @Query("SELECT * FROM planner_payments WHERE eventId = :eventId ORDER BY createdAt DESC")
    fun observePlannerPayments(eventId: String): Flow<List<PlannerPaymentEntity>>

    @Query("SELECT * FROM planner_payments WHERE eventId = :eventId")
    suspend fun getPlannerPaymentsOnce(eventId: String): List<PlannerPaymentEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlannerPayment(payment: PlannerPaymentEntity)

    @Query("SELECT * FROM planner_tasks WHERE eventId = :eventId ORDER BY isDone ASC, createdAt DESC")
    fun observePlannerTasks(eventId: String): Flow<List<PlannerTaskEntity>>

    @Query("SELECT * FROM planner_tasks WHERE eventId = :eventId")
    suspend fun getPlannerTasksOnce(eventId: String): List<PlannerTaskEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlannerTask(task: PlannerTaskEntity)
}

@Dao
interface PrintAndSyncDao {
    @Query("SELECT * FROM template_versions WHERE eventId = :eventId ORDER BY templateType ASC")
    fun observeTemplates(eventId: String): Flow<List<TemplateVersionEntity>>

    @Query("SELECT * FROM template_versions WHERE eventId = :eventId")
    suspend fun getTemplatesOnce(eventId: String): List<TemplateVersionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTemplate(template: TemplateVersionEntity)

    @Query("SELECT * FROM printer_profiles ORDER BY isDefault DESC, name ASC")
    fun observePrinterProfiles(): Flow<List<PrinterProfileEntity>>

    @Query("SELECT * FROM printer_profiles")
    suspend fun getPrinterProfilesOnce(): List<PrinterProfileEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPrinterProfile(profile: PrinterProfileEntity)

    @Query("SELECT * FROM print_jobs WHERE eventId = :eventId ORDER BY createdAt DESC")
    fun observePrintJobs(eventId: String): Flow<List<PrintJobEntity>>

    @Query("SELECT * FROM print_jobs WHERE eventId = :eventId")
    suspend fun getPrintJobsOnce(eventId: String): List<PrintJobEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPrintJob(job: PrintJobEntity)

    @Query("SELECT * FROM sync_operations WHERE eventId = :eventId ORDER BY createdAt DESC")
    fun observeSyncOperations(eventId: String): Flow<List<SyncOperationEntity>>

    @Query("SELECT * FROM sync_operations WHERE eventId = :eventId AND status = :status ORDER BY createdAt ASC")
    suspend fun getSyncOperationsByStatus(eventId: String, status: String): List<SyncOperationEntity>

    @Query("SELECT * FROM sync_operations WHERE eventId = :eventId AND cloudStatus = 'PENDING' ORDER BY createdAt ASC LIMIT :limit")
    suspend fun getPendingCloudOperations(eventId: String, limit: Int = 100): List<SyncOperationEntity>

    @Query("SELECT COUNT(*) FROM sync_operations WHERE cloudStatus = 'PENDING'")
    fun observePendingCloudOpsCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM sync_operations WHERE eventId = :eventId AND cloudStatus = 'PENDING'")
    suspend fun countPendingCloudOperations(eventId: String): Int

    @Query("SELECT * FROM sync_operations WHERE operationUuid = :opUuid LIMIT 1")
    suspend fun getSyncOperation(opUuid: String): SyncOperationEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSyncOperationIgnore(op: SyncOperationEntity): Long

    @Update
    suspend fun updateSyncOperation(op: SyncOperationEntity)

    @Query("SELECT * FROM audit_entries WHERE eventId = :eventId ORDER BY createdAt DESC LIMIT 100")
    fun observeAuditEntries(eventId: String): Flow<List<AuditEntryEntity>>

    @Query("SELECT * FROM audit_entries WHERE eventId = :eventId")
    suspend fun getAuditEntriesOnce(eventId: String): List<AuditEntryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAudit(entry: AuditEntryEntity)

    @Query("SELECT * FROM app_settings WHERE id = 1 LIMIT 1")
    fun observeSettings(): Flow<AppSettingsEntity?>

    @Query("SELECT * FROM app_settings WHERE id = 1 LIMIT 1")
    suspend fun getSettingsOnce(): AppSettingsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSettings(settings: AppSettingsEntity)
}
