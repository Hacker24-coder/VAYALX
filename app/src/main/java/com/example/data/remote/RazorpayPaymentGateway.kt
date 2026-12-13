package com.example.data.remote

import com.example.BuildConfig
import com.example.domain.engine.CustomerCheckoutPaymentDetails
import com.example.domain.model.PaymentStatus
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
import retrofit2.http.Header
import retrofit2.http.POST
import java.util.concurrent.TimeUnit

@JsonClass(generateAdapter = true)
data class CreateGatewayOrderRequest(
    val vayalxOrderId: String,
    val amountInPaise: Long,
    val currency: String = "INR",
    val paymentMethod: String = "UPI",
    val payerInstrumentSummary: String = "",
    val billingPhone: String = "",
    val billingEmail: String = ""
)

@JsonClass(generateAdapter = true)
data class CreateGatewayOrderResponse(
    val razorpayOrderId: String,
    val status: String,
    val checkoutUrl: String? = null
)

@JsonClass(generateAdapter = true)
data class VerifyPaymentRequest(
    val vayalxOrderId: String,
    val razorpayOrderId: String,
    val razorpayPaymentId: String,
    val razorpaySignature: String
)

@JsonClass(generateAdapter = true)
data class VerifyPaymentResponse(
    val verified: Boolean,
    val status: String,
    val message: String? = null
)

@JsonClass(generateAdapter = true)
data class SplitRecipientInstruction(
    val recipientId: String,
    val recipientRole: String,
    val amountInPaise: Long,
    val accountHolderName: String,
    val bankIfscCode: String,
    val maskedAccount: String,
    val upiId: String? = null
)

@JsonClass(generateAdapter = true)
data class DisburseEscrowSplitRequest(
    val vayalxOrderId: String,
    val paymentId: String,
    val gatewayOrderId: String?,
    val approvedByAdminEmail: String,
    val recipients: List<SplitRecipientInstruction>
)

@JsonClass(generateAdapter = true)
data class DisburseEscrowSplitResponse(
    val disbursed: Boolean,
    val batchTransferId: String? = null,
    val message: String? = null
)

interface PaymentBackendApi {
    @POST("payments/create-order")
    suspend fun createOrder(
        @Header("Authorization") bearerToken: String,
        @Body request: CreateGatewayOrderRequest
    ): CreateGatewayOrderResponse

    @POST("payments/verify")
    suspend fun verifyPayment(
        @Header("Authorization") bearerToken: String,
        @Body request: VerifyPaymentRequest
    ): VerifyPaymentResponse

    @POST("payouts/disburse-split")
    suspend fun disburseEscrowSplit(
        @Header("Authorization") bearerToken: String,
        @Body request: DisburseEscrowSplitRequest
    ): DisburseEscrowSplitResponse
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

data class EscrowSplitPayoutOutcome(
    val gatewayTransferId: String?,
    val liveGatewayDisbursed: Boolean,
    val note: String
)

/**
 * Honest 4-party Razorpay Payment & Escrow Split Gateway boundary:
 * Consumer -> VAYALX Administration Escrow -> Split Payout to Farmer & Delivery Partner.
 * - NEVER embeds Razorpay Secret Key in the Android APK.
 * - NEVER persists raw card numbers or CVV codes.
 * - NEVER simulates or marks a payment as VERIFIED_PAID from consumer client code.
 * - Clearly surfaces missing Secrets Panel configuration when credentials/backend are absent.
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

    suspend fun initiateServerOrder(
        vayalxOrderId: String,
        grandTotalInr: Double,
        paymentDetails: CustomerCheckoutPaymentDetails? = null
    ): PaymentInitiationOutcome {
        val config = checkConfiguration()
        val safeSummary = paymentDetails?.toSafeMaskedSummary() ?: "Escrow Payment"
        val methodApi = paymentDetails?.method?.apiValue ?: "UPI"

        if (!config.isFullyConfigured) {
            return PaymentInitiationOutcome(
                recordedStatus = PaymentStatus.AWAITING_GATEWAY_CONFIG,
                gatewayOrderId = null,
                checkoutUrl = null,
                note = "Method: $safeSummary. Configure ${config.missingItemsDescription} in AI Studio Secrets Panel for live Razorpay settlement. Held in Admin Escrow."
            )
        }

        return try {
            val api = buildApi()
            val response = api.createOrder(
                bearerToken = currentBearerToken(),
                request = CreateGatewayOrderRequest(
                    vayalxOrderId = vayalxOrderId,
                    amountInPaise = (grandTotalInr * 100).toLong(),
                    paymentMethod = methodApi,
                    payerInstrumentSummary = safeSummary,
                    billingPhone = paymentDetails?.billingPhone?.trim().orEmpty(),
                    billingEmail = paymentDetails?.billingEmail?.trim().orEmpty()
                )
            )
            PaymentInitiationOutcome(
                recordedStatus = PaymentStatus.AWAITING_VERIFICATION,
                gatewayOrderId = response.razorpayOrderId,
                checkoutUrl = response.checkoutUrl,
                note = "Razorpay order ${response.razorpayOrderId} ($safeSummary) created. Held in Admin Escrow awaiting verification & split approval."
            )
        } catch (e: Exception) {
            PaymentInitiationOutcome(
                recordedStatus = PaymentStatus.AWAITING_VERIFICATION,
                gatewayOrderId = null,
                checkoutUrl = null,
                note = "Method: $safeSummary. Payment backend unreachable (${e.localizedMessage ?: "network error"}). Marked AWAITING_VERIFICATION in Admin Escrow."
            )
        }
    }

    suspend fun disburseEscrowSplitPayout(
        vayalxOrderId: String,
        paymentId: String,
        gatewayOrderId: String?,
        adminEmail: String,
        recipients: List<SplitRecipientInstruction>
    ): EscrowSplitPayoutOutcome {
        val config = checkConfiguration()
        if (!config.isFullyConfigured) {
            return EscrowSplitPayoutOutcome(
                gatewayTransferId = null,
                liveGatewayDisbursed = false,
                note = "Admin-approved Escrow Split recorded in ledger (configure ${config.missingItemsDescription} for automated RazorpayX bank transfer)."
            )
        }
        return try {
            val api = buildApi()
            val res = api.disburseEscrowSplit(
                bearerToken = currentBearerToken(),
                request = DisburseEscrowSplitRequest(
                    vayalxOrderId = vayalxOrderId,
                    paymentId = paymentId,
                    gatewayOrderId = gatewayOrderId,
                    approvedByAdminEmail = adminEmail,
                    recipients = recipients
                )
            )
            EscrowSplitPayoutOutcome(
                gatewayTransferId = res.batchTransferId,
                liveGatewayDisbursed = res.disbursed,
                note = res.message ?: "RazorpayX split transfer ${res.batchTransferId ?: ""} dispatched to verified Farmer & Delivery Partner accounts."
            )
        } catch (e: Exception) {
            EscrowSplitPayoutOutcome(
                gatewayTransferId = null,
                liveGatewayDisbursed = false,
                note = "Admin-approved split recorded; automated gateway payout retry needed (${e.localizedMessage ?: "backend unreachable"})."
            )
        }
    }
}
