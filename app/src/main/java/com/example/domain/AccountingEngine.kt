package com.example.domain

import com.example.data.db.CashCountEntity
import com.example.data.db.ExpenseEntity
import com.example.data.db.GiftEntity
import com.example.data.db.GiftLineEntity
import com.example.data.db.HandoverEntity
import com.example.data.db.PlannerContractEntity
import com.example.data.db.PlannerPaymentEntity
import com.example.data.db.VendorBillEntity

/**
 * Pure accounting engine implementing Section 6 rules of the FunCol specification.
 * All monetary figures are signed 64-bit integer paise; metal weights are integer milligrams.
 */
data class StationCashSummary(
    val stationCode: String,
    val openingFloatPaise: Long,
    val confirmedCashPaise: Long,
    val cashRefundsPaise: Long,
    val acknowledgedHandoversPaise: Long,
    val authorisedCashPayoutsPaise: Long,
    val expectedCashPaise: Long,
    val lastCountedPaise: Long?,
    val variancePaise: Long?,
    val giftCount: Int,
    val maxSequence: Int,
    val missingSequences: List<Int>
)

data class FamilyAccountingSummary(
    val confirmedMonetaryGiftsPaise: Long,
    val pendingMonetaryGiftsPaise: Long,
    val confirmedCashPaise: Long,
    val confirmedDigitalPaise: Long,
    val goldWeightMg: Long,
    val silverWeightMg: Long,
    val articleCount: Int,
    val expensesBookedPaise: Long,
    val expensesPaidPaise: Long,
    val unpaidCommitmentsPaise: Long,
    val budgetPaise: Long,
    val budgetRemainingPaise: Long,
    val totalCashAwaitingHandoverPaise: Long,
    val familyNetCashFlowPaise: Long,
    val activeGiftCount: Int,
    val confirmedGiftCount: Int,
    val pendingGiftCount: Int,
    val isProvisional: Boolean,
    val stationSummaries: List<StationCashSummary>
)

data class VendorBillBalance(
    val bill: VendorBillEntity,
    val allocatedPaymentsPaise: Long,
    val outstandingPaise: Long
)

data class PlannerAccountingSummary(
    val clientName: String,
    val agreedFeePaise: Long,
    val approvedExtrasPaise: Long,
    val discountsPaise: Long,
    val netClientReceiptsPaise: Long,
    val clientDuePaise: Long,
    val totalApprovedVendorBillsPaise: Long,
    val totalVendorCreditNotesPaise: Long,
    val totalAllocatedVendorPaymentsPaise: Long,
    val unallocatedVendorAdvancesPaise: Long,
    val totalVendorOutstandingPaise: Long,
    val otherProjectPaymentsPaise: Long,
    val plannerProjectCashFlowPaise: Long,
    val vendorBalances: List<VendorBillBalance>
)

object AccountingEngine {
    private val MONETARY_TYPES = setOf("CASH", "UPI", "BANK", "CHEQUE")

