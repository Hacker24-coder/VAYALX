package com.example.ui.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.firebase.VayalxRepository
import com.example.domain.model.NotificationItem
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

sealed interface AccountGateState {
    data object Loading : AccountGateState
    data object Unregistered : AccountGateState
    data class Locked(val account: UserAccount) : AccountGateState
    data class Error(val message: String) : AccountGateState
}

class SessionViewModel(
    private val uid: String,
    private val repository: VayalxRepository
) : ViewModel() {

    val accountState: StateFlow<AccountGateState> = repository.observeCurrentUserAccount(uid)
        .map { account ->
            if (account == null || account.parsedRole == null) {
                AccountGateState.Unregistered
            } else {
                AccountGateState.Locked(account)
            }
        }
        .catch { error ->
            val fsErr = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsErr == null && error is CancellationException) throw error
            val root = fsErr ?: error
            emit(AccountGateState.Error(root.message ?: "Unable to verify account role from backend."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = AccountGateState.Loading
        )

    val notifications: StateFlow<List<NotificationItem>> = repository.observeUserNotifications(uid)
        .map { list -> list.sortedByDescending { it.createdAt?.seconds ?: 0L } }
        .catch { error ->
            val fsErr = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsErr == null && error is CancellationException) throw error
            emit(emptyList())
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = emptyList()
        )

    private val _registrationBusy = MutableStateFlow(false)
    val registrationBusy: StateFlow<Boolean> = _registrationBusy.asStateFlow()

    private val _registrationError = MutableStateFlow<String?>(null)
    val registrationError: StateFlow<String?> = _registrationError.asStateFlow()

    fun registerPermanentAccount(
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
    ) {
        viewModelScope.launch {
            _registrationBusy.value = true
            _registrationError.value = null
            val res = repository.registerPermanentAccount(
                fullName = fullName,
                phone = phone,
                district = district,
                role = role,
                farmName = farmName,
                landPhotoData = landPhotoData,
                licensePhotoData = licensePhotoData,
                vehiclePhotoData = vehiclePhotoData,
                bankAccountHolderName = bankAccountHolderName,
                bankAccountNumber = bankAccountNumber,
                bankIfscCode = bankIfscCode,
                bankName = bankName,
                bankUpiId = bankUpiId
            )
            _registrationBusy.value = false
            res.onFailure { err ->
                _registrationError.value = err.message ?: "Registration failed."
            }
        }
    }

    fun submitFarmerBankDetails(
        accountHolderName: String,
        bankName: String,
        accountNumber: String,
        ifscCode: String,
        upiId: String? = null,
        onResult: (Result<Unit>) -> Unit = {}
    ) {
        viewModelScope.launch {
            val res = repository.updateFarmerBankDetails(
                accountHolderName = accountHolderName,
                bankName = bankName,
                accountNumber = accountNumber,
                ifscCode = ifscCode,
                upiId = upiId
            )
            onResult(res)
        }
    }

    fun uploadVerificationPhotos(
        landPhotoData: String? = null,
        licensePhotoData: String? = null,
        vehiclePhotoData: String? = null,
        onResult: (Result<Unit>) -> Unit = {}
    ) {
        viewModelScope.launch {
            val res = repository.updateVerificationPhotos(
                landPhotoData = landPhotoData,
                licensePhotoData = licensePhotoData,
                vehiclePhotoData = vehiclePhotoData
            )
            onResult(res)
        }
    }

    private val _deleteMyDataBusy = MutableStateFlow(false)
    val deleteMyDataBusy: StateFlow<Boolean> = _deleteMyDataBusy.asStateFlow()

    fun deleteMyData(
        role: UserRole,
        onDeleted: () -> Unit,
        onError: (String) -> Unit = {}
    ) {
        viewModelScope.launch {
            _deleteMyDataBusy.value = true
            val res = repository.deleteMyPersonalData(role)
            _deleteMyDataBusy.value = false
            res.onSuccess {
                onDeleted()
            }.onFailure { err ->
                val msg = err.message ?: "Unable to delete account."
                _registrationError.value = msg
                onError(msg)
            }
        }
    }

    fun markNotificationRead(id: String) {
        viewModelScope.launch {
            repository.markNotificationRead(id)
        }
    }

    fun clearRegistrationError() {
        _registrationError.value = null
    }
}
