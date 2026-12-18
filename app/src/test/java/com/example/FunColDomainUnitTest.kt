package com.example

import com.example.core.format.BilingualGiftParser
import com.example.core.format.IndianFormatters
import com.example.data.db.CashCountEntity
import com.example.data.db.ExpenseEntity
import com.example.data.db.GiftEntity
import com.example.data.db.GiftLineEntity
import com.example.data.db.HandoverEntity
import com.example.data.db.PlannerContractEntity
import com.example.data.db.PlannerPaymentEntity
import com.example.data.db.VendorBillEntity
import com.example.domain.AccountingEngine
import com.example.identity.SessionManager
import com.example.identity.UserProfileType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests verifying FunCol Section 6 worked accounting examples (T09),
 * Section 3 auth/task-binding rules (T01/T02), Indian formatters, CSV formula escaping,
 * and Tamil/English spoken utterance parsing (T10).
 */
class FunColDomainUnitTest {

    @Test
    fun `T09 section 6 family worked example computes exact totals and 1 rupee short`() {
        // Counter A records ₹1,001 cash, ₹501 confirmed UPI, pending ₹2,001 bank transfer, and 2 g gold.
        // Handover ₹800 to owner => expected drawer cash = ₹201.
        // Physical count ₹200 => variance = -₹1 (₹1 short).
        // Family pays planner ₹10,000 => net flow = ₹1,502 - ₹10,000 = -₹8,498.
        val g1 = GiftEntity("g1", "e1", "sub1", "op1", "A", 1, "A-0001", guestName = "Ravi", normalizedGuestName = "ravi", operatorName = "Op", operatorDeviceId = "dev1", sourceTimeMillis = 1000L)
        val g2 = GiftEntity("g2", "e1", "sub2", "op2", "A", 2, "A-0002", guestName = "Meena", normalizedGuestName = "meena", operatorName = "Op", operatorDeviceId = "dev1", sourceTimeMillis = 2000L)
        val g3 = GiftEntity("g3", "e1", "sub3", "op3", "A", 3, "A-0003", guestName = "Karthik", normalizedGuestName = "karthik", operatorName = "Op", operatorDeviceId = "dev1", sourceTimeMillis = 3000L)

        val lines = listOf(
            GiftLineEntity("l1", "g1", "e1", "CASH", 100_100L, "CONFIRMED"),
            GiftLineEntity("l2", "g2", "e1", "UPI", 50_100L, "CONFIRMED"),
            GiftLineEntity("l3", "g3", "e1", "BANK", 200_100L, "PENDING"),
            GiftLineEntity("l4", "g3", "e1", "GOLD", 0L, "CONFIRMED", weightMg = 2000L, weightUnit = "g")
        )
        val handovers = listOf(
            HandoverEntity("h1", "e1", "A", "TO_OWNER", 80_000L, "Counter A", "Owner", true, true, "", 4000L)
        )
        val cashCounts = listOf(
            CashCountEntity("c1", "e1", "A", d200 = 1, totalCountedPaise = 20_000L, expectedPaise = 20_100L, variancePaise = -100L, operatorName = "Owner", createdAt = 5000L)
        )
        val expenses = listOf(
            ExpenseEntity("x1", "e1", "Planner", "Planner Advance", "Kaveri", bookedPaise = 1_000_000L, paidPaise = 1_000_000L, createdAt = 4500L)
        )

        val summary = AccountingEngine.computeFamilySummary(
            budgetPaise = 2_500_000L,
            gifts = listOf(g1, g2, g3),
            lines = lines,
            expenses = expenses,
            handovers = handovers,
            cashCounts = cashCounts,
            stationOpeningFloats = mapOf("A" to 0L)
        )

        assertEquals(150_200L, summary.confirmedMonetaryGiftsPaise) // ₹1,502
        assertEquals(200_100L, summary.pendingMonetaryGiftsPaise)   // ₹2,001 pending excluded
        assertEquals(2000L, summary.goldWeightMg)                   // 2 g gold separate
        assertEquals(3, summary.confirmedGiftCount)                 // g3 has confirmed gold so counts as confirmed
        assertEquals(1, summary.pendingGiftCount)                   // g3 also has a pending ₹2,001 bank line
        assertEquals(-849_800L, summary.familyNetCashFlowPaise)     // -₹8,498
        val stationA = summary.stationSummaries.first { it.stationCode == "A" }
        assertEquals(20_100L, stationA.expectedCashPaise)           // ₹201 expected
        assertEquals(-100L, stationA.variancePaise)                 // ₹1 short
    }

