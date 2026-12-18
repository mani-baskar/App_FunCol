package com.example.transfer

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import com.example.data.FunColRepository
import com.example.data.db.EventEntity
import com.example.data.db.EventMembershipEntity
import com.example.data.db.InvitationEntity
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.IOException
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.ConnectException
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

data class DiscoveredOwnerPeer(
    val serviceName: String,
    val humanEventId: String,
    val hostAddress: String,
    val port: Int
) {
    val endpoint: String get() = "$hostAddress:$port"
}

data class PendingJoinRequest(
    val requestId: String,
    val inviteId: String,
    val humanEventId: String,
    val joinerDeviceId: String,
    val joinerDisplayName: String,
    val role: String,
    val stationCode: String,
    val verificationCode: String,
    val decision: CompletableDeferred<Boolean>
)

data class OwnerHostStatus(
    val isHosting: Boolean = false,
    val eventId: String? = null,
    val humanEventId: String? = null,
    val localIp: String = "",
    val alternateIps: List<String> = emptyList(),
    val port: Int = 0,
    val activeInvite: InvitationEntity? = null,
    val statusMessage: String = "Local Wi-Fi session inactive"
) {
    val endpoint: String get() = if (localIp.isNotBlank() && port > 0) "$localIp:$port" else ""
}

/**
 * Real local Wi-Fi pairing and operation sync engine using Android NsdManager (mDNS) + TCP sockets.
 * Designed for 2+ devices on the same home Wi-Fi or phone hotspot with zero hosted backend.
 */
