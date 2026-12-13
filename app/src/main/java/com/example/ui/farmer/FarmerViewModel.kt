package com.example.ui.farmer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.firebase.UiState
import com.example.data.firebase.VayalxRepository
import com.example.data.remote.LiveWeatherReport
import com.example.data.remote.WeatherRepository
import com.example.domain.engine.CropRecommendation
import com.example.domain.engine.CropRecommendationEngine
import com.example.domain.engine.SoilType
import com.example.domain.engine.TamilNaduSeason
import com.example.domain.engine.WaterAvailability
import com.example.domain.model.DeliveryAssignment
import com.example.domain.model.FarmerGroupStatus
import com.example.domain.model.FarmerOrderGroup
import com.example.domain.model.FarmerProfile
import com.example.domain.model.GeoPointCoord
import com.example.domain.model.GovernmentScheme
import com.example.domain.model.PrivateUserData
import com.example.domain.model.Product
import com.example.domain.model.ProductCategory
import com.example.domain.model.ProductStatus
import com.example.domain.model.SettlementRecord
import com.example.domain.model.TamilNaduDistricts
import com.example.domain.model.UserAccount
import com.example.domain.model.UserRole
import com.example.domain.model.VerificationStatus
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class FarmerViewModel(
    private val farmerUid: String,
    private val isVerifiedFarmer: Boolean,
    private val repository: VayalxRepository,
    initialDistrict: String = "Thanjavur",
    private val weatherRepository: WeatherRepository = WeatherRepository()
) : ViewModel() {

    val farmerProfile: StateFlow<FarmerProfile?> = repository.observeFarmerProfile(farmerUid)
        .catch { e ->
            val fsErr = generateSequence(e) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
            if (fsErr == null && e is CancellationException) throw e
            emit(null)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    val payoutInfo: StateFlow<PrivateUserData?> = repository.observePrivateDoc(farmerUid, "payout")
        .catch { e ->
            val fsErr = generateSequence(e) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
            if (fsErr == null && e is CancellationException) throw e
            emit(null)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    val productsState: StateFlow<UiState<List<Product>>> = repository.observeFarmerProducts(farmerUid)
        .map<List<Product>, UiState<List<Product>>> { list ->
            UiState.Success(list.sortedByDescending { it.createdAt?.seconds ?: 0L })
        }
        .catch { e ->
            val fsErr = generateSequence(e) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
            if (fsErr == null && e is CancellationException) throw e
            emit(UiState.Error((fsErr ?: e).message ?: "Failed to load products"))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val ordersState: StateFlow<UiState<List<FarmerOrderGroup>>> = repository.observeFarmerOrderGroups(farmerUid)
        .map<List<FarmerOrderGroup>, UiState<List<FarmerOrderGroup>>> { list ->
            UiState.Success(list.sortedByDescending { it.createdAt?.seconds ?: 0L })
        }
        .catch { e ->
            val fsErr = generateSequence(e) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
            if (fsErr == null && e is CancellationException) throw e
            emit(UiState.Error((fsErr ?: e).message ?: "Failed to load farmer orders"))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val settlementsState: StateFlow<List<SettlementRecord>> = repository.observeUserSettlements(farmerUid)
        .map { list -> list.sortedByDescending { it.createdAt?.seconds ?: 0L } }
        .catch { e ->
            val fsErr = generateSequence(e) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
            if (fsErr == null && e is CancellationException) throw e
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val deliveriesState: StateFlow<List<DeliveryAssignment>> = repository.observeFarmerDeliveries(farmerUid)
        .map { list -> list.sortedByDescending { it.updatedAt?.seconds ?: 0L } }
        .catch { e ->
            val fsErr = generateSequence(e) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
            if (fsErr == null && e is CancellationException) throw e
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    // Strictly only queries governmentSchemes when farmer is verified (matches backend security rule)
    val schemesState: StateFlow<UiState<List<GovernmentScheme>>> =
        (if (isVerifiedFarmer) repository.observeGovernmentSchemes() else flowOf(emptyList()))
            .map<List<GovernmentScheme>, UiState<List<GovernmentScheme>>> { UiState.Success(it) }
            .catch { e ->
                val fsErr = generateSequence(e) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                if (fsErr == null && e is CancellationException) throw e
                emit(UiState.Error((fsErr ?: e).message ?: "Government schemes require verified farmer status."))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    private val _weatherState = MutableStateFlow<UiState<LiveWeatherReport>>(UiState.Loading)
    val weatherState: StateFlow<UiState<LiveWeatherReport>> = _weatherState.asStateFlow()

    private val _selectedDistrict = MutableStateFlow(initialDistrict.ifBlank { "Thanjavur" })
    val selectedDistrict: StateFlow<String> = _selectedDistrict.asStateFlow()

    private val _selectedSoil = MutableStateFlow(SoilType.ALLUVIAL)
    val selectedSoil: StateFlow<SoilType> = _selectedSoil.asStateFlow()

    private val _selectedSeason = MutableStateFlow(TamilNaduSeason.SAMBA)
    val selectedSeason: StateFlow<TamilNaduSeason> = _selectedSeason.asStateFlow()

    private val _selectedWater = MutableStateFlow(WaterAvailability.MODERATE_BOREWELL)
    val selectedWater: StateFlow<WaterAvailability> = _selectedWater.asStateFlow()

    private val _recommendations = MutableStateFlow<List<CropRecommendation>>(emptyList())
    val recommendations: StateFlow<List<CropRecommendation>> = _recommendations.asStateFlow()

    private val _busyGroupIds = MutableStateFlow<Set<String>>(emptySet())
    val busyGroupIds: StateFlow<Set<String>> = _busyGroupIds.asStateFlow()

    private val _actionMessage = MutableStateFlow<String?>(null)
    val actionMessage: StateFlow<String?> = _actionMessage.asStateFlow()

    init {
        refreshWeather(_selectedDistrict.value)
    }

    fun refreshWeather(districtName: String) {
        _selectedDistrict.value = districtName
        val loc = TamilNaduDistricts.findOrDefault(districtName)
        viewModelScope.launch {
            _weatherState.value = UiState.Loading
            val res = weatherRepository.fetchLiveWeather(loc.name, loc.latitude, loc.longitude)
            res.onSuccess { report ->
                _weatherState.value = UiState.Success(report)
                recomputeCrops(report)
            }.onFailure { err ->
                _weatherState.value = UiState.Error(err.localizedMessage ?: "Unable to fetch live weather from Open-Meteo.")
            }
        }
    }

    fun updateAgronomicInputs(soil: SoilType, season: TamilNaduSeason, water: WaterAvailability) {
        _selectedSoil.value = soil
        _selectedSeason.value = season
        _selectedWater.value = water
        val current = (_weatherState.value as? UiState.Success)?.data
        if (current != null) recomputeCrops(current)
    }

    private fun recomputeCrops(report: LiveWeatherReport) {
        _recommendations.value = CropRecommendationEngine.recommend(
            soil = _selectedSoil.value,
            season = _selectedSeason.value,
            water = _selectedWater.value,
            temperatureC = report.temperatureC,
            rainfallProbabilityPct = report.rainfallProbabilityPct
        )
    }

    fun saveProduct(
        existingId: String?,
        account: UserAccount,
        name: String,
        category: ProductCategory,
        pricePerKg: Double,
        availableKg: Int,
        description: String,
        district: String,
        seasonal: Boolean,
        imageData: String?,
        status: ProductStatus
    ) {
        viewModelScope.launch {
            val res = repository.saveFarmerProduct(
                existingProductId = existingId,
                farmerAccount = account,
                name = name,
                category = category,
                pricePerKg = pricePerKg,
                availableKg = availableKg,
                description = description,
                district = district,
                seasonal = seasonal,
                imageData = imageData,
                status = status
            )
            _actionMessage.value = res.fold(
                onSuccess = { if (existingId == null) "Product added to marketplace." else "Product updated." },
                onFailure = { it.message ?: "Failed to save product." }
            )
        }
    }

    fun deleteProduct(productId: String) {
        viewModelScope.launch {
            val res = repository.deleteFarmerProduct(productId)
            _actionMessage.value = res.fold(
                onSuccess = { "Product removed." },
                onFailure = { it.message ?: "Unable to delete product." }
            )
        }
    }

    fun updateOrderStatus(group: FarmerOrderGroup, nextStatus: FarmerGroupStatus) {
        if (group.id in _busyGroupIds.value) return
        viewModelScope.launch {
            _busyGroupIds.value = _busyGroupIds.value + group.id
            val res = repository.updateFarmerOrderGroupStatus(group, nextStatus)
            _busyGroupIds.value = _busyGroupIds.value - group.id
            _actionMessage.value = res.fold(
                onSuccess = { "Order marked ${nextStatus.name.replace('_', ' ')}." },
                onFailure = { it.message ?: "Failed to update order status." }
            )
        }
    }

    fun saveFarmAndUserProfile(
        fullName: String,
        phone: String,
        farmName: String,
        district: String,
        soil: SoilType,
        water: WaterAvailability,
        bio: String,
        upiOrBank: String,
        ifscOrBranch: String,
        photoData: String?
    ) {
        viewModelScope.launch {
            val uRes = repository.updateUserProfile(fullName, phone, district, photoData)
            val fRes = repository.updateFarmerProfile(fullName, farmName, district, soil.name, water.name, bio, photoData)
            val pRes = if (upiOrBank.isNotBlank()) {
                repository.savePrivateDoc("payout", "PAYOUT", upiOrBank, ifscOrBranch, "Farmer payout info")
            } else Result.success(Unit)
            _actionMessage.value = if (uRes.isSuccess && fRes.isSuccess && pRes.isSuccess) {
                refreshWeather(district)
                "Farmer profile and payout details saved."
            } else {
                uRes.exceptionOrNull()?.message ?: fRes.exceptionOrNull()?.message ?: "Unable to save profile."
            }
        }
    }

    fun submitComplaint(subject: String, details: String) {
        viewModelScope.launch {
            val res = repository.submitComplaint(UserRole.FARMER, subject, details)
            _actionMessage.value = res.fold(
                onSuccess = { "Support complaint logged with VAYALX Administrators." },
                onFailure = { it.message ?: "Unable to submit complaint." }
            )
        }
    }

    fun confirmFarmPickupLocation(coord: GeoPointCoord, label: String? = null) {
        viewModelScope.launch {
            val res = repository.updateFarmerPickupLocation(coord, label)
            _actionMessage.value = res.fold(
                onSuccess = { "Confirmed farm pickup location saved for delivery routing." },
                onFailure = { it.message ?: "Unable to save confirmed pickup location." }
            )
        }
    }

    fun postActionMessage(msg: String) {
        _actionMessage.value = msg
    }

    fun clearMessage() {
        _actionMessage.value = null
    }
}
