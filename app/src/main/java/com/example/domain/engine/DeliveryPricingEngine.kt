package com.example.domain.engine

import com.example.domain.model.CartItem
import kotlin.math.roundToLong

data class FarmerPricingGroup(
    val farmerId: String,
    val farmerName: String,
    val district: String,
    val items: List<CartItem>,
    val totalKg: Int,
    val appliedRatePerKg: Double,
    val deliveryAllocation: Double,
    val productSubtotal: Double,
    val platformFeePercent: Double = DeliveryPricingEngine.DEFAULT_PLATFORM_FEE_PERCENT,
    val platformFeeAmount: Double = DeliveryPricingEngine.calculatePlatformFee(productSubtotal, platformFeePercent)
) {
    /** Farmers always receive 100% of their product subtotal — platform fee is NEVER deducted from farmers. */
    val farmerPayoutAmount: Double get() = productSubtotal

    /** Delivery partners always receive 100% of the delivery allocation — platform fee is NEVER deducted from delivery partners. */
    val deliveryPartnerPayoutAmount: Double get() = deliveryAllocation

    /** Consolidated customer total for this farmer group = Product Subtotal + Delivery Allocation + VAYALX Platform Fee. */
    val groupTotalPayable: Double get() = roundCurrency(productSubtotal + deliveryAllocation + platformFeeAmount)
}

data class CheckoutPricingSnapshot(
    val farmerGroups: List<FarmerPricingGroup>,
    val totalKg: Int,
    val totalProductSubtotal: Double,
    val totalDeliveryAllocation: Double,
    val platformFeePercent: Double,
    val platformFeeAmount: Double,
    val grandTotal: Double
)

sealed class QuantityValidationResult {
    data class Valid(val kg: Int) : QuantityValidationResult()
    data class Invalid(val reason: String) : QuantityValidationResult()
}

/**
 * Centralized VAYALX Three-Party Delivery & Platform Fee Pricing Engine.
 *
 * Policy Rules:
 * - Only whole-kilogram quantities >= 1 kg are allowed. Decimal quantities are rejected.
 * - Calculate delivery allocation independently for each farmer's product group:
 *     1–3 kg  -> ₹0.50 / kg
 *     4–5 kg  -> ₹1.00 / kg
 *     6+ kg   -> ₹1.50 / kg
 * - VAYALX Platform Fee is configurable strictly between 1.0% and 3.0% of the product subtotal.
 * - Customer pays one consolidated UPI amount: Product Subtotal + Delivery Charge + VAYALX Platform Fee.
 * - Three-party allocation:
 *     1. Farmer Earnings           = 100% of Product Subtotal (ZERO platform fee deduction)
 *     2. Delivery Partner Earnings = 100% of Delivery Charge  (ZERO platform fee deduction)
 *     3. VAYALX Platform Revenue   = Platform Fee (1%–3% of Product Subtotal)
 */
object DeliveryPricingEngine {

    const val MIN_PLATFORM_FEE_PERCENT: Double = 1.0
    const val MAX_PLATFORM_FEE_PERCENT: Double = 3.0
    const val DEFAULT_PLATFORM_FEE_PERCENT: Double = 2.0

    fun validatePlatformFeePercent(platformFeePercent: Double): Double {
        require(platformFeePercent.isFinite()) { "Platform fee percentage must be a finite number." }
        require(platformFeePercent in MIN_PLATFORM_FEE_PERCENT..MAX_PLATFORM_FEE_PERCENT) {
            "VAYALX Platform Fee must be configured between $MIN_PLATFORM_FEE_PERCENT% and $MAX_PLATFORM_FEE_PERCENT% (got $platformFeePercent%)."
        }
        return roundCurrency(platformFeePercent)
    }

    fun calculatePlatformFee(
        productSubtotal: Double,
        platformFeePercent: Double = DEFAULT_PLATFORM_FEE_PERCENT
    ): Double {
        require(productSubtotal >= 0.0) { "Product subtotal cannot be negative." }
        val validPercent = validatePlatformFeePercent(platformFeePercent)
        return roundCurrency(productSubtotal * (validPercent / 100.0))
    }

