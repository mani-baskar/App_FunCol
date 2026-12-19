package com.example.cloud

import com.example.identity.UserProfileType
import com.squareup.moshi.Json

object CloudProfileMapper {
    fun toApi(profile: UserProfileType): String = when (profile) {
        UserProfileType.FAMILY -> "FAMILY"
        UserProfileType.MANAGER -> "PLANNER"
    }

    fun fromApi(raw: String?): UserProfileType = when (raw?.trim()?.uppercase()) {
        "PLANNER", "MANAGER", "EVENT_MANAGER" -> UserProfileType.MANAGER
        else -> UserProfileType.FAMILY
    }
}

data class RegisterRequestDto(
    val phone: String,
    @Json(name = "display_name") val displayName: String,
    val password: String,
    val profile: String,
    val email: String? = null,
    @Json(name = "device_id") val deviceId: String,
    @Json(name = "device_name") val deviceName: String,
    val platform: String = "ANDROID",
    @Json(name = "app_version") val appVersion: String = "1.0"
)

data class LoginRequestDto(
    val identifier: String,
    val password: String,
    @Json(name = "device_id") val deviceId: String,
    @Json(name = "device_name") val deviceName: String,
    val platform: String = "ANDROID",
    @Json(name = "app_version") val appVersion: String = "1.0"
)

data class RefreshRequestDto(
    @Json(name = "refresh_token") val refreshToken: String
)

data class RecoveryResetRequestDto(
    val identifier: String,
    @Json(name = "recovery_code") val recoveryCode: String,
    @Json(name = "new_password") val newPassword: String
)

data class CustomerDto(
    @Json(name = "customer_id") val customerId: String,
    @Json(name = "phone_e164") val phoneE164: String? = null,
    val email: String? = null,
    @Json(name = "display_name") val displayName: String,
    val profile: String,
    val status: String = "ACTIVE"
)

data class TokenBundleDto(
    @Json(name = "access_token") val accessToken: String,
    @Json(name = "refresh_token") val refreshToken: String,
    @Json(name = "token_type") val tokenType: String = "Bearer",
    @Json(name = "expires_in") val expiresIn: Int = 900,
    @Json(name = "session_id") val sessionId: String? = null
)

data class AuthResponseDto(
    val customer: CustomerDto,
    val tokens: TokenBundleDto,
    @Json(name = "recovery_codes") val recoveryCodes: List<String>? = null,
    @Json(name = "recovery_notice") val recoveryNotice: String? = null
)

data class RecoveryResetResponseDto(
    val status: String,
    @Json(name = "remaining_recovery_codes") val remainingRecoveryCodes: Int = 0
)

data class PricingQuoteDto(
    val profile: String,
    val configured: Boolean,
    val currency: String = "INR",
    @Json(name = "base_fee_paise") val baseFeePaise: Long? = null,
    @Json(name = "effective_fee_paise") val effectiveFeePaise: Long? = null,
    @Json(name = "discount_paise") val discountPaise: Long = 0L,
    @Json(name = "payable_paise") val payablePaise: Long? = null,
    @Json(name = "free_activation_available") val freeActivationAvailable: Boolean = false,
    @Json(name = "promo_label") val promoLabel: String? = null,
    @Json(name = "promo_code_applied") val promoCodeApplied: String? = null,
    @Json(name = "razorpay_enabled") val razorpayEnabled: Boolean = false,
    @Json(name = "test_payments_enabled") val testPaymentsEnabled: Boolean = false,
    val message: String? = null
)

data class PricingResponseDto(
    val pricing: PricingQuoteDto
)

data class ActivationDto(
    @Json(name = "order_id") val orderId: String,
    val provider: String,
    @Json(name = "transaction_ref") val transactionRef: String,
    @Json(name = "payment_mode") val paymentMode: String,
    @Json(name = "activation_type") val activationType: String,
    @Json(name = "amount_paise") val amountPaise: Long,
    @Json(name = "activation_reason") val activationReason: String? = null,
    @Json(name = "verified_at") val verifiedAt: String? = null
)

