package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.LocalOffer
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.WorkOutline
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.cloud.CloudPricingBundle
import com.example.cloud.CloudSyncStatus
import com.example.cloud.EventOrderDto
import com.example.core.format.IndianFormatters
import com.example.core.i18n.LocalStrings
import com.example.data.CreateEventRequest
import com.example.data.db.DraftEntitlementEntity
import com.example.data.db.EventEntity
import com.example.data.db.EventMembershipEntity
import com.example.identity.ActiveSession
import com.example.identity.EventRole
import com.example.identity.UserProfileType
import com.example.platform.PlatformIntents
import com.example.ui.components.DemoWorkspaceStrip
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.InviteVisualMatrix
import com.example.ui.components.SectionHeading
import com.example.ui.components.StatusPill
import com.example.ui.components.StatusTone
import com.example.ui.theme.MonoFontFamily

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    session: ActiveSession,
    events: List<EventEntity>,
    memberships: List<EventMembershipEntity>,
    cloudSyncStatus: CloudSyncStatus = CloudSyncStatus(),
    pendingCloudOpsCount: Int = 0,
    onManualCloudSync: () -> Unit = {},
    onSwitchDemoProfile: (UserProfileType) -> Unit,
    onCreateEvent: () -> Unit,
    onJoinById: () -> Unit,
    onOpenEvent: (String) -> Unit,
    onOpenReciprocalHistory: () -> Unit,
    onOpenLanguage: () -> Unit,
    onOpenBackup: () -> Unit,
    onSignOut: () -> Unit
) {
    val strings = LocalStrings.current
    val membershipByEvent = memberships.associateBy { it.eventId }

    val myOwnedEvents = events.filter { ev ->
        !ev.isSample && membershipByEvent[ev.eventId]?.role == EventRole.OWNER.name
    }
    val joinedEvents = events.filter { ev ->
        val m = membershipByEvent[ev.eventId]
        !ev.isSample && m != null && m.role != EventRole.OWNER.name
    }
    val sampleEvents = events.filter { it.isSample }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(strings.appName, style = MaterialTheme.typography.headlineSmall)
                        Text(
                            text = "${session.displayName} · ${session.profileType.label}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onOpenLanguage, modifier = Modifier.testTag("home_language_btn")) {
                        Icon(Icons.Default.Language, contentDescription = strings.languageSettings)
                    }
                    IconButton(onClick = onOpenBackup, modifier = Modifier.testTag("home_backup_btn")) {
                        Icon(Icons.Default.Backup, contentDescription = strings.backup)
                    }
                    IconButton(onClick = onSignOut, modifier = Modifier.testTag("home_sign_out_btn")) {
                        Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = strings.signOut)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onCreateEvent,
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = { Text(strings.createEvent) },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.testTag("home_create_event_fab")
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item {
                    if (session.isCloudAccount) {
                        CloudSyncBanner(
                            status = cloudSyncStatus,
                            pendingCount = pendingCloudOpsCount,
                            onSyncNow = onManualCloudSync
                        )
                    } else {
                        DemoWorkspaceStrip()
                    }
                }

                // Demo Admin can toggle between Family and Planner sample profile view
                if (session.isDemoAdmin) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            FilterChip(
                                selected = session.profileType == UserProfileType.FAMILY,
                                onClick = { onSwitchDemoProfile(UserProfileType.FAMILY) },
                                label = { Text(strings.familyMember) },
                                leadingIcon = { Icon(Icons.Default.Groups, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("home_switch_family")
                            )
                            FilterChip(
                                selected = session.profileType == UserProfileType.MANAGER,
                                onClick = { onSwitchDemoProfile(UserProfileType.MANAGER) },
                                label = { Text(strings.eventManager) },
                                leadingIcon = { Icon(Icons.Default.WorkOutline, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("home_switch_manager")
                            )
                        }
                    }
                }

                // Quick actions strip: Join by ID (visible on Home per §3) + Private Given & Received
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onJoinById,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("home_join_by_id_btn")
                        ) {
                            Icon(Icons.Default.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(strings.joinById)
                        }
                        if (session.profileType == UserProfileType.FAMILY) {
                            OutlinedButton(
                                onClick = onOpenReciprocalHistory,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("home_given_received_btn")
                            ) {
                                Icon(Icons.Default.History, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(strings.givenAndReceived, maxLines = 1)
                            }
                        }
                    }
                }

                // 1. MY EVENTS
                item {
                    SectionHeading(title = strings.myEvents)
                }
                if (myOwnedEvents.isEmpty()) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            EmptyStatePanel(
                                icon = Icons.Default.Event,
                                title = "No events created yet",
                                description = "Tap Create event to start a wedding, reception, housewarming or planner ledger. Amounts stay hidden on this Home screen."
                            )
                        }
                    }
                } else {
                    items(myOwnedEvents, key = { it.eventId }) { ev ->
                        EventSummaryCard(
                            event = ev,
                            membership = membershipByEvent[ev.eventId],
                            onClick = { onOpenEvent(ev.eventId) }
                        )
                    }
                }

                // 2. JOINED EVENTS
                item {
                    SectionHeading(title = strings.joinedEvents)
                }
                if (joinedEvents.isEmpty()) {
                    item {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "No joined counter events yet. Connect on Wi-Fi with an owner phone to join.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = onJoinById) {
                                    Text(strings.joinById)
                                }
                            }
                        }
                    }
                } else {
                    items(joinedEvents, key = { it.eventId }) { ev ->
                        EventSummaryCard(
                            event = ev,
                            membership = membershipByEvent[ev.eventId],
                            onClick = { onOpenEvent(ev.eventId) }
                        )
                    }
                }

                // 3. EXPLORE DEMO (Section 6 worked examples — clearly labelled separate from real ledgers)
                item {
                    SectionHeading(title = strings.exploreDemo)
                }
                items(sampleEvents, key = { it.eventId }) { sample ->
                    EventSummaryCard(
                        event = sample,
                        membership = membershipByEvent[sample.eventId],
                        onClick = { onOpenEvent(sample.eventId) }
                    )
                }
            }
        }
    }
}

