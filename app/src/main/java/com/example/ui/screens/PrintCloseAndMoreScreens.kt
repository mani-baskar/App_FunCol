package com.example.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Print
import android.widget.Toast
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.core.format.IndianFormatters
import com.example.core.i18n.AppLanguage
import com.example.core.i18n.GiftTerm
import com.example.core.i18n.LocalStrings
import com.example.data.db.AppSettingsEntity
import com.example.data.db.CashCountEntity
import com.example.data.db.EventEntity
import com.example.data.db.HandoverEntity
import com.example.data.db.PrintJobEntity
import com.example.data.db.PrinterProfileEntity
import com.example.data.db.ReciprocalGiftEntity
import com.example.data.db.TemplateVersionEntity
import com.example.domain.PermissionGuard
import com.example.platform.OnDeviceSpeechController
import com.example.platform.PlatformIntents
import com.example.print.BluetoothPrinterTransport
import com.example.print.DitherMode
import com.example.print.PairedPrinterDevice
import com.example.print.SlipRenderSpec
import com.example.print.ThermalSlipRenderer
import com.example.recovery.RestorePreview
import com.example.ui.ActiveEventState
import com.example.ui.MoreSubScreen
import com.example.ui.components.CallPhoneButton
import com.example.ui.components.RestrictedScopeNotice
import com.example.ui.components.SectionHeading
import com.example.ui.components.StatusPill
import com.example.ui.components.StatusTone
import com.example.ui.theme.MonoFontFamily
import java.io.File
import java.util.UUID

