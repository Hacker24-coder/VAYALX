package com.example.domain.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

const val BOOTSTRAPPED_ADMIN_EMAIL = "hsaravanan.mks2409@gmail.com"

val PRE_AUTHORIZED_ADMIN_EMAILS: List<String> = listOf(
    "Dhiyanesh.earth@gmail.com",
    "pasupathiraja2019@gmail.com",
    "hsaravanan.mks2409@gmail.com",
    "yashmahesh1804@gmail.com"
)

fun isPreAuthorizedAdminEmail(email: String?): Boolean =
    email != null && PRE_AUTHORIZED_ADMIN_EMAILS.any { it.equals(email.trim(), ignoreCase = true) }

enum class UserRole(val apiValue: String) {
    FARMER("FARMER"),
    CUSTOMER("CUSTOMER"),
    DELIVERY_PARTNER("DELIVERY_PARTNER"),
    ADMIN("ADMIN");

    companion object {
        fun fromString(raw: String?): UserRole? =
            entries.firstOrNull { it.apiValue.equals(raw, ignoreCase = true) }

        val publicRegistrationRoles: List<UserRole> = listOf(FARMER, CUSTOMER, DELIVERY_PARTNER)
    }
}

enum class VerificationStatus {
    PENDING, VERIFIED, REJECTED;

    companion object {
        fun fromString(raw: String?): VerificationStatus =
            entries.firstOrNull { it.name == raw } ?: PENDING
    }
}

enum class ProductCategory(val displayNameEn: String, val displayNameTa: String) {
    VEGETABLES("Vegetables", "காய்கறிகள்"),
    FRUITS("Fruits", "பழங்கள்"),
    GRAINS("Grains", "தானியங்கள்"),
    PULSES("Pulses", "பருப்பு வகைகள்"),
    SPICES("Spices", "மசாலாப் பொருட்கள்"),
    GREENS("Greens", "கீரைகள்"),
    OTHER("Other", "மற்றவை");

    companion object {
        fun fromString(raw: String?): ProductCategory =
            entries.firstOrNull { it.name == raw } ?: OTHER
    }
}

enum class ProductStatus {
    ACTIVE, INACTIVE, MODERATED;

    companion object {
        fun fromString(raw: String?): ProductStatus =
            entries.firstOrNull { it.name == raw } ?: INACTIVE
    }
}

enum class OrderStatus(val labelEn: String) {
    AWAITING_FARMER("Awaiting Farmer"),
    ACCEPTED("Accepted"),
    PREPARING("Preparing"),
    AWAITING_PICKUP("Awaiting Pickup"),
    OUT_FOR_DELIVERY("Out for Delivery"),
    DELIVERED("Delivered"),
    CANCELLED("Cancelled"),
    DISPUTED("Disputed");

    companion object {
        fun fromString(raw: String?): OrderStatus = when (raw?.trim()?.uppercase()) {
            "AWAITING_FARMER", "PLACED" -> AWAITING_FARMER
            "ACCEPTED", "CONFIRMED" -> ACCEPTED
            "PREPARING", "IN_PROGRESS" -> PREPARING
            "AWAITING_PICKUP", "READY_FOR_PICKUP" -> AWAITING_PICKUP
            "OUT_FOR_DELIVERY" -> OUT_FOR_DELIVERY
            "DELIVERED", "COMPLETED" -> DELIVERED
            "CANCELLED" -> CANCELLED
            "DISPUTED" -> DISPUTED
            else -> AWAITING_FARMER
        }
    }
}

enum class FarmerGroupStatus {
    PENDING, ACCEPTED, PREPARING, READY_FOR_PICKUP, PICKED_UP, COMPLETED, REJECTED, CANCELLED;

    companion object {
        fun fromString(raw: String?): FarmerGroupStatus =
            entries.firstOrNull { it.name == raw } ?: PENDING
    }
}

