package com.example.domain

import com.example.data.db.EventMembershipEntity
import com.example.identity.EventRole

/**
 * Enforces Section 4 Role Capability Matrix in both the data layer (repository) and UI navigation.
 */
object PermissionGuard {
    fun roleOf(membership: EventMembershipEntity?): EventRole? {
        if (membership == null || membership.isRevoked) return null
        return runCatching { EventRole.valueOf(membership.role) }.getOrNull()
    }

    fun canAddGift(membership: EventMembershipEntity?): Boolean {
        val role = roleOf(membership) ?: return false
        return when (role) {
            EventRole.OWNER -> true
            EventRole.COUNTER_JOINER -> membership!!.stationCode.isNotBlank()
            EventRole.INVITED_MANAGER -> membership!!.stationCode.isNotBlank()
            EventRole.VIEWER -> false
        }
    }

    fun canViewAllGuestMoney(membership: EventMembershipEntity?): Boolean {
        return roleOf(membership) == EventRole.OWNER
    }

    fun canViewOwnStationGifts(membership: EventMembershipEntity?): Boolean {
        val role = roleOf(membership) ?: return false
        return role == EventRole.OWNER ||
            role == EventRole.COUNTER_JOINER ||
            (role == EventRole.INVITED_MANAGER && membership!!.stationCode.isNotBlank())
    }

    fun canReverseAndReplaceGift(membership: EventMembershipEntity?, targetStationCode: String): Boolean {
        val role = roleOf(membership) ?: return false
        return when (role) {
            EventRole.OWNER -> true
            EventRole.COUNTER_JOINER, EventRole.INVITED_MANAGER ->
                membership!!.stationCode.equals(targetStationCode, ignoreCase = true)
            EventRole.VIEWER -> false
        }
    }

    fun canPrintSlip(membership: EventMembershipEntity?, targetStationCode: String): Boolean {
        val role = roleOf(membership) ?: return false
        return when (role) {
            EventRole.OWNER -> true
            EventRole.COUNTER_JOINER, EventRole.INVITED_MANAGER ->
                membership!!.stationCode.equals(targetStationCode, ignoreCase = true)
            EventRole.VIEWER -> false
        }
    }

    fun canManageClientAndVendors(membership: EventMembershipEntity?): Boolean {
        val role = roleOf(membership) ?: return false
        return role == EventRole.OWNER || role == EventRole.INVITED_MANAGER
    }

    fun canInviteRevokeCloseExportOrRestore(membership: EventMembershipEntity?): Boolean {
        return roleOf(membership) == EventRole.OWNER
    }

    fun requireOwner(membership: EventMembershipEntity?, actionLabel: String) {
        if (!canInviteRevokeCloseExportOrRestore(membership)) {
            throw SecurityException("Permission denied: only event Owner can $actionLabel.")
        }
    }

    fun requireCanAddGift(membership: EventMembershipEntity?) {
        if (!canAddGift(membership)) {
            throw SecurityException("Permission denied: this membership cannot record gifts.")
        }
    }

    fun requireCanManageAccounts(membership: EventMembershipEntity?) {
        if (!canManageClientAndVendors(membership)) {
            throw SecurityException("Permission denied: this membership cannot access client or vendor accounts.")
        }
    }
}
