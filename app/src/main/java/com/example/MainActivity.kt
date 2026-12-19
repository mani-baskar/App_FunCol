package com.example

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.i18n.AppLanguage
import com.example.core.i18n.GiftTerm
import com.example.ui.AppDestination
import com.example.ui.FunColViewModel
import com.example.ui.MoreSubScreen
import com.example.ui.screens.BackupRestoreScreen
import com.example.ui.screens.CreateEventScreen
import com.example.ui.screens.EventCreatedScreen
import com.example.ui.screens.EventWorkspaceScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.JoinByIdScreen
import com.example.ui.screens.LanguageSettingsScreen
import com.example.ui.screens.LoginScreen
import com.example.ui.screens.PaymentActivationScreen
import com.example.ui.screens.ReciprocalHistoryScreen
import com.example.ui.screens.RecoveryCodesDialog
import com.example.ui.screens.RegisterScreen
import com.example.ui.theme.FunColTheme

class MainActivity : ComponentActivity() {
    private val viewModel: FunColViewModel by viewModels {
        FunColViewModel.Factory((application as FunColApplication).container)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        viewModel.validateTaskOnResume(taskId)
        setContent {
            val settings by viewModel.settings.collectAsStateWithLifecycle()

            LaunchedEffect(settings.privacyScreenEnabled) {
                if (settings.privacyScreenEnabled) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            }

            val lang = AppLanguage.entries.firstOrNull { it.code == settings.languageCode } ?: AppLanguage.ENGLISH
            val term = GiftTerm.entries.firstOrNull { it.code == settings.giftTermCode } ?: GiftTerm.GIFTS_RECEIVED

            FunColTheme(language = lang, giftTerm = term) {
                FunColAppRoot(viewModel = viewModel, taskId = taskId)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.validateTaskOnResume(taskId)
    }
}

@Composable
fun FunColAppRoot(
    viewModel: FunColViewModel,
    taskId: Int
) {
    val session by viewModel.session.collectAsStateWithLifecycle()
    val destination by viewModel.destination.collectAsStateWithLifecycle()
    val allEvents by viewModel.allEvents.collectAsStateWithLifecycle()
    val myMemberships by viewModel.myMemberships.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val printerProfiles by viewModel.printerProfiles.collectAsStateWithLifecycle()
    val reciprocalGifts by viewModel.reciprocalGifts.collectAsStateWithLifecycle()
    val activeEventState by viewModel.activeEventState.collectAsStateWithLifecycle()
    val workspaceTab by viewModel.workspaceTab.collectAsStateWithLifecycle()
    val moreSubScreen by viewModel.moreSubScreen.collectAsStateWithLifecycle()
    val hideAmounts by viewModel.hideAmounts.collectAsStateWithLifecycle()
    val snackbarMessage by viewModel.snackbarMessage.collectAsStateWithLifecycle()
    val restorePreview by viewModel.restorePreview.collectAsStateWithLifecycle()
    val cloudSyncStatus by viewModel.cloudSyncStatus.collectAsStateWithLifecycle()
    val pendingCloudOpsCount by viewModel.pendingCloudOpsCount.collectAsStateWithLifecycle()
    val isAuthBusy by viewModel.isAuthBusy.collectAsStateWithLifecycle()
    val pendingRecoveryCodes by viewModel.pendingRecoveryCodes.collectAsStateWithLifecycle()
    val cloudPricingBundle by viewModel.cloudPricingBundle.collectAsStateWithLifecycle()
    val isPricingLoading by viewModel.isPricingLoading.collectAsStateWithLifecycle()
    val cloudPricingError by viewModel.cloudPricingError.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(snackbarMessage) {
        snackbarMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeSnackbar()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
    ) { outerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(outerPadding)
        ) {
            // Strict authentication gate: never render protected screens without an active session
            val activeSession = session
            if (activeSession == null) {
                when (destination) {
                    is AppDestination.Register -> RegisterScreen(
                        isBusy = isAuthBusy,
                        onRegister = { phone, name, email, pass, confirm, profile, onErr ->
                            viewModel.registerCloudCustomer(phone, name, email, pass, confirm, profile, taskId, onErr)
                        },
                        onBack = { viewModel.navigateTo(AppDestination.Login) }
                    )
                    else -> LoginScreen(
                        isBusy = isAuthBusy,
                        onLogin = { identifier, pass, onErr ->
                            viewModel.loginCloudOrDemo(identifier, pass, taskId, onErr)
                        },
                        onRecoverPassword = { id, code, newPass, onResult ->
                            viewModel.resetCloudPassword(id, code, newPass, onResult)
                        },
                        onGoToRegister = { viewModel.navigateTo(AppDestination.Register) }
                    )
                }
            } else {
                when (val dest = destination) {
                    is AppDestination.Login, is AppDestination.Register, is AppDestination.Home -> HomeScreen(
                        session = activeSession,
                        events = allEvents,
                        memberships = myMemberships,
                        cloudSyncStatus = cloudSyncStatus,
                        pendingCloudOpsCount = pendingCloudOpsCount,
                        onManualCloudSync = viewModel::triggerManualCloudSync,
                        onSwitchDemoProfile = viewModel::switchDemoProfile,
                        onCreateEvent = viewModel::startCreateEventFlow,
                        onJoinById = { viewModel.navigateTo(AppDestination.JoinById) },
                        onOpenEvent = { evId -> viewModel.navigateTo(AppDestination.EventWorkspace(evId)) },
                        onOpenReciprocalHistory = { viewModel.navigateTo(AppDestination.ReciprocalHistory) },
                        onOpenLanguage = { viewModel.navigateTo(AppDestination.SettingsLanguage) },
                        onOpenBackup = { viewModel.navigateTo(AppDestination.BackupRestore) },
                        onSignOut = viewModel::signOut
                    )

                    is AppDestination.PaymentActivation -> PaymentActivationScreen(
                        profileType = dest.profileType,
                        isCloudAccount = activeSession.isCloudAccount,
                        pricingBundle = cloudPricingBundle,
                        isPricingLoading = isPricingLoading,
                        pricingError = cloudPricingError,
                        onRefreshPricing = { promo -> viewModel.loadCloudPricing(dest.profileType, promo) },
                        onActivateFreeOrPromo = { promo -> viewModel.activateCloudFreeOrPromo(dest.profileType, promo) },
                        onResumeCloudOrder = viewModel::resumeCloudActivation,
                        onCancel = { viewModel.navigateTo(AppDestination.Home) },
                        onConfirmOk = { viewModel.confirmDemoPaymentOk(dest.profileType) }
                    )

                    is AppDestination.CreateEventForm -> CreateEventScreen(
                        draft = dest.draft,
                        ownerDisplayName = activeSession.displayName,
                        onCancel = { viewModel.navigateTo(AppDestination.Home) },
                        onSubmit = viewModel::submitCreateEvent
                    )

                    is AppDestination.EventCreated -> EventCreatedScreen(
                        event = dest.event,
                        onOpenEvent = { viewModel.navigateTo(AppDestination.EventWorkspace(dest.event.eventId)) },
                        onShowInvitePair = {
                            viewModel.navigateTo(AppDestination.EventWorkspace(dest.event.eventId))
                            viewModel.openMoreSubScreen(MoreSubScreen.TEAM_SYNC)
                        },
                        onDoneHome = { viewModel.navigateTo(AppDestination.Home) }
                    )

                    is AppDestination.JoinById -> JoinByIdScreen(
                        wifiSyncEngine = viewModel.wifiSyncEngine,
                        onRequestJoin = viewModel::requestJoinOverWifi,
                        onJoinedOpen = { evId -> viewModel.navigateTo(AppDestination.EventWorkspace(evId)) },
                        onBack = { viewModel.navigateTo(AppDestination.Home) }
                    )

                    is AppDestination.EventWorkspace -> EventWorkspaceScreen(
                        vm = viewModel,
                        state = activeEventState,
                        allEvents = allEvents,
                        settings = settings,
                        printerProfiles = printerProfiles,
                        restorePreview = restorePreview,
                        activeTab = workspaceTab,
                        moreSubScreen = moreSubScreen,
                        hideAmounts = hideAmounts,
                        onBackToHome = { viewModel.navigateTo(AppDestination.Home) }
                    )

                    is AppDestination.ReciprocalHistory -> ReciprocalHistoryScreen(
                        records = reciprocalGifts,
                        onAddRecord = viewModel::saveReciprocalGift,
                        onBack = { viewModel.navigateTo(AppDestination.Home) }
                    )

                    is AppDestination.SettingsLanguage -> LanguageSettingsScreen(
                        settings = settings,
                        speechController = viewModel.speechController,
                        onChangeLanguage = viewModel::updateLanguage,
                        onChangeGiftTerm = viewModel::updateGiftTerm,
                        onBack = { viewModel.navigateTo(AppDestination.Home) }
                    )

                    is AppDestination.BackupRestore -> BackupRestoreScreen(
                        events = allEvents,
                        activeEventId = null,
                        settings = settings,
                        restorePreview = restorePreview,
                        onCreateBackup = viewModel::createBackupBytes,
                        onStageRestore = viewModel::stageRestorePreview,
                        onConfirmRestore = viewModel::confirmApplyRestore,
                        onClearPreview = viewModel::clearRestorePreview,
                        onBack = { viewModel.navigateTo(AppDestination.Home) }
                    )
                }
            }

            pendingRecoveryCodes?.let { codes ->
                RecoveryCodesDialog(
                    codes = codes,
                    onDismiss = viewModel::dismissRecoveryCodes
                )
            }
        }
    }
}
