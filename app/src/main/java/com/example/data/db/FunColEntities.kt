package com.example.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "events",
    indices = [
        Index(value = ["humanId"], unique = true),
        Index(value = ["eventDate"])
    ]
)
data class EventEntity(
    @PrimaryKey val eventId: String,
    val humanId: String,
    val name: String,
    val eventType: String,
    val eventDate: String,
    val venue: String = "",
    val hostNames: String = "",
    val sidesCsv: String = "Bride,Groom",
    val sessionsCsv: String = "Morning,Reception",
    val defaultPaymentMode: String = "CASH",
    val clientName: String = "",
    val budgetPaise: Long = 0L,
    val receiptLanguage: String = "en",
    val photoPath: String? = null,
    val isSample: Boolean = false,
    val isClosed: Boolean = false,
    val intakeFrozen: Boolean = false,
    val reportVersion: Int = 1,
    val closeReason: String? = null,
    val ownerDeviceId: String,
    val ownerKeyFingerprint: String,
    val createdByProfile: String,
    val createdAt: Long,
    val lastTransferAt: Long = 0L,
    val lastBackupAt: Long = 0L,
    val lastOwnerAckAt: Long = 0L,
    val cloudEventId: String? = null,
    val cloudOrderId: String? = null,
    val cloudSyncCursor: Long = 0L,
    val isCloudBacked: Boolean = false
)

@Entity(
    tableName = "draft_entitlements",
    indices = [Index(value = ["consumedEventId"], unique = true)]
)
data class DraftEntitlementEntity(
    @PrimaryKey val draftId: String,
    val profileType: String,
    val feeLabel: String,
    val status: String, // AVAILABLE, CONSUMED
    val consumedEventId: String? = null,
    val createdAt: Long
)

