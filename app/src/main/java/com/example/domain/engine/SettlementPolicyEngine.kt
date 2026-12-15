package com.example.domain.engine

import com.example.domain.model.DeliveryStatus
import com.example.domain.model.OrderStatus
import com.example.domain.model.PaymentStatus
import com.example.domain.model.SettlementReviewRequest
import com.example.domain.model.SettlementStatus

/**
 * Three separate financial allocations calculated from verified order totals.
 * Invariants:
 *  - Farmer always receives 100% of productSubtotal (platform fee NEVER deducted).
 *  - Delivery Partner always receives 100% of deliveryCharge (platform fee NEVER deducted).
 *  - VAYALX receives platformRevenue (1% to 3% of productSubtotal).
 *  - consolidatedCustomerTotal == farmerEarnings + deliveryPartnerEarnings + platformRevenue.
 */
data class ThreePartyAllocation(
    val farmerEarnings: Double,
    val deliveryPartnerEarnings: Double,
    val platformFeePercent: Double,
    val platformRevenue: Double,
    val consolidatedCustomerTotal: Double
)

sealed class SettlementEligibilityResult {
    data object Eligible : SettlementEligibilityResult()
    data class Blocked(val reasons: List<String>) : SettlementEligibilityResult() {
        val summary: String get() = reasons.joinToString(" • ")
    }
}

enum class ExceptionScenario {
    FARMER_REJECTED,
    DELIVERY_FAILED,
    CUSTOMER_PRODUCT_DISPUTE
}

data class ExceptionImpactPolicy(
    val resultingOrderStatus: OrderStatus,
    val resultingSettlementStatus: SettlementStatus,
    val resultingDisputeStatus: String,
    val farmerEligibleAmount: Double?,
    val deliveryEligibleAmount: Double?,
    val platformFeeAdjustedAmount: Double?,
    val initiateFullCustomerRefund: Boolean,
    val requiresManualAdminReview: Boolean,
    val policySummary: String
)

/**
 * VAYALX Controlled Settlement & Financial Validation Policy Engine.
 *
 * Enforces:
 * - Separate tracking of PaymentStatus, OrderStatus, DeliveryStatus, and SettlementStatus.
 * - No automatic settlement release upon customer UPI payment capture.
 * - Strict anti-fraud guards before administrator settlement approval and transfer initiation:
 *   * Prevents duplicate approvals and duplicate transfers.
 *   * Prevents transfers for unpaid orders (requires CAPTURED).
 *   * Prevents transfers for cancelled or disputed orders.
 *   * Prevents transfers conflicting with an active refund or open dispute.
 *   * Prevents transfers before delivery completion & receipt confirmation.
 *   * Prevents unauthorized mutation of calculated allocation amounts.
 *   * Requires a recorded administrator decision reason for both approval and rejection.
 */
object SettlementPolicyEngine {

    private val ACTIVE_REFUND_OR_DISPUTE_STATUSES = setOf(
        "OPEN", "OPEN_DISPUTE", "UNDER_REVIEW",
        "REQUESTED", "REFUND_REQUESTED",
        "APPROVED", "REFUND_APPROVED",
        "PROCESSED", "REFUND_PROCESSED"
    )

    fun calculateThreePartyAllocation(
        productSubtotal: Double,
        deliveryCharge: Double,
        platformFeePercent: Double
    ): ThreePartyAllocation {
        require(productSubtotal >= 0.0 && productSubtotal.isFinite()) {
            "Product subtotal must be non-negative."
        }
        require(deliveryCharge >= 0.0 && deliveryCharge.isFinite()) {
            "Delivery charge must be non-negative."
        }
        val validatedPercent = DeliveryPricingEngine.validatePlatformFeePercent(platformFeePercent)
        val farmerEarnings = roundCurrency(productSubtotal)
        val deliveryEarnings = roundCurrency(deliveryCharge)
        val platformRevenue = DeliveryPricingEngine.calculatePlatformFee(farmerEarnings, validatedPercent)
        val total = roundCurrency(farmerEarnings + deliveryEarnings + platformRevenue)

        return ThreePartyAllocation(
            farmerEarnings = farmerEarnings,
            deliveryPartnerEarnings = deliveryEarnings,
            platformFeePercent = validatedPercent,
            platformRevenue = platformRevenue,
            consolidatedCustomerTotal = total
        )
    }

    fun validateAdminDecisionReason(reason: String): String? {
        val trimmed = reason.trim()
        return when {
            trimmed.length < 5 -> "Please record a clear reason (minimum 5 characters) before submitting."
            trimmed.length > 300 -> "Decision reason must be 300 characters or fewer."
            else -> null
        }
    }

