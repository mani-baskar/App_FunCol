package com.example.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        EventEntity::class,
        DraftEntitlementEntity::class,
        EventMembershipEntity::class,
        InvitationEntity::class,
        PersonEntity::class,
        ReciprocalGiftEntity::class,
        GiftEntity::class,
        GiftLineEntity::class,
        ExpenseEntity::class,
        HandoverEntity::class,
        CashCountEntity::class,
        PlannerContractEntity::class,
        VendorBillEntity::class,
        PlannerPaymentEntity::class,
        PlannerTaskEntity::class,
        TemplateVersionEntity::class,
        PrinterProfileEntity::class,
        PrintJobEntity::class,
        SyncOperationEntity::class,
        AuditEntryEntity::class,
        AppSettingsEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class FunColDatabase : RoomDatabase() {
    abstract fun eventDao(): EventDao
    abstract fun membershipDao(): MembershipDao
    abstract fun giftDao(): GiftDao
    abstract fun peopleDao(): PeopleDao
    abstract fun accountingDao(): AccountingDao
    abstract fun printAndSyncDao(): PrintAndSyncDao

    companion object {
        @Volatile
        private var INSTANCE: FunColDatabase? = null

        fun getInstance(context: Context): FunColDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    FunColDatabase::class.java,
                    "funcol_ledger.db"
                )
                    // Destructive migration explicitly disabled per spec section 9.
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
