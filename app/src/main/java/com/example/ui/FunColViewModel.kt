package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.FunColContainer
import com.example.cloud.CloudPricingBundle
import com.example.cloud.CloudProfileMapper
import com.example.cloud.CloudSyncRunResult
import com.example.cloud.CloudSyncScheduler
import com.example.cloud.CloudSyncStatus
import com.example.cloud.EventOrderDto
import com.example.data.CreateEventRequest
import com.example.data.DuplicateGiftWarning
import com.example.data.GiftWithLines
import com.example.data.NewGiftLineInput
import com.example.data.db.AppSettingsEntity
import com.example.data.db.AuditEntryEntity
import com.example.data.db.CashCountEntity
import com.example.data.db.DraftEntitlementEntity
import com.example.data.db.EventEntity
import com.example.data.db.EventMembershipEntity
import com.example.data.db.ExpenseEntity
import com.example.data.db.HandoverEntity
import com.example.data.db.InvitationEntity
import com.example.data.db.PersonEntity
import com.example.data.db.PlannerContractEntity
import com.example.data.db.PlannerPaymentEntity
import com.example.data.db.PlannerTaskEntity
import com.example.data.db.PrintJobEntity
import com.example.data.db.PrinterProfileEntity
import com.example.data.db.ReciprocalGiftEntity
import com.example.data.db.SyncOperationEntity
import com.example.data.db.TemplateVersionEntity
import com.example.data.db.VendorBillEntity
import com.example.domain.AccountingEngine
import com.example.domain.FamilyAccountingSummary
import com.example.domain.PermissionGuard
import com.example.domain.PlannerAccountingSummary
import com.example.identity.ActiveSession
import com.example.identity.EventRole
import com.example.identity.UserProfileType
import com.example.print.DitherMode
import com.example.print.PrintSendOutcome
import com.example.recovery.RestorePreview
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

sealed class AppDestination {
    data object Login : AppDestination()
    data object Register : AppDestination()
    data object Home : AppDestination()
    data class PaymentActivation(val profileType: UserProfileType) : AppDestination()
    data class CreateEventForm(val draft: DraftEntitlementEntity) : AppDestination()
    data class EventCreated(val event: EventEntity) : AppDestination()
    data object JoinById : AppDestination()
    data class EventWorkspace(val eventId: String) : AppDestination()
    data object ReciprocalHistory : AppDestination()
    data object SettingsLanguage : AppDestination()
    data object BackupRestore : AppDestination()
}

enum class WorkspaceTab {
    OVERVIEW,
    GIFTS_COUNTER,
    EXPENSES,
    PEOPLE,
    CLIENT,
    VENDORS,
    TASKS,
    MORE
}

enum class MoreSubScreen {
    HUB,
    TEAM_SYNC,
    PRINT_STUDIO,
    CLOSE_REPORTS,
    BACKUP,
    LANGUAGE
}