    fun verifyAllocationsUnmodified(
        expectedSubtotal: Double,
        expectedDelivery: Double,
        expectedFeePercent: Double,
        request: SettlementReviewRequest
    ): Boolean {
        val expected = calculateThreePartyAllocation(expectedSubtotal, expectedDelivery, expectedFeePercent)
        return kotlin.math.abs(request.farmerAllocation - expected.farmerEarnings) <= 0.01 &&
            kotlin.math.abs(request.deliveryAllocation - expected.deliveryPartnerEarnings) <= 0.01 &&
            kotlin.math.abs(request.platformFeeAmount - expected.platformRevenue) <= 0.01 &&
            kotlin.math.abs(request.grandTotal - expected.consolidatedCustomerTotal) <= 0.01
    }

    /**
     * Checks whether an order can move into AWAITING_ADMIN_REVIEW after delivery & receipt confirmation.
     */
    fun canEnterAdminReview(
        paymentStatus: PaymentStatus,
        orderStatus: OrderStatus,
        deliveryStatus: DeliveryStatus,
        receiptVerified: Boolean,
        refundDisputeStatus: String,
        currentSettlementStatus: SettlementStatus
    ): Boolean {
        if (currentSettlementStatus.isAlreadyApprovedOrDisbursing) return false
        if (paymentStatus != PaymentStatus.CAPTURED) return false
        if (orderStatus != OrderStatus.DELIVERED) return false
        if (deliveryStatus != DeliveryStatus.DELIVERED) return false
        if (!receiptVerified) return false
        if (hasActiveRefundOrDispute(refundDisputeStatus)) return false
        return true
    }

    /**
     * Full financial validation gate required before Administrator approval and provider transfer initiation.
     * Administrator approval can NEVER bypass these checks.
     */
    fun evaluateApprovalEligibility(
        request: SettlementReviewRequest,
        expectedSubtotal: Double? = null,
        expectedDelivery: Double? = null,
        expectedFeePercent: Double? = null
    ): SettlementEligibilityResult {
        val reasons = mutableListOf<String>()
        val payment = request.parsedPaymentStatus
        val order = request.parsedOrderStatus
        val delivery = request.parsedDeliveryStatus
        val settlement = request.parsedSettlementStatus
        val transfer = request.parsedTransferStatus

        // 1. Prevent duplicate approvals & duplicate transfers
        if (settlement.isAlreadyApprovedOrDisbursing || transfer.isAlreadyApprovedOrDisbursing) {
            reasons += "Duplicate blocked: settlement is already ${settlement.labelEn} (transfer: ${transfer.labelEn})."
        }
        if (!request.gatewayTransferId.isNullOrBlank()) {
            reasons += "Duplicate transfer blocked: gateway transfer ${request.gatewayTransferId} already exists."
        }

        // 2. Prevent transfers for unpaid orders
        if (payment != PaymentStatus.CAPTURED) {
            reasons += "Payment is ${payment.labelEn}; gateway must confirm CAPTURED before release."
        }

        // 3. Prevent transfers for cancelled or disputed orders
        if (order == OrderStatus.CANCELLED) {
            reasons += "Order is CANCELLED; settlement release is forbidden."
        }
        if (order == OrderStatus.DISPUTED) {
            reasons += "Order is DISPUTED; resolve dispute before considering settlement."
        }

        // 4. Prevent transfers before delivery completion & receipt confirmation
        if (order != OrderStatus.DELIVERED || delivery != DeliveryStatus.DELIVERED) {
            reasons += "Delivery is ${delivery.labelEn}; order must be DELIVERED first."
        }
        if (!request.isReceiptVerified) {
            reasons += "Customer receipt confirmation (or authorised delivery verification) is still pending."
        }

        // 5. Prevent transfers conflicting with an active refund or open dispute
        if (hasActiveRefundOrDispute(request.refundDisputeStatus)) {
            reasons += "Active refund/dispute (${request.refundDisputeStatus}) blocks settlement release."
        }

        // 6. Verify settlement is in the reviewable state
        if (settlement != SettlementStatus.AWAITING_ADMIN_REVIEW && settlement != SettlementStatus.FAILED) {
            if (!settlement.isAlreadyApprovedOrDisbursing) {
                reasons += "Settlement status is ${settlement.labelEn}; must be Awaiting Admin Review."
            }
        }

        // 7. Prevent unauthorized allocation changes
        if (expectedSubtotal != null && expectedDelivery != null && expectedFeePercent != null) {
            val feeValid = expectedFeePercent in DeliveryPricingEngine.MIN_PLATFORM_FEE_PERCENT..DeliveryPricingEngine.MAX_PLATFORM_FEE_PERCENT
            if (!feeValid || !verifyAllocationsUnmodified(expectedSubtotal, expectedDelivery, expectedFeePercent, request)) {
                reasons += "Allocation integrity mismatch detected; settlement amounts cannot be modified."
            }
        } else {
            val expectedSum = roundCurrency(request.farmerAllocation + request.deliveryAllocation + request.platformFeeAmount)
            if (kotlin.math.abs(expectedSum - request.grandTotal) > 0.02 || request.grandTotal <= 0.0) {
                reasons += "Invalid allocation math (Farmer + Delivery + Platform Fee must equal Customer Total)."
            }
        }

        return if (reasons.isEmpty()) {
            SettlementEligibilityResult.Eligible
        } else {
            SettlementEligibilityResult.Blocked(reasons)
        }
    }