    fun computeFamilySummary(
        budgetPaise: Long,
        gifts: List<GiftEntity>,
        lines: List<GiftLineEntity>,
        expenses: List<ExpenseEntity>,
        handovers: List<HandoverEntity>,
        cashCounts: List<CashCountEntity>,
        stationOpeningFloats: Map<String, Long>,
        otherExternalReceiptsPaise: Long = 0L,
        hasUnacknowledgedStations: Boolean = false
    ): FamilyAccountingSummary {
        val activeGifts = gifts.filter { !it.isReversed && it.syncStatus != "NEEDS_REVIEW" }
        val activeGiftMap = activeGifts.associateBy { it.giftId }

        var confirmedMonetary = 0L
        var pendingMonetary = 0L
        var confirmedCash = 0L
        var confirmedDigital = 0L
        var goldMg = 0L
        var silverMg = 0L
        var articleCount = 0

        val stationCashMap = mutableMapOf<String, Long>()
        val stationSequences = mutableMapOf<String, MutableList<Int>>()
        val confirmedGiftIds = mutableSetOf<String>()
        val pendingGiftIds = mutableSetOf<String>()

        activeGifts.forEach { gift ->
            stationSequences.getOrPut(gift.stationCode) { mutableListOf() }.add(gift.stationSequence)
        }

        lines.forEach { line ->
            val parent = activeGiftMap[line.giftId] ?: return@forEach
            when (line.lineType) {
                "CASH" -> when (line.paymentStatus) {
                    "CONFIRMED" -> {
                        confirmedMonetary += line.amountPaise
                        confirmedCash += line.amountPaise
                        confirmedGiftIds.add(parent.giftId)
                        stationCashMap[parent.stationCode] =
                            (stationCashMap[parent.stationCode] ?: 0L) + line.amountPaise
                    }
                    "PENDING" -> {
                        pendingMonetary += line.amountPaise
                        pendingGiftIds.add(parent.giftId)
                    }
                }
                "UPI", "BANK", "CHEQUE" -> when (line.paymentStatus) {
                    "CONFIRMED" -> {
                        confirmedMonetary += line.amountPaise
                        confirmedDigital += line.amountPaise
                        confirmedGiftIds.add(parent.giftId)
                    }
                    "PENDING" -> {
                        pendingMonetary += line.amountPaise
                        pendingGiftIds.add(parent.giftId)
                    }
                }
                "GOLD" -> {
                    goldMg += line.weightMg
                    confirmedGiftIds.add(parent.giftId)
                }
                "SILVER" -> {
                    silverMg += line.weightMg
                    confirmedGiftIds.add(parent.giftId)
                }
                "ARTICLE" -> {
                    articleCount += line.quantity.coerceAtLeast(1)
                    confirmedGiftIds.add(parent.giftId)
                }
            }
        }

        val allStations = (stationOpeningFloats.keys + stationCashMap.keys + stationSequences.keys + handovers.map { it.stationCode })
            .filter { it.isNotBlank() }
            .distinct()
            .sorted()

        val stationSummaries = allStations.map { code ->
            val openingFloat = stationOpeningFloats[code] ?: 0L
            val cashIn = stationCashMap[code] ?: 0L
            val stationHandovers = handovers.filter { it.stationCode == code }
            val refunds = stationHandovers
                .filter { it.direction == "CASH_REFUND" && it.payerConfirmed && it.receiverConfirmed }
                .sumOf { it.amountPaise }
            val ackHandovers = stationHandovers
                .filter { it.direction == "TO_OWNER" && it.payerConfirmed && it.receiverConfirmed }
                .sumOf { it.amountPaise }
            val cashPayouts = stationHandovers
                .filter { it.direction == "AUTHORISED_PAYOUT" && it.payerConfirmed && it.receiverConfirmed }
                .sumOf { it.amountPaise }
            val expected = openingFloat + cashIn - refunds - ackHandovers - cashPayouts
            val latestCount = cashCounts
                .filter { it.stationCode == code }
                .maxByOrNull { it.createdAt }
            val variance = latestCount?.let { it.totalCountedPaise - expected }
            val seqs = (stationSequences[code] ?: emptyList()).distinct().sorted()
            val maxSeq = seqs.maxOrNull() ?: 0
            val missing = if (maxSeq > 0) (1..maxSeq).filter { it !in seqs } else emptyList()
            StationCashSummary(
                stationCode = code,
                openingFloatPaise = openingFloat,
                confirmedCashPaise = cashIn,
                cashRefundsPaise = refunds,
                acknowledgedHandoversPaise = ackHandovers,
                authorisedCashPayoutsPaise = cashPayouts,
                expectedCashPaise = expected,
                lastCountedPaise = latestCount?.totalCountedPaise,
                variancePaise = variance,
                giftCount = seqs.size,
                maxSequence = maxSeq,
                missingSequences = missing
            )
        }

        val expensesBooked = expenses.sumOf { maxOf(it.bookedPaise, it.paidPaise) }
        val expensesPaid = expenses.sumOf { it.paidPaise }
        val unpaidCommitments = expenses.sumOf { (it.bookedPaise - it.paidPaise).coerceAtLeast(0L) }
        val budgetRemaining = budgetPaise - expensesBooked
        // Family cash flow = confirmed monetary gifts + other external receipts - family payments
        // Excludes internal handovers between family counters per spec section 6!
        val familyNetFlow = confirmedMonetary + otherExternalReceiptsPaise - expensesPaid
        val awaitingHandover = stationSummaries.sumOf { it.expectedCashPaise.coerceAtLeast(0L) }

        val anyPendingReview = gifts.any { it.syncStatus == "NEEDS_REVIEW" || it.syncStatus == "WAITING_TO_SEND" }

        return FamilyAccountingSummary(
            confirmedMonetaryGiftsPaise = confirmedMonetary,
            pendingMonetaryGiftsPaise = pendingMonetary,
            confirmedCashPaise = confirmedCash,
            confirmedDigitalPaise = confirmedDigital,
            goldWeightMg = goldMg,
            silverWeightMg = silverMg,
            articleCount = articleCount,
            expensesBookedPaise = expensesBooked,
            expensesPaidPaise = expensesPaid,
            unpaidCommitmentsPaise = unpaidCommitments,
            budgetPaise = budgetPaise,
            budgetRemainingPaise = budgetRemaining,
            totalCashAwaitingHandoverPaise = awaitingHandover,
            familyNetCashFlowPaise = familyNetFlow,
            activeGiftCount = activeGifts.size,
            confirmedGiftCount = confirmedGiftIds.size,
            pendingGiftCount = pendingGiftIds.size,
            isProvisional = hasUnacknowledgedStations || anyPendingReview,
            stationSummaries = stationSummaries
        )
    }

