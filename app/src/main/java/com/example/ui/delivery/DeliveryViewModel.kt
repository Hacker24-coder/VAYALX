package com.example.ui.delivery

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.firebase.UiState
import com.example.data.firebase.VayalxRepository
import com.example.domain.model.DeliveryAssignment
import com.example.domain.model.DeliveryStatus
import com.example.domain.model.PrivateUserData
import com.example.domain.model.SettlementRecord
import com.example.domain.model.UserAccount
import com.example.domain.model.UserRole
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class DeliveryViewModel(
    private val partnerUid: String,
    private val repository: VayalxRepository
) : ViewModel() {

    val availableAssignments: StateFlow<UiState<List<DeliveryAssignment>>> =
        repository.observeAvailableDeliveryAssignments()
            .map<List<DeliveryAssignment>, UiState<List<DeliveryAssignment>>> { list ->
                UiState.Success(list.sortedByDescending { it.createdAt?.seconds ?: 0L })
            }
            .catch { e ->
                val fsErr = generateSequence(e) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                if (fsErr == null && e is CancellationException) throw e
                emit(UiState.Error((fsErr ?: e).message ?: "Unable to load available assignments"))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val myDeliveries: StateFlow<UiState<List<DeliveryAssignment>>> =
        repository.observePartnerDeliveries(partnerUid)
            .map<List<DeliveryAssignment>, UiState<List<DeliveryAssignment>>> { list ->
                UiState.Success(list.sortedByDescending { it.updatedAt?.seconds ?: 0L })
            }
            .catch { e ->
                val fsErr = generateSequence(e) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                if (fsErr == null && e is CancellationException) throw e
                emit(UiState.Error((fsErr ?: e).message ?: "Unable to load assigned deliveries"))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val settlements: StateFlow<List<SettlementRecord>> = repository.observeUserSettlements(partnerUid)
        .map { list -> list.sortedByDescending { it.createdAt?.seconds ?: 0L } }
        .catch { e ->
            val fsErr = generateSequence(e) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
            if (fsErr == null && e is CancellationException) throw e
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val deliveryDetails: StateFlow<PrivateUserData?> = repository.observePrivateDoc(partnerUid, "deliveryDetails")
        .catch { e ->
            val fsErr = generateSequence(e) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
            if (fsErr == null && e is CancellationException) throw e
            emit(null)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    private val _busyAssignmentIds = MutableStateFlow<Set<String>>(emptySet())
    val busyAssignmentIds: StateFlow<Set<String>> = _busyAssignmentIds.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    fun claimAssignment(assignmentId: String, partner: UserAccount) {
        if (assignmentId in _busyAssignmentIds.value) return
        viewModelScope.launch {
            _busyAssignmentIds.value = _busyAssignmentIds.value + assignmentId
            val res = repository.claimDeliveryAssignmentAtomically(assignmentId, partner)
            _busyAssignmentIds.value = _busyAssignmentIds.value - assignmentId
            _message.value = res.fold(
                onSuccess = { "Assignment claimed atomically! Proceed to farmer pickup." },
                onFailure = { it.message ?: "Could not claim assignment." }
            )
        }
    }

    fun advanceStatus(assignment: DeliveryAssignment, next: DeliveryStatus, failureReason: String? = null) {
        if (assignment.id in _busyAssignmentIds.value) return
        viewModelScope.launch {
            _busyAssignmentIds.value = _busyAssignmentIds.value + assignment.id
            val res = repository.advanceDeliveryStatus(assignment, next, failureReason)
            _busyAssignmentIds.value = _busyAssignmentIds.value - assignment.id
            _message.value = res.fold(
                onSuccess = { "Delivery updated to ${next.labelEn}." },
                onFailure = { it.message ?: "Failed to advance delivery status." }
            )
        }
    }

    fun savePartnerProfile(fullName: String, phone: String, serviceDistrict: String, vehicleNumber: String, licenseNumber: String) {
        viewModelScope.launch {
            val uRes = repository.updateUserProfile(fullName, phone, serviceDistrict)
            val dRes = if (vehicleNumber.isNotBlank()) {
                repository.savePrivateDoc("deliveryDetails", "DELIVERY_DETAILS", vehicleNumber, licenseNumber, serviceDistrict)
            } else Result.success(Unit)
            _message.value = if (uRes.isSuccess && dRes.isSuccess) "Delivery partner profile saved."
            else uRes.exceptionOrNull()?.message ?: dRes.exceptionOrNull()?.message ?: "Save failed."
        }
    }

    fun submitComplaint(subject: String, details: String) {
        viewModelScope.launch {
            val res = repository.submitComplaint(UserRole.DELIVERY_PARTNER, subject, details)
            _message.value = res.fold(
                onSuccess = { "Support ticket submitted." },
                onFailure = { it.message ?: "Failed to submit ticket." }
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
