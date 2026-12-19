package com.example.cloud

import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import okhttp3.OkHttpClient
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

interface FunColApiService {
    @GET("health")
    suspend fun health(): Response<HealthResponseDto>

    @POST("auth/register")
    suspend fun register(@Body body: RegisterRequestDto): Response<AuthResponseDto>

    @POST("auth/login")
    suspend fun login(@Body body: LoginRequestDto): Response<AuthResponseDto>

    @POST("auth/refresh")
    suspend fun refresh(@Body body: RefreshRequestDto): Response<AuthResponseDto>

    @POST("auth/logout")
    suspend fun logout(
        @Header("Authorization") bearer: String,
        @Header("X-Device-Id") deviceId: String
    ): Response<Map<String, Any?>>

    @POST("auth/recovery/reset-password")
    suspend fun resetPasswordWithRecovery(
        @Body body: RecoveryResetRequestDto
    ): Response<RecoveryResetResponseDto>

    @GET("pricing")
    suspend fun getPricing(
        @Header("Authorization") bearer: String,
        @Header("X-Device-Id") deviceId: String,
        @Query("profile") profile: String,
        @Query("promo_code") promoCode: String? = null
    ): Response<PricingResponseDto>

    @POST("event-orders")
    suspend fun createOrder(
        @Header("Authorization") bearer: String,
        @Header("X-Device-Id") deviceId: String,
        @Body body: CreateOrderRequestDto
    ): Response<CreateOrderResponseDto>

    @GET("event-activations/resumable")
    suspend fun listResumableActivations(
        @Header("Authorization") bearer: String,
        @Header("X-Device-Id") deviceId: String
    ): Response<ResumableActivationsResponseDto>

    @POST("events")
    suspend fun createEvent(
        @Header("Authorization") bearer: String,
        @Header("X-Device-Id") deviceId: String,
        @Body body: CreateCloudEventRequestDto
    ): Response<CloudEventResponseDto>

    @GET("events")
    suspend fun listEvents(
        @Header("Authorization") bearer: String,
        @Header("X-Device-Id") deviceId: String
    ): Response<CloudEventsListResponseDto>

    @POST("events/{eventId}/sync/push")
    suspend fun pushSync(
        @Header("Authorization") bearer: String,
        @Header("X-Device-Id") deviceId: String,
        @Path("eventId") eventId: String,
        @Body body: SyncPushRequestDto
    ): Response<SyncPushResponseDto>

    @GET("events/{eventId}/sync/pull")
    suspend fun pullSync(
        @Header("Authorization") bearer: String,
        @Header("X-Device-Id") deviceId: String,
        @Path("eventId") eventId: String,
        @Query("after_seq") afterSeq: Long,
        @Query("limit") limit: Int = 200
    ): Response<SyncPullResponseDto>

    companion object {
        fun buildMoshi(): Moshi = Moshi.Builder()
            .addLast(KotlinJsonAdapterFactory())
            .build()

        fun create(baseUrl: String, client: OkHttpClient? = null): FunColApiService {
            val normalizedUrl = if (baseUrl.endsWith("/")) baseUrl else "$baseUrl/"
            val okHttp = client ?: OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(25, TimeUnit.SECONDS)
                .writeTimeout(25, TimeUnit.SECONDS)
                .build()
            return Retrofit.Builder()
                .baseUrl(normalizedUrl)
                .client(okHttp)
                .addConverterFactory(MoshiConverterFactory.create(buildMoshi()))
                .build()
                .create(FunColApiService::class.java)
        }
    }
}
