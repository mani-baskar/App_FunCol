package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.format.IndianFormatters
import com.example.data.db.EventEntity
import com.example.domain.PermissionGuard
import com.example.identity.EventRole
import com.example.platform.PlatformIntents
import com.example.transfer.LocalWifiSyncEngine
import com.example.ui.ActiveEventState
import com.example.ui.components.InviteVisualMatrix
import com.example.ui.components.SectionHeading
import com.example.ui.components.StatusPill
import com.example.ui.components.StatusTone
import com.example.ui.theme.MonoFontFamily
import java.io.File

/**
 * Join by ID screen (spec §4):
 * - Auto-discovers nearby FunCol owner phones on the same home Wi-Fi / hotspot via NsdManager.
 * - Supports typing Event ID + 6-digit verification code (and direct Owner IP:Port fallback if router blocks mDNS).
 * - Never invents a fake event when no real Owner approves (T05).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JoinByIdScreen(
    wifiSyncEngine: LocalWifiSyncEngine,
    onRequestJoin: (
        host: String,
        port: Int,
        humanEventId: String,
        verificationCode: String,
        secretToken: String,
        onResult: (Result<EventEntity>) -> Unit
    ) -> Unit,
    onJoinedOpen: (String) -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val clipboard = LocalClipboardManager.current
    val discoveredPeers by wifiSyncEngine.discoveredPeers.collectAsStateWithLifecycle()
    val isScanning by wifiSyncEngine.isScanning.collectAsStateWithLifecycle()

    var eventIdInput by rememberSaveable { mutableStateOf("") }
    var endpointInput by rememberSaveable { mutableStateOf("") }
    var verificationCode by rememberSaveable { mutableStateOf("") }
    var secretToken by rememberSaveable { mutableStateOf("") }
    var isConnecting by rememberSaveable { mutableStateOf(false) }
    var statusError by rememberSaveable { mutableStateOf<String?>(null) }
    var statusInfo by rememberSaveable { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        wifiSyncEngine.startScanningLocalWifi()
        onDispose { wifiSyncEngine.stopScanningLocalWifi() }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Join event on Wi-Fi") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("join_back_btn")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { wifiSyncEngine.startScanningLocalWifi() }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Rescan Wi-Fi")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 580.dp)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(Icons.Default.Wifi, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Column {
                            Text(
                                text = "Same home Wi-Fi or phone hotspot",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = "On the Owner phone, open Event → More → Team & Wi-Fi Sync → Start pairing. Then tap the discovered event below or paste the invite code.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }

                // Live discovered local Wi-Fi peers
                SectionHeading(
                    title = if (isScanning) "Scanning local Wi-Fi..." else "Nearby FunCol owners",
                    trailing = {
                        if (isScanning) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        }
                    }
                )

                if (discoveredPeers.isEmpty()) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "No advertising owner found yet on this Wi-Fi. If your router blocks mDNS discovery, enter the Owner's Wi-Fi IP:Port shown on their screen below.",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                } else {
                    discoveredPeers.forEach { peer ->
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(
                                        text = peer.humanEventId,
                                        style = MaterialTheme.typography.titleMedium.copy(fontFamily = MonoFontFamily)
                                    )
                                    Text(
                                        text = "Wi-Fi: ${peer.endpoint}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Button(
                                    onClick = {
                                        eventIdInput = peer.humanEventId
                                        endpointInput = peer.endpoint
                                        statusError = null
                                    }
                                ) {
                                    Text("Select")
                                }
                            }
                        }
                    }
                }

                // Paste invite string shortcut
                OutlinedButton(
                    onClick = {
                        val pasted = clipboard.getText()?.text.orEmpty()
                        val parsed = wifiSyncEngine.parseShareableInviteString(pasted)
                        if (parsed != null) {
                            eventIdInput = parsed.humanEventId
                            endpointInput = "${parsed.host}:${parsed.port}"
                            verificationCode = parsed.verificationCode
                            secretToken = parsed.secretToken
                            statusError = null
                        } else {
                            statusError = "Clipboard does not contain a FunCol invite code."
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("join_paste_invite_btn")
                ) {
                    Icon(Icons.Default.ContentPaste, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Paste copied Invite Code from Owner")
                }

                OutlinedTextField(
                    value = eventIdInput,
                    onValueChange = { eventIdInput = it.uppercase(); statusError = null },
                    label = { Text("Event ID (e.g. FC-7K4M-92QP)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("join_event_id_input")
                )

                OutlinedTextField(
                    value = endpointInput,
                    onValueChange = { endpointInput = it; statusError = null },
                    label = { Text("Owner Wi-Fi address (IP:Port, e.g. 192.168.1.5:47832)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("join_endpoint_input")
                )

                OutlinedTextField(
                    value = verificationCode,
                    onValueChange = { verificationCode = it; statusError = null },
                    label = { Text("6-digit Verification Code from Owner screen") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("join_verification_code_input")
                )

                if (statusInfo != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = statusInfo!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                if (statusError != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = statusError!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                Button(
                    enabled = !isConnecting,
                    onClick = {
                        val cleanId = eventIdInput.trim().uppercase()
                        if (cleanId.isBlank()) {
                            statusError = "Enter an Event ID from the Owner device."
                            return@Button
                        }
                        val matchedPeer = discoveredPeers.firstOrNull { it.humanEventId.equals(cleanId, ignoreCase = true) }
                        val resolvedEndpoint = endpointInput.trim().ifBlank { matchedPeer?.endpoint.orEmpty() }
                        if (!resolvedEndpoint.contains(":")) {
                            statusError = "No active Owner phone found for $cleanId on this Wi-Fi. FunCol never invents an event from an ID alone—check Wi-Fi or enter Owner's IP:Port."
                            return@Button
                        }
                        val parts = resolvedEndpoint.split(":")
                        val host = parts[0].trim()
                        val port = parts.getOrNull(1)?.trim()?.toIntOrNull()
                        if (host.isBlank() || port == null) {
                            statusError = "Invalid Owner IP:Port format."
                            return@Button
                        }
                        if (verificationCode.isBlank() && secretToken.isBlank()) {
                            statusError = "Enter the 6-digit verification code shown on the Owner screen."
                            return@Button
                        }
                        isConnecting = true
                        statusError = null
                        statusInfo = "Connecting to $host:$port and waiting for Owner to tap Approve..."
                        onRequestJoin(host, port, cleanId, verificationCode, secretToken) { result ->
                            isConnecting = false
                            statusInfo = null
                            result.fold(
                                onSuccess = { ev -> onJoinedOpen(ev.eventId) },
                                onFailure = { err ->
                                    statusError = err.message ?: "Could not connect to Owner at $host:$port."
                                }
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("join_request_submit_btn")
                ) {
                    if (isConnecting) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Waiting for owner approval...")
                    } else {
                        Text("Request to join on Wi-Fi")
                    }
                }
            }
        }
    }
}

/**
 * Team & Local Wi-Fi Sync screen inside an Event Workspace.
 * - Owner: Start Wi-Fi pairing host, issue single-use Invite for Role + Station (B, C...), Approve/Reject joiners,
 *   Revoke offline helpers, review Quarantined entries, and import encrypted helper packages.
 * - Counter Joiner: Push pending entries over Wi-Fi to Owner, or export encrypted helper package when apart.
 */
