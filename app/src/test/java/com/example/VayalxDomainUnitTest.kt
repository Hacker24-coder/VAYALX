package com.example

import com.example.data.remote.RazorpayPaymentGateway
import com.example.domain.engine.CropRecommendationEngine
import com.example.domain.engine.CustomerCheckoutPaymentDetails
import com.example.domain.engine.DeliveryPricingEngine
import com.example.domain.engine.DeliveryWorkflowEngine
import com.example.domain.engine.PaymentMethodType
import com.example.domain.engine.QuantityValidationResult
import com.example.domain.engine.SoilType
import com.example.domain.engine.TamilNaduSeason
import com.example.domain.engine.WaterAvailability
import com.example.domain.model.CartItem
import com.example.domain.model.DeliveryStatus
import com.example.domain.model.FarmerGroupStatus
import com.example.domain.model.PaymentStatus
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VayalxDomainUnitTest {

    // ==================== 1. DELIVERY PRICING ENGINE SLABS ====================

    @Test
    fun `slab 1 to 3 kg applies Rs 0_50 per kg`() {
        assertEquals(0.50, DeliveryPricingEngine.ratePerKgForFarmerQuantity(1), 0.0001)
        assertEquals(0.50, DeliveryPricingEngine.calculateFarmerDeliveryAllocation(1), 0.0001)

        assertEquals(0.50, DeliveryPricingEngine.ratePerKgForFarmerQuantity(2), 0.0001)
        assertEquals(1.00, DeliveryPricingEngine.calculateFarmerDeliveryAllocation(2), 0.0001)

        assertEquals(0.50, DeliveryPricingEngine.ratePerKgForFarmerQuantity(3), 0.0001)
        assertEquals(1.50, DeliveryPricingEngine.calculateFarmerDeliveryAllocation(3), 0.0001)
    }

    @Test
    fun `slab 4 to 5 kg applies Rs 1_00 per kg`() {
        assertEquals(1.00, DeliveryPricingEngine.ratePerKgForFarmerQuantity(4), 0.0001)
        assertEquals(4.00, DeliveryPricingEngine.calculateFarmerDeliveryAllocation(4), 0.0001)

        assertEquals(1.00, DeliveryPricingEngine.ratePerKgForFarmerQuantity(5), 0.0001)
        assertEquals(5.00, DeliveryPricingEngine.calculateFarmerDeliveryAllocation(5), 0.0001)
    }

    @Test
    fun `slab 6 kg and above applies Rs 1_50 per kg`() {
        assertEquals(1.50, DeliveryPricingEngine.ratePerKgForFarmerQuantity(6), 0.0001)
        assertEquals(9.00, DeliveryPricingEngine.calculateFarmerDeliveryAllocation(6), 0.0001)

        assertEquals(1.50, DeliveryPricingEngine.ratePerKgForFarmerQuantity(10), 0.0001)
        assertEquals(15.00, DeliveryPricingEngine.calculateFarmerDeliveryAllocation(10), 0.0001)
    }

    @Test
    fun `whole kg validation strictly rejects decimals, zero, negative, and blank`() {
        assertTrue(DeliveryPricingEngine.validateWholeKgInput("") is QuantityValidationResult.Invalid)
        assertTrue(DeliveryPricingEngine.validateWholeKgInput("0") is QuantityValidationResult.Invalid)
        assertTrue(DeliveryPricingEngine.validateWholeKgInput("-3") is QuantityValidationResult.Invalid)
        assertTrue(DeliveryPricingEngine.validateWholeKgInput("0.5") is QuantityValidationResult.Invalid)
        assertTrue(DeliveryPricingEngine.validateWholeKgInput("1.5") is QuantityValidationResult.Invalid)
        assertTrue(DeliveryPricingEngine.validateWholeKgInput("2.0") is QuantityValidationResult.Invalid)
        assertTrue(DeliveryPricingEngine.validateWholeKgInput("abc") is QuantityValidationResult.Invalid)

        assertEquals(QuantityValidationResult.Valid(1), DeliveryPricingEngine.validateWholeKgInput("1"))
        assertEquals(QuantityValidationResult.Valid(6), DeliveryPricingEngine.validateWholeKgInput(" 6 "))
    }

    @Test
    fun `multi-farmer checkout calculates delivery independently per farmer and preserves 100 percent farmer subtotal`() {
        val cart = listOf(
            CartItem(
                id = "p1",
                productId = "p1",
                farmerId = "farmer_A",
                farmerName = "Selvam",
                productName = "Tomatoes",
                pricePerKg = 40.0,
                quantityKg = 2,
                district = "Thanjavur"
            ),
            CartItem(
                id = "p2",
                productId = "p2",
                farmerId = "farmer_B",
                farmerName = "Murugan",
                productName = "Onions",
                pricePerKg = 50.0,
                quantityKg = 2,
                district = "Madurai"
            )
        )

        val snapshot = DeliveryPricingEngine.calculateCheckoutSnapshot(cart)
        assertEquals(2, snapshot.farmerGroups.size)

        val groupA = snapshot.farmerGroups.first { it.farmerId == "farmer_A" }
        val groupB = snapshot.farmerGroups.first { it.farmerId == "farmer_B" }

        // Each farmer has 2 kg -> ₹0.50/kg = ₹1.00 each (Total delivery ₹2.00, NEVER combined as 4 kg = ₹4.00!)
        assertEquals(2, groupA.totalKg)
        assertEquals(0.50, groupA.appliedRatePerKg, 0.0001)
        assertEquals(1.00, groupA.deliveryAllocation, 0.0001)
        assertEquals(80.0, groupA.productSubtotal, 0.0001)
        assertEquals(80.0, groupA.farmerPayoutAmount, 0.0001)

        assertEquals(2, groupB.totalKg)
        assertEquals(0.50, groupB.appliedRatePerKg, 0.0001)
        assertEquals(1.00, groupB.deliveryAllocation, 0.0001)
        assertEquals(100.0, groupB.productSubtotal, 0.0001)
        assertEquals(100.0, groupB.farmerPayoutAmount, 0.0001)

        assertEquals(180.0, snapshot.totalProductSubtotal, 0.0001)
        assertEquals(2.00, snapshot.totalDeliveryAllocation, 0.0001)
        assertEquals(3.60, snapshot.platformFeeAmount, 0.0001)
        assertEquals(185.60, snapshot.grandTotal, 0.0001)
    }

    @Test
    fun `multiple items from same farmer combine within that farmer group only`() {
        val cart = listOf(
            CartItem(
                id = "p1",
                productId = "p1",
                farmerId = "farmer_A",
                farmerName = "Selvam",
                productName = "Ponni Rice",
                pricePerKg = 70.0,
                quantityKg = 3,
                district = "Thanjavur"
            ),
            CartItem(
                id = "p2",
                productId = "p2",
                farmerId = "farmer_A",
                farmerName = "Selvam",
                productName = "Black Gram",
                pricePerKg = 120.0,
                quantityKg = 3,
                district = "Thanjavur"
            )
        )

        val snapshot = DeliveryPricingEngine.calculateCheckoutSnapshot(cart)
        assertEquals(1, snapshot.farmerGroups.size)
        val group = snapshot.farmerGroups.first()
        assertEquals(6, group.totalKg)
        assertEquals(1.50, group.appliedRatePerKg, 0.0001)
        assertEquals(9.00, group.deliveryAllocation, 0.0001)
        assertEquals(570.0, group.productSubtotal, 0.0001)
        assertEquals(11.40, snapshot.platformFeeAmount, 0.0001)
        assertEquals(590.40, snapshot.grandTotal, 0.0001)
    }

    // ==================== 2. DELIVERY & FARMER WORKFLOW ENGINE ====================

    @Test
    fun `7-stage delivery pipeline enforces valid transitions and locks terminal states`() {
        assertEquals(7, DeliveryWorkflowEngine.activePipelineStages.size)
        assertTrue(DeliveryWorkflowEngine.canTransition(DeliveryStatus.WAITING_FOR_ASSIGNMENT, DeliveryStatus.ACCEPTED))
        assertTrue(DeliveryWorkflowEngine.canTransition(DeliveryStatus.ACCEPTED, DeliveryStatus.REACHED_FARMER))
        assertTrue(DeliveryWorkflowEngine.canTransition(DeliveryStatus.REACHED_FARMER, DeliveryStatus.PICKED_UP))
        assertTrue(DeliveryWorkflowEngine.canTransition(DeliveryStatus.PICKED_UP, DeliveryStatus.OUT_FOR_DELIVERY))
        assertTrue(DeliveryWorkflowEngine.canTransition(DeliveryStatus.OUT_FOR_DELIVERY, DeliveryStatus.DELIVERED))

        // Invalid skip or backward transition
        assertFalse(DeliveryWorkflowEngine.canTransition(DeliveryStatus.ACCEPTED, DeliveryStatus.DELIVERED))
        assertFalse(DeliveryWorkflowEngine.canTransition(DeliveryStatus.PICKED_UP, DeliveryStatus.REACHED_FARMER))

        // Terminal states strictly locked
        assertTrue(DeliveryStatus.DELIVERED.terminal)
        assertTrue(DeliveryStatus.FAILED.terminal)
        assertTrue(DeliveryStatus.CANCELLED.terminal)
        assertFalse(DeliveryWorkflowEngine.canTransition(DeliveryStatus.DELIVERED, DeliveryStatus.FAILED))
        assertFalse(DeliveryWorkflowEngine.canTransition(DeliveryStatus.FAILED, DeliveryStatus.DELIVERED))
    }

    @Test
    fun `farmer group transitions follow strict preparation workflow`() {
        assertTrue(DeliveryWorkflowEngine.canFarmerTransition(FarmerGroupStatus.PENDING, FarmerGroupStatus.ACCEPTED))
        assertTrue(DeliveryWorkflowEngine.canFarmerTransition(FarmerGroupStatus.PENDING, FarmerGroupStatus.REJECTED))
        assertTrue(DeliveryWorkflowEngine.canFarmerTransition(FarmerGroupStatus.ACCEPTED, FarmerGroupStatus.PREPARING))
        assertTrue(DeliveryWorkflowEngine.canFarmerTransition(FarmerGroupStatus.PREPARING, FarmerGroupStatus.READY_FOR_PICKUP))
        assertFalse(DeliveryWorkflowEngine.canFarmerTransition(FarmerGroupStatus.PENDING, FarmerGroupStatus.READY_FOR_PICKUP))
        assertFalse(DeliveryWorkflowEngine.canFarmerTransition(FarmerGroupStatus.REJECTED, FarmerGroupStatus.ACCEPTED))
    }

    // ==================== 3. EXPLAINABLE CROP ADVISORY ENGINE ====================

    @Test
    fun `crop recommendation engine explains soil, water, and weather factors and recommends paddy in alluvial canal conditions`() {
        val recommendations = CropRecommendationEngine.recommend(
            soil = SoilType.ALLUVIAL,
            season = TamilNaduSeason.KURUVAI,
            water = WaterAvailability.ABUNDANT_CANAL,
            temperatureC = 31.0,
            rainfallProbabilityPct = 65
        )
        assertTrue(recommendations.isNotEmpty())
        assertTrue(recommendations.first().cropNameEn.contains("Paddy", ignoreCase = true))
        assertTrue(recommendations.first().reasoning.isNotBlank())
        assertTrue(CropRecommendationEngine.DISCLAIMER_EN.contains("never guaranteed", ignoreCase = true))
        assertTrue(CropRecommendationEngine.DISCLAIMER_TA.isNotBlank())
    }

    @Test
    fun `crop recommendation engine prioritizes drought resilient millets under rainfed dry conditions`() {
        val recommendations = CropRecommendationEngine.recommend(
            soil = SoilType.RED,
            season = TamilNaduSeason.NAVARAI,
            water = WaterAvailability.RAINFED_LIMITED,
            temperatureC = 36.5,
            rainfallProbabilityPct = 10
        )
        assertTrue(recommendations.isNotEmpty())
        assertTrue(recommendations.take(2).any { it.cropNameEn.contains("Millet", ignoreCase = true) })
    }

    // ==================== 4. HONEST RAZORPAY GATEWAY BOUNDARY ====================

    @Test
    fun `unconfigured Razorpay gateway never fakes CAPTURED status`() = runBlocking {
        val gateway = RazorpayPaymentGateway(keyId = "YOUR_RAZORPAY_KEY_ID", backendUrl = "YOUR_PAYMENT_BACKEND_URL")
        assertFalse(gateway.checkConfiguration().isFullyConfigured)

        val outcome = gateway.initiateUpiGatewayOrder(
            vayalxOrderId = "ord_test_1",
            productSubtotalInr = 240.0,
            deliveryChargeInr = 5.0,
            platformFeeInr = 4.8,
            platformFeePercent = 2.0,
            grandTotalInr = 249.8,
            paymentDetails = CustomerCheckoutPaymentDetails(
                method = PaymentMethodType.UPI,
                upiId = "buyer@okicici",
                billingPhone = "9876543210",
                billingEmail = "buyer@vayalx.in"
            )
        )
        assertEquals(PaymentStatus.CREATED, outcome.recordedStatus)
        assertNotEquals(PaymentStatus.CAPTURED, outcome.recordedStatus)
    }

    // ==================== 5. QA REGRESSION EDGE CASES ====================

    @Test(expected = IllegalArgumentException::class)
    fun `empty cart snapshot calculation throws clear IllegalArgumentException`() {
        DeliveryPricingEngine.calculateCheckoutSnapshot(emptyList())
    }

    @Test
    fun `three farmers across all three delivery slabs compute independent allocations accurately`() {
        val cart = listOf(
            CartItem(id = "p1", productId = "p1", farmerId = "f1", farmerName = "Farmer 1", productName = "Brinjal", pricePerKg = 30.0, quantityKg = 1, district = "Thanjavur"),
            CartItem(id = "p2", productId = "p2", farmerId = "f2", farmerName = "Farmer 2", productName = "Carrots", pricePerKg = 60.0, quantityKg = 4, district = "Ooty"),
            CartItem(id = "p3", productId = "p3", farmerId = "f3", farmerName = "Farmer 3", productName = "Rice", pricePerKg = 80.0, quantityKg = 7, district = "Madurai")
        )
        val snapshot = DeliveryPricingEngine.calculateCheckoutSnapshot(cart)
        assertEquals(3, snapshot.farmerGroups.size)

        val f1 = snapshot.farmerGroups.first { it.farmerId == "f1" }
        val f2 = snapshot.farmerGroups.first { it.farmerId == "f2" }
        val f3 = snapshot.farmerGroups.first { it.farmerId == "f3" }

        // f1: 1 kg @ 0.50 = 0.50; f2: 4 kg @ 1.00 = 4.00; f3: 7 kg @ 1.50 = 10.50
        assertEquals(0.50, f1.deliveryAllocation, 0.0001)
        assertEquals(4.00, f2.deliveryAllocation, 0.0001)
        assertEquals(10.50, f3.deliveryAllocation, 0.0001)

        val expectedSubtotal = 30.0 + 240.0 + 560.0
        val expectedDelivery = 0.50 + 4.00 + 10.50
        val expectedPlatformFee = DeliveryPricingEngine.calculatePlatformFee(expectedSubtotal, 2.0)
        assertEquals(expectedSubtotal, snapshot.totalProductSubtotal, 0.0001)
        assertEquals(expectedDelivery, snapshot.totalDeliveryAllocation, 0.0001)
        assertEquals(expectedPlatformFee, snapshot.platformFeeAmount, 0.0001)
        assertEquals(expectedSubtotal + expectedDelivery + expectedPlatformFee, snapshot.grandTotal, 0.0001)
    }

    @Test
    fun `delivery nextPrimaryStatus advances linearly and stops at terminal states`() {
        assertEquals(DeliveryStatus.ACCEPTED, DeliveryWorkflowEngine.nextPrimaryStatus(DeliveryStatus.WAITING_FOR_ASSIGNMENT))
        assertEquals(DeliveryStatus.REACHED_FARMER, DeliveryWorkflowEngine.nextPrimaryStatus(DeliveryStatus.ACCEPTED))
        assertEquals(DeliveryStatus.PICKED_UP, DeliveryWorkflowEngine.nextPrimaryStatus(DeliveryStatus.REACHED_FARMER))
        assertEquals(DeliveryStatus.OUT_FOR_DELIVERY, DeliveryWorkflowEngine.nextPrimaryStatus(DeliveryStatus.PICKED_UP))
        assertEquals(DeliveryStatus.DELIVERED, DeliveryWorkflowEngine.nextPrimaryStatus(DeliveryStatus.OUT_FOR_DELIVERY))
        assertEquals(null, DeliveryWorkflowEngine.nextPrimaryStatus(DeliveryStatus.DELIVERED))
        assertEquals(null, DeliveryWorkflowEngine.nextPrimaryStatus(DeliveryStatus.FAILED))
        assertEquals(null, DeliveryWorkflowEngine.nextPrimaryStatus(DeliveryStatus.CANCELLED))
    }

    @Test
    fun `user account bank details completeness and verification status parsing`() {
        val incomplete = com.example.domain.model.UserAccount(
            userId = "f1",
            bankAccountHolderName = "Selvam",
            bankAccountNumber = "1234567890",
            bankIfscCode = "",
            bankName = "SBI"
        )
        assertFalse(incomplete.hasBankDetails)

        val complete = incomplete.copy(bankIfscCode = "SBIN0001234", bankVerificationStatus = "VERIFIED")
        assertTrue(complete.hasBankDetails)
        assertEquals(com.example.domain.model.VerificationStatus.VERIFIED, complete.parsedBankVerification)
    }
}
