package com.example.ui.admin

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.firebase.VayalxRepository
import com.example.domain.model.AuditLogRecord
import com.example.domain.model.ComplaintRecord
import com.example.domain.model.DeliveryAssignment
import com.example.domain.model.GovernmentScheme
import com.example.domain.model.OrderRecord
import com.example.domain.model.PaymentRecord
import com.example.domain.model.PlatformPricingConfig
import com.example.domain.model.Product
import com.example.domain.model.ProductStatus
import com.example.domain.model.RefundRecord
import com.example.domain.model.SettlementRecord
import com.example.domain.model.SettlementReviewRequest
import com.example.domain.model.UserAccount
import com.example.domain.model.VerificationStatus
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class AdminViewModel(
    private val adminEmail: String,
    private val repository: VayalxRepository
) : ViewModel() {

    private fun <T> Flow<List<T>>.safeState(): StateFlow<List<T>> =
        this.catch { e ->
            val fsErr = generateSequence(e) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
            if (fsErr == null && e is CancellationException) throw e
            emit(emptyList())
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val users: StateFlow<List<UserAccount>> = repository.observeAllUsersAdmin().safeState()
    val products: StateFlow<List<Product>> = repository.observeAllProductsAdmin().safeState()
    val orders: StateFlow<List<OrderRecord>> = repository.observeAllOrdersAdmin().safeState()
    val deliveries: StateFlow<List<DeliveryAssignment>> = repository.observeAllDeliveriesAdmin().safeState()
    val payments: StateFlow<List<PaymentRecord>> = repository.observeAllPaymentsAdmin().safeState()
    val refunds: StateFlow<List<RefundRecord>> = repository.observeAllRefundsAdmin().safeState()
    val settlements: StateFlow<List<SettlementRecord>> = repository.observeAllSettlementsAdmin().safeState()
    val settlementRequests: StateFlow<List<SettlementReviewRequest>> = repository.observeAllSettlementRequestsAdmin().safeState()
    val complaints: StateFlow<List<ComplaintRecord>> = repository.observeAllComplaintsAdmin().safeState()
    val schemes: StateFlow<List<GovernmentScheme>> = repository.observeGovernmentSchemes().safeState()
    val auditLogs: StateFlow<List<AuditLogRecord>> = repository.observeAuditLogsAdmin().safeState()

    val pricingConfig: StateFlow<PlatformPricingConfig> = repository.observePlatformPricingConfig()
        .catch { e ->
            val fsErr = generateSequence(e) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
            if (fsErr == null && e is CancellationException) throw e
            emit(PlatformPricingConfig())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), PlatformPricingConfig())

    private val _busyIds = MutableStateFlow<Set<String>>(emptySet())
    val busyIds: StateFlow<Set<String>> = _busyIds.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    fun updateVerification(target: UserAccount, status: VerificationStatus) {
        val key = "verify_${target.userId}"
        if (key in _busyIds.value) return
        viewModelScope.launch {
            _busyIds.value = _busyIds.value + key
            val res = repository.adminUpdateVerification(adminEmail, target, status)
            _busyIds.value = _busyIds.value - key
            _message.value = res.fold(
                onSuccess = { "${target.fullName} marked ${status.name}." },
                onFailure = { it.message ?: "Verification update failed." }
            )
        }
    }

    fun updateBankVerification(target: UserAccount, status: VerificationStatus) {
        val key = "bank_${target.userId}"
        if (key in _busyIds.value) return
        viewModelScope.launch {
            _busyIds.value = _busyIds.value + key
            val res = repository.adminUpdateBankVerification(adminEmail, target, status)
            _busyIds.value = _busyIds.value - key
            _message.value = res.fold(
                onSuccess = { "${target.fullName}'s bank account marked ${status.name}." },
                onFailure = { it.message ?: "Bank verification update failed." }
            )
        }
    }

    fun syncPaymentGatewayStatus(payment: PaymentRecord) {
        val key = "pay_${payment.id}"
        if (key in _busyIds.value) return
        viewModelScope.launch {
            _busyIds.value = _busyIds.value + key
            val res = repository.adminSyncPaymentGatewayStatus(adminEmail, payment)
            _busyIds.value = _busyIds.value - key
            _message.value = res.fold(
                onSuccess = { msg -> msg },
                onFailure = { it.message ?: "Gateway status sync failed." }
            )
        }
    }

    fun rejectPayment(payment: PaymentRecord) {
        val key = "pay_${payment.id}"
        if (key in _busyIds.value) return
        viewModelScope.launch {
            _busyIds.value = _busyIds.value + key
            val res = repository.adminRejectPayment(adminEmail, payment)
            _busyIds.value = _busyIds.value - key
            _message.value = res.fold(
                onSuccess = { "Payment ₹${payment.amount} marked FAILED and order cancelled." },
                onFailure = { it.message ?: "Payment rejection failed." }
            )
        }
    }

    fun verifyDeliveryCompletion(order: OrderRecord) {
        val key = "deliv_verify_${order.id}"
        if (key in _busyIds.value) return
        viewModelScope.launch {
            _busyIds.value = _busyIds.value + key
            val res = repository.adminVerifyDeliveryCompletion(adminEmail, order)
            _busyIds.value = _busyIds.value - key
            _message.value = res.fold(
                onSuccess = { "Delivery verified for Order #${order.id.take(8)}. Settlement ready for review." },
                onFailure = { it.message ?: "Could not verify delivery completion." }
            )
        }
    }

    fun approveSettlementRelease(request: SettlementReviewRequest, reason: String) {
        val key = "settle_req_${request.orderId}"
        if (key in _busyIds.value) return
        viewModelScope.launch {
            _busyIds.value = _busyIds.value + key
            val res = repository.adminApproveSettlementRelease(adminEmail, request, reason)
            _busyIds.value = _busyIds.value - key
            _message.value = res.fold(
                onSuccess = { msg -> msg },
                onFailure = { it.message ?: "Settlement approval blocked." }
            )
        }
    }

    fun rejectSettlementRelease(request: SettlementReviewRequest, reason: String) {
        val key = "settle_req_${request.orderId}"
        if (key in _busyIds.value) return
        viewModelScope.launch {
            _busyIds.value = _busyIds.value + key
            val res = repository.adminRejectSettlementRelease(adminEmail, request, reason)
            _busyIds.value = _busyIds.value - key
            _message.value = res.fold(
                onSuccess = { "Settlement rejected and reversed for Order #${request.orderId.take(8)}." },
                onFailure = { it.message ?: "Settlement rejection failed." }
            )
        }
    }

    fun syncSettlementTransferStatus(request: SettlementReviewRequest) {
        val key = "settle_sync_${request.orderId}"
        if (key in _busyIds.value) return
        viewModelScope.launch {
            _busyIds.value = _busyIds.value + key
            val res = repository.adminSyncSettlementTransferStatus(adminEmail, request)
            _busyIds.value = _busyIds.value - key
            _message.value = res.fold(
                onSuccess = { msg -> msg },
                onFailure = { it.message ?: "Transfer webhook sync failed." }
            )
        }
    }

    fun updatePlatformFeePercent(percent: Double) {
        val key = "platform_fee"
        if (key in _busyIds.value) return
        viewModelScope.launch {
            _busyIds.value = _busyIds.value + key
            val res = repository.adminUpdatePlatformFeePercent(adminEmail, percent)
            _busyIds.value = _busyIds.value - key
            _message.value = res.fold(
                onSuccess = { "VAYALX Platform Fee updated to $percent%." },
                onFailure = { it.message ?: "Failed to update platform fee." }
            )
        }
    }

    fun moderateProduct(product: Product, status: ProductStatus, featured: Boolean) {
        val key = "prod_${product.id}"
        if (key in _busyIds.value) return
        viewModelScope.launch {
            _busyIds.value = _busyIds.value + key
            val res = repository.adminModerateProduct(adminEmail, product, status, featured)
            _busyIds.value = _busyIds.value - key
            _message.value = res.fold(
                onSuccess = { "Product ${product.name} updated (${status.name})." },
                onFailure = { it.message ?: "Moderation failed." }
            )
        }
    }

    fun updateRefund(refund: RefundRecord, status: String) {
        val key = "refund_${refund.id}"
        if (key in _busyIds.value) return
        viewModelScope.launch {
            _busyIds.value = _busyIds.value + key
            val res = repository.adminProcessRefund(adminEmail, refund, status)
            _busyIds.value = _busyIds.value - key
            _message.value = res.fold(
                onSuccess = { "Refund marked $status." },
                onFailure = { it.message ?: "Refund update failed." }
            )
        }
    }

    fun resolveComplaint(complaint: ComplaintRecord, status: String, note: String) {
        val key = "complaint_${complaint.id}"
        if (key in _busyIds.value) return
        viewModelScope.launch {
            _busyIds.value = _busyIds.value + key
            val res = repository.adminResolveComplaint(adminEmail, complaint, status, note)
            _busyIds.value = _busyIds.value - key
            _message.value = res.fold(
                onSuccess = { "Complaint updated to $status." },
                onFailure = { it.message ?: "Complaint update failed." }
            )
        }
    }

    fun seedOfficialSchemes() {
        val key = "seed_schemes"
        if (key in _busyIds.value) return
        viewModelScope.launch {
            _busyIds.value = _busyIds.value + key
            val res = repository.seedOfficialSchemesIfEmpty(adminEmail)
            _busyIds.value = _busyIds.value - key
            _message.value = res.fold(
                onSuccess = { count ->
                    if (count > 0) "Published $count official Central & Tamil Nadu schemes."
                    else "Official schemes are already published."
                },
                onFailure = { it.message ?: "Failed to publish official schemes." }
            )
        }
    }

    fun saveScheme(scheme: GovernmentScheme) {
        viewModelScope.launch {
            val res = repository.saveGovernmentScheme(adminEmail, scheme)
            _message.value = res.fold(
                onSuccess = { "Official scheme saved and audited." },
                onFailure = { it.message ?: "Unable to save scheme." }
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