@Composable
fun TeamSyncScreen(
    state: ActiveEventState,
    wifiSyncEngine: LocalWifiSyncEngine,
    onStartOwnerInvite: (EventRole, String) -> Unit,
    onStartOwnerHostOnly: () -> Unit,
    onStopOwnerHost: () -> Unit,
    onDecideJoin: (String, Boolean) -> Unit,
    onRevokeMember: (String) -> Unit,
    onResolveQuarantine: (String, Boolean) -> Unit,
    onPushPendingToOwner: (String?) -> Unit,
    onExportHelperPackage: (String, (ByteArray, String) -> Unit) -> Unit,
    onImportHelperPackage: (ByteArray, String) -> Unit
) {
    val context = LocalContext.current
    val event = state.event ?: return
    val isOwner = PermissionGuard.canInviteRevokeCloseExportOrRestore(state.membership)
    val hostStatus by wifiSyncEngine.hostStatus.collectAsStateWithLifecycle()
    val pendingRequests by wifiSyncEngine.pendingRequests.collectAsStateWithLifecycle()

    var selectedRole by rememberSaveable { mutableStateOf(EventRole.COUNTER_JOINER) }
    var stationInput by rememberSaveable { mutableStateOf("B") }
    var overrideOwnerEndpoint by rememberSaveable { mutableStateOf(state.membership?.ownerHostHint.orEmpty()) }
    var pkgPassphrase by rememberSaveable { mutableStateOf("funcol2026") }

    val importPkgLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            if (bytes != null) onImportHelperPackage(bytes, pkgPassphrase)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (isOwner) {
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
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Default.WifiTethering, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Text("Owner Wi-Fi Pairing & Sync Host", style = MaterialTheme.typography.titleMedium)
                            }
                            StatusPill(
                                text = if (hostStatus.isHosting) "LIVE" else "OFF",
                                tone = if (hostStatus.isHosting) StatusTone.SUCCESS else StatusTone.NEUTRAL
                            )
                        }

                        Text(
                            text = "Keep this screen open on the same home Wi-Fi or hotspot while pairing or syncing counter phones.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        // Role & Station picker for invite
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(EventRole.COUNTER_JOINER, EventRole.INVITED_MANAGER, EventRole.VIEWER).forEach { r ->
                                FilterChip(
                                    selected = selectedRole == r,
                                    onClick = { selectedRole = r },
                                    label = { Text(r.label) }
                                )
                            }
                        }

                        if (selectedRole == EventRole.COUNTER_JOINER || selectedRole == EventRole.INVITED_MANAGER) {
                            OutlinedTextField(
                                value = stationInput,
                                onValueChange = { stationInput = it.take(3).uppercase() },
                                label = { Text("Unique station prefix (e.g. B, C, D)") },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("team_station_prefix_input")
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = { onStartOwnerInvite(selectedRole, stationInput) },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("team_start_invite_btn")
                            ) {
                                Text("Generate Wi-Fi Invite")
                            }
                            if (hostStatus.isHosting) {
                                OutlinedButton(
                                    onClick = onStopOwnerHost,
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Text("Stop")
                                }
                            } else {
                                OutlinedButton(
                                    onClick = onStartOwnerHostOnly,
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Text("Receive Sync")
                                }
                            }
                        }

                        // Active Invite Details
                        val activeInvite = hostStatus.activeInvite
                        if (hostStatus.isHosting && hostStatus.eventId == event.eventId) {
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text("Event ID: ${event.humanId}", style = MaterialTheme.typography.titleMedium.copy(fontFamily = MonoFontFamily))
                                    Text("Wi-Fi Endpoint: ${hostStatus.endpoint}", style = MaterialTheme.typography.bodyMedium.copy(fontFamily = MonoFontFamily))
                                    if (hostStatus.alternateIps.isNotEmpty()) {
                                        Text(
                                            text = "Alt IP: ${hostStatus.alternateIps.joinToString(", ") { "$it:${hostStatus.port}" }}",
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                    }
                                    if (activeInvite != null) {
                                        Text(
                                            text = "Verification Code: ${activeInvite.verificationCode}",
                                            style = MaterialTheme.typography.headlineSmall.copy(fontFamily = MonoFontFamily),
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        val shareStr = wifiSyncEngine.buildShareableInviteString(activeInvite.copy(endpoint = hostStatus.endpoint))
                                        InviteVisualMatrix(payload = shareStr, sizeDp = 152.dp)
                                        OutlinedButton(
                                            onClick = { PlatformIntents.copyToClipboard(context, "FunCol Invite", shareStr) },
                                            modifier = Modifier.testTag("team_copy_invite_btn")
                                        ) {
                                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Copy Invite Code")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Live Incoming Join Requests Queue
            if (pendingRequests.isNotEmpty()) {
                item { SectionHeading(title = "Incoming join requests (${pendingRequests.size})") }
                items(pendingRequests, key = { it.requestId }) { req ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "${req.joinerDisplayName} wants to join as ${req.role} (Station ${req.stationCode})",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = "Compare verification code: ${req.verificationCode}",
                                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = MonoFontFamily)
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(
                                    onClick = { onDecideJoin(req.requestId, true) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("approve_join_btn")
                                ) {
                                    Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Approve")
                                }
                                OutlinedButton(
                                    onClick = { onDecideJoin(req.requestId, false) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("reject_join_btn")
                                ) {
                                    Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Reject")
                                }
                            }
                        }
                    }
                }
            }

            // Quarantined Late Entries from Revoked Helpers (T08)
            val quarantined = state.syncOperations.filter { it.status == "QUARANTINED" }
            if (quarantined.isNotEmpty()) {
                item { SectionHeading(title = "Quarantined entries · Needs review (${quarantined.size})") }
                items(quarantined, key = { it.operationUuid }) { op ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "Station ${op.stationCode} #${op.stationSequence} (Revoked device)",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(onClick = { onResolveQuarantine(op.operationUuid, true) }) { Text("Accept") }
                                OutlinedButton(onClick = { onResolveQuarantine(op.operationUuid, false) }) { Text("Reject") }
                            }
                        }
                    }
                }
            }

            // Team Members List
            item { SectionHeading(title = "Event Team (${state.allMemberships.size})") }
            items(state.allMemberships, key = { it.membershipId }) { m ->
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
                        Column(modifier = Modifier.weight(1f)) {
                            Text(m.displayName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text(
                                text = "${m.role} · Station ${m.stationCode.ifBlank { "—" }} · Next #${m.nextSequence}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "Last ack: ${IndianFormatters.formatTimestamp(m.lastAckAt)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (m.role == EventRole.OWNER.name) {
                            StatusPill("OWNER", StatusTone.PRIMARY)
                        } else if (m.isRevoked) {
                            StatusPill("REVOKED", StatusTone.ERROR)
                        } else {
                            IconButton(
                                onClick = { onRevokeMember(m.deviceId) },
                                modifier = Modifier.testTag("revoke_member_${m.stationCode}")
                            ) {
                                Icon(Icons.Default.Block, contentDescription = "Revoke device", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }

            // Offline Helper Package Import (when devices are apart, §4.4 & §8.4)
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Import Offline Helper Package", style = MaterialTheme.typography.titleSmall)
                        OutlinedTextField(
                            value = pkgPassphrase,
                            onValueChange = { pkgPassphrase = it },
                            label = { Text("Shared unlock passphrase") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedButton(
                            onClick = { importPkgLauncher.launch(arrayOf("*/*")) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Import .funcolpkg file")
                        }
                    }
                }
            }
        } else {
            // COUNTER JOINER / HELPER SYNC VIEW
            val pendingCount = state.syncOperations.count { it.status == "PENDING" }
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Sync Station ${state.membership?.stationCode ?: ""} to Owner", style = MaterialTheme.typography.titleMedium)
                        StatusPill(
                            text = "$pendingCount entries waiting to send",
                            tone = if (pendingCount > 0) StatusTone.WARNING else StatusTone.SUCCESS
                        )
                        OutlinedTextField(
                            value = overrideOwnerEndpoint,
                            onValueChange = { overrideOwnerEndpoint = it },
                            label = { Text("Owner Wi-Fi IP:Port") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = { onPushPendingToOwner(overrideOwnerEndpoint.ifBlank { null }) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("helper_sync_wifi_btn")
                        ) {
                            Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Sync pending entries over Wi-Fi")
                        }
                        OutlinedTextField(
                            value = pkgPassphrase,
                            onValueChange = { pkgPassphrase = it },
                            label = { Text("Emergency export unlock secret") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedButton(
                            onClick = {
                                onExportHelperPackage(pkgPassphrase) { bytes, filename ->
                                    val dir = File(context.filesDir, "exports").apply { mkdirs() }
                                    val f = File(dir, filename).apply { writeBytes(bytes) }
                                    PlatformIntents.shareFile(context, f, "application/octet-stream", "Share encrypted helper changes")
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Export encrypted change package (.funcolpkg)")
                        }
                    }
                }
            }
        }
    }
}
