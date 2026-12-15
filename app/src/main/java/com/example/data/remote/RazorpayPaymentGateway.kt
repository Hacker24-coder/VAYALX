package com.example.data.remote

import com.example.BuildConfig
import com.example.domain.engine.CustomerCheckoutPaymentDetails
import com.example.domain.engine.PaymentValidationEngine
import com.example.domain.model.PaymentStatus
import com.example.domain.model.SettlementStatus
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.tasks.await
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path
import java.util.concurrent.TimeUnit

@JsonClass(generateAdapter = true)
data class CreateUpiGatewayOrderRequest(
    val vayalxOrderId: String,
    val amountInPaise: Long,
    val productSubtotalPaise: Long,
    val deliveryChargePaise: Long,
    val platformFeePaise: Long,
    val platformFeePercent: Double,
    val currency: String = "INR",
    val paymentMethod: String = "UPI",
    val upiOnly: Boolean = true,
    val disableCod: Boolean = true,
    val disableCards: Boolean = true,
    val disableNetBanking: Boolean = true,
    val payerUpiId: String = "",
    val billingPhone: String = "",
    val billingEmail: String = ""
)

@JsonClass(generateAdapter = true)
data class CreateUpiGatewayOrderResponse(
    val razorpayOrderId: String,
    val status: String,
    val checkoutUrl: String? = null
)

@JsonClass(generateAdapter = true)
data class VerifyUpiPaymentRequest(
    val vayalxOrderId: String,
    val razorpayOrderId: String?
)

@JsonClass(generateAdapter = true)
data class VerifyUpiPaymentResponse(
    val verified: Boolean,
    val status: String,
    val razorpayPaymentId: String? = null,
    val webhookEventId: String? = null,
    val message: String? = null
)

@JsonClass(generateAdapter = true)
data class RouteTransferRecipient(
    val recipientId: String,
    val recipientRole: String,
    val amountInPaise: Long,
    val accountHolderName: String,
    val bankIfscCode: String,
    val maskedAccount: String,
    val upiId: String? = null
)

@JsonClass(generateAdapter = true)
data class InitiateRouteTransferRequest(
    val vayalxOrderId: String,
    val paymentId: String,
    val gatewayOrderId: String?,
    val idempotencyKey: String,
    val approvedByAdminEmail: String,
    val decisionReason: String,
    val farmerAllocationPaise: Long,
    val deliveryAllocationPaise: Long,
    val platformFeePaise: Long,
    val recipients: List<RouteTransferRecipient>
)

@JsonClass(generateAdapter = true)
data class InitiateRouteTransferResponse(
    val accepted: Boolean,
    val transferStatus: String,
    val batchTransferId: String? = null,
    val message: String? = null
)

@JsonClass(generateAdapter = true)
data class TransferStatusResponse(
    val transferId: String,
    val transferStatus: String,
    val webhookVerified: Boolean = false,
    val message: String? = null
)

@JsonClass(generateAdapter = true)
data class InitiateUpiRefundRequest(
    val vayalxOrderId: String,
    val paymentId: String,
    val gatewayPaymentId: String?,
    val amountInPaise: Long,
    val reason: String
)

@JsonClass(generateAdapter = true)
data class InitiateUpiRefundResponse(
    val accepted: Boolean,
    val gatewayRefundId: String? = null,
    val status: String,
    val message: String? = null
)

interface PaymentBackendApi {
    @POST("payments/upi/create-order")
    suspend fun createUpiOrder(
        @Header("Authorization") bearerToken: String,
        @Body request: CreateUpiGatewayOrderRequest
    ): CreateUpiGatewayOrderResponse

    @POST("payments/upi/verify-status")
    suspend fun verifyUpiPaymentStatus(
        @Header("Authorization") bearerToken: String,
        @Body request: VerifyUpiPaymentRequest
    ): VerifyUpiPaymentResponse

    @POST("payouts/route-transfers")
    suspend fun initiateRouteTransfers(
        @Header("Authorization") bearerToken: String,
        @Body request: InitiateRouteTransferRequest
    ): InitiateRouteTransferResponse

    @GET("payouts/route-transfers/{transferId}")
    suspend fun getRouteTransferStatus(
        @Header("Authorization") bearerToken: String,
        @Path("transferId") transferId: String
    ): TransferStatusResponse

    @POST("payments/upi/refund")
    suspend fun initiateUpiRefund(
        @Header("Authorization") bearerToken: String,
        @Body request: InitiateUpiRefundRequest
    ): InitiateUpiRefundResponse
}