    fun validateWholeKgInput(rawInput: String): QuantityValidationResult {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            return QuantityValidationResult.Invalid("Quantity is required (minimum 1 kg).")
        }
        if (trimmed.contains('.') || trimmed.contains(',')) {
            return QuantityValidationResult.Invalid("Only whole-kilogram quantities are permitted. Decimal quantities are not allowed.")
        }
        val parsed = trimmed.toIntOrNull()
            ?: return QuantityValidationResult.Invalid("Enter a valid whole number in kilograms.")
        if (parsed < 1) {
            return QuantityValidationResult.Invalid("Minimum order quantity is 1 kg.")
        }
        return QuantityValidationResult.Valid(parsed)
    }

    fun ratePerKgForFarmerQuantity(totalKgFromSingleFarmer: Int): Double {
        require(totalKgFromSingleFarmer >= 1) { "Quantity from a farmer must be at least 1 kg." }
        return when {
            totalKgFromSingleFarmer <= 3 -> 0.50
            totalKgFromSingleFarmer <= 5 -> 1.00
            else -> 1.50
        }
    }

    fun calculateFarmerDeliveryAllocation(totalKgFromSingleFarmer: Int): Double {
        val rate = ratePerKgForFarmerQuantity(totalKgFromSingleFarmer)
        return roundCurrency(totalKgFromSingleFarmer * rate)
    }

    fun calculateCheckoutSnapshot(
        cartItems: List<CartItem>,
        platformFeePercent: Double = DEFAULT_PLATFORM_FEE_PERCENT
    ): CheckoutPricingSnapshot {
        require(cartItems.isNotEmpty()) { "Cart cannot be empty." }
        val validatedFeePercent = validatePlatformFeePercent(platformFeePercent)
        cartItems.forEach { item ->
            require(item.quantityKg >= 1) { "Each cart item must have quantityKg >= 1 (got ${item.quantityKg})." }
            require(item.pricePerKg > 0.0) { "Product price per kg must be > 0." }
        }

        val groups = cartItems
            .groupBy { it.farmerId }
            .entries
            .sortedBy { it.value.first().farmerName }
            .map { (farmerId, farmerItems) ->
                val farmerKg = farmerItems.sumOf { it.quantityKg }
                val appliedRate = ratePerKgForFarmerQuantity(farmerKg)
                val deliveryAllocation = roundCurrency(farmerKg * appliedRate)
                val productSubtotal = roundCurrency(farmerItems.sumOf { it.pricePerKg * it.quantityKg })
                val groupPlatformFee = calculatePlatformFee(productSubtotal, validatedFeePercent)
                val first = farmerItems.first()
                FarmerPricingGroup(
                    farmerId = farmerId,
                    farmerName = first.farmerName,
                    district = first.district,
                    items = farmerItems,
                    totalKg = farmerKg,
                    appliedRatePerKg = appliedRate,
                    deliveryAllocation = deliveryAllocation,
                    productSubtotal = productSubtotal,
                    platformFeePercent = validatedFeePercent,
                    platformFeeAmount = groupPlatformFee
                )
            }

        val totalKg = groups.sumOf { it.totalKg }
        val totalSubtotal = roundCurrency(groups.sumOf { it.productSubtotal })
        val totalDelivery = roundCurrency(groups.sumOf { it.deliveryAllocation })
        val totalPlatformFee = roundCurrency(groups.sumOf { it.platformFeeAmount })
        val grandTotal = roundCurrency(totalSubtotal + totalDelivery + totalPlatformFee)

        return CheckoutPricingSnapshot(
            farmerGroups = groups,
            totalKg = totalKg,
            totalProductSubtotal = totalSubtotal,
            totalDeliveryAllocation = totalDelivery,
            platformFeePercent = validatedFeePercent,
            platformFeeAmount = totalPlatformFee,
            grandTotal = grandTotal
        )
    }
}

fun roundCurrency(value: Double): Double = (value * 100.0).roundToLong() / 100.0