enum class DeliveryStatus(val stepIndex: Int, val labelEn: String, val labelTa: String) {
    WAITING_FOR_ASSIGNMENT(0, "Waiting for Assignment", "ஒதுக்கீட்டிற்கு காத்திருக்கிறது"),
    ASSIGNED(1, "Assigned", "ஒதுக்கப்பட்டது"),
    ACCEPTED(2, "Accepted", "ஏற்றுக்கொள்ளப்பட்டது"),
    REACHED_FARMER(3, "Reached Farmer", "விவசாயியை அடைந்தது"),
    PICKED_UP(4, "Picked Up", "பொருட்கள் பெறப்பட்டன"),
    OUT_FOR_DELIVERY(5, "Out for Delivery", "விநியோகத்திற்குப் புறப்பட்டது"),
    DELIVERED(6, "Delivered", "விநியோகிக்கப்பட்டது"),
    FAILED(-1, "Failed", "தோல்வியடைந்தது"),
    CANCELLED(-2, "Cancelled", "ரத்து செய்யப்பட்டது");

    val terminal: Boolean get() = this == DELIVERED || this == FAILED || this == CANCELLED

    companion object {
        fun fromString(raw: String?): DeliveryStatus =
            entries.firstOrNull { it.name == raw } ?: WAITING_FOR_ASSIGNMENT
    }
}

enum class PaymentStatus(val labelEn: String) {
    CREATED("Created"),
    PENDING("Pending"),
    CAPTURED("Captured"),
    FAILED("Failed"),
    REFUNDED("Refunded"),
    PARTIALLY_REFUNDED("Partially Refunded");

    val isPaidConfirmed: Boolean get() = this == CAPTURED

    companion object {
        fun fromString(raw: String?): PaymentStatus = when (raw?.trim()?.uppercase()) {
            "CREATED", "AWAITING_GATEWAY_CONFIG" -> CREATED
            "PENDING", "AWAITING_VERIFICATION", "REFUND_REQUESTED" -> PENDING
            "CAPTURED", "VERIFIED_PAID" -> CAPTURED
            "FAILED" -> FAILED
            "REFUNDED" -> REFUNDED
            "PARTIALLY_REFUNDED" -> PARTIALLY_REFUNDED
            else -> CREATED
        }
    }
}

enum class SettlementStatus(val labelEn: String) {
    NOT_ELIGIBLE("Not Eligible"),
    AWAITING_ADMIN_REVIEW("Awaiting Admin Review"),
    APPROVED("Approved"),
    TRANSFER_INITIATED("Transfer Initiated"),
    TRANSFER_PENDING("Transfer Pending"),
    SETTLED("Settled"),
    FAILED("Failed"),
    REVERSED("Reversed");

    val isAlreadyApprovedOrDisbursing: Boolean
        get() = this == APPROVED ||
            this == TRANSFER_INITIATED ||
            this == TRANSFER_PENDING ||
            this == SETTLED

    companion object {
        fun fromString(raw: String?): SettlementStatus = when (raw?.trim()?.uppercase()) {
            "NOT_ELIGIBLE" -> NOT_ELIGIBLE
            "AWAITING_ADMIN_REVIEW", "PENDING" -> AWAITING_ADMIN_REVIEW
            "APPROVED" -> APPROVED
            "TRANSFER_INITIATED" -> TRANSFER_INITIATED
            "TRANSFER_PENDING" -> TRANSFER_PENDING
            "SETTLED", "COMPLETED" -> SETTLED
            "FAILED" -> FAILED
            "REVERSED" -> REVERSED
            else -> NOT_ELIGIBLE
        }
    }
}

data class DistrictLocation(
    val name: String,
    val tamilName: String,
    val latitude: Double,
    val longitude: Double
)

