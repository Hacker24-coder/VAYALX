package com.example.ui.customer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.firebase.UiState
import com.example.data.firebase.VayalxRepository
import com.example.data.remote.PaymentConfigStatus
import com.example.data.remote.RazorpayPaymentGateway
import com.example.domain.engine.CheckoutPricingSnapshot
import com.example.domain.engine.CustomerCheckoutPaymentDetails
import com.example.domain.engine.DeliveryPricingEngine
import com.example.domain.engine.PaymentValidationEngine
import com.example.domain.model.CartItem
import com.example.domain.model.DeliveryAssignment
import com.example.domain.model.FarmerOrderGroup
import com.example.domain.model.FarmerProfile
import com.example.domain.model.GeoPointCoord
import com.example.domain.model.OrderRecord
import com.example.domain.model.PaymentStatus
import com.example.domain.model.PlatformPricingConfig
import com.example.domain.model.PrivateUserData
import com.example.domain.model.Product
import com.example.domain.model.ReviewRecord
import com.example.domain.model.UserAccount
import com.example.domain.model.UserRole
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class OrderConfirmationSummary(
    val orderId: String,
    val itemCount: Int,
    val totalKg: Int,
    val farmerSubtotal: Double,
    val deliveryAllocation: Double,
    val platformFeePercent: Double,
    val platformFeeAmount: Double,
    val grandTotal: Double,
    val deliveryAddress: String,
    val paymentStatus: PaymentStatus,
    val paymentMethodSummary: String? = null
)

/**
 * Wrapper used so optimistic cart state can distinguish "optimistically updated to item"
 * from "optimistically deleted (null)".
 */
private data class OptimisticCartEntry(val item: CartItem?)

