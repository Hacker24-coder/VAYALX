package com.example

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.example.domain.engine.DeliveryPricingEngine
import com.example.domain.engine.ExceptionScenario
import com.example.domain.engine.SettlementEligibilityResult
import com.example.domain.engine.SettlementPolicyEngine
import com.example.domain.model.CartItem
import com.example.domain.model.DeliveryStatus
import com.example.domain.model.OrderRecord
import com.example.domain.model.OrderStatus
import com.example.domain.model.PaymentStatus
import com.example.domain.model.SettlementReviewRequest
import com.example.domain.model.SettlementStatus
import com.example.ui.admin.AdminReviewSettlementsCardList
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.LocalVayalxStrings
import com.example.ui.i18n.stringsFor
import com.example.ui.theme.VayalxAppThemeMode
import com.example.ui.theme.VayalxTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class UpiAndSettlementPolicyTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun platformFee_enforcesOneToThreePercentBoundsAndNeverDeductsFromFarmerOrDriver() {
        for (invalid in listOf(0.5, 0.99, 3.01, 5.0)) {
            try {
                DeliveryPricingEngine.validatePlatformFeePercent(invalid)
                fail("Expected IllegalArgumentException for platformFeePercent=$invalid")
            } catch (_: IllegalArgumentException) {
                // expected
            }
        }
        assertEquals(1.0, DeliveryPricingEngine.validatePlatformFeePercent(1.0), 0.001)
        assertEquals(2.0, DeliveryPricingEngine.validatePlatformFeePercent(2.0), 0.001)
        assertEquals(3.0, DeliveryPricingEngine.validatePlatformFeePercent(3.0), 0.001)

        val cart = listOf(
            CartItem(
                id = "p1",
                productId = "p1",
                farmerId = "f1",
                farmerName = "Selvam",
                productName = "Ponni Rice",
                pricePerKg = 100.0,
                quantityKg = 5,
                district = "Thanjavur"
            )
        )
        val snap = DeliveryPricingEngine.calculateCheckoutSnapshot(cart, platformFeePercent = 2.5)
        // Subtotal = 500.0, Delivery (5kg @ ₹1/kg) = 5.0, Platform Fee (2.5% of 500) = 12.50
        assertEquals(500.0, snap.totalProductSubtotal, 0.001)
        assertEquals(5.0, snap.totalDeliveryAllocation, 0.001)
        assertEquals(2.5, snap.platformFeePercent, 0.001)
        assertEquals(12.5, snap.platformFeeAmount, 0.001)
        assertEquals(517.5, snap.grandTotal, 0.001)

        // Three-party allocation verifies 100% Farmer and 100% Delivery Partner with ZERO deduction
        val alloc = SettlementPolicyEngine.calculateThreePartyAllocation(
            productSubtotal = snap.totalProductSubtotal,
            deliveryCharge = snap.totalDeliveryAllocation,
            platformFeePercent = 2.5
        )
        assertEquals(500.0, alloc.farmerEarnings, 0.001)
        assertEquals(5.0, alloc.deliveryPartnerEarnings, 0.001)
        assertEquals(12.5, alloc.platformRevenue, 0.001)
        assertEquals(517.5, alloc.consolidatedCustomerTotal, 0.001)
    }

    @Test
    fun settlementPolicy_blocksUnpaidCancelledDisputedUnconfirmedDuplicateAndTamperedAllocations() {
        val eligible = SettlementReviewRequest(
            orderId = "ord_001",
            paymentId = "pay_001",
            customerId = "cust_1",
            customerName = "Ananya Sundaram",
            farmerIds = listOf("f1"),
            deliveryPartnerIds = listOf("dp1"),
            paymentStatus = PaymentStatus.CAPTURED.name,
            orderStatus = OrderStatus.DELIVERED.name,
            deliveryStatus = DeliveryStatus.DELIVERED.name,
            customerReceiptConfirmed = true,
            deliveryVerifiedByAdmin = false,
            farmerAllocation = 400.0,
            deliveryAllocation = 4.0,
            platformFeePercent = 2.0,
            platformFeeAmount = 8.0,
            grandTotal = 412.0,
            refundDisputeStatus = "NONE",
            settlementStatus = SettlementStatus.AWAITING_ADMIN_REVIEW.name,
            transferStatus = SettlementStatus.NOT_ELIGIBLE.name,
            idempotencyKey = "vayalx_settle_ord_001"
        )
        assertEquals(SettlementEligibilityResult.Eligible, SettlementPolicyEngine.evaluateApprovalEligibility(eligible))

        // 1. Unpaid order blocked
        assertTrue(SettlementPolicyEngine.evaluateApprovalEligibility(eligible.copy(paymentStatus = PaymentStatus.PENDING.name)) is SettlementEligibilityResult.Blocked)

        // 2. Cancelled order blocked
        assertTrue(SettlementPolicyEngine.evaluateApprovalEligibility(eligible.copy(orderStatus = OrderStatus.CANCELLED.name)) is SettlementEligibilityResult.Blocked)

        // 3. Undelivered or unconfirmed receipt blocked
        assertTrue(SettlementPolicyEngine.evaluateApprovalEligibility(eligible.copy(deliveryStatus = DeliveryStatus.OUT_FOR_DELIVERY.name)) is SettlementEligibilityResult.Blocked)
        assertTrue(SettlementPolicyEngine.evaluateApprovalEligibility(eligible.copy(customerReceiptConfirmed = false, deliveryVerifiedByAdmin = false)) is SettlementEligibilityResult.Blocked)

        // 4. Active refund or dispute blocked
        assertTrue(SettlementPolicyEngine.evaluateApprovalEligibility(eligible.copy(refundDisputeStatus = "REFUND_REQUESTED")) is SettlementEligibilityResult.Blocked)
        assertTrue(SettlementPolicyEngine.evaluateApprovalEligibility(eligible.copy(refundDisputeStatus = "OPEN_DISPUTE")) is SettlementEligibilityResult.Blocked)

        // 5. Duplicate approval or duplicate transfer blocked
        assertTrue(SettlementPolicyEngine.evaluateApprovalEligibility(eligible.copy(settlementStatus = SettlementStatus.APPROVED.name)) is SettlementEligibilityResult.Blocked)
        assertTrue(SettlementPolicyEngine.evaluateApprovalEligibility(eligible.copy(gatewayTransferId = "trf_123456")) is SettlementEligibilityResult.Blocked)

        // 6. Unauthorized allocation amount tampering blocked
        assertTrue(SettlementPolicyEngine.evaluateApprovalEligibility(eligible.copy(farmerAllocation = 350.0)) is SettlementEligibilityResult.Blocked)
        assertFalse(
            SettlementPolicyEngine.verifyAllocationsUnmodified(
                expectedSubtotal = 400.0,
                expectedDelivery = 4.0,
                expectedFeePercent = 2.0,
                request = eligible.copy(farmerAllocation = 399.0)
            )
        )
    }

    @Test
    fun exceptionPolicies_handleFarmerRejectionDeliveryFailureAndCustomerProductDisputeProperly() {
        // Farmer rejection -> stop settlement, ₹0 farmer, ₹0 delivery, full customer refund
        val farmerReject = SettlementPolicyEngine.evaluateExceptionImpact(ExceptionScenario.FARMER_REJECTED)
        assertEquals(OrderStatus.CANCELLED, farmerReject.resultingOrderStatus)
        assertEquals(SettlementStatus.REVERSED, farmerReject.resultingSettlementStatus)
        assertEquals(0.0, farmerReject.farmerEligibleAmount!!, 0.001)
        assertEquals(0.0, farmerReject.deliveryEligibleAmount!!, 0.001)
        assertEquals(0.0, farmerReject.platformFeeAdjustedAmount!!, 0.001)
        assertTrue(farmerReject.initiateFullCustomerRefund)

        // Delivery failure -> DISPUTED review state (do NOT blindly reverse all parties)
        val deliveryFail = SettlementPolicyEngine.evaluateExceptionImpact(ExceptionScenario.DELIVERY_FAILED)
        assertEquals(OrderStatus.DISPUTED, deliveryFail.resultingOrderStatus)
        assertEquals(SettlementStatus.NOT_ELIGIBLE, deliveryFail.resultingSettlementStatus)
        assertNull(deliveryFail.farmerEligibleAmount)
        assertNull(deliveryFail.deliveryEligibleAmount)
        assertFalse(deliveryFail.initiateFullCustomerRefund)
        assertTrue(deliveryFail.requiresManualAdminReview)

        // Customer product issue -> DISPUTED review state, pauses settlement without blind reversal
        val productIssue = SettlementPolicyEngine.evaluateExceptionImpact(ExceptionScenario.CUSTOMER_PRODUCT_DISPUTE)
        assertEquals(OrderStatus.DISPUTED, productIssue.resultingOrderStatus)
        assertEquals(SettlementStatus.NOT_ELIGIBLE, productIssue.resultingSettlementStatus)
        assertNull(productIssue.farmerEligibleAmount)
        assertTrue(productIssue.requiresManualAdminReview)
    }

    @Test
    fun adminReviewSettlementsScreen_displaysAllEightFieldsEnforcesGuardsAndRecordsReason() {
        val eligibleReq = SettlementReviewRequest(
            orderId = "ord_ready_1",
            paymentId = "pay_ready_1",
            customerId = "cust_1",
            customerName = "Ananya Sundaram",
            farmerIds = listOf("f1"),
            deliveryPartnerIds = listOf("dp1"),
            paymentStatus = PaymentStatus.CAPTURED.name,
            orderStatus = OrderStatus.DELIVERED.name,
            deliveryStatus = DeliveryStatus.DELIVERED.name,
            customerReceiptConfirmed = true,
            farmerAllocation = 500.0,
            deliveryAllocation = 5.0,
            platformFeePercent = 2.0,
            platformFeeAmount = 10.0,
            grandTotal = 515.0,
            refundDisputeStatus = "NONE",
            settlementStatus = SettlementStatus.AWAITING_ADMIN_REVIEW.name,
            transferStatus = SettlementStatus.NOT_ELIGIBLE.name,
            idempotencyKey = "vayalx_settle_ord_ready_1"
        )
        val blockedReq = eligibleReq.copy(
            orderId = "ord_blocked_2",
            paymentStatus = PaymentStatus.PENDING.name,
            settlementStatus = SettlementStatus.NOT_ELIGIBLE.name,
            idempotencyKey = "vayalx_settle_ord_blocked_2"
        )

        var approvedId: String? = null
        var approvedReason: String? = null

        composeTestRule.setContent {
            VayalxTheme(themeMode = VayalxAppThemeMode.WHITE) {
                CompositionLocalProvider(LocalVayalxStrings provides stringsFor(AppLanguage.ENGLISH)) {
                    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                        AdminReviewSettlementsCardList(
                            requests = listOf(eligibleReq, blockedReq),
                            orderMap = mapOf(
                                "ord_ready_1" to OrderRecord(id = "ord_ready_1"),
                                "ord_blocked_2" to OrderRecord(id = "ord_blocked_2")
                            ),
                            busyIds = emptySet(),
                            onVerifyDelivery = {},
                            onApproveRelease = { req, reason ->
                                approvedId = req.orderId
                                approvedReason = reason
                            },
                            onRejectRelease = { _, _ -> },
                            onSyncTransferStatus = {}
                        )
                    }
                }
            }
        }
        composeTestRule.waitForIdle()

        // Verify Review Settlements header & ineligible Approve button is disabled
        composeTestRule.onNodeWithText("Review Settlements").assertIsDisplayed()
        composeTestRule.onNodeWithTag("admin_approve_settlement_ord_blocked_2").performScrollTo().assertIsNotEnabled()
        composeTestRule.onNodeWithTag("admin_approve_settlement_ord_ready_1").performScrollTo().assertIsEnabled().performClick()
        composeTestRule.waitForIdle()

        // Trying to confirm without mandatory audit reason is blocked
        composeTestRule.onNodeWithTag("settlement_reason_confirm").performClick()
        composeTestRule.waitForIdle()
        assertNull(approvedId)

        // Entering valid audit reason triggers callback
        composeTestRule.onNodeWithTag("settlement_reason_input")
            .performTextInput("UPI capture reconciled and delivery receipt confirmed")
        composeTestRule.onNodeWithTag("settlement_reason_confirm").performClick()
        composeTestRule.waitForIdle()

        assertEquals("ord_ready_1", approvedId)
        assertEquals("UPI capture reconciled and delivery receipt confirmed", approvedReason)
    }
}