    fun computePlannerSummary(
        contract: PlannerContractEntity?,
        bills: List<VendorBillEntity>,
        payments: List<PlannerPaymentEntity>
    ): PlannerAccountingSummary {
        val agreed = contract?.agreedFeePaise ?: 0L
        val extras = contract?.approvedExtrasPaise ?: 0L
        val discounts = contract?.discountsPaise ?: 0L

        val confirmedPayments = payments.filter { it.status == "CONFIRMED" }
        val netClientReceipts = confirmedPayments
            .filter { it.direction == "CLIENT_RECEIPT" }
            .sumOf { it.amountPaise }
        // Planner client due = agreed fee + approved extras - discounts - net client payments
        val clientDue = agreed + extras - discounts - netClientReceipts

        val vendorPayments = confirmedPayments.filter { it.direction == "VENDOR_PAYMENT" }
        val allocatedByBill = vendorPayments
            .filter { !it.vendorBillId.isNullOrBlank() }
            .groupBy { it.vendorBillId!! }
            .mapValues { (_, list) -> list.sumOf { it.amountPaise } }

        val billBalances = bills.map { bill ->
            val allocated = allocatedByBill[bill.billId] ?: 0L
            // Vendor outstanding = approved vendor bills - credit notes - net payments allocated to those bills
            val outstanding = bill.approvedBillPaise - bill.creditNotesPaise - allocated
            VendorBillBalance(
                bill = bill,
                allocatedPaymentsPaise = allocated,
                outstandingPaise = outstanding
            )
        }

        val unallocatedAdvances = vendorPayments
            .filter { it.vendorBillId.isNullOrBlank() }
            .sumOf { it.amountPaise }
        val totalVendorPayments = vendorPayments.sumOf { it.amountPaise }
        val otherProjectPayments = confirmedPayments
            .filter { it.direction == "OTHER_PROJECT_PAYMENT" }
            .sumOf { it.amountPaise }

        // Planner project cash flow = net client receipts - vendor payments - other project payments
        val projectCashFlow = netClientReceipts - totalVendorPayments - otherProjectPayments

        return PlannerAccountingSummary(
            clientName = contract?.clientName ?: "Client",
            agreedFeePaise = agreed,
            approvedExtrasPaise = extras,
            discountsPaise = discounts,
            netClientReceiptsPaise = netClientReceipts,
            clientDuePaise = clientDue,
            totalApprovedVendorBillsPaise = bills.sumOf { it.approvedBillPaise },
            totalVendorCreditNotesPaise = bills.sumOf { it.creditNotesPaise },
            totalAllocatedVendorPaymentsPaise = billBalances.sumOf { it.allocatedPaymentsPaise },
            unallocatedVendorAdvancesPaise = unallocatedAdvances,
            totalVendorOutstandingPaise = billBalances.sumOf { it.outstandingPaise },
            otherProjectPaymentsPaise = otherProjectPayments,
            plannerProjectCashFlowPaise = projectCashFlow,
            vendorBalances = billBalances
        )
    }

    fun isMonetaryLine(lineType: String): Boolean = lineType in MONETARY_TYPES
}