object TamilNaduDistricts {
    val all: List<DistrictLocation> = listOf(
        DistrictLocation("Thanjavur", "தஞ்சாவூர்", 10.7870, 79.1378),
        DistrictLocation("Coimbatore", "கோயம்புத்தூர்", 11.0168, 76.9558),
        DistrictLocation("Madurai", "மதுரை", 9.9252, 78.1198),
        DistrictLocation("Chennai", "சென்னை", 13.0827, 80.2707),
        DistrictLocation("Tiruchirappalli", "திருச்சிராப்பள்ளி", 10.7905, 78.7047),
        DistrictLocation("Erode", "ஈரோடு", 11.3410, 77.7172),
        DistrictLocation("Salem", "சேலம்", 11.6643, 78.1460),
        DistrictLocation("Tirunelveli", "திருநெல்வேலி", 8.7139, 77.7567),
        DistrictLocation("Dindigul", "திண்டுக்கல்", 10.3624, 77.9695),
        DistrictLocation("Vellore", "வேலூர்", 12.9165, 79.1325),
        DistrictLocation("Kanchipuram", "காஞ்சிபுரம்", 12.8342, 79.7036),
        DistrictLocation("Nagapattinam", "நாகப்பட்டினம்", 10.7672, 79.8449),
        DistrictLocation("Theni", "தேனி", 10.0104, 77.4768),
        DistrictLocation("Pollachi", "பொள்ளாச்சி", 10.6609, 77.0048)
    )

    fun findOrDefault(name: String): DistrictLocation =
        all.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: all.first()
}

@Keep
@IgnoreExtraProperties
data class UserAccount(
    @DocumentId val id: String = "",
    val userId: String = "",
    val email: String = "",
    val fullName: String = "",
    val phone: String = "",
    val role: String = "",
    val district: String = "Thanjavur",
    val verificationStatus: String = VerificationStatus.PENDING.name,
    val photoData: String? = null,
    val landPhotoData: String? = null,
    val licensePhotoData: String? = null,
    val vehiclePhotoData: String? = null,
    val bankAccountHolderName: String? = null,
    val bankAccountNumber: String? = null,
    val bankIfscCode: String? = null,
    val bankName: String? = null,
    val bankUpiId: String? = null,
    val bankVerificationStatus: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedRole: UserRole? get() = UserRole.fromString(role)
    val parsedVerification: VerificationStatus get() = VerificationStatus.fromString(verificationStatus)
    val parsedBankVerification: VerificationStatus get() = VerificationStatus.fromString(bankVerificationStatus)
    val hasBankDetails: Boolean
        get() = !bankAccountHolderName.isNullOrBlank() &&
            !bankAccountNumber.isNullOrBlank() &&
            !bankIfscCode.isNullOrBlank() &&
            !bankName.isNullOrBlank()
    val maskedBankAccount: String
        get() {
            val digits = bankAccountNumber?.filter { it.isDigit() }.orEmpty()
            return if (digits.length >= 4) "•••• ${digits.takeLast(4)}" else "Not Set"
        }
}

@Keep
@IgnoreExtraProperties
data class FarmerProfile(
    @DocumentId val id: String = "",
    val farmerId: String = "",
    val farmerName: String = "",
    val farmName: String = "",
    val district: String = "Thanjavur",
    val latitude: Double = 10.7870,
    val longitude: Double = 79.1378,
    val pickupLocationConfirmed: Boolean = false,
    val pickupAddressLabel: String? = null,
    val soilType: String = "ALLUVIAL",
    val waterAvailability: String = "ABUNDANT_CANAL",
    val bio: String? = null,
    val verified: Boolean = false,
    val status: String = "ACTIVE",
    val photoData: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val confirmedPickupCoord: GeoPointCoord?
        get() = if (pickupLocationConfirmed) {
            GeoPointCoord(latitude, longitude).takeIf { it.isValid() }
        } else null
}

