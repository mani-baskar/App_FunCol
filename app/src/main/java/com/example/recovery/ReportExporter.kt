package com.example.recovery

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import com.example.core.format.IndianFormatters
import com.example.data.FunColRepository
import com.example.domain.AccountingEngine
import com.example.domain.PermissionGuard
import java.io.File
import java.io.FileOutputStream

/**
 * Owner-only PDF and UTF-8 CSV report generator (spec §6.4).
 * - Escapes spreadsheet formulas in CSV fields.
 * - Redacts phone numbers by default unless explicitly opted in.
 * - Labels incomplete archives as PROVISIONAL (never FINAL while stations have pending items).
 */
class ReportExporter(
    private val context: Context,
    private val repository: FunColRepository
) {
    suspend fun exportCsvRegister(
        eventId: String,
        includePhoneNumbers: Boolean = false
    ): Result<File> = runCatching {
        val db = repository.db
        val membership = db.membershipDao().getMembership(eventId, repository.deviceIdentity.deviceId)
        PermissionGuard.requireOwner(membership, "export CSV register")

        val event = db.eventDao().getEvent(eventId) ?: throw IllegalStateException("Event not found.")
        val gifts = db.giftDao().getGiftsOnce(eventId)
        val linesByGift = db.giftDao().getGiftLinesOnce(eventId).groupBy { it.giftId }

        val sb = StringBuilder()
        sb.append("\uFEFF") // UTF-8 BOM for Tamil support in Excel / Calc
        sb.appendLine("Receipt,Station,Session,Side,GuestName,Town,Phone,LineType,Status,AmountINR,WeightOrItem,Reference,Operator,SyncStatus,Reversed,Reason")

        gifts.forEach { g ->
            val lines = linesByGift[g.giftId].orEmpty()
            val phoneVal = if (includePhoneNumbers) g.phone else IndianFormatters.redactPhone(g.phone)
            lines.forEach { l ->
                val weightOrItem = when (l.lineType) {
                    "GOLD", "SILVER" -> IndianFormatters.formatWeightMg(l.weightMg, l.weightUnit)
                    "ARTICLE" -> "${l.quantity}x ${l.itemDescription}"
                    else -> ""
                }
                val row = listOf(
                    g.receiptNumber,
                    g.stationCode,
                    g.sessionName,
                    g.side,
                    g.guestName,
                    g.town,
                    phoneVal,
                    l.lineType,
                    l.paymentStatus,
                    if (l.amountPaise > 0) String.format("%.2f", l.amountPaise / 100.0) else "0.00",
                    weightOrItem,
                    l.referenceNo,
                    g.operatorName,
                    g.syncStatus,
                    if (g.isReversed) "YES" else "NO",
                    g.correctionReason.orEmpty()
                ).joinToString(",") { IndianFormatters.escapeCsvField(it) }
                sb.appendLine(row)
            }
        }

        val dir = File(context.filesDir, "exports").apply { mkdirs() }
        val file = File(dir, "FunCol_${event.humanId}_v${event.reportVersion}.csv")
        file.writeText(sb.toString(), Charsets.UTF_8)
        file
    }

    suspend fun exportPdfReport(
        eventId: String,
        includePhoneNumbers: Boolean = false
    ): Result<File> = runCatching {
        val db = repository.db
        val membership = db.membershipDao().getMembership(eventId, repository.deviceIdentity.deviceId)
        PermissionGuard.requireOwner(membership, "export PDF report")

        val event = db.eventDao().getEvent(eventId) ?: throw IllegalStateException("Event not found.")
        val gifts = db.giftDao().getGiftsOnce(eventId)
        val lines = db.giftDao().getGiftLinesOnce(eventId)
        val expenses = db.accountingDao().getExpensesOnce(eventId)
        val handovers = db.accountingDao().getHandoversOnce(eventId)
        val cashCounts = db.accountingDao().getCashCountsOnce(eventId)
        val memberships = db.membershipDao().getMembershipsOnce(eventId)
        val floats = memberships.associate { it.stationCode to it.openingFloatPaise }

        val summary = AccountingEngine.computeFamilySummary(
            budgetPaise = event.budgetPaise,
            gifts = gifts,
            lines = lines,
            expenses = expenses,
            handovers = handovers,
            cashCounts = cashCounts,
            stationOpeningFloats = floats
        )

        val pdf = PdfDocument()
        val pageWidth = 595
        val pageHeight = 842
        var pageNum = 1
        var page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
        var canvas = page.canvas

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0D4F4F")
            textSize = 20f
            isFakeBoldText = true
        }
        val headingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1A2424")
            textSize = 13f
            isFakeBoldText = true
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#2E3838")
            textSize = 10.5f
        }
        val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#667272")
            textSize = 9.5f
        }

        var y = 48f
        val statusBadge = if (summary.isProvisional || !event.isClosed) "PROVISIONAL" else "FINAL"
        canvas.drawText("FunCol Event Register · $statusBadge (v${event.reportVersion})", 36f, y, titlePaint)
        y += 22f
        canvas.drawText("${event.name}  |  ID: ${event.humanId}  |  ${event.eventDate}", 36f, y, bodyPaint)
        y += 16f
        if (event.venue.isNotBlank()) {
            canvas.drawText("Venue: ${event.venue}", 36f, y, mutedPaint)
            y += 16f
        }
        y += 10f

        canvas.drawText("Financial Summary", 36f, y, headingPaint)
        y += 18f
        val summaryLines = listOf(
            "Confirmed Monetary Gifts: ${IndianFormatters.formatRupees(summary.confirmedMonetaryGiftsPaise)} (${summary.confirmedGiftCount} confirmed entries)",
            "Pending Transfers (excluded from confirmed): ${IndianFormatters.formatRupees(summary.pendingMonetaryGiftsPaise)} (${summary.pendingGiftCount} pending entries)",
            "Gold: ${IndianFormatters.formatWeightMg(summary.goldWeightMg)}  |  Silver: ${IndianFormatters.formatWeightMg(summary.silverWeightMg)}  |  Articles: ${summary.articleCount}",
            "Expenses Booked: ${IndianFormatters.formatRupees(summary.expensesBookedPaise)}  |  Paid: ${IndianFormatters.formatRupees(summary.expensesPaidPaise)}  |  Unpaid: ${IndianFormatters.formatRupees(summary.unpaidCommitmentsPaise)}",
            "Family Net Cash Flow: ${IndianFormatters.formatRupees(summary.familyNetCashFlowPaise)}  |  Cash Awaiting Handover: ${IndianFormatters.formatRupees(summary.totalCashAwaitingHandoverPaise)}"
        )
        summaryLines.forEach {
            canvas.drawText(it, 36f, y, bodyPaint)
            y += 15f
        }
        y += 10f

        canvas.drawText("Station Cash Reconciliation", 36f, y, headingPaint)
        y += 18f
        summary.stationSummaries.forEach { st ->
            val varStr = st.variancePaise?.let { IndianFormatters.formatRupees(it) } ?: "Not counted"
            canvas.drawText(
                "Station ${st.stationCode}: Cash In ${IndianFormatters.formatRupees(st.confirmedCashPaise)} · Handed Over ${IndianFormatters.formatRupees(st.acknowledgedHandoversPaise)} · Expected ${IndianFormatters.formatRupees(st.expectedCashPaise)} · Variance $varStr",
                36f, y, bodyPaint
            )
            y += 15f
        }
        y += 12f

        canvas.drawText("Gift Entries", 36f, y, headingPaint)
        y += 18f
        val linesByGift = lines.groupBy { it.giftId }
        for (g in gifts) {
            if (y > pageHeight - 50) {
                pdf.finishPage(page)
                pageNum++
                page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
                canvas = page.canvas
                y = 48f
            }
            val gLines = linesByGift[g.giftId].orEmpty()
            val money = gLines.filter { AccountingEngine.isMonetaryLine(it.lineType) }.sumOf { it.amountPaise }
            val modeSummary = gLines.joinToString("+") { it.lineType }
            val phonePart = if (includePhoneNumbers && g.phone.isNotBlank()) " · ${g.phone}" else ""
            val revTag = if (g.isReversed) " [REVERSED]" else ""
            val lineText = "${g.receiptNumber}  ${g.guestName} (${g.town})$phonePart — ${IndianFormatters.formatRupees(money)} [$modeSummary]$revTag"
            canvas.drawText(lineText.take(92), 36f, y, bodyPaint)
            y += 15f
        }

        pdf.finishPage(page)
        val dir = File(context.filesDir, "exports").apply { mkdirs() }
        val outFile = File(dir, "FunCol_${event.humanId}_v${event.reportVersion}.pdf")
        FileOutputStream(outFile).use { fos -> pdf.writeTo(fos) }
        pdf.close()
        outFile
    }
}
