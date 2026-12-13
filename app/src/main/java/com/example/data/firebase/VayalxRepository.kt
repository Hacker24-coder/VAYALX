package com.example.data.firebase

import android.content.Context
import com.example.R
import com.example.data.catalog.OfficialSchemesCatalog
import com.example.data.remote.RazorpayPaymentGateway
import com.example.data.remote.RouteTransferRecipient
import com.example.domain.engine.CustomerCheckoutPaymentDetails
import com.example.domain.engine.DeliveryPricingEngine
import com.example.domain.engine.DeliveryWorkflowEngine
import com.example.domain.engine.ExceptionScenario
import com.example.domain.engine.PaymentValidationEngine
import com.example.domain.engine.PayoutBankDetailsInput
import com.example.domain.engine.SettlementEligibilityResult
import com.example.domain.engine.SettlementPolicyEngine
import com.example.domain.model.AuditLogRecord
import com.example.domain.model.isPreAuthorizedAdminEmail
import com.example.domain.model.CartItem
import com.example.domain.model.ComplaintRecord
import com.example.domain.model.DeliveryAssignment
import com.example.domain.model.DeliveryStatus
import com.example.domain.model.FarmerGroupStatus
import com.example.domain.model.FarmerOrderGroup
import com.example.domain.model.FarmerProfile
import com.example.domain.model.GeoPointCoord
import com.example.domain.model.GovernmentScheme
import com.example.domain.model.LedgerEntry
import com.example.domain.model.NotificationItem
import com.example.domain.model.OrderRecord
import com.example.domain.model.OrderStatus
import com.example.domain.model.PaymentRecord
import com.example.domain.model.PaymentStatus
import com.example.domain.model.PlatformPricingConfig
import com.example.domain.model.PrivateUserData
import com.example.domain.model.Product
import com.example.domain.model.ProductCategory
import com.example.domain.model.ProductStatus
import com.example.domain.model.RefundRecord
import com.example.domain.model.ReviewRecord
import com.example.domain.model.SettlementRecord
import com.example.domain.model.SettlementReviewRequest
import com.example.domain.model.SettlementStatus
import com.example.domain.model.TamilNaduDistricts
import com.example.domain.model.UserAccount
import com.example.domain.model.UserRole
import com.example.domain.model.VerificationStatus
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class VayalxRepository(
    private val db: FirebaseFirestore,
    private val paymentGateway: RazorpayPaymentGateway = RazorpayPaymentGateway()
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val auth = Firebase.auth

    private fun requireUid(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("Authentication required before accessing VAYALX backend.")

    private fun isRetryableFirestoreError(error: Throwable): Boolean {
        val fsErr = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull() ?: return false
        return when (fsErr.code) {
            FirebaseFirestoreException.Code.PERMISSION_DENIED,
            FirebaseFirestoreException.Code.UNAVAILABLE,
            FirebaseFirestoreException.Code.ABORTED,
            FirebaseFirestoreException.Code.DEADLINE_EXCEEDED -> true
            else -> false
        }
    }

    private fun <T> observeQuery(
        path: String,
        query: Query,
        clazz: Class<T>
    ): Flow<List<T>> = flow {
        val uid = requireUid()
        emitAll(
            query.snapshots()
                .map { snap ->
                    snap.toObjects(clazz, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .flowOn(Dispatchers.Default)
                .retryWhen { cause, attempt ->
                    val retry = attempt < 4 && auth.currentUser?.uid == uid && isRetryableFirestoreError(cause)
                    if (retry) {
                        delay(350L * (1L shl attempt.toInt()))
                    }
                    retry
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    val toLog = fsErr ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    // ==================== AUTH & PERMANENT OCCUPATION LOCK ====================

    fun observeCurrentUserAccount(uid: String): Flow<UserAccount?> = flow {
        require(uid.isNotBlank()) { "User ID required" }
        val path = "users/$uid"
        emitAll(
            db.collection("users").document(uid)
                .snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(UserAccount::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else null
                }
                .flowOn(Dispatchers.Default)
                .retryWhen { cause, attempt ->
                    val retry = attempt < 4 && auth.currentUser?.uid == uid && isRetryableFirestoreError(cause)
                    if (retry) {
                        delay(350L * (1L shl attempt.toInt()))
                    }
                    retry
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    val toLog = fsErr ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    suspend fun registerPermanentAccount(
        fullName: String,
        phone: String,
        district: String,
        role: UserRole,
        farmName: String = "",
        landPhotoData: String? = null,
        licensePhotoData: String? = null,
        vehiclePhotoData: String? = null,
        bankAccountHolderName: String? = null,
        bankAccountNumber: String? = null,
        bankIfscCode: String? = null,
        bankName: String? = null,
        bankUpiId: String? = null
    ): Result<UserAccount> {
        val user = auth.currentUser ?: return Result.failure(IllegalStateException("Not signed in"))
        val uid = user.uid
        val tokenClaims = runCatching { user.getIdToken(false).await().claims }.getOrNull().orEmpty()
        val email = user.email?.takeIf { it.isNotBlank() }
            ?: (tokenClaims["email"] as? String)?.takeIf { it.isNotBlank() }
            ?: return Result.failure(IllegalStateException("Verified email required"))
        val isEmailVerifiedClaim = user.isEmailVerified || (tokenClaims["email_verified"] as? Boolean == true)
        val path = "users/$uid"

        return try {
            require(fullName.trim().length in 2..80) { "Full name must be 2–80 characters." }
            require(phone.trim().length in 8..20) { "Enter a valid mobile number (8–20 characters)." }
            require(district.trim().length in 2..60) { "Select a valid Tamil Nadu district." }
            if (role == UserRole.FARMER) {
                require(!landPhotoData.isNullOrBlank()) { "Please upload a land verification photo to register as a Farmer." }
            }
            if (role == UserRole.DELIVERY_PARTNER) {
                require(!licensePhotoData.isNullOrBlank()) { "Please upload your driving license photo." }
                require(!vehiclePhotoData.isNullOrBlank()) { "Please upload a photo of your delivery vehicle." }
            }
            if (role == UserRole.FARMER || role == UserRole.DELIVERY_PARTNER) {
                val bankValidation = PaymentValidationEngine.validatePayoutBankDetails(
                    PayoutBankDetailsInput(
                        accountHolderName = bankAccountHolderName.orEmpty(),
                        bankName = bankName.orEmpty(),
                        accountNumber = bankAccountNumber.orEmpty(),
                        confirmAccountNumber = bankAccountNumber.orEmpty(),
                        ifscCode = bankIfscCode.orEmpty(),
                        upiId = bankUpiId.orEmpty()
                    )
                )
                require(bankValidation.isValid) {
                    bankValidation.firstError ?: "Please enter valid bank payout details."
                }
            }

            val isPreAuthorizedAdmin =
                isPreAuthorizedAdminEmail(email) && isEmailVerifiedClaim
            if (role == UserRole.ADMIN && !isPreAuthorizedAdmin) {
                return Result.failure(SecurityException("Public registration as Administrator is prohibited."))
            }

            val existingSnap = db.collection("users").document(uid).get().await()
            if (existingSnap.exists()) {
                return Result.failure(SecurityException("Account occupation is permanently locked and cannot be re-registered."))
            }

            val initialVerification = when (role) {
                UserRole.CUSTOMER, UserRole.ADMIN -> VerificationStatus.VERIFIED.name
                UserRole.FARMER, UserRole.DELIVERY_PARTNER -> VerificationStatus.PENDING.name
            }

            val userPayload = mutableMapOf<String, Any>(
                "userId" to uid,
                "email" to email,
                "fullName" to fullName.trim(),
                "phone" to phone.trim(),
                "role" to role.apiValue,
                "district" to district.trim(),
                "verificationStatus" to initialVerification,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (!landPhotoData.isNullOrBlank()) {
                userPayload["landPhotoData"] = landPhotoData
            }
            if (!licensePhotoData.isNullOrBlank()) {
                userPayload["licensePhotoData"] = licensePhotoData
            }
            if (!vehiclePhotoData.isNullOrBlank()) {
                userPayload["vehiclePhotoData"] = vehiclePhotoData
            }
            if (role == UserRole.FARMER || role == UserRole.DELIVERY_PARTNER) {
                userPayload["bankAccountHolderName"] = bankAccountHolderName!!.trim().take(80)
                userPayload["bankAccountNumber"] = bankAccountNumber!!.trim().take(30)
                userPayload["bankIfscCode"] = bankIfscCode!!.trim().uppercase(Locale.US).take(20)
                userPayload["bankName"] = bankName!!.trim().take(80)
                if (!bankUpiId.isNullOrBlank()) {
                    userPayload["bankUpiId"] = bankUpiId.trim().lowercase(Locale.US).take(100)
                }
                userPayload["bankVerificationStatus"] = VerificationStatus.PENDING.name
            }
            db.collection("users").document(uid).set(userPayload).await()

            if (role == UserRole.FARMER) {
                val loc = TamilNaduDistricts.findOrDefault(district)
                val farmerPayload = mutableMapOf<String, Any>(
                    "farmerId" to uid,
                    "farmerName" to fullName.trim(),
                    "farmName" to (farmName.trim().ifBlank { "${fullName.trim()} Farm" }).take(100),
                    "district" to loc.name,
                    "latitude" to loc.latitude,
                    "longitude" to loc.longitude,
                    "soilType" to "ALLUVIAL",
                    "waterAvailability" to "MODERATE_BOREWELL",
                    "bio" to "Direct farm produce from ${loc.name}, Tamil Nadu.",
                    "verified" to false,
                    "status" to "ACTIVE",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (!landPhotoData.isNullOrBlank()) {
                    farmerPayload["photoData"] = landPhotoData
                }
                db.collection("farmerProfiles").document(uid).set(farmerPayload).await()
            }

            Result.success(
                UserAccount(
                    id = uid,
                    userId = uid,
                    email = email,
                    fullName = fullName.trim(),
                    phone = phone.trim(),
                    role = role.apiValue,
                    district = district.trim(),
                    verificationStatus = initialVerification,
                    landPhotoData = landPhotoData,
                    licensePhotoData = licensePhotoData,
                    vehiclePhotoData = vehiclePhotoData,
                    bankAccountHolderName = bankAccountHolderName?.trim(),
                    bankAccountNumber = bankAccountNumber?.trim(),
                    bankIfscCode = bankIfscCode?.trim()?.uppercase(Locale.US),
                    bankName = bankName?.trim(),
                    bankUpiId = bankUpiId?.trim()?.lowercase(Locale.US)?.takeIf { it.isNotBlank() },
                    bankVerificationStatus = if (role == UserRole.FARMER || role == UserRole.DELIVERY_PARTNER) VerificationStatus.PENDING.name else null
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateFarmerBankDetails(
        accountHolderName: String,
        bankName: String,
        accountNumber: String,
        ifscCode: String,
        upiId: String? = null
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "users/$uid"
        return try {
            val validation = PaymentValidationEngine.validatePayoutBankDetails(
                PayoutBankDetailsInput(
                    accountHolderName = accountHolderName,
                    bankName = bankName,
                    accountNumber = accountNumber,
                    confirmAccountNumber = accountNumber,
                    ifscCode = ifscCode,
                    upiId = upiId.orEmpty()
                )
            )
            require(validation.isValid) {
                validation.firstError ?: "Please enter valid bank account details."
            }
            val updates = mutableMapOf<String, Any>(
                "bankAccountHolderName" to accountHolderName.trim().take(80),
                "bankName" to bankName.trim().take(80),
                "bankAccountNumber" to accountNumber.trim().take(30),
                "bankIfscCode" to ifscCode.trim().uppercase(Locale.US).take(20),
                "bankVerificationStatus" to VerificationStatus.PENDING.name,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (!upiId.isNullOrBlank()) {
                updates["bankUpiId"] = upiId.trim().lowercase(Locale.US).take(100)
            }
            db.collection("users").document(uid).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateVerificationPhotos(
        landPhotoData: String? = null,
        licensePhotoData: String? = null,
        vehiclePhotoData: String? = null
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "users/$uid"
        return try {
            val updates = mutableMapOf<String, Any>(
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (!landPhotoData.isNullOrBlank()) updates["landPhotoData"] = landPhotoData
            if (!licensePhotoData.isNullOrBlank()) updates["licensePhotoData"] = licensePhotoData
            if (!vehiclePhotoData.isNullOrBlank()) updates["vehiclePhotoData"] = vehiclePhotoData
            require(updates.size > 1) { "Please select a photo to upload." }
            db.collection("users").document(uid).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateUserProfile(
        fullName: String,
        phone: String,
        district: String,
        photoData: String? = null
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "users/$uid"
        return try {
            require(fullName.trim().length in 2..80) { "Name must be 2–80 characters." }
            require(phone.trim().length in 8..20) { "Phone must be 8–20 characters." }
            require(district.trim().length in 2..60) { "District must be 2–60 characters." }
            val updates = mutableMapOf<String, Any>(
                "fullName" to fullName.trim(),
                "phone" to phone.trim(),
                "district" to district.trim(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (!photoData.isNullOrBlank()) {
                updates["photoData"] = photoData
            }
            db.collection("users").document(uid).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // ==================== PRIVATE ROLE DATA (PAYOUT / ADDRESS / VEHICLE) ====================

    fun observePrivateDoc(uid: String, docId: String): Flow<PrivateUserData?> = flow {
        val path = "users/$uid/private/$docId"
        emitAll(
            db.collection("users").document(uid).collection("private").document(docId)
                .snapshots()
                .map { snap ->
                    if (snap.exists()) snap.toObject(PrivateUserData::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) else null
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    throw error
                }
        )
    }

    suspend fun savePrivateDoc(
        docId: String,
        kind: String,
        primaryValue: String,
        secondaryValue: String? = null,
        notes: String? = null
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "users/$uid/private/$docId"
        return try {
            val payload = mapOf(
                "kind" to kind,
                "primaryValue" to primaryValue.trim().take(500),
                "secondaryValue" to secondaryValue?.trim()?.take(500)?.ifBlank { null },
                "notes" to notes?.trim()?.take(500)?.ifBlank { null },
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            db.collection("users").document(uid).collection("private").document(docId).set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    // ==================== FARMER PORTAL ====================

    fun observeFarmerProfile(farmerId: String): Flow<FarmerProfile?> = flow {
        emitAll(
            db.collection("farmerProfiles").document(farmerId)
                .snapshots()
                .map { snap ->
                    if (snap.exists()) snap.toObject(FarmerProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) else null
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    throw error
                }
        )
    }

    fun observeActiveFarmers(): Flow<List<FarmerProfile>> =
        observeQuery(
            path = "farmerProfiles",
            query = db.collection("farmerProfiles").whereEqualTo("status", "ACTIVE"),
            clazz = FarmerProfile::class.java
        )

    suspend fun updateFarmerProfile(
        farmerName: String,
        farmName: String,
        district: String,
        soilType: String,
        waterAvailability: String,
        bio: String,
        photoData: String? = null
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "farmerProfiles/$uid"
        return try {
            val loc = TamilNaduDistricts.findOrDefault(district)
            val existingSnap = runCatching {
                db.collection("farmerProfiles").document(uid).get().await()
            }.getOrNull()
            val alreadyConfirmedPin = existingSnap?.getBoolean("pickupLocationConfirmed") == true
            val updates = mutableMapOf<String, Any>(
                "farmerName" to farmerName.trim().take(80),
                "farmName" to farmName.trim().take(100),
                "district" to loc.name,
                "soilType" to soilType,
                "waterAvailability" to waterAvailability,
                "bio" to bio.trim().take(400),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (!alreadyConfirmedPin) {
                updates["latitude"] = loc.latitude
                updates["longitude"] = loc.longitude
            }
            if (!photoData.isNullOrBlank()) {
                updates["photoData"] = photoData
            }
            db.collection("farmerProfiles").document(uid).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateFarmerPickupLocation(
        coord: GeoPointCoord,
        addressLabel: String? = null
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "farmerProfiles/$uid"
        return try {
            require(coord.isValid()) { "Please confirm a valid pickup coordinate on the map or via GPS." }
            val updates = mutableMapOf<String, Any>(
                "latitude" to coord.latitude,
                "longitude" to coord.longitude,
                "pickupLocationConfirmed" to true,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (!addressLabel.isNullOrBlank()) {
                updates["pickupAddressLabel"] = addressLabel.trim().take(200)
            }
            db.collection("farmerProfiles").document(uid).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    fun observeFarmerDeliveries(farmerUid: String): Flow<List<DeliveryAssignment>> =
        observeQuery(
            path = "deliveryAssignments",
            query = db.collection("deliveryAssignments").whereEqualTo("farmerId", farmerUid),
            clazz = DeliveryAssignment::class.java
        )

    fun observeFarmerProducts(farmerId: String): Flow<List<Product>> =
        observeQuery(
            path = "products",
            query = db.collection("products").whereEqualTo("farmerId", farmerId),
            clazz = Product::class.java
        )

    suspend fun saveFarmerProduct(
        existingProductId: String?,
        farmerAccount: UserAccount,
        name: String,
        category: ProductCategory,
        pricePerKg: Double,
        availableKg: Int,
        description: String,
        district: String,
        seasonal: Boolean,
        imageData: String?,
        status: ProductStatus = ProductStatus.ACTIVE
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        var path = "products"
        return try {
            require(name.trim().length in 2..80) { "Product name must be 2–80 characters." }
            require(pricePerKg > 0.0 && pricePerKg <= 100000.0) { "Price per kg must be greater than ₹0." }
            require(availableKg >= 0) { "Available stock must be a whole number >= 0 kg." }
            require(district.trim().length in 2..60) { "District must be 2–60 characters." }

            val safeFarmerName = farmerAccount.fullName.trim().let { if (it.length >= 2) it.take(80) else "Farmer" }
            val safeDistrict = district.trim().take(60)

            if (existingProductId.isNullOrBlank()) {
                val docRef = db.collection("products").document()
                path = docRef.path
                val payload = mapOf(
                    "farmerId" to uid,
                    "farmerName" to safeFarmerName,
                    "farmerVerified" to (farmerAccount.parsedVerification == VerificationStatus.VERIFIED),
                    "name" to name.trim(),
                    "category" to category.name,
                    "pricePerKg" to pricePerKg,
                    "availableKg" to availableKg,
                    "description" to description.trim().take(500),
                    "district" to safeDistrict,
                    "imageData" to imageData?.ifBlank { null },
                    "seasonal" to seasonal,
                    "featured" to false,
                    "status" to status.name,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                docRef.set(payload).await()
            } else {
                val docRef = db.collection("products").document(existingProductId)
                path = docRef.path
                val updates = mutableMapOf<String, Any>(
                    "name" to name.trim(),
                    "category" to category.name,
                    "pricePerKg" to pricePerKg,
                    "availableKg" to availableKg,
                    "description" to description.trim().take(500),
                    "district" to safeDistrict,
                    "seasonal" to seasonal,
                    "status" to status.name,
                    "farmerName" to safeFarmerName,
                    "farmerVerified" to (farmerAccount.parsedVerification == VerificationStatus.VERIFIED),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (!imageData.isNullOrBlank()) {
                    updates["imageData"] = imageData
                }
                docRef.update(updates).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteFarmerProduct(productId: String): Result<Unit> {
        val path = "products/$productId"
        return try {
            requireUid()
            db.collection("products").document(productId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    fun observeFarmerOrderGroups(farmerId: String): Flow<List<FarmerOrderGroup>> =
        observeQuery(
            path = "farmerOrderGroups",
            query = db.collection("farmerOrderGroups").whereEqualTo("farmerId", farmerId),
            clazz = FarmerOrderGroup::class.java
        )

    suspend fun updateFarmerOrderGroupStatus(
        group: FarmerOrderGroup,
        nextStatus: FarmerGroupStatus
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "farmerOrderGroups/${group.id}"
        return try {
            require(group.farmerId == uid) { "Cannot update another farmer's order group." }
            require(DeliveryWorkflowEngine.canFarmerTransition(group.parsedStatus, nextStatus)) {
                "Invalid order status transition from ${group.parsedStatus} to $nextStatus."
            }

            if (nextStatus == FarmerGroupStatus.READY_FOR_PICKUP) {
                val groupDocRef = db.collection("farmerOrderGroups").document(group.id)
                val latestGroup = groupDocRef.get().await()
                val existingAssignmentId = latestGroup.getString("deliveryAssignmentId")
                if (!existingAssignmentId.isNullOrBlank() || latestGroup.getString("groupStatus") == FarmerGroupStatus.READY_FOR_PICKUP.name) {
                    return Result.success(Unit)
                }

                val assignmentRef = db.collection("deliveryAssignments").document()
                val timeLabel = SimpleDateFormat("dd MMM HH:mm", Locale.US).format(Date())
                val farmerProfileSnap = runCatching {
                    db.collection("farmerProfiles").document(group.farmerId).get().await()
                }.getOrNull()
                val profileConfirmed = farmerProfileSnap?.getBoolean("pickupLocationConfirmed") == true
                val confirmedPickupLat = group.pickupLatitude
                    ?: if (profileConfirmed) farmerProfileSnap?.getDouble("latitude") else null
                val confirmedPickupLng = group.pickupLongitude
                    ?: if (profileConfirmed) farmerProfileSnap?.getDouble("longitude") else null

                val assignmentPayload = mutableMapOf<String, Any>(
                    "orderId" to group.orderId,
                    "groupId" to group.id,
                    "farmerId" to group.farmerId,
                    "farmerName" to group.farmerName.trim().let { if (it.length >= 2) it.take(80) else "Farmer" },
                    "pickupDistrict" to group.district.trim().let { if (it.length >= 2) it.take(60) else "Tamil Nadu" },
                    "customerId" to group.customerId,
                    "customerName" to group.customerName.trim().let { if (it.length >= 2) it.take(80) else "Customer" },
                    "dropAddress" to group.deliveryAddress.trim().let { if (it.length >= 5) it.take(300) else "Tamil Nadu Delivery" },
                    "totalKg" to group.totalKg,
                    "deliveryAllocation" to group.deliveryAllocation,
                    "assignedPartnerId" to "",
                    "assignedPartnerName" to "",
                    "status" to DeliveryStatus.WAITING_FOR_ASSIGNMENT.name,
                    "timeline" to listOf("WAITING_FOR_ASSIGNMENT · $timeLabel"),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (confirmedPickupLat != null && confirmedPickupLng != null && GeoPointCoord(confirmedPickupLat, confirmedPickupLng).isValid()) {
                    assignmentPayload["pickupLatitude"] = confirmedPickupLat
                    assignmentPayload["pickupLongitude"] = confirmedPickupLng
                }
                val confirmedDropLat = group.deliveryLatitude
                val confirmedDropLng = group.deliveryLongitude
                if (confirmedDropLat != null && confirmedDropLng != null && GeoPointCoord(confirmedDropLat, confirmedDropLng).isValid()) {
                    assignmentPayload["dropLatitude"] = confirmedDropLat
                    assignmentPayload["dropLongitude"] = confirmedDropLng
                }
                assignmentRef.set(assignmentPayload).await()
                groupDocRef.update(
                    mapOf(
                        "groupStatus" to nextStatus.name,
                        "deliveryAssignmentId" to assignmentRef.id,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
                runCatching {
                    db.collection("orders").document(group.orderId).update(
                        mapOf(
                            "orderStatus" to OrderStatus.AWAITING_PICKUP.name,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                    db.collection("settlementRequests").document(group.orderId).update(
                        mapOf(
                            "orderStatus" to OrderStatus.AWAITING_PICKUP.name,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            } else {
                db.collection("farmerOrderGroups").document(group.id).update(
                    mapOf(
                        "groupStatus" to nextStatus.name,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()

                if (nextStatus == FarmerGroupStatus.REJECTED) {
                    // Section F: Farmer rejection stops settlement workflow, pays ₹0 to Farmer & Driver, and initiates full customer refund.
                    val policy = SettlementPolicyEngine.evaluateExceptionImpact(ExceptionScenario.FARMER_REJECTED)
                    val rejectReason = "Farmer ${group.farmerName} could not fulfil produce order — settlement halted & customer refund initiated"
                    val orderSnap = runCatching { db.collection("orders").document(group.orderId).get().await() }.getOrNull()
                    val orderTotal = orderSnap?.getDouble("grandTotal") ?: (group.productSubtotal + group.deliveryAllocation + group.platformFeeAmount)
                    runCatching {
                        db.collection("orders").document(group.orderId).update(
                            mapOf(
                                "orderStatus" to policy.resultingOrderStatus.name,
                                "settlementStatus" to policy.resultingSettlementStatus.name,
                                "cancellationReason" to rejectReason.take(300),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        ).await()
                    }
                    runCatching {
                        db.collection("settlementRequests").document(group.orderId).update(
                            mapOf(
                                "orderStatus" to policy.resultingOrderStatus.name,
                                "settlementStatus" to policy.resultingSettlementStatus.name,
                                "transferStatus" to policy.resultingSettlementStatus.name,
                                "refundDisputeStatus" to policy.resultingDisputeStatus,
                                "decisionReason" to policy.policySummary.take(300),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        ).await()
                    }
                    runCatching {
                        db.collection("refunds").document().set(
                            mapOf(
                                "orderId" to group.orderId,
                                "paymentId" to "pay_${group.orderId.take(24)}",
                                "customerId" to group.customerId,
                                "amount" to orderTotal,
                                "reason" to rejectReason.take(300),
                                "status" to "REQUESTED",
                                "createdAt" to FieldValue.serverTimestamp(),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        ).await()
                    }
                } else {
                    val syncedOrderStatus = when (nextStatus) {
                        FarmerGroupStatus.ACCEPTED -> OrderStatus.ACCEPTED
                        FarmerGroupStatus.PREPARING -> OrderStatus.PREPARING
                        else -> null
                    }
                    if (syncedOrderStatus != null) {
                        runCatching {
                            db.collection("orders").document(group.orderId).update(
                                mapOf(
                                    "orderStatus" to syncedOrderStatus.name,
                                    "updatedAt" to FieldValue.serverTimestamp()
                                )
                            ).await()
                            db.collection("settlementRequests").document(group.orderId).update(
                                mapOf(
                                    "orderStatus" to syncedOrderStatus.name,
                                    "updatedAt" to FieldValue.serverTimestamp()
                                )
                            ).await()
                        }
                    }
                }
            }

            emitSafeNotification(
                recipientId = group.customerId,
                category = "ORDER",
                title = if (nextStatus == FarmerGroupStatus.REJECTED) "Order Rejected — Refund Initiated" else "Order Status Updated",
                body = if (nextStatus == FarmerGroupStatus.REJECTED) {
                    "Farmer ${group.farmerName} could not fulfil your order. Settlement has been stopped and your full UPI refund has been initiated."
                } else {
                    "Farmer ${group.farmerName} marked your ${group.totalKg} kg produce group as ${nextStatus.name.replace('_', ' ')}."
                }
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // ==================== PLATFORM PRICING CONFIG (1%–3% FEE) ====================

    fun observePlatformPricingConfig(): Flow<PlatformPricingConfig> = flow {
        emitAll(
            db.collection("platformConfig").document("pricing")
                .snapshots()
                .map { snap ->
                    val config = if (snap.exists()) {
                        snap.toObject(PlatformPricingConfig::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else null
                    val clamped = (config?.platformFeePercent ?: DeliveryPricingEngine.DEFAULT_PLATFORM_FEE_PERCENT)
                        .coerceIn(DeliveryPricingEngine.MIN_PLATFORM_FEE_PERCENT, DeliveryPricingEngine.MAX_PLATFORM_FEE_PERCENT)
                    (config ?: PlatformPricingConfig()).copy(platformFeePercent = clamped)
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    emit(PlatformPricingConfig())
                }
        )
    }

    suspend fun getPlatformFeePercent(): Double {
        return runCatching {
            val snap = db.collection("platformConfig").document("pricing").get().await()
            val raw = snap.getDouble("platformFeePercent") ?: DeliveryPricingEngine.DEFAULT_PLATFORM_FEE_PERCENT
            DeliveryPricingEngine.validatePlatformFeePercent(raw)
        }.getOrDefault(DeliveryPricingEngine.DEFAULT_PLATFORM_FEE_PERCENT)
    }

    suspend fun adminUpdatePlatformFeePercent(adminEmail: String, newFeePercent: Double): Result<Unit> {
        val adminUid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "platformConfig/pricing"
        return try {
            val validated = DeliveryPricingEngine.validatePlatformFeePercent(newFeePercent)
            db.collection("platformConfig").document("pricing").set(
                mapOf(
                    "platformFeePercent" to validated,
                    "updatedByAdminEmail" to adminEmail,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            writeAuditLog(
                actorId = adminUid,
                actorEmail = adminEmail,
                action = "UPDATE_PLATFORM_FEE",
                targetCollection = "platformConfig",
                targetId = "pricing",
                summary = "Configured VAYALX Platform Fee to $validated% (bounded 1%–3% of product subtotal)."
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    // ==================== CUSTOMER PORTAL ====================

    fun observeActiveMarketplaceProducts(): Flow<List<Product>> =
        observeQuery(
            path = "products",
            query = db.collection("products").whereEqualTo("status", ProductStatus.ACTIVE.name),
            clazz = Product::class.java
        )

    fun observeCustomerCart(customerUid: String): Flow<List<CartItem>> =
        observeQuery(
            path = "users/$customerUid/cartItems",
            query = db.collection("users").document(customerUid).collection("cartItems"),
            clazz = CartItem::class.java
        )

    suspend fun upsertCartItem(product: Product, quantityKg: Int): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val productId = product.id.trim()
        val path = "users/$uid/cartItems/$productId"
        return try {
            require(productId.isNotBlank()) { "Invalid product reference." }
            require(product.farmerId.isNotBlank()) { "Invalid farmer reference." }
            require(product.pricePerKg > 0.0) { "Invalid product price." }
            require(quantityKg >= 1) { "Minimum order quantity is 1 whole kg." }
            require(quantityKg <= product.availableKg) { "Only ${product.availableKg} kg available in stock." }

            val safeFarmerName = product.farmerName.trim().let { if (it.length >= 2) it.take(80) else "Farmer" }
            val safeProductName = product.name.trim().let { if (it.length >= 2) it.take(80) else "Produce" }
            val safeDistrict = product.district.trim().let { if (it.length >= 2) it.take(60) else "Tamil Nadu" }

            val payload = mapOf(
                "productId" to productId,
                "farmerId" to product.farmerId.trim(),
                "farmerName" to safeFarmerName,
                "productName" to safeProductName,
                "pricePerKg" to product.pricePerKg,
                "quantityKg" to quantityKg,
                "district" to safeDistrict,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("users").document(uid).collection("cartItems").document(productId).set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun updateCartItemQuantity(item: CartItem, newQuantityKg: Int): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val productId = item.productId.ifBlank { item.id }.trim()
        if (productId.isBlank()) return Result.failure(IllegalArgumentException("Invalid cart item."))
        if (newQuantityKg <= 0) return removeCartItem(productId)
        val path = "users/$uid/cartItems/$productId"
        return try {
            val prodSnap = db.collection("products").document(productId).get().await()
            if (prodSnap.exists()) {
                val stock = (prodSnap.get("availableKg") as? Number)?.toInt() ?: 0
                require(newQuantityKg <= stock) { "Only $stock kg available in stock." }
            }
            val safeFarmerName = item.farmerName.trim().let { if (it.length >= 2) it.take(80) else "Farmer" }
            val safeProductName = item.productName.trim().let { if (it.length >= 2) it.take(80) else "Produce" }
            val safeDistrict = item.district.trim().let { if (it.length >= 2) it.take(60) else "Tamil Nadu" }
            val payload = mapOf(
                "productId" to productId,
                "farmerId" to item.farmerId.trim(),
                "farmerName" to safeFarmerName,
                "productName" to safeProductName,
                "pricePerKg" to item.pricePerKg,
                "quantityKg" to newQuantityKg,
                "district" to safeDistrict,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("users").document(uid).collection("cartItems").document(productId).set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun removeCartItem(productId: String): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val safeId = productId.trim()
        if (safeId.isBlank()) return Result.success(Unit)
        val path = "users/$uid/cartItems/$safeId"
        return try {
            db.collection("users").document(uid).collection("cartItems").document(safeId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun placeMultiFarmerOrder(
        customerAccount: UserAccount,
        cartItems: List<CartItem>,
        deliveryAddress: String,
        district: String,
        confirmedDeliveryCoord: GeoPointCoord? = null,
        paymentDetails: CustomerCheckoutPaymentDetails
    ): Result<Pair<String, PaymentStatus>> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        var path = "orders"
        return try {
            val validCartItems = cartItems
                .map { it.copy(productId = it.productId.ifBlank { it.id }.trim()) }
                .filter { it.productId.isNotBlank() && it.quantityKg >= 1 && it.pricePerKg > 0.0 }
            require(validCartItems.isNotEmpty()) { "Your cart is empty." }
            require(deliveryAddress.trim().length >= 5) { "Enter a valid delivery address." }

            // Strict UPI-Only Policy: Cash on Delivery, Cards, Net Banking, and manual payment refs are disabled
            val payValidation = PaymentValidationEngine.validateCustomerCheckoutPayment(paymentDetails)
            require(payValidation.isValid) {
                payValidation.firstError ?: "Please enter valid UPI payment details."
            }

            val safeCustomerName = customerAccount.fullName.trim().let { if (it.length >= 2) it.take(80) else "Customer" }
            val safeDistrict = district.trim().let { if (it.length >= 2) it.take(60) else "Tamil Nadu" }
            val safeAddress = deliveryAddress.trim().take(300)
            val validDropCoord = confirmedDeliveryCoord?.takeIf { it.isValid() }

            val platformFeePercent = getPlatformFeePercent()
            val snapshot = DeliveryPricingEngine.calculateCheckoutSnapshot(validCartItems, platformFeePercent)

            val orderRef = db.collection("orders").document()
            path = orderRef.path

            // Initiate strict UPI-only Razorpay server order (NEVER simulates CAPTURED on client)
            val paymentOutcome = paymentGateway.initiateUpiGatewayOrder(
                vayalxOrderId = orderRef.id,
                productSubtotalInr = snapshot.totalProductSubtotal,
                deliveryChargeInr = snapshot.totalDeliveryAllocation,
                platformFeeInr = snapshot.platformFeeAmount,
                platformFeePercent = snapshot.platformFeePercent,
                grandTotalInr = snapshot.grandTotal,
                paymentDetails = paymentDetails
            )

            // Decrement stock per item atomically inside a transaction
            db.runTransaction { tx ->
                val productSnaps = validCartItems.map { item ->
                    val ref = db.collection("products").document(item.productId)
                    ref to tx.get(ref)
                }
                productSnaps.forEachIndexed { idx, (ref, snap) ->
                    val item = validCartItems[idx]
                    if (!snap.exists()) {
                        throw IllegalStateException("${item.productName} is no longer available.")
                    }
                    val currentStock = (snap.get("availableKg") as? Number)?.toInt() ?: 0
                    if (currentStock < item.quantityKg) {
                        throw IllegalStateException("Insufficient stock for ${item.productName} ($currentStock kg left).")
                    }
                    tx.update(
                        ref,
                        mapOf(
                            "availableKg" to (currentStock - item.quantityKg),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
            }.await()

            val initialPaymentStatus = paymentOutcome.recordedStatus // CREATED or PENDING (never simulated CAPTURED)
            val farmerIdsList = snapshot.farmerGroups.map { it.farmerId }

            val orderPayload = mutableMapOf<String, Any>(
                "customerId" to uid,
                "customerName" to safeCustomerName,
                "deliveryAddress" to safeAddress,
                "district" to safeDistrict,
                "farmerIds" to farmerIdsList,
                "totalProductSubtotal" to snapshot.totalProductSubtotal,
                "totalDeliveryAllocation" to snapshot.totalDeliveryAllocation,
                "platformFeePercent" to snapshot.platformFeePercent,
                "platformFeeAmount" to snapshot.platformFeeAmount,
                "grandTotal" to snapshot.grandTotal,
                "paymentStatus" to initialPaymentStatus.name,
                "orderStatus" to OrderStatus.AWAITING_FARMER.name,
                "settlementStatus" to SettlementStatus.NOT_ELIGIBLE.name,
                "customerReceiptConfirmed" to false,
                "deliveryVerifiedByAdmin" to false,
                "disputeStatus" to "NONE",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (validDropCoord != null) {
                orderPayload["deliveryLatitude"] = validDropCoord.latitude
                orderPayload["deliveryLongitude"] = validDropCoord.longitude
            }
            orderRef.set(orderPayload).await()

            val paymentRef = db.collection("payments").document()
            val instrumentSummary = paymentDetails.toSafeMaskedSummary().take(120)
            val paymentPayload = mutableMapOf<String, Any>(
                "orderId" to orderRef.id,
                "customerId" to uid,
                "amount" to snapshot.grandTotal,
                "currency" to "INR",
                "gatewayProvider" to "RAZORPAY",
                "paymentMethod" to "UPI",
                "payerInstrumentSummary" to instrumentSummary,
                "billingPhone" to paymentDetails.billingPhone.trim().take(20),
                "billingEmail" to paymentDetails.billingEmail.trim().take(120),
                "gatewaySignatureVerified" to false,
                "status" to initialPaymentStatus.name,
                "verificationNote" to paymentOutcome.note.take(300),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (!paymentOutcome.gatewayOrderId.isNullOrBlank()) {
                paymentPayload["gatewayOrderId"] = paymentOutcome.gatewayOrderId
            }
            paymentRef.set(paymentPayload).await()

            // Create Order-keyed Controlled Settlement Review Request (starts NOT_ELIGIBLE — NEVER released on payment!)
            val settlementReqPayload = mapOf(
                "orderId" to orderRef.id,
                "paymentId" to paymentRef.id,
                "customerId" to uid,
                "customerName" to safeCustomerName,
                "farmerIds" to farmerIdsList,
                "deliveryPartnerIds" to emptyList<String>(),
                "paymentStatus" to initialPaymentStatus.name,
                "orderStatus" to OrderStatus.AWAITING_FARMER.name,
                "deliveryStatus" to DeliveryStatus.WAITING_FOR_ASSIGNMENT.name,
                "customerReceiptConfirmed" to false,
                "deliveryVerifiedByAdmin" to false,
                "refundDisputeStatus" to "NONE",
                "farmerAllocation" to snapshot.totalProductSubtotal,
                "deliveryAllocation" to snapshot.totalDeliveryAllocation,
                "platformFeePercent" to snapshot.platformFeePercent,
                "platformFeeAmount" to snapshot.platformFeeAmount,
                "grandTotal" to snapshot.grandTotal,
                "settlementStatus" to SettlementStatus.NOT_ELIGIBLE.name,
                "transferStatus" to SettlementStatus.NOT_ELIGIBLE.name,
                "idempotencyKey" to "vayalx_settle_${orderRef.id}",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("settlementRequests").document(orderRef.id).set(settlementReqPayload).await()

            // Create independent per-farmer order groups (100% produce subtotal belongs to Farmer, zero fee deduction)
            snapshot.farmerGroups.forEach { fg ->
                val groupRef = db.collection("farmerOrderGroups").document()
                val summary = fg.items.joinToString("; ") { "${it.productName} (${it.quantityKg} kg @ ₹${it.pricePerKg})" }
                val farmerSnap = runCatching {
                    db.collection("farmerProfiles").document(fg.farmerId).get().await()
                }.getOrNull()
                val farmerConfirmedPickup = if (farmerSnap?.getBoolean("pickupLocationConfirmed") == true) {
                    val lat = farmerSnap.getDouble("latitude")
                    val lng = farmerSnap.getDouble("longitude")
                    if (lat != null && lng != null) GeoPointCoord(lat, lng).takeIf { it.isValid() } else null
                } else null

                val groupPayload = mutableMapOf<String, Any>(
                    "orderId" to orderRef.id,
                    "farmerId" to fg.farmerId,
                    "farmerName" to fg.farmerName.trim().let { if (it.length >= 2) it.take(80) else "Farmer" },
                    "customerId" to uid,
                    "customerName" to safeCustomerName,
                    "district" to fg.district.trim().let { if (it.length >= 2) it.take(60) else safeDistrict },
                    "deliveryAddress" to safeAddress,
                    "itemsSummary" to summary.take(1000),
                    "totalKg" to fg.totalKg,
                    "appliedRatePerKg" to fg.appliedRatePerKg,
                    "deliveryAllocation" to fg.deliveryAllocation,
                    "productSubtotal" to fg.productSubtotal,
                    "platformFeePercent" to fg.platformFeePercent,
                    "platformFeeAmount" to fg.platformFeeAmount,
                    "groupStatus" to FarmerGroupStatus.PENDING.name,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (farmerConfirmedPickup != null) {
                    groupPayload["pickupLatitude"] = farmerConfirmedPickup.latitude
                    groupPayload["pickupLongitude"] = farmerConfirmedPickup.longitude
                }
                if (validDropCoord != null) {
                    groupPayload["deliveryLatitude"] = validDropCoord.latitude
                    groupPayload["deliveryLongitude"] = validDropCoord.longitude
                }
                groupRef.set(groupPayload).await()

                emitSafeNotification(
                    recipientId = fg.farmerId,
                    category = "ORDER",
                    title = "New Prepaid UPI Order",
                    body = "You received a ${fg.totalKg} kg order (100% produce share: ₹${fg.productSubtotal}). Settlement enters Admin Review after delivery & receipt confirmation."
                )
            }

            // Clear customer cart
            validCartItems.forEach { item ->
                runCatching {
                    db.collection("users").document(uid).collection("cartItems").document(item.productId).delete().await()
                }
            }

            Result.success(orderRef.id to initialPaymentStatus)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    fun observeCustomerOrders(customerUid: String): Flow<List<OrderRecord>> =
        observeQuery(
            path = "orders",
            query = db.collection("orders").whereEqualTo("customerId", customerUid),
            clazz = OrderRecord::class.java
        )

    fun observeCustomerOrderGroups(customerUid: String): Flow<List<FarmerOrderGroup>> =
        observeQuery(
            path = "farmerOrderGroups",
            query = db.collection("farmerOrderGroups").whereEqualTo("customerId", customerUid),
            clazz = FarmerOrderGroup::class.java
        )

    suspend fun cancelEligibleOrder(order: OrderRecord, reason: String): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "orders/${order.id}"
        return try {
            require(order.customerId == uid) { "Cannot cancel another user's order." }
            require(order.parsedOrderStatus == OrderStatus.AWAITING_FARMER || order.parsedOrderStatus == OrderStatus.ACCEPTED) {
                "Order is no longer eligible for cancellation."
            }
            val cleanReason = reason.trim().ifBlank { "Cancelled by customer" }.take(300)
            db.collection("orders").document(order.id).update(
                mapOf(
                    "orderStatus" to OrderStatus.CANCELLED.name,
                    "settlementStatus" to SettlementStatus.REVERSED.name,
                    "cancellationReason" to cleanReason,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            runCatching {
                db.collection("settlementRequests").document(order.id).update(
                    mapOf(
                        "orderStatus" to OrderStatus.CANCELLED.name,
                        "settlementStatus" to SettlementStatus.REVERSED.name,
                        "transferStatus" to SettlementStatus.REVERSED.name,
                        "refundDisputeStatus" to "REFUND_REQUESTED",
                        "decisionReason" to cleanReason,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    /**
     * Controlled Settlement Step 9: Customer confirms receipt of a DELIVERED order.
     * Advances settlement to AWAITING_ADMIN_REVIEW only when payment is CAPTURED and no dispute/refund exists.
     */
    suspend fun confirmCustomerReceipt(order: OrderRecord): Result<String> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "orders/${order.id}"
        return try {
            require(order.customerId == uid) { "Only the ordering customer can confirm receipt." }
            require(order.parsedOrderStatus == OrderStatus.DELIVERED) { "Receipt can only be confirmed after delivery is completed." }
            require(!order.customerReceiptConfirmed) { "Receipt has already been confirmed for this order." }

            val canEnterReview = SettlementPolicyEngine.canEnterAdminReview(
                paymentStatus = order.parsedPaymentStatus,
                orderStatus = order.parsedOrderStatus,
                deliveryStatus = DeliveryStatus.DELIVERED,
                receiptVerified = true,
                refundDisputeStatus = order.disputeStatus,
                currentSettlementStatus = order.parsedSettlementStatus
            )
            val nextSettlementStatus = if (canEnterReview) {
                SettlementStatus.AWAITING_ADMIN_REVIEW
            } else {
                order.parsedSettlementStatus
            }

            db.collection("orders").document(order.id).update(
                mapOf(
                    "customerReceiptConfirmed" to true,
                    "settlementStatus" to nextSettlementStatus.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            runCatching {
                db.collection("settlementRequests").document(order.id).update(
                    mapOf(
                        "customerReceiptConfirmed" to true,
                        "settlementStatus" to nextSettlementStatus.name,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            val msg = if (canEnterReview) {
                "Delivery receipt confirmed. Settlement has entered Administrator Review."
            } else {
                "Delivery receipt confirmed. Settlement remains ${nextSettlementStatus.labelEn} until UPI gateway capture is verified."
            }
            Result.success(msg)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    /**
     * Section F: Customer reports a product problem -> creates linked complaint + refund review
     * and pauses settlement in DISPUTED state without automatically reversing all parties.
     */
    suspend fun reportOrderProductIssue(order: OrderRecord, issueDetails: String): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "orders/${order.id}"
        return try {
            val clean = issueDetails.trim()
            require(clean.length >= 5) { "Please describe the product issue (at least 5 characters)." }
            val policy = SettlementPolicyEngine.evaluateExceptionImpact(ExceptionScenario.CUSTOMER_PRODUCT_DISPUTE)

            db.collection("complaints").document().set(
                mapOf(
                    "reporterId" to uid,
                    "reporterRole" to UserRole.CUSTOMER.apiValue,
                    "subject" to "Product Issue — Order #${order.id.take(8)}",
                    "details" to clean.take(800),
                    "orderId" to order.id,
                    "status" to "OPEN",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            db.collection("refunds").document().set(
                mapOf(
                    "orderId" to order.id,
                    "paymentId" to "pay_${order.id.take(24)}",
                    "customerId" to uid,
                    "amount" to order.grandTotal,
                    "reason" to "Product issue dispute: ${clean.take(260)}",
                    "status" to "REQUESTED",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            db.collection("orders").document(order.id).update(
                mapOf(
                    "orderStatus" to policy.resultingOrderStatus.name,
                    "disputeStatus" to "OPEN",
                    "settlementStatus" to policy.resultingSettlementStatus.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            runCatching {
                db.collection("settlementRequests").document(order.id).update(
                    mapOf(
                        "orderStatus" to policy.resultingOrderStatus.name,
                        "refundDisputeStatus" to policy.resultingDisputeStatus,
                        "settlementStatus" to policy.resultingSettlementStatus.name,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun submitProductReview(
        product: Product,
        customerAccount: UserAccount,
        rating: Int,
        comment: String
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val docRef = db.collection("reviews").document()
        return try {
            require(rating in 1..5) { "Rating must be 1 to 5 stars." }
            require(comment.trim().length in 2..400) { "Review comment must be 2–400 characters." }
            docRef.set(
                mapOf(
                    "productId" to product.id,
                    "farmerId" to product.farmerId,
                    "customerId" to uid,
                    "customerName" to customerAccount.fullName,
                    "rating" to rating,
                    "comment" to comment.trim(),
                    "status" to "PUBLISHED",
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    fun observePublishedReviews(): Flow<List<ReviewRecord>> =
        observeQuery(
            path = "reviews",
            query = db.collection("reviews").whereEqualTo("status", "PUBLISHED"),
            clazz = ReviewRecord::class.java
        )

    // ==================== DELIVERY PARTNER PORTAL ====================

    fun observeAvailableDeliveryAssignments(): Flow<List<DeliveryAssignment>> =
        observeQuery(
            path = "deliveryAssignments",
            query = db.collection("deliveryAssignments")
                .whereEqualTo("status", DeliveryStatus.WAITING_FOR_ASSIGNMENT.name),
            clazz = DeliveryAssignment::class.java
        )

    fun observePartnerDeliveries(partnerUid: String): Flow<List<DeliveryAssignment>> =
        observeQuery(
            path = "deliveryAssignments",
            query = db.collection("deliveryAssignments")
                .whereEqualTo("assignedPartnerId", partnerUid),
            clazz = DeliveryAssignment::class.java
        )

    fun observeCustomerDeliveries(customerUid: String): Flow<List<DeliveryAssignment>> =
        observeQuery(
            path = "deliveryAssignments",
            query = db.collection("deliveryAssignments")
                .whereEqualTo("customerId", customerUid),
            clazz = DeliveryAssignment::class.java
        )

    /**
     * Atomic backend transaction preventing multiple delivery partners from accepting the same assignment.
     */
    suspend fun claimDeliveryAssignmentAtomically(
        assignmentId: String,
        partnerAccount: UserAccount
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "deliveryAssignments/$assignmentId"
        return try {
            val ref = db.collection("deliveryAssignments").document(assignmentId)
            val timeLabel = SimpleDateFormat("dd MMM HH:mm", Locale.US).format(Date())
            db.runTransaction { tx ->
                val snap = tx.get(ref)
                if (!snap.exists()) throw IllegalStateException("Assignment no longer exists.")
                val currentStatus = snap.getString("status") ?: ""
                val currentPartner = snap.getString("assignedPartnerId") ?: ""
                if (currentStatus != DeliveryStatus.WAITING_FOR_ASSIGNMENT.name || currentPartner.isNotEmpty()) {
                    throw IllegalStateException("This delivery was already claimed by another partner.")
                }
                val oldTimeline = (snap.get("timeline") as? List<*>)?.filterIsInstance<String>() ?: emptyList()
                val newTimeline = (oldTimeline + "ACCEPTED by ${partnerAccount.fullName} · $timeLabel").takeLast(20)
                tx.update(
                    ref,
                    mapOf(
                        "assignedPartnerId" to uid,
                        "assignedPartnerName" to partnerAccount.fullName,
                        "status" to DeliveryStatus.ACCEPTED.name,
                        "timeline" to newTimeline,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun advanceDeliveryStatus(
        assignment: DeliveryAssignment,
        nextStatus: DeliveryStatus,
        failureReason: String? = null
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "deliveryAssignments/${assignment.id}"
        return try {
            require(assignment.assignedPartnerId == uid) { "Only the assigned partner can update this delivery." }
            require(DeliveryWorkflowEngine.canTransition(assignment.parsedStatus, nextStatus)) {
                "Invalid delivery status transition from ${assignment.parsedStatus} to $nextStatus."
            }
            val timeLabel = SimpleDateFormat("dd MMM HH:mm", Locale.US).format(Date())
            val newTimeline = (assignment.timeline + "${nextStatus.name} · $timeLabel").takeLast(20)

            val updates = mutableMapOf<String, Any>(
                "status" to nextStatus.name,
                "timeline" to newTimeline,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (!failureReason.isNullOrBlank()) {
                updates["failureReason"] = failureReason.trim().take(300)
            }
            db.collection("deliveryAssignments").document(assignment.id).update(updates).await()

            if (nextStatus == DeliveryStatus.PICKED_UP) {
                db.collection("farmerOrderGroups").document(assignment.groupId).update(
                    mapOf(
                        "groupStatus" to FarmerGroupStatus.PICKED_UP.name,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
                runCatching {
                    db.collection("settlementRequests").document(assignment.orderId).update(
                        mapOf(
                            "deliveryPartnerIds" to FieldValue.arrayUnion(uid),
                            "deliveryStatus" to DeliveryStatus.PICKED_UP.name,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            } else if (nextStatus == DeliveryStatus.OUT_FOR_DELIVERY) {
                runCatching {
                    db.collection("orders").document(assignment.orderId).update(
                        mapOf(
                            "orderStatus" to OrderStatus.OUT_FOR_DELIVERY.name,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                    db.collection("settlementRequests").document(assignment.orderId).update(
                        mapOf(
                            "deliveryPartnerIds" to FieldValue.arrayUnion(uid),
                            "orderStatus" to OrderStatus.OUT_FOR_DELIVERY.name,
                            "deliveryStatus" to DeliveryStatus.OUT_FOR_DELIVERY.name,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            } else if (nextStatus == DeliveryStatus.DELIVERED) {
                db.collection("farmerOrderGroups").document(assignment.groupId).update(
                    mapOf(
                        "groupStatus" to FarmerGroupStatus.COMPLETED.name,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
                // Controlled Settlement Workflow: delivery completion updates status to DELIVERED
                // Settlement stays NOT_ELIGIBLE until Customer confirms receipt (or Admin verifies completion)!
                runCatching {
                    db.collection("orders").document(assignment.orderId).update(
                        mapOf(
                            "orderStatus" to OrderStatus.DELIVERED.name,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                    db.collection("settlementRequests").document(assignment.orderId).update(
                        mapOf(
                            "deliveryPartnerIds" to FieldValue.arrayUnion(uid),
                            "orderStatus" to OrderStatus.DELIVERED.name,
                            "deliveryStatus" to DeliveryStatus.DELIVERED.name,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            } else if (nextStatus == DeliveryStatus.FAILED) {
                // Section F: Delivery failure places order into DISPUTED review state; do NOT auto-reverse all parties!
                val policy = SettlementPolicyEngine.evaluateExceptionImpact(ExceptionScenario.DELIVERY_FAILED)
                runCatching {
                    db.collection("orders").document(assignment.orderId).update(
                        mapOf(
                            "orderStatus" to policy.resultingOrderStatus.name,
                            "disputeStatus" to "OPEN",
                            "settlementStatus" to policy.resultingSettlementStatus.name,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                    db.collection("settlementRequests").document(assignment.orderId).update(
                        mapOf(
                            "deliveryPartnerIds" to FieldValue.arrayUnion(uid),
                            "orderStatus" to policy.resultingOrderStatus.name,
                            "deliveryStatus" to DeliveryStatus.FAILED.name,
                            "refundDisputeStatus" to policy.resultingDisputeStatus,
                            "settlementStatus" to policy.resultingSettlementStatus.name,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            }

            if (nextStatus.terminal) {
                runCatching {
                    LiveTrackingRepository(db).markTrackingStopped(assignment.id, nextStatus)
                }
            }

            emitSafeNotification(
                recipientId = assignment.customerId,
                category = "DELIVERY",
                title = if (nextStatus == DeliveryStatus.DELIVERED) "Order Delivered — Confirm Receipt" else "Delivery Progress",
                body = when (nextStatus) {
                    DeliveryStatus.DELIVERED -> "Your prepaid UPI order has been delivered. Please tap Confirm Receipt in Orders so settlement can enter Admin Review."
                    DeliveryStatus.FAILED -> "Delivery encountered an issue and has been placed into Administrator review."
                    else -> "Your produce delivery is now ${nextStatus.labelEn}."
                }
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // ==================== GOVERNMENT SCHEMES (VERIFIED FARMERS + ADMINS) ====================

    fun observeGovernmentSchemes(): Flow<List<GovernmentScheme>> =
        observeQuery(
            path = "governmentSchemes",
            query = db.collection("governmentSchemes"),
            clazz = GovernmentScheme::class.java
        )

    suspend fun seedOfficialSchemesIfEmpty(adminEmail: String): Result<Int> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        return try {
            val existing = db.collection("governmentSchemes").limit(1).get().await()
            if (!existing.isEmpty) return Result.success(0)
            var count = 0
            OfficialSchemesCatalog.officialSchemes.forEach { scheme ->
                val payload = mapOf(
                    "nameEn" to scheme.nameEn,
                    "nameTa" to scheme.nameTa,
                    "level" to scheme.level,
                    "description" to scheme.description,
                    "eligibility" to scheme.eligibility,
                    "benefits" to scheme.benefits,
                    "requiredDocuments" to scheme.requiredDocuments,
                    "applicationInstructions" to scheme.applicationInstructions,
                    "officialWebsite" to scheme.officialWebsite,
                    "deadline" to scheme.deadline,
                    "sourceDepartment" to scheme.sourceDepartment,
                    "lastVerifiedDate" to scheme.lastVerifiedDate,
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                db.collection("governmentSchemes").document(scheme.id).set(payload).await()
                count++
            }
            writeAuditLog(uid, adminEmail, "SEED_OFFICIAL_SCHEMES", "governmentSchemes", "catalog", "Published $count official Central & TN schemes.")
            Result.success(count)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "governmentSchemes")
            Result.failure(e)
        }
    }

    suspend fun saveGovernmentScheme(adminEmail: String, scheme: GovernmentScheme): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val docRef = if (scheme.id.isBlank()) db.collection("governmentSchemes").document()
        else db.collection("governmentSchemes").document(scheme.id)
        return try {
            require(scheme.officialWebsite.startsWith("https://")) { "Official website must be an https:// government URL." }
            val payload = mapOf(
                "nameEn" to scheme.nameEn.trim(),
                "nameTa" to scheme.nameTa.trim(),
                "level" to scheme.level,
                "description" to scheme.description.trim(),
                "eligibility" to scheme.eligibility.trim(),
                "benefits" to scheme.benefits.trim(),
                "requiredDocuments" to scheme.requiredDocuments.trim(),
                "applicationInstructions" to scheme.applicationInstructions.trim(),
                "officialWebsite" to scheme.officialWebsite.trim(),
                "deadline" to scheme.deadline?.trim()?.ifBlank { null },
                "sourceDepartment" to scheme.sourceDepartment.trim(),
                "lastVerifiedDate" to scheme.lastVerifiedDate.trim(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            docRef.set(payload).await()
            writeAuditLog(uid, adminEmail, "UPSERT_SCHEME", "governmentSchemes", docRef.id, "Updated official scheme ${scheme.nameEn}")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docRef.path)
            Result.failure(e)
        }
    }

    // ==================== SETTLEMENTS, PAYMENTS, REFUNDS, COMPLAINTS, NOTIFICATIONS ====================

    fun observeUserSettlements(uid: String): Flow<List<SettlementRecord>> =
        observeQuery(
            path = "settlements",
            query = db.collection("settlements").whereEqualTo("recipientId", uid),
            clazz = SettlementRecord::class.java
        )

    fun observeUserNotifications(uid: String): Flow<List<NotificationItem>> =
        observeQuery(
            path = "notifications",
            query = db.collection("notifications").whereEqualTo("recipientId", uid),
            clazz = NotificationItem::class.java
        )

    suspend fun markNotificationRead(notificationId: String): Result<Unit> {
        val path = "notifications/$notificationId"
        return try {
            requireUid()
            db.collection("notifications").document(notificationId).update(
                mapOf("read" to true, "updatedAt" to FieldValue.serverTimestamp())
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun submitComplaint(
        reporterRole: UserRole,
        subject: String,
        details: String,
        orderId: String? = null
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val docRef = db.collection("complaints").document()
        return try {
            require(subject.trim().length in 3..120) { "Subject must be 3–120 characters." }
            require(details.trim().length in 5..800) { "Details must be 5–800 characters." }
            val payload = mapOf(
                "reporterId" to uid,
                "reporterRole" to reporterRole.apiValue,
                "subject" to subject.trim(),
                "details" to details.trim(),
                "orderId" to orderId?.trim()?.ifBlank { null },
                "status" to "OPEN",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun requestRefund(order: OrderRecord, reason: String): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val docRef = db.collection("refunds").document()
        return try {
            require(reason.trim().length >= 3) { "Provide a reason for refund request." }
            docRef.set(
                mapOf(
                    "orderId" to order.id,
                    "paymentId" to "pay_${order.id.take(24)}",
                    "customerId" to uid,
                    "amount" to order.grandTotal,
                    "reason" to reason.trim().take(300),
                    "status" to "REQUESTED",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    // ==================== ADMINISTRATOR CONTROL CENTRE ====================

    fun observeAllUsersAdmin(): Flow<List<UserAccount>> =
        observeQuery("users", db.collection("users"), UserAccount::class.java)

    fun observeAllProductsAdmin(): Flow<List<Product>> =
        observeQuery("products", db.collection("products"), Product::class.java)

    fun observeAllOrdersAdmin(): Flow<List<OrderRecord>> =
        observeQuery("orders", db.collection("orders"), OrderRecord::class.java)

    fun observeAllDeliveriesAdmin(): Flow<List<DeliveryAssignment>> =
        observeQuery("deliveryAssignments", db.collection("deliveryAssignments"), DeliveryAssignment::class.java)

    fun observeAllPaymentsAdmin(): Flow<List<PaymentRecord>> =
        observeQuery("payments", db.collection("payments"), PaymentRecord::class.java)

    fun observeAllRefundsAdmin(): Flow<List<RefundRecord>> =
        observeQuery("refunds", db.collection("refunds"), RefundRecord::class.java)

    fun observeAllSettlementsAdmin(): Flow<List<SettlementRecord>> =
        observeQuery("settlements", db.collection("settlements"), SettlementRecord::class.java)

    fun observeAllSettlementRequestsAdmin(): Flow<List<SettlementReviewRequest>> =
        observeQuery("settlementRequests", db.collection("settlementRequests"), SettlementReviewRequest::class.java)

    fun observeAllComplaintsAdmin(): Flow<List<ComplaintRecord>> =
        observeQuery("complaints", db.collection("complaints"), ComplaintRecord::class.java)

    fun observeAuditLogsAdmin(): Flow<List<AuditLogRecord>> =
        observeQuery("auditLogs", db.collection("auditLogs"), AuditLogRecord::class.java)

    suspend fun adminUpdateVerification(
        adminEmail: String,
        targetUser: UserAccount,
        newStatus: VerificationStatus
    ): Result<Unit> {
        val adminUid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "users/${targetUser.userId}"
        return try {
            db.collection("users").document(targetUser.userId).update(
                mapOf(
                    "verificationStatus" to newStatus.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            if (targetUser.parsedRole == UserRole.FARMER) {
                val fpRef = db.collection("farmerProfiles").document(targetUser.userId)
                if (fpRef.get().await().exists()) {
                    fpRef.update(
                        mapOf(
                            "verified" to (newStatus == VerificationStatus.VERIFIED),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            }

            emitSafeNotification(
                recipientId = targetUser.userId,
                category = "VERIFICATION",
                title = "Account Verification ${newStatus.name}",
                body = if (newStatus == VerificationStatus.VERIFIED)
                    "Your VAYALX account is now verified."
                else
                    "Your verification status was updated to ${newStatus.name}."
            )
            writeAuditLog(
                actorId = adminUid,
                actorEmail = adminEmail,
                action = "UPDATE_VERIFICATION",
                targetCollection = "users",
                targetId = targetUser.userId,
                summary = "Set ${targetUser.role} account ${targetUser.fullName} verification to ${newStatus.name}"
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun adminUpdateBankVerification(
        adminEmail: String,
        targetUser: UserAccount,
        newStatus: VerificationStatus
    ): Result<Unit> {
        val adminUid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "users/${targetUser.userId}"
        return try {
            db.collection("users").document(targetUser.userId).update(
                mapOf(
                    "bankVerificationStatus" to newStatus.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            emitSafeNotification(
                recipientId = targetUser.userId,
                category = "VERIFICATION",
                title = "Bank Account ${newStatus.name}",
                body = if (newStatus == VerificationStatus.VERIFIED)
                    "Your bank account details have been verified by Administration."
                else
                    "Your bank account verification was marked ${newStatus.name}. Please update your details."
            )
            writeAuditLog(
                actorId = adminUid,
                actorEmail = adminEmail,
                action = "UPDATE_BANK_VERIFICATION",
                targetCollection = "users",
                targetId = targetUser.userId,
                summary = "Set Farmer ${targetUser.fullName} bank verification to ${newStatus.name}"
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    /**
     * Queries the backend payment verification endpoint for gateway-confirmed UPI CAPTURE.
     * NEVER simulates CAPTURED or releases settlements immediately on payment confirmation!
     */
    suspend fun adminSyncPaymentGatewayStatus(
        adminEmail: String,
        payment: PaymentRecord
    ): Result<String> {
        val adminUid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "payments/${payment.id}"
        return try {
            val outcome = paymentGateway.verifyUpiGatewayPayment(
                vayalxOrderId = payment.orderId,
                gatewayOrderId = payment.gatewayOrderId
            )
            if (!outcome.verifiedCaptured) {
                return Result.failure(IllegalStateException(outcome.note))
            }

            val updates = mutableMapOf<String, Any>(
                "status" to PaymentStatus.CAPTURED.name,
                "gatewaySignatureVerified" to true,
                "verificationNote" to outcome.note.take(300),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (!outcome.gatewayPaymentId.isNullOrBlank()) {
                updates["gatewayPaymentId"] = outcome.gatewayPaymentId.take(128)
            }
            if (!outcome.webhookEventId.isNullOrBlank()) {
                updates["webhookEventId"] = outcome.webhookEventId.take(128)
            }
            db.collection("payments").document(payment.id).update(updates).await()

            val orderRef = db.collection("orders").document(payment.orderId)
            val orderSnap = orderRef.get().await()
            if (orderSnap.exists()) {
                val order = orderSnap.toObject(OrderRecord::class.java)
                val readyForReview = order != null && SettlementPolicyEngine.canEnterAdminReview(
                    paymentStatus = PaymentStatus.CAPTURED,
                    orderStatus = order.parsedOrderStatus,
                    deliveryStatus = if (order.parsedOrderStatus == OrderStatus.DELIVERED) DeliveryStatus.DELIVERED else DeliveryStatus.WAITING_FOR_ASSIGNMENT,
                    receiptVerified = order.isReceiptVerified,
                    refundDisputeStatus = order.disputeStatus,
                    currentSettlementStatus = order.parsedSettlementStatus
                )
                val nextSettle = if (readyForReview) SettlementStatus.AWAITING_ADMIN_REVIEW else order?.parsedSettlementStatus ?: SettlementStatus.NOT_ELIGIBLE
                orderRef.update(
                    mapOf(
                        "paymentStatus" to PaymentStatus.CAPTURED.name,
                        "settlementStatus" to nextSettle.name,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
                runCatching {
                    db.collection("settlementRequests").document(payment.orderId).update(
                        mapOf(
                            "paymentStatus" to PaymentStatus.CAPTURED.name,
                            "settlementStatus" to nextSettle.name,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            }

            writeAuditLog(
                actorId = adminUid,
                actorEmail = adminEmail,
                action = "VERIFY_UPI_CAPTURE",
                targetCollection = "payments",
                targetId = payment.id,
                summary = "Gateway verified UPI CAPTURED for Order #${payment.orderId.take(8)} (${outcome.gatewayPaymentId ?: "verified"}). Settlement awaits delivery & admin review."
            )
            Result.success(outcome.note)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    /**
     * Step 9 Authorised Delivery Verification (Admin):
     * Marks a DELIVERED order as delivery-verified when customer has not tapped Confirm Receipt,
     * advancing the settlement to AWAITING_ADMIN_REVIEW if UPI payment is CAPTURED and clean.
     */
    suspend fun adminVerifyDeliveryCompletion(
        adminEmail: String,
        order: OrderRecord
    ): Result<String> {
        val adminUid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "orders/${order.id}"
        return try {
            require(order.parsedOrderStatus == OrderStatus.DELIVERED) {
                "Order must be in DELIVERED status before verifying completion."
            }
            val canReview = SettlementPolicyEngine.canEnterAdminReview(
                paymentStatus = order.parsedPaymentStatus,
                orderStatus = order.parsedOrderStatus,
                deliveryStatus = DeliveryStatus.DELIVERED,
                receiptVerified = true,
                refundDisputeStatus = order.disputeStatus,
                currentSettlementStatus = order.parsedSettlementStatus
            )
            val nextSettle = if (canReview) SettlementStatus.AWAITING_ADMIN_REVIEW else order.parsedSettlementStatus

            db.collection("orders").document(order.id).update(
                mapOf(
                    "deliveryVerifiedByAdmin" to true,
                    "settlementStatus" to nextSettle.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            runCatching {
                db.collection("settlementRequests").document(order.id).update(
                    mapOf(
                        "deliveryVerifiedByAdmin" to true,
                        "settlementStatus" to nextSettle.name,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            writeAuditLog(
                actorId = adminUid,
                actorEmail = adminEmail,
                action = "VERIFY_DELIVERY_COMPLETION",
                targetCollection = "orders",
                targetId = order.id,
                summary = "Authorised Admin delivery verification for Order #${order.id.take(8)}; settlement -> ${nextSettle.labelEn}."
            )
            Result.success("Delivery verified by Admin. Settlement status: ${nextSettle.labelEn}.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    /**
     * Controlled Settlement Workflow Steps 11–15:
     * Administrator reviews and approves release ONLY after full financial validation:
     * - Prevents duplicate approvals & duplicate transfers.
     * - Prevents transfers for unpaid, cancelled, disputed, or active-refund orders.
     * - Verifies immutable 3-party allocations (Farmer 100% subtotal, Delivery 100% delivery charge, VAYALX 1%–3% platform fee).
     * - Initiates Razorpay Route transfer (TRANSFER_INITIATED / TRANSFER_PENDING) — NEVER fakes SETTLED!
     */
    suspend fun adminApproveSettlementRelease(
        adminEmail: String,
        request: SettlementReviewRequest,
        reason: String
    ): Result<String> {
        val adminUid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "settlementRequests/${request.orderId}"
        return try {
            val reasonErr = SettlementPolicyEngine.validateAdminDecisionReason(reason)
            if (reasonErr != null) return Result.failure(IllegalArgumentException(reasonErr))
            val cleanReason = reason.trim()

            // Re-fetch authoritative records from Firestore so stale UI can never bypass validation
            val reqRef = db.collection("settlementRequests").document(request.orderId)
            val freshReq = reqRef.get().await().toObject(SettlementReviewRequest::class.java)
                ?: return Result.failure(IllegalStateException("Settlement review record not found."))
            val orderSnap = db.collection("orders").document(request.orderId).get().await()
            val order = orderSnap.toObject(OrderRecord::class.java)
                ?: return Result.failure(IllegalStateException("Associated order record not found."))

            // Check for any active refunds on this order
            val activeRefunds = db.collection("refunds")
                .whereEqualTo("orderId", request.orderId)
                .get()
                .await()
                .toObjects(RefundRecord::class.java)
                .filter { it.status in setOf("REQUESTED", "APPROVED", "PROCESSED") }
            if (activeRefunds.isNotEmpty()) {
                return Result.failure(IllegalStateException("Settlement blocked: an active refund (${activeRefunds.first().status}) exists for this order."))
            }

            // Run centralized financial policy gate (cannot be bypassed by Admin)
            val eligibility = SettlementPolicyEngine.evaluateApprovalEligibility(
                request = freshReq,
                expectedSubtotal = order.totalProductSubtotal,
                expectedDelivery = order.totalDeliveryAllocation,
                expectedFeePercent = order.platformFeePercent
            )
            if (eligibility is SettlementEligibilityResult.Blocked) {
                return Result.failure(IllegalStateException(eligibility.summary))
            }

            // Step 12: Record APPROVED state atomically with decision reason
            reqRef.update(
                mapOf(
                    "settlementStatus" to SettlementStatus.APPROVED.name,
                    "reviewedByAdminEmail" to adminEmail,
                    "decisionReason" to cleanReason,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            // Gather per-farmer & delivery partner payout instructions
            val groups = db.collection("farmerOrderGroups")
                .whereEqualTo("orderId", request.orderId)
                .get()
                .await()
                .toObjects(FarmerOrderGroup::class.java)
            val assignByGroup = db.collection("deliveryAssignments")
                .whereEqualTo("orderId", request.orderId)
                .get()
                .await()
                .toObjects(DeliveryAssignment::class.java)
                .associateBy { it.groupId }
            val paymentRecord = db.collection("payments")
                .whereEqualTo("orderId", request.orderId)
                .get()
                .await()
                .toObjects(PaymentRecord::class.java)
                .firstOrNull()

            val routeRecipients = mutableListOf<RouteTransferRecipient>()
            groups.forEach { fg ->
                val farmerUser = runCatching {
                    db.collection("users").document(fg.farmerId).get().await().toObject(UserAccount::class.java)
                }.getOrNull()
                if (farmerUser?.hasBankDetails == true) {
                    routeRecipients += RouteTransferRecipient(
                        recipientId = fg.farmerId,
                        recipientRole = UserRole.FARMER.apiValue,
                        amountInPaise = (fg.productSubtotal * 100).toLong(),
                        accountHolderName = farmerUser.bankAccountHolderName.orEmpty(),
                        bankIfscCode = farmerUser.bankIfscCode.orEmpty(),
                        maskedAccount = farmerUser.maskedBankAccount,
                        upiId = farmerUser.bankUpiId
                    )
                }
                val partnerId = assignByGroup[fg.id]?.assignedPartnerId.orEmpty()
                if (partnerId.isNotBlank()) {
                    val partnerUser = runCatching {
                        db.collection("users").document(partnerId).get().await().toObject(UserAccount::class.java)
                    }.getOrNull()
                    if (partnerUser?.hasBankDetails == true) {
                        routeRecipients += RouteTransferRecipient(
                            recipientId = partnerId,
                            recipientRole = UserRole.DELIVERY_PARTNER.apiValue,
                            amountInPaise = (fg.deliveryAllocation * 100).toLong(),
                            accountHolderName = partnerUser.bankAccountHolderName.orEmpty(),
                            bankIfscCode = partnerUser.bankIfscCode.orEmpty(),
                            maskedAccount = partnerUser.maskedBankAccount,
                            upiId = partnerUser.bankUpiId
                        )
                    }
                }
            }

            // Step 13: Initiate supported Razorpay Route transfer (NEVER marks SETTLED without verified webhook!)
            val transferOutcome = paymentGateway.initiateRouteTransfers(
                vayalxOrderId = request.orderId,
                paymentId = freshReq.paymentId,
                gatewayOrderId = paymentRecord?.gatewayOrderId,
                idempotencyKey = freshReq.idempotencyKey.ifBlank { "vayalx_settle_${request.orderId}" },
                adminEmail = adminEmail,
                decisionReason = cleanReason,
                farmerAllocationInr = freshReq.farmerAllocation,
                deliveryAllocationInr = freshReq.deliveryAllocation,
                platformFeeInr = freshReq.platformFeeAmount,
                recipients = routeRecipients
            )

            // Step 14: Persist transfer initiation status (TRANSFER_INITIATED or TRANSFER_PENDING)
            val transferUpdates = mutableMapOf<String, Any>(
                "settlementStatus" to transferOutcome.transferStatus.name,
                "transferStatus" to transferOutcome.transferStatus.name,
                "providerNote" to transferOutcome.note.take(350),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (!transferOutcome.gatewayTransferId.isNullOrBlank()) {
                transferUpdates["gatewayTransferId"] = transferOutcome.gatewayTransferId.take(128)
            }
            reqRef.update(transferUpdates).await()

            db.collection("orders").document(request.orderId).update(
                mapOf(
                    "settlementStatus" to transferOutcome.transferStatus.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            // Step 15: Record per-recipient settlement records & immutable 3-party financial ledger entries
            val existingSettles = db.collection("settlements")
                .whereEqualTo("orderId", request.orderId)
                .get()
                .await()
                .toObjects(SettlementRecord::class.java)

            groups.forEach { fg ->
                // 1. Farmer allocation (100% produce subtotal — zero platform fee deduction)
                val farmerAlready = existingSettles.any {
                    it.groupId == fg.id && it.recipientRole == UserRole.FARMER.apiValue
                }
                if (!farmerAlready) {
                    val fSettle = mutableMapOf<String, Any>(
                        "orderId" to request.orderId,
                        "groupId" to fg.id,
                        "recipientId" to fg.farmerId,
                        "recipientRole" to UserRole.FARMER.apiValue,
                        "amount" to fg.productSubtotal,
                        "status" to transferOutcome.transferStatus.name,
                        "decisionReason" to cleanReason,
                        "referenceNote" to "100% produce share (${fg.totalKg} kg) — ${transferOutcome.transferStatus.labelEn}".take(200),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    if (!transferOutcome.gatewayTransferId.isNullOrBlank()) {
                        fSettle["gatewayTransferId"] = transferOutcome.gatewayTransferId.take(128)
                    }
                    db.collection("settlements").document().set(fSettle).await()

                    db.collection("ledgerEntries").document().set(
                        mapOf(
                            "orderId" to request.orderId,
                            "groupId" to fg.id,
                            "entryType" to "PRODUCT_SUBTOTAL",
                            "payerId" to order.customerId,
                            "beneficiaryId" to fg.farmerId,
                            "amount" to fg.productSubtotal,
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
                emitSafeNotification(
                    recipientId = fg.farmerId,
                    category = "SETTLEMENT",
                    title = "Settlement ${transferOutcome.transferStatus.labelEn}",
                    body = "Admin approved Order #${request.orderId.take(8)}. Your 100% produce earnings (₹${fg.productSubtotal}) status: ${transferOutcome.transferStatus.labelEn}."
                )

                // 2. Delivery Partner allocation (100% delivery charge — zero platform fee deduction)
                val partnerId = assignByGroup[fg.id]?.assignedPartnerId?.takeIf { it.isNotBlank() } ?: "DELIVERY_POOL"
                val driverAlready = existingSettles.any {
                    it.groupId == fg.id && it.recipientRole == UserRole.DELIVERY_PARTNER.apiValue
                }
                if (!driverAlready) {
                    val dSettle = mutableMapOf<String, Any>(
                        "orderId" to request.orderId,
                        "groupId" to fg.id,
                        "recipientId" to partnerId,
                        "recipientRole" to UserRole.DELIVERY_PARTNER.apiValue,
                        "amount" to fg.deliveryAllocation,
                        "status" to transferOutcome.transferStatus.name,
                        "decisionReason" to cleanReason,
                        "referenceNote" to "100% delivery earnings (${fg.totalKg} kg) — ${transferOutcome.transferStatus.labelEn}".take(200),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    if (!transferOutcome.gatewayTransferId.isNullOrBlank()) {
                        dSettle["gatewayTransferId"] = transferOutcome.gatewayTransferId.take(128)
                    }
                    db.collection("settlements").document().set(dSettle).await()

                    db.collection("ledgerEntries").document().set(
                        mapOf(
                            "orderId" to request.orderId,
                            "groupId" to fg.id,
                            "entryType" to "DELIVERY_ALLOCATION",
                            "payerId" to order.customerId,
                            "beneficiaryId" to partnerId,
                            "amount" to fg.deliveryAllocation,
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
                if (partnerId != "DELIVERY_POOL") {
                    emitSafeNotification(
                        recipientId = partnerId,
                        category = "SETTLEMENT",
                        title = "Delivery Payout ${transferOutcome.transferStatus.labelEn}",
                        body = "Admin approved Order #${request.orderId.take(8)}. Your 100% delivery share (₹${fg.deliveryAllocation}) status: ${transferOutcome.transferStatus.labelEn}."
                    )
                }
            }

            // 3. VAYALX Platform Revenue ledger entry (1%–3% paid by customer on top, never deducted from farmer/driver)
            if (freshReq.platformFeeAmount > 0.0) {
                db.collection("ledgerEntries").document().set(
                    mapOf(
                        "orderId" to request.orderId,
                        "groupId" to "platform_${request.orderId.take(24)}",
                        "entryType" to "PLATFORM_FEE",
                        "payerId" to order.customerId,
                        "beneficiaryId" to "VAYALX_PLATFORM",
                        "amount" to freshReq.platformFeeAmount,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            writeAuditLog(
                actorId = adminUid,
                actorEmail = adminEmail,
                action = "APPROVE_CONTROLLED_SETTLEMENT",
                targetCollection = "settlementRequests",
                targetId = request.orderId,
                summary = "Approved Order #${request.orderId.take(8)} (Farmer ₹${freshReq.farmerAllocation}, Driver ₹${freshReq.deliveryAllocation}, Platform ₹${freshReq.platformFeeAmount}) -> ${transferOutcome.transferStatus.name}. Reason: $cleanReason".take(400)
            )
            Result.success("Settlement approved -> ${transferOutcome.transferStatus.labelEn}. ${transferOutcome.note}")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    /**
     * Administrator rejects a settlement review request with a mandatory recorded reason.
     */
    suspend fun adminRejectSettlementRelease(
        adminEmail: String,
        request: SettlementReviewRequest,
        reason: String
    ): Result<Unit> {
        val adminUid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "settlementRequests/${request.orderId}"
        return try {
            val reasonErr = SettlementPolicyEngine.validateAdminDecisionReason(reason)
            if (reasonErr != null) return Result.failure(IllegalArgumentException(reasonErr))
            val cleanReason = reason.trim()

            require(!request.parsedSettlementStatus.isAlreadyApprovedOrDisbursing) {
                "Cannot reject a settlement that is already ${request.parsedSettlementStatus.labelEn}."
            }

            db.collection("settlementRequests").document(request.orderId).update(
                mapOf(
                    "settlementStatus" to SettlementStatus.REVERSED.name,
                    "transferStatus" to SettlementStatus.REVERSED.name,
                    "reviewedByAdminEmail" to adminEmail,
                    "decisionReason" to cleanReason,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            runCatching {
                db.collection("orders").document(request.orderId).update(
                    mapOf(
                        "settlementStatus" to SettlementStatus.REVERSED.name,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            writeAuditLog(
                actorId = adminUid,
                actorEmail = adminEmail,
                action = "REJECT_SETTLEMENT",
                targetCollection = "settlementRequests",
                targetId = request.orderId,
                summary = "Rejected settlement for Order #${request.orderId.take(8)}. Reason: $cleanReason".take(400)
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    /**
     * Syncs provider webhook transfer status (TRANSFER_INITIATED / TRANSFER_PENDING -> SETTLED / FAILED / REVERSED).
     */
    suspend fun adminSyncSettlementTransferStatus(
        adminEmail: String,
        request: SettlementReviewRequest
    ): Result<String> {
        val adminUid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "settlementRequests/${request.orderId}"
        return try {
            val outcome = paymentGateway.fetchRouteTransferStatus(request.gatewayTransferId)
            if (outcome.transferStatus != request.parsedTransferStatus &&
                SettlementPolicyEngine.canTransitionSettlement(request.parsedSettlementStatus, outcome.transferStatus)
            ) {
                db.collection("settlementRequests").document(request.orderId).update(
                    mapOf(
                        "settlementStatus" to outcome.transferStatus.name,
                        "transferStatus" to outcome.transferStatus.name,
                        "providerNote" to outcome.note.take(350),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
                runCatching {
                    db.collection("orders").document(request.orderId).update(
                        mapOf(
                            "settlementStatus" to outcome.transferStatus.name,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
                val settles = db.collection("settlements")
                    .whereEqualTo("orderId", request.orderId)
                    .get()
                    .await()
                    .toObjects(SettlementRecord::class.java)
                settles.forEach { st ->
                    runCatching {
                        db.collection("settlements").document(st.id).update(
                            mapOf(
                                "status" to outcome.transferStatus.name,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        ).await()
                    }
                }
                writeAuditLog(
                    actorId = adminUid,
                    actorEmail = adminEmail,
                    action = "SYNC_TRANSFER_WEBHOOK",
                    targetCollection = "settlementRequests",
                    targetId = request.orderId,
                    summary = "Synced Order #${request.orderId.take(8)} transfer status -> ${outcome.transferStatus.name}"
                )
            }
            Result.success(outcome.note)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun adminRejectPayment(adminEmail: String, payment: PaymentRecord): Result<Unit> {
        val adminUid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "payments/${payment.id}"
        return try {
            db.collection("payments").document(payment.id).update(
                mapOf(
                    "status" to PaymentStatus.FAILED.name,
                    "verificationNote" to "Marked Failed by Admin ($adminEmail) — gateway payment unconfirmed",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            val orderRef = db.collection("orders").document(payment.orderId)
            if (orderRef.get().await().exists()) {
                orderRef.update(
                    mapOf(
                        "paymentStatus" to PaymentStatus.FAILED.name,
                        "settlementStatus" to SettlementStatus.NOT_ELIGIBLE.name,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            runCatching {
                db.collection("settlementRequests").document(payment.orderId).update(
                    mapOf(
                        "paymentStatus" to PaymentStatus.FAILED.name,
                        "settlementStatus" to SettlementStatus.NOT_ELIGIBLE.name,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            writeAuditLog(
                actorId = adminUid,
                actorEmail = adminEmail,
                action = "MARK_PAYMENT_FAILED",
                targetCollection = "payments",
                targetId = payment.id,
                summary = "Marked UPI payment ₹${payment.amount} for Order #${payment.orderId.take(8)} FAILED"
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun adminModerateProduct(
        adminEmail: String,
        product: Product,
        newStatus: ProductStatus,
        featured: Boolean
    ): Result<Unit> {
        val adminUid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "products/${product.id}"
        return try {
            db.collection("products").document(product.id).update(
                mapOf(
                    "status" to newStatus.name,
                    "featured" to featured,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            writeAuditLog(adminUid, adminEmail, "MODERATE_PRODUCT", "products", product.id, "Set ${product.name} to ${newStatus.name}, featured=$featured")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun adminProcessRefund(adminEmail: String, refund: RefundRecord, newStatus: String): Result<Unit> {
        val adminUid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "refunds/${refund.id}"
        return try {
            val updates = mutableMapOf<String, Any>(
                "status" to newStatus,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (newStatus == "APPROVED") {
                val payment = db.collection("payments")
                    .whereEqualTo("orderId", refund.orderId)
                    .get()
                    .await()
                    .toObjects(PaymentRecord::class.java)
                    .firstOrNull()
                val gwOutcome = paymentGateway.initiateUpiRefund(
                    vayalxOrderId = refund.orderId,
                    paymentId = payment?.id ?: refund.paymentId,
                    gatewayPaymentId = payment?.gatewayPaymentId,
                    amountInr = refund.amount,
                    reason = refund.reason
                )
                if (!gwOutcome.gatewayRefundId.isNullOrBlank()) {
                    updates["gatewayRefundId"] = gwOutcome.gatewayRefundId.take(128)
                }
            }
            db.collection("refunds").document(refund.id).update(updates).await()

            val mappedRefundStatus = when (newStatus) {
                "APPROVED" -> "REFUND_APPROVED"
                "PROCESSED" -> "REFUND_PROCESSED"
                "REJECTED" -> "NONE"
                else -> "REFUND_REQUESTED"
            }
            runCatching {
                db.collection("settlementRequests").document(refund.orderId).update(
                    mapOf(
                        "refundDisputeStatus" to mappedRefundStatus,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            if (newStatus == "PROCESSED") {
                runCatching {
                    db.collection("orders").document(refund.orderId).update(
                        mapOf(
                            "paymentStatus" to PaymentStatus.REFUNDED.name,
                            "settlementStatus" to SettlementStatus.REVERSED.name,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
                db.collection("ledgerEntries").document().set(
                    mapOf(
                        "orderId" to refund.orderId,
                        "groupId" to "refund_${refund.id.take(24)}",
                        "entryType" to "REFUND",
                        "payerId" to "VAYALX_PLATFORM",
                        "beneficiaryId" to refund.customerId,
                        "amount" to refund.amount,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            writeAuditLog(adminUid, adminEmail, "UPDATE_REFUND", "refunds", refund.id, "Refund ${refund.id} marked $newStatus")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun adminResolveComplaint(
        adminEmail: String,
        complaint: ComplaintRecord,
        status: String,
        resolutionNote: String
    ): Result<Unit> {
        val adminUid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "complaints/${complaint.id}"
        return try {
            db.collection("complaints").document(complaint.id).update(
                mapOf(
                    "status" to status,
                    "resolutionNote" to resolutionNote.trim().take(500),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            writeAuditLog(adminUid, adminEmail, "RESOLVE_COMPLAINT", "complaints", complaint.id, "Complaint marked $status")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    /**
     * Self-service "Delete My Account" available to all 4 departments (Farmer, Customer,
     * Delivery Partner, Administrator). Permanently erases EVERY document and detail
     * belonging to the user from Firestore, including their users/{uid} record itself.
     */
    suspend fun deleteMyPersonalData(role: UserRole): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        return try {
            // 1. Delete all private subcollection docs (addresses, payout UPI/bank, vehicle/license)
            runCatching {
                val privSnap = db.collection("users").document(uid).collection("private").get().await()
                if (!privSnap.isEmpty) {
                    val batch = db.batch()
                    privSnap.documents.forEach { batch.delete(it.reference) }
                    batch.commit().await()
                }
            }

            // 2. Delete customer cart items & reviews if Customer
            if (role == UserRole.CUSTOMER) {
                runCatching {
                    val cartSnap = db.collection("users").document(uid).collection("cartItems").get().await()
                    if (!cartSnap.isEmpty) {
                        val batch = db.batch()
                        cartSnap.documents.forEach { batch.delete(it.reference) }
                        batch.commit().await()
                    }
                }
                runCatching {
                    val reviewSnap = db.collection("reviews").whereEqualTo("customerId", uid).get().await()
                    reviewSnap.documents.chunked(400).forEach { chunk ->
                        val batch = db.batch()
                        chunk.forEach { batch.delete(it.reference) }
                        batch.commit().await()
                    }
                }
            }

            // 3. Delete farmer storefront bio/profile & farmer's own products if Farmer
            if (role == UserRole.FARMER) {
                runCatching {
                    db.collection("farmerProfiles").document(uid).delete().await()
                }
                runCatching {
                    val prodSnap = db.collection("products").whereEqualTo("farmerId", uid).get().await()
                    prodSnap.documents.chunked(400).forEach { chunk ->
                        val batch = db.batch()
                        chunk.forEach { batch.delete(it.reference) }
                        batch.commit().await()
                    }
                }
            }

            // 4. Delete user's own notifications
            runCatching {
                val notifSnap = db.collection("notifications").whereEqualTo("recipientId", uid).get().await()
                notifSnap.documents.chunked(400).forEach { chunk ->
                    val batch = db.batch()
                    chunk.forEach { batch.delete(it.reference) }
                    batch.commit().await()
                }
            }

            // 5. Permanently delete the user's account document itself from Firestore
            db.collection("users").document(uid).delete().await()

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "users/$uid")
            Result.failure(e)
        }
    }

    private suspend fun emitSafeNotification(
        recipientId: String,
        category: String,
        title: String,
        body: String
    ) {
        runCatching {
            db.collection("notifications").document().set(
                mapOf(
                    "recipientId" to recipientId,
                    "category" to category,
                    "title" to title.take(120),
                    "body" to body.take(300),
                    "read" to false,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        }
    }

    private suspend fun writeAuditLog(
        actorId: String,
        actorEmail: String,
        action: String,
        targetCollection: String,
        targetId: String,
        summary: String
    ) {
        runCatching {
            db.collection("auditLogs").document().set(
                mapOf(
                    "actorId" to actorId,
                    "actorEmail" to actorEmail,
                    "action" to action,
                    "targetCollection" to targetCollection,
                    "targetId" to targetId,
                    "summary" to summary.take(400),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
        }
    }
}