    @Test
    fun `TC12 pending-only UPI gift is excluded from confirmedGiftCount and confirmed rupee total`() {
        val g1 = GiftEntity("g1", "e1", "sub1", "op1", "A", 1, "A-0001", guestName = "Ravi", normalizedGuestName = "ravi", operatorName = "Op", operatorDeviceId = "dev1", sourceTimeMillis = 1000L)
        val g2 = GiftEntity("g2", "e1", "sub2", "op2", "A", 2, "A-0002", guestName = "Meena", normalizedGuestName = "meena", operatorName = "Op", operatorDeviceId = "dev1", sourceTimeMillis = 2000L)
        val lines = listOf(
            GiftLineEntity("l1", "g1", "e1", "CASH", 100_100L, "CONFIRMED"),
            GiftLineEntity("l2", "g2", "e1", "UPI", 200_100L, "PENDING")
        )
        val summary = AccountingEngine.computeFamilySummary(
            budgetPaise = 0L,
            gifts = listOf(g1, g2),
            lines = lines,
            expenses = emptyList(),
            handovers = emptyList(),
            cashCounts = emptyList(),
            stationOpeningFloats = mapOf("A" to 0L)
        )
        assertEquals(2, summary.activeGiftCount)
        assertEquals(1, summary.confirmedGiftCount)
        assertEquals(1, summary.pendingGiftCount)
        assertEquals(100_100L, summary.confirmedMonetaryGiftsPaise)
        assertEquals(200_100L, summary.pendingMonetaryGiftsPaise)
    }

    @Test
    fun `T09 section 6 planner worked example computes exact client due and vendor payable`() {
        // ₹60,000 contract + ₹5,000 approved extras, ₹10,000 advance => ₹55,000 client due.
        // ₹12,000 catering bill with ₹7,000 paid => ₹5,000 vendor payable.
        // Planner project cash flow = ₹10,000 - ₹7,000 = ₹3,000.
        val contract = PlannerContractEntity("pc1", "e2", "Subramanian Family", agreedFeePaise = 6_000_000L, approvedExtrasPaise = 500_000L, discountsPaise = 0L)
        val bills = listOf(
            VendorBillEntity("vb1", "e2", "Annapoorna Catering", category = "Catering", approvedBillPaise = 1_200_000L, createdAt = 1000L)
        )
        val payments = listOf(
            PlannerPaymentEntity("p1", "e2", "CLIENT_RECEIPT", null, "Subramanian Family", amountPaise = 1_000_000L, createdAt = 1100L),
            PlannerPaymentEntity("p2", "e2", "VENDOR_PAYMENT", "vb1", "Annapoorna Catering", amountPaise = 700_000L, createdAt = 1200L)
        )

        val summary = AccountingEngine.computePlannerSummary(contract, bills, payments)

        assertEquals(5_500_000L, summary.clientDuePaise)            // ₹55,000 client due
        assertEquals(500_000L, summary.totalVendorOutstandingPaise) // ₹5,000 vendor due
        assertEquals(300_000L, summary.plannerProjectCashFlowPaise) // ₹3,000 cash flow
    }

    @Test
    fun `T01 and T02 session login registration and task removal rules`() {
        val sm = SessionManager()
        assertTrue(sm.login("wrong", "pass", 10).isFailure)
        assertTrue(sm.login("admin", "admin", 10).isSuccess)
        assertNotNull(sm.session.value)

        sm.signOut()
        assertNull(sm.session.value)

        // Register reserved admin rejected
        assertTrue(sm.register("admin", "Name", "1234", "1234", UserProfileType.MANAGER, 10).isFailure)
        // Register valid manager succeeds
        assertTrue(sm.register("  mani ", "Mani", "secret", "secret", UserProfileType.MANAGER, 10).isSuccess)
        assertEquals("mani", sm.session.value?.userId)

        // Same task survives resume/rotation
        sm.validateTaskBinding(10)
        assertNotNull(sm.session.value)

        // Fresh task after Recents removal clears session & temporary ID
        sm.validateTaskBinding(99)
        assertNull(sm.session.value)
        assertTrue(sm.login("mani", "secret", 99).isFailure)
    }

    @Test
    fun `T10 tamil bilingual gift utterance parser extracts town name and amount`() {
        val parsed = BilingualGiftParser.parse("திருச்சி ரவி ஆயிரத்து ஒன்று")
        assertEquals("திருச்சி", parsed.suggestedTown)
        assertEquals("ரவி", parsed.suggestedName)
        assertEquals(100_100L, parsed.suggestedAmountPaise)
        assertTrue("amount" in parsed.uncertainFields)
    }

    @Test
    fun `indian currency grouping check character and csv formula escaping work accurately`() {
        assertEquals("₹1,502", IndianFormatters.formatRupees(150_200L))
        assertEquals("₹1,25,000", IndianFormatters.formatRupees(12_500_000L))
        assertEquals("−₹8,498", IndianFormatters.formatRupees(-849_800L))

        val id = IndianFormatters.generateHumanEventId()
        assertTrue(IndianFormatters.isValidHumanEventId(id))
        assertFalse(IndianFormatters.isValidHumanEventId("FC-0000-0000"))

        assertEquals("\"'=SUM(A1:A5)\"", IndianFormatters.escapeCsvField("=SUM(A1:A5)"))
    }
}