@Entity(
    tableName = "event_memberships",
    foreignKeys = [
        ForeignKey(
            entity = EventEntity::class,
            parentColumns = ["eventId"],
            childColumns = ["eventId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["eventId", "deviceId"], unique = true),
        Index(value = ["eventId", "stationCode"])
    ]
)
data class EventMembershipEntity(
    @PrimaryKey val membershipId: String,
    val eventId: String,
    val deviceId: String,
    val displayName: String,
    val role: String, // OWNER, INVITED_MANAGER, COUNTER_JOINER, VIEWER
    val stationCode: String, // A, B, C... or ""
    val nextSequence: Int = 1,
    val openingFloatPaise: Long = 0L,
    val membershipVersion: Int = 1,
    val isRevoked: Boolean = false,
    val roleGrantSignature: String = "",
    val lastAckAt: Long = 0L,
    val ownerHostHint: String = "",
    val createdAt: Long
)

@Entity(
    tableName = "invitations",
    foreignKeys = [
        ForeignKey(
            entity = EventEntity::class,
            parentColumns = ["eventId"],
            childColumns = ["eventId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["eventId"])]
)
data class InvitationEntity(
    @PrimaryKey val inviteId: String,
    val eventId: String,
    val humanEventId: String,
    val role: String,
    val stationCode: String,
    val secretToken: String,
    val verificationCode: String,
    val endpoint: String,
    val ownerFingerprint: String,
    val expiresAt: Long,
    val isUsed: Boolean = false,
    val createdAt: Long
)

@Entity(
    tableName = "people",
    foreignKeys = [
        ForeignKey(
            entity = EventEntity::class,
            parentColumns = ["eventId"],
            childColumns = ["eventId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["eventId", "normalizedName"]),
        Index(value = ["eventId", "normalizedTown"])
    ]
)
data class PersonEntity(
    @PrimaryKey val personId: String,
    val eventId: String,
    val name: String,
    val normalizedName: String,
    val town: String = "",
    val normalizedTown: String = "",
    val initials: String = "",
    val relationship: String = "",
    val household: String = "",
    val side: String = "",
    val phone: String = "",
    val roleTag: String = "GUEST", // GUEST, CLIENT, VENDOR, HELPER
    val contactLookupUri: String? = null,
    val notes: String = "",
    val createdAt: Long
)

@Entity(
    tableName = "reciprocal_gifts",
    indices = [Index(value = ["normalizedName", "normalizedTown"])]
)
data class ReciprocalGiftEntity(
    @PrimaryKey val recordId: String,
    val personName: String,
    val normalizedName: String,
    val town: String,
    val normalizedTown: String,
    val phone: String = "",
    val direction: String, // GIVEN, RECEIVED
    val occasionName: String,
    val eventDate: String,
    val amountPaise: Long,
    val itemSummary: String = "",
    val reminderDate: String = "",
    val notes: String = "",
    val createdAt: Long
)

@Entity(
    tableName = "gifts",
    foreignKeys = [
        ForeignKey(
            entity = EventEntity::class,
            parentColumns = ["eventId"],
            childColumns = ["eventId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["eventId", "stationCode", "stationSequence"], unique = true),
        Index(value = ["submissionId"], unique = true),
        Index(value = ["operationUuid"], unique = true),
        Index(value = ["eventId", "normalizedTown", "normalizedGuestName"]),
        Index(value = ["eventId", "sourceTimeMillis"])
    ]
)
data class GiftEntity(
    @PrimaryKey val giftId: String,
    val eventId: String,
    val submissionId: String,
    val operationUuid: String,
    val stationCode: String,
    val stationSequence: Int,
    val receiptNumber: String,
    val sessionName: String = "Morning",
    val side: String = "",
    val personId: String? = null,
    val guestName: String,
    val normalizedGuestName: String,
    val town: String = "",
    val normalizedTown: String = "",
    val phone: String = "",
    val isAnonymous: Boolean = false,
    val intermediary: String = "",
    val occasionNote: String = "",
    val syncStatus: String = "SAVED_HERE", // SAVED_HERE, WAITING_TO_SEND, RECEIVED_BY_OWNER, NEEDS_REVIEW
    val isReversed: Boolean = false,
    val reversesGiftId: String? = null,
    val reversedByGiftId: String? = null,
    val correctionReason: String? = null,
    val operatorName: String,
    val operatorDeviceId: String,
    val sourceTimeMillis: Long,
    val ownerReceiptTimeMillis: Long = 0L
)

@Entity(
    tableName = "gift_lines",
    foreignKeys = [
        ForeignKey(
            entity = GiftEntity::class,
            parentColumns = ["giftId"],
            childColumns = ["giftId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["giftId"]),
        Index(value = ["eventId", "lineType", "paymentStatus"])
    ]
)
data class GiftLineEntity(
    @PrimaryKey val lineId: String,
    val giftId: String,
    val eventId: String,
    val lineType: String, // CASH, UPI, BANK, CHEQUE, GOLD, SILVER, ARTICLE
    val amountPaise: Long = 0L,
    val paymentStatus: String = "CONFIRMED", // CONFIRMED, PENDING, RETURNED
    val weightMg: Long = 0L,
    val weightUnit: String = "g",
    val itemDescription: String = "",
    val quantity: Int = 1,
    val estimatedValuePaise: Long = 0L,
    val referenceNo: String = "",
    val photoPath: String? = null
)

@Entity(
    tableName = "expenses",
    foreignKeys = [
        ForeignKey(
            entity = EventEntity::class,
            parentColumns = ["eventId"],
            childColumns = ["eventId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["eventId", "category"])]
)
data class ExpenseEntity(
    @PrimaryKey val expenseId: String,
    val eventId: String,
    val category: String,
    val title: String,
    val vendorName: String,
    val vendorPhone: String = "",
    val bookedPaise: Long,
    val paidPaise: Long,
    val paymentMode: String = "BANK",
    val dueDate: String = "",
    val invoicePhotoPath: String? = null,
    val settlementRef: String = "",
    val notes: String = "",
    val createdAt: Long
)

@Entity(
    tableName = "handovers",
    foreignKeys = [
        ForeignKey(
            entity = EventEntity::class,
            parentColumns = ["eventId"],
            childColumns = ["eventId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["eventId", "stationCode"])]
)
data class HandoverEntity(
    @PrimaryKey val handoverId: String,
    val eventId: String,
    val stationCode: String,
    val direction: String, // TO_OWNER, AUTHORISED_PAYOUT, CASH_REFUND
    val amountPaise: Long,
    val payerName: String,
    val receiverName: String,
    val payerConfirmed: Boolean = true,
    val receiverConfirmed: Boolean = true,
    val note: String = "",
    val createdAt: Long
)

@Entity(
    tableName = "cash_counts",
    foreignKeys = [
        ForeignKey(
            entity = EventEntity::class,
            parentColumns = ["eventId"],
            childColumns = ["eventId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["eventId", "stationCode"])]
)
data class CashCountEntity(
    @PrimaryKey val countId: String,
    val eventId: String,
    val stationCode: String,
    val d500: Int = 0,
    val d200: Int = 0,
    val d100: Int = 0,
    val d50: Int = 0,
    val d20: Int = 0,
    val d10: Int = 0,
    val coinsPaise: Long = 0L,
    val customPaise: Long = 0L,
    val totalCountedPaise: Long,
    val expectedPaise: Long,
    val variancePaise: Long,
    val reason: String = "",
    val operatorName: String,
    val createdAt: Long
)

@Entity(
    tableName = "planner_contracts",
    foreignKeys = [
        ForeignKey(
            entity = EventEntity::class,
            parentColumns = ["eventId"],
            childColumns = ["eventId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["eventId"], unique = true)]
)
data class PlannerContractEntity(
    @PrimaryKey val contractId: String,
    val eventId: String,
    val clientName: String,
    val clientPhone: String = "",
    val agreedFeePaise: Long,
    val approvedExtrasPaise: Long = 0L,
    val discountsPaise: Long = 0L,
    val notes: String = ""
)

@Entity(
    tableName = "vendor_bills",
    foreignKeys = [
        ForeignKey(
            entity = EventEntity::class,
            parentColumns = ["eventId"],
            childColumns = ["eventId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["eventId"])]
)
data class VendorBillEntity(
    @PrimaryKey val billId: String,
    val eventId: String,
    val vendorName: String,
    val vendorPhone: String = "",
    val category: String,
    val approvedBillPaise: Long,
    val creditNotesPaise: Long = 0L,
    val dueDate: String = "",
    val note: String = "",
    val createdAt: Long
)

@Entity(
    tableName = "planner_payments",
    foreignKeys = [
        ForeignKey(
            entity = EventEntity::class,
            parentColumns = ["eventId"],
            childColumns = ["eventId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["eventId", "direction"])]
)
data class PlannerPaymentEntity(
    @PrimaryKey val paymentId: String,
    val eventId: String,
    val direction: String, // CLIENT_RECEIPT, VENDOR_PAYMENT, OTHER_PROJECT_PAYMENT
    val vendorBillId: String? = null,
    val counterpartyName: String,
    val counterpartyPhone: String = "",
    val amountPaise: Long,
    val mode: String = "BANK",
    val status: String = "CONFIRMED", // CONFIRMED, PENDING
    val settlementRef: String = "",
    val isMatchedWithFamily: Boolean = false,
    val note: String = "",
    val createdAt: Long
)

@Entity(
    tableName = "planner_tasks",
    foreignKeys = [
        ForeignKey(
            entity = EventEntity::class,
            parentColumns = ["eventId"],
            childColumns = ["eventId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["eventId"])]
)
data class PlannerTaskEntity(
    @PrimaryKey val taskId: String,
    val eventId: String,
    val title: String,
    val assignee: String = "",
    val dueTimeLabel: String = "",
    val isDone: Boolean = false,
    val createdAt: Long
)

@Entity(
    tableName = "template_versions",
    indices = [Index(value = ["eventId", "templateType"])]
)
data class TemplateVersionEntity(
    @PrimaryKey val templateId: String,
    val eventId: String,
    val templateType: String, // SERIAL_ONLY, KEEPSAKE, ACKNOWLEDGEMENT
    val title: String,
    val coupleNames: String = "Kavya & Arjun",
    val dateLine: String = "18 Dec 2026",
    val wishTamil: String = "உங்கள் அன்புக்கும் வாழ்த்துகளுக்கும் நன்றி!",
    val wishEnglish: String = "With love from our family",
    val showAmount: Boolean = false,
    val showQr: Boolean = false,
    val photoPath: String? = null,
    val ditherMode: String = "ATKINSON", // THRESHOLD, ORDERED, FLOYD_STEINBERG, ATKINSON
    val brightness: Float = 0.05f,
    val contrast: Float = 1.05f,
    val gamma: Float = 1.0f,
    val blackThreshold: Int = 135,
    val versionNumber: Int = 1,
    val updatedAt: Long
)

@Entity(tableName = "printer_profiles")
data class PrinterProfileEntity(
    @PrimaryKey val profileId: String,
    val name: String,
    val macAddress: String = "",
    val transport: String = "BLUETOOTH_SPP",
    val printableWidthDots: Int = 384,
    val density: Int = 2,
    val feedLines: Int = 4,
    val packetSize: Int = 256,
    val isDefault: Boolean = true
)

@Entity(
    tableName = "print_jobs",
    foreignKeys = [
        ForeignKey(
            entity = EventEntity::class,
            parentColumns = ["eventId"],
            childColumns = ["eventId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["eventId", "status"])]
)
data class PrintJobEntity(
    @PrimaryKey val jobId: String,
    val eventId: String,
    val giftId: String?,
    val receiptNumber: String,
    val templateType: String,
    val isCopy: Boolean = false,
    val status: String = "QUEUED", // QUEUED, SENDING, SENT, FAILED, OUTCOME_UNKNOWN
    val snapshotJson: String,
    val errorMessage: String? = null,
    val createdAt: Long,
    val updatedAt: Long
)

@Entity(
    tableName = "sync_operations",
    foreignKeys = [
        ForeignKey(
            entity = EventEntity::class,
            parentColumns = ["eventId"],
            childColumns = ["eventId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["eventId", "status"]),
        Index(value = ["eventId", "stationCode", "stationSequence"])
    ]
)
data class SyncOperationEntity(
    @PrimaryKey val operationUuid: String,
    val eventId: String,
    val membershipVersion: Int,
    val stationCode: String,
    val stationSequence: Int,
    val recordId: String,
    val baseVersion: Int = 0,
    val opType: String, // GIFT_CREATE, GIFT_CORRECT
    val payloadJson: String,
    val payloadHash: String,
    val status: String, // PENDING, ACKNOWLEDGED, QUARANTINED, APPLIED
    val sourceDeviceId: String,
    val createdAt: Long,
    val cloudStatus: String = "LOCAL_ONLY", // LOCAL_ONLY, PENDING, SYNCED, CONFLICT, QUARANTINED
    val cloudSeq: Long = 0L,
    val retryCount: Int = 0
)

@Entity(
    tableName = "audit_entries",
    foreignKeys = [
        ForeignKey(
            entity = EventEntity::class,
            parentColumns = ["eventId"],
            childColumns = ["eventId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["eventId", "createdAt"])]
)
data class AuditEntryEntity(
    @PrimaryKey val auditId: String,
    val eventId: String,
    val actorName: String,
    val action: String,
    val summary: String,
    val createdAt: Long
)

@Entity(tableName = "app_settings")
data class AppSettingsEntity(
    @PrimaryKey val id: Int = 1,
    val languageCode: String = "en",
    val giftTermCode: String = "gifts",
    val privacyScreenEnabled: Boolean = false,
    val defaultFamilyFeeLabel: String = "Pricing unset (pilot)",
    val defaultManagerFeeLabel: String = "Pricing unset (pilot)",
    val lastBackupAt: Long = 0L,
    val lastBackupSummary: String = "No backup yet"
)
