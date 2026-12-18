package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.provider.ContactsContract
import androidx.activity.compose.rememberLauncherForActivityResult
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
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.format.BilingualGiftParser
import com.example.core.format.IndianFormatters
import com.example.core.format.ParsedGiftUtterance
import com.example.core.i18n.LocalStrings
import com.example.data.DuplicateGiftWarning
import com.example.data.GiftWithLines
import com.example.data.NewGiftLineInput
import com.example.domain.PermissionGuard
import com.example.identity.EventRole
import com.example.platform.OnDeviceSpeechController
import com.example.platform.PlatformIntents
import com.example.platform.SpeechReadinessState
import com.example.ui.ActiveEventState
import com.example.ui.components.CallPhoneButton
import com.example.ui.components.RestrictedScopeNotice
import com.example.ui.components.SectionHeading
import com.example.ui.components.StatusPill
import com.example.ui.components.StatusTone
import com.example.ui.components.SyncStatusBadge
import com.example.ui.theme.MonoFontFamily
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * Fast Gift Desk & Counter screen (spec §5):
 * - Quick amounts (₹101, ₹201, ₹501, ₹1,001, ₹2,001 + custom), mixed gifts (Cash/UPI/Bank/Cheque + Gold/Silver/Articles).
 * - On-device speech dictation with Tamil/English parsing & explicit human confirmation before posting.
 * - Duplicate warning (Review vs Save separately), idempotent submissionId, Save only & Save & print.
 * - Post-save reversal & replacement correction (no silent deletion), COPY reprints, private on-screen serial.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GiftDeskScreen(
    state: ActiveEventState,
    hideAmounts: Boolean,
    speechController: OnDeviceSpeechController,
    onCheckDuplicate: suspend (String, String, String, Long, String) -> DuplicateGiftWarning?,
    onSaveGift: (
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
        enqueuePrint: Boolean,
        templateType: String,
        onSaved: (String) -> Unit
    ) -> Unit,
    onCorrectGift: (
        originalGiftId: String,
        reason: String,
        newGuestName: String,
        newTown: String,
        newPhone: String,
        newLines: List<NewGiftLineInput>,
        enqueueReprint: Boolean
    ) -> Unit,
    onReprintGift: (String, String) -> Unit,
    onQuickSyncHelper: () -> Unit
) {
    val context = LocalContext.current
    val strings = LocalStrings.current
    val scope = rememberCoroutineScope()
    val event = state.event ?: return
    val membership = state.membership
    val canAdd = PermissionGuard.canAddGift(membership) && !event.isClosed && !event.intakeFrozen
    val canView = PermissionGuard.canViewOwnStationGifts(membership)

    val speechState by speechController.state.collectAsStateWithLifecycle()
    DisposableEffect(Unit) {
        speechController.refreshReadiness()
        onDispose { speechController.stop() }
    }

    var submissionId by rememberSaveable { mutableStateOf(UUID.randomUUID().toString()) }
    var guestName by rememberSaveable { mutableStateOf("") }
    var isAnonymous by rememberSaveable { mutableStateOf(false) }
    var town by rememberSaveable { mutableStateOf("") }
    var phone by rememberSaveable { mutableStateOf("") }
    var amountText by rememberSaveable { mutableStateOf("") }
    var paymentMode by rememberSaveable { mutableStateOf(event.defaultPaymentMode.ifBlank { "CASH" }) }
    var paymentStatus by rememberSaveable { mutableStateOf("CONFIRMED") }
    var referenceNo by rememberSaveable { mutableStateOf("") }
    var intermediary by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }

    val sessions = event.sessionsCsv.split(",").map { it.trim() }.filter { it.isNotBlank() }.ifEmpty { listOf("Morning") }
    val sides = event.sidesCsv.split(",").map { it.trim() }.filter { it.isNotBlank() }.ifEmpty { listOf("Bride", "Groom") }
    var selectedSession by rememberSaveable { mutableStateOf(sessions.first()) }
    var selectedSide by rememberSaveable { mutableStateOf(sides.first()) }
    var selectedTemplate by rememberSaveable { mutableStateOf("KEEPSAKE") }

    // Additional mixed-gift lines (Gold, Silver, Articles, secondary payment)
    val extraLines = remember { mutableStateListOf<NewGiftLineInput>() }
    var showAddExtraDialog by remember { mutableStateOf(false) }

    var parsedVoice by remember { mutableStateOf<ParsedGiftUtterance?>(null) }
    var pendingDuplicate by remember { mutableStateOf<Pair<DuplicateGiftWarning, Boolean>?>(null) }
    var lastSavedSerial by rememberSaveable { mutableStateOf<String?>(null) }
    var showPrivateSerialDialog by rememberSaveable { mutableStateOf<String?>(null) }
    var correctingGift by remember { mutableStateOf<GiftWithLines?>(null) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var formError by rememberSaveable { mutableStateOf<String?>(null) }

    val micPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        speechController.refreshReadiness()
        if (granted) {
            val langTag = if (strings.language.code == "ta") "ta-IN" else "en-IN"
            speechController.startListening(langTag) { transcript ->
                val parsed = BilingualGiftParser.parse(transcript)
                parsedVoice = parsed
                if (parsed.suggestedTown.isNotBlank()) town = parsed.suggestedTown
                if (parsed.suggestedName.isNotBlank()) guestName = parsed.suggestedName
                if (parsed.suggestedAmountPaise != null) {
                    amountText = (parsed.suggestedAmountPaise / 100L).toString()
                }
            }
        }
    }

    val pickContactLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val uri = res.data?.data ?: return@rememberLauncherForActivityResult
        PlatformIntents.extractPickedContact(context, uri)?.let { (cName, cPhone) ->
            if (guestName.isBlank()) guestName = cName
            phone = cPhone
        }
    }

    fun buildGiftLines(): List<NewGiftLineInput> {
        val list = mutableListOf<NewGiftLineInput>()
        val paise = IndianFormatters.parseRupeesToPaise(amountText, allowZero = true) ?: 0L
        if (paise > 0L) {
            list.add(
                NewGiftLineInput(
                    lineType = paymentMode,
                    amountPaise = paise,
                    paymentStatus = paymentStatus,
                    referenceNo = referenceNo
                )
            )
        }
        list.addAll(extraLines)
        return list
    }

    fun executeSave(enqueuePrint: Boolean) {
        val lines = buildGiftLines()
        onSaveGift(
            submissionId,
            guestName,
            isAnonymous,
            town,
            phone,
            selectedSession,
            selectedSide,
            intermediary,
            note,
            lines,
            enqueuePrint,
            selectedTemplate
        ) { receipt ->
            lastSavedSerial = receipt
            // Clear personal data, payment mode override, and amount after save (spec §5)
            submissionId = UUID.randomUUID().toString()
            guestName = ""
            isAnonymous = false
            phone = ""
            amountText = ""
            paymentMode = event.defaultPaymentMode.ifBlank { "CASH" }
            paymentStatus = "CONFIRMED"
            referenceNo = ""
            intermediary = ""
            note = ""
            extraLines.clear()
            parsedVoice = null
            formError = null
        }
    }

    fun validateAndSave(enqueuePrint: Boolean) {
        val lines = buildGiftLines()
        if (!isAnonymous && guestName.isBlank()) {
            formError = "Enter guest name or turn on Anonymous."
            return
        }
        if (lines.isEmpty()) {
            formError = "Enter a gift amount or add gold/silver/article."
            return
        }
        formError = null
        val totalPaise = lines.sumOf { it.amountPaise }
        scope.launch {
            val dup = onCheckDuplicate(event.eventId, guestName, town, totalPaise, referenceNo)
            if (dup != null) {
                pendingDuplicate = dup to enqueuePrint
            } else {
                executeSave(enqueuePrint)
            }
        }
    }

    val filteredGifts = remember(state.gifts, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) state.gifts
        else state.gifts.filter { g ->
            g.gift.guestName.lowercase().contains(q) ||
                g.gift.town.lowercase().contains(q) ||
                g.gift.receiptNumber.lowercase().contains(q) ||
                g.gift.phone.contains(q)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Counter station status strip
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    StatusPill("Station ${membership?.stationCode ?: "—"}", StatusTone.PRIMARY)
                    if (lastSavedSerial != null) {
                        AssistChip(
                            onClick = { showPrivateSerialDialog = lastSavedSerial },
                            label = { Text("Last: $lastSavedSerial", fontFamily = MonoFontFamily) },
                            leadingIcon = { Icon(Icons.Default.QrCode, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        )
                    }
                }
                if (membership?.role == EventRole.COUNTER_JOINER.name) {
                    val pendingOps = state.syncOperations.count { it.status == "PENDING" }
                    OutlinedButton(onClick = onQuickSyncHelper, modifier = Modifier.testTag("counter_sync_now_btn")) {
                        Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Sync ($pendingOps)")
                    }
                }
            }
        }

        if (event.isClosed || event.intakeFrozen) {
            item {
                RestrictedScopeNotice(
                    if (event.isClosed) "Event is closed read-only. Reprints and search remain available."
                    else "Counter intake is frozen for cash reconciliation."
                )
            }
        } else if (!canAdd) {
            item {
                RestrictedScopeNotice("Your role (${membership?.role ?: "Viewer"}) does not have permission to record gifts at a counter.")
            }
        } else {
            // FAST GIFT ENTRY FORM CARD
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Record gift", style = MaterialTheme.typography.titleLarge)
                            OutlinedButton(
                                onClick = {
                                    if (speechState.isListening) {
                                        speechController.stop()
                                    } else {
                                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    }
                                },
                                modifier = Modifier.testTag("gift_dictate_btn")
                            ) {
                                Icon(
                                    if (speechState.isListening) Icons.Default.MicOff else Icons.Default.Mic,
                                    contentDescription = strings.dictate,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (speechState.isListening) "Stop" else strings.dictate)
                            }
                        }

                        // Voice readiness / transcript confirmation banner (never auto-posts!)
                        if (speechState.isListening || speechState.errorMessage != null || parsedVoice != null) {
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    if (speechState.isListening) {
                                        Text("Listening on-device: ${speechState.partialTranscript.ifBlank { "Speak town, name, amount..." }}", style = MaterialTheme.typography.bodySmall)
                                    }
                                    speechState.errorMessage?.let {
                                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                                    }
                                    parsedVoice?.let { pv ->
                                        Text("Heard: \"${pv.rawTranscript}\"", style = MaterialTheme.typography.labelMedium)
                                        pv.suggestedAmountPaise?.let { p ->
                                            Text(
                                                text = "Confirm amount: ${IndianFormatters.formatRupees(p)} (${IndianFormatters.rupeesToReadableWords(p)})",
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                        Text("Review highlighted fields and tap Save to commit.", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }

                        // Quick amounts strip (spec §5)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf("101", "201", "501", "1001", "2001").forEach { quick ->
                                FilterChip(
                                    selected = amountText == quick,
                                    onClick = { amountText = quick },
                                    label = { Text("₹$quick", fontFamily = MonoFontFamily) },
                                    modifier = Modifier.testTag("quick_amount_$quick")
                                )
                            }
                        }

                        OutlinedTextField(
                            value = amountText,
                            onValueChange = { amountText = it.filter { ch -> ch.isDigit() || ch == '.' } },
                            label = { Text(strings.amount) },
                            supportingText = {
                                val parsed = IndianFormatters.parseRupeesToPaise(amountText)
                                if (parsed != null) {
                                    Text(IndianFormatters.rupeesToReadableWords(parsed))
                                }
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("gift_amount_input")
                        )

                        // Payment Mode & Status
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("CASH" to strings.cash, "UPI" to strings.upi, "BANK" to strings.bank, "CHEQUE" to strings.cheque).forEach { (code, label) ->
                                FilterChip(
                                    selected = paymentMode == code,
                                    onClick = { paymentMode = code },
                                    label = { Text(label) }
                                )
                            }
                        }

                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("CONFIRMED" to strings.confirmed, "PENDING" to strings.pending, "RETURNED" to strings.returned).forEach { (code, label) ->
                                FilterChip(
                                    selected = paymentStatus == code,
                                    onClick = { paymentStatus = code },
                                    label = { Text(label) }
                                )
                            }
                        }

                        if (paymentMode != "CASH") {
                            OutlinedTextField(
                                value = referenceNo,
                                onValueChange = { referenceNo = it },
                                label = { Text("UPI / Bank / Cheque reference (optional)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        // Guest Name + Anonymous + Contact Picker
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Switch(checked = isAnonymous, onCheckedChange = { isAnonymous = it })
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(strings.anonymous, style = MaterialTheme.typography.bodyMedium)
                            }
                            TextButton(
                                onClick = {
                                    val intent = Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI)
                                    runCatching { pickContactLauncher.launch(intent) }
                                }
                            ) {
                                Icon(Icons.Default.Contacts, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(strings.pickContact)
                            }
                        }

                        if (!isAnonymous) {
                            OutlinedTextField(
                                value = guestName,
                                onValueChange = { guestName = it; formError = null },
                                label = { Text("${strings.guestName} *") },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("gift_guest_name_input")
                            )
                        }

                        OutlinedTextField(
                            value = town,
                            onValueChange = { town = it },
                            label = { Text(strings.town) },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("gift_town_input")
                        )

                        if (state.recentTowns.isNotEmpty()) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                state.recentTowns.take(6).forEach { recent ->
                                    AssistChip(
                                        onClick = { town = recent },
                                        label = { Text(recent) }
                                    )
                                }
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedTextField(
                                value = phone,
                                onValueChange = { phone = it },
                                label = { Text(strings.phoneOptional) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = intermediary,
                                onValueChange = { intermediary = it },
                                label = { Text("Sent via") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        // Session & Side chips
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            sessions.forEach { s ->
                                FilterChip(selected = selectedSession == s, onClick = { selectedSession = s }, label = { Text(s) })
                            }
                            sides.forEach { sd ->
                                FilterChip(selected = selectedSide == sd, onClick = { selectedSide = sd }, label = { Text(sd) })
                            }
                        }

                        // Mixed gift lines (Gold / Silver / Articles)
                        if (extraLines.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                extraLines.forEachIndexed { idx, line ->
                                    Surface(
                                        color = MaterialTheme.colorScheme.surfaceVariant,
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            val desc = when (line.lineType) {
                                                "GOLD", "SILVER" -> "${line.lineType}: ${IndianFormatters.formatWeightMg(line.weightMg, line.weightUnit)}"
                                                "ARTICLE" -> "${line.quantity}× ${line.itemDescription}"
                                                else -> "${line.lineType}: ${IndianFormatters.formatRupees(line.amountPaise)}"
                                            }
                                            Text(desc, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                                            IconButton(onClick = { extraLines.removeAt(idx) }) {
                                                Icon(Icons.Default.Delete, contentDescription = "Remove line", modifier = Modifier.size(18.dp))
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        OutlinedButton(
                            onClick = { showAddExtraDialog = true },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("gift_add_mixed_line_btn")
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Add Gold / Silver / Article to same receipt")
                        }

                        if (formError != null) {
                            Text(formError!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        }

                        // Primary actions: Save only & Save & print
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = { validateAndSave(enqueuePrint = false) },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(52.dp)
                                    .testTag("gift_save_only_btn")
                            ) {
                                Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(strings.saveOnly)
                            }
                            Button(
                                onClick = { validateAndSave(enqueuePrint = true) },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(52.dp)
                                    .testTag("gift_save_and_print_btn")
                            ) {
                                Icon(Icons.Default.Print, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(strings.saveAndPrint)
                            }
                        }
                    }
                }
            }
        }

        // GIFT REGISTER LIST (Role-scoped!)
        if (canView) {
            item {
                SectionHeading(title = "${strings.gifts} (${filteredGifts.size})")
            }
            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search guest, town, serial, phone...") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            items(filteredGifts, key = { it.gift.giftId }) { item ->
                GiftRecordCard(
                    item = item,
                    hideAmounts = hideAmounts,
                    canCorrect = !event.isClosed && PermissionGuard.canReverseAndReplaceGift(membership, item.gift.stationCode),
                    canPrint = PermissionGuard.canPrintSlip(membership, item.gift.stationCode),
                    onShowSerial = { showPrivateSerialDialog = item.gift.receiptNumber },
                    onReprint = { onReprintGift(item.gift.giftId, selectedTemplate) },
                    onCorrect = { correctingGift = item }
                )
            }
        }
    }

    // Add Mixed Gift Line Dialog (Gold, Silver, Article)
    if (showAddExtraDialog) {
        AddMixedGiftLineDialog(
            onDismiss = { showAddExtraDialog = false },
            onAdd = { line ->
                extraLines.add(line)
                showAddExtraDialog = false
            }
        )
    }

    // Duplicate Warning Dialog (spec §5: Review & Save separately, never suppress genuine second gift!)
    pendingDuplicate?.let { (warn, enqueuePrint) ->
        AlertDialog(
            onDismissRequest = { pendingDuplicate = null },
            title = { Text("Possible duplicate entry") },
            text = { Text("${warn.reason}\n\nYou can go back to review or save separately if this is a second genuine gift.") },
            confirmButton = {
                Button(onClick = {
                    pendingDuplicate = null
                    executeSave(enqueuePrint)
                }) {
                    Text("Save separately")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDuplicate = null }) { Text("Review") }
            }
        )
    }

    // Private On-Screen Serial Dialog (when no thermal printer is used)
    showPrivateSerialDialog?.let { serial ->
        AlertDialog(
            onDismissRequest = { showPrivateSerialDialog = null },
            title = { Text("Private Guest Serial") },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = serial,
                        style = MaterialTheme.typography.displayLarge.copy(fontFamily = MonoFontFamily),
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("No guest name or amount shown.", style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                Button(onClick = { showPrivateSerialDialog = null }) { Text("Done") }
            }
        )
    }

    // Reversal & Replacement Correction Dialog
    correctingGift?.let { orig ->
        CorrectGiftDialog(
            original = orig,
            onDismiss = { correctingGift = null },
            onConfirm = { reason, newName, newTown, newPhone, newPaise, reprint ->
                val newLines = orig.lines.mapIndexed { idx, l ->
                    NewGiftLineInput(
                        lineType = l.lineType,
                        amountPaise = if (idx == 0 && newPaise != null) newPaise else l.amountPaise,
                        paymentStatus = l.paymentStatus,
                        weightMg = l.weightMg,
                        weightUnit = l.weightUnit,
                        itemDescription = l.itemDescription,
                        quantity = l.quantity,
                        estimatedValuePaise = l.estimatedValuePaise,
                        referenceNo = l.referenceNo
                    )
                }.ifEmpty {
                    listOf(NewGiftLineInput("CASH", newPaise ?: 0L, "CONFIRMED"))
                }
                onCorrectGift(orig.gift.giftId, reason, newName, newTown, newPhone, newLines, reprint)
                correctingGift = null
            }
        )
    }
}

@Composable
private fun GiftRecordCard(
    item: GiftWithLines,
    hideAmounts: Boolean,
    canCorrect: Boolean,
    canPrint: Boolean,
    onShowSerial: () -> Unit,
    onReprint: () -> Unit,
    onCorrect: () -> Unit
) {
    val g = item.gift
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (g.isReversed) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.surface
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = g.receiptNumber,
                        style = MaterialTheme.typography.titleMedium.copy(fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary
                    )
                    SyncStatusBadge(g.syncStatus)
                    if (g.isReversed) StatusPill("REVERSED", StatusTone.ERROR)
                }
                if (item.confirmedMonetaryPaise > 0L) {
                    Text(
                        text = IndianFormatters.formatRupees(item.confirmedMonetaryPaise, hideAmounts),
                        style = MaterialTheme.typography.titleLarge.copy(fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold),
                        color = if (g.isReversed) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (g.town.isNotBlank()) "${g.guestName} · ${g.town}" else g.guestName,
                        style = MaterialTheme.typography.titleMedium
                    )
                    val lineSummary = item.lines.joinToString(" · ") { l ->
                        when (l.lineType) {
                            "GOLD" -> "Gold ${IndianFormatters.formatWeightMg(l.weightMg, l.weightUnit)}"
                            "SILVER" -> "Silver ${IndianFormatters.formatWeightMg(l.weightMg, l.weightUnit)}"
                            "ARTICLE" -> "${l.quantity}× ${l.itemDescription}"
                            else -> "${l.lineType} ${IndianFormatters.formatRupees(l.amountPaise, hideAmounts)} (${l.paymentStatus.lowercase()})"
                        }
                    }
                    Text(lineSummary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (!g.correctionReason.isNullOrBlank()) {
                        Text("Note: ${g.correctionReason}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                    }
                }
                CallPhoneButton(phone = g.phone)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onShowSerial) { Text("Serial") }
                if (canPrint) {
                    TextButton(onClick = onReprint) {
                        Icon(Icons.Default.Print, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Copy")
                    }
                }
                if (canCorrect && !g.isReversed) {
                    TextButton(onClick = onCorrect) {
                        Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Correct")
                    }
                }
            }
        }
    }
}

@Composable
private fun AddMixedGiftLineDialog(
    onDismiss: () -> Unit,
    onAdd: (NewGiftLineInput) -> Unit
) {
    var type by remember { mutableStateOf("GOLD") }
    var weightText by remember { mutableStateOf("2") }
    var unit by remember { mutableStateOf("g") }
    var itemDesc by remember { mutableStateOf("") }
    var qtyText by remember { mutableStateOf("1") }
    var estValText by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add metal or article line") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("GOLD", "SILVER", "ARTICLE").forEach { t ->
                        FilterChip(selected = type == t, onClick = { type = t }, label = { Text(t) })
                    }
                }
                if (type == "GOLD" || type == "SILVER") {
                    OutlinedTextField(
                        value = weightText,
                        onValueChange = { weightText = it },
                        label = { Text("Weight ($unit)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("g", "mg", "sovereign").forEach { u ->
                            FilterChip(selected = unit == u, onClick = { unit = u }, label = { Text(u) })
                        }
                    }
                } else {
                    OutlinedTextField(value = itemDesc, onValueChange = { itemDesc = it }, label = { Text("Article description") }, singleLine = true)
                    OutlinedTextField(
                        value = qtyText,
                        onValueChange = { qtyText = it.filter { c -> c.isDigit() } },
                        label = { Text("Quantity") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true
                    )
                }
                OutlinedTextField(
                    value = estValText,
                    onValueChange = { estValText = it },
                    label = { Text("Estimated value ₹ (kept outside cash totals)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true
                )
            }
        },
        confirmButton = {
            Button(onClick = {
                val est = IndianFormatters.parseRupeesToPaise(estValText, allowZero = true) ?: 0L
                val line = if (type == "GOLD" || type == "SILVER") {
                    val mg = IndianFormatters.parseWeightToMg(weightText, unit) ?: 1000L
                    NewGiftLineInput(lineType = type, weightMg = mg, weightUnit = unit, itemDescription = itemDesc, estimatedValuePaise = est)
                } else {
                    NewGiftLineInput(
                        lineType = "ARTICLE",
                        itemDescription = itemDesc.ifBlank { "Gift article" },
                        quantity = qtyText.toIntOrNull()?.coerceAtLeast(1) ?: 1,
                        estimatedValuePaise = est
                    )
                }
                onAdd(line)
            }) { Text("Add") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun CorrectGiftDialog(
    original: GiftWithLines,
    onDismiss: () -> Unit,
    onConfirm: (String, String, String, String, Long?, Boolean) -> Unit
) {
    var reason by remember { mutableStateOf("") }
    var name by remember { mutableStateOf(original.gift.guestName) }
    var town by remember { mutableStateOf(original.gift.town) }
    var phone by remember { mutableStateOf(original.gift.phone) }
    var amountText by remember {
        mutableStateOf((original.confirmedMonetaryPaise / 100L).takeIf { it > 0 }?.toString().orEmpty())
    }
    var reprint by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Reverse & replace ${original.gift.receiptNumber}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Original receipt stays in audit trail as REVERSED. A linked replacement receipt will be issued.",
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedTextField(value = reason, onValueChange = { reason = it }, label = { Text("Reason for correction *") }, singleLine = true)
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Corrected name") }, singleLine = true)
                OutlinedTextField(value = town, onValueChange = { town = it }, label = { Text("Corrected town") }, singleLine = true)
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = { Text("Corrected amount ₹") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(checked = reprint, onCheckedChange = { reprint = it })
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Queue replacement slip", style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(
                enabled = reason.isNotBlank(),
                onClick = {
                    val paise = IndianFormatters.parseRupeesToPaise(amountText, allowZero = true)
                    onConfirm(reason, name, town, phone, paise, reprint)
                }
            ) { Text("Post correction") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