data class ActiveEventState(
    val event: EventEntity? = null,
    val membership: EventMembershipEntity? = null,
    val allMemberships: List<EventMembershipEntity> = emptyList(),
    val invitations: List<InvitationEntity> = emptyList(),
    val gifts: List<GiftWithLines> = emptyList(),
    val recentTowns: List<String> = emptyList(),
    val people: List<PersonEntity> = emptyList(),
    val expenses: List<ExpenseEntity> = emptyList(),
    val handovers: List<HandoverEntity> = emptyList(),
    val cashCounts: List<CashCountEntity> = emptyList(),
    val plannerContract: PlannerContractEntity? = null,
    val vendorBills: List<VendorBillEntity> = emptyList(),
    val plannerPayments: List<PlannerPaymentEntity> = emptyList(),
    val plannerTasks: List<PlannerTaskEntity> = emptyList(),
    val templates: List<TemplateVersionEntity> = emptyList(),
    val printJobs: List<PrintJobEntity> = emptyList(),
    val syncOperations: List<SyncOperationEntity> = emptyList(),
    val auditEntries: List<AuditEntryEntity> = emptyList(),
    val familySummary: FamilyAccountingSummary? = null,
    val plannerSummary: PlannerAccountingSummary? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
class FunColViewModel(val container: FunColContainer) : ViewModel() {
    val repository = container.repository
    val sessionManager = container.sessionManager
    val cloudSyncEngine = container.cloudSyncEngine
    val wifiSyncEngine = container.wifiSyncEngine
    val archiveManager = container.archiveManager
    val reportExporter = container.reportExporter
    val printerTransport = container.printerTransport
    val speechController = container.speechController

    val session: StateFlow<ActiveSession?> = sessionManager.session
    val cloudSyncStatus: StateFlow<CloudSyncStatus> = cloudSyncEngine.syncStatus

    val pendingCloudOpsCount: StateFlow<Int> = repository.pendingCloudOpsCount
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    private val _isAuthBusy = MutableStateFlow(false)
    val isAuthBusy: StateFlow<Boolean> = _isAuthBusy.asStateFlow()

    private val _pendingRecoveryCodes = MutableStateFlow<List<String>?>(null)
    val pendingRecoveryCodes: StateFlow<List<String>?> = _pendingRecoveryCodes.asStateFlow()

    private val _cloudPricingBundle = MutableStateFlow<CloudPricingBundle?>(null)
    val cloudPricingBundle: StateFlow<CloudPricingBundle?> = _cloudPricingBundle.asStateFlow()

    private val _cloudPricingError = MutableStateFlow<String?>(null)
    val cloudPricingError: StateFlow<String?> = _cloudPricingError.asStateFlow()

    private val _isPricingLoading = MutableStateFlow(false)
    val isPricingLoading: StateFlow<Boolean> = _isPricingLoading.asStateFlow()

    private val _destination = MutableStateFlow<AppDestination>(AppDestination.Login)
    val destination: StateFlow<AppDestination> = _destination.asStateFlow()

    private val _activeEventId = MutableStateFlow<String?>(null)
    val activeEventId: StateFlow<String?> = _activeEventId.asStateFlow()

    private val _workspaceTab = MutableStateFlow(WorkspaceTab.OVERVIEW)
    val workspaceTab: StateFlow<WorkspaceTab> = _workspaceTab.asStateFlow()

    private val _moreSubScreen = MutableStateFlow(MoreSubScreen.HUB)
    val moreSubScreen: StateFlow<MoreSubScreen> = _moreSubScreen.asStateFlow()

    private val _hideAmounts = MutableStateFlow(false)
    val hideAmounts: StateFlow<Boolean> = _hideAmounts.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    private val _restorePreview = MutableStateFlow<RestorePreview?>(null)
    val restorePreview: StateFlow<RestorePreview?> = _restorePreview.asStateFlow()

    val settings: StateFlow<AppSettingsEntity> = repository.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettingsEntity())

    val allEvents: StateFlow<List<EventEntity>> = repository.allEvents
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val myMemberships: StateFlow<List<EventMembershipEntity>> = repository.myMemberships
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val printerProfiles: StateFlow<List<PrinterProfileEntity>> = repository.printerProfiles
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val reciprocalGifts: StateFlow<List<ReciprocalGiftEntity>> = repository.reciprocalGifts
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val activeEventState: StateFlow<ActiveEventState> = _activeEventId
        .flatMapLatest { eventId ->
            if (eventId.isNullOrBlank()) {
                flowOf(ActiveEventState())
            } else {
                val part1 = combine(
                    repository.observeEvent(eventId),
                    repository.observeMembership(eventId),
                    repository.observeAllMemberships(eventId),
                    repository.observeInvitations(eventId),
                    repository.observeScopedGifts(eventId)
                ) { event, mem, allMems, invites, gifts ->
                    ActiveEventState(
                        event = event,
                        membership = mem,
                        allMemberships = allMems,
                        invitations = invites,
                        gifts = gifts
                    )
                }
                val part2 = combine(
                    repository.observeRecentTowns(eventId),
                    repository.observePeople(eventId),
                    repository.observeExpenses(eventId),
                    repository.observeHandovers(eventId),
                    repository.observeCashCounts(eventId)
                ) { towns, people, expenses, handovers, counts ->
                    Quint(towns, people, expenses, handovers, counts)
                }
                val part3 = combine(
                    repository.observePlannerContract(eventId),
                    repository.observeVendorBills(eventId),
                    repository.observePlannerPayments(eventId),
                    repository.observePlannerTasks(eventId),
                    repository.observeTemplates(eventId)
                ) { contract, bills, payments, tasks, templates ->
                    Quint(contract, bills, payments, tasks, templates)
                }
                val part4 = combine(
                    repository.observePrintJobs(eventId),
                    repository.observeSyncOperations(eventId),
                    repository.observeAuditEntries(eventId)
                ) { jobs, ops, audits ->
                    Triple(jobs, ops, audits)
                }
                combine(part1, part2, part3, part4) { p1, p2, p3, p4 ->
                    val allGiftEntities = p1.gifts.map { it.gift }
                    val allLineEntities = p1.gifts.flatMap { it.lines }
                    val floats = p1.allMemberships.associate { it.stationCode to it.openingFloatPaise }
                    val hasPendingOps = p4.second.any { it.status == "PENDING" || it.status == "QUARANTINED" }
                    val famSummary = p1.event?.let { ev ->
                        if (PermissionGuard.canViewAllGuestMoney(p1.membership) || PermissionGuard.canViewOwnStationGifts(p1.membership)) {
                            AccountingEngine.computeFamilySummary(
                                budgetPaise = ev.budgetPaise,
                                gifts = allGiftEntities,
                                lines = allLineEntities,
                                expenses = p2.c,
                                handovers = p2.d,
                                cashCounts = p2.e,
                                stationOpeningFloats = floats,
                                hasUnacknowledgedStations = hasPendingOps
                            )
                        } else null
                    }
                    val planSummary = if (PermissionGuard.canManageClientAndVendors(p1.membership)) {
                        AccountingEngine.computePlannerSummary(
                            contract = p3.a,
                            bills = p3.b,
                            payments = p3.c
                        )
                    } else null

                    p1.copy(
                        recentTowns = p2.a,
                        people = p2.b,
                        expenses = p2.c,
                        handovers = p2.d,
                        cashCounts = p2.e,
                        plannerContract = p3.a,
                        vendorBills = p3.b,
                        plannerPayments = p3.c,
                        plannerTasks = p3.d,
                        templates = p3.e,
                        printJobs = p4.first,
                        syncOperations = p4.second,
                        auditEntries = p4.third,
                        familySummary = famSummary,
                        plannerSummary = planSummary
                    )
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ActiveEventState())

    init {
        viewModelScope.launch {
            repository.ensureDefaultsAndDemoSamples()
        }
    }

    fun consumeSnackbar() {
        _snackbarMessage.value = null
    }

    fun postMessage(msg: String) {
        _snackbarMessage.value = msg
    }

    fun validateTaskOnResume(taskId: Int) {
        sessionManager.validateTaskBinding(taskId)
        if (sessionManager.session.value == null) {
            val savedCloud = cloudSyncEngine.savedCredentials()
            if (savedCloud != null) {
                sessionManager.activateCloudSession(
                    customerId = savedCloud.customerId,
                    displayName = savedCloud.displayName,
                    phoneE164 = savedCloud.phoneE164,
                    profileType = savedCloud.profileType,
                    currentTaskId = taskId
                )
                if (_destination.value is AppDestination.Login || _destination.value is AppDestination.Register) {
                    _destination.value = AppDestination.Home
                }
                CloudSyncScheduler.enqueueImmediateSync(container.app)
                return
            }
        }
        if (sessionManager.session.value == null &&
            _destination.value !is AppDestination.Login &&
            _destination.value !is AppDestination.Register
        ) {
            _activeEventId.value = null
            _destination.value = AppDestination.Login
        }
    }

    // --- Auth & Navigation ---

    fun login(userId: String, password: String, taskId: Int): Result<ActiveSession> {
        val result = sessionManager.login(userId, password, taskId)
        result.onSuccess {
            _destination.value = AppDestination.Home
        }
        return result
    }

    fun loginCloudOrDemo(
        identifier: String,
        password: String,
        taskId: Int,
        onError: (String) -> Unit
    ) {
        val cleanId = identifier.trim()
        if (cleanId.isEmpty() || password.isEmpty()) {
            onError("Enter your mobile number (or admin) and password.")
            return
        }
        // Strictly isolated offline demo mode: zero network calls, zero cloud token mutations.
        if (cleanId == "admin" && password == "admin") {
            sessionManager.login("admin", "admin", taskId).fold(
                onSuccess = { _destination.value = AppDestination.Home },
                onFailure = { onError(it.message ?: "Demo login failed.") }
            )
            return
        }
        viewModelScope.launch {
            _isAuthBusy.value = true
            val result = cloudSyncEngine.loginCustomer(cleanId, password)
            _isAuthBusy.value = false
            result.fold(
                onSuccess = { creds ->
                    sessionManager.activateCloudSession(
                        customerId = creds.customerId,
                        displayName = creds.displayName,
                        phoneE164 = creds.phoneE164,
                        profileType = creds.profileType,
                        currentTaskId = taskId
                    )
                    _destination.value = AppDestination.Home
                    viewModelScope.launch {
                        cloudSyncEngine.pullCustomerEventCatalog()
                        CloudSyncScheduler.enqueueImmediateSync(container.app)
                    }
                },
                onFailure = { err ->
                    onError(err.message ?: "Login failed.")
                }
            )
        }
    }

    fun register(
        userId: String,
        displayName: String,
        password: String,
        confirmPassword: String,
        profileType: UserProfileType,
        taskId: Int
    ): Result<ActiveSession> {
        val result = sessionManager.register(
            userId, displayName, password, confirmPassword, profileType, taskId
        )
        result.onSuccess {
            _destination.value = AppDestination.Home
        }
        return result
    }

    fun registerCloudCustomer(
        phone: String,
        displayName: String,
        email: String,
        password: String,
        confirmPassword: String,
        profileType: UserProfileType,
        taskId: Int,
        onError: (String) -> Unit
    ) {
        val cleanPhone = phone.trim()
        val cleanName = displayName.trim()
        if (cleanPhone.length < 10) {
            onError("Enter a valid 10-digit mobile number.")
            return
        }
        if (cleanName.isEmpty()) {
            onError("Display name is required.")
            return
        }
        if (password.length < 8) {
            onError("Password must be at least 8 characters.")
            return
        }
        if (password != confirmPassword) {
            onError("Passwords do not match.")
            return
        }
        viewModelScope.launch {
            _isAuthBusy.value = true
            val result = cloudSyncEngine.registerCustomer(
                phone = cleanPhone,
                displayName = cleanName,
                password = password,
                profile = profileType,
                email = email.trim().ifBlank { null }
            )
            _isAuthBusy.value = false
            result.fold(
                onSuccess = { outcome ->
                    val creds = outcome.credentials
                    sessionManager.activateCloudSession(
                        customerId = creds.customerId,
                        displayName = creds.displayName,
                        phoneE164 = creds.phoneE164,
                        profileType = creds.profileType,
                        currentTaskId = taskId
                    )
                    if (outcome.recoveryCodes.isNotEmpty()) {
                        _pendingRecoveryCodes.value = outcome.recoveryCodes
                    }
                    _destination.value = AppDestination.Home
                    CloudSyncScheduler.ensurePeriodicSync(container.app)
                },
                onFailure = { err ->
                    onError(err.message ?: "Registration failed.")
                }
            )
        }
    }

    fun dismissRecoveryCodes() {
        _pendingRecoveryCodes.value = null
    }

    fun resetCloudPassword(
        identifier: String,
        recoveryCode: String,
        newPassword: String,
        onResult: (Result<String>) -> Unit
    ) {
        viewModelScope.launch {
            _isAuthBusy.value = true
            val res = cloudSyncEngine.resetPasswordWithRecovery(identifier, recoveryCode, newPassword)
            _isAuthBusy.value = false
            onResult(res)
        }
    }

    fun signOut() {
        val wasCloud = session.value?.isCloudAccount == true
        wifiSyncEngine.stopOwnerHost()
        wifiSyncEngine.stopScanningLocalWifi()
        speechController.stop()
        sessionManager.signOut()
        _activeEventId.value = null
        _cloudPricingBundle.value = null
        _cloudPricingError.value = null
        _destination.value = AppDestination.Login
        if (wasCloud) {
            viewModelScope.launch {
                cloudSyncEngine.signOutCloud()
            }
        }
    }

    fun switchDemoProfile(profileType: UserProfileType) {
        sessionManager.switchDemoProfile(profileType)
    }

    fun triggerManualCloudSync() {
        if (session.value?.isCloudAccount != true) return
        viewModelScope.launch {
            cloudSyncEngine.pullCustomerEventCatalog()
            when (val res = cloudSyncEngine.syncAllPendingCloudEvents()) {
                is CloudSyncRunResult.Success -> postMessage(
                    if (res.pushed == 0 && res.pulled == 0) "Cloud is up to date."
                    else "Cloud synced (${res.pushed} sent, ${res.pulled} received)."
                )
                is CloudSyncRunResult.RetryableError -> {
                    CloudSyncScheduler.enqueueImmediateSync(container.app)
                    postMessage("Server unreachable; offline changes queued for auto-sync.")
                }
                is CloudSyncRunResult.SkippedDemoOrSignedOut -> Unit
            }
        }
    }

    fun navigateTo(dest: AppDestination) {
        // Block protected navigation if unauthenticated (spec §3.4)
        if (session.value == null && dest !is AppDestination.Login && dest !is AppDestination.Register) {
            _destination.value = AppDestination.Login
            return
        }
        if (dest is AppDestination.EventWorkspace) {
            _activeEventId.value = dest.eventId
            _moreSubScreen.value = MoreSubScreen.HUB
            val cachedMem = myMemberships.value.firstOrNull { it.eventId == dest.eventId }
            if (cachedMem != null) {
                val role = PermissionGuard.roleOf(cachedMem)
                _workspaceTab.value = if (role == EventRole.COUNTER_JOINER) {
                    WorkspaceTab.GIFTS_COUNTER
                } else {
                    WorkspaceTab.OVERVIEW
                }
            } else {
                // Membership may have just been persisted (e.g., right after Wi-Fi join); resolve from Room directly
                viewModelScope.launch {
                    val freshMem = repository.db.membershipDao().getMembership(
                        dest.eventId,
                        repository.deviceIdentity.deviceId
                    )
                    if (_activeEventId.value == dest.eventId) {
                        val role = PermissionGuard.roleOf(freshMem)
                        _workspaceTab.value = if (role == EventRole.COUNTER_JOINER) {
                            WorkspaceTab.GIFTS_COUNTER
                        } else {
                            WorkspaceTab.OVERVIEW
                        }
                    }
                }
            }
        }
        _destination.value = dest
    }

    fun selectWorkspaceTab(tab: WorkspaceTab) {
        _workspaceTab.value = tab
        if (tab != WorkspaceTab.MORE) {
            _moreSubScreen.value = MoreSubScreen.HUB
        }
    }

    fun openMoreSubScreen(sub: MoreSubScreen) {
        _workspaceTab.value = WorkspaceTab.MORE
        _moreSubScreen.value = sub
    }

    fun toggleHideAmounts() {
        _hideAmounts.value = !_hideAmounts.value
    }

    // --- Event Creation Flow (Section 3 + Commercial Cloud Activation) ---

    fun startCreateEventFlow() {
        val active = session.value
        val profile = active?.profileType ?: UserProfileType.FAMILY
        navigateTo(AppDestination.PaymentActivation(profile))
        if (active?.isCloudAccount == true) {
            loadCloudPricing(profile, promoCode = null)
        }
    }

    fun loadCloudPricing(profileType: UserProfileType, promoCode: String? = null) {
        viewModelScope.launch {
            _isPricingLoading.value = true
            _cloudPricingError.value = null
            cloudSyncEngine.fetchPricingAndResumable(profileType, promoCode).fold(
                onSuccess = { bundle ->
                    _cloudPricingBundle.value = bundle
                },
                onFailure = { err ->
                    _cloudPricingError.value = err.message ?: "Could not load pricing from server."
                }
            )
            _isPricingLoading.value = false
        }
    }

    fun activateCloudFreeOrPromo(profileType: UserProfileType, promoCode: String?) {
        viewModelScope.launch {
            _isPricingLoading.value = true
            _cloudPricingError.value = null
            cloudSyncEngine.createCloudOrder(profile = profileType, promoCode = promoCode).fold(
                onSuccess = { order ->
                    if (order.status.equals("VERIFIED", ignoreCase = true)) {
                        resumeCloudActivation(order)
                    } else {
                        _cloudPricingError.value =
                            "Order ${order.orderId} created (${order.status}). Online checkout is currently disabled — request manual activation from FunCol admin or apply a free promo code."
                    }
                },
                onFailure = { err ->
                    _cloudPricingError.value = err.message ?: "Could not activate event order."
                }
            )
            _isPricingLoading.value = false
        }
    }

    fun resumeCloudActivation(order: EventOrderDto) {
        val profile = CloudProfileMapper.fromApi(order.profile)
        val label = order.activation?.activationType ?: order.provider
        val draft = DraftEntitlementEntity(
            draftId = "cloud:${order.orderId}",
            profileType = profile.name,
            feeLabel = "Verified activation ($label)",
            status = "AVAILABLE",
            createdAt = System.currentTimeMillis()
        )
        _destination.value = AppDestination.CreateEventForm(draft)
    }

    fun confirmDemoPaymentOk(profileType: UserProfileType) {
        viewModelScope.launch {
            val draft = repository.acquireOrReuseDraftEntitlement(profileType)
            _destination.value = AppDestination.CreateEventForm(draft)
        }
    }

    fun submitCreateEvent(request: CreateEventRequest) {
        viewModelScope.launch {
            if (request.draftId.startsWith("cloud:")) {
                val orderId = request.draftId.removePrefix("cloud:")
                val localEventId = UUID.randomUUID().toString()
                val isoDate = normalizeEventDateIso(request.eventDate)
                cloudSyncEngine.activateEventOnCloud(
                    orderId = orderId,
                    localEventId = localEventId,
                    title = request.name.trim(),
                    eventDate = isoDate,
                    venue = request.venue.trim(),
                    budgetPaise = request.budgetPaise
                ).fold(
                    onSuccess = { remote ->
                        repository.createCloudBackedEvent(
                            request = request.copy(eventDate = isoDate),
                            cloudEventId = remote.eventId,
                            cloudOrderId = orderId,
                            publicCode = remote.publicCode
                        ).fold(
                            onSuccess = { created ->
                                _cloudPricingBundle.value = null
                                _destination.value = AppDestination.EventCreated(created)
                            },
                            onFailure = { err ->
                                postMessage(err.message ?: "Event activated on cloud, local save failed.")
                            }
                        )
                    },
                    onFailure = { err ->
                        postMessage(err.message ?: "Could not activate event on FunCol server.")
                    }
                )
            } else {
                repository.createEventFromDraft(request).fold(
                    onSuccess = { created ->
                        _destination.value = AppDestination.EventCreated(created)
                    },
                    onFailure = { err ->
                        postMessage(err.message ?: "Could not create event.")
                    }
                )
            }
        }
    }

    private fun normalizeEventDateIso(raw: String): String {
        val trimmed = raw.trim()
        if (Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(trimmed)) return trimmed
        val formats = listOf("dd MMM yyyy", "d MMM yyyy", "dd/MM/yyyy", "dd-MM-yyyy")
        for (pattern in formats) {
            runCatching {
                val parser = java.text.SimpleDateFormat(pattern, java.util.Locale.ENGLISH)
                parser.isLenient = false
                val parsed = parser.parse(trimmed)
                if (parsed != null) {
                    return java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(parsed)
                }
            }
        }
        return java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
    }

    // --- Gift Desk & Corrections ---

    suspend fun checkDuplicateGift(
        eventId: String,
        guestName: String,
        town: String,
        totalPaise: Long,
        referenceNo: String
    ): DuplicateGiftWarning? {
        return repository.findPotentialDuplicate(eventId, guestName, town, totalPaise, referenceNo)
    }

    fun saveGift(
        eventId: String,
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
    ) {
        viewModelScope.launch {
            val actor = session.value?.displayName ?: "Operator"
            repository.recordGift(
                eventId = eventId,
                submissionId = submissionId,
                guestName = guestName,
                isAnonymous = isAnonymous,
                town = town,
                phone = phone,
                sessionName = sessionName,
                side = side,
                intermediary = intermediary,
                occasionNote = occasionNote,
                lines = lines,
                operatorName = actor,
                enqueuePrint = enqueuePrint,
                templateType = templateType
            ).fold(
                onSuccess = { saved ->
                    onSaved(saved.receiptNumber)
                    if (enqueuePrint) {
                        val jobs = repository.db.printAndSyncDao().getPrintJobsOnce(eventId)
                        val latestJob = jobs.firstOrNull { it.giftId == saved.giftId }
                        val profile = printerProfiles.value.firstOrNull { it.isDefault } ?: printerProfiles.value.firstOrNull()
                        if (latestJob != null && profile != null && profile.macAddress.isNotBlank()) {
                            when (val out = printerTransport.dispatchPrintJob(latestJob, profile)) {
                                is PrintSendOutcome.Sent -> postMessage("Saved ${saved.receiptNumber} and sent to printer.")
                                is PrintSendOutcome.FailedBeforeBytes -> postMessage("Saved ${saved.receiptNumber}. Queued to print (${out.reason})")
                                is PrintSendOutcome.OutcomeUnknownAfterBytes -> postMessage("Saved ${saved.receiptNumber}. ${out.reason}")
                            }
                        } else {
                            postMessage("Saved ${saved.receiptNumber} · Slip queued (no Bluetooth printer paired yet).")
                        }
                    } else {
                        postMessage("Saved ${saved.receiptNumber} locally.")
                    }
                },
                onFailure = { err ->
                    postMessage(err.message ?: "Could not save gift.")
                }
            )
        }
    }

    fun correctGift(
        eventId: String,
        originalGiftId: String,
        reason: String,
        newGuestName: String,
        newTown: String,
        newPhone: String,
        newLines: List<NewGiftLineInput>,
        enqueueReprint: Boolean
    ) {
        viewModelScope.launch {
            val actor = session.value?.displayName ?: "Operator"
            repository.reverseAndReplaceGift(
                eventId = eventId,
                originalGiftId = originalGiftId,
                reason = reason,
                newGuestName = newGuestName,
                newTown = newTown,
                newPhone = newPhone,
                newLines = newLines,
                operatorName = actor,
                enqueueReprint = enqueueReprint
            ).fold(
                onSuccess = { postMessage("Replaced with ${it.receiptNumber}. Original marked reversed.") },
                onFailure = { postMessage(it.message ?: "Correction failed.") }
            )
        }
    }

    fun reprintGift(eventId: String, giftId: String, templateType: String) {
        viewModelScope.launch {
            repository.enqueueReprint(eventId, giftId, templateType).fold(
                onSuccess = { job ->
                    val profile = printerProfiles.value.firstOrNull { it.isDefault } ?: printerProfiles.value.firstOrNull()
                    if (profile != null && profile.macAddress.isNotBlank()) {
                        when (val out = printerTransport.dispatchPrintJob(job, profile)) {
                            is PrintSendOutcome.Sent -> postMessage("Reprinted ${job.receiptNumber} (COPY).")
                            is PrintSendOutcome.FailedBeforeBytes -> postMessage("Queued COPY ${job.receiptNumber}: ${out.reason}")
                            is PrintSendOutcome.OutcomeUnknownAfterBytes -> postMessage("COPY ${job.receiptNumber}: ${out.reason}")
                        }
                    } else {
                        postMessage("Queued COPY of ${job.receiptNumber} in Print Studio.")
                    }
                },
                onFailure = { postMessage(it.message ?: "Reprint denied.") }
            )
        }
    }

    // --- Expenses, People, Planner ---

    fun saveExpense(eventId: String, expense: ExpenseEntity) {
        viewModelScope.launch {
            repository.saveExpense(eventId, expense, session.value?.displayName ?: "Owner").fold(
                onSuccess = { postMessage("Expense saved.") },
                onFailure = { postMessage(it.message ?: "Could not save expense.") }
            )
        }
    }

    fun savePerson(eventId: String, person: PersonEntity) {
        viewModelScope.launch {
            repository.savePerson(eventId, person).fold(
                onSuccess = { postMessage("Saved ${person.name}.") },
                onFailure = { postMessage(it.message ?: "Could not save person.") }
            )
        }
    }

    fun saveReciprocalGift(item: ReciprocalGiftEntity) {
        viewModelScope.launch {
            repository.saveReciprocalGift(item)
            postMessage("Saved to private Given & received record.")
        }
    }

    fun savePlannerContract(eventId: String, contract: PlannerContractEntity) {
        viewModelScope.launch {
            repository.savePlannerContract(eventId, contract).fold(
                onSuccess = { postMessage("Client contract updated.") },
                onFailure = { postMessage(it.message ?: "Update failed.") }
            )
        }
    }

    fun saveVendorBill(eventId: String, bill: VendorBillEntity) {
        viewModelScope.launch {
            repository.saveVendorBill(eventId, bill).fold(
                onSuccess = { postMessage("Vendor bill saved.") },
                onFailure = { postMessage(it.message ?: "Failed to save bill.") }
            )
        }
    }

    fun savePlannerPayment(eventId: String, payment: PlannerPaymentEntity) {
        viewModelScope.launch {
            repository.savePlannerPayment(eventId, payment).fold(
                onSuccess = { postMessage("Payment recorded.") },
                onFailure = { postMessage(it.message ?: "Failed to record payment.") }
            )
        }
    }

    fun savePlannerTask(eventId: String, task: PlannerTaskEntity) {
        viewModelScope.launch {
            repository.savePlannerTask(eventId, task)
        }
    }

    // --- Cash Handover, Count, Close & Reports ---

    fun recordHandover(eventId: String, handover: HandoverEntity) {
        viewModelScope.launch {
            repository.recordHandover(eventId, handover, session.value?.displayName ?: "Owner").fold(
                onSuccess = { postMessage("Cash handover recorded.") },
                onFailure = { postMessage(it.message ?: "Handover failed.") }
            )
        }
    }

    fun recordCashCount(eventId: String, count: CashCountEntity) {
        viewModelScope.launch {
            repository.recordCashCount(eventId, count, session.value?.displayName ?: "Owner").fold(
                onSuccess = { postMessage("Cash denomination count saved.") },
                onFailure = { postMessage(it.message ?: "Count failed.") }
            )
        }
    }

    fun toggleFreezeIntake(eventId: String, freeze: Boolean) {
        viewModelScope.launch {
            repository.toggleFreezeIntake(eventId, freeze, session.value?.displayName ?: "Owner").fold(
                onSuccess = { postMessage(if (freeze) "Counter intake frozen." else "Counter intake resumed.") },
                onFailure = { postMessage(it.message ?: "Action denied.") }
            )
        }
    }

    fun closeEvent(eventId: String) {
        viewModelScope.launch {
            repository.closeEvent(eventId, session.value?.displayName ?: "Owner").fold(
                onSuccess = { postMessage("Event closed read-only.") },
                onFailure = { postMessage(it.message ?: "Could not close event.") }
            )
        }
    }

    fun reopenEvent(eventId: String, reason: String) {
        viewModelScope.launch {
            repository.reopenEvent(eventId, reason, session.value?.displayName ?: "Owner").fold(
                onSuccess = { postMessage("Event reopened with incremented report version (no extra fee).") },
                onFailure = { postMessage(it.message ?: "Could not reopen event.") }
            )
        }
    }

    fun exportCsv(eventId: String, includePhones: Boolean, onReady: (File) -> Unit) {
        viewModelScope.launch {
            reportExporter.exportCsvRegister(eventId, includePhones).fold(
                onSuccess = { onReady(it) },
                onFailure = { postMessage(it.message ?: "CSV export failed.") }
            )
        }
    }

    fun exportPdf(eventId: String, includePhones: Boolean, onReady: (File) -> Unit) {
        viewModelScope.launch {
            reportExporter.exportPdfReport(eventId, includePhones).fold(
                onSuccess = { onReady(it) },
                onFailure = { postMessage(it.message ?: "PDF export failed.") }
            )
        }
    }

    // --- Team, Wi-Fi Pairing & Sync ---

    fun startOwnerWifiInvite(eventId: String, role: EventRole, stationCode: String) {
        viewModelScope.launch {
            val ev = repository.db.eventDao().getEvent(eventId) ?: return@launch
            val currentEndpoint = wifiSyncEngine.hostStatus.value.endpoint.ifBlank {
                "${wifiSyncEngine.getLocalWifiIpv4()}:0"
            }
            val inviteResult = repository.createLocalInvitation(eventId, role, stationCode, currentEndpoint)
            inviteResult.fold(
                onSuccess = { invite ->
                    if (wifiSyncEngine.hostStatus.value.isHosting && wifiSyncEngine.hostStatus.value.eventId == eventId) {
                        wifiSyncEngine.updateActiveInvite(invite)
                        postMessage("New single-use invite ready (${invite.verificationCode}).")
                    } else {
                        wifiSyncEngine.startOwnerHost(eventId, ev.humanId, invite).fold(
                            onSuccess = { status ->
                                postMessage("Wi-Fi pairing active on ${status.endpoint}")
                            },
                            onFailure = { err ->
                                postMessage(err.message ?: "Could not start Wi-Fi host.")
                            }
                        )
                    }
                },
                onFailure = { err ->
                    postMessage(err.message ?: "Could not create invite.")
                }
            )
        }
    }

    fun startOwnerHostOnly(eventId: String) {
        viewModelScope.launch {
            val ev = repository.db.eventDao().getEvent(eventId) ?: return@launch
            wifiSyncEngine.startOwnerHost(eventId, ev.humanId, null).fold(
                onSuccess = { postMessage("Sync host active on ${it.endpoint}") },
                onFailure = { postMessage(it.message ?: "Failed to start Wi-Fi host.") }
            )
        }
    }

    fun stopOwnerWifiHost() {
        wifiSyncEngine.stopOwnerHost()
        postMessage("Stopped local Wi-Fi pairing session.")
    }

    fun decideJoinRequest(requestId: String, approve: Boolean) {
        wifiSyncEngine.decideJoinRequest(requestId, approve)
        postMessage(if (approve) "Approved device join." else "Declined join request.")
    }

    fun revokeMember(eventId: String, targetDeviceId: String) {
        viewModelScope.launch {
            repository.revokeMember(eventId, targetDeviceId, session.value?.displayName ?: "Owner").fold(
                onSuccess = { postMessage("Member revoked. Late offline changes will be quarantined.") },
                onFailure = { postMessage(it.message ?: "Revoke failed.") }
            )
        }
    }

    fun resolveQuarantine(eventId: String, opUuid: String, approve: Boolean) {
        viewModelScope.launch {
            repository.resolveQuarantinedOperation(eventId, opUuid, approve, session.value?.displayName ?: "Owner").fold(
                onSuccess = { postMessage(if (approve) "Quarantined entry approved." else "Quarantined entry rejected.") },
                onFailure = { postMessage(it.message ?: "Action failed.") }
            )
        }
    }

    fun requestJoinOverWifi(
        host: String,
        port: Int,
        humanEventId: String,
        verificationCode: String,
        secretToken: String,
        onResult: (Result<EventEntity>) -> Unit
    ) {
        viewModelScope.launch {
            val name = session.value?.displayName ?: "Counter Staff"
            val result = wifiSyncEngine.requestJoinOverWifi(
                host = host,
                port = port,
                humanEventId = humanEventId,
                verificationCode = verificationCode,
                secretToken = secretToken,
                joinerDisplayName = name
            )
            result.fold(
                onSuccess = { ev ->
                    postMessage("Joined ${ev.name}!")
                },
                onFailure = { err ->
                    postMessage(err.message ?: "Could not join event.")
                }
            )
            onResult(result)
        }
    }

    fun syncPendingToOwner(eventId: String, overrideEndpoint: String?) {
        viewModelScope.launch {
            wifiSyncEngine.pushPendingOperationsToOwner(eventId, overrideEndpoint).fold(
                onSuccess = { postMessage(it) },
                onFailure = { postMessage(it.message ?: "Wi-Fi sync failed.") }
            )
        }
    }

    // --- Print Studio & Settings & Backup ---

    fun saveTemplate(template: TemplateVersionEntity) {
        viewModelScope.launch {
            repository.saveTemplate(template)
            postMessage("Saved ${template.title} template (v${template.versionNumber + 1}).")
        }
    }

    fun selectBluetoothPrinter(name: String, macAddress: String) {
        viewModelScope.launch {
            repository.savePrinterProfile(
                PrinterProfileEntity(
                    profileId = "default_58mm_384",
                    name = name,
                    macAddress = macAddress,
                    transport = "BLUETOOTH_SPP",
                    printableWidthDots = 384,
                    density = 2,
                    feedLines = 4,
                    packetSize = 256,
                    isDefault = true
                )
            )
            postMessage("Paired printer profile: $name")
        }
    }

    fun retryPrintJob(job: PrintJobEntity) {
        viewModelScope.launch {
            val profile = printerProfiles.value.firstOrNull { it.isDefault } ?: printerProfiles.value.firstOrNull()
            if (profile == null) {
                postMessage("No printer profile configured.")
                return@launch
            }
            when (val out = printerTransport.dispatchPrintJob(job, profile)) {
                is PrintSendOutcome.Sent -> postMessage("Printed ${job.receiptNumber}.")
                is PrintSendOutcome.FailedBeforeBytes -> postMessage(out.reason)
                is PrintSendOutcome.OutcomeUnknownAfterBytes -> postMessage(out.reason)
            }
        }
    }

    fun skipPrintJob(job: PrintJobEntity) {
        viewModelScope.launch {
            repository.updatePrintJobStatus(job.jobId, "SENT", "Skipped by operator")
        }
    }

    fun printCalibrationStrip(mode: DitherMode) {
        viewModelScope.launch {
            val profile = printerProfiles.value.firstOrNull { it.isDefault } ?: printerProfiles.value.firstOrNull()
            if (profile == null) {
                postMessage("No printer profile configured.")
                return@launch
            }
            when (val out = printerTransport.sendCalibrationStrip(profile, mode)) {
                is PrintSendOutcome.Sent -> postMessage("Calibration strip sent to ${profile.name}.")
                is PrintSendOutcome.FailedBeforeBytes -> postMessage(out.reason)
                is PrintSendOutcome.OutcomeUnknownAfterBytes -> postMessage(out.reason)
            }
        }
    }

    fun updateLanguage(code: String) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(languageCode = code) }
        }
    }

    fun updateGiftTerm(code: String) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(giftTermCode = code) }
        }
    }

    fun togglePrivacyScreen(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(privacyScreenEnabled = enabled) }
        }
    }

    fun createBackupBytes(eventId: String, passphrase: String, onReady: (ByteArray, String) -> Unit) {
        viewModelScope.launch {
            val ev = repository.db.eventDao().getEvent(eventId)
            archiveManager.createEncryptedEventBackup(eventId, passphrase).fold(
                onSuccess = { bytes ->
                    val fname = "FunCol_Backup_${ev?.humanId ?: "Event"}.funcolbak"
                    onReady(bytes, fname)
                    postMessage("Encrypted backup created (${bytes.size / 1024 + 1} KB).")
                },
                onFailure = { postMessage(it.message ?: "Backup failed.") }
            )
        }
    }

    fun exportHelperOpsBytes(eventId: String, passphrase: String, onReady: (ByteArray, String) -> Unit) {
        viewModelScope.launch {
            archiveManager.exportHelperPendingPackage(eventId, passphrase).fold(
                onSuccess = { bytes ->
                    onReady(bytes, "FunCol_HelperOps_${UUID.randomUUID().toString().take(6)}.funcolpkg")
                    postMessage("Encrypted helper change package ready to share.")
                },
                onFailure = { postMessage(it.message ?: "Export failed.") }
            )
        }
    }

    fun importHelperOpsBytes(bytes: ByteArray, passphrase: String) {
        viewModelScope.launch {
            archiveManager.importHelperPendingPackage(bytes, passphrase).fold(
                onSuccess = { postMessage(it) },
                onFailure = { postMessage(it.message ?: "Could not decrypt/import helper package.") }
            )
        }
    }

    fun stageRestorePreview(bytes: ByteArray, passphrase: String) {
        archiveManager.verifyAndPreviewBackup(bytes, passphrase).fold(
            onSuccess = { _restorePreview.value = it },
            onFailure = { postMessage("Verification failed: ${it.message ?: "Wrong passphrase or corrupted archive."}") }
        )
    }

    fun clearRestorePreview() {
        _restorePreview.value = null
    }

    fun confirmApplyRestore() {
        val preview = _restorePreview.value ?: return
        viewModelScope.launch {
            archiveManager.applyVerifiedRestore(preview, session.value?.displayName ?: "Owner").fold(
                onSuccess = { ev ->
                    _restorePreview.value = null
                    postMessage("Restored ${ev.name} cleanly. Re-pair helper devices if needed.")
                },
                onFailure = { postMessage(it.message ?: "Restore failed; live data preserved.") }
            )
        }
    }

    fun deleteLocalEvent(eventId: String) {
        viewModelScope.launch {
            repository.deleteLocalEvent(eventId).fold(
                onSuccess = {
                    if (_activeEventId.value == eventId) {
                        _activeEventId.value = null
                        _destination.value = AppDestination.Home
                    }
                    postMessage("Removed local event.")
                },
                onFailure = { postMessage(it.message ?: "Could not remove event.") }
            )
        }
    }

    class Factory(private val container: FunColContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return FunColViewModel(container) as T
        }
    }
}

private data class Quint<A, B, C, D, E>(val a: A, val b: B, val c: C, val d: D, val e: E)
