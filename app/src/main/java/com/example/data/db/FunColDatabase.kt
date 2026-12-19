package com.example.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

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
    version = 2,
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
        /**
         * Non-destructive migration preserving 100% of existing local Room data
         * when upgrading from offline demo v1 to commercial cloud-ready v2.
         */
        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE events ADD COLUMN cloudEventId TEXT")
                db.execSQL("ALTER TABLE events ADD COLUMN cloudOrderId TEXT")
                db.execSQL("ALTER TABLE events ADD COLUMN cloudSyncCursor INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE events ADD COLUMN isCloudBacked INTEGER NOT NULL DEFAULT 0")

                db.execSQL("ALTER TABLE sync_operations ADD COLUMN cloudStatus TEXT NOT NULL DEFAULT 'LOCAL_ONLY'")
                db.execSQL("ALTER TABLE sync_operations ADD COLUMN cloudSeq INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE sync_operations ADD COLUMN retryCount INTEGER NOT NULL DEFAULT 0")
            }
        }

        @Volatile
        private var INSTANCE: FunColDatabase? = null

        fun getInstance(context: Context): FunColDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    FunColDatabase::class.java,
                    "funcol_ledger.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    // Destructive migration remains strictly disabled to never lose financial entries.
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