class LocalWifiSyncEngine(
    private val context: Context,
    private val repository: FunColRepository
) {
    companion object {
        const val SERVICE_TYPE = "_funcol._tcp."
        private const val MAX_FAILED_ATTEMPTS = 8
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val nsdManager: NsdManager? =
        runCatching { context.getSystemService(Context.NSD_SERVICE) as? NsdManager }.getOrNull()
    private val wifiManager: WifiManager? =
        runCatching { context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager }.getOrNull()

    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null
    private var registrationListener: NsdManager.RegistrationListener? = null
    private var discoveryListener: NsdManager.DiscoveryListener? = null
    private var hostMulticastLock: WifiManager.MulticastLock? = null
    private var scanMulticastLock: WifiManager.MulticastLock? = null

    private val failedAttempts = AtomicInteger(0)
    private val pendingMap = ConcurrentHashMap<String, PendingJoinRequest>()

    private val _hostStatus = MutableStateFlow(OwnerHostStatus())
    val hostStatus: StateFlow<OwnerHostStatus> = _hostStatus.asStateFlow()

    private val _pendingRequests = MutableStateFlow<List<PendingJoinRequest>>(emptyList())
    val pendingRequests: StateFlow<List<PendingJoinRequest>> = _pendingRequests.asStateFlow()

    private val _discoveredPeers = MutableStateFlow<List<DiscoveredOwnerPeer>>(emptyList())
    val discoveredPeers: StateFlow<List<DiscoveredOwnerPeer>> = _discoveredPeers.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    fun getAllLocalIpv4Addresses(): List<String> {
        return runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            val candidates = mutableListOf<Pair<Int, String>>()
            for (ni in interfaces) {
                if (!ni.isUp || ni.isLoopback) continue
                val name = ni.name.lowercase()
                val priority = when {
                    name.startsWith("wlan") || name.startsWith("ap") || name.startsWith("swlan") -> 1
                    name.startsWith("eth") || name.startsWith("en") -> 2
                    name.startsWith("rmnet") || name.startsWith("ccmni") || name.startsWith("tun") -> 4
                    else -> 3
                }
                for (addr in ni.inetAddresses.toList()) {
                    if (addr is Inet4Address && !addr.isLoopbackAddress && !addr.isLinkLocalAddress) {
                        val host = addr.hostAddress ?: continue
                        candidates.add(priority to host)
                    }
                }
            }
            candidates
                .sortedBy { it.first }
                .map { it.second }
                .distinct()
        }.getOrDefault(emptyList())
    }

    fun getLocalWifiIpv4(): String {
        return getAllLocalIpv4Addresses().firstOrNull() ?: "127.0.0.1"
    }

    private fun acquireMulticastLock(tag: String): WifiManager.MulticastLock? {
        return runCatching {
            wifiManager?.createMulticastLock(tag)?.apply {
                setReferenceCounted(false)
                acquire()
            }
        }.getOrNull()
    }

    private fun releaseMulticastLock(lock: WifiManager.MulticastLock?) {
        runCatching {
            if (lock != null && lock.isHeld) lock.release()
        }
    }

    suspend fun startOwnerHost(
        eventId: String,
        humanEventId: String,
        invite: InvitationEntity?
    ): Result<OwnerHostStatus> = withContext(Dispatchers.IO) {
        runCatching {
            stopOwnerHost()
            val socket = ServerSocket().apply {
                reuseAddress = true
                bind(InetSocketAddress(0))
            }
            serverSocket = socket
            val port = socket.localPort
            val allIps = getAllLocalIpv4Addresses()
            val ip = allIps.firstOrNull() ?: "127.0.0.1"
            val alternates = allIps.drop(1)
            val updatedInvite = invite?.copy(endpoint = "$ip:$port")
            if (updatedInvite != null) {
                repository.db.membershipDao().upsertInvitation(updatedInvite)
            }

            val status = OwnerHostStatus(
                isHosting = true,
                eventId = eventId,
                humanEventId = humanEventId,
                localIp = ip,
                alternateIps = alternates,
                port = port,
                activeInvite = updatedInvite,
                statusMessage = "Hosting on Wi-Fi ($ip:$port)"
            )
            _hostStatus.value = status
            failedAttempts.set(0)

            hostMulticastLock = acquireMulticastLock("FunColHostMdns")
            registerNsdService(humanEventId, port)

            acceptJob = scope.launch {
                while (!socket.isClosed) {
                    val client = runCatching { socket.accept() }.getOrNull() ?: break
                    launch {
                        runCatching { handleClientSocket(client) }
                    }
                }
            }
            status
        }
    }

    fun updateActiveInvite(invite: InvitationEntity) {
        val cur = _hostStatus.value
        val updated = if (cur.endpoint.isNotBlank()) invite.copy(endpoint = cur.endpoint) else invite
        _hostStatus.value = cur.copy(activeInvite = updated)
        scope.launch {
            repository.db.membershipDao().upsertInvitation(updated)
        }
    }

    fun stopOwnerHost() {
        acceptJob?.cancel()
        acceptJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        registrationListener?.let { listener ->
            runCatching { nsdManager?.unregisterService(listener) }
        }
        registrationListener = null
        releaseMulticastLock(hostMulticastLock)
        hostMulticastLock = null
        pendingMap.values.forEach { it.decision.complete(false) }
        pendingMap.clear()
        _pendingRequests.value = emptyList()
        _hostStatus.value = OwnerHostStatus()
    }

    fun decideJoinRequest(requestId: String, approve: Boolean) {
        val req = pendingMap.remove(requestId)
        _pendingRequests.value = pendingMap.values.toList()
        req?.decision?.complete(approve)
    }

    private fun registerNsdService(humanEventId: String, port: Int) {
        val manager = nsdManager ?: return
        val info = NsdServiceInfo().apply {
            serviceName = "FunCol-$humanEventId"
            serviceType = SERVICE_TYPE
            this.port = port
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(serviceInfo: NsdServiceInfo) {}
            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
            override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) {}
            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
        }
        registrationListener = listener
        runCatching {
            manager.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
        }
    }

    private suspend fun handleClientSocket(client: Socket) {
        client.use { sock ->
            sock.tcpNoDelay = true
            sock.soTimeout = 45_000
            val reader = BufferedReader(InputStreamReader(sock.getInputStream(), Charsets.UTF_8))
            val writer = BufferedWriter(OutputStreamWriter(sock.getOutputStream(), Charsets.UTF_8))
            val line = reader.readLine() ?: return
            val response = processIncomingFrame(line)
            writer.write(response.toString())
            writer.newLine()
            writer.flush()
        }
    }

    private suspend fun processIncomingFrame(rawJson: String): JSONObject {
        val req = runCatching { JSONObject(rawJson) }.getOrNull()
            ?: return JSONObject().put("status", "ERROR").put("error", "Malformed request")

        return when (req.optString("type")) {
            "JOIN_REQUEST" -> handleJoinRequest(req)
            "SYNC_OPS" -> handleSyncOps(req)
            "PING" -> JSONObject()
                .put("status", "OK")
                .put("humanEventId", _hostStatus.value.humanEventId ?: "")
                .put("endpoint", _hostStatus.value.endpoint)
            else -> JSONObject().put("status", "ERROR").put("error", "Unknown command")
        }
    }

    private suspend fun handleJoinRequest(req: JSONObject): JSONObject {
        if (failedAttempts.get() >= MAX_FAILED_ATTEMPTS) {
            return JSONObject().put("status", "REJECTED").put("error", "Too many failed pairing attempts. Restart pairing on owner phone.")
        }
        val currentHost = _hostStatus.value
        val invite = currentHost.activeInvite
        if (!currentHost.isHosting || invite == null) {
            return JSONObject().put("status", "REJECTED").put("error", "Owner is not currently accepting new invitations.")
        }
        val reqHumanId = req.optString("humanEventId").trim().uppercase()
        val reqSecret = req.optString("secretToken").trim()
        val reqVerifyCode = req.optString("verificationCode").trim()
        val joinerDeviceId = req.optString("joinerDeviceId").trim()
        val joinerName = req.optString("joinerDisplayName").trim().ifBlank { "Helper" }

        if (reqHumanId != invite.humanEventId.uppercase()) {
            failedAttempts.incrementAndGet()
            return JSONObject().put("status", "REJECTED").put("error", "Event ID does not match active owner session.")
        }
        val latestInvite = repository.db.membershipDao().getInvitation(invite.inviteId)
        if (latestInvite == null || latestInvite.isUsed) {
            failedAttempts.incrementAndGet()
            return JSONObject().put("status", "REJECTED").put("error", "Invitation already used (replay rejected). Generate a fresh invite.")
        }
        if (System.currentTimeMillis() > latestInvite.expiresAt) {
            return JSONObject().put("status", "REJECTED").put("error", "Invitation expired. Generate a fresh invite.")
        }
        val validToken = reqSecret.isNotBlank() && reqSecret == latestInvite.secretToken
        val validCode = reqVerifyCode.isNotBlank() && reqVerifyCode == latestInvite.verificationCode
        if (!validToken && !validCode) {
            failedAttempts.incrementAndGet()
            return JSONObject().put("status", "REJECTED").put("error", "Verification code or invitation secret did not match.")
        }

        // Wait for explicit Owner approval on the Owner's screen (spec §4.2)
        val reqId = java.util.UUID.randomUUID().toString()
        val deferred = CompletableDeferred<Boolean>()
        val pending = PendingJoinRequest(
            requestId = reqId,
            inviteId = latestInvite.inviteId,
            humanEventId = latestInvite.humanEventId,
            joinerDeviceId = joinerDeviceId,
            joinerDisplayName = joinerName,
            role = latestInvite.role,
            stationCode = latestInvite.stationCode,
            verificationCode = latestInvite.verificationCode,
            decision = deferred
        )
        pendingMap[reqId] = pending
        _pendingRequests.value = pendingMap.values.toList()

        val approved = withTimeoutOrNull(40_000L) { deferred.await() } ?: false
        pendingMap.remove(reqId)
        _pendingRequests.value = pendingMap.values.toList()

        if (!approved) {
            return JSONObject().put("status", "REJECTED").put("error", "Owner declined or timed out approval.")
        }

        val memberResult = repository.approveJoinRequest(
            inviteId = latestInvite.inviteId,
            joinerDeviceId = joinerDeviceId,
            joinerDisplayName = joinerName,
            ownerActorName = "Owner"
        )
        val membership = memberResult.getOrElse {
            return JSONObject().put("status", "REJECTED").put("error", it.message ?: "Approval failed")
        }
        val event = repository.db.eventDao().getEvent(latestInvite.eventId)
            ?: return JSONObject().put("status", "REJECTED").put("error", "Event missing")

        return JSONObject().apply {
            put("status", "APPROVED")
            put("ownerEndpoint", currentHost.endpoint)
            put("event", JSONObject().apply {
                put("eventId", event.eventId)
                put("humanId", event.humanId)
                put("name", event.name)
                put("eventType", event.eventType)
                put("eventDate", event.eventDate)
                put("venue", event.venue)
                put("hostNames", event.hostNames)
                put("sidesCsv", event.sidesCsv)
                put("sessionsCsv", event.sessionsCsv)
                put("defaultPaymentMode", event.defaultPaymentMode)
                put("receiptLanguage", event.receiptLanguage)
                put("ownerDeviceId", event.ownerDeviceId)
                put("ownerKeyFingerprint", event.ownerKeyFingerprint)
                put("createdByProfile", event.createdByProfile)
            })
            put("membership", JSONObject().apply {
                put("membershipId", membership.membershipId)
                put("eventId", membership.eventId)
                put("deviceId", membership.deviceId)
                put("displayName", membership.displayName)
                put("role", membership.role)
                put("stationCode", membership.stationCode)
                put("membershipVersion", membership.membershipVersion)
                put("roleGrantSignature", membership.roleGrantSignature)
            })
        }
    }

    private suspend fun handleSyncOps(req: JSONObject): JSONObject {
        val eventId = req.optString("eventId")
        val sourceDeviceId = req.optString("sourceDeviceId")
        val ops = req.optJSONArray("operations") ?: JSONArray()
        val result = repository.ingestIncomingOperations(eventId, sourceDeviceId, ops)
        return result.fold(
            onSuccess = { (acked, quarantined) ->
                JSONObject().apply {
                    put("status", "OK")
                    put("ackedOpUuids", JSONArray(acked))
                    put("quarantinedOpUuids", JSONArray(quarantined))
                }
            },
            onFailure = { err ->
                JSONObject().put("status", "ERROR").put("error", err.message ?: "Sync rejected")
            }
        )
    }

    // --- Joiner Discovery & Client Methods ---

    fun startScanningLocalWifi() {
        stopScanningLocalWifi()
        val manager = nsdManager ?: return
        _isScanning.value = true
        scanMulticastLock = acquireMulticastLock("FunColScanMdns")
        val found = ConcurrentHashMap<String, DiscoveredOwnerPeer>()

        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String) {}
            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                if (!serviceInfo.serviceName.startsWith("FunCol-")) return
                @Suppress("DEPRECATION")
                manager.resolveService(serviceInfo, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {}
                    override fun onServiceResolved(info: NsdServiceInfo) {
                        @Suppress("DEPRECATION")
                        val host = info.host?.hostAddress ?: return
                        val humanId = info.serviceName.removePrefix("FunCol-")
                        found[info.serviceName] = DiscoveredOwnerPeer(
                            serviceName = info.serviceName,
                            humanEventId = humanId,
                            hostAddress = host,
                            port = info.port
                        )
                        _discoveredPeers.value = found.values.toList()
                    }
                })
            }

            override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                found.remove(serviceInfo.serviceName)
                _discoveredPeers.value = found.values.toList()
            }

            override fun onDiscoveryStopped(serviceType: String) {
                _isScanning.value = false
            }

            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                _isScanning.value = false
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
                _isScanning.value = false
            }
        }
        discoveryListener = listener
        runCatching {
            manager.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
        }.onFailure {
            _isScanning.value = false
        }
    }

    fun stopScanningLocalWifi() {
        discoveryListener?.let { listener ->
            runCatching { nsdManager?.stopServiceDiscovery(listener) }
        }
        discoveryListener = null
        releaseMulticastLock(scanMulticastLock)
        scanMulticastLock = null
        _isScanning.value = false
    }

    /**
     * Joiner connects over Home Wi-Fi TCP to the Owner phone, requests approval, and persists
     * the scoped Event + RoleGrant only after Owner explicitly approves.
     */
    suspend fun requestJoinOverWifi(
        host: String,
        port: Int,
        humanEventId: String,
        verificationCode: String,
        secretToken: String,
        joinerDisplayName: String
    ): Result<EventEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = JSONObject().apply {
                put("type", "JOIN_REQUEST")
                put("humanEventId", humanEventId.trim().uppercase())
                put("verificationCode", verificationCode.trim())
                put("secretToken", secretToken.trim())
                put("joinerDeviceId", repository.deviceIdentity.deviceId)
                put("joinerDisplayName", joinerDisplayName.ifBlank { "Counter Staff" })
            }
            val reply = sendFrame(host, port, payload, timeoutMs = 45_000)
            if (reply.optString("status") != "APPROVED") {
                throw IllegalStateException(reply.optString("error", "Join request rejected by owner."))
            }
            val evObj = reply.getJSONObject("event")
            val memObj = reply.getJSONObject("membership")
            val now = System.currentTimeMillis()
            val event = EventEntity(
                eventId = evObj.getString("eventId"),
                humanId = evObj.getString("humanId"),
                name = evObj.getString("name"),
                eventType = evObj.optString("eventType", "Wedding"),
                eventDate = evObj.optString("eventDate", ""),
                venue = evObj.optString("venue", ""),
                hostNames = evObj.optString("hostNames", ""),
                sidesCsv = evObj.optString("sidesCsv", "Bride,Groom"),
                sessionsCsv = evObj.optString("sessionsCsv", "Morning,Reception"),
                defaultPaymentMode = evObj.optString("defaultPaymentMode", "CASH"),
                receiptLanguage = evObj.optString("receiptLanguage", "en"),
                isSample = false,
                ownerDeviceId = evObj.getString("ownerDeviceId"),
                ownerKeyFingerprint = evObj.optString("ownerKeyFingerprint", ""),
                createdByProfile = evObj.optString("createdByProfile", "FAMILY"),
                createdAt = now,
                lastTransferAt = now
            )
            val membership = EventMembershipEntity(
                membershipId = memObj.getString("membershipId"),
                eventId = memObj.getString("eventId"),
                deviceId = memObj.getString("deviceId"),
                displayName = memObj.getString("displayName"),
                role = memObj.getString("role"),
                stationCode = memObj.optString("stationCode", ""),
                nextSequence = 1,
                membershipVersion = memObj.optInt("membershipVersion", 1),
                isRevoked = false,
                roleGrantSignature = memObj.optString("roleGrantSignature", ""),
                lastAckAt = now,
                ownerHostHint = "$host:$port",
                createdAt = now
            )
            repository.persistJoinedEventGrant(event, membership)
            event
        }
    }

    /**
     * Pushes all PENDING outbound operations from a Counter device to the Owner over local Wi-Fi.
     */
    suspend fun pushPendingOperationsToOwner(
        eventId: String,
        overrideEndpoint: String? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val membership = repository.db.membershipDao().getMembership(eventId, repository.deviceIdentity.deviceId)
                ?: throw IllegalStateException("No membership found for this event.")
            val endpoint = overrideEndpoint?.trim()?.takeIf { it.contains(":") }
                ?: membership.ownerHostHint.takeIf { it.contains(":") }
                ?: throw IllegalStateException("Owner Wi-Fi address not known. Ask Owner to open Team → Pair device.")

            val parts = endpoint.split(":")
            val host = parts[0]
            val port = parts.getOrNull(1)?.toIntOrNull()
                ?: throw IllegalStateException("Invalid owner port in $endpoint")

            val pendingOps = repository.db.printAndSyncDao().getSyncOperationsByStatus(eventId, "PENDING")
            if (pendingOps.isEmpty()) {
                return@runCatching "All entries are already acknowledged by Owner."
            }
            val arr = JSONArray()
            pendingOps.forEach { op ->
                arr.put(JSONObject().apply {
                    put("operationUuid", op.operationUuid)
                    put("membershipVersion", op.membershipVersion)
                    put("stationCode", op.stationCode)
                    put("stationSequence", op.stationSequence)
                    put("recordId", op.recordId)
                    put("opType", op.opType)
                    put("payloadJson", op.payloadJson)
                    put("payloadHash", op.payloadHash)
                })
            }
            val req = JSONObject().apply {
                put("type", "SYNC_OPS")
                put("eventId", eventId)
                put("sourceDeviceId", repository.deviceIdentity.deviceId)
                put("operations", arr)
            }
            val reply = sendFrame(host, port, req, timeoutMs = 15_000)
            if (reply.optString("status") != "OK") {
                throw IllegalStateException(reply.optString("error", "Sync failed"))
            }
            val acked = mutableListOf<String>()
            val ackArr = reply.optJSONArray("ackedOpUuids") ?: JSONArray()
            for (i in 0 until ackArr.length()) acked.add(ackArr.getString(i))

            val quarantined = mutableListOf<String>()
            val qArr = reply.optJSONArray("quarantinedOpUuids") ?: JSONArray()
            for (i in 0 until qArr.length()) quarantined.add(qArr.getString(i))

            repository.markOutboundOperationsAcknowledged(eventId, acked, quarantined)
            if (overrideEndpoint != null && overrideEndpoint != membership.ownerHostHint) {
                repository.db.membershipDao().updateMembership(membership.copy(ownerHostHint = endpoint))
            }
            if (quarantined.isNotEmpty()) {
                "Synced ${acked.size} entries · ${quarantined.size} quarantined for owner review."
            } else {
                "Synced and acknowledged ${acked.size} entries with Owner."
            }
        }
    }

    private fun sendFrame(host: String, port: Int, payload: JSONObject, timeoutMs: Int): JSONObject {
        try {
            Socket().use { sock ->
                sock.tcpNoDelay = true
                sock.connect(InetSocketAddress(host, port), 5_000)
                sock.soTimeout = timeoutMs
                val writer = BufferedWriter(OutputStreamWriter(sock.getOutputStream(), Charsets.UTF_8))
                val reader = BufferedReader(InputStreamReader(sock.getInputStream(), Charsets.UTF_8))
                writer.write(payload.toString())
                writer.newLine()
                writer.flush()
                val line = reader.readLine()
                    ?: throw IllegalStateException("Owner closed connection before replying.")
                return JSONObject(line)
            }
        } catch (e: UnknownHostException) {
            throw IllegalStateException("Invalid Owner Wi-Fi address: $host")
        } catch (e: ConnectException) {
            throw IllegalStateException(
                "Could not connect to Owner at $host:$port. Confirm both phones are on the same Wi-Fi and Owner tapped Generate Wi-Fi Invite."
            )
        } catch (e: SocketTimeoutException) {
            throw IllegalStateException(
                "Connection timed out waiting for Owner at $host:$port. Check Wi-Fi network isolation or ask Owner to tap Approve."
            )
        } catch (e: IOException) {
            throw IllegalStateException("Wi-Fi transfer error ($host:$port): ${e.message ?: "network unreachable"}")
        }
    }

    fun buildShareableInviteString(invite: InvitationEntity): String {
        return "FUNCOL|${invite.humanEventId}|${invite.endpoint}|${invite.verificationCode}|${invite.secretToken}|${invite.role}|${invite.stationCode}"
    }

    data class ParsedInviteString(
        val humanEventId: String,
        val host: String,
        val port: Int,
        val verificationCode: String,
        val secretToken: String
    )

    fun parseShareableInviteString(raw: String): ParsedInviteString? {
        val parts = raw.trim().split("|")
        if (parts.size < 5 || parts[0] != "FUNCOL") return null
        val ep = parts[2].split(":")
        val host = ep.getOrNull(0)?.trim() ?: return null
        val port = ep.getOrNull(1)?.toIntOrNull() ?: return null
        return ParsedInviteString(
            humanEventId = parts[1].trim(),
            host = host,
            port = port,
            verificationCode = parts[3].trim(),
            secretToken = parts[4].trim()
        )
    }
}
