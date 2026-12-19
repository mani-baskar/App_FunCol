package com.example

import android.app.Application
import com.example.cloud.CloudSessionStore
import com.example.cloud.CloudSyncEngine
import com.example.cloud.CloudSyncScheduler
import com.example.cloud.FunColApiService
import com.example.data.FunColRepository
import com.example.data.db.FunColDatabase
import com.example.identity.DeviceIdentityProvider
import com.example.identity.SessionManager
import com.example.platform.OnDeviceSpeechController
import com.example.print.BluetoothPrinterTransport
import com.example.recovery.EncryptedArchiveManager
import com.example.recovery.ReportExporter
import com.example.transfer.LocalWifiSyncEngine

class FunColContainer(val app: Application) {
    val database: FunColDatabase by lazy { FunColDatabase.getInstance(app) }
    val deviceIdentityProvider: DeviceIdentityProvider by lazy { DeviceIdentityProvider(app) }
    val sessionManager: SessionManager by lazy { SessionManager() }
    val cloudSessionStore: CloudSessionStore by lazy { CloudSessionStore(app) }
    val cloudApiService: FunColApiService by lazy {
        FunColApiService.create(BuildConfig.API_BASE_URL)
    }
    val repository: FunColRepository by lazy {
        FunColRepository(
            db = database,
            deviceIdentity = deviceIdentityProvider.identity,
            onCloudOperationQueued = {
                if (cloudSessionStore.load() != null) {
                    CloudSyncScheduler.enqueueImmediateSync(app)
                }
            }
        )
    }
    val cloudSyncEngine: CloudSyncEngine by lazy {
        CloudSyncEngine(
            api = cloudApiService,
            sessionStore = cloudSessionStore,
            repository = repository
        )
    }
    val wifiSyncEngine: LocalWifiSyncEngine by lazy {
        LocalWifiSyncEngine(app, repository)
    }
    val archiveManager: EncryptedArchiveManager by lazy {
        EncryptedArchiveManager(repository)
    }
    val reportExporter: ReportExporter by lazy {
        ReportExporter(app, repository)
    }
    val printerTransport: BluetoothPrinterTransport by lazy {
        BluetoothPrinterTransport(app, repository)
    }
    val speechController: OnDeviceSpeechController by lazy {
        OnDeviceSpeechController(app)
    }
}

class FunColApplication : Application() {
    lateinit var container: FunColContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = FunColContainer(this)
        CloudSyncScheduler.ensurePeriodicSync(this)
    }
}