@Composable
private fun EventSummaryCard(
    event: EventEntity,
    membership: EventMembershipEntity?,
    onClick: () -> Unit
) {
    val roleLabel = when (membership?.role) {
        EventRole.OWNER.name -> "Owner"
        EventRole.INVITED_MANAGER.name -> "Manager"
        EventRole.COUNTER_JOINER.name -> "Counter ${membership.stationCode}"
        EventRole.VIEWER.name -> "Viewer"
        else -> "Owner"
    }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("event_card_${event.humanId}"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StatusPill(
                        text = roleLabel,
                        tone = if (membership?.role == EventRole.OWNER.name) StatusTone.PRIMARY else StatusTone.WARNING
                    )
                    if (event.isSample) {
                        StatusPill(text = "DEMO SAMPLE", tone = StatusTone.WARNING)
                    }
                    if (event.isClosed) {
                        StatusPill(text = "CLOSED v${event.reportVersion}", tone = StatusTone.NEUTRAL)
                    }
                }
                Text(
                    text = event.humanId,
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Text(
                text = event.name,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(Icons.Default.CalendarMonth, contentDescription = null, modifier = Modifier.size(15.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(event.eventDate, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (event.venue.isNotBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Icon(Icons.Default.Place, contentDescription = null, modifier = Modifier.size(15.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(event.venue, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    }
                }
            }

            // Amounts intentionally hidden on public-facing Home cards per spec §3!
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (event.lastTransferAt > 0L) "Last transfer: ${IndianFormatters.formatTimestamp(event.lastTransferAt)}" else "Local offline ledger",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "Amounts hidden on Home",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
private fun CloudSyncBanner(
    status: CloudSyncStatus,
    pendingCount: Int,
    onSyncNow: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("home_cloud_sync_banner")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = when {
                        status.isSyncing -> Icons.Default.CloudSync
                        status.lastError != null -> Icons.Default.CloudOff
                        else -> Icons.Default.CloudDone
                    },
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer
                )
                Column {
                    Text(
                        text = if (pendingCount > 0) {
                            "Cloud Sync · $pendingCount pending offline"
                        } else {
                            "Cloud Sync · ${status.lastSummary}"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    Text(
                        text = "Auto-sync runs in background when online. Existing events always work offline.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f)
                    )
                }
            }
            TextButton(
                onClick = onSyncNow,
                enabled = !status.isSyncing,
                modifier = Modifier.testTag("home_sync_now_btn")
            ) {
                if (status.isSyncing) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                } else {
                    Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Sync")
                }
            }
        }
    }
}

/**
 * Event Activation screen:
 * - For isolated offline Demo Admin: preserves exact Section 3 Demo Payment Screen with bottom OK.
 * - For Commercial Cloud Accounts: loads live configurable pricing, promo code support,
 *   resumable Admin manual/complimentary activations, and clearly reflects when Razorpay is disabled.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PaymentActivationScreen(
    profileType: UserProfileType,
    isCloudAccount: Boolean = false,
    pricingBundle: CloudPricingBundle? = null,
    isPricingLoading: Boolean = false,
    pricingError: String? = null,
    onRefreshPricing: (promoCode: String?) -> Unit = {},
    onActivateFreeOrPromo: (promoCode: String?) -> Unit = {},
    onResumeCloudOrder: (EventOrderDto) -> Unit = {},
    onCancel: () -> Unit,
    onConfirmOk: () -> Unit
) {
    BackHandler(onBack = onCancel)
    val strings = LocalStrings.current
    var promoInput by rememberSaveable { mutableStateOf("") }

    if (!isCloudAccount) {
        val feeNote = if (profileType == UserProfileType.FAMILY) {
            "Family profile · One-time creation fee (unset in pilot)"
        } else {
            "Event manager profile · One-time creation fee (unset in pilot)"
        }

        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(strings.paymentTitle) },
                    navigationIcon = {
                        IconButton(onClick = onCancel, modifier = Modifier.testTag("payment_back_btn")) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Cancel")
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
                )
            },
            bottomBar = {
                Surface(
                    tonalElevation = 2.dp,
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 14.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Button(
                            onClick = onConfirmOk,
                            modifier = Modifier
                                .widthIn(max = 520.dp)
                                .fillMaxWidth()
                                .height(54.dp)
                                .testTag("payment_ok_button")
                        ) {
                            Text(strings.okContinue, style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(20.dp),
                contentAlignment = Alignment.TopCenter
            ) {
                Column(
                    modifier = Modifier.widthIn(max = 520.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            StatusPill(text = profileType.label, tone = StatusTone.PRIMARY)
                            Text(
                                text = strings.oneEventLabel,
                                style = MaterialTheme.typography.headlineMedium
                            )
                            Text(
                                text = feeNote,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = strings.demoNoMoney,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(14.dp)
                                )
                            }
                            Text(
                                text = "No recurring subscription or extra fee for adding gifts, pairing helper counters, printing slips, backing up, or reopening this event.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
        return
    }

    // Commercial Cloud Account Activation Flow
    val quote = pricingBundle?.quote
    val resumable = pricingBundle?.resumableActivations.orEmpty()
    val payablePaise = quote?.payablePaise ?: -1L
    val canActivateFree = quote != null && (quote.freeActivationAvailable || payablePaise == 0L)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Activate One Event") },
                navigationIcon = {
                    IconButton(onClick = onCancel, modifier = Modifier.testTag("payment_back_btn")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Cancel")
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
                    .widthIn(max = 540.dp)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                if (isPricingLoading) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        Text("Checking live pricing & ready activations...", style = MaterialTheme.typography.bodyMedium)
                    }
                }

                if (pricingError != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = pricingError,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            TextButton(onClick = { onRefreshPricing(promoInput.ifBlank { null }) }) {
                                Text("Retry")
                            }
                        }
                    }
                }

                // Ready / Manual / Complimentary Activations waiting to be used
                if (resumable.isNotEmpty()) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Ready Event Activations (${resumable.size})",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = "One verified activation opens one new event. Tap below to create your event now.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            resumable.forEach { order ->
                                val actType = order.activation?.activationType ?: order.provider
                                Button(
                                    onClick = { onResumeCloudOrder(order) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("resume_activation_${order.orderId}")
                                ) {
                                    Text("Use $actType activation (${order.profile})")
                                }
                            }
                        }
                    }
                }

                // Live Pricing Card
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        StatusPill(text = profileType.label, tone = StatusTone.PRIMARY)
                        Text(text = strings.oneEventLabel, style = MaterialTheme.typography.headlineSmall)

                        if (quote != null) {
                            val amountLabel = when {
                                payablePaise == 0L -> "₹0 (Free Activation)"
                                payablePaise > 0L -> IndianFormatters.formatRupees(payablePaise)
                                else -> "Contact FunCol admin for activation"
                            }
                            Text(
                                text = amountLabel,
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            if (!quote.promoLabel.isNullOrBlank()) {
                                StatusPill(text = quote.promoLabel, tone = StatusTone.SUCCESS)
                            }
                            if (quote.discountPaise > 0L) {
                                Text(
                                    text = "Discount applied: -${IndianFormatters.formatRupees(quote.discountPaise)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.tertiary
                                )
                            }
                        }

                        // Promo code input
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = promoInput,
                                onValueChange = { promoInput = it },
                                label = { Text("Promo code (optional)") },
                                leadingIcon = { Icon(Icons.Default.LocalOffer, contentDescription = null) },
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("promo_code_input")
                            )
                            OutlinedButton(
                                onClick = { onRefreshPricing(promoInput.trim().ifBlank { null }) },
                                enabled = !isPricingLoading,
                                modifier = Modifier
                                    .height(54.dp)
                                    .testTag("apply_promo_btn")
                            ) {
                                Text("Apply")
                            }
                        }

                        if (canActivateFree) {
                            Button(
                                onClick = { onActivateFreeOrPromo(promoInput.trim().ifBlank { null }) },
                                enabled = !isPricingLoading,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp)
                                    .testTag("activate_free_event_btn")
                            ) {
                                Text("Activate Event Free & Continue")
                            }
                        } else if (quote != null && !quote.razorpayEnabled) {
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "Online Razorpay checkout is currently disabled. Apply a promotional code above, or contact FunCol support for instant manual / offline activation (then tap Refresh below).",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(14.dp)
                                )
                            }
                            OutlinedButton(
                                onClick = { onRefreshPricing(promoInput.trim().ifBlank { null }) },
                                enabled = !isPricingLoading,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("refresh_activations_btn")
                            ) {
                                Text("Check for Manual Activation")
                            }
                        }

                        Text(
                            text = "One-time fee per event. No monthly subscription. Joining an existing event, pairing counter helpers, printing, backup, and reopening are always free.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CreateEventScreen(
    draft: DraftEntitlementEntity,
    ownerDisplayName: String,
    onCancel: () -> Unit,
    onSubmit: (CreateEventRequest) -> Unit
) {
    BackHandler(onBack = onCancel)
    val context = LocalContext.current
    val profile = runCatching { UserProfileType.valueOf(draft.profileType) }.getOrDefault(UserProfileType.FAMILY)
    val eventTypes = listOf("Wedding", "Reception", "Birthday", "Ear Piercing", "Housewarming", "Naming Ceremony", "Other")

    var name by rememberSaveable { mutableStateOf("") }
    var eventType by rememberSaveable { mutableStateOf("Wedding") }
    var eventDate by rememberSaveable { mutableStateOf("18 Dec 2026") }
    var venue by rememberSaveable { mutableStateOf("") }
    var hostNames by rememberSaveable { mutableStateOf("") }
    var sidesCsv by rememberSaveable { mutableStateOf("Bride,Groom") }
    var sessionsCsv by rememberSaveable { mutableStateOf("Muhurtham,Reception") }
    var clientName by rememberSaveable { mutableStateOf("") }
    var budgetText by rememberSaveable { mutableStateOf("") }
    var receiptLang by rememberSaveable { mutableStateOf("ta") }
    var photoPath by rememberSaveable { mutableStateOf<String?>(null) }
    var errorMsg by rememberSaveable { mutableStateOf<String?>(null) }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            photoPath = PlatformIntents.copyUriToPrivateMedia(context, uri, "event_cover")
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Create event") },
                navigationIcon = {
                    IconButton(onClick = onCancel) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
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
                StatusPill(text = "Resumable draft · ${profile.label}", tone = StatusTone.SUCCESS)

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; errorMsg = null },
                    label = { Text("Event name *") },
                    placeholder = { Text("e.g., Priya & Karthik Wedding") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("create_event_name_input")
                )

                Text("Event type", style = MaterialTheme.typography.titleSmall)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    eventTypes.forEach { t ->
                        FilterChip(
                            selected = eventType == t,
                            onClick = { eventType = t },
                            label = { Text(t) }
                        )
                    }
                }

                OutlinedTextField(
                    value = eventDate,
                    onValueChange = { eventDate = it; errorMsg = null },
                    label = { Text("Event date *") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("create_event_date_input")
                )

                OutlinedTextField(
                    value = venue,
                    onValueChange = { venue = it },
                    label = { Text("Venue (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = hostNames,
                    onValueChange = { hostNames = it },
                    label = { Text("Host / Couple names (for keepsake slip)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (profile == UserProfileType.MANAGER) {
                    OutlinedTextField(
                        value = clientName,
                        onValueChange = { clientName = it },
                        label = { Text("Client name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                OutlinedTextField(
                    value = budgetText,
                    onValueChange = { budgetText = it },
                    label = { Text(if (profile == UserProfileType.MANAGER) "Agreed contract fee ₹ (optional)" else "Event budget ₹ (optional)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = sessionsCsv,
                        onValueChange = { sessionsCsv = it },
                        label = { Text("Sessions") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = sidesCsv,
                        onValueChange = { sidesCsv = it },
                        label = { Text("Sides") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Receipt language:", style = MaterialTheme.typography.titleSmall)
                    FilterChip(selected = receiptLang == "en", onClick = { receiptLang = "en" }, label = { Text("English") })
                    FilterChip(selected = receiptLang == "ta", onClick = { receiptLang = "ta" }, label = { Text("தமிழ் + EN") })
                }

                OutlinedButton(
                    onClick = {
                        photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(if (photoPath == null) "Pick couple / event photo (optional)" else "Photo attached ✓ (tap to change)")
                }

                if (errorMsg != null) {
                    Text(errorMsg!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }

                Button(
                    onClick = {
                        if (name.isBlank()) {
                            errorMsg = "Please enter an event name."
                            return@Button
                        }
                        val budgetPaise = IndianFormatters.parseRupeesToPaise(budgetText, allowZero = true) ?: 0L
                        onSubmit(
                            CreateEventRequest(
                                draftId = draft.draftId,
                                name = name,
                                eventType = eventType,
                                eventDate = eventDate.ifBlank { "18 Dec 2026" },
                                venue = venue,
                                hostNames = hostNames.ifBlank { name },
                                sidesCsv = sidesCsv,
                                sessionsCsv = sessionsCsv,
                                defaultPaymentMode = "CASH",
                                clientName = clientName,
                                budgetPaise = budgetPaise,
                                receiptLanguage = receiptLang,
                                profileType = profile,
                                ownerDisplayName = ownerDisplayName,
                                photoPath = photoPath
                            )
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("create_event_save_button")
                ) {
                    Text("Save & open event")
                }

                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }
}

@Composable
fun EventCreatedScreen(
    event: EventEntity,
    onOpenEvent: () -> Unit,
    onShowInvitePair: () -> Unit,
    onDoneHome: () -> Unit
) {
    BackHandler(onBack = onDoneHome)
    val context = LocalContext.current
    val strings = LocalStrings.current

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Card(
            modifier = Modifier
                .widthIn(max = 480.dp)
                .fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.size(52.dp)
                )
                Text("Event ready", style = MaterialTheme.typography.headlineMedium)
                Text(
                    text = event.name,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        text = event.humanId,
                        style = MaterialTheme.typography.headlineSmall.copy(fontFamily = MonoFontFamily),
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                    )
                }
                InviteVisualMatrix(payload = "EVENT:${event.humanId}", sizeDp = 140.dp)
                Text(
                    text = "Share this Event ID only when pairing nearby devices over Wi-Fi in Team → Pair device.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { PlatformIntents.copyToClipboard(context, "FunCol Event ID", event.humanId) },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("created_copy_id_btn")
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(strings.copyId)
                    }
                    OutlinedButton(
                        onClick = onShowInvitePair,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("created_invite_qr_btn")
                    ) {
                        Icon(Icons.Default.QrCode2, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(strings.showInviteQr)
                    }
                }

                Button(
                    onClick = onOpenEvent,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("created_open_event_btn")
                ) {
                    Text(strings.openEvent)
                }
            }
        }
    }
}