class CustomerViewModel(
    private val customerUid: String,
    private val repository: VayalxRepository,
    paymentGateway: RazorpayPaymentGateway = RazorpayPaymentGateway()
) : ViewModel() {

    val paymentConfig: PaymentConfigStatus = paymentGateway.checkConfiguration()

    val platformPricingConfig: StateFlow<PlatformPricingConfig> = repository.observePlatformPricingConfig()
        .catch { e ->
            val fsErr = generateSequence(e) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
            if (fsErr == null && e is CancellationException) throw e
            emit(PlatformPricingConfig())
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, PlatformPricingConfig())

    val productsState: StateFlow<UiState<List<Product>>> = repository.observeActiveMarketplaceProducts()
        .map<List<Product>, UiState<List<Product>>> { list ->
            UiState.Success(list.sortedByDescending { it.featured })
        }
        .catch { e ->
            val fsErr = generateSequence(e) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
            if (fsErr == null && e is CancellationException) throw e
            emit(UiState.Error((fsErr ?: e).message ?: "Failed to load marketplace products"))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val farmersState: StateFlow<List<FarmerProfile>> = repository.observeActiveFarmers()
        .catch { e ->
            val fsErr = generateSequence(e) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
            if (fsErr == null && e is CancellationException) throw e
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private val _cartError = MutableStateFlow<String?>(null)
    val cartError: StateFlow<String?> = _cartError.asStateFlow()

    private val _optimisticCart = MutableStateFlow<Map<String, OptimisticCartEntry>>(emptyMap())
    private val pendingProductJobs = mutableMapOf<String, Job>()

    private val serverCartItems: StateFlow<List<CartItem>> = repository.observeCustomerCart(customerUid)
        .map { items ->
            _cartError.value = null
            items.map { item ->
                if (item.productId.isBlank() && item.id.isNotBlank()) item.copy(productId = item.id) else item
            }
        }
        .catch { e ->
            val fsErr = generateSequence(e) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
            if (fsErr == null && e is CancellationException) throw e
            _cartError.value = (fsErr ?: e).message ?: "Unable to sync cart with server."
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val cartItems: StateFlow<List<CartItem>> = combine(serverCartItems, _optimisticCart) { serverList, optimistic ->
        if (optimistic.isEmpty()) {
            serverList
        } else {
            val merged = LinkedHashMap<String, CartItem>()
            serverList.forEach { item ->
                val key = item.productId.ifBlank { item.id }
                if (key.isNotBlank()) merged[key] = item
            }
            optimistic.forEach { (productId, entry) ->
                if (entry.item == null) {
                    merged.remove(productId)
                } else {
                    merged[productId] = entry.item
                }
            }
            merged.values.toList()
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val checkoutSnapshot: StateFlow<CheckoutPricingSnapshot?> = combine(cartItems, platformPricingConfig) { items, pricing ->
        if (items.isEmpty()) null
        else runCatching {
            DeliveryPricingEngine.calculateCheckoutSnapshot(items, pricing.clampedFeePercent)
        }.getOrNull()
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val ordersState: StateFlow<UiState<List<OrderRecord>>> = repository.observeCustomerOrders(customerUid)
        .map<List<OrderRecord>, UiState<List<OrderRecord>>> { list ->
            UiState.Success(list.sortedByDescending { it.createdAt?.seconds ?: 0L })
        }
        .catch { e ->
            val fsErr = generateSequence(e) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
            if (fsErr == null && e is CancellationException) throw e
            emit(UiState.Error((fsErr ?: e).message ?: "Failed to load order history"))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val orderGroups: StateFlow<List<FarmerOrderGroup>> = repository.observeCustomerOrderGroups(customerUid)
        .catch { e ->
            val fsErr = generateSequence(e) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
            if (fsErr == null && e is CancellationException) throw e
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val deliveries: StateFlow<List<DeliveryAssignment>> = repository.observeCustomerDeliveries(customerUid)
        .catch { e ->
            val fsErr = generateSequence(e) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
            if (fsErr == null && e is CancellationException) throw e
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val reviews: StateFlow<List<ReviewRecord>> = repository.observePublishedReviews()
        .catch { e ->
            val fsErr = generateSequence(e) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
            if (fsErr == null && e is CancellationException) throw e
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val savedAddress: StateFlow<PrivateUserData?> = repository.observePrivateDoc(customerUid, "addresses")
        .catch { e ->
            val fsErr = generateSequence(e) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
            if (fsErr == null && e is CancellationException) throw e
            emit(null)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _lastOrderConfirmation = MutableStateFlow<OrderConfirmationSummary?>(null)
    val lastOrderConfirmation: StateFlow<OrderConfirmationSummary?> = _lastOrderConfirmation.asStateFlow()

    fun incrementProduct(product: Product) {
        val productId = product.id.trim()
        if (productId.isBlank()) {
            _message.value = "Unable to add this item right now."
            return
        }
        val currentQty = cartItems.value.firstOrNull { it.productId == productId || it.id == productId }?.quantityKg ?: 0
        if (currentQty >= product.availableKg) {
            _message.value = "Only ${product.availableKg} kg of ${product.name} available in stock."
            return
        }
        addOrUpdateCart(product, currentQty + 1, showSuccessToast = false)
    }

    fun decrementProduct(product: Product) {
        val productId = product.id.trim()
        if (productId.isBlank()) return
        val currentQty = cartItems.value.firstOrNull { it.productId == productId || it.id == productId }?.quantityKg ?: 0
        if (currentQty <= 1) {
            removeFromCart(productId)
        } else {
            addOrUpdateCart(product, currentQty - 1, showSuccessToast = false)
        }
    }

    fun addOrUpdateCart(product: Product, quantityKg: Int, showSuccessToast: Boolean = false) {
        val productId = product.id.trim()
        if (productId.isBlank()) {
            _message.value = "Invalid product item."
            return
        }
        if (quantityKg < 1) {
            removeFromCart(productId)
            return
        }
        if (quantityKg > product.availableKg) {
            _message.value = "Only ${product.availableKg} kg of ${product.name} available in stock."
            return
        }

        _lastOrderConfirmation.value = null

        val optimisticItem = CartItem(
            id = productId,
            productId = productId,
            farmerId = product.farmerId,
            farmerName = product.farmerName.trim().ifBlank { "Farmer" },
            productName = product.name.trim().ifBlank { "Produce" },
            pricePerKg = product.pricePerKg,
            quantityKg = quantityKg,
            district = product.district.trim().ifBlank { "Tamil Nadu" }
        )
        _optimisticCart.update { it + (productId to OptimisticCartEntry(optimisticItem)) }

        pendingProductJobs[productId]?.cancel()
        pendingProductJobs[productId] = viewModelScope.launch {
            val res = repository.upsertCartItem(product, quantityKg)
            if (res.isSuccess) {
                if (showSuccessToast) {
                    _message.value = "${product.name} ($quantityKg kg) added to cart."
                }
                _optimisticCart.update { current ->
                    val entry = current[productId]
                    if (entry?.item?.quantityKg == quantityKg) current - productId else current
                }
            } else {
                _optimisticCart.update { it - productId }
                _message.value = res.exceptionOrNull()?.message ?: "Unable to update cart."
            }
        }
    }

    fun adjustCartItemQuantity(item: CartItem, deltaKg: Int) {
        val productId = item.productId.ifBlank { item.id }.trim()
        if (productId.isBlank()) return
        val currentQty = cartItems.value.firstOrNull { it.productId == productId || it.id == productId }?.quantityKg ?: item.quantityKg
        val nextQty = currentQty + deltaKg
        if (nextQty <= 0) {
            removeFromCart(productId)
            return
        }
        val liveProduct = (productsState.value as? UiState.Success)?.data?.firstOrNull { it.id == productId }
        if (liveProduct != null && nextQty > liveProduct.availableKg) {
            _message.value = "Only ${liveProduct.availableKg} kg of ${item.productName} available in stock."
            return
        }

        val updated = item.copy(id = productId, productId = productId, quantityKg = nextQty)
        _optimisticCart.update { it + (productId to OptimisticCartEntry(updated)) }

        pendingProductJobs[productId]?.cancel()
        pendingProductJobs[productId] = viewModelScope.launch {
            val res = repository.updateCartItemQuantity(updated, nextQty)
            if (res.isSuccess) {
                _optimisticCart.update { current ->
                    val entry = current[productId]
                    if (entry?.item?.quantityKg == nextQty) current - productId else current
                }
            } else {
                _optimisticCart.update { it - productId }
                _message.value = res.exceptionOrNull()?.message ?: "Unable to update cart quantity."
            }
        }
    }

    fun removeFromCart(productId: String) {
        val safeId = productId.trim()
        if (safeId.isBlank()) return
        _optimisticCart.update { it + (safeId to OptimisticCartEntry(null)) }

        pendingProductJobs[safeId]?.cancel()
        pendingProductJobs[safeId] = viewModelScope.launch {
            val res = repository.removeCartItem(safeId)
            if (res.isSuccess) {
                _optimisticCart.update { current ->
                    val entry = current[safeId]
                    if (entry != null && entry.item == null) current - safeId else current
                }
            } else {
                _optimisticCart.update { it - safeId }
                _message.value = res.exceptionOrNull()?.message ?: "Unable to remove item from cart."
            }
        }
    }

    fun checkout(
        account: UserAccount,
        deliveryAddress: String,
        district: String,
        confirmedDeliveryCoord: GeoPointCoord? = null,
        paymentDetails: CustomerCheckoutPaymentDetails? = null
    ) {
        if (_busy.value) return
        val itemsSnapshot = cartItems.value
        val activeFeePercent = platformPricingConfig.value.clampedFeePercent
        val pricingSnapshot = runCatching {
            DeliveryPricingEngine.calculateCheckoutSnapshot(itemsSnapshot, activeFeePercent)
        }.getOrNull()
        if (itemsSnapshot.isEmpty() || pricingSnapshot == null) {
            _message.value = "Your cart is empty."
            return
        }
        if (paymentDetails == null) {
            _message.value = "Please complete valid UPI payment details before placing your order."
            return
        }
        val paymentValidation = PaymentValidationEngine.validateCustomerCheckoutPayment(paymentDetails)
        if (!paymentValidation.isValid) {
            _message.value = paymentValidation.firstError ?: "Please enter valid UPI payment details."
            return
        }
        viewModelScope.launch {
            _busy.value = true
            val res = repository.placeMultiFarmerOrder(
                customerAccount = account,
                cartItems = itemsSnapshot,
                deliveryAddress = deliveryAddress,
                district = district,
                confirmedDeliveryCoord = confirmedDeliveryCoord,
                paymentDetails = paymentDetails
            )
            _busy.value = false
            res.onSuccess { (orderId, paymentStatus) ->
                _optimisticCart.value = emptyMap()
                _lastOrderConfirmation.value = OrderConfirmationSummary(
                    orderId = orderId,
                    itemCount = itemsSnapshot.size,
                    totalKg = pricingSnapshot.totalKg,
                    farmerSubtotal = pricingSnapshot.totalProductSubtotal,
                    deliveryAllocation = pricingSnapshot.totalDeliveryAllocation,
                    platformFeePercent = pricingSnapshot.platformFeePercent,
                    platformFeeAmount = pricingSnapshot.platformFeeAmount,
                    grandTotal = pricingSnapshot.grandTotal,
                    deliveryAddress = deliveryAddress.trim(),
                    paymentStatus = paymentStatus,
                    paymentMethodSummary = paymentDetails.toSafeMaskedSummary()
                )
            }.onFailure { err ->
                _message.value = err.message ?: "Checkout failed. Please try again."
            }
        }
    }

    fun dismissOrderConfirmation() {
        _lastOrderConfirmation.value = null
    }

    fun confirmReceipt(order: OrderRecord) {
        viewModelScope.launch {
            val res = repository.confirmCustomerReceipt(order)
            _message.value = res.fold(
                onSuccess = { "Delivery receipt confirmed. Order #${order.id.take(8)} submitted for Administrator settlement review." },
                onFailure = { it.message ?: "Could not confirm receipt." }
            )
        }
    }

    fun reportProductIssue(order: OrderRecord, details: String) {
        viewModelScope.launch {
            val res = repository.reportOrderProductIssue(order, details)
            _message.value = res.fold(
                onSuccess = { "Product issue & refund review logged. Settlement has been paused pending Administrator review." },
                onFailure = { it.message ?: "Could not report product issue." }
            )
        }
    }

    fun cancelOrder(order: OrderRecord, reason: String) {
        viewModelScope.launch {
            val res = repository.cancelEligibleOrder(order, reason)
            _message.value = res.fold(
                onSuccess = { "Order #${order.id.take(8)} cancelled." },
                onFailure = { it.message ?: "Cancellation failed." }
            )
        }
    }

    fun requestRefund(order: OrderRecord, reason: String) {
        viewModelScope.launch {
            val res = repository.requestRefund(order, reason)
            _message.value = res.fold(
                onSuccess = { "Refund request logged for admin review." },
                onFailure = { it.message ?: "Refund request failed." }
            )
        }
    }

    fun submitReview(product: Product, account: UserAccount, rating: Int, comment: String) {
        viewModelScope.launch {
            val res = repository.submitProductReview(product, account, rating, comment)
            _message.value = res.fold(
                onSuccess = { "Thank you! Review published." },
                onFailure = { it.message ?: "Could not publish review." }
            )
        }
    }

    fun saveCustomerProfile(fullName: String, phone: String, district: String, primaryAddress: String, landmark: String) {
        viewModelScope.launch {
            val uRes = repository.updateUserProfile(fullName, phone, district)
            val aRes = if (primaryAddress.isNotBlank()) {
                repository.savePrivateDoc("addresses", "ADDRESSES", primaryAddress, landmark, district)
            } else Result.success(Unit)
            _message.value = if (uRes.isSuccess && aRes.isSuccess) "Customer profile and address saved."
            else uRes.exceptionOrNull()?.message ?: aRes.exceptionOrNull()?.message ?: "Save failed."
        }
    }

    fun submitComplaint(subject: String, details: String) {
        viewModelScope.launch {
            val res = repository.submitComplaint(UserRole.CUSTOMER, subject, details)
            _message.value = res.fold(
                onSuccess = { "Complaint submitted to VAYALX Support." },
                onFailure = { it.message ?: "Failed to submit complaint." }
            )
        }
    }

    fun postMessage(msg: String) {
        _message.value = msg
    }

    fun clearMessage() {
        _message.value = null
    }
}
