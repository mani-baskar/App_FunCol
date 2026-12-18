package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Handshake
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.i18n.LocalStrings
import com.example.data.db.AppSettingsEntity
import com.example.data.db.EventEntity
import com.example.data.db.PrinterProfileEntity
import com.example.domain.PermissionGuard
import com.example.identity.EventRole
import com.example.identity.UserProfileType
import com.example.recovery.RestorePreview
import com.example.ui.ActiveEventState
import com.example.ui.FunColViewModel
import com.example.ui.MoreSubScreen
import com.example.ui.WorkspaceTab

private data class NavDestItem(
    val tab: WorkspaceTab,
    val label: String,
    val icon: ImageVector
)

/**
 * Adaptive Event Workspace shell (spec §3):
 * - Family profile gets: Overview, Gifts, Expenses, People + More
 * - Planner profile gets: Overview, Client, Vendors, Tasks + More
 * - Counter joiner gets: Scoped Station Counter + More (Sync & Print)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EventWorkspaceScreen(
    vm: FunColViewModel,
    state: ActiveEventState,
    allEvents: List<EventEntity>,
    settings: AppSettingsEntity,
    printerProfiles: List<PrinterProfileEntity>,
    restorePreview: RestorePreview?,
    activeTab: WorkspaceTab,
    moreSubScreen: MoreSubScreen,
    hideAmounts: Boolean,
    onBackToHome: () -> Unit
) {
    val strings = LocalStrings.current
    val event = state.event ?: return
    val membership = state.membership ?: return
    val role = PermissionGuard.roleOf(membership)
    val isPlannerEvent = event.createdByProfile == UserProfileType.MANAGER.name
    val effectiveTab = when {
        role == EventRole.COUNTER_JOINER && activeTab != WorkspaceTab.GIFTS_COUNTER && activeTab != WorkspaceTab.MORE ->
            WorkspaceTab.GIFTS_COUNTER
        else -> activeTab
    }

    BackHandler {
        if (effectiveTab == WorkspaceTab.MORE && moreSubScreen != MoreSubScreen.HUB) {
            vm.openMoreSubScreen(MoreSubScreen.HUB)
        } else {
            onBackToHome()
        }
    }

    val navItems = when {
        role == EventRole.COUNTER_JOINER -> listOf(
            NavDestItem(WorkspaceTab.GIFTS_COUNTER, strings.counter, Icons.Default.CardGiftcard),
            NavDestItem(WorkspaceTab.MORE, strings.more, Icons.Default.MoreHoriz)
        )
        isPlannerEvent -> listOf(
            NavDestItem(WorkspaceTab.OVERVIEW, strings.overview, Icons.Default.Dashboard),
            NavDestItem(WorkspaceTab.CLIENT, strings.client, Icons.Default.Handshake),
            NavDestItem(WorkspaceTab.VENDORS, strings.vendors, Icons.Default.Storefront),
            NavDestItem(WorkspaceTab.TASKS, strings.tasks, Icons.Default.Checklist),
            NavDestItem(WorkspaceTab.MORE, strings.more, Icons.Default.MoreHoriz)
        )
        else -> listOf(
            NavDestItem(WorkspaceTab.OVERVIEW, strings.overview, Icons.Default.Dashboard),
            NavDestItem(WorkspaceTab.GIFTS_COUNTER, strings.gifts, Icons.Default.CardGiftcard),
            NavDestItem(WorkspaceTab.EXPENSES, strings.expenses, Icons.Default.AccountBalanceWallet),
            NavDestItem(WorkspaceTab.PEOPLE, strings.people, Icons.Default.People),
            NavDestItem(WorkspaceTab.MORE, strings.more, Icons.Default.MoreHoriz)
        )
    }

    val topTitle = when {
        effectiveTab == WorkspaceTab.MORE && moreSubScreen != MoreSubScreen.HUB -> when (moreSubScreen) {
            MoreSubScreen.TEAM_SYNC -> strings.team
            MoreSubScreen.PRINT_STUDIO -> strings.printStudio
            MoreSubScreen.CLOSE_REPORTS -> strings.closeEvent
            MoreSubScreen.BACKUP -> strings.backup
            MoreSubScreen.LANGUAGE -> strings.languageSettings
            MoreSubScreen.HUB -> strings.more
        }
        else -> event.name
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(topTitle, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = "${event.humanId} · ${role?.label ?: "Restricted"}${if (event.isSample) " · DEMO" else ""}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (effectiveTab == WorkspaceTab.MORE && moreSubScreen != MoreSubScreen.HUB) {
                                vm.openMoreSubScreen(MoreSubScreen.HUB)
                            } else {
                                onBackToHome()
                            }
                        },
                        modifier = Modifier.testTag("workspace_back_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        },
        bottomBar = {
            NavigationBar {
                navItems.forEach { item ->
                    NavigationBarItem(
                        selected = effectiveTab == item.tab,
                        onClick = { vm.selectWorkspaceTab(item.tab) },
                        icon = { Icon(item.icon, contentDescription = item.label) },
                        label = { Text(item.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        modifier = Modifier.testTag("nav_tab_${item.tab.name.lowercase()}")
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Box(
                modifier = Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxSize()
            ) {
                when (effectiveTab) {
                    WorkspaceTab.OVERVIEW -> {
                        if (isPlannerEvent) {
                            PlannerOverviewScreen(
                                state = state,
                                hideAmounts = hideAmounts,
                                onToggleHide = vm::toggleHideAmounts,
                                onRecordPayment = { vm.selectWorkspaceTab(WorkspaceTab.CLIENT) },
                                onOpenTasks = { vm.selectWorkspaceTab(WorkspaceTab.TASKS) }
                            )
                        } else {
                            FamilyOverviewScreen(
                                state = state,
                                hideAmounts = hideAmounts,
                                onToggleHide = vm::toggleHideAmounts,
                                onAddGift = { vm.selectWorkspaceTab(WorkspaceTab.GIFTS_COUNTER) },
                                onOpenCloseReconcile = { vm.openMoreSubScreen(MoreSubScreen.CLOSE_REPORTS) },
                                onOpenTeamSync = { vm.openMoreSubScreen(MoreSubScreen.TEAM_SYNC) }
                            )
                        }
                    }

                    WorkspaceTab.GIFTS_COUNTER -> GiftDeskScreen(
                        state = state,
                        hideAmounts = hideAmounts,
                        speechController = vm.speechController,
                        onCheckDuplicate = { evId, name, town, total, ref ->
                            vm.checkDuplicateGift(evId, name, town, total, ref)
                        },
                        onSaveGift = { subId, gName, anon, town, phone, sess, side, inter, note, lines, print, tmpl, onSaved ->
                            vm.saveGift(
                                event.eventId, subId, gName, anon, town, phone, sess, side, inter, note, lines, print, tmpl, onSaved
                            )
                        },
                        onCorrectGift = { origId, reason, newName, newTown, newPhone, newLines, reprint ->
                            vm.correctGift(event.eventId, origId, reason, newName, newTown, newPhone, newLines, reprint)
                        },
                        onReprintGift = { giftId, tmpl -> vm.reprintGift(event.eventId, giftId, tmpl) },
                        onQuickSyncHelper = { vm.syncPendingToOwner(event.eventId, null) }
                    )

                    WorkspaceTab.EXPENSES -> ExpensesScreen(
                        state = state,
                        hideAmounts = hideAmounts,
                        onSaveExpense = { vm.saveExpense(event.eventId, it) }
                    )

                    WorkspaceTab.PEOPLE -> PeopleScreen(
                        state = state,
                        onSavePerson = { vm.savePerson(event.eventId, it) }
                    )

                    WorkspaceTab.CLIENT -> PlannerClientScreen(
                        state = state,
                        hideAmounts = hideAmounts,
                        onSaveContract = { vm.savePlannerContract(event.eventId, it) },
                        onSavePayment = { vm.savePlannerPayment(event.eventId, it) }
                    )

                    WorkspaceTab.VENDORS -> PlannerVendorsScreen(
                        state = state,
                        hideAmounts = hideAmounts,
                        onSaveBill = { vm.saveVendorBill(event.eventId, it) },
                        onSavePayment = { vm.savePlannerPayment(event.eventId, it) }
                    )

                    WorkspaceTab.TASKS -> PlannerTasksScreen(
                        state = state,
                        onSaveTask = { vm.savePlannerTask(event.eventId, it) }
                    )

                    WorkspaceTab.MORE -> when (moreSubScreen) {
                        MoreSubScreen.HUB -> MoreHubScreen(
                            state = state,
                            settings = settings,
                            onSelectSub = vm::openMoreSubScreen,
                            onTogglePrivacyScreen = vm::togglePrivacyScreen,
                            onDeleteLocalEvent = { vm.deleteLocalEvent(event.eventId) }
                        )

                        MoreSubScreen.TEAM_SYNC -> TeamSyncScreen(
                            state = state,
                            wifiSyncEngine = vm.wifiSyncEngine,
                            onStartOwnerInvite = { r, st -> vm.startOwnerWifiInvite(event.eventId, r, st) },
                            onStartOwnerHostOnly = { vm.startOwnerHostOnly(event.eventId) },
                            onStopOwnerHost = vm::stopOwnerWifiHost,
                            onDecideJoin = vm::decideJoinRequest,
                            onRevokeMember = { devId -> vm.revokeMember(event.eventId, devId) },
                            onResolveQuarantine = { opId, ok -> vm.resolveQuarantine(event.eventId, opId, ok) },
                            onPushPendingToOwner = { ep -> vm.syncPendingToOwner(event.eventId, ep) },
                            onExportHelperPackage = { pass, cb -> vm.exportHelperOpsBytes(event.eventId, pass, cb) },
                            onImportHelperPackage = vm::importHelperOpsBytes
                        )

                        MoreSubScreen.PRINT_STUDIO -> PrintStudioScreen(
                            state = state,
                            printerProfiles = printerProfiles,
                            printerTransport = vm.printerTransport,
                            onSaveTemplate = vm::saveTemplate,
                            onSelectPrinter = vm::selectBluetoothPrinter,
                            onRetryJob = vm::retryPrintJob,
                            onSkipJob = vm::skipPrintJob,
                            onPrintCalibration = vm::printCalibrationStrip
                        )

                        MoreSubScreen.CLOSE_REPORTS -> CloseEventScreen(
                            state = state,
                            hideAmounts = hideAmounts,
                            onToggleFreeze = { vm.toggleFreezeIntake(event.eventId, it) },
                            onRecordHandover = { vm.recordHandover(event.eventId, it) },
                            onRecordCashCount = { vm.recordCashCount(event.eventId, it) },
                            onExportCsv = { phones, cb -> vm.exportCsv(event.eventId, phones, cb) },
                            onExportPdf = { phones, cb -> vm.exportPdf(event.eventId, phones, cb) },
                            onCloseEvent = { vm.closeEvent(event.eventId) },
                            onReopenEvent = { reason -> vm.reopenEvent(event.eventId, reason) }
                        )

                        MoreSubScreen.BACKUP -> BackupRestoreScreen(
                            events = allEvents,
                            activeEventId = event.eventId,
                            settings = settings,
                            restorePreview = restorePreview,
                            onCreateBackup = vm::createBackupBytes,
                            onStageRestore = vm::stageRestorePreview,
                            onConfirmRestore = vm::confirmApplyRestore,
                            onClearPreview = vm::clearRestorePreview,
                            onBack = null
                        )

                        MoreSubScreen.LANGUAGE -> LanguageSettingsScreen(
                            settings = settings,
                            speechController = vm.speechController,
                            onChangeLanguage = vm::updateLanguage,
                            onChangeGiftTerm = vm::updateGiftTerm,
                            onBack = null
                        )
                    }
                }
            }
        }
    }
}
