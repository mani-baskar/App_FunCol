package com.example.cloud

import android.os.Build
import com.example.data.FunColRepository
import com.example.data.db.EventEntity
import com.example.data.db.EventMembershipEntity
import com.example.data.db.SyncOperationEntity
import com.example.identity.EventRole
import com.example.identity.UserProfileType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import retrofit2.Response
import java.io.IOException
import java.util.UUID

data class CloudSyncStatus(
    val isSyncing: Boolean = false,
    val lastSyncedAtMillis: Long = 0L,
    val pendingCount: Int = 0,
    val lastSummary: String = "Offline-first ready",
    val lastError: String? = null
)

data class RegistrationOutcome(
    val credentials: CloudAccountCredentials,
    val recoveryCodes: List<String>
)

data class CloudPricingBundle(
    val quote: PricingQuoteDto,
    val resumableActivations: List<EventOrderDto>
)

sealed class CloudSyncRunResult {
    data class Success(val pushed: Int, val pulled: Int) : CloudSyncRunResult()
    data class RetryableError(val message: String) : CloudSyncRunResult()
    data object SkippedDemoOrSignedOut : CloudSyncRunResult()
}

/**
 * Commercial cloud integration engine connecting FunCol Room ledger with Python Flask API v1.
 *
 * Core guarantees:
 * 1. Demo accounts (`admin / admin`) NEVER make network calls or mutate cloud state.
 * 2. Existing activated events work 100% offline even when the server is unreachable.
 * 3. Every pushed operation carries its stable `operationUuid` (`op_id`), preventing duplicates.
 * 4. Automatic JWT refresh with token rotation on HTTP 401.
 */