    fun hasActiveRefundOrDispute(refundDisputeStatus: String?): Boolean {
        val norm = refundDisputeStatus?.trim()?.uppercase().orEmpty()
        return norm in ACTIVE_REFUND_OR_DISPUTE_STATUSES
    }

    fun canTransitionSettlement(from: SettlementStatus, to: SettlementStatus): Boolean {
        if (from == to) return false
        return when (from) {
            SettlementStatus.NOT_ELIGIBLE -> to in setOf(
                SettlementStatus.AWAITING_ADMIN_REVIEW,
                SettlementStatus.REVERSED
            )
            SettlementStatus.AWAITING_ADMIN_REVIEW -> to in setOf(
                SettlementStatus.APPROVED,
                SettlementStatus.NOT_ELIGIBLE,
                SettlementStatus.REVERSED
            )
            SettlementStatus.APPROVED -> to in setOf(
                SettlementStatus.TRANSFER_INITIATED,
                SettlementStatus.TRANSFER_PENDING,
                SettlementStatus.FAILED,
                SettlementStatus.REVERSED
            )
            SettlementStatus.TRANSFER_INITIATED -> to in setOf(
                SettlementStatus.TRANSFER_PENDING,
                SettlementStatus.SETTLED,
                SettlementStatus.FAILED,
                SettlementStatus.REVERSED
            )
            SettlementStatus.TRANSFER_PENDING -> to in setOf(
                SettlementStatus.SETTLED,
                SettlementStatus.FAILED,
                SettlementStatus.REVERSED
            )
            SettlementStatus.FAILED -> to in setOf(
                SettlementStatus.AWAITING_ADMIN_REVIEW,
                SettlementStatus.TRANSFER_INITIATED,
                SettlementStatus.REVERSED
            )
            SettlementStatus.SETTLED -> to == SettlementStatus.REVERSED
            SettlementStatus.REVERSED -> false
        }
    }

    fun evaluateExceptionImpact(scenario: ExceptionScenario): ExceptionImpactPolicy = when (scenario) {
        ExceptionScenario.FARMER_REJECTED -> ExceptionImpactPolicy(
            resultingOrderStatus = OrderStatus.CANCELLED,
            resultingSettlementStatus = SettlementStatus.REVERSED,
            resultingDisputeStatus = "REFUND_REQUESTED",
            farmerEligibleAmount = 0.0,
            deliveryEligibleAmount = 0.0,
            platformFeeAdjustedAmount = 0.0,
            initiateFullCustomerRefund = true,
            requiresManualAdminReview = false,
            policySummary = "Farmer rejected unfulfilled order: settlement stopped, ₹0 paid to Farmer & Delivery Partner, platform fee adjusted to ₹0, full customer UPI refund initiated."
        )
        ExceptionScenario.DELIVERY_FAILED -> ExceptionImpactPolicy(
            resultingOrderStatus = OrderStatus.DISPUTED,
            resultingSettlementStatus = SettlementStatus.NOT_ELIGIBLE,
            resultingDisputeStatus = "OPEN_DISPUTE",
            farmerEligibleAmount = null, // Do NOT auto-reverse without checking reason & work completed
            deliveryEligibleAmount = null,
            platformFeeAdjustedAmount = null,
            initiateFullCustomerRefund = false,
            requiresManualAdminReview = true,
            policySummary = "Delivery failed: order moved to Disputed review state and settlement frozen. Administrator must verify work completed before any partial or full reversal."
        )
        ExceptionScenario.CUSTOMER_PRODUCT_DISPUTE -> ExceptionImpactPolicy(
            resultingOrderStatus = OrderStatus.DISPUTED,
            resultingSettlementStatus = SettlementStatus.NOT_ELIGIBLE,
            resultingDisputeStatus = "OPEN_DISPUTE",
            farmerEligibleAmount = null, // Do NOT auto-reverse every party without checking fault
            deliveryEligibleAmount = null,
            platformFeeAdjustedAmount = null,
            initiateFullCustomerRefund = false,
            requiresManualAdminReview = true,
            policySummary = "Customer reported a product issue: linked complaint and refund review created, settlement paused without automatically reversing delivery or farmer allocations."
        )
    }
}