@Composable
fun MoreHubScreen(
    state: ActiveEventState,
    settings: AppSettingsEntity,
    onSelectSub: (MoreSubScreen) -> Unit,
    onTogglePrivacyScreen: (Boolean) -> Unit,
    onDeleteLocalEvent: () -> Unit
) {
    val strings = LocalStrings.current
    val isOwner = PermissionGuard.canInviteRevokeCloseExportOrRestore(state.membership)
    val event = state.event ?: return
    var showDeleteConfirm by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            MoreMenuRow(
                icon = Icons.Default.Groups,
                title = strings.team,
                subtitle = if (isOwner) "Pair home Wi-Fi counters, approve joiners, revoke & review" else "Sync pending counter entries to Owner",
                onClick = { onSelectSub(MoreSubScreen.TEAM_SYNC) },
                tag = "more_team_sync"
            )
        }
        item {
            MoreMenuRow(
                icon = Icons.Default.Print,
                title = strings.printStudio,
                subtitle = "58mm 384-dot thermal preview, dithering, calibration & Bluetooth queue",
                onClick = { onSelectSub(MoreSubScreen.PRINT_STUDIO) },
                tag = "more_print_studio"
            )
        }
        if (isOwner) {
            item {
                MoreMenuRow(
                    icon = Icons.Default.Assessment,
                    title = strings.closeEvent,
                    subtitle = "Denomination cash count, handovers, PDF & CSV registers, close/reopen",
                    onClick = { onSelectSub(MoreSubScreen.CLOSE_REPORTS) },
                    tag = "more_close_reports"
                )
            }
            item {
                MoreMenuRow(
                    icon = Icons.Default.Backup,
                    title = strings.backup,
                    subtitle = "Encrypted offline archive export/restore & optional Drive status",
                    onClick = { onSelectSub(MoreSubScreen.BACKUP) },
                    tag = "more_backup"
                )
            }
        }
        item {
            MoreMenuRow(
                icon = Icons.Default.Language,
                title = strings.languageSettings,
                subtitle = "English / தமிழ் switching, Moi/Shagun term, offline speech readiness",
                onClick = { onSelectSub(MoreSubScreen.LANGUAGE) },
                tag = "more_language"
            )
        }
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(strings.privacyScreen, style = MaterialTheme.typography.titleSmall)
                        Text("Block screenshots and redact Recents preview (FLAG_SECURE)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = settings.privacyScreenEnabled, onCheckedChange = onTogglePrivacyScreen)
                }
            }
        }
        if (isOwner && !event.isSample) {
            item {
                OutlinedButton(
                    onClick = { showDeleteConfirm = true },
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Icon(Icons.Default.DeleteForever, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Remove local event from this phone", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Remove local event?") },
            text = { Text("This deletes ${event.name} from this device only. Previously paired devices or exported backups keep their own copies.") },
            confirmButton = {
                Button(onClick = { showDeleteConfirm = false; onDeleteLocalEvent() }) { Text("Remove") }
            },
            dismissButton = { TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun MoreMenuRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    tag: String
) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).testTag(tag),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(26.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PrintStudioScreen(
    state: ActiveEventState,
    printerProfiles: List<PrinterProfileEntity>,
    printerTransport: BluetoothPrinterTransport,
    onSaveTemplate: (TemplateVersionEntity) -> Unit,
    onSelectPrinter: (String, String) -> Unit,
    onRetryJob: (PrintJobEntity) -> Unit,
    onSkipJob: (PrintJobEntity) -> Unit,
    onPrintCalibration: (DitherMode) -> Unit
) {
    val context = LocalContext.current
    val event = state.event ?: return
    val activeProfile = printerProfiles.firstOrNull { it.isDefault } ?: printerProfiles.firstOrNull()

    var selectedType by rememberSaveable { mutableStateOf("KEEPSAKE") }
    val currentTemplate = state.templates.firstOrNull { it.templateType == selectedType }
        ?: TemplateVersionEntity(
            templateId = "${event.eventId}_$selectedType",
            eventId = event.eventId,
            templateType = selectedType,
            title = selectedType,
            coupleNames = event.hostNames.ifBlank { event.name },
            dateLine = event.eventDate,
            updatedAt = System.currentTimeMillis()
        )

    var coupleNames by remember(currentTemplate.templateId) { mutableStateOf(currentTemplate.coupleNames) }
    var wishTamil by remember(currentTemplate.templateId) { mutableStateOf(currentTemplate.wishTamil) }
    var wishEnglish by remember(currentTemplate.templateId) { mutableStateOf(currentTemplate.wishEnglish) }
    var showAmount by remember(currentTemplate.templateId) { mutableStateOf(currentTemplate.showAmount) }
    var photoPath by remember(currentTemplate.templateId) { mutableStateOf(currentTemplate.photoPath) }
    var ditherMode by remember(currentTemplate.templateId) {
        mutableStateOf(runCatching { DitherMode.valueOf(currentTemplate.ditherMode) }.getOrDefault(DitherMode.ATKINSON))
    }
    var brightness by remember(currentTemplate.templateId) { mutableFloatStateOf(currentTemplate.brightness) }
    var contrast by remember(currentTemplate.templateId) { mutableFloatStateOf(currentTemplate.contrast) }
    var blackThreshold by remember(currentTemplate.templateId) { mutableIntStateOf(currentTemplate.blackThreshold) }
    var showCalibration by rememberSaveable { mutableStateOf(false) }

    var bondedPrinters by remember { mutableStateOf<List<PairedPrinterDevice>>(emptyList()) }
    var btStatusMsg by remember { mutableStateOf<String?>(null) }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            photoPath = PlatformIntents.copyUriToPrivateMedia(context, uri, "keepsake_photo")
        }
    }

    val btPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        printerTransport.listBondedPrinters().fold(
            onSuccess = { list ->
                bondedPrinters = list
                btStatusMsg = if (list.isEmpty()) "No paired Bluetooth devices found. Pair your 58mm printer in Android Bluetooth settings first." else "Found ${list.size} paired Bluetooth device(s)."
            },
            onFailure = { btStatusMsg = it.message }
        )
    }

    val previewBitmap = remember(
        showCalibration, selectedType, coupleNames, wishTamil, wishEnglish, showAmount, photoPath, ditherMode, brightness, contrast, blackThreshold
    ) {
        if (showCalibration) {
            ThermalSlipRenderer.renderCalibrationStrip(384, ditherMode)
        } else {
            ThermalSlipRenderer.renderSlipBitmap(
                context,
                SlipRenderSpec(
                    eventName = event.name,
                    humanEventId = event.humanId,
                    receiptNumber = "A-0042",
                    guestName = "ரவி (Ravi)",
                    town = "திருச்சி",
                    confirmedAmountPaise = 100_100L,
                    nonMoneySummary = "",
                    templateType = selectedType,
                    coupleNames = coupleNames,
                    dateLine = event.eventDate,
                    wishTamil = wishTamil,
                    wishEnglish = wishEnglish,
                    showAmount = showAmount,
                    showQr = false,
                    isCopy = false,
                    photoPath = photoPath,
                    ditherMode = ditherMode,
                    brightness = brightness,
                    contrast = contrast,
                    blackThreshold = blackThreshold
                )
            )
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Template Selector
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("SERIAL_ONLY" to "Serial only", "KEEPSAKE" to "Keepsake", "ACKNOWLEDGEMENT" to "Acknowledgement").forEach { (code, label) ->
                    FilterChip(
                        selected = !showCalibration && selectedType == code,
                        onClick = { showCalibration = false; selectedType = code },
                        label = { Text(label) }
                    )
                }
                FilterChip(
                    selected = showCalibration,
                    onClick = { showCalibration = !showCalibration },
                    label = { Text("Calibration strip") }
                )
            }
        }

        // Exact 384-dot 58mm Monochrome Paper Preview
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFFECEAE4)),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp).fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "58 mm Paper Preview (384 dots · ${ditherMode.label})",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color(0xFF333333)
                    )
                    Surface(
                        color = Color.White,
                        shadowElevation = 2.dp,
                        modifier = Modifier.widthIn(max = 320.dp)
                    ) {
                        Image(
                            bitmap = previewBitmap.asImageBitmap(),
                            contentDescription = "58mm monochrome slip preview",
                            contentScale = ContentScale.FillWidth,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }

        // Editor Controls
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Layout & Monochrome Controls", style = MaterialTheme.typography.titleMedium)

                    OutlinedTextField(value = coupleNames, onValueChange = { coupleNames = it }, label = { Text("Couple / Host line") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = wishTamil, onValueChange = { wishTamil = it }, label = { Text("Tamil wish") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = wishEnglish, onValueChange = { wishEnglish = it }, label = { Text("English footer") }, singleLine = true, modifier = Modifier.fillMaxWidth())

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Show confirmed amount on slip (opt-in)", style = MaterialTheme.typography.bodySmall)
                        Switch(checked = showAmount, onCheckedChange = { showAmount = it })
                    }

                    OutlinedButton(
                        onClick = { photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (photoPath == null) "Pick couple portrait (for Keepsake)" else "Portrait attached ✓ (change)")
                    }

                    Text("Dithering algorithm", style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        DitherMode.entries.forEach { m ->
                            FilterChip(selected = ditherMode == m, onClick = { ditherMode = m }, label = { Text(m.label) })
                        }
                    }

                    Text("Brightness (${String.format("%.2f", brightness)})", style = MaterialTheme.typography.labelSmall)
                    Slider(value = brightness, onValueChange = { brightness = it }, valueRange = -0.35f..0.35f)
                    Text("Contrast (${String.format("%.2f", contrast)})", style = MaterialTheme.typography.labelSmall)
                    Slider(value = contrast, onValueChange = { contrast = it }, valueRange = 0.6f..1.6f)
                    Text("Black threshold ($blackThreshold)", style = MaterialTheme.typography.labelSmall)
                    Slider(value = blackThreshold.toFloat(), onValueChange = { blackThreshold = it.toInt() }, valueRange = 70f..200f)

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = {
                                onSaveTemplate(
                                    currentTemplate.copy(
                                        coupleNames = coupleNames,
                                        wishTamil = wishTamil,
                                        wishEnglish = wishEnglish,
                                        showAmount = showAmount,
                                        photoPath = photoPath,
                                        ditherMode = ditherMode.name,
                                        brightness = brightness,
                                        contrast = contrast,
                                        blackThreshold = blackThreshold
                                    )
                                )
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text("Save template") }
                        OutlinedButton(
                            onClick = { onPrintCalibration(ditherMode) },
                            modifier = Modifier.weight(1f)
                        ) { Text("Test calibration") }
                    }
                }
            }
        }

        // Bluetooth Printer Profile Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Bluetooth, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("58 mm Bluetooth Printer", style = MaterialTheme.typography.titleMedium)
                    }
                    Text(
                        text = if (activeProfile?.macAddress.isNullOrBlank()) {
                            "Active profile: ${activeProfile?.name ?: "384-dot trial"} · No Bluetooth MAC paired yet."
                        } else {
                            "Paired: ${activeProfile?.name} (${activeProfile?.macAddress})"
                        },
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedButton(
                        onClick = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                btPermissionLauncher.launch(
                                    arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN)
                                )
                            } else {
                                btPermissionLauncher.launch(emptyArray())
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Find paired Bluetooth printers") }
                    btStatusMsg?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    bondedPrinters.forEach { dev ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(dev.name, style = MaterialTheme.typography.titleSmall)
                                Text(dev.macAddress, style = MaterialTheme.typography.labelSmall, fontFamily = MonoFontFamily)
                            }
                            Button(onClick = { onSelectPrinter(dev.name, dev.macAddress) }) { Text("Use") }
                        }
                    }
                }
            }
        }

        // Independent Persistent Print Queue (spec §7, T12)
        item { SectionHeading("Print Queue (${state.printJobs.size})") }
        items(state.printJobs, key = { it.jobId }) { job ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "${job.receiptNumber}${if (job.isCopy) " (COPY)" else ""} · ${job.templateType}",
                            style = MaterialTheme.typography.titleSmall.copy(fontFamily = MonoFontFamily)
                        )
                        StatusPill(
                            text = job.status,
                            tone = when (job.status) {
                                "SENT" -> StatusTone.SUCCESS
                                "OUTCOME_UNKNOWN" -> StatusTone.WARNING
                                "FAILED" -> StatusTone.ERROR
                                else -> StatusTone.PRIMARY
                            }
                        )
                    }
                    if (!job.errorMessage.isNullOrBlank()) {
                        Text(job.errorMessage, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                    if (job.status == "OUTCOME_UNKNOWN") {
                        Text(
                            text = "Inspect physical paper before retrying to avoid printing twice.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    if (job.status != "SENT") {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { onRetryJob(job) }) { Text("Print / Retry") }
                            OutlinedButton(onClick = { onSkipJob(job) }) { Text("Skip") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun CloseEventScreen(
    state: ActiveEventState,
    hideAmounts: Boolean,
    onToggleFreeze: (Boolean) -> Unit,
    onRecordHandover: (HandoverEntity) -> Unit,
    onRecordCashCount: (CashCountEntity) -> Unit,
    onExportCsv: (Boolean, (File) -> Unit) -> Unit,
    onExportPdf: (Boolean, (File) -> Unit) -> Unit,
    onCloseEvent: () -> Unit,
    onReopenEvent: (String) -> Unit
) {
    val context = LocalContext.current
    val event = state.event ?: return
    val summary = state.familySummary
    if (!PermissionGuard.canInviteRevokeCloseExportOrRestore(state.membership)) {
        Column(modifier = Modifier.padding(16.dp)) {
            RestrictedScopeNotice("Only the event Owner can reconcile cash, export registers, or close/reopen the event.")
        }
        return
    }

    var stationCode by rememberSaveable { mutableStateOf("A") }
    val latestCount = remember(state.cashCounts, stationCode) {
        state.cashCounts
            .filter { it.stationCode == stationCode }
            .maxByOrNull { it.createdAt }
    }
    var c500 by remember(stationCode, latestCount?.countId) { mutableStateOf((latestCount?.d500 ?: 0).toString()) }
    var c200 by remember(stationCode, latestCount?.countId) { mutableStateOf((latestCount?.d200 ?: 0).toString()) }
    var c100 by remember(stationCode, latestCount?.countId) { mutableStateOf((latestCount?.d100 ?: 0).toString()) }
    var c50 by remember(stationCode, latestCount?.countId) { mutableStateOf((latestCount?.d50 ?: 0).toString()) }
    var c20 by remember(stationCode, latestCount?.countId) { mutableStateOf((latestCount?.d20 ?: 0).toString()) }
    var c10 by remember(stationCode, latestCount?.countId) { mutableStateOf((latestCount?.d10 ?: 0).toString()) }
    var coinsRs by remember(stationCode, latestCount?.countId) {
        val cPaise = latestCount?.coinsPaise ?: 0L
        mutableStateOf(
            if (cPaise == 0L) "0"
            else if (cPaise % 100L == 0L) (cPaise / 100L).toString()
            else String.format("%.2f", cPaise / 100.0)
        )
    }
    var varianceReason by remember(stationCode, latestCount?.countId) { mutableStateOf(latestCount?.reason.orEmpty()) }

    var handoverAmount by rememberSaveable { mutableStateOf("") }
    var handoverDirection by rememberSaveable { mutableStateOf("TO_OWNER") }
    var includePhones by rememberSaveable { mutableStateOf(false) }
    var showReopenDialog by remember { mutableStateOf(false) }
    var pendingSaveFile by remember { mutableStateOf<File?>(null) }

    val savePdfLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        val src = pendingSaveFile
        if (uri != null && src != null && src.exists()) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    src.inputStream().use { it.copyTo(out) }
                }
            }.onSuccess {
                Toast.makeText(context, "Saved PDF report to device.", Toast.LENGTH_SHORT).show()
            }.onFailure {
                Toast.makeText(context, "Could not save PDF: ${it.message}", Toast.LENGTH_SHORT).show()
            }
        }
        pendingSaveFile = null
    }

    val saveCsvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        val src = pendingSaveFile
        if (uri != null && src != null && src.exists()) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    src.inputStream().use { it.copyTo(out) }
                }
            }.onSuccess {
                Toast.makeText(context, "Saved CSV register to device.", Toast.LENGTH_SHORT).show()
            }.onFailure {
                Toast.makeText(context, "Could not save CSV: ${it.message}", Toast.LENGTH_SHORT).show()
            }
        }
        pendingSaveFile = null
    }

    val countedPaise = ((c500.toLongOrNull() ?: 0L) * 500L +
        (c200.toLongOrNull() ?: 0L) * 200L +
        (c100.toLongOrNull() ?: 0L) * 100L +
        (c50.toLongOrNull() ?: 0L) * 50L +
        (c20.toLongOrNull() ?: 0L) * 20L +
        (c10.toLongOrNull() ?: 0L) * 10L) * 100L +
        (IndianFormatters.parseRupeesToPaise(coinsRs, allowZero = true) ?: 0L)

    val expectedStationPaise = summary?.stationSummaries?.firstOrNull { it.stationCode == stationCode }?.expectedCashPaise ?: 0L
    val liveVariance = countedPaise - expectedStationPaise

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Step 1: Freeze intake
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("1. Freeze counter intake", style = MaterialTheme.typography.titleMedium)
                        Text("Pause new gifts while collecting counters & counting cash.", style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(checked = event.intakeFrozen, enabled = !event.isClosed, onCheckedChange = onToggleFreeze)
                }
            }
        }

        // Step 2: Cash Handover
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("2. Cash handover (Station $stationCode)", style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("TO_OWNER" to "To owner", "AUTHORISED_PAYOUT" to "Payout", "CASH_REFUND" to "Refund").forEach { (code, label) ->
                            FilterChip(selected = handoverDirection == code, onClick = { handoverDirection = code }, label = { Text(label) })
                        }
                    }
                    OutlinedTextField(
                        value = handoverAmount,
                        onValueChange = { handoverAmount = it },
                        label = { Text("Amount ₹") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        enabled = !event.isClosed && (IndianFormatters.parseRupeesToPaise(handoverAmount) ?: 0L) > 0L,
                        onClick = {
                            val paise = IndianFormatters.parseRupeesToPaise(handoverAmount) ?: return@Button
                            onRecordHandover(
                                HandoverEntity(
                                    handoverId = UUID.randomUUID().toString(),
                                    eventId = event.eventId,
                                    stationCode = stationCode,
                                    direction = handoverDirection,
                                    amountPaise = paise,
                                    payerName = "Station $stationCode",
                                    receiverName = "Owner",
                                    payerConfirmed = true,
                                    receiverConfirmed = true,
                                    createdAt = System.currentTimeMillis()
                                )
                            )
                            handoverAmount = ""
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Confirm cash handover") }
                }
            }
        }

        // Step 3: Denomination Count
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("3. Physical denomination count (Station $stationCode)", style = MaterialTheme.typography.titleMedium)
                    if (latestCount != null) {
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Last saved count: ${IndianFormatters.formatRupees(latestCount.totalCountedPaise, hideAmounts)}",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontFamily = MonoFontFamily
                                    )
                                    Text(
                                        text = "Saved ${IndianFormatters.formatTimestamp(latestCount.createdAt)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                }
                                StatusPill(
                                    text = when {
                                        latestCount.variancePaise == 0L -> "Matched"
                                        latestCount.variancePaise < 0L -> "Short ${IndianFormatters.formatRupees(-latestCount.variancePaise, hideAmounts)}"
                                        else -> "Over ${IndianFormatters.formatRupees(latestCount.variancePaise, hideAmounts)}"
                                    },
                                    tone = if (latestCount.variancePaise == 0L) StatusTone.SUCCESS else StatusTone.ERROR
                                )
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = c500, onValueChange = { c500 = it.filter(Char::isDigit) }, label = { Text("₹500") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = c200, onValueChange = { c200 = it.filter(Char::isDigit) }, label = { Text("₹200") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = c100, onValueChange = { c100 = it.filter(Char::isDigit) }, label = { Text("₹100") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = c50, onValueChange = { c50 = it.filter(Char::isDigit) }, label = { Text("₹50") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = c20, onValueChange = { c20 = it.filter(Char::isDigit) }, label = { Text("₹20") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = c10, onValueChange = { c10 = it.filter(Char::isDigit) }, label = { Text("₹10") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.weight(1f))
                    }
                    OutlinedTextField(value = coinsRs, onValueChange = { coinsRs = it }, label = { Text("Coins / Custom ₹") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.fillMaxWidth())

                    Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text("Counted: ${IndianFormatters.formatRupees(countedPaise, hideAmounts)}", style = MaterialTheme.typography.titleSmall, fontFamily = MonoFontFamily)
                            Text("Expected drawer: ${IndianFormatters.formatRupees(expectedStationPaise, hideAmounts)}", style = MaterialTheme.typography.bodySmall, fontFamily = MonoFontFamily)
                            Text(
                                text = "Variance: ${IndianFormatters.formatRupees(liveVariance, hideAmounts)} ${if (liveVariance < 0) "(Short)" else if (liveVariance > 0) "(Over)" else "(Exact)"}",
                                style = MaterialTheme.typography.titleSmall,
                                color = if (liveVariance == 0L) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error
                            )
                        }
                    }

                    OutlinedTextField(value = varianceReason, onValueChange = { varianceReason = it }, label = { Text("Discrepancy / count note") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Button(
                        enabled = !event.isClosed,
                        onClick = {
                            onRecordCashCount(
                                CashCountEntity(
                                    countId = UUID.randomUUID().toString(),
                                    eventId = event.eventId,
                                    stationCode = stationCode,
                                    d500 = c500.toIntOrNull() ?: 0,
                                    d200 = c200.toIntOrNull() ?: 0,
                                    d100 = c100.toIntOrNull() ?: 0,
                                    d50 = c50.toIntOrNull() ?: 0,
                                    d20 = c20.toIntOrNull() ?: 0,
                                    d10 = c10.toIntOrNull() ?: 0,
                                    coinsPaise = IndianFormatters.parseRupeesToPaise(coinsRs, allowZero = true) ?: 0L,
                                    totalCountedPaise = countedPaise,
                                    expectedPaise = expectedStationPaise,
                                    variancePaise = liveVariance,
                                    reason = varianceReason.trim(),
                                    operatorName = "Owner",
                                    createdAt = System.currentTimeMillis()
                                )
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Save physical count") }
                }
            }
        }

        // Step 4: Owner-only PDF & CSV Exports
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("4. Owner Reports (Report v${event.reportVersion})", style = MaterialTheme.typography.titleMedium)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Include unredacted phone numbers", style = MaterialTheme.typography.bodySmall)
                        Switch(checked = includePhones, onCheckedChange = { includePhones = it })
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = {
                                onExportPdf(includePhones) { f ->
                                    pendingSaveFile = f
                                    savePdfLauncher.launch(f.name)
                                }
                            },
                            modifier = Modifier.weight(1f).height(48.dp)
                        ) {
                            Icon(Icons.Default.SaveAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Save PDF")
                        }
                        OutlinedButton(
                            onClick = {
                                onExportPdf(includePhones) { f ->
                                    PlatformIntents.shareFile(context, f, "application/pdf", "Share FunCol PDF Register")
                                }
                            },
                            modifier = Modifier.weight(1f).height(48.dp)
                        ) {
                            Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Share PDF")
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = {
                                onExportCsv(includePhones) { f ->
                                    pendingSaveFile = f
                                    saveCsvLauncher.launch(f.name)
                                }
                            },
                            modifier = Modifier.weight(1f).height(48.dp)
                        ) {
                            Icon(Icons.Default.SaveAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Save CSV")
                        }
                        OutlinedButton(
                            onClick = {
                                onExportCsv(includePhones) { f ->
                                    PlatformIntents.shareFile(context, f, "text/csv", "Share FunCol CSV Register")
                                }
                            },
                            modifier = Modifier.weight(1f).height(48.dp)
                        ) {
                            Icon(Icons.Default.TableChart, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Share CSV")
                        }
                    }
                }
            }
        }

        // Step 5: Close Read-Only / Reopen
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("5. Finalize & Close", style = MaterialTheme.typography.titleMedium)
                    if (!event.isClosed) {
                        Button(onClick = onCloseEvent, modifier = Modifier.fillMaxWidth().height(50.dp)) {
                            Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Close event read-only")
                        }
                    } else {
                        StatusPill("CLOSED READ-ONLY · Report v${event.reportVersion}", StatusTone.SUCCESS)
                        OutlinedButton(onClick = { showReopenDialog = true }, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                            Icon(Icons.Default.LockOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Reopen event with reason (no extra fee)")
                        }
                    }
                }
            }
        }
    }

    if (showReopenDialog) {
        var reason by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showReopenDialog = false },
            title = { Text("Reopen closed event") },
            text = {
                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it },
                    label = { Text("Reason for reopening *") },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(enabled = reason.isNotBlank(), onClick = { showReopenDialog = false; onReopenEvent(reason) }) {
                    Text("Reopen (v${event.reportVersion + 1})")
                }
            },
            dismissButton = { TextButton(onClick = { showReopenDialog = false }) { Text("Cancel") } }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackupRestoreScreen(
    events: List<EventEntity>,
    activeEventId: String?,
    settings: AppSettingsEntity,
    restorePreview: RestorePreview?,
    onCreateBackup: (String, String, (ByteArray, String) -> Unit) -> Unit,
    onStageRestore: (ByteArray, String) -> Unit,
    onConfirmRestore: () -> Unit,
    onClearPreview: () -> Unit,
    onBack: (() -> Unit)? = null
) {
    if (onBack != null) BackHandler(onBack = onBack)
    val context = LocalContext.current
    val ownedEvents = events.filter { !it.isSample }
    var selectedEventId by rememberSaveable { mutableStateOf(activeEventId ?: ownedEvents.firstOrNull()?.eventId.orEmpty()) }
    var passphrase by rememberSaveable { mutableStateOf("") }
    var confirmPass by rememberSaveable { mutableStateOf("") }
    var restorePass by rememberSaveable { mutableStateOf("") }
    var pendingBackupBytes by remember { mutableStateOf<ByteArray?>(null) }

    val saveBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        val bytes = pendingBackupBytes
        if (uri != null && bytes != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(bytes)
                }
            }.onSuccess {
                Toast.makeText(context, "Encrypted backup saved to device.", Toast.LENGTH_SHORT).show()
            }.onFailure {
                Toast.makeText(context, "Could not save backup: ${it.message}", Toast.LENGTH_SHORT).show()
            }
        }
        pendingBackupBytes = null
    }

    val openArchiveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            if (bytes != null) onStageRestore(bytes, restorePass)
        }
    }

    val content: @Composable (PaddingValues) -> Unit = { pad ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Optional Drive honest state (spec §8)
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(modifier = Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.CloudOff, contentDescription = null)
                        Column {
                            Text("Google Drive Backup (Optional · Offline Ready)", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Drive OAuth (drive.file) is disabled in this offline pilot build. Local AES-256-GCM encrypted export & restore work 100% offline below.",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }

            item {
                Text("Last verified backup: ${settings.lastBackupSummary} (${IndianFormatters.formatTimestamp(settings.lastBackupAt)})", style = MaterialTheme.typography.labelMedium)
            }

            // Export Encrypted Backup
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Create Encrypted Local Backup", style = MaterialTheme.typography.titleMedium)
                        Text("Encrypted with AES-256-GCM + PBKDF2. Excludes passwords, sessions, and private device keys. Losing your passphrase prevents recovery.", style = MaterialTheme.typography.bodySmall)
                        if (ownedEvents.isEmpty()) {
                            Text("Create an event first to back it up.", style = MaterialTheme.typography.bodySmall)
                        } else {
                            ownedEvents.forEach { ev ->
                                FilterChip(
                                    selected = selectedEventId == ev.eventId,
                                    onClick = { selectedEventId = ev.eventId },
                                    label = { Text("${ev.name} (${ev.humanId})") }
                                )
                            }
                            OutlinedTextField(value = passphrase, onValueChange = { passphrase = it }, label = { Text("Recovery passphrase (min 6 chars)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(value = confirmPass, onValueChange = { confirmPass = it }, label = { Text("Confirm recovery passphrase") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            Button(
                                enabled = selectedEventId.isNotBlank() && passphrase.length >= 6 && passphrase == confirmPass,
                                onClick = {
                                    onCreateBackup(selectedEventId, passphrase) { bytes, filename ->
                                        pendingBackupBytes = bytes
                                        saveBackupLauncher.launch(filename)
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("backup_save_device_btn")
                            ) {
                                Icon(Icons.Default.SaveAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Save to device (.funcolbak)")
                            }
                            OutlinedButton(
                                enabled = selectedEventId.isNotBlank() && passphrase.length >= 6 && passphrase == confirmPass,
                                onClick = {
                                    onCreateBackup(selectedEventId, passphrase) { bytes, filename ->
                                        val dir = File(context.filesDir, "exports").apply { mkdirs() }
                                        val f = File(dir, filename).apply { writeBytes(bytes) }
                                        PlatformIntents.shareFile(context, f, "application/octet-stream", "Share encrypted FunCol backup")
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("backup_share_btn")
                            ) {
                                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Share encrypted .funcolbak")
                            }
                        }
                    }
                }
            }

            // Restore from Archive
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Verify & Restore Archive", style = MaterialTheme.typography.titleMedium)
                        OutlinedTextField(value = restorePass, onValueChange = { restorePass = it }, label = { Text("Archive recovery passphrase") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedButton(
                            enabled = restorePass.length >= 6,
                            onClick = { openArchiveLauncher.launch(arrayOf("*/*")) },
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) {
                            Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Select .funcolbak to verify")
                        }
                    }
                }
            }
        }
    }

    if (onBack != null) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("Backup & Restore") },
                    navigationIcon = {
                        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
                )
            },
            content = content
        )
    } else {
        content(PaddingValues(0.dp))
    }

    restorePreview?.let { preview ->
        AlertDialog(
            onDismissRequest = onClearPreview,
            title = { Text("Verified archive ready to restore") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Event: ${preview.eventName} (${preview.humanEventId})")
                    Text("Gifts: ${preview.giftCount} · Expenses: ${preview.expenseCount}")
                    Text("Archive status: ${if (preview.isPartial) "Partial" else "Complete"} · Schema v${preview.schemaVersion}")
                    Text("Restoring replaces this event atomically (amounts will never be added twice) and rotates ownership to this device.")
                }
            },
            confirmButton = { Button(onClick = onConfirmRestore) { Text("Apply restore") } },
            dismissButton = { TextButton(onClick = onClearPreview) { Text("Cancel") } }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun LanguageSettingsScreen(
    settings: AppSettingsEntity,
    speechController: OnDeviceSpeechController,
    onChangeLanguage: (String) -> Unit,
    onChangeGiftTerm: (String) -> Unit,
    onBack: (() -> Unit)? = null
) {
    if (onBack != null) BackHandler(onBack = onBack)
    val strings = LocalStrings.current
    val readiness = speechController.checkReadiness()

    val body: @Composable (PaddingValues) -> Unit = { pad ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(strings.activeLanguageHeading, style = MaterialTheme.typography.titleMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            AppLanguage.entries.forEach { lang ->
                                FilterChip(
                                    selected = settings.languageCode == lang.code,
                                    onClick = { onChangeLanguage(lang.code) },
                                    label = { Text("${lang.nativeLabel} (${lang.englishLabel})") },
                                    modifier = Modifier.testTag("lang_chip_${lang.code}")
                                )
                            }
                        }
                        Text(strings.languagePreserveHint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(strings.preferredGiftTermHeading, style = MaterialTheme.typography.titleMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            GiftTerm.entries.forEach { term ->
                                FilterChip(
                                    selected = settings.giftTermCode == term.code,
                                    onClick = { onChangeGiftTerm(term.code) },
                                    label = { Text("${term.enLabel} / ${term.taLabel}") }
                                )
                            }
                        }
                    }
                }
            }

            // Three separate readiness checks (spec §5)
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(strings.readinessChecksHeading, style = MaterialTheme.typography.titleMedium)
                        ReadinessRow(strings.readinessUiTitle, strings.readinessUiStatus, true)
                        ReadinessRow(strings.readinessSpeechTitle, readiness.label, readiness == com.example.platform.SpeechReadinessState.READY)
                        ReadinessRow(strings.readinessTamilFontTitle, strings.readinessTamilFontStatus, true)
                    }
                }
            }
        }
    }

    if (onBack != null) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(strings.languageSettings) },
                    navigationIcon = {
                        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
                )
            },
            content = body
        )
    } else {
        body(PaddingValues(0.dp))
    }
}