class CloudSyncEngine(
    private val api: FunColApiService,
    private val sessionStore: CloudSessionStore,
    private val repository: FunColRepository
) {
    private val moshi = FunColApiService.buildMoshi()
    private val errorAdapter = moshi.adapter(ApiErrorEnvelopeDto::class.java)

    private val _syncStatus = MutableStateFlow(
        CloudSyncStatus(lastSyncedAtMillis = sessionStore.load()?.lastSyncAtMillis ?: 0L)
    )
    val syncStatus: StateFlow<CloudSyncStatus> = _syncStatus.asStateFlow()

    private val deviceId: String
        get() = repository.deviceIdentity.deviceId

    private val deviceModelName: String
        get() = "${Build.MANUFACTURER ?: "Android"} ${Build.MODEL ?: "Device"}".trim().take(120)

    fun savedCredentials(): CloudAccountCredentials? = sessionStore.load()

    suspend fun registerCustomer(
        phone: String,
        displayName: String,
        password: String,
        profile: UserProfileType,
        email: String? = null
    ): Result<RegistrationOutcome> {
        return try {
            val res = api.register(
                RegisterRequestDto(
                    phone = phone.trim(),
                    displayName = displayName.trim(),
                    password = password,
                    profile = CloudProfileMapper.toApi(profile),
                    email = email?.trim()?.ifBlank { null },
                    deviceId = deviceId,
                    deviceName = deviceModelName
                )
            )
            if (!res.isSuccessful) {
                return Result.failure(IllegalStateException(extractErrorMessage(res, "Registration failed.")))
            }
            val body = res.body() ?: return Result.failure(IllegalStateException("Empty server response."))
            val creds = body.toCredentials()
            sessionStore.save(creds)
            Result.success(RegistrationOutcome(creds, body.recoveryCodes.orEmpty()))
        } catch (e: IOException) {
            Result.failure(IllegalStateException("Cannot reach FunCol server. Check internet connection to register."))
        } catch (e: Exception) {
            Result.failure(IllegalStateException(e.message ?: "Registration failed."))
        }
    }

    suspend fun loginCustomer(identifier: String, password: String): Result<CloudAccountCredentials> {
        return try {
            val res = api.login(
                LoginRequestDto(
                    identifier = identifier.trim(),
                    password = password,
                    deviceId = deviceId,
                    deviceName = deviceModelName
                )
            )
            if (!res.isSuccessful) {
                return Result.failure(IllegalStateException(extractErrorMessage(res, "Invalid mobile number or password.")))
            }
            val body = res.body() ?: return Result.failure(IllegalStateException("Empty server response."))
            val creds = body.toCredentials()
            sessionStore.save(creds)
            Result.success(creds)
        } catch (e: IOException) {
            // Offline continuity: if this customer already has a saved session on this device, guide them clearly
            val cached = sessionStore.load()
            if (cached != null) {
                Result.failure(
                    IllegalStateException("Server unreachable. Your saved offline events remain accessible on this device.")
                )
            } else {
                Result.failure(IllegalStateException("Cannot reach FunCol server. Check your internet connection."))
            }
        } catch (e: Exception) {
            Result.failure(IllegalStateException(e.message ?: "Login failed."))
        }
    }

    suspend fun resetPasswordWithRecovery(
        identifier: String,
        recoveryCode: String,
        newPassword: String
    ): Result<String> {
        return try {
            val res = api.resetPasswordWithRecovery(
                RecoveryResetRequestDto(
                    identifier = identifier.trim(),
                    recoveryCode = recoveryCode.trim(),
                    newPassword = newPassword
                )
            )
            if (!res.isSuccessful) {
                return Result.failure(IllegalStateException(extractErrorMessage(res, "Account recovery failed.")))
            }
            sessionStore.clear()
            val left = res.body()?.remainingRecoveryCodes ?: 0
            Result.success("Password updated cleanly. Sign in with your new password ($left recovery codes remaining).")
        } catch (e: IOException) {
            Result.failure(IllegalStateException("Internet connection is required to reset password."))
        } catch (e: Exception) {
            Result.failure(IllegalStateException(e.message ?: "Recovery failed."))
        }
    }

    suspend fun signOutCloud() {
        val creds = sessionStore.load()
        if (creds != null) {
            runCatching {
                api.logout("Bearer ${creds.accessToken}", deviceId)
            }
        }
        sessionStore.clear()
    }

    suspend fun fetchPricingAndResumable(
        profile: UserProfileType,
        promoCode: String? = null
    ): Result<CloudPricingBundle> {
        val apiProfile = CloudProfileMapper.toApi(profile)
        return withAutoRefresh { bearer ->
            val pricingRes = api.getPricing(bearer, deviceId, apiProfile, promoCode?.trim()?.ifBlank { null })
            if (!pricingRes.isSuccessful) {
                return@withAutoRefresh Result.failure(
                    IllegalStateException(extractErrorMessage(pricingRes, "Could not load pricing."))
                )
            }
            val quote = pricingRes.body()?.pricing
                ?: return@withAutoRefresh Result.failure(IllegalStateException("Empty pricing response."))
            val resumableRes = api.listResumableActivations(bearer, deviceId)
            val resumable = if (resumableRes.isSuccessful) {
                resumableRes.body()?.activations.orEmpty()
            } else {
                emptyList()
            }
            Result.success(CloudPricingBundle(quote = quote, resumableActivations = resumable))
        }
    }

    suspend fun createCloudOrder(
        profile: UserProfileType,
        requestId: String = "req_${UUID.randomUUID().toString().replace("-", "").take(16)}",
        promoCode: String? = null,
        paymentMode: String = "LIVE"
    ): Result<EventOrderDto> {
        return withAutoRefresh { bearer ->
            val res = api.createOrder(
                bearer = bearer,
                deviceId = deviceId,
                body = CreateOrderRequestDto(
                    profile = CloudProfileMapper.toApi(profile),
                    requestId = requestId,
                    promoCode = promoCode?.trim()?.ifBlank { null },
                    paymentMode = paymentMode
                )
            )
            if (!res.isSuccessful) {
                return@withAutoRefresh Result.failure(
                    IllegalStateException(extractErrorMessage(res, "Order could not be created."))
                )
            }
            val order = res.body()?.order
                ?: return@withAutoRefresh Result.failure(IllegalStateException("Empty order response."))
            Result.success(order)
        }
    }

    suspend fun activateEventOnCloud(
        orderId: String,
        localEventId: String,
        title: String,
        eventDate: String,
        venue: String,
        budgetPaise: Long
    ): Result<CloudEventDto> {
        return withAutoRefresh { bearer ->
            val res = api.createEvent(
                bearer = bearer,
                deviceId = deviceId,
                body = CreateCloudEventRequestDto(
                    orderId = orderId,
                    eventId = localEventId,
                    title = title,
                    eventDate = eventDate,
                    venue = venue.ifBlank { null },
                    budgetPaise = budgetPaise.coerceAtLeast(0L),
                    deviceId = deviceId
                )
            )
            if (!res.isSuccessful) {
                return@withAutoRefresh Result.failure(
                    IllegalStateException(extractErrorMessage(res, "Could not activate event on cloud."))
                )
            }
            val ev = res.body()?.event
                ?: return@withAutoRefresh Result.failure(IllegalStateException("Empty event response."))
            Result.success(ev)
        }
    }

    /**
     * Pulls metadata of all cloud events belonging to this customer and ensures they exist locally
     * so the customer can open and work on them offline even if the server later goes down.
     */
    suspend fun pullCustomerEventCatalog(): Result<Int> {
        val creds = sessionStore.load() ?: return Result.success(0)
        return withAutoRefresh { bearer ->
            val res = api.listEvents(bearer, deviceId)
            if (!res.isSuccessful) {
                return@withAutoRefresh Result.failure(
                    IllegalStateException(extractErrorMessage(res, "Could not fetch cloud events."))
                )
            }
            val remoteEvents = res.body()?.events.orEmpty()
            var imported = 0
            for (remote in remoteEvents) {
                val existing = repository.db.eventDao().getEvent(remote.eventId)
                if (existing == null) {
                    val now = System.currentTimeMillis()
                    val profile = CloudProfileMapper.fromApi(remote.profile)
                    repository.db.eventDao().upsertEvent(
                        EventEntity(
                            eventId = remote.eventId,
                            humanId = remote.publicCode,
                            name = remote.title,
                            eventType = if (profile == UserProfileType.MANAGER) "Managed Event" else "Wedding",
                            eventDate = remote.eventDate,
                            venue = remote.venue.orEmpty(),
                            budgetPaise = remote.budgetPaise ?: 0L,
                            isSample = false,
                            isClosed = remote.state == "CLOSED",
                            intakeFrozen = remote.state == "FROZEN",
                            reportVersion = remote.reportVersion,
                            ownerDeviceId = deviceId,
                            ownerKeyFingerprint = repository.deviceIdentity.keyFingerprint,
                            createdByProfile = profile.name,
                            createdAt = now,
                            cloudEventId = remote.eventId,
                            cloudOrderId = remote.orderId,
                            cloudSyncCursor = 0L,
                            isCloudBacked = true
                        )
                    )
                    val role = when (remote.roleCode?.uppercase()) {
                        "INVITED_MANAGER" -> EventRole.INVITED_MANAGER.name
                        "COUNTER_JOINER" -> EventRole.COUNTER_JOINER.name
                        "VIEWER" -> EventRole.VIEWER.name
                        else -> EventRole.OWNER.name
                    }
                    repository.db.membershipDao().upsertMembership(
                        EventMembershipEntity(
                            membershipId = "mem_${remote.eventId}_${deviceId}",
                            eventId = remote.eventId,
                            deviceId = deviceId,
                            displayName = creds.displayName,
                            role = role,
                            stationCode = remote.station ?: "A",
                            nextSequence = 1,
                            createdAt = now
                        )
                    )
                    imported++
                }
            }
            Result.success(imported)
        }
    }

    /**
     * Pushes all pending local operations for cloud-backed events and pulls remote updates.
     * Safe to invoke from WorkManager after app restart or device reboot.
     */
    suspend fun syncAllPendingCloudEvents(): CloudSyncRunResult {
        if (sessionStore.load() == null) {
            return CloudSyncRunResult.SkippedDemoOrSignedOut
        }
        _syncStatus.value = _syncStatus.value.copy(isSyncing = true, lastError = null)
        return try {
            val cloudEvents = repository.db.eventDao().getCloudBackedEventsOnce()
            var totalPushed = 0
            var totalPulled = 0

            for (ev in cloudEvents) {
                val remoteId = ev.cloudEventId ?: ev.eventId
                val pendingOps = repository.db.printAndSyncDao().getPendingCloudOperations(ev.eventId, 100)
                if (pendingOps.isNotEmpty()) {
                    val pushItems = pendingOps.mapNotNull { toPushOpDto(it) }
                    if (pushItems.isNotEmpty()) {
                        val pushResult = withAutoRefresh { bearer ->
                            val res = api.pushSync(
                                bearer = bearer,
                                deviceId = deviceId,
                                eventId = remoteId,
                                body = SyncPushRequestDto(deviceId = deviceId, operations = pushItems)
                            )
                            if (res.isSuccessful || res.code() == 409) {
                                val parsed = res.body()
                                if (parsed != null) Result.success(parsed)
                                else Result.failure(IllegalStateException("Malformed sync push response."))
                            } else {
                                Result.failure(
                                    IllegalStateException(extractErrorMessage(res, "Sync push failed (HTTP ${res.code()})."))
                                )
                            }
                        }

                        pushResult.onSuccess { response ->
                            val resultsById = response.results.associateBy { it.opId }
                            for (localOp in pendingOps) {
                                val r = resultsById[localOp.operationUuid] ?: continue
                                val newCloudStatus = when (r.status.uppercase()) {
                                    "APPLIED", "DUPLICATE" -> "SYNCED"
                                    "QUARANTINED" -> "QUARANTINED"
                                    "CONFLICT" -> "CONFLICT"
                                    else -> localOp.cloudStatus
                                }
                                repository.db.printAndSyncDao().updateSyncOperation(
                                    localOp.copy(
                                        cloudStatus = newCloudStatus,
                                        cloudSeq = if (r.seq > 0L) r.seq else localOp.cloudSeq
                                    )
                                )
                                if (newCloudStatus == "SYNCED") totalPushed++
                            }
                        }.onFailure { err ->
                            // Server outage / transient failure: keep pending ops intact for next WorkManager retry!
                            for (localOp in pendingOps) {
                                repository.db.printAndSyncDao().updateSyncOperation(
                                    localOp.copy(retryCount = localOp.retryCount + 1)
                                )
                            }
                            throw err
                        }
                    }
                }

                // Pull remote cursor updates cleanly
                val pullResult = withAutoRefresh { bearer ->
                    val res = api.pullSync(bearer, deviceId, remoteId, ev.cloudSyncCursor, 200)
                    if (!res.isSuccessful) {
                        return@withAutoRefresh Result.failure(
                            IllegalStateException(extractErrorMessage(res, "Sync pull failed."))
                        )
                    }
                    Result.success(res.body() ?: SyncPullResponseDto(eventId = remoteId))
                }
                pullResult.onSuccess { pulled ->
                    if (pulled.nextCursor > ev.cloudSyncCursor) {
                        repository.db.eventDao().updateEvent(
                            ev.copy(
                                cloudSyncCursor = pulled.nextCursor,
                                reportVersion = maxOf(ev.reportVersion, pulled.reportVersion),
                                isClosed = pulled.eventState == "CLOSED",
                                intakeFrozen = pulled.eventState == "FROZEN",
                                lastTransferAt = System.currentTimeMillis()
                            )
                        )
                    }
                    totalPulled += pulled.operations.size
                }
            }

            val now = System.currentTimeMillis()
            sessionStore.markLastSync(now)
            val remainingPending = cloudEvents.sumOf {
                repository.db.printAndSyncDao().countPendingCloudOperations(it.eventId)
            }
            _syncStatus.value = CloudSyncStatus(
                isSyncing = false,
                lastSyncedAtMillis = now,
                pendingCount = remainingPending,
                lastSummary = if (totalPushed == 0 && totalPulled == 0) {
                    "Cloud up to date"
                } else {
                    "Synced $totalPushed sent · $totalPulled received"
                },
                lastError = null
            )
            CloudSyncRunResult.Success(pushed = totalPushed, pulled = totalPulled)
        } catch (e: Exception) {
            val msg = e.message ?: "Server unreachable; working offline."
            _syncStatus.value = _syncStatus.value.copy(
                isSyncing = false,
                lastSummary = "Offline · pending changes queued",
                lastError = msg
            )
            CloudSyncRunResult.RetryableError(msg)
        }
    }

    private suspend fun <T> withAutoRefresh(block: suspend (bearer: String) -> Result<T>): Result<T> {
        val creds = sessionStore.load()
            ?: return Result.failure(IllegalStateException("Not signed in to a cloud account."))
        return try {
            val first = block("Bearer ${creds.accessToken}")
            if (first.isSuccess) return first
            val msg = first.exceptionOrNull()?.message.orEmpty()
            if (msg.contains("expired", ignoreCase = true) || msg.contains("401")) {
                val refreshRes = api.refresh(RefreshRequestDto(creds.refreshToken))
                if (refreshRes.isSuccessful && refreshRes.body() != null) {
                    val refreshed = refreshRes.body()!!.tokens
                    sessionStore.updateTokens(refreshed.accessToken, refreshed.refreshToken)
                    return block("Bearer ${refreshed.accessToken}")
                }
            }
            first
        } catch (e: IOException) {
            Result.failure(IllegalStateException("FunCol server unreachable; offline ledger remains active."))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun toPushOpDto(op: SyncOperationEntity): SyncPushOpDto? {
        return try {
            val json = JSONObject(op.payloadJson)
            when (op.opType) {
                "GIFT_CREATE", "GIFT_CORRECT", "GIFT_REPLACE" -> {
                    val linesArr = json.optJSONArray("lines") ?: JSONArray()
                    val apiLines = mutableListOf<Map<String, Any?>>()
                    for (i in 0 until linesArr.length()) {
                        val l = linesArr.getJSONObject(i)
                        apiLines += mapOf(
                            "line_no" to (i + 1),
                            "kind" to l.optString("lineType", "CASH"),
                            "payment_status" to l.optString("paymentStatus", "CONFIRMED"),
                            "amount_paise" to l.optLong("amountPaise", 0L),
                            "weight_mg" to l.optLong("weightMg", 0L),
                            "quantity" to l.optInt("quantity", 1),
                            "description" to l.optString("itemDescription", "").ifBlank { null },
                            "estimate_paise" to l.optLong("estimatedValuePaise", 0L).takeIf { it > 0L },
                            "reference_code" to l.optString("referenceNo", "").ifBlank { null }
                        )
                    }
                    val replacesId = json.optString("replacesGiftId", "")
                        .ifBlank { json.optString("reversesGiftId", "") }
                        .ifBlank { null }
                    val mappedType = if (replacesId != null || op.opType == "GIFT_CORRECT") {
                        "GIFT_REPLACE"
                    } else {
                        "GIFT_CREATE"
                    }
                    val payload = mutableMapOf<String, Any?>(
                        "gift_id" to json.optString("giftId", op.recordId),
                        "serial_no" to json.optInt("stationSequence", op.stationSequence).coerceAtLeast(1),
                        "lines" to apiLines
                    )
                    val gName = json.optString("guestName", "").ifBlank { "Guest" }
                    payload["person"] = mapOf(
                        "person_id" to (json.optString("personId", "").ifBlank { "per_${op.recordId}" }),
                        "name" to gName,
                        "town" to json.optString("town", "").ifBlank { null },
                        "phone" to json.optString("phone", "").ifBlank { null }
                    )
                    if (replacesId != null) {
                        val reasonText = json.optString("reason", "")
                            .ifBlank { json.optString("correctionReason", "") }
                            .ifBlank { "Corrected entry" }
                        payload["replaces_id"] = replacesId
                        payload["reason"] = reasonText
                    }
                    SyncPushOpDto(opId = op.operationUuid, opType = mappedType, payload = payload)
                }

                "EXPENSE_UPSERT", "CASH_MOVEMENT", "CASH_COUNT",
                "PLANNER_CONTRACT_UPSERT", "VENDOR_BILL_UPSERT",
                "PLANNER_PAYMENT_UPSERT", "PLANNER_TASK_UPSERT", "PERSON_UPSERT" -> {
                    SyncPushOpDto(
                        opId = op.operationUuid,
                        opType = op.opType,
                        payload = jsonObjectToMap(json)
                    )
                }

                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun jsonObjectToMap(obj: JSONObject): Map<String, Any?> {
        val map = mutableMapOf<String, Any?>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val v = obj.opt(k)
            map[k] = when (v) {
                JSONObject.NULL -> null
                is JSONObject -> jsonObjectToMap(v)
                else -> v
            }
        }
        return map
    }

    private fun AuthResponseDto.toCredentials(): CloudAccountCredentials = CloudAccountCredentials(
        customerId = customer.customerId,
        phoneE164 = customer.phoneE164.orEmpty(),
        email = customer.email,
        displayName = customer.displayName,
        profileType = CloudProfileMapper.fromApi(customer.profile),
        accessToken = tokens.accessToken,
        refreshToken = tokens.refreshToken,
        lastSyncAtMillis = System.currentTimeMillis()
    )

    private fun extractErrorMessage(res: Response<*>, fallback: String): String {
        val raw = runCatching { res.errorBody()?.string() }.getOrNull()
        if (!raw.isNullOrBlank()) {
            val parsed = runCatching { errorAdapter.fromJson(raw) }.getOrNull()
            val msg = parsed?.error?.message
            if (!msg.isNullOrBlank()) return msg
        }
        return "$fallback (HTTP ${res.code()})"
    }
}
