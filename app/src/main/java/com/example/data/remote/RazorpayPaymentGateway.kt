package com.example.data.remote

import com.example.BuildConfig
import com.example.domain.model.PaymentStatus
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.Body
import retrofit2.http.POST
import java.util.concurrent.TimeUnit

@JsonClass(generateAdapter = true)
data class CreateGatewayOrderRequest(
    val vayalxOrderId: String,
    val amountInPaise: Long,
    val currency: String = "INR"
)

@JsonClass(generateAdapter = true)
data class CreateGatewayOrderResponse(
    val razorpayOrderId: String,
    val status: String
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

interface PaymentBackendApi {
    @POST("payments/create-order")
    suspend fun createOrder(@Body request: CreateGatewayOrderRequest): CreateGatewayOrderResponse

    @POST("payments/verify")
    suspend fun verifyPayment(@Body request: VerifyPaymentRequest): VerifyPaymentResponse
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
    val note: String
)

/**
 * Honest Razorpay payment integration boundary.
 * - NEVER embeds Razorpay Secret Key in the Android APK.
 * - NEVER simulates or marks a payment as VERIFIED_PAID from client code.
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

    suspend fun initiateServerOrder(
        vayalxOrderId: String,
        grandTotalInr: Double
    ): PaymentInitiationOutcome {
        val config = checkConfiguration()
        if (!config.isFullyConfigured) {
            return PaymentInitiationOutcome(
                recordedStatus = PaymentStatus.AWAITING_GATEWAY_CONFIG,
                gatewayOrderId = null,
                note = "Razorpay live settlement requires configuring ${config.missingItemsDescription} in AI Studio Secrets Panel. Order logged transparently without simulated payment."
            )
        }

        return try {
            val normalizedBase = if (backendUrl.endsWith("/")) backendUrl else "$backendUrl/"
            val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
            val api = Retrofit.Builder()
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

            val response = api.createOrder(
                CreateGatewayOrderRequest(
                    vayalxOrderId = vayalxOrderId,
                    amountInPaise = (grandTotalInr * 100).toLong()
                )
            )
            PaymentInitiationOutcome(
                recordedStatus = PaymentStatus.AWAITING_VERIFICATION,
                gatewayOrderId = response.razorpayOrderId,
                note = "Razorpay server order ${response.razorpayOrderId} created. Final status awaits server webhook/HMAC verification."
            )
        } catch (e: Exception) {
            PaymentInitiationOutcome(
                recordedStatus = PaymentStatus.AWAITING_VERIFICATION,
                gatewayOrderId = null,
                note = "Payment backend unreachable (${e.localizedMessage ?: "network error"}). Marked AWAITING_VERIFICATION; never auto-approved."
            )
        }
    }
}