@Composable
private fun ReadinessRow(title: String, status: String, ok: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(
            imageVector = if (ok) Icons.Default.CheckCircle else Icons.Default.Warning,
            contentDescription = null,
            tint = if (ok) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.secondary
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReciprocalHistoryScreen(
    records: List<ReciprocalGiftEntity>,
    onAddRecord: (ReciprocalGiftEntity) -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    var showAdd by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Private Given & Received") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        }
    ) { pad ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Text(
                    "Private family custodian history across occasions. Amounts never appear in shared counter autocomplete.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            item {
                Button(onClick = { showAdd = true }, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Add given or received record")
                }
            }
            items(records, key = { it.recordId }) { rec ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                StatusPill(rec.direction, if (rec.direction == "RECEIVED") StatusTone.SUCCESS else StatusTone.PRIMARY)
                                Text(IndianFormatters.formatRupees(rec.amountPaise), style = MaterialTheme.typography.titleMedium.copy(fontFamily = MonoFontFamily))
                            }
                            Text("${rec.personName} · ${rec.town}", style = MaterialTheme.typography.titleSmall)
                            Text("${rec.occasionName} (${rec.eventDate})", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (rec.reminderDate.isNotBlank()) {
                                Text("Upcoming reminder: ${rec.reminderDate}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                        CallPhoneButton(phone = rec.phone)
                    }
                }
            }
        }
    }

    if (showAdd) {
        var name by remember { mutableStateOf("") }
        var town by remember { mutableStateOf("") }
        var phone by remember { mutableStateOf("") }
        var occasion by remember { mutableStateOf("") }
        var date by remember { mutableStateOf("18 Dec 2026") }
        var amount by remember { mutableStateOf("1001") }
        var direction by remember { mutableStateOf("GIVEN") }
        var reminder by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text("Record family gift history") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = direction == "GIVEN", onClick = { direction = "GIVEN" }, label = { Text("GIVEN") })
                        FilterChip(selected = direction == "RECEIVED", onClick = { direction = "RECEIVED" }, label = { Text("RECEIVED") })
                    }
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Person / Household *") }, singleLine = true)
                    OutlinedTextField(value = town, onValueChange = { town = it }, label = { Text("Town") }, singleLine = true)
                    OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Phone") }, singleLine = true)
                    OutlinedTextField(value = occasion, onValueChange = { occasion = it }, label = { Text("Occasion *") }, singleLine = true)
                    OutlinedTextField(value = amount, onValueChange = { amount = it }, label = { Text("Amount ₹ *") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                    OutlinedTextField(value = reminder, onValueChange = { reminder = it }, label = { Text("Reminder date (optional)") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(
                    enabled = name.isNotBlank() && occasion.isNotBlank(),
                    onClick = {
                        val paise = IndianFormatters.parseRupeesToPaise(amount, allowZero = true) ?: 0L
                        onAddRecord(
                            ReciprocalGiftEntity(
                                recordId = UUID.randomUUID().toString(),
                                personName = name.trim(),
                                normalizedName = IndianFormatters.normalizeSearchText(name),
                                town = town.trim(),
                                normalizedTown = IndianFormatters.normalizeSearchText(town),
                                phone = phone.trim(),
                                direction = direction,
                                occasionName = occasion.trim(),
                                eventDate = date,
                                amountPaise = paise,
                                reminderDate = reminder.trim(),
                                createdAt = System.currentTimeMillis()
                            )
                        )
                        showAdd = false
                    }
                ) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showAdd = false }) { Text("Cancel") } }
        )
    }
}
