package com.example.cloud

import android.content.Context
import android.content.SharedPreferences
import com.example.identity.UserProfileType

data class CloudAccountCredentials(
    val customerId: String,
    val phoneE164: String,
    val email: String?,
    val displayName: String,
    val profileType: UserProfileType,
    val accessToken: String,
    val refreshToken: String,
    val lastSyncAtMillis: Long = 0L
)

/**
 * Private device-local storage for production FunCol customer tokens and offline continuity.
 * - Demo admin (`admin / admin`) NEVER writes to or reads from this store.
 * - Allows existing activated events to keep working seamlessly offline even during server downtime
 *   or after app restart, while WorkManager automatically retries pending syncs when connectivity returns.
 */
class CloudSessionStore(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("funcol_cloud_session_private", Context.MODE_PRIVATE)

    fun load(): CloudAccountCredentials? {
        val customerId = prefs.getString(KEY_CUSTOMER_ID, null) ?: return null
        val accessToken = prefs.getString(KEY_ACCESS_TOKEN, null) ?: return null
        val refreshToken = prefs.getString(KEY_REFRESH_TOKEN, null) ?: return null
        val displayName = prefs.getString(KEY_DISPLAY_NAME, null) ?: "FunCol User"
        val phone = prefs.getString(KEY_PHONE, null) ?: ""
        val email = prefs.getString(KEY_EMAIL, null)
        val profile = CloudProfileMapper.fromApi(prefs.getString(KEY_PROFILE, "FAMILY"))
        val lastSync = prefs.getLong(KEY_LAST_SYNC, 0L)
        return CloudAccountCredentials(
            customerId = customerId,
            phoneE164 = phone,
            email = email,
            displayName = displayName,
            profileType = profile,
            accessToken = accessToken,
            refreshToken = refreshToken,
            lastSyncAtMillis = lastSync
        )
    }

    fun save(creds: CloudAccountCredentials) {
        prefs.edit()
            .putString(KEY_CUSTOMER_ID, creds.customerId)
            .putString(KEY_PHONE, creds.phoneE164)
            .putString(KEY_EMAIL, creds.email)
            .putString(KEY_DISPLAY_NAME, creds.displayName)
            .putString(KEY_PROFILE, CloudProfileMapper.toApi(creds.profileType))
            .putString(KEY_ACCESS_TOKEN, creds.accessToken)
            .putString(KEY_REFRESH_TOKEN, creds.refreshToken)
            .putLong(KEY_LAST_SYNC, creds.lastSyncAtMillis)
            .apply()
    }

    fun updateTokens(accessToken: String, refreshToken: String) {
        prefs.edit()
            .putString(KEY_ACCESS_TOKEN, accessToken)
            .putString(KEY_REFRESH_TOKEN, refreshToken)
            .apply()
    }

    fun markLastSync(timestampMillis: Long = System.currentTimeMillis()) {
        prefs.edit().putLong(KEY_LAST_SYNC, timestampMillis).apply()
    }

    fun clear() {
        prefs.edit().clear().apply()
    }

    companion object {
        private const val KEY_CUSTOMER_ID = "customer_id"
        private const val KEY_PHONE = "phone_e164"
        private const val KEY_EMAIL = "email"
        private const val KEY_DISPLAY_NAME = "display_name"
        private const val KEY_PROFILE = "profile"
        private const val KEY_ACCESS_TOKEN = "access_token"
        private const val KEY_REFRESH_TOKEN = "refresh_token"
        private const val KEY_LAST_SYNC = "last_sync_at"
    }
}