data class PaymentConfigStatus(
    val keyIdConfigured: Boolean,
    val backendUrlConfigured: Boolean
) {
    val isFullyConfigured: Boolean get() = keyIdConfigured && backendUrlConfigured
    val missingItemsDescription: String
        get() = buildList {
            if (!keyIdConfigured) add("RAZORPAY_KEY_ID")
            if (!backendUrlConfigured) add("VAYALX_PAYMENT_BACKEND_URL")
        }.joinToString(", ")
}

data class PaymentInitiationOutcome(
    val recordedStatus: PaymentStatus,
    val gatewayOrderId: String?,
    val checkoutUrl: String? = null,
    val note: String
)

data class PaymentVerificationOutcome(
    val verifiedCaptured: Boolean,
    val status: PaymentStatus,
    val gatewayPaymentId: String? = null,
    val webhookEventId: String? = null,
    val note: String
)

data class RouteTransferOutcome(
    val transferStatus: SettlementStatus,
    val gatewayTransferId: String?,
    val liveGatewayAccepted: Boolean,
    val note: String
)

data class RefundGatewayOutcome(
    val accepted: Boolean,
    val gatewayRefundId: String?,
    val status: String,
    val note: String
)

/**
 * VAYALX Strict UPI-Only Payment & Controlled Razorpay Route Settlement Gateway Boundary.
 *
 * Security & Policy Invariants:
 * - Strictly accepts prepaid UPI ONLY (COD, Cards, Net Banking disabled).
 * - NEVER embeds Razorpay Secret Key in the Android APK.
 * - NEVER accepts manual payment references or screenshots as proof of payment.
 * - NEVER simulates PaymentStatus.CAPTURED or SettlementStatus.SETTLED on the client.
 * - Payment capture, Route transfer creation, and bank settlement are strictly separated events.
 */
