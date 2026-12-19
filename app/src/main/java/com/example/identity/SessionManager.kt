package com.example.identity

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale
import java.util.UUID

enum class UserProfileType(val label: String) {
    FAMILY("Family member"),
    MANAGER("Event manager")
}

enum class EventRole(val label: String) {
    OWNER("Owner"),
    INVITED_MANAGER("Invited manager"),
    COUNTER_JOINER("Counter"),
    VIEWER("Viewer")
}

data class ActiveSession(
    val userId: String,
    val displayName: String,
    val profileType: UserProfileType,
    val isDemoAdmin: Boolean,
    val taskId: Int,
    val startedAt: Long = System.currentTimeMillis(),
    val isCloudAccount: Boolean = false,
    val phoneE164: String? = null
)

data class TemporaryAccount(
    val userId: String,
    val displayName: String,
    val password: String,
    val profileType: UserProfileType
)

data class DeviceIdentity(
    val deviceId: String,
    val deviceSecretHex: String,
    val keyFingerprint: String
)

/**
 * In-memory session and temporary demo credential manager per FunCol spec section 3.
 * - Never persists passwords or active sessions to disk.
 * - Cold start or task removal always requires fresh Login.
 * - Preserves session across rotation and brief external activity switches (dialer, contacts, photo picker)
 *   within the same process and Android taskId.
 */
class SessionManager {
    private val tempAccounts = mutableMapOf<String, TemporaryAccount>()

    private val _session = MutableStateFlow<ActiveSession?>(null)
    val session: StateFlow<ActiveSession?> = _session.asStateFlow()

    fun login(rawUserId: String, rawPassword: String, currentTaskId: Int): Result<ActiveSession> {
        val userId = rawUserId.trim()
        val password = rawPassword
        if (userId.isEmpty() || password.isEmpty()) {
            return Result.failure(IllegalArgumentException("Enter both User ID and Password."))
        }
        if (userId == "admin" && password == "admin") {
            val active = ActiveSession(
                userId = "admin",
                displayName = "Demo Admin",
                profileType = UserProfileType.FAMILY,
                isDemoAdmin = true,
                taskId = currentTaskId
            )
            _session.value = active
            return Result.success(active)
        }
        val key = userId.lowercase(Locale.ROOT)
        val account = tempAccounts[key]
        if (account != null && account.password == password) {
            val active = ActiveSession(
                userId = account.userId,
                displayName = account.displayName,
                profileType = account.profileType,
                isDemoAdmin = false,
                taskId = currentTaskId
            )
            _session.value = active
            return Result.success(active)
        }
        return Result.failure(IllegalArgumentException("Invalid credentials. Use admin / admin for demo or register a temporary ID."))
    }

    fun register(
        rawUserId: String,
        rawDisplayName: String,
        password: String,
        confirmPassword: String,
        profileType: UserProfileType,
        currentTaskId: Int
    ): Result<ActiveSession> {
        val userId = rawUserId.trim()
        val displayName = rawDisplayName.trim()
        if (userId.isEmpty()) return Result.failure(IllegalArgumentException("User ID cannot be blank."))
        if (displayName.isEmpty()) return Result.failure(IllegalArgumentException("Display name cannot be blank."))
        if (userId.equals("admin", ignoreCase = true)) {
            return Result.failure(IllegalArgumentException("'admin' is reserved for demo login."))
        }
        if (password.length < 4) {
            return Result.failure(IllegalArgumentException("Password must be at least 4 characters."))
        }
        if (password != confirmPassword) {
            return Result.failure(IllegalArgumentException("Passwords do not match."))
        }
        val key = userId.lowercase(Locale.ROOT)
        if (tempAccounts.containsKey(key)) {
            return Result.failure(IllegalArgumentException("User ID already registered in this session."))
        }
        val account = TemporaryAccount(
            userId = userId,
            displayName = displayName,
            password = password,
            profileType = profileType
        )
        tempAccounts[key] = account
        val active = ActiveSession(
            userId = userId,
            displayName = displayName,
            profileType = profileType,
            isDemoAdmin = false,
            taskId = currentTaskId
        )
        _session.value = active
        return Result.success(active)
    }

    fun activateCloudSession(
        customerId: String,
        displayName: String,
        phoneE164: String,
        profileType: UserProfileType,
        currentTaskId: Int
    ): ActiveSession {
        val active = ActiveSession(
            userId = customerId,
            displayName = displayName,
            profileType = profileType,
            isDemoAdmin = false,
            taskId = currentTaskId,
            isCloudAccount = true,
            phoneE164 = phoneE164
        )
        _session.value = active
        return active
    }

    fun switchDemoProfile(profileType: UserProfileType) {
        val current = _session.value ?: return
        if (current.isDemoAdmin) {
            _session.value = current.copy(profileType = profileType)
        }
    }

    /**
     * Validate task binding on Activity creation / restart.
     * - Demo / temporary sessions are cleared if a fresh task was launched.
     * - Commercial cloud sessions update their taskId so offline activated events stay accessible.
     */
    fun validateTaskBinding(currentTaskId: Int) {
        val current = _session.value ?: return
        if (current.taskId != currentTaskId) {
            if (current.isCloudAccount) {
                _session.value = current.copy(taskId = currentTaskId)
            } else {
                _session.value = null
                tempAccounts.clear()
            }
        }
    }

    fun signOut() {
        _session.value = null
    }
}

/**
 * Generates and stores a device-local cryptographic identity for local Wi-Fi pairing and role grants.
 * Never included in Drive/local event backups (spec section 8.1).
 */
class DeviceIdentityProvider(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("funcol_device_identity_private", Context.MODE_PRIVATE)

    val identity: DeviceIdentity by lazy { loadOrCreate() }

    private fun loadOrCreate(): DeviceIdentity {
        val existingId = prefs.getString("device_id", null)
        val existingSecret = prefs.getString("device_secret", null)
        if (!existingId.isNullOrBlank() && !existingSecret.isNullOrBlank()) {
            return DeviceIdentity(
                deviceId = existingId,
                deviceSecretHex = existingSecret,
                keyFingerprint = fingerprintOf(existingSecret)
            )
        }
        val newId = "DEV-" + UUID.randomUUID().toString().take(8).uppercase(Locale.US)
        val secretBytes = ByteArray(32)
        SecureRandom().nextBytes(secretBytes)
        val secretHex = secretBytes.joinToString("") { "%02x".format(it) }
        prefs.edit()
            .putString("device_id", newId)
            .putString("device_secret", secretHex)
            .apply()
        return DeviceIdentity(
            deviceId = newId,
            deviceSecretHex = secretHex,
            keyFingerprint = fingerprintOf(secretHex)
        )
    }

    companion object {
        fun fingerprintOf(secretHex: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(secretHex.toByteArray())
            return digest.take(6).joinToString(":") { "%02X".format(it) }
        }

        fun sha256Hex(input: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }
        }
    }
}