data class EventOrderDto(
    @Json(name = "order_id") val orderId: String,
    val profile: String,
    @Json(name = "fee_paise") val feePaise: Long,
    @Json(name = "promo_code") val promoCode: String? = null,
    @Json(name = "payment_mode") val paymentMode: String = "LIVE",
    val provider: String = "RAZORPAY",
    val status: String = "PENDING",
    val activation: ActivationDto? = null
)

data class CreateOrderRequestDto(
    val profile: String,
    @Json(name = "request_id") val requestId: String,
    @Json(name = "promo_code") val promoCode: String? = null,
    @Json(name = "payment_mode") val paymentMode: String = "LIVE"
)

data class CreateOrderResponseDto(
    val order: EventOrderDto,
    @Json(name = "idempotent_replay") val idempotentReplay: Boolean = false
)

data class ResumableActivationsResponseDto(
    val activations: List<EventOrderDto> = emptyList()
)

data class CreateCloudEventRequestDto(
    @Json(name = "order_id") val orderId: String,
    @Json(name = "event_id") val eventId: String? = null,
    val title: String,
    @Json(name = "event_date") val eventDate: String,
    val venue: String? = null,
    @Json(name = "budget_paise") val budgetPaise: Long? = null,
    @Json(name = "device_id") val deviceId: String
)

data class CloudEventDto(
    @Json(name = "event_id") val eventId: String,
    @Json(name = "order_id") val orderId: String,
    @Json(name = "public_code") val publicCode: String,
    val title: String,
    val profile: String,
    @Json(name = "event_date") val eventDate: String,
    val venue: String? = null,
    @Json(name = "budget_paise") val budgetPaise: Long? = null,
    val state: String = "OPEN",
    @Json(name = "report_version") val reportVersion: Int = 1,
    @Json(name = "last_seq") val lastSeq: Long = 0L,
    @Json(name = "role_code") val roleCode: String? = "OWNER",
    val station: String? = "A"
)

data class CloudEventResponseDto(
    val event: CloudEventDto
)

data class CloudEventsListResponseDto(
    val events: List<CloudEventDto> = emptyList()
)

data class SyncPushOpDto(
    @Json(name = "op_id") val opId: String,
    @Json(name = "op_type") val opType: String,
    val payload: Map<String, Any?>
)

data class SyncPushRequestDto(
    @Json(name = "device_id") val deviceId: String,
    val operations: List<SyncPushOpDto>
)

data class SyncOpResultDto(
    @Json(name = "op_id") val opId: String,
    val status: String,
    val decision: String? = null,
    val seq: Long = 0L,
    val code: String? = null,
    val station: String? = null
)

data class SyncPushResponseDto(
    @Json(name = "event_id") val eventId: String,
    @Json(name = "last_seq") val lastSeq: Long,
    @Json(name = "has_conflict") val hasConflict: Boolean = false,
    val results: List<SyncOpResultDto> = emptyList()
)

data class PulledOpDto(
    @Json(name = "op_id") val opId: String,
    @Json(name = "device_id") val deviceId: String,
    val seq: Long,
    val decision: String,
    @Json(name = "op_type") val opType: String?,
    val payload: Map<String, Any?>?,
    @Json(name = "received_at") val receivedAt: String? = null
)

data class SyncPullResponseDto(
    @Json(name = "event_id") val eventId: String,
    @Json(name = "event_state") val eventState: String = "OPEN",
    @Json(name = "report_version") val reportVersion: Int = 1,
    @Json(name = "last_seq") val lastSeq: Long = 0L,
    @Json(name = "next_cursor") val nextCursor: Long = 0L,
    val operations: List<PulledOpDto> = emptyList()
)

data class HealthResponseDto(
    val status: String,
    @Json(name = "razorpay_enabled") val razorpayEnabled: Boolean = false
)

data class ApiErrorDetailDto(
    val code: String? = null,
    val message: String? = null
)

data class ApiErrorEnvelopeDto(
    val error: ApiErrorDetailDto? = null
)