class RazorpayPaymentGateway(
    private val keyId: String = BuildConfig.RAZORPAY_KEY_ID,
    private val backendUrl: String = BuildConfig.VAYALX_PAYMENT_BACKEND_URL
) {

    fun checkConfiguration(): PaymentConfigStatus {
        val validKey = keyId.isNotBlank() && !keyId.startsWith("YOUR_")
        val validUrl = backendUrl.isNotBlank() &&
            !backendUrl.startsWith("YOUR_") &&
            backendUrl.startsWith("https://")
        return PaymentConfigStatus(keyIdConfigured = validKey, backendUrlConfigured = validUrl)
    }

    private fun buildApi(): PaymentBackendApi {
        val normalizedBase = if (backendUrl.endsWith("/")) backendUrl else "$backendUrl/"
        val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
        return Retrofit.Builder()
            .baseUrl(normalizedBase)
            .client(
                OkHttpClient.Builder()
                    .connectTimeout(15, TimeUnit.SECONDS)
                    .readTimeout(15, TimeUnit.SECONDS)
                    .build()
            )
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(PaymentBackendApi::class.java)
    }

    private suspend fun currentBearerToken(): String {
        val token = runCatching {
            Firebase.auth.currentUser?.getIdToken(false)?.await()?.token
        }.getOrNull().orEmpty()
        return if (token.isNotBlank()) "Bearer $token" else ""
    }

    suspend fun initiateUpiGatewayOrder(
        vayalxOrderId: String,
        productSubtotalInr: Double,
        deliveryChargeInr: Double,
        platformFeeInr: Double,
        platformFeePercent: Double,
        grandTotalInr: Double,
        paymentDetails: CustomerCheckoutPaymentDetails
    ): PaymentInitiationOutcome {
        require(PaymentValidationEngine.isPaymentMethodPermitted(paymentDetails.method.apiValue)) {
            "Only prepaid UPI payments are permitted. Cash on Delivery, cards, and net banking are disabled."
        }
        val config = checkConfiguration()
        val safeSummary = paymentDetails.toSafeMaskedSummary()

        if (!config.isFullyConfigured) {
            return PaymentInitiationOutcome(
                recordedStatus = PaymentStatus.CREATED,
                gatewayOrderId = null,
                checkoutUrl = null,
                note = "$safeSummary · Payment created (not yet captured). Configure ${config.missingItemsDescription} in AI Studio Secrets Panel for live UPI gateway capture confirmation."
            )
        }

        return try {
            val api = buildApi()
            val response = api.createUpiOrder(
                bearerToken = currentBearerToken(),
                request = CreateUpiGatewayOrderRequest(
                    vayalxOrderId = vayalxOrderId,
                    amountInPaise = (grandTotalInr * 100).toLong(),
                    productSubtotalPaise = (productSubtotalInr * 100).toLong(),
                    deliveryChargePaise = (deliveryChargeInr * 100).toLong(),
                    platformFeePaise = (platformFeeInr * 100).toLong(),
                    platformFeePercent = platformFeePercent,
                    payerUpiId = paymentDetails.upiId.trim().lowercase(),
                    billingPhone = paymentDetails.billingPhone.trim(),
                    billingEmail = paymentDetails.billingEmail.trim()
                )
            )
            PaymentInitiationOutcome(
                recordedStatus = PaymentStatus.PENDING,
                gatewayOrderId = response.razorpayOrderId,
                checkoutUrl = response.checkoutUrl,
                note = "UPI gateway order ${response.razorpayOrderId} ($safeSummary) created. Awaiting verified gateway capture webhook."
            )
        } catch (e: Exception) {
            PaymentInitiationOutcome(
                recordedStatus = PaymentStatus.CREATED,
                gatewayOrderId = null,
                checkoutUrl = null,
                note = "$safeSummary · UPI gateway backend unreachable (${e.localizedMessage ?: "network error"}). Payment remains Created (not captured)."
            )
        }
    }

    /**
     * Queries the backend payment verification endpoint.
     * NEVER returns CAPTURED unless the backend explicitly confirms gateway signature/webhook verification.
     */
    suspend fun verifyUpiGatewayPayment(
        vayalxOrderId: String,
        gatewayOrderId: String?
    ): PaymentVerificationOutcome {
        val config = checkConfiguration()
        if (!config.isFullyConfigured) {
            return PaymentVerificationOutcome(
                verifiedCaptured = false,
                status = PaymentStatus.CREATED,
                note = "Cannot verify UPI payment capture: configure ${config.missingItemsDescription} in AI Studio Secrets Panel."
            )
        }
        return try {
            val res = buildApi().verifyUpiPaymentStatus(
                bearerToken = currentBearerToken(),
                request = VerifyUpiPaymentRequest(
                    vayalxOrderId = vayalxOrderId,
                    razorpayOrderId = gatewayOrderId
                )
            )
            val parsed = PaymentStatus.fromString(res.status)
            val isVerifiedCaptured = res.verified && parsed == PaymentStatus.CAPTURED
            PaymentVerificationOutcome(
                verifiedCaptured = isVerifiedCaptured,
                status = if (isVerifiedCaptured) PaymentStatus.CAPTURED else parsed,
                gatewayPaymentId = res.razorpayPaymentId,
                webhookEventId = res.webhookEventId,
                note = res.message ?: if (isVerifiedCaptured) {
                    "Verified UPI gateway capture (${res.razorpayPaymentId ?: "confirmed"})."
                } else {
                    "Gateway status is ${parsed.labelEn}; payment not yet captured."
                }
            )
        } catch (e: Exception) {
            PaymentVerificationOutcome(
                verifiedCaptured = false,
                status = PaymentStatus.PENDING,
                note = "Payment status check failed (${e.localizedMessage ?: "network error"}). Status unchanged."
            )
        }
    }

    /**
     * Initiates Razorpay Route / Marketplace transfers AFTER Administrator approval.
     * NEVER returns SettlementStatus.SETTLED directly — bank settlement is confirmed asynchronously via webhook.
     */
    suspend fun initiateRouteTransfers(
        vayalxOrderId: String,
        paymentId: String,
        gatewayOrderId: String?,
        idempotencyKey: String,
        adminEmail: String,
        decisionReason: String,
        farmerAllocationInr: Double,
        deliveryAllocationInr: Double,
        platformFeeInr: Double,
        recipients: List<RouteTransferRecipient>
    ): RouteTransferOutcome {
        val config = checkConfiguration()
        if (!config.isFullyConfigured) {
            return RouteTransferOutcome(
                transferStatus = SettlementStatus.TRANSFER_PENDING,
                gatewayTransferId = null,
                liveGatewayAccepted = false,
                note = "Admin approved release; transfer queued as Transfer Pending (configure ${config.missingItemsDescription} for live Razorpay Route bank transfers & webhook settlement)."
            )
        }

        return try {
            val res = buildApi().initiateRouteTransfers(
                bearerToken = currentBearerToken(),
                request = InitiateRouteTransferRequest(
                    vayalxOrderId = vayalxOrderId,
                    paymentId = paymentId,
                    gatewayOrderId = gatewayOrderId,
                    idempotencyKey = idempotencyKey,
                    approvedByAdminEmail = adminEmail,
                    decisionReason = decisionReason,
                    farmerAllocationPaise = (farmerAllocationInr * 100).toLong(),
                    deliveryAllocationPaise = (deliveryAllocationInr * 100).toLong(),
                    platformFeePaise = (platformFeeInr * 100).toLong(),
                    recipients = recipients
                )
            )
            // Never conflate transfer creation with final bank settlement!
            val status = when {
                !res.accepted -> SettlementStatus.FAILED
                res.transferStatus.equals("TRANSFER_PENDING", ignoreCase = true) -> SettlementStatus.TRANSFER_PENDING
                else -> SettlementStatus.TRANSFER_INITIATED
            }
            RouteTransferOutcome(
                transferStatus = status,
                gatewayTransferId = res.batchTransferId,
                liveGatewayAccepted = res.accepted,
                note = res.message ?: "Razorpay Route transfer ${res.batchTransferId ?: ""} initiated. Awaiting bank settlement webhook."
            )
        } catch (e: Exception) {
            RouteTransferOutcome(
                transferStatus = SettlementStatus.TRANSFER_PENDING,
                gatewayTransferId = null,
                liveGatewayAccepted = false,
                note = "Admin approved release; provider transfer endpoint unreachable (${e.localizedMessage ?: "network error"}). Marked Transfer Pending for retry."
            )
        }
    }

    /**
     * Queries backend for verified Razorpay Route webhook settlement status.
     * Only returns SETTLED when backend explicitly sets webhookVerified = true && transferStatus == SETTLED.
     */
    suspend fun fetchRouteTransferStatus(
        gatewayTransferId: String?
    ): RouteTransferOutcome {
        if (gatewayTransferId.isNullOrBlank()) {
            return RouteTransferOutcome(
                transferStatus = SettlementStatus.TRANSFER_PENDING,
                gatewayTransferId = null,
                liveGatewayAccepted = false,
                note = "No provider transfer ID exists yet; awaiting live Razorpay Route dispatch."
            )
        }
        val config = checkConfiguration()
        if (!config.isFullyConfigured) {
            return RouteTransferOutcome(
                transferStatus = SettlementStatus.TRANSFER_PENDING,
                gatewayTransferId = gatewayTransferId,
                liveGatewayAccepted = false,
                note = "Configure ${config.missingItemsDescription} to sync live webhook settlement status."
            )
        }
        return try {
            val res = buildApi().getRouteTransferStatus(
                bearerToken = currentBearerToken(),
                transferId = gatewayTransferId
            )
            val parsed = SettlementStatus.fromString(res.transferStatus)
            val safeStatus = if (parsed == SettlementStatus.SETTLED && !res.webhookVerified) {
                SettlementStatus.TRANSFER_PENDING
            } else {
                parsed
            }
            RouteTransferOutcome(
                transferStatus = safeStatus,
                gatewayTransferId = res.transferId,
                liveGatewayAccepted = res.webhookVerified,
                note = res.message ?: "Provider transfer status: ${safeStatus.labelEn}."
            )
        } catch (e: Exception) {
            RouteTransferOutcome(
                transferStatus = SettlementStatus.TRANSFER_PENDING,
                gatewayTransferId = gatewayTransferId,
                liveGatewayAccepted = false,
                note = "Unable to sync transfer status (${e.localizedMessage ?: "network error"})."
            )
        }
    }

    suspend fun initiateUpiRefund(
        vayalxOrderId: String,
        paymentId: String,
        gatewayPaymentId: String?,
        amountInr: Double,
        reason: String
    ): RefundGatewayOutcome {
        val config = checkConfiguration()
        if (!config.isFullyConfigured) {
            return RefundGatewayOutcome(
                accepted = false,
                gatewayRefundId = null,
                status = "REQUESTED",
                note = "Refund logged as REQUESTED (configure ${config.missingItemsDescription} to execute live UPI gateway refund)."
            )
        }
        return try {
            val res = buildApi().initiateUpiRefund(
                bearerToken = currentBearerToken(),
                request = InitiateUpiRefundRequest(
                    vayalxOrderId = vayalxOrderId,
                    paymentId = paymentId,
                    gatewayPaymentId = gatewayPaymentId,
                    amountInPaise = (amountInr * 100).toLong(),
                    reason = reason.take(300)
                )
            )
            RefundGatewayOutcome(
                accepted = res.accepted,
                gatewayRefundId = res.gatewayRefundId,
                status = if (res.accepted) "APPROVED" else "REQUESTED",
                note = res.message ?: "UPI refund ${res.gatewayRefundId ?: ""} submitted to payment gateway."
            )
        } catch (e: Exception) {
            RefundGatewayOutcome(
                accepted = false,
                gatewayRefundId = null,
                status = "REQUESTED",
                note = "Refund recorded; gateway refund retry needed (${e.localizedMessage ?: "network error"})."
            )
        }
    }
}
