package com.example.ui.screens

import android.content.Intent
import android.provider.ContactsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.core.format.IndianFormatters
import com.example.core.i18n.LocalStrings
import com.example.data.db.ExpenseEntity
import com.example.data.db.PersonEntity
import com.example.data.db.PlannerContractEntity
import com.example.data.db.PlannerPaymentEntity
import com.example.data.db.PlannerTaskEntity
import com.example.data.db.VendorBillEntity
import com.example.domain.PermissionGuard
import com.example.platform.PlatformIntents
import com.example.ui.ActiveEventState
import com.example.ui.components.CallPhoneButton
import com.example.ui.components.HeroLedgerCard
import com.example.ui.components.MetricTile
import com.example.ui.components.RestrictedScopeNotice
import com.example.ui.components.SectionHeading
import com.example.ui.components.StatusPill
import com.example.ui.components.StatusTone
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.Marigold
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.TerracottaError
import java.util.UUID

@Composable
fun FamilyOverviewScreen(
    state: ActiveEventState,
    hideAmounts: Boolean,
    onToggleHide: () -> Unit,
    onAddGift: () -> Unit,
    onOpenCloseReconcile: () -> Unit,
    onOpenTeamSync: () -> Unit
) {
    val strings = LocalStrings.current
    val event = state.event ?: return
    val summary = state.familySummary

    if (summary == null || !PermissionGuard.canViewAllGuestMoney(state.membership)) {
        Column(modifier = Modifier.padding(16.dp)) {
            RestrictedScopeNotice("Guest gift totals are hidden for your event role.")
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            val pendingCountSuffix = if (summary.pendingGiftCount > 0) " (${summary.pendingGiftCount} pending)" else ""
            HeroLedgerCard(
                title = strings.gifts,
                primaryAmount = IndianFormatters.formatRupees(summary.confirmedMonetaryGiftsPaise, hideAmounts),
                subtitle = "${summary.confirmedGiftCount} confirmed entries · Pending transfers: ${IndianFormatters.formatRupees(summary.pendingMonetaryGiftsPaise, hideAmounts)}$pendingCountSuffix",
                badgeText = if (summary.isProvisional) "PROVISIONAL" else if (event.isSample) "DEMO SAMPLE" else null,
                hideAmounts = hideAmounts,
                onToggleHide = onToggleHide,
                footer = {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = onAddGift,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("overview_add_gift_btn")
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(strings.addGift)
                        }
                        if (PermissionGuard.canInviteRevokeCloseExportOrRestore(state.membership)) {
                            OutlinedButton(
                                onClick = onOpenCloseReconcile,
                                modifier = Modifier.height(48.dp)
                            ) {
                                Text("Cash count", color = androidx.compose.ui.graphics.Color.White)
                            }
                        }
                    }
                }
            )
        }

        // Gold, Silver, Articles strip (strictly outside money totals!)
        if (summary.goldWeightMg > 0L || summary.silverWeightMg > 0L || summary.articleCount > 0) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (summary.goldWeightMg > 0L) {
                        MetricTile(
                            label = strings.gold,
                            value = IndianFormatters.formatWeightMg(summary.goldWeightMg),
                            caption = "Outside cash totals",
                            accentColor = Marigold,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (summary.silverWeightMg > 0L) {
                        MetricTile(
                            label = strings.silver,
                            value = IndianFormatters.formatWeightMg(summary.silverWeightMg),
                            caption = "Outside cash totals",
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (summary.articleCount > 0) {
                        MetricTile(
                            label = strings.articles,
                            value = "${summary.articleCount} items",
                            caption = "Recorded separately",
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MetricTile(
                    label = "Cash awaiting handover",
                    value = IndianFormatters.formatRupees(summary.totalCashAwaitingHandoverPaise, hideAmounts),
                    caption = "${summary.stationSummaries.size} counter station(s)",
                    accentColor = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f)
                )
                MetricTile(
                    label = "Family net cash flow",
                    value = IndianFormatters.formatRupees(summary.familyNetCashFlowPaise, hideAmounts),
                    caption = "Confirmed gifts − paid",
                    accentColor = if (summary.familyNetCashFlowPaise >= 0L) EmeraldSuccess else TerracottaError,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MetricTile(
                    label = "Expenses paid",
                    value = IndianFormatters.formatRupees(summary.expensesPaidPaise, hideAmounts),
                    caption = "Booked ${IndianFormatters.formatRupees(summary.expensesBookedPaise, hideAmounts)}",
                    modifier = Modifier.weight(1f)
                )
                MetricTile(
                    label = "Unpaid commitments",
                    value = IndianFormatters.formatRupees(summary.unpaidCommitmentsPaise, hideAmounts),
                    caption = if (summary.budgetPaise > 0) "Budget rem: ${IndianFormatters.formatRupees(summary.budgetRemainingPaise, hideAmounts)}" else "No budget set",
                    accentColor = if (summary.unpaidCommitmentsPaise > 0L) Marigold else EmeraldSuccess,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Station Cash Handover & Variance cards
        item {
            SectionHeading(
                title = "Counter stations",
                trailing = {
                    if (PermissionGuard.canInviteRevokeCloseExportOrRestore(state.membership)) {
                        TextButton(onClick = onOpenTeamSync) { Text("Pair / Sync") }
                    }
                }
            )
        }
        items(summary.stationSummaries, key = { it.stationCode }) { st ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Station ${st.stationCode} (${st.giftCount} entries)", style = MaterialTheme.typography.titleMedium)
                        val variance = st.variancePaise
                        if (variance != null) {
                            StatusPill(
                                text = when {
                                    variance == 0L -> "Matched"
                                    variance < 0L -> "Short ${IndianFormatters.formatRupees(-variance, hideAmounts)}"
                                    else -> "Over ${IndianFormatters.formatRupees(variance, hideAmounts)}"
                                },
                                tone = if (variance == 0L) StatusTone.SUCCESS else StatusTone.ERROR
                            )
                        } else {
                            StatusPill("Uncounted", StatusTone.NEUTRAL)
                        }
                    }
                    Text(
                        text = "Cash in: ${IndianFormatters.formatRupees(st.confirmedCashPaise, hideAmounts)} · Handed over: ${IndianFormatters.formatRupees(st.acknowledgedHandoversPaise, hideAmounts)} · Expected drawer: ${IndianFormatters.formatRupees(st.expectedCashPaise, hideAmounts)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (st.missingSequences.isNotEmpty()) {
                        Text(
                            text = "Sequence gaps detected: ${st.missingSequences.joinToString(", ")}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }

        item {
            Text(
                text = "Last backup: ${IndianFormatters.formatTimestamp(event.lastBackupAt)} · Last transfer: ${IndianFormatters.formatTimestamp(event.lastTransferAt)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun PlannerOverviewScreen(
    state: ActiveEventState,
    hideAmounts: Boolean,
    onToggleHide: () -> Unit,
    onRecordPayment: () -> Unit,
    onOpenTasks: () -> Unit
) {
    val summary = state.plannerSummary
    val event = state.event ?: return
    if (summary == null) {
        Column(modifier = Modifier.padding(16.dp)) {
            RestrictedScopeNotice("Client & vendor settlement accounts are restricted for your role.")
        }
        return
    }
    val nextTask = state.plannerTasks.firstOrNull { !it.isDone }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            HeroLedgerCard(
                title = "Client Due · ${summary.clientName}",
                primaryAmount = IndianFormatters.formatRupees(summary.clientDuePaise, hideAmounts),
                subtitle = "Agreed ${IndianFormatters.formatRupees(summary.agreedFeePaise, hideAmounts)} + Extras ${IndianFormatters.formatRupees(summary.approvedExtrasPaise, hideAmounts)} − Received ${IndianFormatters.formatRupees(summary.netClientReceiptsPaise, hideAmounts)}",
                badgeText = if (event.isSample) "PLANNER DEMO" else null,
                hideAmounts = hideAmounts,
                onToggleHide = onToggleHide,
                footer = {
                    Button(
                        onClick = onRecordPayment,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("planner_record_payment_btn")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Record client / vendor payment")
                    }
                }
            )
        }

        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MetricTile(
                    label = "Vendor payable",
                    value = IndianFormatters.formatRupees(summary.totalVendorOutstandingPaise, hideAmounts),
                    caption = "Bills ${IndianFormatters.formatRupees(summary.totalApprovedVendorBillsPaise, hideAmounts)}",
                    accentColor = if (summary.totalVendorOutstandingPaise > 0) Marigold else EmeraldSuccess,
                    modifier = Modifier.weight(1f)
                )
                MetricTile(
                    label = "Project cash flow",
                    value = IndianFormatters.formatRupees(summary.plannerProjectCashFlowPaise, hideAmounts),
                    caption = "Receipts − vendor payouts",
                    accentColor = if (summary.plannerProjectCashFlowPaise >= 0) EmeraldSuccess else TerracottaError,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        if (summary.unallocatedVendorAdvancesPaise > 0L) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Unallocated vendor advances tracked separately: ${IndianFormatters.formatRupees(summary.unallocatedVendorAdvancesPaise, hideAmounts)}",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }

        item {
            SectionHeading(title = "Next task", trailing = { TextButton(onClick = onOpenTasks) { Text("All tasks") } })
        }
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    if (nextTask == null) {
                        Text("All scheduled tasks completed!", style = MaterialTheme.typography.bodyMedium)
                    } else {
                        Text(nextTask.title, style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "Assignee: ${nextTask.assignee.ifBlank { "Unassigned" }} · Due: ${nextTask.dueTimeLabel.ifBlank { "Today" }}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ExpensesScreen(
    state: ActiveEventState,
    hideAmounts: Boolean,
    onSaveExpense: (ExpenseEntity) -> Unit
) {
    val event = state.event ?: return
    val canManage = PermissionGuard.canManageClientAndVendors(state.membership) && !event.isClosed
    val summary = state.familySummary
    var showDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (summary != null) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Budget vs Booked vs Paid", style = MaterialTheme.typography.titleMedium)
                        val progress = if (summary.budgetPaise > 0L) {
                            (summary.expensesBookedPaise.toFloat() / summary.budgetPaise.toFloat()).coerceIn(0f, 1f)
                        } else 0f
                        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Budget: ${IndianFormatters.formatRupees(summary.budgetPaise, hideAmounts)}", style = MaterialTheme.typography.bodySmall)
                            Text("Booked: ${IndianFormatters.formatRupees(summary.expensesBookedPaise, hideAmounts)}", style = MaterialTheme.typography.bodySmall)
                            Text("Paid: ${IndianFormatters.formatRupees(summary.expensesPaidPaise, hideAmounts)}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }

        if (canManage) {
            item {
                Button(
                    onClick = { showDialog = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("expenses_add_btn")
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Add expense")
                }
            }
        }

        items(state.expenses, key = { it.expenseId }) { exp ->
            val unpaid = (exp.bookedPaise - exp.paidPaise).coerceAtLeast(0L)
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            StatusPill(exp.category, StatusTone.NEUTRAL)
                            if (unpaid == 0L) StatusPill("PAID", StatusTone.SUCCESS)
                            else StatusPill("Due ${IndianFormatters.formatRupees(unpaid, hideAmounts)}", StatusTone.WARNING)
                        }
                        Text(exp.title, style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "${exp.vendorName} · Booked ${IndianFormatters.formatRupees(exp.bookedPaise, hideAmounts)} · Paid ${IndianFormatters.formatRupees(exp.paidPaise, hideAmounts)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (exp.dueDate.isNotBlank()) {
                            Text("Due date: ${exp.dueDate}", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    CallPhoneButton(phone = exp.vendorPhone)
                }
            }
        }
    }

    if (showDialog) {
        AddExpenseDialog(
            eventId = event.eventId,
            onDismiss = { showDialog = false },
            onSave = {
                onSaveExpense(it)
                showDialog = false
            }
        )
    }
}

@Composable
private fun AddExpenseDialog(
    eventId: String,
    onDismiss: () -> Unit,
    onSave: (ExpenseEntity) -> Unit
) {
    val context = LocalContext.current
    var category by remember { mutableStateOf("Catering") }
    var title by remember { mutableStateOf("") }
    var vendor by remember { mutableStateOf("") }
    var vendorPhone by remember { mutableStateOf("") }
    var booked by remember { mutableStateOf("") }
    var paid by remember { mutableStateOf("") }
    var dueDate by remember { mutableStateOf("") }
    var invoicePath by remember { mutableStateOf<String?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            invoicePath = PlatformIntents.copyUriToPrivateMedia(context, uri, "invoice")
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add expense") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = category, onValueChange = { category = it }, label = { Text("Category") }, singleLine = true)
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Expense title *") }, singleLine = true)
                OutlinedTextField(value = vendor, onValueChange = { vendor = it }, label = { Text("Vendor name") }, singleLine = true)
                OutlinedTextField(value = vendorPhone, onValueChange = { vendorPhone = it }, label = { Text("Vendor phone") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), singleLine = true)
                OutlinedTextField(value = booked, onValueChange = { booked = it }, label = { Text("Booked amount ₹ *") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                OutlinedTextField(value = paid, onValueChange = { paid = it }, label = { Text("Paid so far ₹") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                OutlinedTextField(value = dueDate, onValueChange = { dueDate = it }, label = { Text("Due date") }, singleLine = true)
                OutlinedButton(
                    onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (invoicePath == null) "Attach invoice photo" else "Invoice attached ✓")
                }
            }
        },
        confirmButton = {
            Button(
                enabled = title.isNotBlank() && (IndianFormatters.parseRupeesToPaise(booked, allowZero = true) ?: 0L) > 0L,
                onClick = {
                    val b = IndianFormatters.parseRupeesToPaise(booked, allowZero = true) ?: 0L
                    val p = IndianFormatters.parseRupeesToPaise(paid, allowZero = true) ?: 0L
                    onSave(
                        ExpenseEntity(
                            expenseId = UUID.randomUUID().toString(),
                            eventId = eventId,
                            category = category.ifBlank { "General" },
                            title = title.trim(),
                            vendorName = vendor.trim(),
                            vendorPhone = vendorPhone.trim(),
                            bookedPaise = b,
                            paidPaise = p,
                            dueDate = dueDate.trim(),
                            invoicePhotoPath = invoicePath,
                            createdAt = System.currentTimeMillis()
                        )
                    )
                }
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun PlannerClientScreen(
    state: ActiveEventState,
    hideAmounts: Boolean,
    onSaveContract: (PlannerContractEntity) -> Unit,
    onSavePayment: (PlannerPaymentEntity) -> Unit
) {
    val event = state.event ?: return
    val contract = state.plannerContract
    val summary = state.plannerSummary
    var showContractDialog by remember { mutableStateOf(false) }
    var showPaymentDialog by remember { mutableStateOf(false) }

    val clientPayments = state.plannerPayments.filter { it.direction == "CLIENT_RECEIPT" }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(contract?.clientName ?: event.clientName.ifBlank { "Client contract" }, style = MaterialTheme.typography.titleLarge)
                            Text("Agreed: ${IndianFormatters.formatRupees(summary?.agreedFeePaise ?: 0L, hideAmounts)} · Extras: ${IndianFormatters.formatRupees(summary?.approvedExtrasPaise ?: 0L, hideAmounts)}", style = MaterialTheme.typography.bodySmall)
                            Text("Discounts: ${IndianFormatters.formatRupees(summary?.discountsPaise ?: 0L, hideAmounts)} · Due: ${IndianFormatters.formatRupees(summary?.clientDuePaise ?: 0L, hideAmounts)}", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                        }
                        CallPhoneButton(phone = contract?.clientPhone.orEmpty())
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(onClick = { showContractDialog = true }, modifier = Modifier.weight(1f)) { Text("Edit fee / extras") }
                        Button(onClick = { showPaymentDialog = true }, modifier = Modifier.weight(1f)) { Text("Add receipt") }
                    }
                }
            }
        }

        item { SectionHeading("Client advances & payments (${clientPayments.size})") }
        items(clientPayments, key = { it.paymentId }) { p ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(IndianFormatters.formatRupees(p.amountPaise, hideAmounts), style = MaterialTheme.typography.titleMedium.copy(fontFamily = MonoFontFamily))
                        Text("${p.mode} · ${p.status} · Ref: ${p.settlementRef.ifBlank { "—" }}", style = MaterialTheme.typography.bodySmall)
                        if (p.isMatchedWithFamily) StatusPill("Matched with family", StatusTone.SUCCESS)
                    }
                    CallPhoneButton(phone = p.counterpartyPhone)
                }
            }
        }
    }

    if (showContractDialog) {
        var clientName by remember { mutableStateOf(contract?.clientName ?: event.clientName) }
        var clientPhone by remember { mutableStateOf(contract?.clientPhone.orEmpty()) }
        var agreed by remember { mutableStateOf(((contract?.agreedFeePaise ?: 0L) / 100L).toString()) }
        var extras by remember { mutableStateOf(((contract?.approvedExtrasPaise ?: 0L) / 100L).toString()) }
        var discounts by remember { mutableStateOf(((contract?.discountsPaise ?: 0L) / 100L).toString()) }
        AlertDialog(
            onDismissRequest = { showContractDialog = false },
            title = { Text("Client contract terms") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = clientName, onValueChange = { clientName = it }, label = { Text("Client name") }, singleLine = true)
                    OutlinedTextField(value = clientPhone, onValueChange = { clientPhone = it }, label = { Text("Client phone") }, singleLine = true)
                    OutlinedTextField(value = agreed, onValueChange = { agreed = it }, label = { Text("Agreed fee ₹") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                    OutlinedTextField(value = extras, onValueChange = { extras = it }, label = { Text("Approved extras ₹") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                    OutlinedTextField(value = discounts, onValueChange = { discounts = it }, label = { Text("Discounts ₹") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                }
            },
            confirmButton = {
                Button(onClick = {
                    onSaveContract(
                        PlannerContractEntity(
                            contractId = contract?.contractId ?: UUID.randomUUID().toString(),
                            eventId = event.eventId,
                            clientName = clientName.ifBlank { "Client" },
                            clientPhone = clientPhone,
                            agreedFeePaise = IndianFormatters.parseRupeesToPaise(agreed, allowZero = true) ?: 0L,
                            approvedExtrasPaise = IndianFormatters.parseRupeesToPaise(extras, allowZero = true) ?: 0L,
                            discountsPaise = IndianFormatters.parseRupeesToPaise(discounts, allowZero = true) ?: 0L
                        )
                    )
                    showContractDialog = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showContractDialog = false }) { Text("Cancel") } }
        )
    }

    if (showPaymentDialog) {
        var amount by remember { mutableStateOf("") }
        var mode by remember { mutableStateOf("BANK") }
        var ref by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showPaymentDialog = false },
            title = { Text("Record client payment") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = amount, onValueChange = { amount = it }, label = { Text("Amount ₹ *") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                    OutlinedTextField(value = mode, onValueChange = { mode = it }, label = { Text("Mode (BANK/UPI/CASH)") }, singleLine = true)
                    OutlinedTextField(value = ref, onValueChange = { ref = it }, label = { Text("Settlement reference") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(onClick = {
                    val paise = IndianFormatters.parseRupeesToPaise(amount) ?: return@Button
                    onSavePayment(
                        PlannerPaymentEntity(
                            paymentId = UUID.randomUUID().toString(),
                            eventId = event.eventId,
                            direction = "CLIENT_RECEIPT",
                            counterpartyName = contract?.clientName ?: "Client",
                            counterpartyPhone = contract?.clientPhone.orEmpty(),
                            amountPaise = paise,
                            mode = mode.ifBlank { "BANK" },
                            settlementRef = ref,
                            createdAt = System.currentTimeMillis()
                        )
                    )
                    showPaymentDialog = false
                }) { Text("Record") }
            },
            dismissButton = { TextButton(onClick = { showPaymentDialog = false }) { Text("Cancel") } }
        )
    }
}

@Composable
fun PlannerVendorsScreen(
    state: ActiveEventState,
    hideAmounts: Boolean,
    onSaveBill: (VendorBillEntity) -> Unit,
    onSavePayment: (PlannerPaymentEntity) -> Unit
) {
    val event = state.event ?: return
    val summary = state.plannerSummary
    var showAddBill by remember { mutableStateOf(false) }
    var payingBill by remember { mutableStateOf<VendorBillEntity?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Button(onClick = { showAddBill = true }, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Add approved vendor bill")
            }
        }
        items(summary?.vendorBalances.orEmpty(), key = { it.bill.billId }) { vb ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(vb.bill.vendorName, style = MaterialTheme.typography.titleMedium)
                            Text("${vb.bill.category} · Due ${vb.bill.dueDate.ifBlank { "—" }}", style = MaterialTheme.typography.bodySmall)
                        }
                        CallPhoneButton(phone = vb.bill.vendorPhone)
                    }
                    Text(
                        text = "Bill: ${IndianFormatters.formatRupees(vb.bill.approvedBillPaise, hideAmounts)} · Paid: ${IndianFormatters.formatRupees(vb.allocatedPaymentsPaise, hideAmounts)} · Payable: ${IndianFormatters.formatRupees(vb.outstandingPaise, hideAmounts)}",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (vb.outstandingPaise > 0L) {
                        OutlinedButton(onClick = { payingBill = vb.bill }) { Text("Record vendor payout") }
                    }
                }
            }
        }
    }

    if (showAddBill) {
        var vendor by remember { mutableStateOf("") }
        var phone by remember { mutableStateOf("") }
        var cat by remember { mutableStateOf("Catering") }
        var amount by remember { mutableStateOf("") }
        var due by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddBill = false },
            title = { Text("New vendor bill") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = vendor, onValueChange = { vendor = it }, label = { Text("Vendor name *") }, singleLine = true)
                    OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Vendor phone") }, singleLine = true)
                    OutlinedTextField(value = cat, onValueChange = { cat = it }, label = { Text("Category") }, singleLine = true)
                    OutlinedTextField(value = amount, onValueChange = { amount = it }, label = { Text("Approved bill ₹ *") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                    OutlinedTextField(value = due, onValueChange = { due = it }, label = { Text("Due date") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(onClick = {
                    val paise = IndianFormatters.parseRupeesToPaise(amount) ?: return@Button
                    if (vendor.isBlank()) return@Button
                    onSaveBill(
                        VendorBillEntity(
                            billId = UUID.randomUUID().toString(),
                            eventId = event.eventId,
                            vendorName = vendor.trim(),
                            vendorPhone = phone.trim(),
                            category = cat.ifBlank { "Vendor" },
                            approvedBillPaise = paise,
                            dueDate = due.trim(),
                            createdAt = System.currentTimeMillis()
                        )
                    )
                    showAddBill = false
                }) { Text("Save bill") }
            },
            dismissButton = { TextButton(onClick = { showAddBill = false }) { Text("Cancel") } }
        )
    }

    payingBill?.let { bill ->
        var amount by remember { mutableStateOf("") }
        var mode by remember { mutableStateOf("UPI") }
        AlertDialog(
            onDismissRequest = { payingBill = null },
            title = { Text("Pay ${bill.vendorName}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = amount, onValueChange = { amount = it }, label = { Text("Payment ₹ *") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                    OutlinedTextField(value = mode, onValueChange = { mode = it }, label = { Text("Mode") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(onClick = {
                    val paise = IndianFormatters.parseRupeesToPaise(amount) ?: return@Button
                    onSavePayment(
                        PlannerPaymentEntity(
                            paymentId = UUID.randomUUID().toString(),
                            eventId = event.eventId,
                            direction = "VENDOR_PAYMENT",
                            vendorBillId = bill.billId,
                            counterpartyName = bill.vendorName,
                            counterpartyPhone = bill.vendorPhone,
                            amountPaise = paise,
                            mode = mode.ifBlank { "UPI" },
                            createdAt = System.currentTimeMillis()
                        )
                    )
                    payingBill = null
                }) { Text("Record payout") }
            },
            dismissButton = { TextButton(onClick = { payingBill = null }) { Text("Cancel") } }
        )
    }
}

@Composable
fun PlannerTasksScreen(
    state: ActiveEventState,
    onSaveTask: (PlannerTaskEntity) -> Unit
) {
    val event = state.event ?: return
    var title by rememberSaveable { mutableStateOf("") }
    var assignee by rememberSaveable { mutableStateOf("") }
    var due by rememberSaveable { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Add task") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = assignee, onValueChange = { assignee = it }, label = { Text("Assignee") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = due, onValueChange = { due = it }, label = { Text("Due time") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    Button(
                        enabled = title.isNotBlank(),
                        onClick = {
                            onSaveTask(
                                PlannerTaskEntity(
                                    taskId = UUID.randomUUID().toString(),
                                    eventId = event.eventId,
                                    title = title.trim(),
                                    assignee = assignee.trim(),
                                    dueTimeLabel = due.trim(),
                                    isDone = false,
                                    createdAt = System.currentTimeMillis()
                                )
                            )
                            title = ""; assignee = ""; due = ""
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Add task") }
                }
            }
        }
        items(state.plannerTasks, key = { it.taskId }) { task ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { onSaveTask(task.copy(isDone = !task.isDone)) }) {
                        Icon(
                            if (task.isDone) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                            contentDescription = "Toggle task",
                            tint = if (task.isDone) EmeraldSuccess else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(task.title, style = MaterialTheme.typography.titleSmall)
                        Text("${task.assignee.ifBlank { "Team" }} · ${task.dueTimeLabel.ifBlank { "Anytime" }}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PeopleScreen(
    state: ActiveEventState,
    onSavePerson: (PersonEntity) -> Unit
) {
    val context = LocalContext.current
    val strings = LocalStrings.current
    val event = state.event ?: return
    var query by rememberSaveable { mutableStateOf("") }
    var filterTag by rememberSaveable { mutableStateOf("ALL") }
    var showAddDialog by remember { mutableStateOf(false) }

    val pickContact = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val uri = res.data?.data ?: return@rememberLauncherForActivityResult
        PlatformIntents.extractPickedContact(context, uri)?.let { (cName, cPhone) ->
            onSavePerson(
                PersonEntity(
                    personId = UUID.randomUUID().toString(),
                    eventId = event.eventId,
                    name = cName,
                    normalizedName = IndianFormatters.normalizeSearchText(cName),
                    phone = cPhone,
                    contactLookupUri = uri.toString(),
                    roleTag = "GUEST",
                    createdAt = System.currentTimeMillis()
                )
            )
        }
    }

    val visiblePeople = remember(state.people, query, filterTag) {
        val q = query.trim().lowercase()
        state.people.filter { p ->
            (filterTag == "ALL" || p.roleTag == filterTag) &&
                (q.isEmpty() || p.name.lowercase().contains(q) || p.town.lowercase().contains(q) || p.phone.contains(q))
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { showAddDialog = true }, modifier = Modifier.weight(1f).height(48.dp)) {
                    Icon(Icons.Default.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Add person")
                }
                OutlinedButton(
                    onClick = {
                        val intent = Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI)
                        runCatching { pickContact.launch(intent) }
                    },
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    Icon(Icons.Default.Contacts, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(strings.pickContact)
                }
            }
        }
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Find guest, household, vendor, phone...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("ALL", "GUEST", "VENDOR", "CLIENT", "HELPER").forEach { tag ->
                    FilterChip(selected = filterTag == tag, onClick = { filterTag = tag }, label = { Text(tag) })
                }
            }
        }
        items(visiblePeople, key = { it.personId }) { person ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(person.name, style = MaterialTheme.typography.titleMedium)
                            StatusPill(person.roleTag, StatusTone.NEUTRAL)
                        }
                        Text(
                            text = listOf(person.town, person.relationship, person.phone).filter { it.isNotBlank() }.joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row {
                        IconButton(onClick = { PlatformIntents.savePersonToPhoneContacts(context, person.name, person.phone, person.town) }) {
                            Icon(Icons.Default.SaveAlt, contentDescription = strings.saveToPhone)
                        }
                        CallPhoneButton(phone = person.phone)
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        var name by remember { mutableStateOf("") }
        var town by remember { mutableStateOf("") }
        var phone by remember { mutableStateOf("") }
        var roleTag by remember { mutableStateOf("GUEST") }
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("Add person locally") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name *") }, singleLine = true)
                    OutlinedTextField(value = town, onValueChange = { town = it }, label = { Text("Town") }, singleLine = true)
                    OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Phone") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), singleLine = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("GUEST", "VENDOR", "CLIENT", "HELPER").forEach { tag ->
                            FilterChip(selected = roleTag == tag, onClick = { roleTag = tag }, label = { Text(tag) })
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = name.isNotBlank(),
                    onClick = {
                        onSavePerson(
                            PersonEntity(
                                personId = UUID.randomUUID().toString(),
                                eventId = event.eventId,
                                name = name.trim(),
                                normalizedName = IndianFormatters.normalizeSearchText(name),
                                town = town.trim(),
                                normalizedTown = IndianFormatters.normalizeSearchText(town),
                                phone = phone.trim(),
                                roleTag = roleTag,
                                createdAt = System.currentTimeMillis()
                            )
                        )
                        showAddDialog = false
                    }
                ) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showAddDialog = false }) { Text("Cancel") } }
        )
    }
}