@Keep
@IgnoreExtraProperties
data class PrivateUserData(
    @DocumentId val id: String = "",
    val kind: String = "",
    val primaryValue: String = "",
    val secondaryValue: String? = null,
    val notes: String? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Product(
    @DocumentId val id: String = "",
    val farmerId: String = "",
    val farmerName: String = "",
    val farmerVerified: Boolean = false,
    val name: String = "",
    val category: String = ProductCategory.VEGETABLES.name,
    val pricePerKg: Double = 0.0,
    val availableKg: Int = 0,
    val description: String = "",
    val district: String = "Thanjavur",
    val imageData: String? = null,
    val seasonal: Boolean = false,
    val featured: Boolean = false,
    val status: String = ProductStatus.ACTIVE.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedCategory: ProductCategory get() = ProductCategory.fromString(category)
    val parsedStatus: ProductStatus get() = ProductStatus.fromString(status)
}

@Keep
@IgnoreExtraProperties
data class CartItem(
    @DocumentId val id: String = "",
    val productId: String = "",
    val farmerId: String = "",
    val farmerName: String = "",
    val productName: String = "",
    val pricePerKg: Double = 0.0,
    val quantityKg: Int = 1,
    val district: String = "Thanjavur",
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class PlatformPricingConfig(
    @DocumentId val id: String = "pricing",
    val platformFeePercent: Double = 2.0,
    val updatedByAdminEmail: String? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val clampedFeePercent: Double
        get() = platformFeePercent.coerceIn(1.0, 3.0)
}

@Keep
@IgnoreExtraProperties
data class OrderRecord(
    @DocumentId val id: String = "",
    val customerId: String = "",
    val customerName: String = "",
    val deliveryAddress: String = "",
    val district: String = "",
    val deliveryLatitude: Double? = null,
    val deliveryLongitude: Double? = null,
    val farmerIds: List<String> = emptyList(),
    val totalProductSubtotal: Double = 0.0,
    val totalDeliveryAllocation: Double = 0.0,
    val platformFeePercent: Double = 2.0,
    val platformFeeAmount: Double = 0.0,
    val grandTotal: Double = 0.0,
    val paymentStatus: String = PaymentStatus.CREATED.name,
    val orderStatus: String = OrderStatus.AWAITING_FARMER.name,
    val settlementStatus: String = SettlementStatus.NOT_ELIGIBLE.name,
    val customerReceiptConfirmed: Boolean = false,
    val deliveryVerifiedByAdmin: Boolean = false,
    val disputeStatus: String = "NONE",
    val cancellationReason: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedPaymentStatus: PaymentStatus get() = PaymentStatus.fromString(paymentStatus)
    val parsedOrderStatus: OrderStatus get() = OrderStatus.fromString(orderStatus)
    val parsedSettlementStatus: SettlementStatus get() = SettlementStatus.fromString(settlementStatus)
    val isReceiptVerified: Boolean get() = customerReceiptConfirmed || deliveryVerifiedByAdmin
    val confirmedDeliveryCoord: GeoPointCoord?
        get() = if (deliveryLatitude != null && deliveryLongitude != null) {
            GeoPointCoord(deliveryLatitude, deliveryLongitude).takeIf { it.isValid() }
        } else null
}

@Keep
@IgnoreExtraProperties
data class FarmerOrderGroup(
    @DocumentId val id: String = "",
    val orderId: String = "",
    val farmerId: String = "",
    val farmerName: String = "",
    val customerId: String = "",
    val customerName: String = "",
    val district: String = "",
    val deliveryAddress: String = "",
    val pickupLatitude: Double? = null,
    val pickupLongitude: Double? = null,
    val deliveryLatitude: Double? = null,
    val deliveryLongitude: Double? = null,
    val itemsSummary: String = "",
    val totalKg: Int = 1,
    val appliedRatePerKg: Double = 0.5,
    val deliveryAllocation: Double = 0.5,
    val productSubtotal: Double = 0.0,
    val platformFeePercent: Double = 2.0,
    val platformFeeAmount: Double = 0.0,
    val groupStatus: String = FarmerGroupStatus.PENDING.name,
    val deliveryAssignmentId: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedStatus: FarmerGroupStatus get() = FarmerGroupStatus.fromString(groupStatus)
}

@Keep
@IgnoreExtraProperties
data class DeliveryAssignment(
    @DocumentId val id: String = "",
    val orderId: String = "",
    val groupId: String = "",
    val farmerId: String = "",
    val farmerName: String = "",
    val pickupDistrict: String = "",
    val pickupLatitude: Double? = null,
    val pickupLongitude: Double? = null,
    val customerId: String = "",
    val customerName: String = "",
    val dropAddress: String = "",
    val dropLatitude: Double? = null,
    val dropLongitude: Double? = null,
    val totalKg: Int = 1,
    val deliveryAllocation: Double = 0.5,
    val assignedPartnerId: String = "",
    val assignedPartnerName: String = "",
    val status: String = DeliveryStatus.WAITING_FOR_ASSIGNMENT.name,
    val failureReason: String? = null,
    val timeline: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedStatus: DeliveryStatus get() = DeliveryStatus.fromString(status)
    val confirmedPickupCoord: GeoPointCoord?
        get() = if (pickupLatitude != null && pickupLongitude != null) {
            GeoPointCoord(pickupLatitude, pickupLongitude).takeIf { it.isValid() }
        } else null
    val confirmedDropCoord: GeoPointCoord?
        get() = if (dropLatitude != null && dropLongitude != null) {
            GeoPointCoord(dropLatitude, dropLongitude).takeIf { it.isValid() }
        } else null
    val isActiveForLiveTracking: Boolean
        get() = assignedPartnerId.isNotBlank() &&
            parsedStatus != DeliveryStatus.WAITING_FOR_ASSIGNMENT &&
            !parsedStatus.terminal
}

@Keep
data class GeoPointCoord(
    val latitude: Double = 0.0,
    val longitude: Double = 0.0
) {
    fun isValid(): Boolean =
        latitude.isFinite() &&
            longitude.isFinite() &&
            latitude in -90.0..90.0 &&
            longitude in -180.0..180.0 &&
            !(latitude == 0.0 && longitude == 0.0)
}

@Keep
@IgnoreExtraProperties
data class LiveDeliveryLocation(
    @DocumentId val id: String = "",
    val assignmentId: String = "",
    val orderId: String = "",
    val farmerId: String = "",
    val customerId: String = "",
    val partnerId: String = "",
    val partnerName: String = "",
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val accuracyMeters: Double = 0.0,
    val speedMps: Double = 0.0,
    val bearingDegrees: Double = 0.0,
    val deliveryStatus: String = DeliveryStatus.ACCEPTED.name,
    val active: Boolean = false,
    val updatedAtMs: Long = 0L,
    val etaMinutes: Int? = null,
    val remainingDistanceMeters: Double? = null,
    val provider: String = "gps",
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val coord: GeoPointCoord?
        get() = GeoPointCoord(latitude, longitude).takeIf { it.isValid() }

    val parsedStatus: DeliveryStatus
        get() = DeliveryStatus.fromString(deliveryStatus)
}

@Keep
@IgnoreExtraProperties
data class PaymentRecord(
    @DocumentId val id: String = "",
    val orderId: String = "",
    val customerId: String = "",
    val amount: Double = 0.0,
    val currency: String = "INR",
    val gatewayProvider: String = "RAZORPAY",
    val gatewayOrderId: String? = null,
    val gatewayPaymentId: String? = null,
    val paymentMethod: String = "UPI",
    val payerInstrumentSummary: String? = null,
    val billingPhone: String? = null,
    val billingEmail: String? = null,
    val gatewaySignatureVerified: Boolean = false,
    val webhookEventId: String? = null,
    val status: String = PaymentStatus.CREATED.name,
    val verificationNote: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedStatus: PaymentStatus get() = PaymentStatus.fromString(status)
}

@Keep
@IgnoreExtraProperties
data class RefundRecord(
    @DocumentId val id: String = "",
    val orderId: String = "",
    val paymentId: String = "",
    val customerId: String = "",
    val amount: Double = 0.0,
    val reason: String = "",
    val status: String = "REQUESTED",
    val gatewayRefundId: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SettlementReviewRequest(
    @DocumentId val id: String = "",
    val orderId: String = "",
    val paymentId: String = "",
    val customerId: String = "",
    val customerName: String = "",
    val farmerIds: List<String> = emptyList(),
    val deliveryPartnerIds: List<String> = emptyList(),
    val paymentStatus: String = PaymentStatus.CREATED.name,
    val orderStatus: String = OrderStatus.AWAITING_FARMER.name,
    val deliveryStatus: String = DeliveryStatus.WAITING_FOR_ASSIGNMENT.name,
    val customerReceiptConfirmed: Boolean = false,
    val deliveryVerifiedByAdmin: Boolean = false,
    val refundDisputeStatus: String = "NONE",
    val farmerAllocation: Double = 0.0,
    val deliveryAllocation: Double = 0.0,
    val platformFeePercent: Double = 2.0,
    val platformFeeAmount: Double = 0.0,
    val grandTotal: Double = 0.0,
    val settlementStatus: String = SettlementStatus.NOT_ELIGIBLE.name,
    val transferStatus: String = SettlementStatus.NOT_ELIGIBLE.name,
    val gatewayTransferId: String? = null,
    val idempotencyKey: String = "",
    val reviewedByAdminEmail: String? = null,
    val decisionReason: String? = null,
    val providerNote: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedPaymentStatus: PaymentStatus get() = PaymentStatus.fromString(paymentStatus)
    val parsedOrderStatus: OrderStatus get() = OrderStatus.fromString(orderStatus)
    val parsedDeliveryStatus: DeliveryStatus get() = DeliveryStatus.fromString(deliveryStatus)
    val parsedSettlementStatus: SettlementStatus get() = SettlementStatus.fromString(settlementStatus)
    val parsedTransferStatus: SettlementStatus get() = SettlementStatus.fromString(transferStatus)
    val isReceiptVerified: Boolean get() = customerReceiptConfirmed || deliveryVerifiedByAdmin
}

@Keep
@IgnoreExtraProperties
data class SettlementRecord(
    @DocumentId val id: String = "",
    val orderId: String = "",
    val groupId: String = "",
    val recipientId: String = "",
    val recipientRole: String = UserRole.FARMER.name,
    val amount: Double = 0.0,
    val status: String = SettlementStatus.NOT_ELIGIBLE.name,
    val gatewayTransferId: String? = null,
    val decisionReason: String? = null,
    val referenceNote: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedStatus: SettlementStatus get() = SettlementStatus.fromString(status)
}

@Keep
@IgnoreExtraProperties
data class LedgerEntry(
    @DocumentId val id: String = "",
    val orderId: String = "",
    val groupId: String = "",
    val entryType: String = "PRODUCT_SUBTOTAL",
    val payerId: String = "",
    val beneficiaryId: String = "",
    val amount: Double = 0.0,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ReviewRecord(
    @DocumentId val id: String = "",
    val productId: String = "",
    val farmerId: String = "",
    val customerId: String = "",
    val customerName: String = "",
    val rating: Int = 5,
    val comment: String = "",
    val status: String = "PUBLISHED",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class GovernmentScheme(
    @DocumentId val id: String = "",
    val nameEn: String = "",
    val nameTa: String = "",
    val level: String = "CENTRAL",
    val description: String = "",
    val eligibility: String = "",
    val benefits: String = "",
    val requiredDocuments: String = "",
    val applicationInstructions: String = "",
    val officialWebsite: String = "",
    val deadline: String? = null,
    val sourceDepartment: String = "",
    val lastVerifiedDate: String = "",
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class NotificationItem(
    @DocumentId val id: String = "",
    val recipientId: String = "",
    val category: String = "ORDER",
    val title: String = "",
    val body: String = "",
    val read: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ComplaintRecord(
    @DocumentId val id: String = "",
    val reporterId: String = "",
    val reporterRole: String = "CUSTOMER",
    val subject: String = "",
    val details: String = "",
    val orderId: String? = null,
    val status: String = "OPEN",
    val resolutionNote: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AuditLogRecord(
    @DocumentId val id: String = "",
    val actorId: String = "",
    val actorEmail: String = "",
    val action: String = "",
    val targetCollection: String = "",
    val targetId: String = "",
    val summary: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)
